package app.tracksss.ui.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.LedgerEntryEntity
import app.tracksss.data.LoanEntry
import app.tracksss.data.PersonBalance
import app.tracksss.data.isLoan
import app.tracksss.ui.AmountHeader
import app.tracksss.ui.ButtonText
import app.tracksss.ui.EntryGroup
import app.tracksss.ui.EntryRow
import app.tracksss.ui.LabelledAmount
import app.tracksss.ui.LedgerColors
import app.tracksss.ui.LedgerField
import app.tracksss.ui.LinkButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SummaryPanel
import app.tracksss.ui.dayName
import app.tracksss.ui.kindLabel
import app.tracksss.ui.localTime
import app.tracksss.ui.panelPadding
import app.tracksss.ui.rupees
import app.tracksss.ui.title
import java.time.LocalDate
import kotlin.math.abs

/** "You will get" and "You owe" are kept apart, because one person's debt doesn't pay another's. */
@Composable
fun LoanTotals(people: List<PersonBalance>, modifier: Modifier = Modifier) {
    val toGet = people.filter { it.balance.paise > 0 }.fold(Money(0)) { total, it -> total + it.balance }
    val toPay = people.filter { it.balance.paise < 0 }.fold(Money(0)) { total, it -> total - it.balance }
    if (toGet.paise == 0L && toPay.paise == 0L) {
        Text(stringResource(R.string.nobody_owes), modifier, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (toGet.paise > 0) LabelledAmount(stringResource(R.string.you_will_get), toGet, LedgerColors.received)
        if (toPay.paise > 0) LabelledAmount(stringResource(R.string.you_owe), toPay, LedgerColors.paid)
    }
}

/** Which way the money is owed. The amount beside it has no sign. */
@Composable
private fun PersonBalance.way(): String = stringResource(
    when {
        balance.paise > 0 -> R.string.owes_you_label
        balance.paise < 0 -> R.string.you_owe
        else -> R.string.settled
    }
)

@Composable
private fun PersonBalance.owed(): String = Money(abs(balance.paise)).rupees()

@Composable
fun PeopleScreen(
    people: List<PersonBalance>,
    tabs: @Composable () -> Unit,
    onOpen: (Long) -> Unit,
    onAddCashLoan: () -> Unit,
    onAddFriendBill: () -> Unit,
    onGroups: () -> Unit,
    onSettlements: () -> Unit
) {
    // Open debts first. The sort keeps the most recent on top within each group.
    val sorted = people.sortedBy { it.balance.paise == 0L }
    ScreenFrame(
        title = stringResource(R.string.loans_title),
        tabs = tabs,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                shape = MaterialTheme.shapes.small,
                onClick = onAddCashLoan,
                containerColor = MaterialTheme.colorScheme.primary,
                icon = { Icon(painterResource(R.drawable.ic_add), stringResource(R.string.add_cash_loan)) },
                text = { Text(stringResource(R.string.add_cash_loan)) }
            )
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "top") {
                Column {
                    SummaryPanel(Modifier.padding(panelPadding)) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            LoanTotals(people)
                            if (people.isEmpty()) Text(stringResource(R.string.loans_empty))
                            OutlineButton(onClick = onSettlements) {
                                Text(stringResource(R.string.monthly_settlements))
                            }
                            OutlineButton(onClick = onGroups) { Text(stringResource(R.string.friend_groups)) }
                            OutlineButton(onClick = onAddFriendBill) { Text(stringResource(R.string.friend_paid)) }
                        }
                    }
                    EntryGroup(sorted) { person -> PersonRow(person) { onOpen(person.id) } }
                }
            }
            item(key = "space") { Spacer(Modifier.height(88.dp)) }
        }
    }
}

@Composable
private fun PersonRow(person: PersonBalance, onClick: () -> Unit) {
    val since = person.since?.let { stringResource(R.string.since, dayName(localTime(it).toLocalDate())) }
    val isOpen = person.balance.paise != 0L
    EntryRow(
        title = person.name,
        detail = listOfNotNull(person.way(), since).joinToString(" · "),
        amount = if (isOpen) person.owed() else "",
        amountColor = LedgerColors.balance(person.balance.paise),
        onClick = onClick
    )
}

/** Only this person's part of the payment. The label beside it says which way it counts. */
@Composable
private fun entryAmount(entry: LedgerEntryEntity): String = Money(abs(entry.amountPaise)).rupees()

@Composable
private fun LoanRow(loan: LoanEntry, onClick: () -> Unit) {
    val (entry, item) = loan
    val lines = listOfNotNull(
        dayName(localTime(entry.occurredAt).toLocalDate()),
        when {
            item.isSplit -> stringResource(R.string.split)
            item.paidByFriend -> stringResource(R.string.paid_by_friend)
            else -> kindLabel(item.kind, item.payment.direction)
        },
        entry.dueOn?.let { stringResource(R.string.due_date, dayName(LocalDate.ofEpochDay(it))) }
    )
    val isCashLoan = item.payment.inCash && item.kind.isLoan
    EntryRow(
        title = if (isCashLoan) stringResource(R.string.paid_in_cash) else item.title(),
        detail = lines.joinToString(" · "),
        amount = entryAmount(entry),
        amountColor = if (item.kind == PaymentKind.REPAYMENT) {
            LedgerColors.transfer
        } else {
            LedgerColors.balance(entry.amountPaise)
        },
        onClick = onClick
    )
}

/** @param person null while loading. */
@Composable
fun PersonScreen(
    person: PersonBalance?,
    entries: List<LoanEntry>,
    onBack: () -> Unit,
    onOpenPayment: (Long) -> Unit,
    onRename: (String) -> Unit,
    people: List<PersonBalance>,
    aliases: List<app.tracksss.data.PersonAliasEntity>,
    profile: @Composable ((PersonBalance) -> Unit) -> Unit
) {
    var mergeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var renaming by rememberSaveable { mutableStateOf(false) }
    ScreenFrame(
        title = person?.name.orEmpty(),
        onBack = onBack,
        actions = {
            LinkButton(onClick = {
                renaming = true
            }) { ButtonText(R.string.change, stringResource(R.string.name_label)) }
        }
    ) { padding ->
        LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
            item(key = "top") {
                Column {
                    if (person != null) {
                        Column(Modifier.padding(panelPadding)) {
                            AmountHeader(
                                person.owed(),
                                person.way(),
                                tint = LedgerColors.balance(person.balance.paise)
                            )
                        }
                    }
                    if (person != null) profile { mergeId = it.id }
                    EntryGroup(entries) { loan -> LoanRow(loan) { onOpenPayment(loan.item.id) } }
                }
            }
        }
    }
    if (person != null) {
        people.find { it.id == mergeId }?.let { target ->
            MergePreview(person, target, onConfirm = {
                mergeId = null
                onRename(target.name)
            }, onCancel = { mergeId = null })
        }
    }
    if (renaming && person != null) {
        var name by rememberSaveable { mutableStateOf(person.name) }
        val key = app.tracksss.data.identityKey(name)
        val target = people.find { it.id != person.id && it.name.equals(name.trim(), true) }
        val conflict = aliases.find { it.merchantKey == key && it.personId != person.id && it.personId != target?.id }
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text(stringResource(R.string.name_label)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LedgerField(value = name, onValueChange = { name = it })
                    if (conflict == null) {
                        Text(stringResource(R.string.person_join))
                    } else {
                        val owner = people.find { it.id == conflict.personId }
                        Text(
                            stringResource(R.string.alias_taken, owner?.name.orEmpty()),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                LinkButton(
                    onClick = {
                        if (target == null) onRename(name) else mergeId = target.id
                        renaming = false
                    },
                    enabled = name.isNotBlank() && conflict == null
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                LinkButton(onClick = { renaming = false }) { Text(stringResource(R.string.cancel)) }
            }
        )
    }
}
