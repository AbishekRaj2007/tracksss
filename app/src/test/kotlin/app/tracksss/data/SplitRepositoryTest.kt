package app.tracksss.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.ledger.totalsOf
import app.tracksss.core.parse.PaymentKind
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SplitRepositoryTest {
    private val db =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java).build()
    private val payments = PaymentRepository(db)
    private val loans = LoanRepository(db, payments.payments)
    private var clock = 1_767_600_000_000L

    @After
    fun close() = db.close()

    private suspend fun receive(body: String): Long {
        clock += 3_600_000
        return payments.process(
            listOf(IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, clock, null, null)),
            PaymentOrigin.AUTOMATIC
        ).single()
    }

    private suspend fun dinner() = receive("Rs.1200 debited from A/c XX1234 to PIZZA PLACE. Ref ${clock / 1000}")

    private suspend fun balances() = loans.people.first().associate { it.name to it.balance.paise / 100 }

    private suspend fun spent() = totalsOf(payments.payments.first().map { it.toLedgerItem() }).spent.paise / 100

    private fun rupees(amount: Long) = Money(amount * 100)

    @Test
    fun `a three way split adds your share, and undo restores everything`() = runTest {
        val id = dinner()
        assertTrue(loans.split(id, listOf("Ravi" to rupees(400), "Priya" to rupees(400))))
        assertEquals(400, spent())
        assertEquals(mapOf("Ravi" to 400L, "Priya" to 400L), balances())
        assertTrue(payments.payments.first().single().isSplit)

        payments.setKind(id, PaymentKind.NORMAL)
        assertEquals(1_200, spent())
        assertTrue(balances().values.all { it == 0L })
        assertFalse(payments.payments.first().single().isSplit)
    }

    @Test
    fun `splitting again replaces the shares`() = runTest {
        val id = dinner()
        loans.split(id, listOf("Ravi" to rupees(400), "Priya" to rupees(400)))
        loans.split(id, listOf("ravi" to rupees(700)))
        assertEquals(mapOf("Ravi" to 700L, "Priya" to 0L), balances())
        assertEquals(500, spent())
    }

    @Test
    fun `shares that do not fit change nothing`() = runTest {
        val id = dinner()
        loans.split(id, listOf("Ravi" to rupees(400)))
        assertFalse(loans.split(id, listOf("Ravi" to rupees(1_201))))
        assertFalse(loans.split(id, listOf(" " to rupees(100))))
        assertFalse(loans.split(id, emptyList()))
        assertEquals(mapOf("Ravi" to 400L), balances())
    }

    @Test
    fun `removing a split payment clears the balances`() = runTest {
        val id = dinner()
        loans.split(id, listOf("Ravi" to rupees(400)))
        payments.remove(id)
        assertEquals(mapOf("Ravi" to 0L), balances())
        assertEquals(0, spent())
    }

    @Test
    fun `a friend's share can be paid back`() = runTest {
        loans.split(dinner(), listOf("Ravi" to rupees(400)))
        val back = receive("Rs.400 credited to A/c XX1234 from RAVI KUMAR. Ref 000000000702")
        assertEquals(listOf(back), loans.questions.first().map { it.item.id })
        loans.record(back, PaymentKind.REPAYMENT, "Ravi")
        assertEquals(mapOf("Ravi" to 0L), balances())
        assertEquals(800, spent())
    }

    @Test
    fun `a split payment is not mistaken for paying someone back`() = runTest {
        loans.recordFriendPaid(rupees(100), "Ravi", "", null, clock)
        val id = receive("Rs.300 debited from A/c XX1234 to RAVI KUMAR. Ref 000000000703")
        assertEquals(listOf(id), loans.questions.first().map { it.item.id })
        loans.split(id, listOf("Priya" to rupees(150)))
        assertTrue(loans.questions.first().isEmpty())
    }

    @Test
    fun `a bill a friend paid counts your share and what you owe`() = runTest {
        loans.recordFriendPaid(rupees(400), "Ravi", "Cinema", BuiltInCategory.ENTERTAINMENT, clock)
        assertEquals(mapOf("Ravi" to -400L), balances())
        assertEquals(400, spent())
        val item = payments.payments.first().single()
        assertTrue(item.paidByFriend)
        assertFalse(item.isSplit)
        assertEquals(rupees(400), item.yourShare)
        assertEquals(BuiltInCategory.ENTERTAINMENT, item.category)
    }

    @Test
    fun `a bank alert is never merged with a bill a friend paid`() = runTest {
        loans.recordFriendPaid(rupees(1_200), "Ravi", "", null, clock + 3_600_000)
        dinner()
        assertEquals(2, payments.payments.first().size)
    }

    @Test
    fun `marking the shop as an own account leaves its split alone`() = runTest {
        loans.split(dinner(), listOf("Ravi" to rupees(400)))
        payments.setKind(dinner(), PaymentKind.SELF_TRANSFER)
        assertEquals(800, spent())
        assertEquals(mapOf("Ravi" to 400L), balances())
    }

    @Test
    fun `merging duplicates keeps the split`() = runTest {
        val body = "Rs.1200 debited from A/c XX1234 to PIZZA PLACE."
        val ids = listOf(0L, 60_000L).map {
            payments.process(
                listOf(IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, clock + it, null, clock + it)),
                PaymentOrigin.AUTOMATIC
            ).single()
        }
        loans.split(ids[1], listOf("Ravi" to rupees(400)))
        payments.confirmSame(ids[1])
        assertEquals(mapOf("Ravi" to 400L), balances())
        assertEquals(800, spent())
    }
}
