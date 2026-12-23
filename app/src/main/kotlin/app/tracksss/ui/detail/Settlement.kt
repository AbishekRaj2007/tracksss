package app.tracksss.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.data.PaymentItem
import app.tracksss.ui.AmountField
import app.tracksss.ui.ChoiceChip
import app.tracksss.ui.LinkButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.parseAmount
import app.tracksss.ui.rupees
import app.tracksss.ui.signedAmount
import app.tracksss.ui.title

@Composable
internal fun Settlement(share: PersonShare, candidates: List<PaymentItem>, onSave: (Money, Long?) -> Unit) {
    var open by rememberSaveable(share.id) { mutableStateOf(false) }
    val due = share.remaining
    if (due.paise == 0L) {
        Text(stringResource(R.string.settled), color = MaterialTheme.colorScheme.primary)
        return
    }
    OutlineButton(onClick = { open = true }) {
        Text(stringResource(R.string.mark_paid, due.rupees()))
    }
    if (!open) return
    var cash by rememberSaveable { mutableStateOf(false) }
    var chosen by rememberSaveable { mutableStateOf<Long?>(null) }
    var typed by rememberSaveable(due.paise) { mutableStateOf(due.plain()) }
    val selected = candidates.find { it.id == chosen }
    val amount = if (cash) parseAmount(typed) else selected?.payment?.amount
    val valid = amount != null && amount.paise in 1..due.paise
    val close = { open = false }
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(R.string.person_share, share.name, due.rupees())) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(!cash, { cash = false }, { Text(stringResource(R.string.bank_payment)) })
                        ChoiceChip(cash, { cash = true }, { Text(stringResource(R.string.paid_in_cash)) })
                    }
                    if (cash) {
                        AmountField(typed, { typed = it }, R.string.amount_label)
                        if (!valid) {
                            Text(
                                stringResource(R.string.max_share, due.rupees()),
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        Text(
                            stringResource(if (candidates.isEmpty()) R.string.no_candidates else R.string.pick_payment)
                        )
                    }
                    if (valid && amount != null) {
                        Text(
                            stringResource(R.string.split_left, (due - amount).rupees()),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                if (!cash) {
                    items(candidates, key = { it.id }) { payment ->
                        val sender = payment.payment.counterparty ?: payment.title()
                        ChoiceChip(
                            selected = chosen == payment.id,
                            onClick = { chosen = payment.id },
                            label = {
                                Column(
                                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Text(
                                        stringResource(R.string.time_and_detail, payment.payment.signedAmount(), sender)
                                    )
                                    Text(
                                        dateAndTime(payment.payment.occurredAt),
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        )
                    }
                }
            }
        },
        confirmButton = {
            LinkButton(
                onClick = {
                    if (valid && amount != null) {
                        close()
                        onSave(amount, if (cash) null else selected?.id)
                    }
                },
                enabled = valid
            ) { Text(stringResource(R.string.confirm_repayment)) }
        },
        dismissButton = { LinkButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
    )
}
