package app.tracksss.data

import app.tracksss.core.categorise.Category
import java.io.Serializable
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/** Serializable so the screen can restore it after Android closes the app in the background. */
data class PaymentFilter(
    val text: String = "",
    val month: YearMonth? = null,
    val category: Category? = null,
    val onlyUncategorised: Boolean = false,
    val accountEnding: String? = null
) : Serializable {
    fun matches(item: PaymentItem, zone: ZoneId = ZoneId.systemDefault()): Boolean {
        val payment = item.payment
        return (month == null || monthOf(payment.occurredAt, zone) == month) &&
            (category == null || item.category == category) &&
            (!onlyUncategorised || item.needsCategory) &&
            (accountEnding == null || payment.accountEnding == accountEnding) &&
            matchesText(item)
    }

    /** Every word must appear in the name, the amount or the reference. */
    private fun matchesText(item: PaymentItem): Boolean {
        val payment = item.payment
        val fields = listOfNotNull(
            item.name,
            payment.counterparty,
            payment.reference,
            payment.amount.format(),
            payment.amount.format().replace(",", "")
        )
        return text.trim().split(' ').all { word -> fields.any { it.contains(word, ignoreCase = true) } }
    }
}

fun monthOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): YearMonth =
    YearMonth.from(Instant.ofEpochMilli(millis).atZone(zone))
