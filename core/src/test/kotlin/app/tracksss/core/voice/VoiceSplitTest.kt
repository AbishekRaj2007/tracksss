package app.tracksss.core.voice

import app.tracksss.core.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceSplitTest {
    private val names = mapOf("Mira" to "Mira", "Ravi" to "Ravi", "Dev Ravi" to "Ravi", "R V" to "Ravi")

    private fun plan(text: String, paise: Long = 6000) = parseSplit(text, names)?.allocate(Money(paise))

    @Test
    fun equalAndPositionalCommands() {
        val expected = Allocation(Money(2000), listOf("Ravi" to Money(2000), "Mira" to Money(2000)))
        listOf(
            "Split ₹60 equally between me, Ravi and Mira.",
            "Split sixty into twenty twenty twenty between me Ravi and Mira",
            "Split the 60 into 20, 20 and 20 between me, Ravi and Mira",
            "Split the last payment with Dev Ravi and Mira",
            "split equally with R V and Mira",
            "split this payment equally with Ravi and Mira",
            "split it between me Ravi and Mira",
            "split between me Ravi Mira"
        ).forEach { assertEquals(expected, plan(it), it) }
        assertEquals(Money(3334), plan("split equally with Ravi and Mira", 10000)?.yours)
        assertEquals(Money(0), plan("split between Ravi and Mira")?.yours)
    }

    @Test
    fun customAndSpokenNumbers() {
        assertEquals(Money(6000), parseSplit("me 5 Ravi 35 Mira 20", names)?.statedTotal)
        assertNull(parseSplit("Ravi 35 Mira 20 rest mine", names)?.statedTotal)
        val result = Allocation(Money(500), listOf("Ravi" to Money(3500), "Mira" to Money(2000)))
        assertEquals(result, plan("split 35 for Ravi and 20 for Mira"))
        assertEquals(result, plan("Ravi thirty five, Mira 20, rest mine"))
        assertEquals(result, plan("35 for Ravi and 20 for Mira and the rest for me"))
        assertEquals(result, plan("split sixty between me five Ravi 35 Mira 20"))
        assertEquals(Money(40000), plan("split 600 between me and Ravi, 400 mine", 60000)?.yours)
        assertEquals(Money(1000), plan("Ravi ₹49.50 rest mine", 5950)?.yours)
        assertEquals(Money(125000), parseSplit("split one thousand two hundred and fifty with Ravi", names)?.total)
        assertEquals("New Friend", plan("split with New Friend")?.others?.single()?.first)
    }

    @Test
    fun dictationAndNameVariants() {
        val equal = plan("Split sixty with Ravi and Mira")
        assertEquals(equal, plan("I just paid sixty bucks for tea. Split it equally between me, Ravi and Mira."))
        assertEquals(equal, plan("Split 60 rupees equally between me, Ravi and Meera."))
        assertEquals(equal, plan("Split 60 rupees equally between me, Ravi and Mira."))
        assertEquals(Money(2000), plan("Give Ravi thirty, actually make that forty, and the rest is mine.")?.yours)
        val last = plan("Out of the last payment, Ravi owes me forty, Mira ten, and the remaining is mine.")
        assertEquals(Money(1000), last?.yours)
        assertNull(plan("split 60 with Mira and Meera"))
        assertNull(parseSplit("split with Meera", mapOf("Mira" to "A", "Meerra" to "B")))
        assertEquals("B", parseSplit("split with Meera", mapOf("Mira" to "A", "Meera" to "B"))?.names?.single())
    }

    @Test
    fun incompleteUnsafeOrMismatchedCommandsFailClosed() {
        listOf(
            "confirm", "split this payment", "split 60", "split with me", "split with Ravi and Dev Ravi",
            "split 70 with Ravi", "split 60 into 20 and 20 between me Ravi and Mira",
            "Ravi 70 rest mine", "Ravi 20 Mira", "Ravi -12", "Ravi 0",
            "Ravi 10.999", "split with Ravi and Ravi", "split 60 between me 10 and Ravi 20",
            "split with two people", "Ravi 99999999999999999999999999999999999"
        ).forEach { assertNull(plan(it), it) }
        assertTrue(isConfirmation("Confirm."))
        assertTrue(isConfirmation("Confirm split"))
        assertFalse(isConfirmation("do not confirm"))
        assertFalse(isConfirmation("confirm Ravi 60"))
    }
}
