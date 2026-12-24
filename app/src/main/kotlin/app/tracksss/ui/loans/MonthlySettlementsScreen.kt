package app.tracksss.ui.loans

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.LoanEntry
import app.tracksss.data.MonthlySettlement
import app.tracksss.data.PersonBalance
import app.tracksss.data.monthOf
import app.tracksss.data.monthlySettlements
import app.tracksss.ui.LinkButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.home.MonthPicker
import app.tracksss.ui.kindLabel
import app.tracksss.ui.label
import app.tracksss.ui.localTime
import app.tracksss.ui.rupees
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun MonthlySettlementsScreen(people: List<PersonBalance>, entries: List<LoanEntry>, onBack: () -> Unit) {
    val currentMonth = YearMonth.now()
    var selectedMonth by rememberSaveable { mutableStateOf(currentMonth.toString()) }
    val month = YearMonth.parse(selectedMonth)
    val first = remember(entries) { entries.minOfOrNull { it.entry.occurredAt }?.let { monthOf(it) } }
    val statements = remember(month, people, entries) { monthlySettlements(month, people, entries) }
    var sharing by rememberSaveable { mutableStateOf<Long?>(null) }
    var includeBreakdown by rememberSaveable { mutableStateOf(false) }
    var unavailable by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current

    ScreenFrame(stringResource(R.string.monthly_settlements), onBack) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                MonthPicker(month, first) { selectedMonth = it.toString() }
                Text(
                    stringResource(
                        if (month ==
                            currentMonth
                        ) {
                            R.string.settlements_current
                        } else {
                            R.string.settlements_closed
                        }
                    )
                )
            }
            if (statements.isEmpty()) item { Text(stringResource(R.string.settlements_empty)) }
            items(statements, key = { it.person.id }) { statement ->
                var expanded by rememberSaveable(selectedMonth) { mutableStateOf(false) }
                Panel {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(statement.person.name, style = MaterialTheme.typography.titleMedium)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            SettlementAmount(
                                stringResource(R.string.settlements_owed_to_you),
                                statement.owedToYou,
                                Modifier.weight(1f)
                            )
                            SettlementAmount(
                                stringResource(R.string.settlements_you_owe),
                                statement.youOwe,
                                Modifier.weight(1f)
                            )
                        }
                        Text(
                            stringResource(
                                R.string.settlements_opening,
                                signedBalance(statement.opening, recipient = false)
                            ),
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (statement.activity.isNotEmpty()) {
                            LinkButton(onClick = { expanded = !expanded }) {
                                val label = if (expanded) {
                                    R.string.hide_settlement_activity
                                } else {
                                    R.string.show_settlement_activity
                                }
                                Text(stringResource(label))
                            }
                            if (expanded) {
                                Text(
                                    stringResource(R.string.settlement_activity_legend),
                                    style = MaterialTheme.typography.bodySmall
                                )
                                for (loan in statement.activity) {
                                    Text(activityLine(loan), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        } else {
                            Text(
                                stringResource(R.string.settlement_no_activity),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        LinkButton(onClick = {
                            includeBreakdown = false
                            sharing = statement.person.id
                            unavailable = false
                        }) { Text(stringResource(R.string.settlements_share)) }
                    }
                }
            }
        }
    }
    val statement = statements.find { it.person.id == sharing }
    if (statement != null) {
        val summary = stringResource(
            R.string.settlements_message,
            statement.person.name,
            month.label(),
            signedBalance(statement.opening, recipient = true),
            signedBalance(statement.closing, recipient = true)
        )
        val text = if (includeBreakdown) {
            val heading = stringResource(R.string.settlement_share_activity)
            val lines = statement.activity.map { activityLine(it) }
            listOf(summary, heading + "\n" + lines.joinToString("\n")).joinToString("\n\n")
        } else {
            summary
        }
        AlertDialog(
            onDismissRequest = { sharing = null },
            title = { Text(stringResource(R.string.settlements_preview)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (statement.activity.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().toggleable(
                                value = includeBreakdown,
                                role = Role.Checkbox,
                                onValueChange = { includeBreakdown = it }
                            ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = includeBreakdown,
                                onCheckedChange = null,
                                modifier = Modifier.padding(12.dp)
                            )
                            Text(stringResource(R.string.settlement_include_activity))
                        }
                    }
                    Text(text, Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()))
                    if (unavailable) Text(stringResource(R.string.settlements_whatsapp_missing))
                }
            },
            confirmButton = {
                LinkButton(onClick = {
                    val opened = listOf("com.whatsapp", "com.whatsapp.w4b").any { app ->
                        val share = Intent(Intent.ACTION_SEND)
                            .setType("text/plain")
                            .setPackage(app)
                            .putExtra(Intent.EXTRA_TEXT, text)
                        try {
                            context.startActivity(share)
                            true
                        } catch (_: ActivityNotFoundException) {
                            false
                        }
                    }
                    if (opened) sharing = null else unavailable = true
                }) { Text(stringResource(R.string.settlements_open_whatsapp)) }
            },
            dismissButton = {
                LinkButton(onClick = { sharing = null }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}

@Composable
private fun activityLine(loan: LoanEntry): String {
    val (entry, item) = loan
    val kind = when {
        item.kind == PaymentKind.REPAYMENT -> stringResource(R.string.settlement_repayment)
        item.isSplit -> stringResource(R.string.split)
        item.paidByFriend -> stringResource(R.string.paid_by_friend)
        else -> kindLabel(item.kind, item.payment.direction)
    }
    // Use a split’s display name rather than alert contents or the full payment amount.
    val title = item.name?.takeIf { item.isSplit }
        ?.replace(Regex("""[\p{Cntrl}\p{Cf}\s]+"""), " ")?.trim()?.take(60)?.takeIf { it.isNotEmpty() }
    val date = localTime(entry.occurredAt).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val amount = Money(entry.amountPaise)
    val change = if (amount.paise > 0L) {
        stringResource(R.string.settlement_plus_amount, amount.rupees())
    } else {
        amount.rupees()
    }
    return listOfNotNull(date, kind, title, change).joinToString(" · ")
}

@Composable
private fun SettlementAmount(label: String, amount: Money, modifier: Modifier) {
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Text(amount.rupees(), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun signedBalance(balance: Money, recipient: Boolean): String = when {
    balance.paise > 0 -> stringResource(
        if (recipient) R.string.settlements_you_owe_me_text else R.string.settlements_owes_you_amount,
        balance.rupees()
    )

    balance.paise < 0 -> stringResource(
        if (recipient) R.string.settlements_i_owe_you_text else R.string.settlements_you_owe_amount,
        (Money(0) - balance).rupees()
    )

    else -> stringResource(R.string.settlements_settled)
}
