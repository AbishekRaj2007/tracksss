package app.tracksss.core.voice

import app.tracksss.core.Money

sealed interface VoiceCommand {
    data class Balance(val person: String?) : VoiceCommand
    data class Spending(val period: SpendingPeriod, val category: String?) : VoiceCommand
    data class CashExpense(val amount: Money, val description: String) : VoiceCommand
    data class Repayment(val person: String, val amount: Money, val received: Boolean, val cash: Boolean) : VoiceCommand
}

enum class SpendingPeriod { TODAY, THIS_MONTH, LAST_MONTH }

private val balance = Regex("""(?:how much does (.+?) owe me|how much do i owe (.+?)|what does (.+?) owe me)""")
private val spending = Regex(
    """(?:how much (?:did i spend|have i spent)|(?:check|show) my spending|what did i spend)(?: on (.+?))?(?: (today|this month|last month))?"""
)
private val expense = Regex("""(?:log |record |add )?(?:a )?(?:cash expense(?: of)? |(?:i )?spent |(?:i )?paid )(.*)""")
private val received = Regex("""(?:log |record )?(.+?) (?:paid me back|paid me|returned|repaid me|repaid) (.+)""")
private val outgoing = Regex("""(?:log |record )?i (?:paid back|repaid) (.+?) (.+)""")
private val outgoingAfter = Regex("""(?:log |record )?i paid (.+?) back (.+)""")
private val unsupported = Regex("""\b(?:no|not|never|don't|dont|or|maybe|confirm|cancel)\b""")

fun parseVoiceCommand(text: String, names: Map<String, String>, categories: List<String>): VoiceCommand? {
    if (text.length !in 1..500) return null
    val spoken = text.trim().trimEnd('?', '.', '!').replace(Regex("""\s+"""), " ")
    val input = spoken.lowercase()
    if (unsupported.containsMatchIn(input)) return null
    fun person(label: String): String? = names.entries
        .filter { it.key.equals(label.trim(), true) }.map { it.value }.distinct().singleOrNull()

    if (input in
        setOf("who owes me", "how much do friends owe me", "how much do my friends owe me", "what do friends owe me")
    ) {
        return VoiceCommand.Balance(null)
    }
    balance.matchEntire(input)?.let { match ->
        val name = match.groupValues.drop(1).first { it.isNotEmpty() }
        return person(name)?.let { VoiceCommand.Balance(it) }
    }
    spending.matchEntire(input)?.let { match ->
        val (label, window) = match.destructured
        val category = if (label.isEmpty()) null else categories.singleOrNull { it.equals(label, true) } ?: return null
        val period = when (window) {
            "today" -> SpendingPeriod.TODAY
            "last month" -> SpendingPeriod.LAST_MONTH
            else -> SpendingPeriod.THIS_MONTH
        }
        return VoiceCommand.Spending(period, category)
    }
    val paidBack = outgoing.matchEntire(input) ?: outgoingAfter.matchEntire(input)
    val incoming = if (paidBack == null) received.matchEntire(input) else null
    val repayment = paidBack ?: incoming
    if (repayment != null) {
        val (label, phrase) = repayment.destructured
        val matched = person(label) ?: return null
        val (amount, tail) = readVoiceAmount(phrase) ?: return null
        if (tail !in setOf("", "today", "cash", "in cash", "in cash today", "cash today", "today in cash")) return null
        return VoiceCommand.Repayment(matched, amount, incoming != null, "cash" in tail)
    }
    val cashInput = input.replace(
        Regex("""^(?:record|log|add) (.+?) cash spent (on |for )?"""),
        "record cash expense $1 for "
    )
    val match = expense.matchEntire(cashInput) ?: return null
    val phrase = match.groupValues[1]
    val (amount, tail) = readVoiceAmount(phrase) ?: return null
    if ("cash" !in input.split(" ")) return null
    val description = tail.removePrefix("in cash").removePrefix("cash").trim()
        .removePrefix("on ").removePrefix("for ").removeSuffix(" in cash").removeSuffix(" today").trim()
    if (description.length > 100 || (description.isNotEmpty() && description.none(Char::isLetter))) return null
    return VoiceCommand.CashExpense(amount, description.replaceFirstChar(Char::uppercaseChar))
}

private fun readVoiceAmount(text: String): Pair<Money, String>? {
    val tokens = text.replace(Regex("""(?<=\d),(?=\d{3}\b)"""), "")
        .replace(Regex("""\brupees?\b|₹"""), " ").trim().split(Regex("""\s+"""))
    val words = Words(tokens)
    val amount = words.amount()?.takeIf { it.paise > 0 } ?: return null
    return amount to tokens.drop(words.pos).joinToString(" ")
}
