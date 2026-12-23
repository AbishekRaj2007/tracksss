package app.tracksss.ui.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.ui.ActionButton
import app.tracksss.ui.Initial
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SectionTitle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private data class InstalledApp(val packageName: String, val name: String)

/** Only decides what is listed first. None of them is read until the user turns it on. */
private val knownPaymentApps = setOf(
    "com.google.android.apps.nbu.paisa.user",
    "com.phonepe.app",
    "net.one97.paytm",
    "in.org.npci.upiapp",
    "com.dreamplug.androidapp",
    "in.amazon.mShop.android.shopping"
)

/** @param hasAccess whether Android lets this app read notifications at all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppsScreen(
    allowed: Set<String>,
    hasAccess: Boolean,
    onBack: () -> Unit,
    onAllow: (String, Boolean) -> Unit,
    onOpenAccess: () -> Unit,
    onOpenAppInfo: () -> Unit
) {
    val context = LocalContext.current
    val apps by produceState(initialValue = emptyList<InstalledApp>()) {
        value = withContext(Dispatchers.IO) { installedApps(context) }
    }
    // Decided once, so a row doesn't jump to another place when it is switched on.
    val chosenBefore = rememberSaveable { allowed.toList() }
    val (likely, others) = apps.partition { it.packageName in knownPaymentApps || it.packageName in chosenBefore }

    ScreenFrame(stringResource(R.string.apps_title), onBack) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "top") {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.apps_explanation), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!hasAccess) {
                        Panel {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(
                                    stringResource(R.string.apps_access_title),
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(stringResource(R.string.apps_access_steps))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    ActionButton(onClick = onOpenAccess) {
                                        Text(stringResource(R.string.apps_open_access))
                                    }
                                    OutlineButton(onClick = onOpenAppInfo) {
                                        Text(stringResource(R.string.apps_open_info))
                                    }
                                }
                            }
                        }
                    }
                }
            }
            appList(R.string.apps_likely, likely, allowed, onAllow)
            appList(R.string.apps_others, others, allowed, onAllow)
        }
    }
}

private fun LazyListScope.appList(
    title: Int,
    apps: List<InstalledApp>,
    allowed: Set<String>,
    onAllow: (String, Boolean) -> Unit
) {
    if (apps.isEmpty()) return
    item(key = "title-$title") { SectionTitle(stringResource(title)) }
    items(apps, key = { it.packageName }) { app ->
        val on = app.packageName in allowed
        ListItem(
            leadingContent = { Initial(app.name) },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            modifier = Modifier.toggleable(on, role = Role.Switch) { onAllow(app.packageName, it) }
        ) { Text(app.name) }
    }
}

private fun installedApps(context: Context): List<InstalledApp> {
    val packages = context.packageManager
    return packages
        .queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map {
            InstalledApp(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packages).toString())
        }
        .filter { it.packageName != context.packageName }
        .distinctBy { it.packageName }
        .sortedBy { it.name.lowercase() }
}

/** The app's name as the user knows it, or its technical name when it has been removed. */
fun appName(context: Context, packageName: String): String = try {
    context.packageManager.getApplicationInfo(packageName, 0).loadLabel(context.packageManager).toString()
} catch (_: PackageManager.NameNotFoundException) {
    packageName
}
