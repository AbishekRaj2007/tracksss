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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import app.tracksss.core.ledger.Totals
import app.tracksss.core.ledger.totalsOf
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.data.monthOf
import app.tracksss.ingest.ScanProgress
import app.tracksss.ui.CategoryBar
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.SmsAccess
import app.tracksss.ui.label
import app.tracksss.ui.panelPadding
import app.tracksss.ui.payments.byDay
import app.tracksss.ui.payments.paymentsByDay
import app.tracksss.ui.rupees
import java.time.YearMonth

private const val RECENT = 8
private const val TOP_CATEGORIES = 5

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
    tabs: @Composable () -> Unit
) {
    val inMonth = remember(payments, month) {
        payments.orEmpty().filter { monthOf(it.payment.occurredAt) == month }
    }
    val totals = remember(inMonth) { totalsOf(inMonth.map { it.toLedgerItem() }) }
    val categories = remember(totals) { totals.byCategory.toList().sortedByDescending { it.second.paise } }
    val recent = remember(inMonth) { byDay(inMonth.take(RECENT)) }
    val firstMonth = remember(payments) { payments?.lastOrNull()?.let { monthOf(it.payment.occurredAt) } }

    ScreenFrame(
        title = stringResource(R.string.app_name),
        actions = {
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
        },
        tabs = tabs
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
                    if (!payments.isNullOrEmpty()) {
                        MonthPanel(month, firstMonth, totals, onMonth)
                        if (inMonth.isEmpty()) Text(stringResource(R.string.month_empty), Modifier.padding(20.dp))
                    } else if (payments != null && progress == null && smsAccess == SmsAccess.ALLOWED) {
                        Text(stringResource(R.string.payments_empty), Modifier.padding(20.dp))
                    }
                    if (reviewCount > 0) ReviewCard(reviewCount, onOpenReview)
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
                    if (payments != null) LoansCard(people, onOpenPeople)
                }
            }
            if (categories.isNotEmpty()) {
                item(key = "categories") {
                    SectionTitle(stringResource(R.string.trends_categories))
                    Categories(categories, onOpenCategory)
                }
            }
            if (inMonth.isNotEmpty()) {
                paymentsByDay(recent, onOpenPayment)
            }
            if (!payments.isNullOrEmpty()) {
                item(key = "all") {
                    TextButton(onClick = onSeeAll, modifier = Modifier.padding(horizontal = 8.dp)) {
                        Text(stringResource(R.string.see_all))
                    }
                }
            }
            // Room to scroll the last row clear of the button.
            item(key = "space") { Spacer(Modifier.height(88.dp)) }
        }
    }
}

/** What the app is mostly opened for: how much was spent this month. */
@Composable
private fun MonthPanel(month: YearMonth, first: YearMonth?, totals: Totals, onMonth: (YearMonth) -> Unit) {
    Panel(Modifier.padding(panelPadding)) {
        MonthPicker(month, first, onMonth)
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
                .semantics(mergeDescendants = true) {}
        ) {
            val muted = MaterialTheme.colorScheme.onSurfaceVariant
            Text(stringResource(R.string.spent), color = muted)
            Text(
                totals.spent.rupees(),
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center
            )
            Text(stringResource(R.string.trend_received, totals.received.rupees()), color = muted)
        }
    }
}

@Composable
private fun MonthPicker(month: YearMonth, first: YearMonth?, onMonth: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = first != null && month > first) {
            Icon(painterResource(R.drawable.ic_previous), stringResource(R.string.previous_month))
        }
        Text(
            text = month.label(),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).semantics { heading() }
        )
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.next_month))
        }
    }
}

/** The largest few, so the latest payments below stay within reach. */
@Composable
private fun Categories(categories: List<Pair<Category?, Money>>, onOpen: (Category?) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val isLong = categories.size > TOP_CATEGORIES + 1
    val shown = if (isLong && !showAll) categories.take(TOP_CATEGORIES) else categories
    Panel(Modifier.padding(panelPadding)) {
        Column(modifier = Modifier.padding(vertical = 8.dp)) {
            shown.forEach { (category, amount) ->
                CategoryBar(category, amount, categories.first().second, onClick = { onOpen(category) })
            }
            if (isLong) {
                TextButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(if (showAll) R.string.show_fewer else R.string.show_all_categories))
                }
            }
        }
    }
}
