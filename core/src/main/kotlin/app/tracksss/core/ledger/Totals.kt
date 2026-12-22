package app.tracksss.core.ledger

import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind

/**
 * @property category null when it isn't known yet.
 * @property inCash entered by hand because it was paid in cash.
 * @property yourShare the part that is your own spending. Smaller than [amount] when the payment was split.
 */
data class LedgerItem(
    val amount: Money,
    val direction: Direction,
    val kind: PaymentKind,
    val category: Category?,
    val inCash: Boolean,
    val yourShare: Money = amount
)

/** @property byCategory adds up to [spent]. The null key holds spending without a category. */
data class Totals(val spent: Money, val received: Money, val byCategory: Map<Category?, Money>)

/** Adds up one month, following the money rules table in PLAN.md section 4. */
fun totalsOf(items: List<LedgerItem>): Totals {
    val byCategory = mutableMapOf<Category?, Money>()
    var received = Money(0)
    var withdrawn = Money(0)
    var cashUsed = Money(0)

    fun spend(category: Category?, amount: Money) {
        byCategory[category] = (byCategory[category] ?: Money(0)) + amount
    }

    for (item in items) {
        when (item.kind) {
            PaymentKind.SELF_TRANSFER, PaymentKind.CARD_BILL, PaymentKind.BORROWED -> Unit

            PaymentKind.LENT, PaymentKind.REPAYMENT ->
                if (item.inCash && item.direction == Direction.DEBIT) cashUsed += item.amount

            PaymentKind.REFUND -> spend(item.category, Money(0) - item.amount)

            PaymentKind.ATM -> withdrawn += item.amount

            PaymentKind.NORMAL ->
                if (item.direction == Direction.CREDIT) {
                    received += item.amount
                } else {
                    spend(item.category, item.yourShare)
                    if (item.inCash) cashUsed += item.amount
                }
        }
    }
    // Cash entries and cash loans explain where withdrawn cash went, so only the unexplained part stays under Cash.
    if (withdrawn.paise > cashUsed.paise) spend(BuiltInCategory.CASH, withdrawn - cashUsed)

    val nonZero = byCategory.filterValues { it.paise != 0L }
    return Totals(nonZero.values.fold(Money(0), Money::plus), received, nonZero)
}
