package work.chromoly.kakeibo.ai.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JournalFormTest {

    private fun form(date: String = "2026-04-01", description: String = "文房具") = JournalForm(
        date = date,
        description = description,
        lines = listOf(
            FormLine("6110", "消耗品費", debit = 1_200),
            FormLine("1010", "現金", credit = 1_200),
        ),
    )

    @Test
    fun `balanced form has no errors`() {
        assertEquals(emptyList<String>(), form().errors())
        assertTrue(form().isBalanced)
    }

    @Test
    fun `unbalanced form is rejected`() {
        val f = form().let { it.copy(lines = listOf(FormLine("6110", "消耗品費", debit = 1_200), FormLine("1010", "現金", credit = 1_000))) }
        assertFalse(f.isBalanced)
        assertTrue(f.errors().any { it.contains("一致していません") })
    }

    @Test
    fun `a line with both sides filled is rejected`() {
        val f = form().let { it.copy(lines = listOf(FormLine("6110", "消耗品費", 100, 100), FormLine("1010", "現金", 0, 0))) }
        assertTrue(f.errors().any { it.contains("どちらか一方") })
    }

    @Test
    fun `missing account and blank description are reported`() {
        val f = JournalForm("2026-13-01", "", listOf(FormLine("", "", debit = 0)))
        val errors = f.errors()
        assertTrue(errors.any { it.contains("日付") })
        assertTrue(errors.any { it.contains("摘要") })
        assertTrue(errors.any { it.contains("科目") })
        assertTrue(errors.any { it.contains("2 行以上") })
    }

    @Test
    fun `suggestion becomes a form and falls back to today`() {
        val suggestion = Suggestion(
            title = "ドラッグストア",
            date = null,
            entryDescription = "洗剤",
            lines = listOf(
                SuggestionLine("6110", "消耗品費", debit = 980),
                SuggestionLine("1020", "普通預金", credit = 980),
            ),
        )
        val f = JournalForm.fromSuggestion(suggestion, fallbackDate = "2026-04-02")
        assertEquals("2026-04-02", f.date)
        assertEquals("洗剤", f.description)
        assertTrue(f.isBalanced)
        assertEquals(2, f.lines.size)
    }

    @Test
    fun `payload carries the draft id and source`() {
        val payload = form().toPayload(draftId = 42)
        assertEquals(42L, payload.draftId)
        assertEquals("ai_receipt", payload.source)
        assertEquals(1_200, payload.lines.first().debit)
    }

    @Test
    fun `yen formatting groups thousands`() {
        assertEquals("¥0", formatYen(0))
        assertEquals("¥980", formatYen(980))
        assertEquals("¥1,234,567", formatYen(1_234_567))
        assertEquals("-¥1,000", formatYen(-1000))
        assertEquals("1,000", formatAmount(1000))
    }
}
