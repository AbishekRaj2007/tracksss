package app.tracksss.core.parse

/** Reads the parts that are helpful but optional. Anything it can't find is left out. */
internal object DetailReader {
    private val atm = rx("""\batm\b|\bcash\b""")
    private val withdrawn = rx("""\bwithdrawn\b|\bwithdrawal\b""")
    private val refund = rx("""\brefund(?:ed)?\b|\brevers(?:ed|al)\b|\bcredited back\b""")
    private val cardBill =
        rx("""\bcredit card (?:bill|payment|dues)\b|\btowards (?:your )?(?:[\w-]+ ){0,3}credit card\b""")
    private val paymentToCard = rx("""\bpayment\b.*\breceived\b.*\bcard\b""")

    fun kind(text: String, direction: Direction): PaymentKind = when {
        direction == Direction.CREDIT && refund.containsMatchIn(text) -> PaymentKind.REFUND
        direction == Direction.CREDIT && paymentToCard.containsMatchIn(text) -> PaymentKind.CARD_BILL
        cardBill.containsMatchIn(text) -> PaymentKind.CARD_BILL
        withdrawn.containsMatchIn(text) && atm.containsMatchIn(text) -> PaymentKind.ATM
        else -> PaymentKind.NORMAL
    }

    private const val ACCOUNT =
        """\b(?:a/?c|acct|account|card)\b\.?\s*(?:no\b\.?|number\b)?\s*(?:ending\b\s*(?:with\b|in\b)?)?\s*:?\s*[x*]*\d*?(\d{3,4})\b"""
    private val account = rx(ACCOUNT)
    private val fromAccount = rx("""\bfrom\s+(?:your\s+)?(?:[\w-]+\s+){0,3}?$ACCOUNT""")
    private val toAccount = rx("""\b(?:to|in|into)\s+(?:your\s+)?(?:[\w-]+\s+){0,3}?$ACCOUNT""")

    fun accountEnding(text: String, direction: Direction): String? {
        val preferred = if (direction == Direction.DEBIT) fromAccount else toAccount
        return (preferred.find(text) ?: account.find(text))?.groupValues?.get(1)
    }

    private val references =
        listOf(
            rx("""\bupi/[a-z0-9]{2,5}/(\d{9,18})\b"""),
            rx(
                """\b(?:ref(?:erence)?|utr|rrn|txn id|transaction id)\s*(?:no\b|number\b|id\b)?[\s.:#-]*([a-z]{0,8}\d[a-z0-9]{5,21})\b"""
            ),
            rx("""\b(?:upi|imps|neft)[\s:-]+([a-z]{0,8}\d[a-z0-9]{8,21})\b"""),
            rx("""\brefno\s*:?\s*([a-z]{0,8}\d[a-z0-9]{5,21})\b""")
        )

    fun reference(text: String): String? = references.firstNotNullOfOrNull { it.find(text)?.groupValues?.get(1) }

    // As short as possible, so it stops at the first word that can't be part of the name.
    private const val NAME = """([a-z0-9][a-z0-9&'_*@. -]*?)"""
    private const val NAME_END_WORDS =
        "on|ref|refno|reference|upi|utr|via|using|by|from|for|has|is|was|and|sent|avl|not|dated|at|to|if|successful|successfully|completed"
    private const val NAME_END = """(?=\s*(?:$|[|,;:()…]|\.(?:\s|$|(?:avl|bal|ref|upi|not)\b))""" +
        """|\s+(?:$NAME_END_WORDS)\b)"""
    private val credited = rx(""";\s*$NAME\s+credited\b""")
    private val upiDetails = rx("""\bupi/[a-z0-9]{2,5}/\d{9,18}/$NAME(?=\s*(?:$|[|/.,;]))""")
    private val paidTo = rx("""\b(?:to vpa|trf to|to|at|towards)\s+$NAME$NAME_END""")
    private val paidYou = rx("""(?:^|[|.]\s*)$NAME\s+(?:has\s+)?(?:paid|sent)\s+(?:you\b|(?:rs\b|inr\b|₹))""")
    private val receivedFrom = rx("""\b(?:from vpa|from)\s+$NAME$NAME_END""")
    private val notAName =
        rx(
            """^(?:a/?c|acct|account|your?|(?:the|my) (?:beneficiary|payee|merchant|bank|account|sender|amount)|vpa|card|atm|anyone|(?:[\w-]+ ){0,3}(?:a/?c|account|card|bank))\b.*|^a$"""
        )

    fun counterparty(text: String, direction: Direction): String? {
        val patterns = if (direction ==
            Direction.DEBIT
        ) {
            listOf(credited, upiDetails, paidTo)
        } else {
            listOf(paidYou, receivedFrom)
        }
        return patterns
            .asSequence()
            .flatMap { it.findAll(text) }
            .map { it.groupValues[1].trim() }
            .firstOrNull { it.length in 2..50 && it.any(Char::isLetter) && !notAName.matches(it) }
    }
}
