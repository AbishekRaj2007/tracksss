package app.tracksss.core.categorise

import java.io.Serializable

/** What money was spent on: one of the categories that come with the app, or one the user added. */
sealed interface Category : Serializable {
    /** How it is written in the database and in backups. */
    val stored: String

    companion object {
        /** Throws when the text isn't a stored category. */
        fun of(stored: String): Category = if (stored.startsWith(OWN)) {
            OwnCategory(stored.removePrefix(OWN).also { require(it.isNotBlank()) })
        } else {
            BuiltInCategory.valueOf(stored)
        }
    }
}

/** Stored by name, so entries can be added or reordered but not renamed. */
enum class BuiltInCategory : Category {
    FOOD,
    GROCERIES,
    TRAVEL,
    SHOPPING,
    BILLS,
    RENT,
    HEALTH,
    EDUCATION,
    ENTERTAINMENT,
    PERSONAL_CARE,
    FEES,
    CASH,
    OTHER;

    override val stored get() = name
}

/** A category the user added, for example "Friend". */
data class OwnCategory(val name: String) : Category {
    override val stored get() = OWN + name
}

/** The name as it should be saved, or null when nothing usable was typed. */
fun cleanCategoryName(typed: String): String? =
    typed.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim().ifEmpty { null }

/** Never part of a built-in name, so the two kinds can't be confused. */
private const val OWN = "own:"
private const val MAX_NAME = 40
