package app.tracksss.ui.split

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.ledger.customShares
import app.tracksss.core.ledger.equalShares
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.parseAmount
import app.tracksss.ui.rupees
import app.tracksss.ui.title

private const val SUGGESTIONS = 12

/** @param current who owes what for this payment already, empty when it hasn't been split. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SplitScreen(
    item: PaymentItem,
    current: List<Pair<String, Money>>,
    people: List<PersonBalance>,
    onBack: () -> Unit,
    onSave: (List<Pair<String, Money>>) -> Unit
) {
    val total = item.payment.amount
    val alreadyEqual = current.isEmpty() ||
        equalShares(total, current.size, withYou = item.yourShare.paise > 0)?.others == current.map { it.second }
    var chosen by rememberSaveable { mutableStateOf(current.map { it.first }) }
    var typed by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf(!alreadyEqual) }
    var withYou by rememberSaveable { mutableStateOf(item.yourShare.paise > 0) }
    var amounts by rememberSaveable { mutableStateOf(current.associate { it.first to it.second.format() }) }

    // A name that was typed but not added yet still counts, so forgetting to tap Add doesn't leave anyone out.
    val names = (chosen + typed.trim()).filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    val shares = if (custom) {
        val typedAmounts = names.map { parseAmount(amounts[it].orEmpty()) }
        if (null in typedAmounts) null else customShares(total, typedAmounts.filterNotNull())
    } else {
        equalShares(total, names.size, withYou)
    }

    fun addTyped() {
        chosen = names
        typed = ""
    }

    ScreenFrame(stringResource(R.string.split), onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(total.rupees(), style = MaterialTheme.typography.headlineLarge)
            Text(item.title(), style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!custom, { custom = false }, { Text(stringResource(R.string.split_equal)) })
                FilterChip(custom, { custom = true }, { Text(stringResource(R.string.split_custom)) })
            }
            Column {
                val yours = shares?.yours ?: total.takeIf { names.isEmpty() }
                PersonRow(
                    name = stringResource(R.string.you),
                    checked = withYou || custom,
                    // With custom amounts, your share is whatever the others leave.
                    onChecked = { on: Boolean -> withYou = on }.takeUnless { custom }
                ) { Text(yours?.rupees().orEmpty()) }
                names.forEachIndexed { index, name ->
                    PersonRow(
                        name = name,
                        checked = true,
                        onChecked = {
                            if (name == typed.trim()) typed = ""
                            chosen = chosen - name
                        }
                    ) {
                        if (custom) {
                            val text = amounts[name].orEmpty()
                            OutlinedTextField(
                                value = text,
                                onValueChange = { amounts = amounts + (name to it) },
                                label = { Text(stringResource(R.string.amount_label)) },
                                isError = text.isNotBlank() && parseAmount(text) == null,
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.width(144.dp)
                            )
                        } else {
                            Text(shares?.others?.get(index)?.rupees().orEmpty())
                        }
                    }
                }
            }
            if (shares == null && names.isNotEmpty()) {
                Text(
                    stringResource(if (custom) R.string.split_custom_help else R.string.split_too_small),
                    color = MaterialTheme.colorScheme.error
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.split_add_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { addTyped() }),
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = ::addTyped, enabled = typed.isNotBlank()) { Text(stringResource(R.string.add)) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                people
                    .filter { person -> names.none { it.equals(person.name, ignoreCase = true) } }
                    .sortedByDescending { it.entryCount }
                    .take(SUGGESTIONS)
                    .forEach { FilterChip(false, { chosen = chosen + it.name }, { Text(it.name) }) }
            }
            if (current.isNotEmpty()) {
                Text(stringResource(R.string.remove_changes_balance, current.joinToString { it.first }))
            }
            Button(
                onClick = { shares?.let { onSave(names.zip(it.others)) } },
                enabled = shares != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.save)) }
        }
    }
}

/** @param onChecked null when the person can't be left out. */
@Composable
private fun PersonRow(name: String, checked: Boolean, onChecked: ((Boolean) -> Unit)?, amount: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .weight(1f)
                .toggleable(checked, enabled = onChecked != null, role = Role.Checkbox) { onChecked?.invoke(it) }
                .padding(vertical = 12.dp)
        ) {
            Checkbox(checked = checked, onCheckedChange = null, enabled = onChecked != null)
            Text(name, Modifier.padding(start = 12.dp))
        }
        amount()
    }
}
