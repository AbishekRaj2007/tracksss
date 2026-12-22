package app.tracksss.core.ledger

import app.tracksss.core.Money

/** [yours] and [others] always add up exactly to the amount that was split. */
data class Shares(val yours: Money, val others: List<Money>)

/**
 * Leftover paise go to your share, or to the first people when you aren't part of the split.
 * Returns null when there is nobody to split with, or too little to give everyone something.
 */
fun equalShares(total: Money, others: Int, withYou: Boolean = true): Shares? {
    if (others < 1) return null
    val each = total.paise / if (withYou) others + 1 else others
    if (each < 1) return null
    if (withYou) return customShares(total, List(others) { Money(each) })
    val leftover = total.paise % others
    return Shares(Money(0), List(others) { Money(if (it < leftover) each + 1 else each) })
}

/** You get whatever the others don't. Returns null when their shares don't fit in the total. */
fun customShares(total: Money, others: List<Money>): Shares? {
    if (others.isEmpty() || others.any { it.paise <= 0 }) return null
    val yours = others.fold(total, Money::minus)
    return if (yours.paise < 0) null else Shares(yours, others)
}
