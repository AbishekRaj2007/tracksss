package app.tracksss.core.ledger

import app.tracksss.core.Money
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.parse.Direction

/** One change to what a person owes. Positive means they owe the user more; negative means they owe less. */
data class BalanceChange(val amount: Money, val atMillis: Long)

/** Lending and paying back both raise what they owe you; borrowing and being paid back both lower it. */
fun owedAfter(direction: Direction, amount: Money): Money =
    if (direction == Direction.DEBIT) amount else Money(0) - amount

/** Positive when they owe the user, negative when the user owes them. */
fun balanceOf(changes: List<BalanceChange>): Money = changes.fold(Money(0)) { total, change -> total + change.amount }

/** When the current debt began, or null when nothing is owed. A settled debt doesn't count towards a later one. */
fun owedSince(changes: List<BalanceChange>): Long? {
    var balance = Money(0)
    var since: Long? = null
    for (change in changes.sortedBy { it.atMillis }) {
        val before = balance.paise
        balance += change.amount
        val now = balance.paise
        val began = now != 0L && (before == 0L || (before > 0) != (now > 0))
        if (now == 0L) {
            since = null
        } else if (began) {
            since = change.atMillis
        }
    }
    return since
}

/** Good enough to ask "Is this a repayment?", never to record one without asking. */
fun mayBeSamePerson(person: String, nameInAlert: String?): Boolean {
    val first = merchantKey(person)?.substringBefore(' ') ?: return false
    return first.length >= MIN_FIRST_NAME && first == merchantKey(nameInAlert)?.substringBefore(' ')
}

fun couldBeRepayment(direction: Direction, balance: Money): Boolean =
    if (direction == Direction.CREDIT) balance.paise > 0 else balance.paise < 0

private const val MIN_FIRST_NAME = 3
