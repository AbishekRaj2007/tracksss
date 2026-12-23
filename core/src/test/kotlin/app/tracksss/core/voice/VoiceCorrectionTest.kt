package app.tracksss.core.voice

import app.tracksss.core.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceCorrectionTest {
    private val original = Allocation(Money(2000), listOf("Ravi" to Money(2000), "Mira" to Money(2000)))
    private val aliases = mapOf("R V" to "Ravi")

    @Test
    fun adjustsPayerOrNamedRecipient() {
        assertEquals(
            Allocation(Money(1500), listOf("Ravi" to Money(2500), "Mira" to Money(2000))),
            correctSplit("Change R V to 25", original, aliases)
        )
        assertEquals(
            Allocation(Money(2000), listOf("Ravi" to Money(3500), "Mira" to Money(500))),
            correctSplit("Actually, change Ravi's share to 35 and give the remaining to Mira", original, aliases)
        )
        assertNull(correctSplit("Change Ravi to 80", original, aliases))
        assertNull(correctSplit("Change Ravi to 25 and confirm", original, aliases))
        assertNull(correctSplit("Change Dev to 25", original, aliases))
    }
}
