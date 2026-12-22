package app.tracksss.core.parse

/** Decides which messages are not about money that has already moved. */
internal object AlertFilter {
    private const val PHONE_NUMBER_DIGITS = 7
    private val promotionalSender = rx(""".+-P""")

    private const val CODE_WORDS = """(?:otp|one[- ]time (?:password|passcode)|verification code|passcode)"""
    private val otp =
        rx(
            """\b$CODE_WORDS\b(?:[^.|]|\.\d){0,80}?(?<![\d.,])\d{4,8}\b(?!\.\d)|\b\d{4,8}\b\s+is\s+(?:[\w-]+\s+){0,4}$CODE_WORDS\b"""
        )
    private val failed =
        rx(
            """\b(?:failed|declined|unsuccessful|rejected|not successful|could not be|not been processed|""" +
                """returned unpaid|dishonou?red|bounced|insufficient (?:funds|balance))\b"""
        )
    private val moneyReturned =
        rx("""\b(?:credited back|(?:has been|is|was|been)\s+(?:credited|refunded|reversed))\b""")
    private val request = rx("""\b(?:requested|requesting|collect request|payment request|requests)\b""")
    private val reminder = rx("""\b(?:due|overdue|statement|reminder)\b""")
    private val offer =
        rx("""\b(?:pre-?approved|voucher|coupon|offers?|apply now|eligible|congratulations|lucky|win|cashback of)\b""")
    private val identified = rx("""\b(?:a/?c|acct|account|card)\b[^|]{0,20}?\d{3}|\b(?:ref|utr|rrn|upi)\b""")

    // Banks name the account or give a long reference number. Friends writing about money don't.
    private val fromBank =
        rx("""\b(?:a/?c|acct|account|card)\b[^|]{0,20}?\d{3}|\b(?:ref|utr|rrn|upi)\b[^|]{0,15}?\d{6}""")

    /**
     * Banks send from names such as VM-TESTBK or short codes. A full phone number is a person, or a scam. Apps show
     * numbers with all kinds of brackets, spaces and invisible marks, so only the letters and digits matter.
     */
    private fun isPhoneNumber(sender: String) =
        sender.none(Char::isLetter) && sender.count(Char::isDigit) >= PHONE_NUMBER_DIGITS

    fun reasonToIgnore(sender: String, text: AlertText, isChat: Boolean): IgnoreReason? {
        val completed = DirectionReader.hasEvidence(text.completed)
        return when {
            isPhoneNumber(sender) -> IgnoreReason.PERSONAL_NUMBER

            isChat && !fromBank.containsMatchIn(text.full) -> IgnoreReason.CHAT

            otp.containsMatchIn(text.completed) -> IgnoreReason.OTP

            promotionalSender.matches(sender.trim()) -> IgnoreReason.OFFER

            failed.containsMatchIn(
                text.completed
            ) && !moneyReturned.containsMatchIn(text.completed) -> IgnoreReason.FAILED

            offer.containsMatchIn(text.full) && !(completed && identified.containsMatchIn(text.full)) ->
                IgnoreReason.OFFER

            completed -> null

            request.containsMatchIn(text.full) -> IgnoreReason.REQUEST

            reminder.containsMatchIn(text.full) -> IgnoreReason.REMINDER

            text.full != text.completed && AmountReader.read(text.full) != AmountReader.Result.None ->
                IgnoreReason.NOT_COMPLETED

            else -> IgnoreReason.NOT_A_PAYMENT
        }
    }
}
