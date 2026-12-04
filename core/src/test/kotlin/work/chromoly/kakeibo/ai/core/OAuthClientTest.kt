package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.net.URLDecoder

class OAuthClientTest {

    private lateinit var server: MockWebServer
    private val client = OAuthClient(OkHttpClient())

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val base get() = server.url("/").toString().trimEnd('/')

    @Test
    fun `register posts a public client and returns the id`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(201)
                .setBody("""{"client_id":"kc_abc","redirect_uris":["work.chromoly.kakeibo.ai:/oauth2redirect"]}""")
        )
        val id = client.register(
            base,
            "work.chromoly.kakeibo.ai:/oauth2redirect",
            "AI証憑仕訳 for いいかんじ™家計簿",
            "ai:analyze journals:create journals:read accounts:read",
        )
        assertEquals("kc_abc", id)
        val request = server.takeRequest()
        assertEquals("/oauth/register", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"token_endpoint_auth_method\": \"none\""))
        assertTrue(body.contains("work.chromoly.kakeibo.ai:/oauth2redirect"))
        assertTrue(body.contains("ai:analyze"))
    }

    @Test
    fun `register failure carries the server message`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(400)
                .setBody("""{"error":"invalid_redirect_uri","error_description":"redirect_uri が不正です"}""")
        )
        try {
            client.register(base, "myapp:/cb", "x", "ai:analyze")
            throw AssertionError("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertTrue(e.message!!.contains("redirect_uri"))
        }
    }

    @Test
    fun `authorization url carries pkce and scope`() {
        val url = client.authorizationUrl(
            baseUrl = "https://kakeibo.example.com",
            clientId = "kc_abc",
            redirectUri = "work.chromoly.kakeibo.ai:/oauth2redirect",
            challenge = "CHALLENGE",
            state = "STATE",
            scope = "ai:analyze journals:create",
        )
        assertTrue(url.startsWith("https://kakeibo.example.com/oauth/authorize?"))
        assertTrue(url.contains("code_challenge=CHALLENGE"))
        assertTrue(url.contains("code_challenge_method=S256"))
        assertTrue(url.contains("redirect_uri=work.chromoly.kakeibo.ai%3A%2Foauth2redirect"))
        assertTrue(url.contains("state=STATE"))
    }

    @Test
    fun `exchange sends the verifier form and parses tokens`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"access_token":"ikt_a","refresh_token":"ikr_r","expires_in":3600,
                   "token_type":"Bearer","scope":"ai:analyze journals:create"}"""
            )
        )
        val tokens = client.exchange(
            base, "kc_abc", "work.chromoly.kakeibo.ai:/oauth2redirect", "CODE", "VERIFIER",
        )
        assertEquals("ikt_a", tokens.accessToken)
        assertEquals("ikr_r", tokens.refreshToken)

        val request = server.takeRequest()
        assertEquals("/oauth/token", request.path)
        val body = request.body.readUtf8()
        assertTrue(body.contains("grant_type=authorization_code"))
        assertTrue(body.contains("code_verifier=VERIFIER"))
        assertEquals(
            "work.chromoly.kakeibo.ai:/oauth2redirect",
            URLDecoder.decode(body.substringAfter("redirect_uri=").substringBefore("&"), "UTF-8"),
        )
    }

    @Test
    fun `refresh sends the refresh grant`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setBody("""{"access_token":"ikt_b","expires_in":3600,"token_type":"Bearer"}""")
        )
        val tokens = client.refresh(base, "kc_abc", "ikr_r")
        assertEquals("ikt_b", tokens.accessToken)
        val body = server.takeRequest().body.readUtf8()
        assertTrue(body.contains("grant_type=refresh_token"))
        assertTrue(body.contains("refresh_token=ikr_r"))
    }

    @Test
    fun `tokens get an absolute expiry`() {
        val tokens = TokenResponse("a", "r", 3600).toTokens(nowMillis = 1_000)
        assertEquals(3_601_000, tokens.expiresAt)
    }
}
