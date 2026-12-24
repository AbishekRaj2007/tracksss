package app.tracksss.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.backup.FileActions
import app.tracksss.backup.FileStatus
import app.tracksss.ui.ActionButton
import app.tracksss.ui.LinkButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.panelPadding
import app.tracksss.ui.panelRowColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Everything the settings screen shows and does. The file pickers belong to the activity. */
class SettingsControls(
    val lockOn: Flow<Boolean>,
    /** Whether the phone itself has a PIN, pattern or password, which the lock depends on. */
    val canLock: StateFlow<Boolean>,
    val onToggleLock: () -> Unit,
    val lastBackup: Flow<Long?>,
    /** When to suggest a backup, or null when it hasn't been decided. */
    val backupReminder: Flow<Long?>,
    val onSnoozeBackup: () -> Unit,
    val files: FileActions,
    val onBackUp: () -> Unit,
    val onRestore: () -> Unit,
    val onExport: () -> Unit,
    val localSync: @Composable () -> Unit = {}
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(controls: SettingsControls, paymentCount: Int, onBack: () -> Unit, onOpenApps: () -> Unit) {
    val lockOn by controls.lockOn.collectAsState(initial = false)
    val canLock by controls.canLock.collectAsState()
    val lastBackup by controls.lastBackup.collectAsState(initial = null)
    val status by controls.files.status.collectAsState()
    val isReady = status != FileStatus.Working

    ScreenFrame(stringResource(R.string.settings_title), onBack) { padding ->
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
            Panel(Modifier.padding(panelPadding)) {
                ListItem(
                    trailingContent = {
                        Icon(painterResource(R.drawable.ic_next), null, tint = MaterialTheme.colorScheme.primary)
                    },
                    supportingContent = { Text(stringResource(R.string.apps_setting)) },
                    colors = panelRowColors(),
                    modifier = Modifier.clickable(onClick = onOpenApps)
                ) { Text(stringResource(R.string.apps_title)) }
                HorizontalDivider(Modifier.padding(horizontal = 16.dp))
                ListItem(
                    supportingContent = {
                        Text(stringResource(if (canLock) R.string.lock_setting else R.string.lock_needs_pin))
                    },
                    trailingContent = { Switch(checked = lockOn, onCheckedChange = null, enabled = canLock) },
                    colors = panelRowColors(),
                    modifier = Modifier.toggleable(lockOn, enabled = canLock, role = Role.Switch) {
                        controls.onToggleLock()
                    }
                ) { Text(stringResource(R.string.lock_title)) }
            }

            controls.localSync()

            SectionTitle(stringResource(R.string.backup_title))
            Panel(Modifier.padding(panelPadding)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.backup_explanation))
                    Text(
                        lastBackup?.let { stringResource(R.string.backup_last, dateAndTime(it)) }
                            ?: stringResource(R.string.backup_none)
                    )
                    if (!isReady) LinearProgressIndicator(Modifier.fillMaxWidth())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ActionButton(onClick = controls.onBackUp, enabled = isReady) {
                            Text(stringResource(R.string.backup_now))
                        }
                        OutlineButton(onClick = controls.onRestore, enabled = isReady) {
                            Text(stringResource(R.string.restore))
                        }
                    }
                }
            }

            SectionTitle(stringResource(R.string.export_title))
            Panel(Modifier.padding(panelPadding)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.export_explanation))
                    OutlineButton(onClick = controls.onExport, enabled = isReady) {
                        Text(stringResource(R.string.export_now))
                    }
                }
            }
        }
    }
    StatusDialog(status, paymentCount, controls.files)
}

@Composable
private fun StatusDialog(status: FileStatus, paymentCount: Int, files: FileActions) {
    when (status) {
        FileStatus.Idle, FileStatus.Working -> Unit

        is FileStatus.Finished -> AlertDialog(
            onDismissRequest = files::dismiss,
            confirmButton = { LinkButton(onClick = files::dismiss) { Text(stringResource(R.string.ok)) } },
            text = { Text(stringResource(status.message)) }
        )

        is FileStatus.ConfirmRestore -> {
            val inFile = status.backup.paymentCount
            AlertDialog(
                onDismissRequest = files::dismiss,
                title = { Text(stringResource(R.string.restore_question)) },
                text = {
                    Text(
                        stringResource(
                            R.string.restore_details,
                            dateAndTime(status.backup.createdAt),
                            pluralStringResource(R.plurals.payment_count, inFile, inFile),
                            pluralStringResource(R.plurals.payment_count, paymentCount, paymentCount)
                        )
                    )
                },
                confirmButton = {
                    LinkButton(onClick = {
                        files.dismiss()
                        files.restore(status.backup)
                    }) { Text(stringResource(R.string.restore)) }
                },
                dismissButton = {
                    LinkButton(onClick = files::dismiss) { Text(stringResource(R.string.cancel)) }
                }
            )
        }
    }
}
