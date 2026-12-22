package app.tracksss.lock

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

enum class LockState { LOCKED, OPEN }

/**
 * Decides when the app must be unlocked again. Starting the app always needs it, and so does coming back after more
 * than a minute away, which leaves time to look something up in another app.
 *
 * @param clock milliseconds that keep counting while the phone sleeps and can't be changed by setting the time.
 */
class AppLock(enabled: Flow<Boolean>, private val clock: () -> Long) {
    private val unlocked = MutableStateFlow(false)
    private var leftAt: Long? = null

    val state: Flow<LockState> =
        combine(enabled, unlocked) { on, open -> if (on && !open) LockState.LOCKED else LockState.OPEN }
            .distinctUntilChanged()

    fun unlock() {
        unlocked.value = true
    }

    fun onLeave() {
        leftAt = clock()
    }

    fun onReturn() {
        val away = clock() - (leftAt ?: return)
        leftAt = null
        if (away > GRACE_MILLIS) unlocked.value = false
    }

    private companion object {
        const val GRACE_MILLIS = 60_000L
    }
}
