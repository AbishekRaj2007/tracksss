package app.tracksss.data

import app.tracksss.core.Money
import java.time.YearMonth
import java.time.ZoneId

internal data class MonthlySettlement(val person: PersonBalance, val opening: Money, val activity: List<LoanEntry>) {
    val closing: Money = activity.fold(opening) { balance, loan -> balance + Money(loan.entry.amountPaise) }
    val owedToYou: Money get() = Money(closing.paise.coerceAtLeast(0))
    val youOwe: Money get() = Money((-closing.paise).coerceAtLeast(0))
}

/** The ledger's net balance, carried forward and adjusted only by entries in the selected month. */
internal fun monthlySettlements(
    month: YearMonth,
    people: List<PersonBalance>,
    entries: List<LoanEntry>,
    zone: ZoneId = ZoneId.systemDefault()
): List<MonthlySettlement> {
    val start = month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val end = month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val entriesByPerson = entries.filter { it.entry.occurredAt < end }.groupBy { it.entry.personId }
    return people.mapNotNull { person ->
        val (earlier, activity) = entriesByPerson[person.id].orEmpty().partition { it.entry.occurredAt < start }
        val opening = earlier.fold(Money(0)) { balance, loan -> balance + Money(loan.entry.amountPaise) }
        if (opening.paise == 0L && activity.isEmpty()) {
            null
        } else {
            val ordered = activity.sortedWith(compareBy({ it.entry.occurredAt }, { it.entry.id }))
            MonthlySettlement(person, opening, ordered)
        }
    }.sortedWith(compareBy({ it.closing.paise == 0L }, { it.person.name.lowercase() }))
}
