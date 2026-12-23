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

private val forbidden = Regex(
    """\b(?:no|not|never|don't|dont|except|exclude|without|or|maybe|cancel|confirm|minus|negative|percent|nobody|refund|send|repaid|lent|borrowed)\b"""
)

private val contextWords = (
    "split share divide equally evenly between among with and to for in on me mine my i we the it this that of " +
        "out from paid spent last latest payment transaction bill total was is just balance rest remaining keep " +
        "owes owe should pay pays charge give each per person apiece only can could you please dinner tea lunch " +
        "breakfast coffee food ride cab snacks today yesterday bill"
    ).split(" ").toSet()

private fun contextualSplit(tokens: List<String>, known: Map<String, String>): SplitCommand? {
    val masked = mutableListOf<String>()
    val names = mutableListOf<String>()
    val amounts = mutableListOf<Money>()
    val words = Words(tokens)
    while (words.current.isNotEmpty()) {
        val amount = words.amount()
        if (amount != null) {
            amounts.add(amount)
            masked.add("N")
            continue
        }
        if (words.skip(",")) continue
        val start = words.pos
        val match = (minOf(8, tokens.size - start) downTo 1).firstNotNullOfOrNull { length ->
            known[tokens.subList(start, start + length).joinToString(" ")]?.let { length to it }
        }
        if (match != null && words.current !in contextWords) {
            masked.add("P")
            names.add(match.second)
            words.pos += match.first
        } else {
            val token = words.take()
            if (token in contextWords) {
                masked.add(token)
            } else {
                // Only infer new participants in explicit name slots. Keep the original spelling on screen.
                if (!word.matches(token) || token in setOf("people", "into", "ways", "everyone", "all")) return null
                if (masked.lastOrNull() !in setOf("with", "between", "among", "and", "to", "give", "charge") &&
                    words.current !in setOf("owes", "pays", "owe", "should")
                ) {
                    return null
                }
                val match = spokenNames(listOf(Part(token.replaceFirstChar(Char::uppercaseChar))), known)
                names.add(match?.singleOrNull()?.name ?: return null)
                masked.add("P")
            }
        }
    }
    if (masked.windowed(2).any { it == listOf("me", "N") } && "owes" !in masked && "owe" !in masked) {
        return null
    }
    return SplitContext.interpret(masked, names, amounts)
}

internal class Words(private val tokens: List<String>) {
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

// Keep vowels, and only collapse common spelling variations. Never pick between two people.
private fun voiceKey(name: String) = name.replace("ee", "i").replace("oo", "u")
    .replace("aa", "a").replace("th", "t").replace("dh", "d")
    .replace(Regex("""([a-z])\1+"""), "$1")

private fun spokenNames(fields: List<Part>, known: Map<String, String>): List<Part>? {
    val bySound = known.entries.groupBy { voiceKey(it.key) }
    return fields.map { field ->
        val name = field.name ?: return@map field
        if (name.length < 4 || name in known.values) return@map field
        val matches = bySound[voiceKey(name.lowercase())]?.map { it.value }?.distinct() ?: return@map field
        Part(name = matches.singleOrNull() ?: return null)
    }
}

private val paidIntro = Regex("""^i (?:just )?paid (.+?)(?: for [\p{L} ]+)?[.,]?\s+split (?:it |this )?""")
private val correction = Regex("""\s+actually,? make that\s+""")
private val ways = Regex("""\b(two|three|four|five|[2-5]) ways?\b""")

// Consume the entire old number, including hundreds, rather than dropping just its last word.
private fun correctAmount(text: String): String? {
    val match = correction.find(text) ?: return text
    val before = text.take(match.range.first).trimEnd(',').split(Regex("""\s+"""))
    val after = text.substring(match.range.last + 1)
    if (Words(after.split(Regex("""[\s,]+"""))).amount() == null) return null
    for (i in before.indices) {
        val old = Words(before.drop(i))
        if (old.amount() != null && old.current.isEmpty()) {
            return (before.take(i) + after).joinToString(" ")
        }
    }
    return null
}

fun parseSplit(text: String, identities: Map<String, String>): SplitCommand? {
    if (text.length !in 1..500) return null
    val raw = text.lowercase().trim().trimEnd('.', '!', '?')
    if (forbidden.containsMatchIn(raw) || "paid me" in raw || Regex("""\bi owe\b""").containsMatchIn(raw)) return null
    val count = ways.find(raw)?.groupValues?.get(1)?.let { it.toIntOrNull() ?: units.indexOf(it) }
    val normalized = raw.replace(ways, "equally")
        .replace(Regex("""\brest my$"""), "rest mine")
        .replace(Regex("""\b(?:rupees?|inr|rs|bucks)\b\.?|₹"""), " ")
        .replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
        .replace(Regex("""(?<=\p{L})-(?=\p{L})"""), " ")
        .trim()
    val input = correctAmount(normalized) ?: return null
    if (input.endsWith(" and") || "actually" in input || input.endsWith(" with")) return null
    val command = interpret(input, identities) ?: return null
    val participants = command.names.size + (if (command.withYou) 1 else 0)
    return command.takeIf { count == null || count == participants }
}

private fun interpret(input: String, identities: Map<String, String>): SplitCommand? {
    val known = identities.mapKeys { it.key.lowercase() }
    val conversation = input.replace(Regex("""[.,](?=\s)"""), " ").split(Regex("""\s+"""))
    contextualSplit(conversation, known)?.let { return it }
    val clean = input
        .replace(paidIntro, "split $1 ")
        .replace(Regex("""^out of (?:the |my )?(?:last|latest) payment,?\s+"""), "")
        .replace(Regex("""^give\s+"""), "")
        .replace(Regex("""\bowes? me\b"""), " ")
        .replace(Regex("""\bremaining\b"""), "rest")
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
    val fields = spokenNames(parts(words, known) ?: return null, known) ?: return null
    val all = fields.mapNotNull { it.name }
    val names = all.filterNot { it == ME }
    if (names.size !in 1..MAX_PEOPLE || names.distinctBy { it.lowercase() }.size != names.size) return null
    val reserved = setOf("evenly", "equally", "per", "everyone", "all", "ways", "owe", "owes", "should", "is")
    if (names.any { name -> name.lowercase() !in known && name.lowercase().split(" ").any { it in reserved } }) {
        return null
    }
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

private val shareEdit = Regex("""(?:actually[ ,]+)?(?:change|set|make) (.+?)(?:'s share)? to (.+)""")
private val remainderEdit =
    Regex(
        """(.+?)(?:,? and)? (?:give the (?:rest|remaining|remainder) to|(?:the )?(?:rest|remaining|remainder) (?:to|for)) (.+)"""
    )

/** Preserve everyone else's share and assign the difference to the named recipient, or to the payer. */
fun correctSplit(text: String, allocation: Allocation, identities: Map<String, String>): Allocation? {
    val input = text.lowercase().trim().trimEnd('.', '!', '?').replace('’', '\'')
    if (forbidden.containsMatchIn(input)) return null
    val (name, instruction) = shareEdit.matchEntire(input)?.destructured ?: return null
    val remainder = remainderEdit.matchEntire(instruction)?.destructured
    val amount = Words(
        (remainder?.component1() ?: instruction)
            .replace(Regex("""₹|\brupees?\b"""), "").trim().split(Regex("""\s+"""))
    )
    val value = amount.amount()?.takeIf { it.paise >= 0 && amount.current.isEmpty() } ?: return null
    val original = linkedMapOf(ME to allocation.yours).apply { putAll(allocation.others) }
    fun resolve(label: String): String? {
        if (label in self || label == "you") return ME
        val canonical = identities.entries.find { it.key.equals(label, true) }?.value ?: label
        return original.keys.find { it.equals(canonical, true) }
    }
    val edited = resolve(name) ?: return null
    val recipient = if (remainder == null) ME else resolve(remainder.component2()) ?: return null
    if (edited == recipient) return null
    val adjusted = original.getValue(recipient) + original.getValue(edited) - value
    original[edited] = value
    original[recipient] = adjusted
    if (original.getValue(ME).paise < 0 || original.any { (person, amount) -> person != ME && amount.paise <= 0 }) {
        return null
    }
    return Allocation(original.remove(ME)!!, original.toList())
}
