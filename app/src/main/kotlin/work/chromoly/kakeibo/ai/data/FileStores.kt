package work.chromoly.kakeibo.ai.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import work.chromoly.kakeibo.ai.core.AccountItem
import work.chromoly.kakeibo.ai.core.Draft
import work.chromoly.kakeibo.ai.core.DraftCache
import work.chromoly.kakeibo.ai.core.ErrorRecord
import work.chromoly.kakeibo.ai.core.OutboxItem
import work.chromoly.kakeibo.ai.core.OutboxState
import work.chromoly.kakeibo.ai.core.OutboxStore
import java.io.File
import java.time.Instant
import java.util.UUID

@Serializable
private data class OutboxFile(
    val items: List<OutboxItem> = emptyList(),
    val errors: List<ErrorRecord> = emptyList(),
)

/**
 * 未送信キュー。画像は outbox/images/ に置き、JSON にはファイル名だけを持つ。
 * 送信中の状態は WorkManager が守るので、ここは「次の起動でも残る」ことだけ担う。
 */
class FileOutboxStore(
    root: File,
    private val nowIso: () -> String = { Instant.now().toString() },
    private val newId: () -> String = { UUID.randomUUID().toString() },
) : OutboxStore {

    private val jsonFile = File(root, "outbox.json")
    private val imagesDir = File(root, "images")
    private val mutex = Mutex()

    private val _items = MutableStateFlow<List<OutboxItem>>(emptyList())
    private val _errors = MutableStateFlow<List<ErrorRecord>>(emptyList())

    override val items: StateFlow<List<OutboxItem>> = _items
    override val errors: StateFlow<List<ErrorRecord>> = _errors

    override suspend fun load() {
        withContext(Dispatchers.IO) {
            imagesDir.mkdirs()
            val file = readJsonFile(jsonFile, OutboxFile())
            val fixed = file.items.map { item ->
                val missing = item.imageFile.isNotEmpty() && !File(imagesDir, item.imageFile).isFile
                if (missing && item.state == OutboxState.CAPTURED) {
                    item.copy(state = OutboxState.ERROR, lastError = "画像ファイルが見つかりません。")
                } else {
                    item
                }
            }
            _items.value = fixed
            _errors.value = file.errors
        }
    }

    override suspend fun addItem(image: ByteArray?, mime: String, comment: String): OutboxItem {
        val id = newId()
        val fileName = if (image != null) "$id.jpg" else ""
        if (image != null) {
            withContext(Dispatchers.IO) {
                imagesDir.mkdirs()
                File(imagesDir, fileName).writeBytes(image)
            }
        }
        val item = OutboxItem(
            id = id,
            createdAt = nowIso(),
            imageFile = fileName,
            mime = mime,
            comment = comment.take(500),
            state = OutboxState.CAPTURED,
        )
        mutex.withLock {
            _items.update { it + item }
            persist()
        }
        return item
    }

    override suspend fun update(item: OutboxItem) {
        mutex.withLock {
            _items.update { list -> list.map { if (it.id == item.id) item else it } }
            persist()
        }
    }

    override suspend fun remove(id: String) {
        mutex.withLock {
            val removed = _items.value.firstOrNull { it.id == id }
            _items.update { list -> list.filterNot { it.id == id } }
            if (removed != null && removed.imageFile.isNotEmpty()) {
                withContext(Dispatchers.IO) { File(imagesDir, removed.imageFile).delete() }
            }
            persist()
        }
    }

    override suspend fun image(name: String): ByteArray? {
        if (name.isEmpty()) return null
        return withContext(Dispatchers.IO) {
            runCatching { File(imagesDir, name).readBytes() }.getOrNull()
        }
    }

    override suspend fun addError(record: ErrorRecord) {
        mutex.withLock {
            val list = _errors.value
            val last = list.lastOrNull()
            val merged = if (
                last != null && !last.resolved && last.target == record.target &&
                last.kind == record.kind && last.message == record.message
            ) {
                list.dropLast(1) + last.copy(at = record.at, count = last.count + 1)
            } else {
                list + record
            }
            // 履歴は 200 件で頭打ち (古いものから捨てる)
            _errors.value = merged.takeLast(200)
            persist()
        }
    }

    override suspend fun resolveErrors(target: String) {
        mutex.withLock {
            _errors.update { list ->
                list.map { if (it.target == target && !it.resolved) it.copy(resolved = true) else it }
            }
            persist()
        }
    }

    override suspend fun clearErrors() {
        mutex.withLock {
            _errors.value = emptyList()
            persist()
        }
    }

    private fun persist() {
        writeJsonFile(jsonFile, OutboxFile(_items.value, _errors.value))
    }
}

class FileDraftCache(private val root: File) : DraftCache {

    private val jsonFile = File(root, "drafts.json")
    private val imagesDir = File(root, "images")
    private val mutex = Mutex()
    private val _drafts = MutableStateFlow<List<Draft>>(emptyList())

    override val drafts: StateFlow<List<Draft>> = _drafts

    override suspend fun load() {
        withContext(Dispatchers.IO) {
            imagesDir.mkdirs()
            _drafts.value = readJsonFile(jsonFile, emptyList<Draft>())
                .sortedByDescending { it.createdAt }
        }
    }

    /**
     * 一覧 API の応答は summary だけなので、同じ id の既存エントリが持つ
     * suggestions / comment / summary を引き継ぐ (開いた瞬間に編集内容が消えない)。
     */
    override suspend fun replaceAll(list: List<Draft>) {
        mutex.withLock {
            val existing = _drafts.value.associateBy { it.id }
            val merged = list.map { incoming ->
                val old = existing[incoming.id]
                if (old == null) {
                    incoming
                } else {
                    incoming.copy(
                        comment = incoming.comment.ifBlank { old.comment },
                        summary = incoming.summary ?: old.summary,
                        suggestions = incoming.suggestions ?: old.suggestions,
                    )
                }
            }.sortedByDescending { it.createdAt }
            _drafts.value = merged
            withContext(Dispatchers.IO) { writeJsonFile(jsonFile, merged) }
        }
    }

    override suspend fun put(draft: Draft) {
        mutex.withLock {
            val next = (_drafts.value.filterNot { it.id == draft.id } + draft)
                .sortedByDescending { it.createdAt }
            _drafts.value = next
            withContext(Dispatchers.IO) { writeJsonFile(jsonFile, next) }
        }
    }

    override suspend fun remove(id: Long) {
        mutex.withLock {
            _drafts.value = _drafts.value.filterNot { it.id == id }
            withContext(Dispatchers.IO) {
                writeJsonFile(jsonFile, _drafts.value)
                File(imagesDir, "$id.jpg").delete()
            }
        }
    }

    override suspend fun image(id: Long): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { File(imagesDir, "$id.jpg").readBytes() }.getOrNull()
    }

    override suspend fun putImage(id: Long, bytes: ByteArray) {
        withContext(Dispatchers.IO) {
            imagesDir.mkdirs()
            File(imagesDir, "$id.jpg").writeBytes(bytes)
        }
    }
}

/** 勘定科目は毎回取り直さず、最後に取れた一覧をオフラインでも使う。 */
class AccountStore(private val file: File) {
    private val mutex = Mutex()
    private val _accounts = MutableStateFlow<List<AccountItem>>(emptyList())
    val accounts: StateFlow<List<AccountItem>> = _accounts

    suspend fun load() {
        withContext(Dispatchers.IO) {
            _accounts.value = readJsonFile(file, emptyList<AccountItem>()).sortedBy { it.code }
        }
    }

    suspend fun replaceAll(list: List<AccountItem>) {
        mutex.withLock {
            val sorted = list.sortedBy { it.code }
            _accounts.value = sorted
            withContext(Dispatchers.IO) { writeJsonFile(file, sorted) }
        }
    }
}
