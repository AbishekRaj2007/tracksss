package app.tracksss.core.ledger

import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import java.time.LocalDateTime
import java.time.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TrendsTest {
    private fun paid(month: Int, day: Int, rupees: Long, category: Category = BuiltInCategory.FOOD, year: Int = 2026) =
        DatedItem(
            LocalDateTime.of(year, month, day, 12, 0),
            LedgerItem(Money(rupees * 100), Direction.DEBIT, PaymentKind.NORMAL, category, false)
        )

    private val december = YearMonth.of(2026, 12)

    private fun spent(items: List<DatedItem>, count: Int = 12) =
        monthlyTotals(items, december, count).associate { it.month.monthValue to it.totals.spent.paise / 100 }

    @Test
    fun `months without payments are shown as zero, oldest first`() {
        val months = spent(listOf(paid(9, 1, 100), paid(12, 5, 300), paid(9, 30, 50)))
        assertEquals(listOf(9 to 150L, 10 to 0L, 11 to 0L, 12 to 300L), months.toList())
    }

    @Test
    fun `only the last months are shown, across a new year`() {
        val items = listOf(paid(11, 1, 9, year = 2025), paid(1, 1, 5), paid(12, 1, 7))
        assertEquals(listOf(11 to 0L, 12 to 7L), spent(items, 2).toList())
        val january = monthlyTotals(items, YearMonth.of(2026, 1), 3).map { it.month }
        assertEquals(listOf(YearMonth.of(2025, 11), YearMonth.of(2025, 12), YearMonth.of(2026, 1)), january)
    }

    @Test
    fun `nothing recorded gives no months`() = assertEquals(emptyList(), monthlyTotals(emptyList(), december, 12))

    @Test
    fun `a finished month is compared with the whole month before`() {
        val items = listOf(paid(10, 2, 100), paid(10, 30, 200), paid(11, 1, 50))
        val before = totalsBefore(items, YearMonth.of(2026, 11), LocalDateTime.of(2026, 12, 5, 9, 0))
        assertEquals(Money(30_000), before?.spent)
    }

    @Test
    fun `the current month is compared with the same days of the month before`() {
        val items = listOf(paid(11, 2, 100), paid(11, 5, 40), paid(11, 30, 200), paid(12, 1, 50))
        val before = totalsBefore(items, december, LocalDateTime.of(2026, 12, 5, 9, 0))
        assertEquals(Money(14_000), before?.spent)
    }

    @Test
    fun `the first month has nothing to compare with`() {
        assertNull(totalsBefore(listOf(paid(12, 1, 50)), december, LocalDateTime.of(2026, 12, 5, 9, 0)))
        assertNull(totalsBefore(emptyList(), december, LocalDateTime.of(2026, 12, 5, 9, 0)))
    }
}
