package app.tracksss.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.AlertEntity
import app.tracksss.data.PaymentItem
import app.tracksss.data.PaymentOrigin
import app.tracksss.data.isLoan
import app.tracksss.ui.ButtonText
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.kindLabel
import app.tracksss.ui.rupees
import app.tracksss.ui.senderName
import app.tracksss.ui.signedAmount
import app.tracksss.ui.title

private enum class Question { NAME, CATEGORY, KIND, UNDO_LOAN, REMOVE }

/** A person this payment involves, and the part of it that is theirs. */
data class PersonShare(val id: Long, val name: String, val amount: Money)

/** @param item null while loading, and just after the payment was removed. */
@Composable
fun PaymentDetailScreen(
    item: PaymentItem?,
    alerts: List<AlertEntity>,
    onBack: () -> Unit,
    onRename: (String) -> Unit,
    onCategory: (Category, forEveryPayment: Boolean) -> Unit,
    ownCategories: OwnCategories,
    onKind: (PaymentKind) -> Unit,
    onLoan: (PaymentKind) -> Unit,
    people: List<PersonShare>,
    onOpenPerson: (Long) -> Unit,
    onSplit: () -> Unit,
    onSeparate: (Long) -> Unit,
    onRemove: () -> Unit
) {
    var question by rememberSaveable { mutableStateOf<Question?>(null) }

    /** What a loan should become, once the user has confirmed that it changes a balance. */
    var newKind by rememberSaveable { mutableStateOf(PaymentKind.NORMAL) }
    val close = { question = null }
    val names = people.joinToString { it.name }

    ScreenFrame(stringResource(R.string.payment), onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (item != null) {
                Summary(item)
                Card {
                    Column(modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 8.dp, bottom = 8.dp)) {
                        Setting(R.string.name_label, item.title()) { question = Question.NAME }
                        if (item.isSpending) {
                            Setting(R.string.category_label, categoryLabel(item.category)) {
                                question = Question.CATEGORY
                            }
                        }
                        // Nothing else fits a bill that someone else paid.
                        if (!item.paidByFriend) {
                            Setting(R.string.kind_label, kindLabel(item.kind, item.payment.direction)) {
                                question = Question.KIND
                            }
                        }
                        people.forEach {
                            val label = if (item.paidByFriend) R.string.bill_who_paid else R.string.person_label
                            val value =
                                if (item.isSplit) {
                                    stringResource(
                                        R.string.person_share,
                                        it.name,
                                        it.amount.rupees()
                                    )
                                } else {
                                    it.name
                                }
                            Setting(label, value, R.string.open) { onOpenPerson(it.id) }
                        }
                    }
                }
            }
            if (item?.kind == PaymentKind.NORMAL && !item.paidByFriend) {
                Actions(item, onSplit, onLoan, onUndoSplit = {
                    newKind = PaymentKind.NORMAL
                    question = Question.UNDO_LOAN
                })
            }
            alerts.forEach { alert ->
                OriginalMessage(alert, onSeparate = { onSeparate(alert.id) }.takeIf { alerts.size > 1 })
            }
            OutlinedButton(onClick = { question = Question.REMOVE }) {
                Text(
                    stringResource(
                        if (item?.payment?.origin ==
                            PaymentOrigin.MANUAL
                        ) {
                            R.string.remove
                        } else {
                            R.string.not_a_payment
                        }
                    )
                )
            }
        }
    }

    if (item == null) return
    when (question) {
        Question.NAME -> NameDialog(item, close) {
            onRename(it)
            close()
        }

        Question.CATEGORY -> CategoryDialog(item, ownCategories, close) { category, forEveryPayment ->
            onCategory(category, forEveryPayment)
            close()
        }

        Question.KIND -> KindDialog(item, close) {
            close()
            when {
                it.isLoan -> onLoan(it)

                it == item.kind -> Unit

                people.isEmpty() -> onKind(it)

                else -> {
                    newKind = it
                    question = Question.UNDO_LOAN
                }
            }
        }

        Question.UNDO_LOAN -> AlertDialog(
            onDismissRequest = close,
            text = { Text(stringResource(R.string.remove_changes_balance, names)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onKind(newKind)
                        close()
                    }
                ) { Text(stringResource(R.string.change)) }
            },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
        )

        Question.REMOVE -> AlertDialog(
            onDismissRequest = close,
            text = {
                val loan = if (people.isEmpty()) null else stringResource(R.string.remove_changes_balance, names)
                Text(listOfNotNull(stringResource(R.string.remove_question), loan).joinToString("\n\n"))
            },
            confirmButton = { TextButton(onClick = onRemove) { Text(stringResource(R.string.remove)) } },
            dismissButton = { TextButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
        )

        null -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(item: PaymentItem, onSplit: () -> Unit, onLoan: (PaymentKind) -> Unit, onUndoSplit: () -> Unit) {
    val isDebit = item.payment.direction == Direction.DEBIT
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (isDebit) {
            Button(onClick = onSplit) {
                Text(stringResource(if (item.isSplit) R.string.split_change else R.string.split))
            }
        }
        if (item.isSplit) {
            OutlinedButton(onClick = onUndoSplit) { Text(stringResource(R.string.split_undo)) }
        } else {
            OutlinedButton(onClick = { onLoan(if (isDebit) PaymentKind.LENT else PaymentKind.BORROWED) }) {
                Text(stringResource(if (isDebit) R.string.i_lent_this else R.string.i_borrowed_this))
            }
        }
    }
}

@Composable
private fun Summary(item: PaymentItem) {
    val payment = item.payment
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(payment.signedAmount(), style = MaterialTheme.typography.headlineLarge)
        Text(dateAndTime(payment.occurredAt))
        if (item.isSplit) {
            Text(
                stringResource(R.string.your_share, item.yourShare.rupees()),
                style = MaterialTheme.typography.titleMedium
            )
        }
        if (item.paidByFriend) Text(stringResource(R.string.friend_paid_note))
        if (payment.inCash) Text(stringResource(R.string.paid_in_cash))
        payment.accountEnding?.let { Text(stringResource(R.string.account_ending, it)) }
        payment.reference?.let { Text(stringResource(R.string.reference, it)) }
    }
}

@Composable
private fun Setting(label: Int, value: String, button: Int = R.string.change, onChange: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
        TextButton(onClick = onChange) { ButtonText(button, stringResource(label)) }
    }
}

@Composable
private fun OriginalMessage(alert: AlertEntity, onSeparate: (() -> Unit)?) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.message_from, alert.senderName(), dateAndTime(alert.receivedAt)),
                style = MaterialTheme.typography.labelMedium
            )
            Text(alert.body)
            if (onSeparate != null) {
                TextButton(onClick = onSeparate) { Text(stringResource(R.string.separate)) }
            }
        }
    }
}
