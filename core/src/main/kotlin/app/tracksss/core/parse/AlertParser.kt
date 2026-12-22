package app.tracksss.core.parse

import app.tracksss.core.Money

/**
 * Turns the text of a bank or payment alert into a payment, without knowing which bank sent it.
 *
 * It never guesses: when the amount or direction is unclear, the result is [ParseResult.NeedsReview].
 */
object AlertParser {
    // Real alerts are far shorter. The limit keeps hostile text from slowing the app down.
    private const val MAX_LENGTH = 1_000

    /** @param isChat the text was shown by a messaging app, so it may be something a person wrote. */
    fun parse(sender: String, body: String, isChat: Boolean = false): ParseResult {
        val text = AlertText.from(body.take(MAX_LENGTH))
        AlertFilter.reasonToIgnore(sender, text, isChat)?.let { return ParseResult.Ignored(it) }

        val amount =
            when (val found = AmountReader.read(text.completed)) {
                is AmountReader.Result.Found -> found.amount
                AmountReader.Result.Foreign -> return ParseResult.NeedsReview(ReviewReason.FOREIGN_CURRENCY)
                AmountReader.Result.Unclear -> return ParseResult.NeedsReview(ReviewReason.UNCLEAR_AMOUNT)
                AmountReader.Result.None -> return ParseResult.Ignored(IgnoreReason.NOT_A_PAYMENT)
            }
        val direction =
            DirectionReader.read(text.completed)
                ?: return ParseResult.NeedsReview(ReviewReason.UNCLEAR_DIRECTION)

        return payment(text, amount, direction)
    }

    /** Reads the remaining details once the user has said what the amount and direction are. */
    fun resolve(body: String, amount: Money, direction: Direction): ParseResult.Payment =
        payment(AlertText.from(body.take(MAX_LENGTH)), amount, direction)

    private fun payment(text: AlertText, amount: Money, direction: Direction) = ParseResult.Payment(
        amount = amount,
        direction = direction,
        kind = DetailReader.kind(text.completed, direction),
        accountEnding = DetailReader.accountEnding(text.completed, direction),
        counterparty = DetailReader.counterparty(text.completed, direction),
        reference = DetailReader.reference(text.completed)
    )
}
