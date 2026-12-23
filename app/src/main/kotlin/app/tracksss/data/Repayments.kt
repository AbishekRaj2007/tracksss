package app.tracksss.data

import app.tracksss.core.Money
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.ledger.couldBeRepayment
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlin.math.abs

private val spaces = Regex("\\s+")

/** Keep the provider and digits in UPI handles. A shop's shortened merchant key isn't a unique payer. */
fun identityKey(name: String?): String? = name?.trim()?.takeIf { it.any(Char::isLetterOrDigit) }
    ?.uppercase()?.replace(spaces, " ")

internal fun List<PersonAliasEntity>.byIdentity() = filterNot { it.voiceOnly }.associateBy { it.merchantKey }

internal fun Map<String, PersonAliasEntity>.linked(name: String?): PersonAliasEntity? =
    get(identityKey(name)) ?: get(merchantKey(name))?.takeIf { it.label == null }

fun PaymentItem.canRepay(person: PersonBalance): Boolean =
    kind == PaymentKind.NORMAL && entries.isEmpty() && payment.origin != PaymentOrigin.MANUAL &&
        !payment.notARepayment && payment.possibleDuplicateOf == null &&
        payment.occurredAt > (person.since ?: Long.MAX_VALUE) &&
        couldBeRepayment(payment.direction, person.balance) && payment.amountPaise > 0 &&
        (payment.direction == Direction.DEBIT || payment.amountPaise <= abs(person.balance.paise))

/** Index the names once per scan. A common name is never enough to choose between two profiles. */
internal class RepaymentMatcher(people: List<PersonBalance>, private val aliases: Map<String, PersonAliasEntity>) {
    private val byId = people.associateBy { it.id }
    private val names = people.groupBy { identityKey(it.name) }
    private val firstNames = people.groupBy { merchantKey(it.name)?.substringBefore(' ') }

    fun match(item: PaymentItem): RepaymentQuestion? {
        val raw = item.payment.counterparty ?: return null
        if (item.kind != PaymentKind.NORMAL || item.payment.notARepayment) return null
        val linked = aliases.linked(raw)
        val match = if (linked != null) byId[linked.personId] else suggest(raw, item.name)
        return match?.takeIf { item.canRepay(it) }?.let { RepaymentQuestion(item, it) }
    }

    private fun suggest(raw: String, display: String?): PersonBalance? {
        val candidates = mutableSetOf<PersonBalance>()
        candidates.addAll(names[identityKey(raw)].orEmpty())
        val words = merchantKey(raw)?.split(' ').orEmpty()
        for (word in words) {
            if (word.length >= 3) candidates.addAll(names[word].orEmpty())
        }
        for (first in listOf(words.firstOrNull(), merchantKey(display)?.substringBefore(' '))) {
            if (first != null && first.length >= 3) candidates.addAll(firstNames[first].orEmpty())
        }
        return candidates.singleOrNull()
    }
}

/** Allocate offsets oldest first, except where the user selected a particular split. Per person only. */
fun openShares(entries: List<LedgerEntryEntity>): Map<Long, Money> {
    val outstanding = linkedMapOf<Long, Long>()
    var credit = 0L
    for (entry in entries.sortedWith(compareBy({ it.occurredAt }, { it.id }))) {
        if (entry.amountPaise > 0) {
            val used = minOf(credit, entry.amountPaise)
            credit -= used
            val id = entry.paymentId
            outstanding[id] = (outstanding[id] ?: 0L) + entry.amountPaise - used
            if (outstanding[id] == 0L) outstanding.remove(id)
        } else {
            credit -= entry.amountPaise
            fun applyTo(id: Long) {
                val due = outstanding[id] ?: return
                val used = minOf(credit, due)
                credit -= used
                if (used == due) outstanding.remove(id) else outstanding[id] = due - used
            }
            entry.settlesPaymentId?.let(::applyTo)
            while (credit > 0 && outstanding.isNotEmpty()) applyTo(outstanding.keys.first())
        }
    }
    return outstanding.mapValues { Money(it.value) }
}
