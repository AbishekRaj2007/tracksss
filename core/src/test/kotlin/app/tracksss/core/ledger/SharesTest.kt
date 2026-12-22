package app.tracksss.core.ledger

import app.tracksss.core.Money
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharesTest {
    @Test
    fun `an equal split gives everyone the same`() {
        assertEquals(Shares(Money(40_000), List(2) { Money(40_000) }), equalShares(Money(120_000), others = 2))
    }

    @Test
    fun `leftover paise go to your share`() {
        assertEquals(Shares(Money(3_334), List(2) { Money(3_333) }), equalShares(Money(10_000), others = 2))
        assertEquals(Shares(Money(3), List(3) { Money(2) }), equalShares(Money(9), others = 3))
    }

    @Test
    fun `without you, leftover paise go to the first people`() {
        val shares = equalShares(Money(10_001), others = 3, withYou = false)
        assertEquals(Shares(Money(0), listOf(Money(3_334), Money(3_334), Money(3_333))), shares)
    }

    @Test
    fun `an amount too small to go round is refused`() {
        assertNull(equalShares(Money(2), others = 2))
        assertNull(equalShares(Money(1), others = 2, withYou = false))
        assertNull(equalShares(Money(100), others = 0))
    }

    @Test
    fun `with custom amounts you get whatever is left`() {
        val others = listOf(Money(50_000), Money(30_000))
        assertEquals(Shares(Money(40_000), others), customShares(Money(120_000), others))
        assertEquals(Money(0), customShares(Money(80_000), others)?.yours)
        assertNull(customShares(Money(79_999), others))
        assertNull(customShares(Money(100), listOf(Money(0))))
        assertNull(customShares(Money(100), emptyList()))
    }

    @Test
    fun `shares always add up to the total`() {
        val random = Random(seed = 5)
        repeat(5_000) {
            val total = Money(random.nextLong(100, 100_000_000))
            val shares = equalShares(total, random.nextInt(1, 30), random.nextBoolean())!!
            assertEquals(total.paise, shares.yours.paise + shares.others.sumOf { it.paise })
            assertTrue(shares.others.all { it.paise > 0 })
        }
    }
}
