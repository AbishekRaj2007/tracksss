package app.tracksss.notify

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import app.tracksss.data.PersonBalance
import app.tracksss.data.RepaymentQuestion
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class NotifierTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val notifier = Notifier(app)

    @Before
    fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

    private fun item(direction: Direction, name: String?, kind: PaymentKind = PaymentKind.NORMAL) = PaymentItem.from(
        PaymentEntity(1, 40_000, direction, kind, 0, null, name, null, PaymentOrigin.AUTOMATIC),
        emptyMap()
    )

    private fun Notification.title() = extras.getString(Notification.EXTRA_TITLE)

    private fun Notification.text() = extras.getString(Notification.EXTRA_TEXT)

    private fun Notification.buttons() = actions.map { it.title.toString() }

    @Test
    fun `a debit offers voice and manual splitting and lending`() {
        notifier.paymentAdded(item(Direction.DEBIT, "Pizza Hut"), null)
        assertEquals("Paid ₹400 to Pizza Hut", shown.single().title())
        assertEquals(listOf("Voice Split", "Split", "Lent"), shown.single().buttons())
        assertTrue(shown.single().actions.all { it.actionIntent.isActivity })
        val intent = shadowOf(shown.single().actions.first().actionIntent).savedIntent
        assertEquals("app.tracksss.VOICE_SPLIT", intent.action)
        assertEquals(1L, intent.getLongExtra(Notifier.EXTRA_ID, 0))
    }

    @Test
    fun `money from someone who owes asks if it is a repayment`() {
        val item = item(Direction.CREDIT, "Ravi")
        val ravi = PersonBalance(1, "Ravi", Money(50_000), 0, 0)
        notifier.paymentAdded(item, RepaymentQuestion(item, ravi))
        assertEquals("Received ₹400 from Ravi", shown.single().title())
        assertEquals("Is this a repayment? Ravi owes you ₹500.", shown.single().text())
        assertEquals(listOf("Yes", "No"), shown.single().buttons())
    }

    @Test
    fun `stays quiet when there is nothing to decide or no permission`() {
        notifier.paymentAdded(item(Direction.DEBIT, null, PaymentKind.CARD_BILL), null)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        notifier.paymentAdded(item(Direction.DEBIT, null), null)
        assertTrue(shown.isEmpty())
    }

    @Test
    fun `reminders come at nine on the day, or at once when that has passed`() {
        val day = LocalDate.of(2026, 1, 10)
        val now = day.minusDays(1).atTime(21, 0).atZone(ZoneId.of("Asia/Kolkata"))
        assertEquals(Duration.ofHours(12), DueWorker.delayUntil(day.toEpochDay(), now))
        assertEquals(Duration.ZERO, DueWorker.delayUntil(day.toEpochDay(), now.plusDays(1)))
    }
}
