package app.tracksss.core.parse

internal object DirectionReader {
    private val debit = rx("""\b(?:debited|spent|withdrawn|deducted|charged)\b""")
    private val credit = rx("""\b(?:credited|received|deposited|refunded|reversed)\b""")

    // Used only when none of the clearer words above appear.
    private val paidToYou = rx(
        """\b(?:paid|sent|transferred)\s+(?:to\s+)?you\b|""" +
            """\b(?:paid|sent|transferred)\b(?:(?!\bfrom\b)[^.|]){0,30}\bto your (?:bank )?(?:a/?c|account|wallet)\b"""
    )
    private val paidByYou =
        rx(
            """\b(?:paid|sent|transferred|used|purchase)\b|""" +
                """\bpayment\b(?:(?!\b(?:pending|processing|not)\b)[^|]){0,80}\b(?:successful|completed)\b"""
        )

    // "Ravi paid ₹900" may be about someone else's money.
    private val someonePaid =
        rx(
            """(?:^|[|.]\s*)(?!(?:you|i|amount|bill|payment|money|successfully|has|have|been|is|was)\b)""" +
                """[a-z][a-z.' -]{1,40}(?<!\b(?:you|have|been|is|was|successfully|amount|bill|payment))\s+""" +
                """(?:paid|sent)\s+(?:rs\b|inr\b|₹)"""
        )

    // A shop or card company confirming a payment that you made.
    private val receipt =
        rx("""\breceived\s+(?:your\s+|a\s+)?payment\b|\bpayment\b[^.|]{0,40}\b(?:been\s+|was\s+)?received\b""")
    private val intoYourAccount =
        rx("""\b(?:in|into|to|on)\s+(?:your\s+)?(?:[\w-]+\s+){0,4}?(?:a/?c|acct|account|card)\b""")

    fun hasEvidence(text: String) = listOf(debit, credit, paidToYou, paidByYou).any { it.containsMatchIn(text) }

    /** Null when the text points both ways, or doesn't say. */
    fun read(text: String): Direction? {
        val firstDebit = debit.find(text)?.range?.first
        val firstCredit = credit.find(text)?.range?.first
        return when {
            // "A/c XX1 debited; RAVI credited" describes one payment from your side.
            firstDebit != null && firstCredit != null -> Direction.DEBIT.takeIf { firstDebit < firstCredit }

            firstDebit != null -> Direction.DEBIT

            firstCredit != null ->
                Direction.CREDIT.takeIf { !receipt.containsMatchIn(text) || intoYourAccount.containsMatchIn(text) }

            paidToYou.containsMatchIn(text) -> Direction.CREDIT

            someonePaid.containsMatchIn(text) -> null

            paidByYou.containsMatchIn(text) -> Direction.DEBIT

            else -> null
        }
    }
}
