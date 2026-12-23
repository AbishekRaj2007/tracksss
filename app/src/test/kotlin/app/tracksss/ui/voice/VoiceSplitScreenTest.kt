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
        val queued = mutableListOf<Allocation>()
        val session = mutableIntStateOf(0)
        val responses = ArrayDeque(
            listOf("Mira 25 Ravi 20 rest mine", "Do not confirm", "Split sixty equally with Ravi and Mira", "Confirm")
        )
        activity.setContent {
            TracksssTheme {
                key(session.intValue) {
                    val missing = session.intValue == 2
                    VoiceSplitScreen(
                        target = if (missing) null else item.id,
                        payments = if (missing) emptyList() else listOf(item),
                        people = emptyList(), aliases = emptyList(),
                        onBack = {}, onSettings = {}, onManual = {},
                        onSave = { payment, allocation, _ ->
                            assertEquals(item, payment)
                            saved.add(allocation)
                        },
                        onQueue = { total, allocation, _, _ ->
                            assertTrue(missing)
                            assertEquals(Money(6000), total)
                            queued.add(allocation)
                        },
                        onSaved = {},
                        listen = { _, ready, partial ->
                            ready()
                            if (missing && responses.size == 2) {
                                partial("Split 60 with Ravi")
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    kotlinx.coroutines.delay(400)
                                }
                            }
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
        responses.addAll(listOf("Split 60, Ravi 25, Mira 20, rest mine", "Confirm"))
        session.intValue++
        advanceFrames()
        assertTrue(queued.isEmpty())
        advanceFrames()
        assertEquals(1, responses.size)
        assertTrue(queued.isEmpty())
        repeat(5) { advanceFrames() }
        assertEquals(Allocation(Money(1500), listOf("Ravi" to Money(2500), "Mira" to Money(2000))), queued.single())
        assertEquals(1, saved.size)
        controller.pause().stop().destroy()
    }
}
