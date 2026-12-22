package app.tracksss.ingest

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony.Sms
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.data.IncomingAlert
import app.tracksss.data.PaymentOrigin
import app.tracksss.data.PaymentRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ScanProgress(val done: Int, val total: Int)

/** Reads the phone's SMS inbox: everything the first time, then whatever could have been missed since. */
class InboxScanner(
    private val context: Context,
    private val repository: PaymentRepository,
    private val readLastScan: suspend () -> Long?,
    private val saveLastScan: suspend (Long) -> Unit,
    /** Called with payments found after the first import. */
    private val onAdded: suspend (List<Long>) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis
) {
    private val mutex = Mutex()
    private val mutableProgress = MutableStateFlow<ScanProgress?>(null)

    /** Null when no first import is running. */
    val progress: StateFlow<ScanProgress?> = mutableProgress.asStateFlow()

    /** Runs something that must not happen during a scan. */
    suspend fun <T> betweenScans(action: suspend () -> T): T = mutex.withLock { action() }

    suspend fun scan() = mutex.withLock {
        if (context.checkSelfPermission(Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return@withLock
        }
        val startedAt = now()
        val lastScan = readLastScan()
        try {
            val finished = withContext(Dispatchers.IO) { read(lastScan) }
            // Saved only after a complete scan, so an interrupted one starts again. Repeats change nothing.
            if (finished) saveLastScan(startedAt)
        } finally {
            mutableProgress.value = null
        }
    }

    private suspend fun read(lastScan: Long?): Boolean {
        val since = if (lastScan == null) 0 else lastScan - OVERLAP_MILLIS
        val origin = if (lastScan == null) PaymentOrigin.IMPORT else PaymentOrigin.AUTOMATIC
        val cursor =
            context.contentResolver.query(
                Sms.Inbox.CONTENT_URI,
                arrayOf(Sms._ID, Sms.ADDRESS, Sms.BODY, Sms.DATE, Sms.DATE_SENT),
                "${Sms.DATE} >= ?",
                arrayOf(since.toString()),
                "${Sms.DATE} ASC"
            ) ?: return false
        cursor.use {
            val batch = mutableListOf<IncomingAlert>()
            while (it.moveToNext()) {
                batch +=
                    IncomingAlert(
                        source = AlertSource.SMS,
                        sender = it.getString(1).orEmpty(),
                        body = it.getString(2).orEmpty(),
                        receivedAt = it.getLong(3),
                        sentAt = it.getLong(4).takeIf { sent -> sent > 0 },
                        smsId = it.getLong(0)
                    )
                if (batch.size == BATCH_SIZE || it.isLast) {
                    val added = repository.process(batch, origin)
                    if (lastScan != null) onAdded(added)
                    batch.clear()
                    if (lastScan == null) mutableProgress.value = ScanProgress(it.position + 1, it.count)
                }
            }
        }
        return true
    }

    private companion object {
        const val BATCH_SIZE = 200

        // Covers messages that arrived late or while another scan was running.
        const val OVERLAP_MILLIS = 2 * 24 * 60 * 60 * 1000L
    }
}
