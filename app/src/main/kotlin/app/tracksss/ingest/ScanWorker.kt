package app.tracksss.ingest

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tracksss.TracksssApp
import java.util.concurrent.TimeUnit

/** Scans the inbox a few times a day, in case the phone stopped the app from seeing a message arrive. */
class ScanWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        (applicationContext as TracksssApp).scanner.scan()
        return Result.success()
    }

    companion object {
        private const val NAME = "inbox-scan"
        private const val HOURS = 6L

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<ScanWorker>(HOURS, TimeUnit.HOURS).build()
            )
        }
    }
}
