package work.chromoly.kakeibo.ai.ui

import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter

private val DISPLAY = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
private val DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd")

/** サーバーの ISO 文字列 (Z 付き / 無し) を画面用に整える。 */
fun formatDateTime(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    // サーバーは UTC (Z 付き) で返す。端末のタイムゾーンに直して表示する。
    val utc = runCatching { OffsetDateTime.parse(raw).toInstant() }
        .recoverCatching { java.time.Instant.parse(raw) }
        .getOrNull()
    if (utc != null) {
        return utc.atZone(java.time.ZoneId.systemDefault()).format(DISPLAY)
    }
    val local = runCatching { LocalDateTime.parse(raw) }.getOrNull()
    return local?.format(DISPLAY) ?: raw.take(16).replace('T', ' ')
}

fun formatDate(raw: String?): String {
    if (raw.isNullOrBlank()) return ""
    val parsed = runCatching { java.time.LocalDate.parse(raw) }.getOrNull()
    return parsed?.format(DATE) ?: raw
}
