package app.tracksss.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.core.categorise.cleanCategoryName
import app.tracksss.core.categorise.merchantKey
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.ui.ButtonText
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.kindLabel
import app.tracksss.ui.title

private val PaymentItem.hasName get() = merchantKey(payment.counterparty) != null

@Composable
internal fun NameDialog(item: PaymentItem, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(item.name.orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.name_label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                if (item.hasName) Text(stringResource(R.string.name_applies_to_all))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name) }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )
}

/** The user's own categories, and what can be done with them. */
class OwnCategories(
    val all: List<OwnCategory>,
    val onRename: (OwnCategory, String) -> Unit,
    val onDelete: (OwnCategory) -> Unit
)

/**
 * Choosing a category saves it straight away, so sorting a new merchant takes as few taps as possible. A new category
 * is used for this payment as soon as it is added.
 */
@Composable
internal fun CategoryDialog(
    item: PaymentItem,
    own: OwnCategories,
    onClose: () -> Unit,
    onSave: (Category, Boolean) -> Unit
) {
    var forEveryPayment by rememberSaveable { mutableStateOf(true) }
    var isAdding by rememberSaveable { mutableStateOf(false) }
    var changing by rememberSaveable { mutableStateOf<OwnCategory?>(null) }
    val builtInNames = BuiltInCategory.entries.map { it to categoryLabel(it) }
    fun builtIn(name: String?) = builtInNames.find { it.second.equals(name, ignoreCase = true) }?.first

    val toChange = changing
    if (isAdding) {
        CategoryNameDialog(R.string.category_add, "", canSave = { true }, onClose = { isAdding = false }) {
            onSave(builtIn(it) ?: OwnCategory(it), forEveryPayment)
        }
        return
    }
    if (toChange != null) {
        CategoryNameDialog(
            title = R.string.category_change,
            name = toChange.name,
            canSave = { builtIn(it) == null },
            onDelete = {
                own.onDelete(toChange)
                changing = null
            },
            onClose = { changing = null }
        ) {
            own.onRename(toChange, it)
            changing = null
        }
        return
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.category_label)) },
        text = {
            Column {
                if (item.hasName) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(forEveryPayment, role = Role.Checkbox) { forEveryPayment = it }
                            .padding(bottom = 8.dp)
                    ) {
                        Checkbox(checked = forEveryPayment, onCheckedChange = null)
                        Text(stringResource(R.string.use_for_all, item.title()), Modifier.padding(start = 12.dp))
                    }
                }
                Choices(
                    // The user's own come first, because the rest of the list is long.
                    options = own.all + BuiltInCategory.entries,
                    selected = item.category,
                    label = { categoryLabel(it) },
                    action = {
                        if (it is OwnCategory) {
                            TextButton(onClick = { changing = it }) { ButtonText(R.string.change, it.name) }
                        }
                    }
                ) { onSave(it, forEveryPayment) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
        dismissButton = { TextButton(onClick = { isAdding = true }) { Text(stringResource(R.string.category_add)) } }
    )
}

/** @param onDelete null for a category that doesn't exist yet. */
@Composable
private fun CategoryNameDialog(
    title: Int,
    name: String,
    canSave: (String) -> Boolean,
    onDelete: (() -> Unit)? = null,
    onClose: () -> Unit,
    onSave: (String) -> Unit
) {
    var typed by rememberSaveable { mutableStateOf(name) }
    val clean = cleanCategoryName(typed)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text(stringResource(R.string.category_name_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
                )
                if (onDelete != null) {
                    Text(stringResource(R.string.category_delete_note))
                    TextButton(onClick = onDelete) { Text(stringResource(R.string.category_delete)) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { clean?.let(onSave) }, enabled = clean != null && canSave(clean)) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
internal fun KindDialog(item: PaymentItem, onClose: () -> Unit, onSave: (PaymentKind) -> Unit) {
    val direction = item.payment.direction
    val isDebit = direction == Direction.DEBIT
    val bankKinds = listOf(
        PaymentKind.SELF_TRANSFER,
        PaymentKind.CARD_BILL,
        if (isDebit) PaymentKind.ATM else PaymentKind.REFUND
    ).takeUnless { item.payment.inCash }
    val loanKinds = listOf(if (isDebit) PaymentKind.LENT else PaymentKind.BORROWED, PaymentKind.REPAYMENT)
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.kind_label)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Choices(
                    listOf(PaymentKind.NORMAL) + loanKinds + bankKinds.orEmpty(),
                    item.kind,
                    { kindLabel(it, direction) },
                    onChoose = onSave
                )
                if (item.hasName && bankKinds != null) Text(stringResource(R.string.kind_applies_to_all, item.title()))
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } }
    )
}

@Composable
private fun <T> Choices(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    action: @Composable (T) -> Unit = {},
    onChoose: (T) -> Unit
) {
    LazyColumn(modifier = Modifier.heightIn(max = 400.dp)) {
        items(options) { option ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(option == selected, role = Role.RadioButton) { onChoose(option) }
                    .padding(vertical = 12.dp)
            ) {
                RadioButton(selected = option == selected, onClick = null)
                Text(label(option), modifier = Modifier.weight(1f).padding(start = 12.dp))
                action(option)
            }
        }
    }
}
