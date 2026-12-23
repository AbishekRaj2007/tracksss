package app.tracksss.ui.trends

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.ledger.DatedItem
import app.tracksss.core.ledger.Totals
import app.tracksss.core.ledger.monthlyTotals
import app.tracksss.core.ledger.totalsBefore
import app.tracksss.data.PaymentItem
import app.tracksss.ui.CategoryBar
import app.tracksss.ui.EmptyPanel
import app.tracksss.ui.FilterMenu
import app.tracksss.ui.LedgerColors
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SectionTitle
import app.tracksss.ui.SummaryPanel
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.label
import app.tracksss.ui.localTime
import app.tracksss.ui.panelPadding
import app.tracksss.ui.rupees
import java.io.Serializable
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.launch

/** What the monthly bars show. A null category is spending that hasn't been categorised. */
private data class OneCategory(val category: Category?) : Serializable

/** @param firstMonth the month to start on. */
@Composable
fun TrendsScreen(payments: List<PaymentItem>, firstMonth: YearMonth, tabs: @Composable () -> Unit) {
    val now = remember(payments) { LocalDateTime.now() }
    val items = remember(payments) { payments.map { DatedItem(localTime(it.payment.occurredAt), it.toLedgerItem()) } }
    val months = remember(items) { monthlyTotals(items, YearMonth.from(now), MONTHS) }
    var chosenMonth by rememberSaveable { mutableStateOf(firstMonth) }
    var only by rememberSaveable { mutableStateOf<OneCategory?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    fun Totals.amount(): Money = only.let { if (it == null) spent else byCategory[it.category] ?: Money(0) }

    ScreenFrame(stringResource(R.string.trends_title), tabs = tabs) { padding ->
        val shown = months.find { it.month == chosenMonth } ?: months.lastOrNull()
        if (shown == null) {
            Box(Modifier.padding(padding)) { EmptyPanel(stringResource(R.string.trends_empty), R.drawable.ic_trends) }
            return@ScreenFrame
        }
        val before = remember(items, shown.month) { totalsBefore(items, shown.month, now) }
        val categories = remember(shown, before) {
            (shown.totals.byCategory.keys + before?.byCategory?.keys.orEmpty())
                .map { it to (shown.totals.byCategory[it] ?: Money(0)) }
                .sortedByDescending { it.second.paise }
        }
        val largest = categories.maxOfOrNull { it.second.paise } ?: 0
        LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = padding) {
            item(key = "top") {
                SummaryPanel(Modifier.padding(panelPadding)) {
                    CategoryChoice(months.flatMap { it.totals.byCategory.keys }.distinct(), only) { only = it }
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp).semantics(mergeDescendants = true) {},
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(shown.month.label(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(shown.totals.amount().rupees(), style = MaterialTheme.typography.displaySmall)
                        if (before != null) {
                            Text(
                                stringResource(
                                    R.string.trend_compared,
                                    change(shown.totals.amount(), before.amount()),
                                    periodBefore(shown.month, now)
                                )
                            )
                        }
                        if (only ==
                            null
                        ) {
                            Text(
                                stringResource(R.string.trend_received, shown.totals.received.rupees()),
                                color = LedgerColors.received
                            )
                        }
                    }
                    MonthBars(months.map { it.month to it.totals.amount() }, shown.month) { chosenMonth = it }
                }
            }
            if (categories.isNotEmpty()) {
                item(key = "categories") {
                    SectionTitle(stringResource(R.string.trends_categories))
                    Panel(Modifier.padding(panelPadding)) {
                        categories.forEach { (category, amount) ->
                            CategoryBar(
                                category = category,
                                amount = amount,
                                largest = Money(largest),
                                note = before?.let { change(amount, it.byCategory[category] ?: Money(0)) },
                                onClick = {
                                    only = OneCategory(category)
                                    scope.launch { listState.animateScrollToItem(0) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryChoice(present: List<Category?>, only: OneCategory?, onChoose: (OneCategory?) -> Unit) {
    val sorted = present.sortedWith(
        // The app's own order, then the user's categories by name, then what has none.
        compareBy({ it == null }, { (it as? BuiltInCategory)?.ordinal ?: Int.MAX_VALUE }, {
            (it as? OwnCategory)?.name?.lowercase()
        })
    )
    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        FilterMenu(
            label = only?.let { categoryLabel(it.category) },
            anyLabel = stringResource(R.string.trends_all),
            onClear = { onChoose(null) },
            options = sorted.map { categoryLabel(it) to { onChoose(OneCategory(it)) } }
        )
    }
}

/** For example "₹500 more". */
@Composable
private fun change(amount: Money, before: Money): String {
    val difference = amount - before
    return when {
        difference.paise > 0 -> stringResource(R.string.trend_more, difference.rupees())
        difference.paise < 0 -> stringResource(R.string.trend_less, (Money(0) - difference).rupees())
        else -> stringResource(R.string.trend_same)
    }
}

/** "November", or "1–22 November" while the month being compared isn't over. */
@Composable
private fun periodBefore(month: YearMonth, now: LocalDateTime): String {
    val before = month.minusMonths(1)
    val name = before.format(DateTimeFormatter.ofPattern("LLLL"))
    val isPart = month == YearMonth.from(now) && now.dayOfMonth < before.lengthOfMonth()
    return if (isPart) stringResource(R.string.trend_first_days, now.dayOfMonth, name) else name
}

/**
 * One bar for each month, with the chosen one highlighted. The chosen amount is written above the chart and the line
 * at the top is labelled, so the bars themselves need no numbers. Screen readers get every amount.
 */
@Composable
private fun MonthBars(months: List<Pair<YearMonth, Money>>, chosen: YearMonth, onChoose: (YearMonth) -> Unit) {
    val highest = months.maxOf { it.second.paise }
    Column(modifier = Modifier.padding(16.dp)) {
        if (highest > 0) {
            Text(
                Money(highest).rupees(),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {}
            )
            HorizontalDivider()
        }
        BoxWithConstraints {
            // Grows with the text, so a year under a bar never breaks in two.
            val textWidth = with(LocalDensity.current) { MaterialTheme.typography.labelMedium.fontSize.toDp() * 3 }
            // Fit whole months so the first visible label is readable on opening.
            val visible = (maxWidth / maxOf(MIN_SLOT, textWidth)).toInt().coerceIn(1, months.size)
            val slot = maxWidth / visible
            // Reversed, so it opens at the latest month.
            Row(modifier = Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true)) {
                months.forEach { (month, amount) ->
                    val description = stringResource(R.string.trend_month, month.label(), amount.rupees())
                    val colors = MaterialTheme.colorScheme
                    val isChosen = month == chosen
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(slot)
                            .selectable(isChosen, role = Role.RadioButton) { onChoose(month) }
                            .semantics { contentDescription = description }
                    ) {
                        Box(contentAlignment = Alignment.BottomCenter, modifier = Modifier.height(140.dp)) {
                            if (amount.paise > 0) Bar(amount.paise.toFloat() / highest, isChosen)
                        }
                        HorizontalDivider(modifier = Modifier.fillMaxWidth())
                        val showYear = month.monthValue == 1 || month == months.first().first
                        Text(
                            month.format(DateTimeFormatter.ofPattern(if (showYear) "LLL\nyyyy" else "LLL")),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isChosen) colors.primary else colors.onSurfaceVariant,
                            fontWeight = if (isChosen) FontWeight.Bold else null,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 8.dp).clearAndSetSemantics {}
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Bar(share: Float, isChosen: Boolean) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .width(24.dp)
            .fillMaxHeight(share.coerceAtLeast(MIN_SHARE))
            .background(
                if (isChosen) colors.primary else LedgerColors.transfer.copy(alpha = 0.58f),
                MaterialTheme.shapes.small
            )
    )
}

private const val MONTHS = 12
private const val MIN_SHARE = 0.01f
private val MIN_SLOT = 52.dp
