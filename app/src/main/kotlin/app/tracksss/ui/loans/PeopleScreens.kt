package app.tracksss.ui.loans

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.data.LedgerEntryEntity
import app.tracksss.data.LoanEntry
import app.tracksss.data.PersonBalance
import app.tracksss.data.isLoan
import app.tracksss.ui.ButtonText
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.dayName
import app.tracksss.ui.kindLabel
import app.tracksss.ui.localTime
import app.tracksss.ui.rupees
import app.tracksss.ui.summary
import app.tracksss.ui.title
import java.time.LocalDate
import kotlin.math.abs

/** "You will get" and "You owe" are kept apart, because one person's debt doesn't pay another's. */
@Composable
fun LoanTotals(people: List<PersonBalance>) {
    val toGet = people.filter { it.balance.paise > 0 }.fold(Money(0)) { total, it -> total + it.balance }
    val toPay = people.filter { it.balance.paise < 0 }.fold(Money(0)) { total, it -> total - it.balance }
    if (toGet.paise > 0) Text(stringResource(R.string.you_will_get, toGet.rupees()))
    if (toPay.paise > 0) Text(stringResource(R.string.you_owe, toPay.rupees()))
    if (toGet.paise == 0L && toPay.paise == 0L) Text(stringResource(R.string.nobody_owes))
}

@Composable
fun PeopleScreen(
    people: List<PersonBalance>,
    onBack: () -> Unit,
    onOpen: (Long) -> Unit,
    onAddCashLoan: () -> Unit,
    onAddFriendBill: () -> Unit
) {
    // Open debts first. The sort keeps the most recent on top within each group.
    val sorted = people.sortedBy { it.balance.paise == 0L }
    ScreenFrame(
        title = stringResource(R.string.loans_title),
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onAddCashLoan,
                icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_cash_loan)) },
                text = { Text(stringResource(R.string.add_cash_loan)) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "top") {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LoanTotals(people)
                    if (people.isEmpty()) Text(stringResource(R.string.loans_empty))
                    OutlinedButton(onClick = onAddFriendBill) { Text(stringResource(R.string.friend_paid)) }
                }
            }
            items(sorted, key = { it.id }) { person ->
                ListItem(
                    supportingContent = {
                        val since = person.since?.let { dayName(localTime(it).toLocalDate()) }
                        Text(since?.let { stringResource(R.string.since, it) } ?: stringResource(R.string.settled))
                    },
                    modifier = Modifier.clickable { onOpen(person.id) }
                ) { Text(person.summary()) }
            }
            item(key = "space") { Spacer(Modifier.height(88.dp)) }
        }
    }
}

/** Only this person's part of the payment. The label beside it says which way it counts. */
@Composable
private fun entryAmount(entry: LedgerEntryEntity): String = Money(abs(entry.amountPaise)).rupees()

/** @param person null while loading. */
@Composable
fun PersonScreen(
    person: PersonBalance?,
    entries: List<LoanEntry>,
    onBack: () -> Unit,
    onOpenPayment: (Long) -> Unit,
    onRename: (String) -> Unit
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    ScreenFrame(
        title = person?.name.orEmpty(),
        onBack = onBack,
        actions = {
            TextButton(onClick = {
                renaming = true
            }) { ButtonText(R.string.change, stringResource(R.string.name_label)) }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "top") {
                Text(
                    text = person?.summary().orEmpty(),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(16.dp)
                )
            }
            items(entries, key = { it.entry.id }) { (entry, item) ->
                val lines = listOfNotNull(
                    dayName(localTime(entry.occurredAt).toLocalDate()),
                    when {
                        item.isSplit -> stringResource(R.string.split)
                        item.paidByFriend -> stringResource(R.string.paid_by_friend)
                        else -> kindLabel(item.kind, item.payment.direction)
                    },
                    entry.dueOn?.let { stringResource(R.string.due_date, dayName(LocalDate.ofEpochDay(it))) }
                )
                ListItem(
                    supportingContent = { Text(lines.joinToString(" · ")) },
                    trailingContent = {
                        Text(entryAmount(entry), style = MaterialTheme.typography.bodyLarge)
                    },
                    modifier = Modifier.clickable { onOpenPayment(item.id) }
                ) {
                    Text(
                        if (item.payment.inCash &&
                            item.kind.isLoan
                        ) {
                            stringResource(R.string.paid_in_cash)
                        } else {
                            item.title()
                        }
                    )
                }
            }
        }
    }
    if (renaming && person != null) {
        var name by rememberSaveable { mutableStateOf(person.name) }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.name_label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true)
                    Text(stringResource(R.string.person_join))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRename(name)
                        renaming = false
                    },
                    enabled = name.isNotBlank()
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
