package app.tracksss.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.data.PersonBalance
import app.tracksss.ingest.ScanProgress
import app.tracksss.ui.ActionButton
import app.tracksss.ui.LinkButton
import app.tracksss.ui.Panel
import app.tracksss.ui.SummaryPanel
import app.tracksss.ui.loans.LoanTotals
import app.tracksss.ui.panelPadding

@Composable
internal fun SmsAccessCard(blocked: Boolean, onAllowSms: () -> Unit, onOpenSettings: () -> Unit) {
    SummaryPanel(Modifier.padding(panelPadding)) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.access_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(if (blocked) R.string.access_blocked else R.string.access_reason),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ActionButton(onClick = if (blocked) onOpenSettings else onAllowSms) {
                Text(stringResource(if (blocked) R.string.open_settings else R.string.allow_sms))
            }
        }
    }
}

/** @param onDecline null when this is a problem to fix and not just a suggestion. */
@Composable
internal fun SetUpCard(title: Int, text: Int, onOpen: () -> Unit, onDecline: (() -> Unit)? = null) {
    Panel(Modifier.padding(panelPadding)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ActionButton(onClick = onOpen) { Text(stringResource(R.string.apps_set_up)) }
                if (onDecline != null) LinkButton(onClick = onDecline) { Text(stringResource(R.string.not_now)) }
            }
        }
    }
}

@Composable
internal fun ImportProgress(progress: ScanProgress) {
    Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.importing, progress.done, progress.total))
        LinearProgressIndicator(
            progress = { progress.done.toFloat() / progress.total },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Stands out from the other panels, because these payments aren't counted properly until they are checked. */
@Composable
internal fun ReviewCard(count: Int, onClick: () -> Unit) {
    Panel(Modifier.padding(panelPadding), MaterialTheme.colorScheme.primaryContainer, onClick) {
        TitleRow(pluralStringResource(R.plurals.needs_review, count, count))
    }
}

/** Always shown, because it is also the way to add a cash loan. */
@Composable
internal fun LoansCard(people: List<PersonBalance>, onClick: () -> Unit) {
    Panel(Modifier.padding(panelPadding), onClick = onClick) {
        TitleRow(stringResource(R.string.loans_title))
        LoanTotals(people, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp))
    }
}

/** The arrow shows that the whole panel opens another screen. */
@Composable
private fun TitleRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(16.dp)) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Icon(painterResource(R.drawable.ic_next), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
}
