package app.tracksss.core.voice

private val groupPhrase = Regex("""^(.+?\b(?:with|between|among)\s+)(?:(me and)\s+)?(?:the\s+)?(.+)$""")

/** Expand one explicitly named group. Keep aliases and ordinary names available for individual splits. */
fun parseSplitWithGroups(
    text: String,
    identities: Map<String, String>,
    groups: Map<String, List<String>>
): SplitCommand? {
    val spoken = text.lowercase().trim().trimEnd('.', '!', '?').replace(Regex("""\s+"""), " ")
    val match = groupPhrase.matchEntire(spoken) ?: return parseSplit(text, identities)
    val (prefix, me, groupName) = match.destructured
    if (identities.keys.any { it.equals(groupName, true) }) return parseSplit(text, identities)
    val members = groups.entries.find { it.key.equals(groupName, true) }?.value
        ?: return parseSplit(text, identities)
    if (members.isEmpty() || members.size > 30) return null
    val slots = members.indices.map { index ->
        var word = "groupmember" + ('a' + index % 26) + ('a' + index / 26)
        while (identities.keys.any { it.equals(word, true) }) word += "x"
        word
    }
    val phrase = prefix + (if (me.isNotEmpty()) "$me " else "") + slots.joinToString(" and ")
    val command = parseSplit(phrase, identities + slots.zip(members)) ?: return null
    return command.takeIf { it.amounts == null && it.ownAmount == null && it.names == members }
}
