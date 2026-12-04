package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLDecoder

@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 0,
    @SerialName("scope") val scope: String? = null,
) {
    fun toTokens(nowMillis: Long): Tokens = Tokens(
        accessToken = accessToken,
        refreshToken = refreshToken,
        expiresAt = nowMillis + expiresIn * 1000,
        scope = scope,
    )
}

@Serializable
private data class ClientRegistration(val client_id: String)

/**
 * 認可コード + PKCE フロー (RFC 6749 / 7636 / 8252)。
 *
 * パスワード入力はサーバーのログインページ (Custom Tabs) で行い、パスキーで
 * ログインできる。アプリ側はトークンだけを持つ。
 */
class OAuthClient(
    private val http: OkHttpClient,
    private val json: Json = AppJson,
) {

    /** RFC 7591 動的クライアント登録。client_id を返す。 */
    suspend fun register(
        baseUrl: String,
        redirectUri: String,
        clientName: String,
        scope: String,
    ): String {
        val payload = """
            {"client_name": ${quote(clientName)},
             "redirect_uris": [${quote(redirectUri)}],
             "token_endpoint_auth_method": "none",
             "grant_types": ["authorization_code", "refresh_token"],
             "response_types": ["code"],
             "scope": ${quote(scope)}}
        """.trimIndent()
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/oauth/register")
            .post(payload.toRequestBody(JSON_MEDIA))
            .build()
        val text = execute(request)
        return json.decodeFromString<ClientRegistration>(text).client_id
            .also { require(it.isNotBlank()) { "client_id が空です" } }
    }

    fun authorizationUrl(
        baseUrl: String,
        clientId: String,
        redirectUri: String,
        challenge: String,
        state: String,
        scope: String,
    ): String = baseUrl.trimEnd('/').toHttpUrl().newBuilder()
        .addPathSegment("oauth").addPathSegment("authorize")
        .addQueryParameter("response_type", "code")
        .addQueryParameter("client_id", clientId)
        .addQueryParameter("redirect_uri", redirectUri)
        .addQueryParameter("scope", scope)
        .addQueryParameter("state", state)
        .addQueryParameter("code_challenge", challenge)
        .addQueryParameter("code_challenge_method", "S256")
        .build()
        .toString()

    suspend fun exchange(
        baseUrl: String,
        clientId: String,
        redirectUri: String,
        code: String,
        verifier: String,
    ): TokenResponse = tokenRequest(
        baseUrl,
        form(
            "grant_type" to "authorization_code",
            "code" to code,
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "code_verifier" to verifier,
        ),
    )

    suspend fun refresh(
        baseUrl: String,
        clientId: String,
        refreshToken: String,
    ): TokenResponse = tokenRequest(
        baseUrl,
        form(
            "grant_type" to "refresh_token",
            "refresh_token" to refreshToken,
            "client_id" to clientId,
        ),
    )

    private suspend fun tokenRequest(baseUrl: String, body: String): TokenResponse {
        val request = Request.Builder()
            .url(baseUrl.trimEnd('/') + "/oauth/token")
            .post(body.toRequestBody(FORM_MEDIA))
            .build()
        return json.decodeFromString(execute(request))
    }

    private suspend fun execute(request: Request): String = withContext(Dispatchers.IO) {
        http.newCall(request).execute().use { resp ->
            val text = resp.body.string()
            if (!resp.isSuccessful) {
                val message = runCatching {
                    val obj = json.parseToJsonElement(text) as? kotlinx.serialization.json.JsonObject
                    val err = (obj?.get("error_description") as? kotlinx.serialization.json.JsonPrimitive)?.content
                        ?: (obj?.get("error") as? kotlinx.serialization.json.JsonPrimitive)?.content
                    err
                }.getOrNull()
                throw ApiException(
                    message?.takeIf { it.isNotBlank() } ?: "認証サーバーエラー (HTTP ${resp.code})",
                    resp.code,
                    isTransient(resp.code),
                )
            }
            text
        }
    }

    private fun form(vararg fields: Pair<String, String>): String =
        fields.joinToString("&") { (k, v) -> "$k=${encode(v)}" }

    private fun quote(value: String): String = JsonPrimitive(value).toString()

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8")

    private companion object {
        val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
        val FORM_MEDIA = "application/x-www-form-urlencoded".toMediaType()
    }
}

/** カスタムスキームの戻り先から code / state / error を取り出す。 */
object OAuthRedirect {
    data class Parsed(val code: String?, val state: String?, val error: String?)

    fun isCallback(uri: String, redirectUri: String): Boolean =
        uri.startsWith(redirectUri + "?") || uri == redirectUri

    fun parse(uri: String): Parsed? {
        val query = uri.substringAfter('?', missingDelimiterValue = "")
        if (query.isEmpty()) return null
        val params = query.split('&').mapNotNull { part ->
            val key = part.substringBefore('=', "")
            if (key.isEmpty()) return@mapNotNull null
            key to URLDecoder.decode(part.substringAfter('=', ""), "UTF-8")
        }.toMap()
        if (params.isEmpty()) return null
        return Parsed(
            code = params["code"],
            state = params["state"],
            error = params["error"],
        )
    }
}
