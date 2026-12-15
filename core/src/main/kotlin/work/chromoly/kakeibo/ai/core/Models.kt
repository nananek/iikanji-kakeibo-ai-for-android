package work.chromoly.kakeibo.ai.core

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** サーバー (Flask API) と JSON ファイルの両方で使う設定。 */
val AppJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    prettyPrint = false
}

// ---------------------------------------------------------------- 仕訳案

@Serializable
data class SuggestionLine(
    @SerialName("account_code") val accountCode: String = "",
    @SerialName("account_name") val accountName: String = "",
    @SerialName("debit_amount") val debit: Long = 0,
    @SerialName("credit_amount") val credit: Long = 0,
) {
    val amount: Long get() = if (debit > 0) debit else credit
    val isDebit: Boolean get() = debit > 0
}

@Serializable
data class Suggestion(
    val title: String = "",
    val description: String = "",
    val date: String? = null,
    @SerialName("entry_description") val entryDescription: String = "",
    val lines: List<SuggestionLine> = emptyList(),
) {
    val amount: Long get() = lines.sumOf { it.debit }
}

@Serializable
data class AnalyzeResult(
    @SerialName("draft_id") val draftId: Long,
    val suggestions: List<Suggestion> = emptyList(),
)

// ---------------------------------------------------------------- 下書き

@Serializable
data class DraftSummary(
    val title: String = "",
    val date: String = "",
    val description: String = "",
    val amount: Long = 0,
    @SerialName("suggestion_count") val suggestionCount: Int = 0,
)

@Serializable
data class Draft(
    val id: Long,
    val status: String = "analyzed",
    val comment: String = "",
    @SerialName("created_at") val createdAt: String = "",
    val summary: DraftSummary? = null,
    val suggestions: List<Suggestion>? = null,
) {
    val isDone: Boolean get() = status == "done"
}

@Serializable
data class DraftList(
    val drafts: List<Draft> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    @SerialName("per_page") val perPage: Int = 50,
)

fun summarize(suggestions: List<Suggestion>): DraftSummary? {
    val first = suggestions.firstOrNull() ?: return null
    return DraftSummary(
        title = first.title,
        date = first.date.orEmpty(),
        description = first.entryDescription,
        amount = first.amount,
        suggestionCount = suggestions.size,
    )
}

// ---------------------------------------------------------------- 勘定科目

@Serializable
data class AccountItem(
    val code: String,
    val name: String,
    @SerialName("type_code") val typeCode: String? = null,
    @SerialName("type_name") val typeName: String? = null,
    @SerialName("normal_balance") val normalBalance: String? = null,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("system_role") val systemRole: String? = null,
) {
    /** 借方に置くのが自然な科目 (資産・費用)。 */
    val isDebitSide: Boolean get() = normalBalance == "debit"
}

@Serializable
data class AccountList(val accounts: List<AccountItem> = emptyList())

// ---------------------------------------------------------------- 仕訳登録

@Serializable
data class JournalLine(
    @SerialName("account_code") val accountCode: String,
    val debit: Long = 0,
    val credit: Long = 0,
)

@Serializable
data class JournalPayload(
    val date: String,
    val description: String,
    val lines: List<JournalLine>,
    val source: String = "ai_receipt",
    @SerialName("draft_id") val draftId: Long? = null,
)

/**
 * 仕訳登録の Idempotency-Key。同じ下書きなら再送でも同じ値にして、
 * サーバー側で二重登録を畳んでもらう。
 */
fun journalIdempotencyKey(draftId: Long): String = "draft-$draftId"

@Serializable
data class CreatedJournal(
    val id: Long = 0,
    @SerialName("entry_number") val entryNumber: Int = 0,
)

// ---------------------------------------------------------------- 未送信

@Serializable
enum class OutboxState {
    /** 撮影済み・AI 解析待ち (アップロード前) */
    CAPTURED,

    /** 内容確定・仕訳登録待ち */
    NEEDS_SEND,

    /** 恒久的な失敗。利用者の操作が要る */
    ERROR,
}

@Serializable
data class OutboxItem(
    val id: String,
    val createdAt: String,
    val imageFile: String,
    val mime: String = "image/jpeg",
    val comment: String = "",
    val state: OutboxState,
    val draftId: Long? = null,
    val suggestions: List<Suggestion> = emptyList(),
    val payload: JournalPayload? = null,
    val lastError: String? = null,
    val attempts: Int = 0,
) {
    val title: String
        get() = payload?.description
            ?: suggestions.firstOrNull()?.entryDescription
            ?: comment.ifBlank { "領収書" }

    val amount: Long
        get() = payload?.lines?.sumOf { it.debit } ?: suggestions.firstOrNull()?.amount ?: 0
}

@Serializable
enum class ErrorKind { ANALYZE, SUBMIT, AUTH, SYNC }

@Serializable
data class ErrorRecord(
    val id: String,
    val at: String,
    val kind: ErrorKind,
    /** OutboxItem.id か Draft.id の文字列 */
    val target: String,
    val status: Int? = null,
    val message: String,
    val transient: Boolean = false,
    val count: Int = 1,
    val resolved: Boolean = false,
)

// ---------------------------------------------------------------- 設定

@Serializable
data class AppSettings(
    val serverUrl: String = "",
    val wifiOnly: Boolean = true,
    val clientId: String = "",
    val displayName: String = "",
    /** 解析完了時に端末の通知を出す */
    val notifyOnComplete: Boolean = true,
    /** ログイン中だけ使う PKCE の一時値 (プロセスが殺されても戻れるように保存する) */
    val pendingVerifier: String = "",
    val pendingState: String = "",
)

@Serializable
data class Tokens(
    val accessToken: String,
    val refreshToken: String? = null,
    /** epoch milliseconds */
    val expiresAt: Long = 0,
    val scope: String? = null,
)

// ---------------------------------------------------------------- 同期結果

data class SyncReport(
    var analyzed: Int = 0,
    var submitted: Int = 0,
    var failed: Int = 0,
    var permissionErrors: Int = 0,
    var firstError: String? = null,
) {
    val didSomething: Boolean get() = analyzed > 0 || submitted > 0
}
