package app.tracksss.data

import app.tracksss.core.Money
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.test.assertEquals
import org.junit.Test

class MonthlySettlementTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val month = YearMonth.of(2026, 11)

    @Test
    fun carriesEarlierBalancesIncludesRepaymentsAndExcludesNextMonth() {
        val people = listOf(
            PersonBalance(1, "Mira", Money(999), null, null),
            PersonBalance(2, "Ravi", Money(0), null, null),
            PersonBalance(3, "Dev", Money(0), null, null),
            PersonBalance(4, "Tara", Money(0), null, null)
        )
        val result = monthlySettlements(
            month,
            people,
            listOf(
                entry(1, "2026-10-31", 5000),
                entry(1, "2026-11-01", 2000),
                entry(1, "2026-11-30", -3000),
                entry(1, "2026-12-01", -4000),
                entry(2, "2026-11-30", -9000),
                entry(3, "2026-11-29", 2000),
                entry(3, "2026-11-30", -2000),
                entry(4, "2026-12-01", 1200)
            ),
            zone
        )
        val byName = result.associateBy { it.person.name }
        assertEquals(setOf("Mira", "Ravi", "Dev"), byName.keys)
        assertEquals(Money(5000), byName.getValue("Mira").opening)
        assertEquals(Money(4000), byName.getValue("Mira").owedToYou)
        assertEquals(Money(9000), byName.getValue("Ravi").youOwe)
        assertEquals(Money(0), byName.getValue("Dev").closing)
    }

    private fun entry(person: Long, date: String, amount: Long) = LedgerEntryEntity(
        personId = person,
        paymentId = 1,
        amountPaise = amount,
        occurredAt = LocalDate.parse(date).atStartOfDay(zone).toInstant().toEpochMilli()
    )
}
