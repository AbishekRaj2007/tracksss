package app.tracksss.ui.cash

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.BuiltInCategory
import app.tracksss.core.categorise.Category
import app.tracksss.core.categorise.OwnCategory
import app.tracksss.ui.DayDialog
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.categoryLabel
import app.tracksss.ui.dayName
import app.tracksss.ui.parseAmount
import app.tracksss.ui.timeOn
import java.time.LocalDate

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddCashScreen(
    ownCategories: List<OwnCategory>,
    onBack: () -> Unit,
    onSave: (amount: Money, name: String, category: Category?, at: Long) -> Unit
) {
    var amountText by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<Category?>(null) }
    var day by rememberSaveable { mutableStateOf(LocalDate.now()) }
    var pickDay by rememberSaveable { mutableStateOf(false) }
    val amount = parseAmount(amountText)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    ScreenFrame(stringResource(R.string.add_cash_title), onBack) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(padding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            OutlinedTextField(
                value = amountText,
                onValueChange = { amountText = it },
                label = { Text(stringResource(R.string.amount_label)) },
                isError = amountText.isNotBlank() && amount == null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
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
                onClick = { amount?.let { onSave(it, name, category, timeOn(day)) } },
                enabled = amount != null,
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
