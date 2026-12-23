package app.tracksss.ui.home

import androidx.compose.foundation.background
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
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
import app.tracksss.ui.EmptyPanel
import app.tracksss.ui.LedgerColors
import app.tracksss.ui.LinkButton
import app.tracksss.ui.Panel
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.SmsAccess
import app.tracksss.ui.label
import app.tracksss.ui.panelPadding
import app.tracksss.ui.payments.PaymentRow
import app.tracksss.ui.rupees
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private const val RECENT = 8
private const val TOP_CATEGORIES = 5

/** @param payments null until they have been read from the database. */
@OptIn(ExperimentalMaterial3Api::class)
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
    onVoice: () -> Unit,
    pendingSplits: @Composable () -> Unit,
    allowedApps: Set<String>?,
    canReadApps: Boolean,
    onOpenApps: () -> Unit,
    onDeclineApps: () -> Unit,
    backupDue: Boolean,
    onSnoozeBackup: () -> Unit,
    onOpenSettingsScreen: () -> Unit,
    tabs: @Composable () -> Unit
) {
    var period by rememberSaveable { mutableStateOf(Period.MONTH) }
    val today = LocalDate.now()
    val series = remember(payments, month, period, today) {
        activitySeries(payments.orEmpty(), month, period, today)
    }
    val categories = remember(payments, month) {
        val items = payments.orEmpty().filter { monthOf(it.payment.occurredAt) == month }
        totalsOf(items.map { it.toLedgerItem() }).byCategory.toList().sortedByDescending { it.second.paise }
    }
    val firstMonth = remember(payments) { payments?.lastOrNull()?.let { monthOf(it.payment.occurredAt) } }
    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.background(headerBrush),
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    actionIconContentColor = MaterialTheme.colorScheme.onSurface
                ),
                title = { Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall) },
                actions = {
                    IconButton(onClick = onVoice) {
                        Icon(painterResource(R.drawable.ic_mic), stringResource(R.string.voice_split))
                    }
                    IconButton(onClick = onAddCash) {
                        Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_cash))
                    }
                    IconButton(onClick = onOpenReview) {
                        val count = pluralStringResource(R.plurals.needs_review, reviewCount, reviewCount)
                        androidx.compose.material3.BadgedBox(badge = {
                            if (reviewCount >
                                0
                            ) {
                                androidx.compose.material3.Badge(containerColor = MaterialTheme.colorScheme.primary)
                            }
                        }) { Icon(painterResource(R.drawable.ic_bell), count) }
                    }
                    IconButton(onClick = onOpenSettingsScreen) {
                        Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
                    }
                }
            )
        },
        bottomBar = tabs
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            // One item that is always present. The list keeps its first item in place, so if these were separate items,
            // anything that loads late would appear above the top of the screen.
            item(key = "top") {
                Column {
                    if (payments != null) {
                        ActivityChart(series, period, { period = it }) {
                            MonthPicker(month, firstMonth, onMonth)
                        }
                        if (payments.isNotEmpty() && series.payments.isEmpty()) {
                            Text(stringResource(R.string.period_empty), Modifier.padding(20.dp))
                        }
                    }
                    pendingSplits()
                    if (payments?.isEmpty() == true && progress == null && smsAccess == SmsAccess.ALLOWED) {
                        EmptyPanel(stringResource(R.string.payments_empty), R.drawable.ic_list)
                    }
                    if (smsAccess != SmsAccess.ALLOWED) {
                        SmsAccessCard(smsAccess == SmsAccess.BLOCKED, onAllowSms, onOpenSettings)
                    }
                    if (progress != null) ImportProgress(progress)
                }
            }
            items(series.payments.take(RECENT), key = { it.id }) { item ->
                PaymentRow(item, overview = true) { onOpenPayment(item.id) }
            }
            if (!payments.isNullOrEmpty()) {
                item(key = "all") {
                    LinkButton(onClick = onSeeAll, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.see_all))
                    }
                }
            }
            item(key = "status") {
                Column {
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
                    SectionTitle(stringResource(R.string.category_month, month.label()))
                    Categories(categories, onOpenCategory)
                }
            }
            item(key = "space") { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
internal fun MonthPicker(month: YearMonth, first: YearMonth?, onMonth: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onMonth(month.minusMonths(1)) }, enabled = first != null && month > first) {
            Icon(painterResource(R.drawable.ic_previous), stringResource(R.string.previous_month))
        }
        Text(
            text = month.format(DateTimeFormatter.ofPattern("MMM yyyy")),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() }
        )
        IconButton(onClick = { onMonth(month.plusMonths(1)) }, enabled = month < YearMonth.now()) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.next_month))
        }
    }
}

/** Keep monthly categories compact until expanded. */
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
                LinkButton(onClick = { showAll = !showAll }, modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(stringResource(if (showAll) R.string.show_fewer else R.string.show_all_categories))
                }
            }
        }
    }
}
