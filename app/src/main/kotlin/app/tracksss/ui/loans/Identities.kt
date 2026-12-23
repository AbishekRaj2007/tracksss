package app.tracksss.ui.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.data.PersonAliasEntity
import app.tracksss.data.PersonBalance
import app.tracksss.data.identityKey
import app.tracksss.ui.ChoiceChip
import app.tracksss.ui.LedgerField
import app.tracksss.ui.LinkButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.panelPadding
import app.tracksss.ui.summary

@Composable
internal fun Identities(
    person: PersonBalance,
    people: List<PersonBalance>,
    aliases: List<PersonAliasEntity>,
    senders: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (PersonAliasEntity) -> Unit,
    onTrust: (PersonAliasEntity, Boolean) -> Unit,
    onMerge: (PersonBalance) -> Unit
) {
    var adding by rememberSaveable(person.id) { mutableStateOf(false) }
    var merging by rememberSaveable(person.id) { mutableStateOf(false) }
    var selected by rememberSaveable(person.id) { mutableStateOf<String?>(null) }
    val own = aliases.filter { it.personId == person.id }
    Panel(Modifier.padding(panelPadding)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.identities), style = MaterialTheme.typography.titleMedium)
            if (own.isEmpty()) {
                Text(
                    stringResource(R.string.alias_hint, person.name),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            own.forEach { alias ->
                val mode = when {
                    alias.voiceOnly -> R.string.voice_alias_only
                    alias.trustedSince == null -> R.string.ask_first
                    else -> R.string.auto_exact
                }
                OutlineButton(onClick = { selected = alias.merchantKey }) {
                    Text(
                        stringResource(R.string.time_and_detail, alias.label ?: alias.merchantKey, stringResource(mode))
                    )
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinkButton(onClick = { adding = true }) { Text(stringResource(R.string.add_alias)) }
                if (people.size > 1) {
                    LinkButton(onClick = { merging = true }) { Text(stringResource(R.string.merge_people)) }
                }
            }
        }
    }
    if (adding) {
        var name by rememberSaveable { mutableStateOf("") }
        val key = identityKey(name)
        val owner = aliases.find { it.merchantKey == key }?.personId
            ?: people.find { it.id != person.id && identityKey(it.name) == key }?.id
        val close = { adding = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.add_alias)) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(stringResource(R.string.alias_hint, person.name))
                    LedgerField(name, { name = it }, label = { Text(stringResource(R.string.bank_identity)) })
                    if (owner != null) {
                        Text(
                            stringResource(R.string.alias_taken, people.find { it.id == owner }?.name.orEmpty()),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (senders.isNotEmpty()) {
                        Text(stringResource(R.string.recent_senders), style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            senders.forEach { ChoiceChip(it == name, { name = it }, { Text(it) }) }
                        }
                    }
                }
            },
            confirmButton = {
                LinkButton(onClick = {
                    onAdd(name)
                    close()
                }, enabled = key != null && owner == null) {
                    Text(stringResource(R.string.add))
                }
            },
            dismissButton = { LinkButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
        )
    }
    own.find { it.merchantKey == selected }?.let { alias ->
        val close = { selected = null }
        val enable = alias.trustedSince == null
        AlertDialog(
            onDismissRequest = close,
            title = { Text(alias.label ?: alias.merchantKey) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (alias.voiceOnly) {
                        Text(stringResource(R.string.voice_alias_only))
                    } else {
                        Text(stringResource(R.string.trust_explanation, person.name))
                    }
                    LinkButton(onClick = {
                        onRemove(alias)
                        close()
                    }) {
                        Text(stringResource(R.string.unlink), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                if (!alias.voiceOnly) {
                    LinkButton(onClick = {
                        onTrust(alias, enable)
                        close()
                    }) {
                        Text(stringResource(if (enable) R.string.enable_auto else R.string.ask_first))
                    }
                }
            },
            dismissButton = { LinkButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
        )
    }
    if (merging) {
        val close = { merging = false }
        AlertDialog(
            onDismissRequest = close,
            title = { Text(stringResource(R.string.merge_people)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.merge_choose, person.name))
                    people.filter { it.id != person.id }.forEach { target ->
                        LinkButton(onClick = {
                            onMerge(target)
                            close()
                        }) { Text(target.summary()) }
                    }
                }
            },
            confirmButton = { LinkButton(onClick = close) { Text(stringResource(R.string.cancel)) } }
        )
    }
}

@Composable
internal fun MergePreview(source: PersonBalance, target: PersonBalance, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val result = target.copy(balance = source.balance + target.balance)
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.merge_people)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(source.summary())
                Text(target.summary())
                Text(
                    result.summary(),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                val count = source.entryCount + target.entryCount
                Text(pluralStringResource(R.plurals.merge_warning, count, target.name, count))
            }
        },
        confirmButton = { LinkButton(onClick = onConfirm) { Text(stringResource(R.string.merge_people)) } },
        dismissButton = { LinkButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } }
    )
}
