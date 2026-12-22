package app.tracksss.core.parse

/** The text of a notification as one message. Apps often repeat the title in the text, or the text in the long text. */
fun notificationBody(title: String?, text: String?, longText: String?): String {
    val heading = title.orEmpty().trim()
    val details = longText?.trim().orEmpty().ifEmpty { text.orEmpty().trim() }
    return when {
        details.startsWith(heading) -> details
        details.isEmpty() -> heading
        else -> "$heading\n$details"
    }
}
