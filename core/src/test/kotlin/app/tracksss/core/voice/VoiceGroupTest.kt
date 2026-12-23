package app.tracksss.core.voice

import app.tracksss.core.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceGroupTest {
    @Test
    fun expandsGroupAndKeepsIndividualSplitsAvailable() {
        val groups = mapOf("Office Friends" to listOf("Ravi", "Mira"))
        val names = mapOf("Ravi" to "Ravi", "Mira" to "Mira")
        fun plan(text: String) = parseSplitWithGroups(text, names, groups)?.allocate(Money(60000))
        val shares = listOf("Ravi" to Money(20000), "Mira" to Money(20000))
        assertEquals(Allocation(Money(20000), shares), plan("Split 600 with Office Friends"))
        assertEquals(Allocation(Money(20000), shares), plan("Split 600 between me and the office friends"))
        assertEquals(Money(0), plan("Split 600 between Office Friends")?.yours)
        assertEquals(listOf("Ravi" to Money(30000)), plan("split 600 with Ravi")?.others)
        assertNull(plan("Do not split 600 with Office Friends"))
    }
}
