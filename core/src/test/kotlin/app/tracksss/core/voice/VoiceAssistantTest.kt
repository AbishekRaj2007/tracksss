package app.tracksss.core.voice

import app.tracksss.core.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class VoiceAssistantTest {
    private fun parse(text: String) = parseVoiceCommand(text, mapOf("Mira" to "Mira Rao"), listOf("Food"))

    @Test
    fun queriesAndDrafts() {
        assertEquals(VoiceCommand.Balance("Mira Rao"), parse("How much does Mira owe me?"))
        assertEquals(VoiceCommand.Balance(null), parse("Who owes me?"))
        assertEquals(
            VoiceCommand.Spending(SpendingPeriod.LAST_MONTH, "Food"),
            parse("How much did I spend on food last month?")
        )
        assertEquals(VoiceCommand.CashExpense(Money(15000), "Lunch"), parse("Record 150 cash spent on lunch"))
        assertEquals(VoiceCommand.CashExpense(Money(15000), "Lunch"), parse("Spent 150 cash on lunch"))
        assertEquals(
            VoiceCommand.Repayment("Mira Rao", Money(50000), true, false),
            parse("Mira returned five hundred today")
        )
        assertEquals(VoiceCommand.Repayment("Mira Rao", Money(50000), false, true), parse("I repaid Mira 500 in cash"))
        assertNull(parse("Mira returned 500 or 600"))
        assertNull(parse("Ray returned 500"))
        assertNull(parse("Spent 150 on lunch"))
    }
}
