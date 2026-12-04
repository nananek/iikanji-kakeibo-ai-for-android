package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/** API 呼び出しに使うアクセストークンの供給元 (401 のときに更新を頼む)。 */
interface TokenProvider {
    suspend fun accessToken(forceRefresh: Boolean = false): String
}

/** 家計簿サーバーの REST API (ai:analyze / journals:* / journals:read)。 */
interface KakeiboApi {
    suspend fun analyze(image: ByteArray, mime: String, comment: String): AnalyzeResult
    suspend fun listDrafts(): DraftList
    suspend fun getDraft(id: Long): Draft
    suspend fun deleteDraft(id: Long)
    suspend fun createJournal(payload: JournalPayload): CreatedJournal
    suspend fun listAccounts(): List<AccountItem>
    suspend fun draftImage(id: Long, thumb: Boolean): ByteArray
}

@Serializable
private data class DraftDetail(val draft: Draft)

/** `https://host` / `host` / `https://host/` を URL に正規化する。 */
fun normalizeServerUrl(raw: String): String? {
    val trimmed = raw.trim().trimEnd('/')
    if (trimmed.isEmpty()) return null
    val withScheme = when {
        trimmed.startsWith("https://", true) -> trimmed
        trimmed.startsWith("http://", true) -> trimmed
        else -> "https://$trimmed"
    }
    return try {
        val url = withScheme.toHttpUrl()
        if (url.scheme != "https" && url.scheme != "http") null else url.toString().trimEnd('/')
    } catch (_: IllegalArgumentException) {
        null
    }
}

class KakeiboApiClient(
    baseUrl: String,
    private val tokens: TokenProvider,
    private val http: OkHttpClient,
    private val json: Json = AppJson,
) : KakeiboApi {

    private val base: HttpUrl = baseUrl.trimEnd('/').toHttpUrl()

    private fun url(vararg segments: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val builder = base.newBuilder()
        segments.forEach { builder.addPathSegment(it) }
        query.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        return builder.build()
    }

    override suspend fun analyze(image: ByteArray, mime: String, comment: String): AnalyzeResult {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "image", "receipt.jpg",
                image.toRequestBody(mime.toMediaType()),
            )
            .addFormDataPart("comment", comment.take(500))
            .build()
        val request = Request.Builder().url(url("api", "v1", "ai", "analyze")).post(body).build()
        return json.decodeFromString(executeText(request))
    }

    override suspend fun listDrafts(): DraftList {
        val request = Request.Builder()
            .url(url("api", "v1", "ai", "drafts", query = mapOf("status" to "analyzed", "per_page" to "100")))
            .get().build()
        return json.decodeFromString(executeText(request))
    }

    override suspend fun getDraft(id: Long): Draft {
        val request = Request.Builder()
            .url(url("api", "v1", "ai", "drafts", id.toString()))
            .get().build()
        return json.decodeFromString<DraftDetail>(executeText(request)).draft
    }

    override suspend fun deleteDraft(id: Long) {
        val request = Request.Builder()
            .url(url("api", "v1", "ai", "drafts", id.toString()))
            .delete().build()
        executeText(request)
    }

    override suspend fun createJournal(payload: JournalPayload): CreatedJournal {
        val body = json.encodeToString(payload).toRequestBody(JSON_MEDIA)
        val request = Request.Builder()
            .url(url("api", "v1", "journals"))
            .post(body).build()
        return json.decodeFromString(executeText(request))
    }

    override suspend fun listAccounts(): List<AccountItem> {
        val request = Request.Builder()
            .url(url("api", "v1", "accounts"))
            .get().build()
        return json.decodeFromString<AccountList>(executeText(request)).accounts
    }

    override suspend fun draftImage(id: Long, thumb: Boolean): ByteArray {
        val builder = base.newBuilder()
            .addPathSegment("api").addPathSegment("v1").addPathSegment("ai")
            .addPathSegment("drafts").addPathSegment(id.toString()).addPathSegment("image")
        if (thumb) builder.addQueryParameter("size", "thumb")
        val request = Request.Builder().url(builder.build()).get().build()
        return executeBytes(request)
    }

    // ------------------------------------------------------------ 実行

    private suspend fun executeText(request: Request): String =
        executeBytes(request).toString(Charsets.UTF_8)

    private suspend fun executeBytes(request: Request): ByteArray = withContext(Dispatchers.IO) {
        var response = http.newCall(withAuth(request, tokens.accessToken(false))).execute()
        if (response.code == 401) {
            response.close()
            // リフレッシュは 1 回だけ。だめなら NotLoggedInException が上に伝わる。
            response = http.newCall(withAuth(request, tokens.accessToken(true))).execute()
        }
        response.use {
            if (!it.isSuccessful) throw apiError(it)
            it.body.bytes()
        }
    }

    private fun withAuth(request: Request, token: String): Request =
        request.newBuilder()
            .header("Authorization", "Bearer $token")
            .header("Accept", "application/json")
            .build()

    private fun apiError(resp: Response): ApiException {
        val text = runCatching { resp.body.string() }.getOrDefault("")
        val message = runCatching {
            json.parseToJsonElement(text)
                .let { it as? kotlinx.serialization.json.JsonObject }
                ?.get("error")
                ?.let { (it as? kotlinx.serialization.json.JsonPrimitive)?.content }
        }.getOrNull()
        val status = resp.code
        return ApiException(
            message?.takeIf { it.isNotBlank() } ?: "サーバーエラー (HTTP $status)",
            status,
            isTransient(status),
        )
    }

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}
