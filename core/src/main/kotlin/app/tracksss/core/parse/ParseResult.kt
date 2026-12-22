package app.tracksss.core.parse

import app.tracksss.core.Money

/** What an alert turned out to be. Only [Payment] carries anything taken from the message. */
sealed interface ParseResult {
    data class Payment(
        val amount: Money,
        val direction: Direction,
        val kind: PaymentKind = PaymentKind.NORMAL,
        /** Up to the last four digits of the account or card, as shown in the alert. */
        val accountEnding: String? = null,
        val counterparty: String? = null,
        val reference: String? = null
    ) : ParseResult

    data class Ignored(val reason: IgnoreReason) : ParseResult

    /** Money seems to have moved, but the amount or direction isn't certain. */
    data class NeedsReview(val reason: ReviewReason) : ParseResult
}

enum class Direction { DEBIT, CREDIT }

enum class PaymentKind { NORMAL, ATM, REFUND, CARD_BILL, SELF_TRANSFER, LENT, BORROWED, REPAYMENT }

enum class IgnoreReason { PERSONAL_NUMBER, CHAT, OTP, REQUEST, NOT_COMPLETED, REMINDER, FAILED, OFFER, NOT_A_PAYMENT }

enum class ReviewReason { UNCLEAR_AMOUNT, UNCLEAR_DIRECTION, FOREIGN_CURRENCY }
