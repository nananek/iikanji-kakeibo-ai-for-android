package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val NOW = "2026-04-01T09:00:00Z"

private val SAMPLE_SUGGESTION = Suggestion(
    title = "スーパー",
    date = "2026-04-01",
    entryDescription = "食料品",
    lines = listOf(
        SuggestionLine("6110", "消耗品費", debit = 2_500),
        SuggestionLine("1010", "現金", credit = 2_500),
    ),
)

class FakeOutbox : OutboxStore {
    private val _items = MutableStateFlow<List<OutboxItem>>(emptyList())
    private val _errors = MutableStateFlow<List<ErrorRecord>>(emptyList())
    private val images = mutableMapOf<String, ByteArray>()
    private var sequence = 0

    override val items: StateFlow<List<OutboxItem>> = _items
    override val errors: StateFlow<List<ErrorRecord>> = _errors

    override suspend fun load() = Unit

    override suspend fun addItem(image: ByteArray?, mime: String, comment: String): OutboxItem {
        sequence += 1
        val id = "item-$sequence"
        val file = if (image != null) "$id.jpg" else ""
        if (image != null) images[file] = image
        val item = OutboxItem(
            id = id, createdAt = NOW, imageFile = file, mime = mime,
            comment = comment, state = OutboxState.CAPTURED,
        )
        _items.update { it + item }
        return item
    }

    override suspend fun update(item: OutboxItem) {
        _items.update { list -> list.map { if (it.id == item.id) item else it } }
    }

    override suspend fun remove(id: String) {
        val item = _items.value.firstOrNull { it.id == id }
        _items.update { list -> list.filterNot { it.id == id } }
        item?.let { images.remove(it.imageFile) }
    }

    override suspend fun image(name: String): ByteArray? = images[name]

    override suspend fun addError(record: ErrorRecord) {
        _errors.update { it + record }
    }

    override suspend fun resolveErrors(target: String) {
        _errors.update { list -> list.map { if (it.target == target) it.copy(resolved = true) else it } }
    }

    override suspend fun clearErrors() {
        _errors.update { emptyList() }
    }
}

class FakeDrafts : DraftCache {
    private val _drafts = MutableStateFlow<List<Draft>>(emptyList())
    private val images = mutableMapOf<Long, ByteArray>()

    override val drafts: StateFlow<List<Draft>> = _drafts

    override suspend fun load() = Unit

    override suspend fun replaceAll(list: List<Draft>) {
        _drafts.update { list }
    }

    override suspend fun put(draft: Draft) {
        _drafts.update { list -> list.filterNot { it.id == draft.id } + draft }
    }

    override suspend fun remove(id: Long) {
        _drafts.update { list -> list.filterNot { it.id == id } }
        images.remove(id)
    }

    override suspend fun image(id: Long): ByteArray? = images[id]

    override suspend fun putImage(id: Long, bytes: ByteArray) {
        images[id] = bytes
    }
}

class FakeApi : KakeiboApi {
    var analyzeError: Throwable? = null
    var submitError: Throwable? = null
    var analyzeCalls = 0
    var submitCalls = 0
    var nextDraftId = 100L
    var lastPayload: JournalPayload? = null
    var analyzeKeys = mutableListOf<String>()
    var submitKeys = mutableListOf<String>()

    override suspend fun analyze(
        image: ByteArray,
        mime: String,
        comment: String,
        idempotencyKey: String,
    ): AnalyzeResult {
        analyzeCalls += 1
        analyzeKeys += idempotencyKey
        analyzeError?.let { throw it }
        return AnalyzeResult(nextDraftId++, listOf(SAMPLE_SUGGESTION))
    }

    override suspend fun listDrafts(): DraftList = DraftList()
    override suspend fun getDraft(id: Long): Draft = Draft(id = id)
    override suspend fun deleteDraft(id: Long) = Unit

    override suspend fun createJournal(
        payload: JournalPayload,
        idempotencyKey: String,
    ): CreatedJournal {
        submitCalls += 1
        submitKeys += idempotencyKey
        lastPayload = payload
        submitError?.let { throw it }
        return CreatedJournal(id = 1, entryNumber = 1)
    }

    override suspend fun listAccounts(): List<AccountItem> = emptyList()
    override suspend fun draftImage(id: Long, thumb: Boolean): ByteArray = ByteArray(0)
}

class SyncEngineTest {

    private fun engine(outbox: FakeOutbox, drafts: FakeDrafts, api: FakeApi) =
        SyncEngine(outbox, drafts, api, nowIso = { NOW }, newId = { "err-${System.nanoTime()}" })

    @Test
    fun `a captured receipt is analyzed and lands in the draft cache`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi()
        outbox.addItem(byteArrayOf(1, 2, 3), "image/jpeg", "レシート")

        val report = engine(outbox, drafts, api).run()

        assertEquals(1, report.analyzed)
        assertTrue(outbox.items.value.isEmpty())
        assertEquals(1, drafts.drafts.value.size)
        assertEquals(100L, drafts.drafts.value[0].id)
        assertNotNull(drafts.image(100L))
        assertEquals(listOf("item-1"), api.analyzeKeys)
    }

    @Test
    fun `a permanent analyze failure marks the item as an error`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi().apply {
            analyzeError = ApiException("AI API設定が未登録です。", 400, transient = false)
        }
        outbox.addItem(byteArrayOf(1), "image/jpeg", "")

        val report = engine(outbox, drafts, api).run()

        assertEquals(1, report.failed)
        assertEquals(OutboxState.ERROR, outbox.items.value.single().state)
        assertEquals(1, outbox.errors.value.size)
        assertFalse(outbox.errors.value[0].transient)
        assertEquals(1, outbox.items.value.single().attempts)
    }

    @Test
    fun `a transient failure keeps the receipt queued for the next wifi window`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi().apply { analyzeError = ApiException("サーバーエラー (HTTP 503)", 503, true) }
        outbox.addItem(byteArrayOf(1), "image/jpeg", "")

        val report = engine(outbox, drafts, api).run()

        assertEquals(0, report.failed)
        assertEquals(OutboxState.CAPTURED, outbox.items.value.single().state)
        assertEquals(1, outbox.items.value.single().attempts)
        assertTrue(outbox.errors.value.single().transient)
        assertTrue(drafts.drafts.value.isEmpty())
    }

    @Test
    fun `a queued submission becomes a journal and clears the cached draft`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi()
        drafts.put(Draft(id = 55, suggestions = listOf(SAMPLE_SUGGESTION)))
        val item = outbox.addItem(byteArrayOf(1), "image/jpeg", "")
        outbox.update(
            item.copy(
                state = OutboxState.NEEDS_SEND,
                draftId = 55,
                payload = JournalForm.fromSuggestion(SAMPLE_SUGGESTION, "2026-04-01")
                    .toPayload(55),
            )
        )

        val report = engine(outbox, drafts, api).run()

        assertEquals(1, report.submitted)
        assertTrue(outbox.items.value.isEmpty())
        assertTrue(drafts.drafts.value.isEmpty())
        assertEquals(55L, api.lastPayload?.draftId)
        assertEquals(listOf("draft-55"), api.submitKeys)
    }

    @Test
    fun `a permanent submit failure stays visible as an error`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi().apply { submitError = ApiException("date は必須です。", 400, false) }
        val item = outbox.addItem(byteArrayOf(1), "image/jpeg", "")
        outbox.update(
            item.copy(
                state = OutboxState.NEEDS_SEND,
                payload = JournalForm.fromSuggestion(SAMPLE_SUGGESTION, "2026-04-01").toPayload(null),
            )
        )

        engine(outbox, drafts, api).run()

        assertEquals(OutboxState.ERROR, outbox.items.value.single().state)
        assertEquals(ErrorKind.SUBMIT, outbox.errors.value.single().kind)
    }

    @Test
    fun `a logged-out run records one auth error and processes nothing else`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi().apply { analyzeError = NotLoggedInException() }
        outbox.addItem(byteArrayOf(1), "image/jpeg", "")
        outbox.addItem(byteArrayOf(2), "image/jpeg", "")

        val report = engine(outbox, drafts, api).run()

        assertEquals(1, report.permissionErrors)
        assertEquals(1, outbox.errors.value.size)
        assertEquals(ErrorKind.AUTH, outbox.errors.value.single().kind)
        assertEquals(2, outbox.items.value.size)
    }

    @Test
    fun `error items are not retried until the user requeues them`() = runBlocking<Unit> {
        val outbox = FakeOutbox()
        val drafts = FakeDrafts()
        val api = FakeApi()
        val item = outbox.addItem(byteArrayOf(1), "image/jpeg", "")
        outbox.update(item.copy(state = OutboxState.ERROR))

        val report = engine(outbox, drafts, api).run()

        assertEquals(0, api.analyzeCalls)
        assertEquals(0, report.failed)
        assertNull(report.firstError)
    }
}
