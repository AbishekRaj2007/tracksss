package app.tracksss.ui.voice

import android.Manifest
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.core.voice.Allocation
import app.tracksss.data.PaymentEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import app.tracksss.ui.TracksssTheme
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class VoiceSplitScreenTest {
    @Test
    fun rejectNegativeAnswerThenConfirmNewCommandOnce() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java)
        val activity = controller.get()
        activity.setTheme(R.style.Theme_Tracksss)
        shadowOf(activity.application).grantPermissions(Manifest.permission.RECORD_AUDIO)
        controller.setup()
        assertEquals(0, activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        assertEquals(androidx.lifecycle.Lifecycle.State.RESUMED, activity.lifecycle.currentState)
        val debit = PaymentEntity(
            1, 6000, Direction.DEBIT, PaymentKind.NORMAL, System.currentTimeMillis(),
            null, "Cafe", null, PaymentOrigin.MANUAL
        )
        val item = PaymentItem(debit, "Cafe", PaymentKind.NORMAL, null)
        val saved = mutableListOf<Allocation>()
        val session = mutableIntStateOf(0)
        val responses = ArrayDeque(
            listOf("Mira 25 Ravi 20 rest mine", "Do not confirm", "Split sixty equally with Ravi and Mira", "Confirm")
        )
        activity.setContent {
            TracksssTheme {
                key(session.intValue) {
                    VoiceSplitScreen(
                        target = item.id, payments = listOf(item), people = emptyList(), aliases = emptyList(),
                        onBack = {}, onSettings = {}, onManual = {},
                        onSave = { payment, allocation, _ ->
                            assertEquals(item, payment)
                            saved.add(allocation)
                        },
                        onSaved = {},
                        listen = { _, ready ->
                            ready()
                            Heard(responses.removeFirst())
                        }
                    )
                }
            }
        }
        val main = shadowOf(Looper.getMainLooper())
        fun advanceFrames() {
            repeat(20) {
                Snapshot.sendApplyNotifications()
                main.idleFor(16, TimeUnit.MILLISECONDS)
            }
        }
        advanceFrames()
        assertTrue(saved.isEmpty())
        repeat(5) { advanceFrames() }
        assertEquals(2, responses.size)
        assertTrue(saved.isEmpty())
        session.intValue++
        advanceFrames()
        assertTrue(saved.isEmpty())
        repeat(5) { advanceFrames() }
        assertTrue(responses.isEmpty())
        assertEquals(listOf(Allocation(Money(2000), listOf("Ravi" to Money(2000), "Mira" to Money(2000)))), saved)
        controller.pause().stop().destroy()
    }
}
