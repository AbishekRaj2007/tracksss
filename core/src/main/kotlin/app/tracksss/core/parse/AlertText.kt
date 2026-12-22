package app.tracksss.core.parse

/**
 * @property full the message with tidy spacing. Line breaks become " | ", so a name can't run on into the next line.
 * @property completed [full] without warnings and without anything that hasn't happened yet, such as
 *   "will be debited". Only this text may be used as evidence that money moved.
 */
internal class AlertText private constructor(val full: String, val completed: String) {
    companion object {
        // Marks a removed part, so the words around it aren't read as one phrase.
        private const val REMOVED = "…"

        private val lineBreaks = Regex("""\s*[\r\n]+\s*""")
        private val spaces = Regex("""[\s\u00A0\u200B]+""")
        private val notEvidence =
            listOf(
                // "Never share OTP, PIN or CVV with anyone"
                rx("""\b(?:never|do not|don'?t|not to)\s+(?:ever\s+)?(?:share|disclose|reveal)\b[^.|]*"""),
                // "Next payment of Rs.199.00 will be debited", "can be credited", "to be debited"
                rx(
                    """(?:\b(?:next|upcoming)\b[^.|]{0,20})?(?:\b(?:rs\.?|inr|₹)\s?[\d,]+(?:\.\d+)?\s+)?""" +
                        """\b(?:will|shall|would|can|could|may|must|to|is due to)\s+be\s+(?:auto[- ]?)?""" +
                        """(?:debited|credited|refunded|reversed|deducted|charged|paid|received|transferred)\b"""
                ),
                // "If the transaction failed, ..."
                rx("""\bif\b[^.|]{0,40}\b(?:failed|declined|unsuccessful)\b"""),
                // "Ignore if already paid", "If debited, ..."
                rx("""\bif\s+(?:\w+\s+){0,3}(?:paid|debited|deducted|credited)\b""")
            )

        fun from(body: String): AlertText {
            val full = body.trim().replace(lineBreaks, " | ").replace(spaces, " ")
            return AlertText(full, notEvidence.fold(full) { text, pattern -> text.replace(pattern, " $REMOVED ") })
        }
    }
}

internal fun rx(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE)
