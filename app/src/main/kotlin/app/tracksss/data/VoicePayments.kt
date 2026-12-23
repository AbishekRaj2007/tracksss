package app.tracksss.data

import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind

internal const val RECENT_MILLIS = 15 * 60_000L

internal fun PaymentItem.voiceEligible(): Boolean =
    payment.direction == Direction.DEBIT && kind == PaymentKind.NORMAL && entries.isEmpty() &&
        payment.possibleDuplicateOf == null && payment.amountPaise > 0

/** Notification targets never fall through to another debit. A side-button request can wait for a late SMS. */
internal fun voicePayments(
    payments: List<PaymentItem>,
    target: Long?,
    amount: Money?,
    openedAt: Long
): List<PaymentItem> {
    val disputed = payments.mapNotNull { it.payment.possibleDuplicateOf }.toSet()
    return payments.filter { item ->
        val matches = if (target != null) {
            item.id == target
        } else {
            !item.payment.inCash && item.payment.occurredAt in (openedAt - RECENT_MILLIS)..(openedAt + RECENT_MILLIS)
        }
        matches && item.voiceEligible() && item.id !in disputed && (amount == null || item.payment.amount == amount)
    }
}

internal fun voiceNames(people: List<PersonBalance>, aliases: List<PersonAliasEntity>): Map<String, String> {
    val byId = people.associate { it.id to it.name }
    return buildMap {
        for (alias in aliases) {
            val name = byId[alias.personId] ?: continue
            put(alias.label ?: alias.merchantKey, name)
        }
        for (person in people) put(person.name, person.name)
    }
}
