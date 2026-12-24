package app.tracksss.ui.settings

import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.tracksss.R
import app.tracksss.sync.LocalSync
import app.tracksss.sync.SyncStatus
import app.tracksss.ui.ActionButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.panelPadding

private const val LAN_PERMISSION = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
internal fun LocalSyncPanel(sync: LocalSync) {
    val context = LocalContext.current
    val lifecycle = (LocalActivity.current as? LifecycleOwner)?.lifecycle
    var session by remember { mutableStateOf<LocalSync.Session?>(null) }
    var denied by remember { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        denied = !allowed
        if (allowed && lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) == true) session = sync.session()
    }

    val active = session
    val status = active?.status?.collectAsState()?.value ?: SyncStatus.Off
    LaunchedEffect(active?.id) { active?.run() }
    DisposableEffect(active?.id, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                active?.close()
                if (active != null) session = null
            }
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            active?.close()
        }
    }
    SectionTitle(stringResource(R.string.local_sync_title))
    Panel(Modifier.padding(panelPadding)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.local_sync_explanation))
            when (status) {
                is SyncStatus.Ready -> {
                    Text(stringResource(R.string.local_sync_keep_open))
                    SelectionContainer {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                stringResource(R.string.local_sync_address, status.address),
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                stringResource(R.string.local_sync_fingerprint, status.pin),
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                stringResource(R.string.local_sync_code, status.code),
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    }
                    status.lastSync?.let { Text(stringResource(R.string.local_sync_last, dateAndTime(it))) }
                }

                SyncStatus.Starting -> Text(stringResource(R.string.local_sync_starting))

                SyncStatus.NoWifi -> Text(stringResource(R.string.local_sync_no_wifi))

                SyncStatus.Failed -> Text(stringResource(R.string.local_sync_failed))

                SyncStatus.TooManyAttempts -> Text(stringResource(R.string.local_sync_too_many))

                SyncStatus.Off -> Unit
            }
            if (denied) {
                Text(stringResource(R.string.local_sync_permission), color = MaterialTheme.colorScheme.error)
            }
            if (status is SyncStatus.Ready || status == SyncStatus.Starting) {
                OutlineButton(onClick = {
                    active?.close()
                    session = null
                }) { Text(stringResource(R.string.local_sync_stop)) }
            } else {
                ActionButton(onClick = {
                    active?.close()
                    denied = false
                    if (Build.VERSION.SDK_INT >= 37 &&
                        context.checkSelfPermission(LAN_PERMISSION) != PackageManager.PERMISSION_GRANTED
                    ) {
                        permission.launch(LAN_PERMISSION)
                    } else {
                        session = sync.session()
                    }
                }) { Text(stringResource(R.string.local_sync_start)) }
            }
        }
    }
}
