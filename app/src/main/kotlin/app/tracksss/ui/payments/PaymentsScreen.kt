package app.tracksss.ui.payments

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.data.PaymentFilter
import app.tracksss.data.PaymentItem
import app.tracksss.data.monthOf
import app.tracksss.ui.EmptyPanel
import app.tracksss.ui.FilterMenu
import app.tracksss.ui.LedgerField
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.label

@Composable
fun PaymentsScreen(
    payments: List<PaymentItem>,
    ownCategories: List<OwnCategory>,
    filter: PaymentFilter,
    onFilter: (PaymentFilter) -> Unit,
    onOpenPayment: (Long) -> Unit,
    tabs: @Composable () -> Unit
) {
    val days = remember(payments, filter) { byDay(payments.filter { filter.matches(it) }) }
    ScreenFrame(stringResource(R.string.all_payments), tabs = tabs) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
            item(key = "search") {
                LedgerField(
                    value = filter.text,
                    onValueChange = { onFilter(filter.copy(text = it)) },
                    placeholder = { Text(stringResource(R.string.search_hint)) },
                    colors = OutlinedTextFieldDefaults.colors(
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                )
            }
            item(key = "filters") { Filters(payments, ownCategories, filter, onFilter) }
            if (days.isEmpty()) {
                item(key = "empty") { EmptyPanel(stringResource(R.string.nothing_found), R.drawable.ic_search) }
            }
            paymentsByDay(days, onOpenPayment)
        }
    }
}

@Composable
private fun Filters(
    payments: List<PaymentItem>,
    ownCategories: List<OwnCategory>,
    filter: PaymentFilter,
    onFilter: (PaymentFilter) -> Unit
) {
    val months = remember(payments) { payments.map { monthOf(it.payment.occurredAt) }.distinct() }
    val accounts = remember(payments) { payments.mapNotNull { it.payment.accountEnding }.distinct().sorted() }
    FlowRow(
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterMenu(
            label = filter.month?.label(),
            anyLabel = stringResource(R.string.any_month),
            prompt = stringResource(R.string.filter_month),
            onClear = { onFilter(filter.copy(month = null)) },
            options = months.map { it.label() to { onFilter(filter.copy(month = it)) } }
        )
        val categories = (BuiltInCategory.entries + ownCategories).map {
            categoryLabel(it) to { onFilter(filter.copy(category = it, onlyUncategorised = false)) }
        }
        val uncategorised = categoryLabel(null) to { onFilter(filter.copy(category = null, onlyUncategorised = true)) }
        FilterMenu(
            label = if (filter.category != null || filter.onlyUncategorised) categoryLabel(filter.category) else null,
            anyLabel = stringResource(R.string.any_category),
            prompt = stringResource(R.string.category_label),
            onClear = { onFilter(filter.copy(category = null, onlyUncategorised = false)) },
            options = listOf(uncategorised) + categories
        )
        if (accounts.isNotEmpty()) {
            FilterMenu(
                label = filter.accountEnding?.let { stringResource(R.string.account_ending, it) },
                anyLabel = stringResource(R.string.any_account),
                prompt = stringResource(R.string.filter_account),
                onClear = { onFilter(filter.copy(accountEnding = null)) },
                options = accounts.map {
                    stringResource(R.string.account_ending, it) to { onFilter(filter.copy(accountEnding = it)) }
                }
            )
        }
    }
}
