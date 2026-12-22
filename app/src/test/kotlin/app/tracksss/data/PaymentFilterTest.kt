package app.tracksss.data

import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import org.junit.Test

class PaymentFilterTest {
    private val zone = ZoneId.of("Asia/Kolkata")

    private fun item(id: Long, name: String, paise: Long, day: Int, hour: Int, account: String) = PaymentItem.from(
        PaymentEntity(
            id = id,
            amountPaise = paise,
            direction = Direction.DEBIT,
            kind = PaymentKind.NORMAL,
            occurredAt = ZonedDateTime.of(2026, 1, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli(),
            accountEnding = account,
            counterparty = name,
            reference = "REF$id",
            origin = PaymentOrigin.AUTOMATIC
        ),
        emptyMap()
    )

    private val items = listOf(
        item(1, "SWIGGY", 125_050, 1, 0, "1234"),
        item(2, "City Metro", 2_000, 31, 23, "1234"),
        item(3, "RAVI KUMAR", 50_000, 15, 12, "5678")
    )

    private fun find(filter: PaymentFilter) = items.filter { filter.matches(it, zone) }.map { it.id }

    @Test
    fun `an empty filter shows everything`() = assertEquals(listOf(1L, 2L, 3L), find(PaymentFilter()))

    @Test
    fun `searches names, amounts and references`() {
        assertEquals(listOf(2L), find(PaymentFilter("metro ")))
        assertEquals(listOf(3L), find(PaymentFilter("kumar ravi")))
        assertEquals(listOf(1L), find(PaymentFilter("1250.5")))
        assertEquals(listOf(1L), find(PaymentFilter("1,250")))
        assertEquals(listOf(3L), find(PaymentFilter("ref3")))
        assertEquals(emptyList(), find(PaymentFilter("metro ravi")))
    }

    @Test
    fun `a month includes its first and last hour in local time`() {
        assertEquals(listOf(1L, 2L, 3L), find(PaymentFilter(month = YearMonth.of(2026, 1))))
        assertEquals(emptyList(), find(PaymentFilter(month = YearMonth.of(2025, 12))))
    }

    @Test
    fun `filters combine`() {
        assertEquals(listOf(1L), find(PaymentFilter(category = BuiltInCategory.FOOD)))
        assertEquals(listOf(3L), find(PaymentFilter(onlyUncategorised = true)))
        assertEquals(listOf(2L), find(PaymentFilter(category = BuiltInCategory.TRAVEL, accountEnding = "1234")))
        assertEquals(emptyList(), find(PaymentFilter(category = BuiltInCategory.TRAVEL, accountEnding = "5678")))
    }
}
