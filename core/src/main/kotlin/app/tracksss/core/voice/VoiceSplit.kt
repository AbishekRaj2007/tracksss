package app.tracksss.core.voice

import app.tracksss.core.Money
import app.tracksss.core.ledger.customShares
import app.tracksss.core.ledger.equalShares

data class Allocation(val yours: Money, val others: List<Pair<String, Money>>)

/** A command is independent of the payment so an alert can arrive after the user speaks. */
data class SplitCommand(
    val total: Money?,
    val names: List<String>,
    val withYou: Boolean,
    val amounts: List<Money>? = null,
    val ownAmount: Money? = null
) {
    // Only infer a total when every participant, including the payer, has an explicit amount.
    val statedTotal: Money?
        get() = total ?: if (ownAmount != null && amounts != null) amounts.fold(ownAmount, Money::plus) else null

    fun allocate(payment: Money): Allocation? {
        if (total != null && total != payment) return null
        if (ownAmount != null && ownAmount.paise > payment.paise) return null
        val shares = when {
            amounts != null -> customShares(payment, amounts)
            ownAmount != null -> equalShares(payment - ownAmount, names.size, false)
            else -> equalShares(payment, names.size, withYou)
        } ?: return null
        val mine = if (amounts == null && ownAmount != null) ownAmount else shares.yours
        if (ownAmount != null && mine != ownAmount) return null
        if (!withYou && mine.paise != 0L) return null
        return Allocation(mine, names.zip(shares.others))
    }
}

fun isConfirmation(text: String): Boolean =
    text.trim().trimEnd('.', '!', '?').lowercase() in setOf("confirm", "confirm split", "confirm the split")

private val units = listOf(
    "zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"
)
private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
private val scales = mapOf("thousand" to 1000, "lakh" to 100000)
private val digits = Regex("""[0-9]{1,10}(?:\.[0-9]{1,2})?""")
private val word = Regex("""[\p{L}][\p{L}\p{M}']*""")
private val delimiters = setOf(",", "and", "with", "between", "among", "for", "to", "equally", "each")
private val self = setOf("me", "myself", "mine", "my")
private const val ME = "#"
private const val MAX_PEOPLE = 30

private class Words(private val tokens: List<String>) {
    var pos = 0
    val current get() = tokens.getOrNull(pos).orEmpty()
    fun take() = tokens[pos++]
    fun skip(value: String): Boolean {
        if (current != value) return false
        pos++
        return true
    }

    private fun belowHundred(): Int? {
        val unit = units.indexOf(current)
        if (unit >= 0) {
            pos++
            return unit
        }
        val ten = tens.indexOf(current)
        if (ten < 0) return null
        pos++
        val extra = units.indexOf(current)
        if (extra !in 1..9) return (ten + 2) * 10
        pos++
        return (ten + 2) * 10 + extra
    }

    private fun group(): Int? {
        val n = belowHundred() ?: return null
        if (n !in 1..9 || !skip("hundred")) return n
        val start = pos
        skip("and")
        val tail = belowHundred()
        if (tail == null) pos = start
        return n * 100 + (tail ?: 0)
    }

    fun amount(): Money? {
        if (digits.matches(current)) return Money(take().toBigDecimal().movePointRight(2).longValueExact())
        var number = group() ?: return null
        val scale = scales[current] ?: return Money(number * 100L)
        pos++
        val start = pos
        skip("and")
        val tail = group()
        if (tail == null) pos = start
        number = number * scale + (tail ?: 0)
        return Money(number * 100L)
    }
}

private data class Part(val name: String? = null, val amount: Money? = null)

/** Prefer the longest known alias. Separate adjacent known names even when dictation drops commas. */
private fun parts(words: Words, known: Map<String, String>): List<Part>? {
    val result = mutableListOf<Part>()
    val unknown = mutableListOf<String>()
    fun flush() {
        if (unknown.isNotEmpty()) {
            result.add(Part(unknown.joinToString(" ") { it.replaceFirstChar(Char::uppercaseChar) }))
            unknown.clear()
        }
    }
    while (words.current.isNotEmpty()) {
        val value = words.amount()
        val token = words.current
        when {
            value != null -> {
                if (value.paise <= 0) return null
                flush()
                result.add(Part(amount = value))
            }

            token in delimiters -> {
                flush()
                words.take()
            }

            token in self -> {
                flush()
                words.take()
                result.add(Part(ME))
            }

            else -> {
                if (!word.matches(token) || token in setOf("people", "confirm", "cancel", "split", "rest")) return null
                val start = words.pos
                val phrase = mutableListOf<String>()
                var end = start
                var matched: String? = null
                while (word.matches(words.current) && words.current !in delimiters && phrase.size < 8) {
                    phrase.add(words.take())
                    known[phrase.joinToString(" ")]?.let {
                        end = words.pos
                        matched = it
                    }
                }
                words.pos = end
                if (matched == null) {
                    unknown.add(words.take())
                } else {
                    flush()
                    result.add(Part(matched))
                }
            }
        }
    }
    flush()
    return result
}

fun parseSplit(text: String, identities: Map<String, String>): SplitCommand? {
    if (text.length !in 1..500) return null
    val clean = text.lowercase().trim().trimEnd('.', '!', '?')
        .replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
        .replace(Regex("""(?<=\p{L})-(?=\p{L})"""), " ")
        .replace(Regex("""\b(?:rupees?|inr|rs|bucks)\b\.?|₹"""), " ")
        .replace(Regex("""\b(?:the )?(?:rest|remainder|balance)(?: is)?(?: for)? (?:mine|me|myself)$"""), "")
        .replace(",", " , ").trim()
    val tokens = clean.split(Regex("""\s+"""))
    val words = Words(tokens)
    words.skip("please")
    val split = words.skip("split") || words.skip("divide") || words.skip("share")
    words.skip("the")
    if (words.skip("last") || words.skip("latest") || words.skip("this") || words.skip("that")) {
        if (!words.skip("payment")) words.skip("transaction")
    } else {
        words.skip("it")
    }
    words.skip("equally")
    val beforeAmount = words.pos
    val first = if (split) words.amount() else null
    val total = if (words.current == "for" || words.current == "to") {
        words.pos = beforeAmount
        null
    } else {
        first
    }
    if (total != null && total.paise <= 0) return null
    val positional = words.skip("into")
    val known = identities.mapKeys { it.key.lowercase() }
    val fields = parts(words, known) ?: return null
    val all = fields.mapNotNull { it.name }
    val names = all.filterNot { it == ME }
    if (names.size !in 1..MAX_PEOPLE || names.distinctBy { it.lowercase() }.size != names.size) return null
    val amounts = fields.mapNotNull { it.amount }
    val includeMe = ME in all || ("between" !in tokens && "among" !in tokens)
    if (amounts.size == 1 && all.count { it == ME } == 2 && fields.last().name == ME &&
        fields.getOrNull(fields.lastIndex - 1)?.amount != null
    ) {
        return SplitCommand(total, names, true, ownAmount = amounts.single())
    }
    if (all.count { it == ME } > 1) return null
    if (amounts.isEmpty()) {
        if (!split || positional) return null
        return SplitCommand(total, names, includeMe)
    }
    if (positional) {
        if (amounts.size != all.size || fields.take(amounts.size).any { it.amount == null }) return null
        val pairs = all.zip(amounts).toMap()
        return SplitCommand(total, names, ME in all, names.map { pairs.getValue(it) }, pairs[ME])
    }
    if (amounts.size != all.size) return null
    val pairs = mutableMapOf<String, Money>()
    for ((a, b) in fields.chunked(2)) {
        val who = a.name ?: b.name ?: return null
        pairs[who] = a.amount ?: b.amount ?: return null
    }
    return SplitCommand(total, names, true, names.map { pairs.getValue(it) }, pairs[ME])
}
