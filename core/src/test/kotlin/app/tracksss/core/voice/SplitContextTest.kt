package app.tracksss.core.voice

import app.tracksss.core.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SplitContextTest {
    private val people = mapOf("Mira" to "Mira", "Ravi" to "Ravi", "Dev" to "Dev", "R V" to "Ravi")

    private fun plan(text: String) = parseSplit(text, people)?.allocate(Money(12000))

    @Test
    fun inferIntentFromConversationAndMissingLeadingVerb() {
        val equal = Allocation(Money(4000), listOf("Ravi" to Money(4000), "Mira" to Money(4000)))
        for (text in listOf(
            "120 equally between me Ravi and Mira",
            "I spent one hundred and twenty on dinner can you divide it evenly with Ravi and Mira",
            "can you share the last payment equally with R V and Mira please",
            "my share is 40 split the rest between Ravi and Mira",
            "we paid 120 for lunch split it three ways between me Ravi and Mira"
        )) {
            assertEquals(equal, plan(text), text)
        }
        assertEquals(Money(0), plan("divide 120 just between Ravi and Mira")?.yours)
    }

    @Test
    fun perPersonAndUnequalShares() {
        val each = Allocation(Money(6000), listOf("Ravi" to Money(3000), "Mira" to Money(3000)))
        assertEquals(each, plan("out of 120 Ravi and Mira owe me 30 each"))
        assertEquals(each, plan("charge 30 each to Ravi and Mira"))
        assertEquals(each, plan("Ravi owes me 30 and Mira owes me 30 keep the balance for me"))
        assertEquals(Money(7000), plan("I paid 120 Ravi owes me 20 and Mira owes me 30")?.yours)
        assertEquals(Money(8000), plan("Ravi owes me twenty five actually make that forty")?.yours)
        assertEquals(Money(5000), plan("120 Ravi 40 Mira 30 rest my")?.yours)
    }

    @Test
    fun unsafeTranscriptsDoNotCreateNewPeopleOrInventAmounts() {
        for (text in listOf(
            "do not split 120 with Ravi", "split 120 without Ravi", "split 120 with Ravi and",
            "split 120 with Ravi and Mira except Mira", "split 120 into three", "120 Ravi 20 Mira",
            "ignore the last payment", "Ravi paid me 120", "split 120 with Ravi or Mira",
            "split 120 with Ravi and R V", "split 120 between me and Ravi 70 each",
            "Ravi 20 Mira 30 rest mine confirm", "split 120 between me Ravi and Mira 30 each",
            "split 120 with Ravi maybe 30", "Ravi 20 and actually make that", "split 120 with nobody",
            "split 60 with Ravi", "split 120 with unknown 20 and Mira 50 and Dev",
            "split 120 with Ravi minus 20", "split 120 with Ravi and 30 percent to Mira"
        )) {
            assertNull(plan(text), text)
        }
    }
}
