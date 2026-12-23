package app.tracksss.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.ledger.totalsOf
import app.tracksss.core.parse.Direction
import app.tracksss.core.voice.SpendingPeriod
import app.tracksss.core.voice.VoiceCommand
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.data.RepaymentQuestion
import app.tracksss.data.monthOf
import app.tracksss.ui.MainButton
import app.tracksss.ui.Panel
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.rupees
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class AssistantAction(val command: VoiceCommand, val personId: Long? = null, val bankId: Long? = null)

@Composable
internal fun AssistantResult(
    command: VoiceCommand,
    action: AssistantAction?,
    people: List<PersonBalance>,
    payments: List<PaymentItem>,
    categories: Map<String, Category>,
    repayments: List<RepaymentQuestion>,
    saving: Boolean,
    onBank: (AssistantAction) -> Unit,
    onConfirm: () -> Unit
) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (command) {
                is VoiceCommand.Balance -> {
                    val matches = people.filter {
                        if (command.person == null) it.balance.paise > 0 else it.name == command.person
                    }
                    if (matches.isEmpty()) Text(stringResource(R.string.voice_no_balances))
                    for (person in matches) {
                        val label = when {
                            person.balance.paise > 0 -> R.string.voice_they_owe
                            person.balance.paise < 0 -> R.string.voice_you_owe
                            else -> R.string.voice_settled
                        }
                        Text(stringResource(label, person.name, Money(kotlin.math.abs(person.balance.paise)).rupees()))
                    }
                    if (command.person == null && matches.isNotEmpty()) {
                        Text(
                            stringResource(
                                R.string.voice_total_owed,
                                matches.fold(Money(0)) { sum, p ->
                                    sum + p.balance
                                }.rupees()
                            )
                        )
                    }
                }

                is VoiceCommand.Spending -> {
                    val zone = ZoneId.systemDefault()
                    val now = LocalDate.now(zone)
                    val current = java.time.YearMonth.from(now)
                    val items = payments.filter {
                        val at = it.payment.occurredAt
                        when (command.period) {
                            SpendingPeriod.TODAY -> Instant.ofEpochMilli(at).atZone(zone).toLocalDate() == now
                            SpendingPeriod.THIS_MONTH -> monthOf(at, zone) == current
                            SpendingPeriod.LAST_MONTH -> monthOf(at, zone) == current.minusMonths(1)
                        }
                    }
                    val totals = totalsOf(items.map(PaymentItem::toLedgerItem))
                    val period = when (command.period) {
                        SpendingPeriod.TODAY -> R.string.voice_today
                        SpendingPeriod.THIS_MONTH -> R.string.voice_this_month
                        SpendingPeriod.LAST_MONTH -> R.string.voice_last_month
                    }
                    val category = command.category?.let(categories::get)
                    val amount = if (category == null) totals.spent else totals.byCategory[category] ?: Money(0)
                    Text(stringResource(R.string.voice_spent, amount.rupees(), stringResource(period)))
                    if (category != null) Text(categoryLabel(category))
                }

                is VoiceCommand.CashExpense -> {
                    Text(stringResource(R.string.voice_cash_draft, command.amount.rupees()))
                    if (command.description.isNotEmpty()) Text(command.description)
                }

                is VoiceCommand.Repayment -> {
                    val label = if (command.received) R.string.voice_received_draft else R.string.voice_paid_draft
                    Text(stringResource(label, command.amount.rupees(), command.person))
                    if (command.cash) {
                        Text(stringResource(R.string.voice_cash_method))
                        if (action == null) Text(stringResource(R.string.voice_repay_unavailable))
                    } else {
                        val direction = if (command.received) Direction.CREDIT else Direction.DEBIT
                        val candidates = repayments.filter {
                            it.person.name == command.person && it.item.payment.amount == command.amount &&
                                it.item.payment.direction == direction
                        }
                        if (action == null) {
                            val status = if (candidates.isEmpty()) {
                                R.string.voice_repay_unavailable
                            } else {
                                R.string.voice_pick_repay
                            }
                            Text(stringResource(status))
                            PaymentChoices(candidates.map { it.item }) { item ->
                                val person = candidates.first { it.item.id == item.id }.person
                                onBank(AssistantAction(command, person.id, item.id))
                            }
                        } else {
                            candidates.find { it.item.id == action.bankId }?.let {
                                Text(dateAndTime(it.item.payment.occurredAt))
                            }
                        }
                    }
                }
            }
            if (action != null) {
                MainButton(stringResource(R.string.voice_save_entry), enabled = !saving, onClick = onConfirm)
            }
        }
    }
}
