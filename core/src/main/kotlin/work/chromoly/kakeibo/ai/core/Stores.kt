package work.chromoly.kakeibo.ai.core

import kotlinx.coroutines.flow.StateFlow

/** 未送信キュー (撮影済み・登録待ち・失敗) と送信エラー履歴。 */
interface OutboxStore {
    val items: StateFlow<List<OutboxItem>>
    val errors: StateFlow<List<ErrorRecord>>

    /** ディスクから読み直す (プロセス起動時)。 */
    suspend fun load()

    suspend fun addItem(image: ByteArray?, mime: String, comment: String): OutboxItem
    suspend fun update(item: OutboxItem)
    suspend fun remove(id: String)
    suspend fun image(name: String): ByteArray?

    suspend fun addError(record: ErrorRecord)
    suspend fun resolveErrors(target: String)
    suspend fun clearErrors()
}

/** AI 下書きのローカル写し (オフラインで一覧・編集するため)。 */
interface DraftCache {
    val drafts: StateFlow<List<Draft>>

    suspend fun load()
    suspend fun replaceAll(list: List<Draft>)
    suspend fun put(draft: Draft)
    suspend fun remove(id: Long)
    suspend fun image(id: Long): ByteArray?
    suspend fun putImage(id: Long, bytes: ByteArray)
}

interface SettingsStore {
    val settings: StateFlow<AppSettings>
    suspend fun load()
    suspend fun update(transform: (AppSettings) -> AppSettings)
}

interface TokenStore {
    suspend fun read(): Tokens?
    suspend fun write(tokens: Tokens)
    suspend fun clear()
}
