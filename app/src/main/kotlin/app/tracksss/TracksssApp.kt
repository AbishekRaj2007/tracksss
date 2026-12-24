package app.tracksss

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import app.tracksss.backup.Backup
import app.tracksss.backup.BackupStore
import app.tracksss.backup.FileActions
import app.tracksss.backup.paymentsCsv
import app.tracksss.data.LoanRepository
import app.tracksss.data.PaymentRepository
import app.tracksss.data.TracksssDatabase
import app.tracksss.ingest.InboxScanner
import app.tracksss.ingest.ScanWorker
import app.tracksss.lock.AppLock
import app.tracksss.notify.DueWorker
import app.tracksss.notify.Notifier
import app.tracksss.sync.LocalSync
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.settings by preferencesDataStore("settings")
private val lastScanKey = longPreferencesKey("last_inbox_scan")
private val allowedAppsKey = stringSetPreferencesKey("allowed_apps")
private val lockKey = booleanPreferencesKey("app_lock")
private val lastBackupKey = longPreferencesKey("last_backup")
private val backupReminderKey = longPreferencesKey("backup_reminder")
private val askedToNotifyKey = booleanPreferencesKey("asked_to_notify")

/** Creates the few objects that live as long as the app. */
class TracksssApp : Application() {
    /** For work that should finish even if the screen that started it goes away. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val database by lazy { Room.databaseBuilder(this, TracksssDatabase::class.java, "tracksss.db").build() }

    val repository by lazy { PaymentRepository(database) }

    val loans by lazy { LoanRepository(database, repository.payments) }

    val notifier by lazy { Notifier(this) }

    val scanner by lazy {
        InboxScanner(
            context = this,
            repository = repository,
            readLastScan = { settings.data.first()[lastScanKey] },
            saveLastScan = { time -> settings.edit { it[lastScanKey] = time } },
            onAdded = ::announce
        )
    }

    /** Apps whose notifications may be read. Empty until the user chooses some, and null before they decide. */
    val appChoice: Flow<Set<String>?> by lazy { settings.data.map { it[allowedAppsKey] }.distinctUntilChanged() }

    suspend fun allowedApps(): Set<String> = appChoice.first().orEmpty()

    suspend fun allowApp(packageName: String, allow: Boolean) {
        settings.edit {
            val now = it[allowedAppsKey].orEmpty()
            it[allowedAppsKey] = if (allow) now + packageName else now - packageName
        }
    }

    /** The user doesn't want to set this up, so don't suggest it again. */
    suspend fun declineApps() {
        settings.edit { it[allowedAppsKey] = it[allowedAppsKey].orEmpty() }
    }

    val lockOn: Flow<Boolean> by lazy { settings.data.map { it[lockKey] == true }.distinctUntilChanged() }

    val lock by lazy { AppLock(lockOn, SystemClock::elapsedRealtime) }

    suspend fun setLock(on: Boolean) {
        settings.edit { it[lockKey] = on }
    }

    val lastBackup: Flow<Long?> by lazy { settings.data.map { it[lastBackupKey] }.distinctUntilChanged() }

    val backupReminder: Flow<Long?> by lazy { settings.data.map { it[backupReminderKey] }.distinctUntilChanged() }

    /** Suggests the first backup after a week of use. Later calls change nothing. */
    suspend fun startBackupReminders() {
        settings.edit { if (it[backupReminderKey] == null) it[backupReminderKey] = daysFromNow(FIRST_BACKUP_DAYS) }
    }

    suspend fun snoozeBackup() {
        settings.edit { it[backupReminderKey] = daysFromNow(BACKUP_DAYS) }
    }

    private val backups by lazy { BackupStore(database) }

    internal val localSync by lazy {
        LocalSync(
            this,
            database.invalidationTracker.createFlow("payment", "person", "ledger_entry", "merchant"),
            backups::dashboardSnapshot
        )
    }

    val files by lazy {
        FileActions(
            scope = scope,
            files = contentResolver,
            createBackup = { backups.create(allowedApps(), System.currentTimeMillis()) },
            onBackedUp = {
                snoozeBackup()
                settings.edit { it[lastBackupKey] = System.currentTimeMillis() }
            },
            createCsv = {
                val names = loans.people.first().associate { it.id to it.name }
                paymentsCsv(this, repository.payments.first(), names)
            },
            readBackup = backups::read,
            restoreBackup = ::restore
        )
    }

    private suspend fun restore(backup: Backup) {
        scanner.betweenScans {
            // Forgotten first: whatever happens next, the inbox is read from the start again, which finds payments
            // newer than the backup and changes nothing for the rest.
            settings.edit { it.remove(lastScanKey) }
            backups.restore(backup)
            settings.edit {
                if (backup.allowedApps.isEmpty()) it.remove(allowedAppsKey) else it[allowedAppsKey] = backup.allowedApps
                it[lastBackupKey] = backup.createdAt
            }
            snoozeBackup()
            notifier.cancelAll()
            DueWorker.replaceAll(this, loans.dueFrom(LocalDate.now().toEpochDay()))
        }
        scope.launch { scanner.scan() }
    }

    override fun onCreate() {
        super.onCreate()
        ScanWorker.schedule(this)
    }

    /** Notifies about payments that were just found. Older ones, found by a late scan, are no longer news. */
    suspend fun announce(paymentIds: List<Long>) {
        if (paymentIds.isEmpty()) return
        loans.autoSettle(paymentIds)
        val recent = System.currentTimeMillis() - NEWS_MILLIS
        val questions = loans.questions.first().associateBy { it.item.id }
        repository.payments.first()
            .filter { it.id in paymentIds && it.payment.occurredAt > recent }
            .forEach { notifier.paymentAdded(it, questions[it.id]) }
    }

    /** True the first time only, so the user is asked about notifications once. */
    suspend fun shouldAskToNotify(): Boolean {
        if (settings.data.first()[askedToNotifyKey] == true) return false
        settings.edit { it[askedToNotifyKey] = true }
        return true
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60 * 1000L
        const val NEWS_MILLIS = DAY_MILLIS
        const val FIRST_BACKUP_DAYS = 7
        const val BACKUP_DAYS = 30

        fun daysFromNow(days: Int) = System.currentTimeMillis() + days * DAY_MILLIS
    }
}
