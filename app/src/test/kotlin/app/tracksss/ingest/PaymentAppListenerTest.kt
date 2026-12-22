package app.tracksss.ingest

import android.app.Application
import android.app.Notification
import android.app.Person
import android.os.Process
import android.service.notification.StatusBarNotification
import androidx.test.core.app.ApplicationProvider
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PaymentAppListenerTest {
    @Suppress("DEPRECATION")
    private fun read(build: Notification.Builder.() -> Unit) = PaymentAppListener.alertFrom(
        StatusBarNotification(
            "app.testpay",
            "app.testpay",
            1,
            null,
            10_000,
            0,
            0,
            Notification.Builder(ApplicationProvider.getApplicationContext<Application>(), "channel")
                .setWhen(5_000)
                .apply(build)
                .build(),
            Process.myUserHandle(),
            7_000
        )
    )

    @Test
    fun `reads the title and the long text`() {
        val alert = read {
            setContentTitle("Paid to City Metro")
            setContentText("₹45.50")
            style = Notification.BigTextStyle().bigText("₹45.50 from your account")
        }!!
        assertEquals("Paid to City Metro\n₹45.50 from your account", alert.body)
        assertEquals("app.testpay", alert.sender)
        assertEquals(7_000, alert.receivedAt)
        assertEquals(5_000, alert.sentAt)
        assertNull(alert.chatName)
    }

    @Test
    fun `knows a chat from an app's own notification`() {
        val alert = read {
            style = Notification.MessagingStyle(Person.Builder().setName("Me").build())
                .addMessage("I sent you Rs 500", 5_000, Person.Builder().setName("Ravi").build())
        }!!
        assertEquals("I sent you Rs 500", alert.body)
        assertEquals("Ravi", alert.chatName)
    }

    @Test
    fun `skips summaries, progress and empty notifications`() {
        assertNull(read { setContentTitle("2 payments").setGroup("a").setGroupSummary(true) })
        assertNull(read { setContentTitle("Paying ₹20").setOngoing(true) })
        assertNull(read { })
    }
}
