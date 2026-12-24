package app.tracksss

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.lifecycleScope
import app.tracksss.ingest.PaymentAppListener
import app.tracksss.lock.LockScreen
import app.tracksss.lock.LockState
import app.tracksss.notify.DueWorker
import app.tracksss.notify.Notifier
import app.tracksss.ui.OpenRequest
import app.tracksss.ui.SmsAccess
import app.tracksss.ui.TracksssTheme
import app.tracksss.ui.TracksssUi
import app.tracksss.ui.settings.LocalSyncPanel
import app.tracksss.ui.settings.SettingsControls
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val smsAccess = MutableStateFlow(SmsAccess.NOT_ASKED)

    private val notificationAccess = MutableStateFlow(false)

    private val askForSms =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            // Android stops showing its question after a refusal, or straight away for apps installed from a file.
            val canAskAgain = smsPermissions.any(::shouldShowRequestPermissionRationale)
            if (!hasSmsAccess() && !canAskAgain) smsAccess.value = SmsAccess.BLOCKED
        }

    private val askToNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val canLock = MutableStateFlow(false)

    private val confirmToUnlock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode == RESULT_OK) (application as TracksssApp).lock.unlock()
    }

    /** Asked for both ways: turning it on proves that unlocking works, and turning it off needs the owner. */
    private val confirmToChangeLock = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (it.resultCode != RESULT_OK) return@registerForActivityResult
        val app = application as TracksssApp
        app.lock.unlock()
        app.scope.launch { app.setLock(!app.lockOn.first()) }
    }

    private val chooseBackupFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) (application as TracksssApp).files.backUp(uri)
        }

    private val openBackupFile = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) (application as TracksssApp).files.openBackup(uri)
    }

    private val chooseCsvFile =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
            if (uri != null) (application as TracksssApp).files.exportCsv(uri)
        }

    /** The screen a notification asked for, until it has been opened. */
    private val requested = MutableStateFlow<OpenRequest?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)
        // After a restart the screens restore themselves, and the old request must not open again.
        if (savedInstanceState == null) requested.value = requestIn(intent)
        val app = application as TracksssApp
        lifecycleScope.launch { app.startBackupReminders() }
        lifecycleScope.launch { app.lockOn.collect(::hideFromRecents) }
        val settings = settingsControls(app)
        setContent {
            // Kept while the lock screen is showing, so unlocking returns to the same place.
            val screens = rememberSaveableStateHolder()
            when (app.lock.state.collectAsState(initial = null).value) {
                null -> Unit
                LockState.LOCKED -> TracksssTheme { LockScreen(onUnlock = { confirmOwner(confirmToUnlock) }) }
                LockState.OPEN -> screens.SaveableStateProvider("app") { Screens(app, settings) }
            }
        }
    }

    @Composable
    private fun Screens(app: TracksssApp, settings: SettingsControls) {
        TracksssUi(
            repository = app.repository,
            loans = app.loans,
            requested = requested,
            onDueDate = { entryId, dueOn -> DueWorker.schedule(app, entryId, dueOn) },
            onPaymentSeen = app.notifier::cancelPayment,
            scope = app.scope,
            scanProgress = app.scanner.progress,
            smsAccess = smsAccess,
            onAllowSms = { askForSms.launch(smsPermissions) },
            onOpenSettings = {
                startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)
                    )
                )
            },
            appChoice = app.appChoice,
            notificationAccess = notificationAccess,
            onAllowApp = { name, allow -> app.scope.launch { app.allowApp(name, allow) } },
            onDeclineApps = { app.scope.launch { app.declineApps() } },
            onOpenNotificationAccess = ::openNotificationAccess,
            settings = settings
        )
    }

    private fun settingsControls(app: TracksssApp) = SettingsControls(
        lockOn = app.lockOn,
        canLock = canLock,
        onToggleLock = { confirmOwner(confirmToChangeLock) },
        lastBackup = app.lastBackup,
        backupReminder = app.backupReminder,
        onSnoozeBackup = { app.scope.launch { app.snoozeBackup() } },
        files = app.files,
        onBackUp = { chooseBackupFile.launch("tracksss-backup-${LocalDate.now()}.json") },
        // Some file apps don't know what kind of file a backup is, so any can be picked. It is checked after that.
        onRestore = { openBackupFile.launch(arrayOf("*/*")) },
        onExport = { chooseCsvFile.launch("tracksss-payments-${LocalDate.now()}.csv") },
        localSync = { LocalSyncPanel(app.localSync) }
    )

    /**
     * Android's own screen, which takes a fingerprint, face, PIN, pattern or password and needs no permission. The
     * newer replacement would need another library.
     */
    @Suppress("DEPRECATION")
    private fun confirmOwner(launcher: ActivityResultLauncher<Intent>) {
        val keyguard = getSystemService(KeyguardManager::class.java)
        val screen = keyguard.createConfirmDeviceCredentialIntent(
            getString(R.string.app_name),
            getString(R.string.unlock_reason)
        )
        // Null when the phone no longer has a PIN. Then nothing can be asked, and the phone itself is open anyway.
        if (screen != null) launcher.launch(screen) else (application as TracksssApp).lock.unlock()
    }

    /** Keeps amounts out of the picture of this app in the list of recent apps while the lock is on. */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else {
            window.setFlags(
                if (hide) WindowManager.LayoutParams.FLAG_SECURE else 0,
                WindowManager.LayoutParams.FLAG_SECURE
            )
        }
    }

    override fun onStart() {
        super.onStart()
        (application as TracksssApp).lock.onReturn()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) (application as TracksssApp).lock.onLeave()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        requestIn(intent)?.let { requested.value = it }
    }

    private fun requestIn(intent: Intent): OpenRequest? {
        if (intent.action == OPEN_VOICE) {
            return OpenRequest.Voice(intent.getLongExtra(Notifier.EXTRA_ID, 0).takeIf { it > 0 })
        }
        val id = intent.getLongExtra(Notifier.EXTRA_ID, 0).takeIf { it > 0 } ?: return null
        return when (intent.action) {
            OPEN_PAYMENT -> OpenRequest.Payment(id)
            OPEN_LOAN -> OpenRequest.Loan(id)
            OPEN_SPLIT -> OpenRequest.Split(id)
            OPEN_PERSON -> OpenRequest.Person(id)
            else -> null
        }
    }

    /** Straight to this app's own switch where Android has such a page, otherwise the list of all apps. */
    private fun openNotificationAccess() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS).putExtra(
                Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                PaymentAppListener.component(this).flattenToString()
            )
        } else {
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        }
        startActivity(intent)
    }

    /** Also runs after the permission question closes and after returning from Settings. */
    override fun onResume() {
        super.onResume()
        canLock.value = getSystemService(KeyguardManager::class.java).isDeviceSecure
        notificationAccess.value = PaymentAppListener.hasAccess(this)
        PaymentAppListener.reconnect(this)
        if (notificationAccess.value) askToNotifyOnce(application as TracksssApp)
        if (hasSmsAccess()) {
            smsAccess.value = SmsAccess.ALLOWED
            val app = application as TracksssApp
            app.scope.launch { app.scanner.scan() }
            askToNotifyOnce(app)
        } else if (smsAccess.value == SmsAccess.ALLOWED) {
            smsAccess.value = SmsAccess.NOT_ASKED
        }
    }

    private fun askToNotifyOnce(app: TracksssApp) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val permission = Manifest.permission.POST_NOTIFICATIONS
        if (checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) return
        lifecycleScope.launch { if (app.shouldAskToNotify()) askToNotify.launch(permission) }
    }

    private fun hasSmsAccess() = smsPermissions.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    companion object {
        const val OPEN_VOICE = "app.tracksss.VOICE_SPLIT"
        const val OPEN_PAYMENT = "app.tracksss.OPEN_PAYMENT"
        const val OPEN_LOAN = "app.tracksss.OPEN_LOAN"
        const val OPEN_SPLIT = "app.tracksss.OPEN_SPLIT"
        const val OPEN_PERSON = "app.tracksss.OPEN_PERSON"
        private val smsPermissions = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
    }
}
