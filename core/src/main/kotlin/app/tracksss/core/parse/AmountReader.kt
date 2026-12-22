package app.tracksss.core.parse

import app.tracksss.core.Money
import java.math.BigDecimal

internal object AmountReader {
    sealed interface Result {
        data class Found(val amount: Money) : Result

        data object None : Result

        data object Unclear : Result

        data object Foreign : Result
    }

    private const val NUMBER = """\d[\d,]*(?:\.\d+)?"""
    private const val CURRENCY = """(?:\brs\b\.?|\binr\b|₹|\brupees\b)"""

    private val patterns =
        listOf(
            rx("""$CURRENCY\s*:?\s*($NUMBER)(\s*(?:lakhs?|lacs?|crores?|cr|k|l)\b)?"""),
            rx("""(?<![\d.,])($NUMBER)(\s*(?:lakhs?|lacs?|crores?))?\s*(?:inr|rs|rupees)\b(?!\.?\s*\d)""")
        )

    // Some UPI messages leave the currency out: "debited by 80.0 on date".
    private val withoutCurrency = rx("""\b(?:debited|credited)\s+(?:by|with|for)\s+($NUMBER)()(?=\s|$)""")

    // The number belongs to a balance or limit, not to the payment.
    private val notThePayment =
        rx("""\b(?:bal(?:ance)?|limit|lmt|outstanding|due|cashback|fee|charges?)\b[^\d.;|]{0,25}(?:\brs\.?)?\s*$""")
    private val reward = rx("""^\s*(?:cashback|reward|discount|off)\b""")
    private val foreign = rx("""\b(?:usd|eur|gbp|aed|sgd|aud|cad|jpy|thb|myr)\b\s*\d|[$€£]\s*\d""")

    fun read(text: String): Result {
        val matches =
            patterns
                .flatMap { it.findAll(text) }
                .ifEmpty { withoutCurrency.findAll(text).toList() }
                .filterNot { notThePayment.containsMatchIn(text.substring(0, it.range.first)) }
        if (matches.isEmpty()) return if (foreign.containsMatchIn(text)) Result.Foreign else Result.None

        // "Paid ₹320. You earned ₹5 cashback" is about 320. A cashback on its own is money received.
        val payments = matches.filterNot { reward.containsMatchIn(text.substring(it.range.last + 1)) }
        val amounts =
            payments.ifEmpty { matches }
                .map { if (it.groupValues[2].isEmpty()) toMoney(it.groupValues[1]) else null }
                .distinct()
        val amount = amounts.singleOrNull() ?: return Result.Unclear
        return if (amount.paise > 0) Result.Found(amount) else Result.Unclear
    }

    /** Null when the number isn't a valid amount, for example with three decimals or too large to store. */
    private fun toMoney(number: String): Money? = try {
        Money(BigDecimal(number.replace(",", "")).movePointRight(2).longValueExact())
    } catch (_: ArithmeticException) {
        null
    }
}
