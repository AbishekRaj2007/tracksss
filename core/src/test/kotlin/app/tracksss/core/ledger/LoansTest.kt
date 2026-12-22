package app.tracksss.core.ledger

import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LoansTest {
    private fun changes(vararg rupees: Long) =
        rupees.mapIndexed { index, amount -> BalanceChange(Money(amount * 100), index + 1L) }

    @Test
    fun `money you give raises what they owe, and money you get lowers it`() {
        assertEquals(Money(500), owedAfter(Direction.DEBIT, Money(500)))
        assertEquals(Money(-500), owedAfter(Direction.CREDIT, Money(500)))
    }

    @Test
    fun `part payments leave the rest owed`() {
        assertEquals(Money(30_000), balanceOf(changes(500, -200)))
        assertEquals(Money(-10_000), balanceOf(changes(500, -600)))
    }

    @Test
    fun `a debt counts from when it last began`() {
        assertEquals(1, owedSince(changes(500, -200, 100)))
        assertEquals(3, owedSince(changes(500, -500, 200)))
        assertEquals(2, owedSince(changes(500, -800)))
        assertNull(owedSince(changes(500, -500)))
        assertNull(owedSince(emptyList()))
    }

    @Test
    fun `the order of entries does not matter`() {
        assertEquals(3, owedSince(changes(500, -500, 200).reversed()))
    }

    @Test
    fun `recognises a person by first name`() {
        assertTrue(mayBeSamePerson("Ravi", "RAVI KUMAR S"))
        assertTrue(mayBeSamePerson("Ravi Kumar", "ravi@okbank"))
        assertFalse(mayBeSamePerson("Ravi", "RAVINDRA"))
        assertFalse(mayBeSamePerson("Ravi", "KUMAR RAVI"))
        assertFalse(mayBeSamePerson("R Kumar", "R SURESH"))
        assertFalse(mayBeSamePerson("Ravi", null))
    }

    @Test
    fun `asks about a repayment only when money moves the right way`() {
        assertTrue(couldBeRepayment(Direction.CREDIT, balance = Money(1)))
        assertTrue(couldBeRepayment(Direction.DEBIT, balance = Money(-1)))
        assertFalse(couldBeRepayment(Direction.DEBIT, balance = Money(1)))
        assertFalse(couldBeRepayment(Direction.CREDIT, balance = Money(-1)))
        assertFalse(couldBeRepayment(Direction.CREDIT, balance = Money(0)))
    }
}
