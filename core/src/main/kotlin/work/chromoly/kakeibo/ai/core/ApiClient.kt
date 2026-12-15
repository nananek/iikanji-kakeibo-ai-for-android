package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/** API 呼び出しに使うアクセストークンの供給元 (401 のときに更新を頼む)。 */
interface TokenProvider {
    suspend fun accessToken(forceRefresh: Boolean = false): String
}

/** 家計簿サーバーの REST API (ai:analyze / journals:* / journals:read)。 */
interface KakeiboApi {
    /**
     * 画像をアップロードし、AI 解析から下書き作成まで 1 本の SSE 接続で受け取る。
     * 通信が途中で切れて再送しても同じ下書きに畳まれるよう [idempotencyKey] を
     * `Idempotency-Key` に載せる。
     */
    suspend fun analyze(
        image: ByteArray,
        mime: String,
        comment: String,
        idempotencyKey: String,
    ): AnalyzeResult
    suspend fun listDrafts(): DraftList
    suspend fun getDraft(id: Long): Draft
    suspend fun deleteDraft(id: Long)
    suspend fun createJournal(payload: JournalPayload, idempotencyKey: String): CreatedJournal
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

    override suspend fun analyze(
        image: ByteArray,
        mime: String,
        comment: String,
        idempotencyKey: String,
    ): AnalyzeResult {
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "image", "receipt.jpg",
                image.toRequestBody(mime.toMediaType()),
            )
            .addFormDataPart("comment", comment.take(500))
            .build()
        val request = Request.Builder()
            .url(url("api", "v1", "ai", "analyze", "stream"))
            .header("Accept", "text/event-stream")
            .header("Idempotency-Key", idempotencyKey)
            .post(body).build()
        return executeStream(request) { response -> readAnalyzeEvents(response) }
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

    override suspend fun createJournal(
        payload: JournalPayload,
        idempotencyKey: String,
    ): CreatedJournal {
        val body = json.encodeToString(payload).toRequestBody(JSON_MEDIA)
        val request = Request.Builder()
            .url(url("api", "v1", "journals"))
            .header("Idempotency-Key", idempotencyKey)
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

    /**
     * 応答をストリームのまま読む。長い解析の間はサーバーが keep-alive コメントを
     * 流し続けるので、1 回の読み取り(180 秒)より長くかかっても切断されない。
     * コルーチンがキャンセルされたら実行中の Call を cancel して読み取りを止める。
     */
    private suspend fun <T> executeStream(request: Request, block: (Response) -> T): T =
        withContext(Dispatchers.IO) {
            var call = http.newCall(withAuth(request, tokens.accessToken(false)))
            val handle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
                if (cause != null) call.cancel()
            }
            try {
                var response = call.execute()
                if (response.code == 401) {
                    response.close()
                    // リフレッシュは 1 回だけ。
                    call = http.newCall(withAuth(request, tokens.accessToken(true)))
                    currentCoroutineContext().ensureActive()
                    response = call.execute()
                }
                response.use { resp ->
                    if (!resp.isSuccessful) throw apiError(resp)
                    block(resp)
                }
            } catch (e: IOException) {
                // キャンセルでソケットが閉じたときは、通信エラーに化けさせない。
                currentCoroutineContext().ensureActive()
                throw e
            } finally {
                handle?.dispose()
            }
        }

    /** SSE の `data:` 行を読み、done / error イベントで終わる。 */
    private fun readAnalyzeEvents(response: Response): AnalyzeResult {
        val source = response.body?.source()
            ?: throw ApiException("サーバー応答が空です。", response.code, isTransient(response.code))
        while (true) {
            val line = source.readUtf8Line() ?: break
            if (!line.startsWith("data:")) continue
            val payload = line.substring(5).trim()
            if (payload.isEmpty()) continue
            val obj = json.parseToJsonElement(payload) as? JsonObject ?: continue
            when ((obj["stage"] as? JsonPrimitive)?.content) {
                "done" -> {
                    val draftId = (obj["draft_id"] as? JsonPrimitive)?.longOrNull
                        ?: throw ApiException("解析結果に下書き ID がありません。", 0, true)
                    val suggestions = obj["suggestions"]?.let {
                        json.decodeFromJsonElement<List<Suggestion>>(it)
                    } ?: emptyList()
                    return AnalyzeResult(draftId, suggestions)
                }
                "error" -> {
                    val detail = (obj["detail"] as? JsonPrimitive)?.content
                        ?.takeIf { it.isNotBlank() } ?: "AI解析に失敗しました。"
                    val status = (obj["status"] as? JsonPrimitive)?.intOrNull ?: 0
                    throw ApiException(detail, status, isTransient(status))
                }
                // accepted / reading / thinking / search / ledger / history /
                // composing / retry は進捗なので読み飛ばす。
                else -> Unit
            }
        }
        // done が届く前に切れた。再送は Idempotency-Key で同じ下書きに畳まれる。
        throw ApiException("解析結果を受信できませんでした。", 0, true)
    }

    private fun withAuth(request: Request, token: String): Request {
        val builder = request.newBuilder()
            .header("Authorization", "Bearer $token")
        if (request.header("Accept") == null) {
            builder.header("Accept", "application/json")
        }
        return builder.build()
    }

    private fun apiError(resp: Response): ApiException {
        val text = runCatching { resp.body.string() }.getOrDefault("")
        val message = runCatching {
            json.parseToJsonElement(text)
                .let { it as? JsonObject }
                ?.get("error")
                ?.let { (it as? JsonPrimitive)?.content }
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
