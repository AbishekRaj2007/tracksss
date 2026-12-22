package app.tracksss.lock

import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AppLockTest {
    private val enabled = MutableStateFlow(true)
    private var now = 5_000_000L
    private val lock = AppLock(enabled) { now }

    private suspend fun assertState(expected: LockState) = assertEquals(expected, lock.state.first())

    private fun away(seconds: Int) {
        lock.onLeave()
        now += seconds * 1000L
        lock.onReturn()
    }

    @Test
    fun `starts locked and opens after unlocking`() = runTest {
        lock.onReturn()
        assertState(LockState.LOCKED)
        lock.unlock()
        assertState(LockState.OPEN)
    }

    @Test
    fun `a short time away keeps it open and a long one locks it`() = runTest {
        lock.unlock()
        away(seconds = 50)
        assertState(LockState.OPEN)
        away(seconds = 50)
        assertState(LockState.OPEN)
        away(seconds = 61)
        assertState(LockState.LOCKED)
    }

    @Test
    fun `leaving the unlock screen doesn't open it`() = runTest {
        away(seconds = 1)
        assertState(LockState.LOCKED)
    }

    @Test
    fun `never locks while it is turned off`() = runTest {
        enabled.value = false
        away(seconds = 600)
        assertState(LockState.OPEN)
    }
}
