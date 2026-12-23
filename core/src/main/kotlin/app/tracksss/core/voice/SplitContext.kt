package app.tracksss.core.voice

import app.tracksss.core.Money

/** The model sees P and N in place of identities and amounts. It cannot generate either. */
private enum class Intent { WITH, ONLY, EACH, CUSTOM, OWN, OTHER }

internal object SplitContext {
    private val weights by lazy {
        checkNotNull(javaClass.getResourceAsStream("/split-context.tsv")).bufferedReader().useLines { lines ->
            val rows = lines.iterator()
            check(rows.next().split('\t') == Intent.entries.map { it.name })
            rows.asSequence().associate { line ->
                val fields = line.split('\t')
                fields.first() to fields.drop(1).map(String::toInt).toIntArray()
            }
        }
    }

    private fun classify(tokens: List<String>): Intent {
        val words = listOf("^") + tokens + "$"
        val scores = IntArray(Intent.entries.size)
        for (size in 1..3) {
            for (phrase in words.windowed(size) { it.joinToString(" ") }.distinct()) {
                val row = weights[phrase] ?: continue
                for (i in scores.indices) scores[i] += row[i]
            }
        }
        val ranked = scores.indices.sortedByDescending { scores[it] }
        if (scores[ranked.first()] - scores[ranked[1]] < 150) return Intent.OTHER
        return Intent.entries[ranked.first()]
    }

    // All numeric slots must be accounted for before a prediction can turn into a preview.
    fun interpret(tokens: List<String>, names: List<String>, amounts: List<Money>): SplitCommand? {
        if (names.size !in 1..30 || names.distinctBy { it.lowercase() }.size != names.size) return null
        if (amounts.any { it.paise <= 0 }) return null
        val firstPerson = tokens.indexOf("P")
        val slots = tokens.filter { it == "N" || it == "P" }
        val perPerson = tokens.any { it in setOf("each", "apiece", "per") }
        val hasTotal = tokens.take(firstPerson).any { it in setOf("paid", "spent", "total", "bill", "out") }
        val intent = classify(tokens)
        if (tokens.count { it == "me" } > 1 && "owes" !in tokens) return null
        if (perPerson && intent != Intent.EACH) return null
        return when (intent) {
            Intent.WITH, Intent.ONLY -> {
                if (amounts.size > 1 || (amounts.isNotEmpty() && slots.first() != "N")) return null
                val signals = setOf("split", "share", "divide", "equally", "evenly", "with", "between", "among")
                if (tokens.none { it in signals }) return null
                val exclusive = ("between" in tokens || "among" in tokens) && "me" !in tokens
                if ((intent == Intent.ONLY) != exclusive) return null
                SplitCommand(amounts.singleOrNull(), names, !exclusive)
            }

            Intent.EACH, Intent.OWN -> {
                if (amounts.size !in 1..2 || (hasTotal && amounts.size != 2)) return null
                if (amounts.size == 2 && slots.first() != "N") return null
                val total = amounts.firstOrNull()?.takeIf { amounts.size == 2 }
                val value = amounts.last()
                if (intent == Intent.OWN) {
                    if (tokens.none { it in setOf("my", "mine", "me", "i") }) return null
                    SplitCommand(total, names, true, ownAmount = value)
                } else {
                    if (!perPerson) return null
                    val includesMe = tokens.windowed(2).any {
                        it[1] == "me" && it[0] in setOf("between", "with", "among")
                    }
                    SplitCommand(total, names, true, List(names.size) { value }, value.takeIf { includesMe })
                }
            }

            Intent.CUSTOM -> {
                val total = if (amounts.size == names.size + 1 && slots.first() == "N") amounts.first() else null
                if (hasTotal && total == null) return null
                val pairs = if (total != null) slots.drop(1) else slots
                if (pairs.size != names.size * 2 || pairs.chunked(2).any { it.first() == it.last() }) return null
                SplitCommand(total, names, true, amounts.takeLast(names.size))
            }

            Intent.OTHER -> null
        }
    }
}
