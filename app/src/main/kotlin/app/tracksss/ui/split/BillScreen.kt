package app.tracksss.ui.split

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.ledger.equalShares
import app.tracksss.data.PersonBalance
import app.tracksss.ui.DayDialog
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dayName
import app.tracksss.ui.parseAmount
import app.tracksss.ui.rupees
import app.tracksss.ui.timeOn
import java.time.LocalDate

private const val SUGGESTIONS = 12

/** @property share only the user's part of the bill. */
data class FriendBill(val share: Money, val person: String, val name: String, val category: Category?, val at: Long)

/** A bill a friend paid. No alert reports it, because no money left the user's account. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillScreen(
    people: List<PersonBalance>,
    ownCategories: List<OwnCategory>,
    onBack: () -> Unit,
    onSave: (FriendBill) -> Unit
) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var knowsShare by rememberSaveable { mutableStateOf(false) }
    var countText by rememberSaveable { mutableStateOf("2") }
    var person by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    val amount = parseAmount(amountText)
    val count = countText.trim().toIntOrNull()
    val share = if (knowsShare) amount else amount?.let { equalShares(it, others = (count ?: 0) - 1)?.yours }

    ScreenFrame(stringResource(R.string.friend_paid), onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!knowsShare, { knowsShare = false }, { Text(stringResource(R.string.split_equal)) })
                FilterChip(knowsShare, { knowsShare = true }, { Text(stringResource(R.string.bill_know_share)) })
            }
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text(stringResource(if (knowsShare) R.string.bill_share else R.string.bill_total)) },
                isError = amountText.isNotBlank() && amount == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            if (!knowsShare) {
                OutlinedTextField(
                    value = countText,
                    onValueChange = { countText = it },
                    label = { Text(stringResource(R.string.bill_people)) },
                    isError = countText.isNotBlank() && (count == null || count < 2),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (share != null) {
                    Text(
                        stringResource(R.string.your_share, share.rupees()),
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }
            OutlinedTextField(
                value = person,
                onValueChange = { person = it },
                label = { Text(stringResource(R.string.bill_who_paid)) },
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
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.add_cash_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(stringResource(R.string.add_cash_category))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (BuiltInCategory.entries - BuiltInCategory.CASH + ownCategories).forEach {
                    FilterChip(
                        selected = category == it,
                        onClick = { category = if (category == it) null else it },
                        label = { Text(categoryLabel(it)) }
                    )
                }
            }
            OutlinedButton(onClick = { pickDay = true }) {
                Text(stringResource(R.string.time_and_detail, stringResource(R.string.date_label), dayName(day)))
            }
            Button(
                onClick = { share?.let { onSave(FriendBill(it, person, name, category, timeOn(day))) } },
                enabled = share != null && person.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.save)) }
        }
    }
    if (pickDay) {
        DayDialog(day, { it <= LocalDate.now() }, onClose = { pickDay = false }) {
            day = it
            pickDay = false
        }
    }
}
