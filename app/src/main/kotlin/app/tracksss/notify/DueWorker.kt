package app.tracksss.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.tracksss.TracksssApp
import app.tracksss.data.LedgerEntryEntity
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZonedDateTime

/** Reminds the user on the morning a loan is due, unless it has been settled by then. */
class DueWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as TracksssApp
        val entryId = inputData.getLong(ENTRY, 0)
        app.loans.stillOwed(entryId)?.let { app.notifier.due(entryId, it) }
        return Result.success()
    }

    companion object {
        private const val ENTRY = "entry"
        private val morning = LocalTime.of(9, 0)

        fun schedule(context: Context, entryId: Long, dueOn: Long) {
            val request = OneTimeWorkRequestBuilder<DueWorker>()
                .setInitialDelay(delayUntil(dueOn, ZonedDateTime.now()))
                .setInputData(workDataOf(ENTRY to entryId))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("due-$entryId", ExistingWorkPolicy.REPLACE, request)
        }

        /** After a restore: forgets every reminder and sets the ones that are still to come. */
        fun replaceAll(context: Context, entries: List<LedgerEntryEntity>) {
            // Work is always tagged with the name of its class.
            WorkManager.getInstance(context).cancelAllWorkByTag(DueWorker::class.java.name)
            entries.forEach { entry -> entry.dueOn?.let { schedule(context, entry.id, it) } }
        }

        fun delayUntil(dueOn: Long, now: ZonedDateTime): Duration =
            Duration.between(now, LocalDate.ofEpochDay(dueOn).atTime(morning).atZone(now.zone))
                .coerceAtLeast(Duration.ZERO)
    }
}
