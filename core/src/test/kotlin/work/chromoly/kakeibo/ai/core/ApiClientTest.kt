package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApiClientTest {

    private lateinit var server: MockWebServer
    private lateinit var tokens: RecordingTokens
    private val http = OkHttpClient()

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        tokens = RecordingTokens()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(base: String = server.url("/").toString().trimEnd('/')) =
        KakeiboApiClient(base, tokens, http)

    @Test
    fun `analyze streams sse events and sends the idempotency key`() = runBlocking<Unit> {
        val sse = listOf(
            """{"stage":"accepted"}""",
            """{"stage":"thinking","detail":"解析中"}""",
            """{"stage":"done","ok":true,"draft_id":12,"suggestions":[{"title":"店","description":"","date":"2026-04-01","entry_description":"文房具","lines":[{"account_code":"6110","account_name":"消耗品費","debit_amount":1200,"credit_amount":0},{"account_code":"1010","account_name":"現金","debit_amount":0,"credit_amount":1200}]}]}""",
        ).joinToString("") { "data: $it\n\n" }
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(": keep-alive\n\n$sse")
        )
        val result = api().analyze(byteArrayOf(1, 2, 3), "image/jpeg", "会社の備品", "capture-1")

        assertEquals(12L, result.draftId)
        assertEquals(1, result.suggestions.size)
        assertEquals(1200L, result.suggestions[0].amount)

        val request = server.takeRequest()
        assertEquals("/api/v1/ai/analyze/stream", request.path)
        assertEquals("Bearer access-0", request.getHeader("Authorization"))
        assertEquals("capture-1", request.getHeader("Idempotency-Key"))
        assertEquals("text/event-stream", request.getHeader("Accept"))
        assertTrue(request.getHeader("Content-Type")!!.startsWith("multipart/form-data"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("会社の備品"))
        assertTrue(body.contains("filename=\"receipt.jpg\""))
    }

    @Test
    fun `analyze throws a permanent error from an sse error event`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"stage\":\"accepted\"}\n\ndata: {\"stage\":\"error\",\"detail\":\"AI API設定が未登録です。\",\"status\":400}\n\n")
        )
        try {
            api().analyze(byteArrayOf(1), "image/jpeg", "", "capture-2")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertFalse(e.transient)
            assertTrue(e.message!!.contains("AI API設定"))
        }
    }

    @Test
    fun `analyze treats a stream cut before done as transient`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"stage\":\"accepted\"}\n\n")
        )
        try {
            api().analyze(byteArrayOf(1), "image/jpeg", "", "capture-3")
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertTrue(e.transient)
        }
    }

    @Test
    fun `a 401 on the stream refreshes the token once and replays`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"切れました"}"""))
        server.enqueue(
            MockResponse().setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody("data: {\"stage\":\"done\",\"ok\":true,\"draft_id\":5,\"suggestions\":[]}\n\n")
        )
        val result = api().analyze(byteArrayOf(1), "image/jpeg", "", "capture-4")
        assertEquals(5L, result.draftId)
        assertEquals(2, tokens.calls)
        server.takeRequest()
        val replayed = server.takeRequest()
        assertEquals("Bearer access-1", replayed.getHeader("Authorization"))
        assertEquals("capture-4", replayed.getHeader("Idempotency-Key"))
    }

    @Test
    fun `listDrafts requests analyzed drafts and parses the summary`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"ok":true,"drafts":[{"id":3,"status":"analyzed","comment":"","created_at":"2026-04-01T00:00:00",
                   "summary":{"title":"スーパー","date":"2026-04-01","description":"食料品","amount":2500,"suggestion_count":2}}],
                   "total":1,"page":1,"per_page":100}"""
            )
        )
        val list = api().listDrafts()
        assertEquals(1, list.total)
        assertEquals("スーパー", list.drafts[0].summary?.title)
        assertEquals(2, list.drafts[0].summary?.suggestionCount)

        val request = server.takeRequest()
        assertEquals("/api/v1/ai/drafts?status=analyzed&per_page=100", request.path)
    }

    @Test
    fun `getDraft unwraps the draft envelope`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"ok":true,"draft":{"id":7,"status":"analyzed","comment":"メモ","created_at":"2026-04-01T00:00:00",
                   "suggestions":[{"title":"t","description":"","date":"2026-04-01","entry_description":"d","lines":[]}]}}"""
            )
        )
        val draft = api().getDraft(7)
        assertEquals(7L, draft.id)
        assertEquals("メモ", draft.comment)
        assertEquals(1, draft.suggestions?.size)
    }

    @Test
    fun `createJournal sends json with draft id and source`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(201).setBody("""{"ok":true,"id":91,"entry_number":91}""")
        )
        val created = api().createJournal(
            JournalPayload(
                date = "2026-04-01",
                description = "文房具",
                lines = listOf(
                    JournalLine("6110", debit = 500),
                    JournalLine("1010", credit = 500),
                ),
                draftId = 5,
            ),
            idempotencyKey = "draft-5",
        )
        assertEquals(91, created.entryNumber)

        val request = server.takeRequest()
        assertEquals("/api/v1/journals", request.path)
        assertEquals("draft-5", request.getHeader("Idempotency-Key"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("\"draft_id\":5"))
        assertTrue(body.contains("\"source\":\"ai_receipt\""))
        assertTrue(body.contains("\"account_code\":\"6110\""))
    }

    @Test
    fun `a 401 refreshes the token once and replays the request`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"切れました"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"ok":true,"accounts":[]}"""))

        val accounts = api().listAccounts()
        assertTrue(accounts.isEmpty())
        assertEquals(2, tokens.calls)
        assertTrue("2 回目は強制リフレッシュ", tokens.forced[1])

        server.takeRequest()
        val replayed = server.takeRequest()
        assertEquals("Bearer access-1", replayed.getHeader("Authorization"))
    }

    @Test
    fun `a 403 surfaces the server message and is permanent`() = runBlocking<Unit> {
        server.enqueue(
            MockResponse().setResponseCode(403)
                .setBody("""{"error":"このトークンには ai:analyze 権限がありません。"}""")
        )
        try {
            api().listDrafts()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertEquals(403, e.status)
            assertFalse(e.transient)
            assertTrue(e.message!!.contains("ai:analyze"))
        }
    }

    @Test
    fun `a 500 is transient`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(500).setBody("""{"error":"boom"}"""))
        try {
            api().listDrafts()
            fail("expected ApiException")
        } catch (e: ApiException) {
            assertTrue(e.transient)
        }
    }

    @Test
    fun `draftImage asks for a thumbnail`() = runBlocking<Unit> {
        server.enqueue(MockResponse().setResponseCode(200).setBody("PNGDATA"))
        val bytes = api().draftImage(9, thumb = true)
        assertEquals("PNGDATA", bytes.toString(Charsets.UTF_8))
        assertEquals("/api/v1/ai/drafts/9/image?size=thumb", server.takeRequest().path)
    }

    @Test
    fun `server url normalization accepts bare hosts and strips a trailing slash`() {
        assertEquals("https://example.com", normalizeServerUrl("example.com"))
        assertEquals("https://example.com", normalizeServerUrl("https://example.com/"))
        assertEquals("http://192.168.1.10:5000", normalizeServerUrl("http://192.168.1.10:5000/"))
        assertEquals(null, normalizeServerUrl("   "))
    }

    private class RecordingTokens : TokenProvider {
        var calls = 0
        val forced = mutableListOf<Boolean>()

        override suspend fun accessToken(forceRefresh: Boolean): String {
            forced += forceRefresh
            return "access-${calls++}"
        }
    }
}
