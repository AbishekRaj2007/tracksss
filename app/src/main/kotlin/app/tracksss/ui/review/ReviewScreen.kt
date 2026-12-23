package app.tracksss.ui.review

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import app.tracksss.core.ledger.owedAfter
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.ReviewReason
import app.tracksss.data.AlertEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.RepaymentQuestion
import app.tracksss.ui.ActionButton
import app.tracksss.ui.AmountField
import app.tracksss.ui.EmptyPanel
import app.tracksss.ui.LinkButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.amountColor
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.panelPadding
import app.tracksss.ui.parseAmount
import app.tracksss.ui.senderName
import app.tracksss.ui.signedAmount
import app.tracksss.ui.summary
import app.tracksss.ui.title

@Composable
fun ReviewScreen(
    alerts: List<AlertEntity>,
    payments: List<PaymentItem>,
    questions: List<RepaymentQuestion>,
    onBack: () -> Unit,
    onResolve: (Long, Money, Direction) -> Unit,
    onDismiss: (Long) -> Unit,
    onSame: (Long) -> Unit,
    onDifferent: (Long) -> Unit,
    onRepaid: (RepaymentQuestion) -> Unit,
    onNotRepaid: (Long) -> Unit
) {
    val byId = payments.associateBy { it.id }
    val pairs = payments.mapNotNull { payment -> byId[payment.payment.possibleDuplicateOf]?.let { payment to it } }
    ScreenFrame(stringResource(R.string.review_title), onBack) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize().imePadding(), contentPadding = padding) {
            if (alerts.isEmpty() && pairs.isEmpty() && questions.isEmpty()) {
                item { EmptyPanel(stringResource(R.string.review_empty), R.drawable.ic_list) }
            }
            items(questions, key = { "repaid-${it.item.id}" }) {
                PossibleRepayment(it, { onRepaid(it) }, { onNotRepaid(it.item.id) })
            }
            items(pairs, key = { (payment, _) -> "pair-${payment.id}" }) { (payment, other) ->
                PossibleDuplicate(payment, other, { onSame(payment.id) }, { onDifferent(payment.id) })
            }
            items(alerts, key = { "alert-${it.id}" }) { alert ->
                UnclearAlert(alert, { amount, direction ->
                    onResolve(alert.id, amount, direction)
                }, { onDismiss(alert.id) })
            }
        }
    }
}

@Composable
private fun ReviewCard(content: @Composable ColumnScope.() -> Unit) {
    Panel(Modifier.padding(panelPadding)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Answers(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

@Composable
private fun ReviewPayment(item: PaymentItem) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(item.payment.signedAmount(), color = item.amountColor(), style = MaterialTheme.typography.titleLarge)
        Text(
            stringResource(R.string.time_and_detail, item.title(), dateAndTime(item.payment.occurredAt)),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun PossibleRepayment(question: RepaymentQuestion, onYes: () -> Unit, onNo: () -> Unit) {
    ReviewCard {
        Text(stringResource(R.string.repayment_question), style = MaterialTheme.typography.titleMedium)
        ReviewPayment(question.item)
        Text(question.person.summary())
        val payment = question.item.payment
        val remaining = question.person.balance + owedAfter(payment.direction, payment.amount)
        val result = question.person.copy(balance = remaining)
        Text(
            stringResource(R.string.balance_left, result.summary()),
            color = MaterialTheme.colorScheme.primary
        )
        Answers {
            ActionButton(onClick = onYes) { Text(stringResource(R.string.confirm_repayment)) }
            OutlineButton(onClick = onNo) { Text(stringResource(R.string.not_repayment)) }
        }
    }
}

@Composable
private fun PossibleDuplicate(payment: PaymentItem, other: PaymentItem, onSame: () -> Unit, onDifferent: () -> Unit) {
    ReviewCard {
        Text(stringResource(R.string.duplicate_question), style = MaterialTheme.typography.titleMedium)
        ReviewPayment(other)
        ReviewPayment(payment)
        Answers {
            ActionButton(onClick = onSame) { Text(stringResource(R.string.duplicate_same)) }
            OutlineButton(onClick = onDifferent) { Text(stringResource(R.string.duplicate_different)) }
        }
    }
}

@Composable
private fun UnclearAlert(alert: AlertEntity, onResolve: (Money, Direction) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val amount = parseAmount(text)
    val question =
        when (alert.reviewReason) {
            ReviewReason.FOREIGN_CURRENCY -> R.string.review_foreign
            ReviewReason.UNCLEAR_DIRECTION -> R.string.review_direction
            ReviewReason.UNCLEAR_AMOUNT, null -> R.string.review_amount
        }
    ReviewCard {
        Text(stringResource(question), style = MaterialTheme.typography.titleMedium)
        Text(
            text = stringResource(R.string.message_from, alert.senderName(), dateAndTime(alert.receivedAt)),
            style = MaterialTheme.typography.labelMedium
        )
        Text(alert.body)
        AmountField(text, { text = it }, R.string.amount_label)
        Answers {
            ActionButton(onClick = { amount?.let { onResolve(it, Direction.DEBIT) } }, enabled = amount != null) {
                Text(stringResource(R.string.money_out))
            }
            ActionButton(onClick = { amount?.let { onResolve(it, Direction.CREDIT) } }, enabled = amount != null) {
                Text(stringResource(R.string.money_in))
            }
            LinkButton(onClick = onDismiss) { Text(stringResource(R.string.not_a_payment)) }
        }
    }
}
