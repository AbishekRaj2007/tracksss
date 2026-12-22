package app.tracksss.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.ledger.totalsOf
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.data.monthOf
import app.tracksss.ingest.ScanProgress
import app.tracksss.ui.CategoryBar
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SmsAccess
import app.tracksss.ui.label
import app.tracksss.ui.payments.SectionTitle
import app.tracksss.ui.payments.byDay
import app.tracksss.ui.payments.paymentsByDay
import app.tracksss.ui.rupees
import java.time.YearMonth

private const val RECENT = 8

/** @param payments null until they have been read from the database. */
@Composable
fun HomeScreen(
    payments: List<PaymentItem>?,
    month: YearMonth,
    reviewCount: Int,
    people: List<PersonBalance>,
    smsAccess: SmsAccess,
    progress: ScanProgress?,
    onMonth: (YearMonth) -> Unit,
    onAllowSms: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenReview: () -> Unit,
    onOpenPayment: (Long) -> Unit,
    onOpenCategory: (Category?) -> Unit,
    onSeeAll: () -> Unit,
    onOpenPeople: () -> Unit,
    onAddCash: () -> Unit,
    allowedApps: Set<String>?,
    canReadApps: Boolean,
    onOpenApps: () -> Unit,
    onDeclineApps: () -> Unit,
    backupDue: Boolean,
    onSnoozeBackup: () -> Unit,
    onOpenSettingsScreen: () -> Unit,
    onOpenTrends: () -> Unit
) {
    val inMonth = remember(payments, month) {
        payments.orEmpty().filter { monthOf(it.payment.occurredAt) == month }
    }
    val totals = remember(inMonth) { totalsOf(inMonth.map { it.toLedgerItem() }) }
    val categories = remember(totals) { totals.byCategory.toList().sortedByDescending { it.second.paise } }
    val largest = categories.firstOrNull()?.second ?: Money(0)
    val recent = remember(inMonth) { byDay(inMonth.take(RECENT)) }
    val firstMonth = remember(payments) { payments?.lastOrNull()?.let { monthOf(it.payment.occurredAt) } }

    ScreenFrame(
        title = stringResource(R.string.app_name),
        actions = {
            IconButton(onClick = onSeeAll) {
                Icon(painterResource(R.drawable.ic_search), stringResource(R.string.search))
            }
            IconButton(onClick = onOpenSettingsScreen) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddCash,
                // The button hides its text from screen readers, so the icon has to carry the name.
                icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_cash)) },
                text = { Text(stringResource(R.string.add_cash)) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            // One item that is always present. The list keeps its first item in place, so if these were separate items,
            // anything that loads late would appear above the top of the screen.
            item(key = "top") {
                Column {
                    if (smsAccess != SmsAccess.ALLOWED) {
                        SmsAccessCard(smsAccess == SmsAccess.BLOCKED, onAllowSms, onOpenSettings)
                    }
                    if (progress != null) ImportProgress(progress)
                    when {
                        allowedApps == null -> if (smsAccess != SmsAccess.NOT_ASKED && progress == null) {
                            SetUpCard(R.string.apps_title, R.string.apps_suggest, onOpenApps, onDecline = onDeclineApps)
                        }

                        allowedApps.isNotEmpty() && !canReadApps -> SetUpCard(
                            R.string.apps_title,
                            R.string.apps_access_lost,
                            onOpenApps
                        )
                    }
                    if (backupDue && !payments.isNullOrEmpty()) {
                        SetUpCard(R.string.backup_title, R.string.backup_suggest, onOpenSettingsScreen, onSnoozeBackup)
                    }
                    if (reviewCount > 0) ReviewCard(reviewCount, onOpenReview)
                    if (payments != null) LoansCard(people, onOpenPeople)
                    if (!payments.isNullOrEmpty()) {
                        MonthPicker(month, firstMonth, onMonth)
                        MonthTotals(totals.spent, totals.received)
                        if (inMonth.isEmpty()) Text(stringResource(R.string.month_empty), Modifier.padding(16.dp))
                    } else if (payments != null && progress == null && smsAccess == SmsAccess.ALLOWED) {
                        Text(stringResource(R.string.payments_empty), Modifier.padding(16.dp))
                    }
                }
            }
            items(categories, key = { "category-${it.first}" }) { (category, amount) ->
                CategoryBar(category, amount, largest, onClick = { onOpenCategory(category) })
            }
            if (!payments.isNullOrEmpty()) {
                item(key = "trends") {
                    TextButton(onClick = onOpenTrends, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.trends_open))
                    }
                }
            }
            if (inMonth.isNotEmpty()) {
                item(key = "recent") { SectionTitle(stringResource(R.string.recent)) }
                paymentsByDay(recent, onOpenPayment)
            }
            if (!payments.isNullOrEmpty()) {
                item(key = "all") {
                    TextButton(onClick = onSeeAll, modifier = Modifier.padding(horizontal = 4.dp)) {
                        Text(stringResource(R.string.see_all))
                    }
                }
            }
            // Room to scroll the last row clear of the button.
            item(key = "space") { Spacer(Modifier.height(88.dp)) }
        }
    }
}

@Composable
private fun MonthPicker(month: YearMonth, first: YearMonth?, onMonth: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp)) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = first != null && month > first) {
            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.previous_month))
        }
        Text(
            text = month.label(),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
            Icon(painterResource(R.drawable.ic_forward), stringResource(R.string.next_month))
        }
    }
}

@Composable
private fun MonthTotals(spent: Money, received: Money) {
    Row(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(R.string.spent to spent, R.string.received to received).forEach { (label, amount) ->
            Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
                Text(stringResource(label), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(amount.rupees(), style = MaterialTheme.typography.headlineSmall)
            }
        }
    }
}
