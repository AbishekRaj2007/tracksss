package app.tracksss.core.dedupe

import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import kotlin.math.abs

enum class AlertSource { SMS, NOTIFICATION }

/** @property source all SMS count as one source, and each app as its own. */
data class IncomingPayment(
    val amount: Money,
    val direction: Direction,
    val atMillis: Long,
    val reference: String?,
    val source: String,
    val name: String? = null
)

/** @property sources where the alerts already linked to this payment came from. */
data class ExistingPayment(
    val id: Long,
    val amount: Money,
    val direction: Direction,
    val atMillis: Long,
    val reference: String?,
    val sources: Set<String>,
    val name: String? = null
)

sealed interface Match {
    data object None : Match

    data class Same(val id: Long) : Match

    /** Similar enough to ask the user, but not certain enough to merge. */
    data class Unsure(val id: Long) : Match
}

/** The rules in PLAN.md section 2, "Merge duplicates". */
object DuplicateFinder {
    const val REFERENCE_WINDOW_MILLIS = 3 * 24 * 60 * 60 * 1000L
    const val SIMILAR_WINDOW_MILLIS = 10 * 60 * 1000L
    const val OTHER_NAME_WINDOW_MILLIS = 2 * 60 * 1000L
    private const val MIN_WORD = 3
    private val wordBreaks = Regex("[^\\p{L}\\p{N}]+")

    fun find(incoming: IncomingPayment, existing: List<ExistingPayment>): Match {
        fun distance(other: ExistingPayment) = abs(other.atMillis - incoming.atMillis)

        val candidates =
            existing
                .filter { it.amount == incoming.amount && it.direction == incoming.direction }
                .sortedBy(::distance)

        candidates
            .firstOrNull {
                incoming.reference != null &&
                    it.reference == incoming.reference &&
                    distance(it) <= REFERENCE_WINDOW_MILLIS
            }?.let { return Match.Same(it.id) }

        val similar =
            candidates.filter {
                (it.reference == null || incoming.reference == null) && distance(it) <= SIMILAR_WINDOW_MILLIS
            }
        val fromElsewhere = similar.filter { incoming.source !in it.sources }
        val same = fromElsewhere.firstOrNull { !namesDiffer(it.name, incoming.name) }
            ?: fromElsewhere.firstOrNull { distance(it) <= OTHER_NAME_WINDOW_MILLIS }
        if (same != null) return Match.Same(same.id)
        return similar.firstOrNull()?.let { Match.Unsure(it.id) } ?: Match.None
    }

    /**
     * False when every word of the shorter name is in the longer one, as in "Swiggy" and "SWIGGY LIMITED". One word in
     * common isn't enough: "City Metro" and "City Bakery" are two shops. A payment address says too little to compare.
     */
    private fun namesDiffer(a: String?, b: String?): Boolean {
        if (a == null || b == null || '@' in a || '@' in b) return false
        val (shorter, longer) = listOf(words(a), words(b)).sortedBy { it.size }
        return !shorter.all { word -> longer.any { it.startsWith(word) || word.startsWith(it) } }
    }

    private fun words(name: String) = name.lowercase().split(wordBreaks).filter { it.length >= MIN_WORD }
}
