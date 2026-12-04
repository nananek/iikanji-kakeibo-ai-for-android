package work.chromoly.kakeibo.ai.core

import java.time.LocalDate
import java.time.format.DateTimeParseException

/** 下書き編集画面の 1 行 (借方か貸方の片方だけを持つ)。 */
data class FormLine(
    val accountCode: String,
    val accountName: String,
    val debit: Long = 0,
    val credit: Long = 0,
) {
    val hasAccount: Boolean get() = accountCode.isNotBlank()
    val isDebit: Boolean get() = debit > 0
    val amount: Long get() = if (debit > 0) debit else credit
}

/**
 * 編集可能な仕訳フォーム。純粋な Kotlin なので JVM テストで検証できる。
 */
data class JournalForm(
    val date: String,
    val description: String,
    val lines: List<FormLine>,
    val comment: String = "",
) {
    val totalDebit: Long get() = lines.sumOf { it.debit }
    val totalCredit: Long get() = lines.sumOf { it.credit }
    val isBalanced: Boolean
        get() = totalDebit == totalCredit && totalDebit > 0 &&
            lines.all { (it.debit > 0) != (it.credit > 0) }

    /** 表示用のエラー一覧 (空なら登録できる)。 */
    fun errors(): List<String> {
        val list = mutableListOf<String>()
        if (!isIsoDate(date)) list += "日付を YYYY-MM-DD で入力してください。"
        if (description.isBlank()) list += "摘要を入力してください。"
        if (lines.size < 2) list += "明細は 2 行以上必要です。"
        if (lines.any { !it.hasAccount }) list += "科目が未選択の行があります。"
        if (lines.any { (it.debit > 0) == (it.credit > 0) }) {
            list += "各行は借方か貸方のどちらか一方だけを入力してください。"
        }
        if (lines.any { it.amount < 0 }) list += "金額は 0 以上で入力してください。"
        if (!isBalanced) list += "借方と貸方の合計が一致していません。"
        return list
    }

    fun toPayload(draftId: Long?): JournalPayload = JournalPayload(
        date = date,
        description = description.trim(),
        lines = lines.map {
            JournalLine(accountCode = it.accountCode, debit = it.debit, credit = it.credit)
        },
        draftId = draftId,
    )

    companion object {
        fun isIsoDate(value: String): Boolean = try {
            LocalDate.parse(value)
            value.length == 10
        } catch (_: DateTimeParseException) {
            false
        }

        /** AI の仕訳案からフォームを作る。日付が無い案は [fallbackDate] を使う。 */
        fun fromSuggestion(
            suggestion: Suggestion,
            fallbackDate: String,
            comment: String = "",
        ): JournalForm = JournalForm(
            date = suggestion.date?.takeIf { isIsoDate(it) } ?: fallbackDate,
            description = suggestion.entryDescription,
            lines = suggestion.lines.map {
                FormLine(
                    accountCode = it.accountCode,
                    accountName = it.accountName,
                    debit = it.debit,
                    credit = it.credit,
                )
            },
            comment = comment,
        )
    }
}

/** 3 桁区切りの円表記 (ロケール非依存、テスト済み)。 */
fun formatYen(amount: Long): String {
    val negative = amount < 0
    val digits = Math.abs(amount).toString()
    val sb = StringBuilder()
    digits.forEachIndexed { index, c ->
        if (index > 0 && (digits.length - index) % 3 == 0) sb.append(',')
        sb.append(c)
    }
    return if (negative) "-¥$sb" else "¥$sb"
}

fun formatAmount(amount: Long): String {
    val negative = amount < 0
    val digits = Math.abs(amount).toString()
    val sb = StringBuilder()
    digits.forEachIndexed { index, c ->
        if (index > 0 && (digits.length - index) % 3 == 0) sb.append(',')
        sb.append(c)
    }
    return if (negative) "-$sb" else sb.toString()
}
