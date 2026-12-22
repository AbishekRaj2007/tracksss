package app.tracksss.core.export

private val number = Regex("-?\\d+(\\.\\d+)?")

/** Rows as a CSV file that spreadsheet apps can open. */
fun csvOf(rows: List<List<String>>): String =
    rows.joinToString("") { row -> row.joinToString(",", postfix = "\r\n") { cell(it) } }

private fun cell(text: String): String {
    // A name in an alert is written by someone else, and spreadsheets run text that starts like this as a formula.
    val startsFormula = text.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r') && !number.matches(text)
    val safe = if (startsFormula) "'$text" else text
    return if (safe.any { it in ",\"\r\n" }) "\"${safe.replace("\"", "\"\"")}\"" else safe
}
