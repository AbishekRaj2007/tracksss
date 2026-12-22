package app.tracksss.data

import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.knownCategory
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.ledger.LedgerItem
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind

/**
 * A payment with everything known about its merchant applied. Working this out when reading, instead of storing it,
 * is what makes a correction apply to past and future payments alike.
 *
 * A split isn't a kind of its own: it is ordinary spending where other people owe their part of it.
 *
 * @property category null for money that isn't spending, and for spending that hasn't been categorised.
 */
data class PaymentItem(
    val payment: PaymentEntity,
    val name: String?,
    val kind: PaymentKind,
    val category: Category?,
    /** What this payment changed in people's balances. */
    val entries: List<LedgerEntryEntity> = emptyList()
) {
    val id get() = payment.id

    /** Whether a category makes sense for this payment. */
    val isSpending
        get() = kind == PaymentKind.REFUND || (kind == PaymentKind.NORMAL && payment.direction == Direction.DEBIT)

    val isSplit get() = kind == PaymentKind.NORMAL && entries.any { it.amountPaise > 0 }

    /** A friend paid the bill. The amount is only the user's share, and no money left their account. */
    val paidByFriend get() = kind == PaymentKind.NORMAL && entries.any { it.amountPaise < 0 }

    val yourShare
        get() = if (isSplit) {
            entries.fold(payment.amount) { left, it ->
                left - Money(it.amountPaise)
            }
        } else {
            payment.amount
        }

    val needsCategory get() = isSpending && category == null

    fun toLedgerItem() = LedgerItem(payment.amount, payment.direction, kind, category, payment.inCash, yourShare)

    companion object {
        fun from(
            payment: PaymentEntity,
            merchants: Map<String, MerchantEntity>,
            entries: List<LedgerEntryEntity> = emptyList()
        ): PaymentItem {
            val key = merchantKey(payment.counterparty)
            val merchant = merchants[key]
            val isOwnAccount =
                merchant?.ownAccount == true && payment.kind == PaymentKind.NORMAL && entries.isEmpty()
            val item = PaymentItem(
                payment = payment,
                name = merchant?.name ?: payment.counterparty,
                kind = if (isOwnAccount) PaymentKind.SELF_TRANSFER else payment.kind,
                category = null,
                entries = entries
            )
            return when {
                item.kind == PaymentKind.ATM -> item.copy(category = BuiltInCategory.CASH)

                item.isSpending -> item.copy(
                    category = payment.category ?: merchant?.category
                        ?: merchantKey(merchant?.name)?.let(::knownCategory)
                        ?: key?.let(::knownCategory)
                )

                else -> item
            }
        }
    }
}
