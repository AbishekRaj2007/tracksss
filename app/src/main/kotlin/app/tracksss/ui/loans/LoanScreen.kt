package app.tracksss.ui.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.ledger.mayBeSamePerson
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.ui.AmountField
import app.tracksss.ui.AmountHeader
import app.tracksss.ui.DayDialog
import app.tracksss.ui.FormColumn
import app.tracksss.ui.MainButton
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.dayName
import app.tracksss.ui.kindLabel
import app.tracksss.ui.parseAmount
import app.tracksss.ui.signedAmount
import app.tracksss.ui.title
import java.time.LocalDate

/** @property amount only for a cash loan. Otherwise the payment has the amount. */
data class LoanDetails(
    val amount: Money?,
    val direction: Direction,
    val kind: PaymentKind,
    val person: String,
    val dueOn: Long?
)

private const val SUGGESTIONS = 12

/** @param item the payment this is about, or null for a new cash loan. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanScreen(
    item: PaymentItem?,
    firstKind: PaymentKind,
    firstPerson: String?,
    firstDueOn: Long?,
    people: List<PersonBalance>,
    onBack: () -> Unit,
    onSave: (LoanDetails) -> Unit
) {
    var direction by rememberSaveable { mutableStateOf(item?.payment?.direction ?: Direction.DEBIT) }
    var kind by rememberSaveable { mutableStateOf(firstKind) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var person by rememberSaveable { mutableStateOf(firstPerson ?: guessPerson(item, people)) }
    var dueOn by rememberSaveable { mutableStateOf(firstDueOn) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    val amount = parseAmount(amountText)

    val choices = if (item != null) {
        val loan = if (direction == Direction.DEBIT) PaymentKind.LENT else PaymentKind.BORROWED
        listOf(loan to direction, PaymentKind.REPAYMENT to direction)
    } else {
        listOf(
            PaymentKind.LENT to Direction.DEBIT,
            PaymentKind.BORROWED to Direction.CREDIT,
            PaymentKind.REPAYMENT to Direction.CREDIT,
            PaymentKind.REPAYMENT to Direction.DEBIT
        )
    }

    ScreenFrame(stringResource(R.string.loans_title), onBack) { padding ->
        FormColumn(padding) {
            if (item != null) {
                AmountHeader(item.payment.signedAmount(), item.title())
            } else {
                AmountField(amountText, { amountText = it }, R.string.amount_label)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { (choice, way) ->
                    FilterChip(
                        selected = kind == choice && direction == way,
                        onClick = {
                            kind = choice
                            direction = way
                        },
                        label = { Text(kindLabel(choice, way)) }
                    )
                }
            }
            OutlinedTextField(
                value = person,
                onValueChange = { person = it },
                label = { Text(stringResource(R.string.person_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth()
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                people.sortedByDescending { it.entryCount }.take(SUGGESTIONS).forEach {
                    FilterChip(
                        selected = it.name.equals(person.trim(), ignoreCase = true),
                        onClick = { person = it.name },
                        label = { Text(it.name) }
                    )
                }
            }
            if (kind != PaymentKind.REPAYMENT) {
                OutlinedButton(onClick = { pickDay = true }) {
                    val day = dueOn?.let { dayName(LocalDate.ofEpochDay(it)) }
                    Text(day?.let { stringResource(R.string.due_date, it) } ?: stringResource(R.string.due_date_none))
                }
                if (dueOn != null) {
                    TextButton(onClick = { dueOn = null }) { Text(stringResource(R.string.due_date_clear)) }
                }
            }
            MainButton(
                stringResource(R.string.save),
                enabled = person.isNotBlank() && (item != null || amount != null)
            ) {
                onSave(LoanDetails(amount, direction, kind, person, dueOn.takeIf { kind != PaymentKind.REPAYMENT }))
            }
        }
    }
    if (pickDay) {
        val shown = dueOn?.let(LocalDate::ofEpochDay) ?: LocalDate.now().plusWeeks(1)
        DayDialog(shown, { it >= LocalDate.now() }, onClose = { pickDay = false }) {
            dueOn = it.toEpochDay()
            pickDay = false
        }
    }
}

/** Someone already in the list if the name fits, otherwise the name in the payment. */
private fun guessPerson(item: PaymentItem?, people: List<PersonBalance>): String {
    val name = item?.name ?: return ""
    // A shop's category is known, so its name is not a person's.
    if (item.category != null) return ""
    return people.find { mayBeSamePerson(it.name, name) }?.name ?: name
}
