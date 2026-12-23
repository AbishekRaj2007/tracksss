package app.tracksss.data

import app.tracksss.core.Money
import java.time.YearMonth
import java.time.ZoneId

internal data class MonthlySettlement(
    val person: PersonBalance,
    val opening: Money,
    val added: Money,
    val reduced: Money
) {
    val closing: Money get() = opening + added - reduced
    val owedToYou: Money get() = Money(closing.paise.coerceAtLeast(0))
    val youOwe: Money get() = Money((-closing.paise).coerceAtLeast(0))
}

/** The ledger's net balance, carried forward and adjusted only by entries in the selected month. */
internal fun monthlySettlements(
    month: YearMonth,
    people: List<PersonBalance>,
    entries: List<LedgerEntryEntity>,
    zone: ZoneId = ZoneId.systemDefault()
): List<MonthlySettlement> {
    val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val entriesByPerson = entries.filter { it.occurredAt < end }.groupBy { it.personId }
    return people.mapNotNull { person ->
        var opening = Money(0)
        var added = Money(0)
        var reduced = Money(0)
        for (entry in entriesByPerson[person.id].orEmpty()) {
            val amount = Money(entry.amountPaise)
            when {
                entry.occurredAt < start -> opening += amount
                amount.paise > 0 -> added += amount
                else -> reduced -= amount
            }
        }
        if (opening.paise == 0L && added.paise == 0L && reduced.paise == 0L) {
            null
        } else {
            MonthlySettlement(person, opening, added, reduced)
        }
    }.sortedWith(compareBy({ it.closing.paise == 0L }, { it.person.name.lowercase() }))
}
