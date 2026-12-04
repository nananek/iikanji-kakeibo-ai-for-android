package work.chromoly.kakeibo.ai.data

import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.core.DraftSummary
import work.chromoly.kakeibo.ai.core.ErrorKind
import work.chromoly.kakeibo.ai.core.ErrorRecord
import work.chromoly.kakeibo.ai.core.OutboxState
import work.chromoly.kakeibo.ai.core.Suggestion
import java.io.File
import java.nio.file.Files

class FileStoresTest {

    private val root: File = Files.createTempDirectory("kakeibo-ai-test").toFile()

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun outbox() = FileOutboxStore(File(root, "outbox"))

    @Test
    fun `a captured item survives a restart with its image`() = runBlocking<Unit> {
        val first = outbox()
        first.load()
        val item = first.addItem(byteArrayOf(1, 2, 3), "image/jpeg", "メモ")
        assertEquals(OutboxState.CAPTURED, item.state)
        assertNotNull(first.image(item.imageFile))

        val second = outbox()
        second.load()
        val restored = second.items.value.single()
        assertEquals(item.id, restored.id)
        assertEquals("メモ", restored.comment)
        assertEquals(3, second.image(restored.imageFile)?.size)
    }

    @Test
    fun `removing an item deletes its image`() = runBlocking<Unit> {
        val store = outbox()
        store.load()
        val item = store.addItem(byteArrayOf(9), "image/jpeg", "")
        store.remove(item.id)
        assertTrue(store.items.value.isEmpty())
        assertNull(store.image(item.imageFile))
    }

    @Test
    fun `a missing image at load becomes an error item, not a silent drop`() = runBlocking<Unit> {
        val store = outbox()
        store.load()
        val item = store.addItem(byteArrayOf(9), "image/jpeg", "")
        File(File(File(root, "outbox"), "images"), item.imageFile).delete()

        val reloaded = outbox()
        reloaded.load()
        assertEquals(OutboxState.ERROR, reloaded.items.value.single().state)
    }

    @Test
    fun `repeated identical errors collapse into one with a count`() = runBlocking<Unit> {
        val store = outbox()
        store.load()
        repeat(3) { i ->
            store.addError(
                ErrorRecord(
                    id = "e$i", at = "2026-04-01T00:0$i:00Z", kind = ErrorKind.ANALYZE,
                    target = "item-1", message = "HTTP 503", transient = true,
                )
            )
        }
        assertEquals(1, store.errors.value.size)
        assertEquals(3, store.errors.value.single().count)
    }

    @Test
    fun `resolving marks only the target errors`() = runBlocking<Unit> {
        val store = outbox()
        store.load()
        store.addError(ErrorRecord("a", "t", ErrorKind.SUBMIT, "item-1", message = "x"))
        store.addError(ErrorRecord("b", "t", ErrorKind.SUBMIT, "item-2", message = "x"))
        store.resolveErrors("item-1")
        assertEquals(1, store.errors.value.count { it.resolved })
        assertEquals("item-2", store.errors.value.single { !it.resolved }.target)
    }

    @Test
    fun `draft list refresh keeps cached suggestions and comment`() = runBlocking<Unit> {
        val cache = FileDraftCache(File(root, "drafts"))
        cache.load()
        val cached = Draft(
            id = 5, comment = "手元のメモ", createdAt = "2026-04-01T00:00:00Z",
            summary = DraftSummary(title = "店", amount = 500, suggestionCount = 2),
            suggestions = listOf(Suggestion(title = "店", date = "2026-04-01", entryDescription = "文房具")),
        )
        cache.put(cached)

        // 一覧 API は summary だけを返す
        cache.replaceAll(
            listOf(Draft(id = 5, comment = "", createdAt = "2026-04-01T00:00:00Z", summary = null, suggestions = null))
        )

        val merged = cache.drafts.value.single()
        assertEquals("手元のメモ", merged.comment)
        assertEquals(2, merged.summary?.suggestionCount)
        assertEquals(1, merged.suggestions?.size)
    }

    @Test
    fun `draft images are stored per draft id and removed with the draft`() = runBlocking<Unit> {
        val cache = FileDraftCache(File(root, "drafts"))
        cache.load()
        cache.put(Draft(id = 8, createdAt = "2026-04-01T00:00:00Z"))
        cache.putImage(8, byteArrayOf(7, 7))
        assertEquals(2, cache.image(8)?.size)

        cache.remove(8)
        assertTrue(cache.drafts.value.isEmpty())
        assertNull(cache.image(8))
    }

    @Test
    fun `drafts survive a restart`() = runBlocking<Unit> {
        val first = FileDraftCache(File(root, "drafts"))
        first.load()
        first.put(Draft(id = 3, createdAt = "2026-04-02T00:00:00Z"))

        val second = FileDraftCache(File(root, "drafts"))
        second.load()
        assertEquals(3L, second.drafts.value.single().id)
    }
}
