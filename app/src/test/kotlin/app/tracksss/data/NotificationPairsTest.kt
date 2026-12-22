package app.tracksss.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.Direction
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The same payment reported by SMS and by one or more apps. */
@RunWith(RobolectricTestRunner::class)
class NotificationPairsTest {
    private val db =
        Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), TracksssDatabase::class.java).build()
    private val repository = PaymentRepository(db)
    private val second = 1_000L
    private val minute = 60 * second
    private val start = 1_767_600_000_000L

    @After
    fun close() = db.close()

    private fun sms(at: Long = start, reference: String = "000000000001", to: String = "SWIGGY") = IncomingAlert(
        AlertSource.SMS,
        "VM-TESTBK",
        "Rs.320.00 debited from A/c XX1234 to $to on 05-01-26. Ref $reference",
        at,
        sentAt = null,
        smsId = null
    )

    private fun app(at: Long = start, body: String = "You paid ₹320 to Swiggy", name: String = "app.testpay") =
        IncomingAlert(AlertSource.NOTIFICATION, name, body, at, sentAt = at, smsId = null)

    private suspend fun process(vararg alerts: IncomingAlert) =
        alerts.sumOf { repository.process(listOf(it), PaymentOrigin.AUTOMATIC).size }

    private suspend fun payments() = repository.payments.first().map { it.payment }

    @Test
    fun `an SMS and a notification make one payment, whichever comes first`() = runTest {
        assertEquals(1, process(sms(start), app(start + 20 * second)))
        assertEquals(1, process(app(start + 60 * minute), sms(start + 61 * minute, "000000000002")))
        assertEquals(2, payments().size)
        assertTrue(payments().all { it.counterparty == "SWIGGY" && it.reference != null })
        assertTrue(payments().all { it.possibleDuplicateOf == null })
        payments().forEach { assertEquals(2, repository.alertsFor(it.id).first().size) }
    }

    @Test
    fun `an SMS found later by the inbox scan joins the notification`() = runTest {
        process(app(start), sms(start + 5 * second).copy(smsId = 9))
        assertEquals("1234", payments().single().accountEnding)
    }

    @Test
    fun `a payment with no SMS still appears`() = runTest {
        process(app())
        assertEquals("Swiggy", payments().single().counterparty)
    }

    @Test
    fun `two apps and an SMS make one payment`() = runTest {
        val bank = "Transaction alert\nINR 320.00 debited from A/c XX1234 to SWIGGY. Ref 000000000001"
        process(app(), app(start + second, bank, "app.testbank"), sms(start + 9 * second))
        assertEquals(1, payments().size)
    }

    @Test
    fun `equal payments minutes apart stay two when both sources report both`() = runTest {
        process(sms(start), app(start + 5 * second), sms(start + 4 * minute, "000000000002"), app(start + 5 * minute))
        assertEquals(2, payments().size)
        assertTrue(payments().all { it.possibleDuplicateOf == null })
    }

    @Test
    fun `showing a notification again adds nothing`() = runTest {
        val first = app()
        assertEquals(1, process(first, first, app(start + 10 * second), first.copy(receivedAt = start + 60 * minute)))
        assertEquals(1, repository.alertsFor(payments().single().id).first().size)
    }

    @Test
    fun `the same text minutes later is asked about, not dropped`() = runTest {
        process(app(start), app(start + 3 * minute))
        assertEquals(1, payments().count { it.possibleDuplicateOf != null })
    }

    @Test
    fun `an app-only payment is not swallowed by an equal one to someone else`() = runTest {
        process(sms(), app(start + 5 * minute, "You paid ₹320 to City Bakery"))
        assertEquals(2, payments().size)
        assertEquals(1, payments().count { it.possibleDuplicateOf != null })
    }

    @Test
    fun `a real name beats a payment address`() = runTest {
        process(sms(to = "VPA teashop@okbank"), app(body = "You paid ₹320 to Tea Shop"))
        assertEquals("Tea Shop", payments().single().counterparty)
    }

    @Test
    fun `an unclear notification joins its SMS once the user explains it`() = runTest {
        process(sms(), app(start + second, "Ravi paid ₹320 for lunch"))
        val unclear = repository.unclearAlerts.first().single()
        repository.resolve(unclear.id, payments().single().amount, Direction.DEBIT)
        assertEquals(1, payments().size)
        assertTrue(repository.unclearAlerts.first().isEmpty())
    }

    @Test
    fun `chats are not stored`() = runTest {
        process(app(body = "I sent you Rs 500").copy(chatName = "Ravi"))
        assertTrue(payments().isEmpty() && repository.unclearAlerts.first().isEmpty())
    }
}
