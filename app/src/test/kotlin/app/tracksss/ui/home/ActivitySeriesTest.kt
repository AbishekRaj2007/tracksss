package app.tracksss.ui.home

import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals

class ActivitySeriesTest {
    private val today = LocalDate.of(2026, 1, 4)
    private val month = YearMonth.from(today)

    private fun payment(daysAgo: Long, direction: Direction = Direction.DEBIT): PaymentItem {
        val at = today.minusDays(daysAgo).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val payment = PaymentEntity(
            id = daysAgo, amountPaise = 100, direction = direction, kind = PaymentKind.NORMAL,
            occurredAt = at, accountEnding = null, counterparty = null, reference = null, origin = PaymentOrigin.MANUAL
        )
        return PaymentItem.from(payment, emptyMap())
    }

    @Test
    fun rangesCrossYearAndExcludeLaterPayments() {
        val items = listOf(payment(0), payment(3, Direction.CREDIT), payment(6), payment(7), payment(400))
        val counts = listOf(1, 3, 2, 4, 4, 5)
        Period.entries.forEachIndexed { i, range ->
            val series = activitySeries(items, month, range, today)
            assertEquals(counts[i], series.payments.size)
            assertEquals(series.total.spent.paise, series.points.sumOf { it.spent.paise })
            assertEquals(series.total.received.paise, series.points.sumOf { it.received.paise })
        }
        val december = activitySeries(items, month.minusMonths(1), Period.MONTH, today)
        assertEquals(listOf(6L, 7L), december.payments.map { it.id })
    }

    @Test
    fun emptyAndSingleDaySeriesCanBeDrawn() {
        for (period in Period.entries) {
            val empty = activitySeries(emptyList(), month, period, today)
            assertEquals(0L, empty.total.spent.paise)
            assertEquals(0L, empty.points.first().received.paise)
        }
        assertEquals(100L, activitySeries(listOf(payment(0)), month, Period.ALL, today).points.single().spent.paise)
    }
}
