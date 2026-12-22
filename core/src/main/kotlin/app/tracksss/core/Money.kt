package app.tracksss.core

/** An exact amount in paise. Throws on overflow, so a total can never silently be wrong. */
@JvmInline
value class Money(val paise: Long) {
    operator fun plus(other: Money) = Money(Math.addExact(paise, other.paise))

    operator fun minus(other: Money) = Money(Math.subtractExact(paise, other.paise))

    /** For example "1,23,456.50". Paise are left out when there are none. */
    fun format(): String {
        val digits = paise.toString().removePrefix("-").padStart(3, '0')
        val rupees = digits.dropLast(2)
        val head = rupees.dropLast(3)
        // Indian grouping: three digits at the end, then pairs.
        val pairs = head.reversed().chunked(2).joinToString(",").reversed()
        return buildString {
            if (paise < 0) append('-')
            if (pairs.isNotEmpty()) append(pairs).append(',')
            append(rupees.takeLast(3))
            if (!digits.endsWith("00")) append('.').append(digits.takeLast(2))
        }
    }

    /** For example "123456.50", for files that other programs read. */
    fun plain(): String {
        val digits = paise.toString().removePrefix("-").padStart(3, '0')
        return (if (paise < 0) "-" else "") + digits.dropLast(2) + "." + digits.takeLast(2)
    }
}
