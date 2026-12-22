package app.tracksss.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PaymentRepositoryTest {
    private val db =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java).build()
    private val repository = PaymentRepository(db)
    private val minute = 60_000L
    private val hour = 60 * minute
    private val start = 1_767_600_000_000L
    private val withReference = "Rs.320.00 debited from A/c XX1234 to SWIGGY on 05-01-26. Ref 000000000001"
    private val noReference = "Rs.20.00 debited from A/c XX1234 to CITY METRO on 05-01-26."
    private val foreign = "USD 20.00 spent on Credit Card XX3456 at CLOUD HOST on 05-Jan-26."

    @After
    fun close() = db.close()

    private fun live(body: String, at: Long = start, sentAt: Long? = null, source: AlertSource = AlertSource.SMS) =
        IncomingAlert(source, "VM-TESTBK", body, at, sentAt, smsId = null)

    private fun inbox(body: String, id: Long, at: Long = start, sentAt: Long? = null) =
        IncomingAlert(AlertSource.SMS, "VM-TESTBK", body, at, sentAt, smsId = id)

    private suspend fun process(vararg alerts: IncomingAlert) =
        repository.process(alerts.toList(), PaymentOrigin.AUTOMATIC).size

    private suspend fun payments() = repository.payments.first().map { it.payment }

    private suspend fun review() = repository.unclearAlerts.first()

    @Test
    fun `saves what the alert says`() = runTest {
        assertEquals(1, process(live(withReference)))
        val payment = payments().single()
        assertEquals(Money(32_000), payment.amount)
        assertEquals(Direction.DEBIT, payment.direction)
        assertEquals("SWIGGY", payment.counterparty)
        assertEquals("1234", payment.accountEnding)
        assertEquals("000000000001", payment.reference)
        assertEquals(start, payment.occurredAt)
    }

    @Test
    fun `importing the same inbox twice adds nothing`() = runTest {
        val alerts = arrayOf(inbox(withReference, 1), inbox(noReference, 2), inbox(foreign, 3))
        assertEquals(2, process(*alerts))
        assertEquals(0, process(*alerts))
        assertEquals(2, payments().size)
        assertEquals(1, review().size)
    }

    @Test
    fun `a new SMS seen live and then in the inbox counts once, in either order`() = runTest {
        process(live(noReference, start), inbox(noReference, 1, start + 2_000))
        process(inbox(noReference, 2, start + hour), live(noReference, start + hour + 2_000))
        assertEquals(2, payments().size)
        assertTrue(payments().all { it.possibleDuplicateOf == null })
    }

    @Test
    fun `a delayed SMS counts once when the inbox only keeps the time it was sent`() = runTest {
        process(live(noReference, at = start + 5 * hour, sentAt = start), inbox(noReference, 1, at = start))
        assertEquals(1, payments().size)
    }

    @Test
    fun `two real payments with identical text are both kept, and the user is asked`() = runTest {
        process(inbox(noReference, 1, start), inbox(noReference, 2, start + minute))
        assertEquals(2, payments().size)
        assertEquals(1, payments().count { it.possibleDuplicateOf != null })
    }

    @Test
    fun `a reused inbox id with different text is a new alert`() = runTest {
        process(inbox(withReference, 1), inbox(noReference, 1, start + hour))
        assertEquals(2, payments().size)
    }

    @Test
    fun `an SMS and a notification for one payment merge, and can be separated again`() = runTest {
        process(live("Paid Rs.320 to Swiggy Limited", source = AlertSource.NOTIFICATION))
        process(live(withReference, start + minute))
        val merged = payments().single()
        assertEquals("000000000001", merged.reference)
        assertEquals("1234", merged.accountEnding)

        val alerts = repository.alertsFor(merged.id).first()
        assertEquals(2, alerts.size)
        repository.separate(alerts.single { it.source == AlertSource.SMS }.id)
        assertEquals(2, payments().size)
        assertEquals(listOf(null, "000000000001"), payments().map { it.reference }.sortedBy { it ?: "" })
    }

    @Test
    fun `ignored messages leave nothing behind`() = runTest {
        process(live("482913 is the OTP for your txn of Rs.500.00 at AMAZON."))
        assertTrue(payments().isEmpty())
        val stored = withContext(Dispatchers.IO) {
            db.query("SELECT COUNT(*) FROM alert", null).use {
                it.moveToFirst()
                it.getInt(0)
            }
        }
        assertEquals(0, stored)
    }

    @Test
    fun `an unclear alert becomes a payment once the user gives the amount`() = runTest {
        process(inbox(foreign, 1))
        repository.resolve(review().single().id, Money(175_000), Direction.DEBIT)
        assertTrue(review().isEmpty())
        assertEquals("CLOUD HOST", payments().single().counterparty)
        assertEquals(0, process(inbox(foreign, 1)))
    }

    @Test
    fun `removed payments and alerts do not come back on the next scan`() = runTest {
        process(inbox(withReference, 1), inbox(foreign, 2))
        repository.remove(payments().single().id)
        repository.dismiss(review().single().id)
        process(inbox(withReference, 1), inbox(foreign, 2))
        assertTrue(payments().isEmpty())
        assertTrue(review().isEmpty())
    }

    @Test
    fun `answering that two payments are the same merges them`() = runTest {
        process(inbox(noReference, 1, start), inbox(noReference, 2, start + minute))
        repository.confirmSame(payments().single { it.possibleDuplicateOf != null }.id)
        val merged = payments().single()
        assertNull(merged.possibleDuplicateOf)
        assertEquals(2, repository.alertsFor(merged.id).first().size)
    }

    @Test
    fun `answering that two payments are different keeps both`() = runTest {
        process(inbox(noReference, 1, start), inbox(noReference, 2, start + minute))
        repository.confirmDifferent(payments().single { it.possibleDuplicateOf != null }.id)
        assertEquals(2, payments().count { it.possibleDuplicateOf == null })
    }

    @Test
    fun `removing a payment clears questions about it`() = runTest {
        process(inbox(noReference, 1, start), inbox(noReference, 2, start + minute))
        repository.remove(payments().single { it.possibleDuplicateOf == null }.id)
        assertNull(payments().single().possibleDuplicateOf)
    }

    private suspend fun items() = repository.payments.first()

    @Test
    fun `a corrected category applies to past and future payments of that merchant`() = runTest {
        val unknown = "Rs.50.00 debited from A/c XX1234 to %s on 05-01-26. Ref %s"
        process(live(unknown.format("SHREE CORNER", "111111")), live(unknown.format("OTHER PLACE", "222222")))
        val payment = items().single { it.name == "SHREE CORNER" }
        assertNull(payment.category)

        repository.setCategory(payment.id, BuiltInCategory.FOOD, forEveryPayment = true)
        process(live(unknown.format("Shree Corner Pvt Ltd", "333333"), start + hour))
        assertEquals(2, items().count { it.category == BuiltInCategory.FOOD })
        assertEquals(1, items().count { it.needsCategory })
    }

    @Test
    fun `a category can be changed for one payment only`() = runTest {
        process(live(withReference), live(withReference.replace("001", "002"), start + hour))
        repository.setCategory(items().first().id, BuiltInCategory.OTHER, forEveryPayment = false)
        assertEquals(listOf(BuiltInCategory.OTHER, BuiltInCategory.FOOD), items().map { it.category })
        repository.setCategory(items().first().id, BuiltInCategory.TRAVEL, forEveryPayment = true)
        assertEquals(listOf(BuiltInCategory.TRAVEL, BuiltInCategory.TRAVEL), items().map { it.category })
    }

    @Test
    fun `marking a name as my own account covers every payment, and can be undone`() = runTest {
        val out = "Rs.900.00 debited from A/c XX1234 to MY NAME on 05-01-26. Ref 111111"
        val into = "Rs.900.00 credited to A/c XX5678 from MY NAME on 05-01-26. Ref 222222"
        process(live(out), live(into))
        repository.setKind(items().first().id, PaymentKind.SELF_TRANSFER)
        assertTrue(items().all { it.kind == PaymentKind.SELF_TRANSFER && it.category == null })
        repository.setKind(items().last().id, PaymentKind.NORMAL)
        assertTrue(items().all { it.kind == PaymentKind.NORMAL })
    }

    @Test
    fun `a new name is remembered and helps find the category`() = runTest {
        process(live("Rs.60.00 debited from A/c XX1234 to VPA q100000001@okbank. Ref 111111"))
        repository.rename(items().single().id, "Corner Bakery")
        assertEquals("Corner Bakery" to BuiltInCategory.FOOD, items().single().let { it.name to it.category })
        repository.rename(items().single().id, " ")
        assertEquals("q100000001@okbank" to null, items().single().let { it.name to it.category })
    }

    @Test
    fun `a payment without a name can be categorised and named by itself`() = runTest {
        process(live("Rs.60.00 debited from A/c XX1234. Ref 111111"))
        repository.setCategory(items().single().id, BuiltInCategory.RENT, forEveryPayment = true)
        repository.rename(items().single().id, "House")
        assertEquals("House" to BuiltInCategory.RENT, items().single().let { it.name to it.category })
    }

    @Test
    fun `cash spending is saved with its category`() = runTest {
        repository.addCash(Money(4_000), "Tea stall", null, start)
        repository.addCash(Money(9_000), "", BuiltInCategory.TRAVEL, start + 1)
        assertEquals(listOf(BuiltInCategory.TRAVEL, BuiltInCategory.FOOD), items().map { it.category })
        assertTrue(items().all { it.payment.inCash && it.payment.origin == PaymentOrigin.MANUAL })
    }
}
