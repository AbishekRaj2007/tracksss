package app.tracksss.core

/** An exact amount in paise. Throws on overflow, so a total can never silently be wrong. */
@JvmInline
value class Money(val paise: Long) {
    operator fun plus(other: Money) = Money(Math.addExact(paise, other.paise))

    operator fun minus(other: Money) = Money(Math.subtractExact(paise, other.paise))
}
