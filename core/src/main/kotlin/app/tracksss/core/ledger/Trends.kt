package app.tracksss.core.ledger

import java.time.LocalDateTime
import java.time.YearMonth

/** @property at in the phone's time zone, which decides the month it belongs to. */
data class DatedItem(val at: LocalDateTime, val item: LedgerItem) {
    val month: YearMonth get() = YearMonth.from(at)
}

data class MonthTotals(val month: YearMonth, val totals: Totals)

/** Up to [count] months ending with [last], oldest first. Starts at the first payment, and empty months count as zero. */
fun monthlyTotals(items: List<DatedItem>, last: YearMonth, count: Int): List<MonthTotals> {
    val byMonth = items.groupBy({ it.month }, { it.item })
    val first = byMonth.keys.minOrNull() ?: return emptyList()
    return generateSequence(last) { it.minusMonths(1) }
        .takeWhile { it >= first }
        .take(count)
        .map { MonthTotals(it, totalsOf(byMonth[it].orEmpty())) }
        .toList()
        .reversed()
}

/**
 * What to compare [month] with: the month before it, or null when nothing was recorded that far back. A month that
 * isn't over is compared with the same days of the month before, or it would always look cheaper.
 */
fun totalsBefore(items: List<DatedItem>, month: YearMonth, now: LocalDateTime): Totals? {
    val before = month.minusMonths(1)
    val first = items.minOfOrNull { it.month } ?: return null
    if (before < first) return null
    val lastDay = if (month == YearMonth.from(now)) now.dayOfMonth else before.lengthOfMonth()
    return totalsOf(items.filter { it.month == before && it.at.dayOfMonth <= lastDay }.map { it.item })
}
