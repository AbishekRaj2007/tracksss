package app.tracksss.ui.loans

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.data.FriendGroup
import app.tracksss.data.PersonBalance
import app.tracksss.ui.FormColumn
import app.tracksss.ui.LedgerField
import app.tracksss.ui.LinkButton
import app.tracksss.ui.MainButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import kotlinx.coroutines.launch

@Composable
internal fun FriendGroupsScreen(
    groups: List<FriendGroup>,
    people: List<PersonBalance>,
    onSave: suspend (String?, String, List<Long>) -> Boolean,
    onDelete: suspend (String) -> Unit,
    onBack: () -> Unit
) {
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    ScreenFrame(stringResource(R.string.friend_groups), onBack) { padding ->
        FormColumn(padding) {
            Text(stringResource(R.string.group_example))
            for (group in groups) {
                Panel(onClick = {
                    adding = false
                    editing = group.id
                }) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(group.name)
                        Text(people.filter { it.id in group.memberIds }.joinToString(", ") { it.name })
                    }
                }
            }
            if (!adding && editing == null) {
                MainButton(stringResource(R.string.group_add), enabled = people.isNotEmpty()) { adding = true }
                if (people.isEmpty()) Text(stringResource(R.string.group_needs_people))
            } else {
                val group = groups.find { it.id == editing }
                key(editing, adding) {
                    var name by rememberSaveable { mutableStateOf(group?.name.orEmpty()) }
                    var members by rememberSaveable { mutableStateOf(group?.memberIds.orEmpty().toLongArray()) }
                    var failed by rememberSaveable { mutableStateOf(false) }
                    var removing by rememberSaveable { mutableStateOf(false) }
                    var busy by rememberSaveable { mutableStateOf(false) }
                    LedgerField(name, { name = it }, label = { Text(stringResource(R.string.group_name)) })
                    for (person in people) {
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            Checkbox(person.id in members, { checked ->
                                members = if (checked) {
                                    members + person.id
                                } else {
                                    members.filterNot {
                                        it == person.id
                                    }.toLongArray()
                                }
                            }, enabled = !busy)
                            Text(person.name)
                        }
                    }
                    if (failed) Text(stringResource(R.string.group_invalid))
                    MainButton(
                        stringResource(R.string.save),
                        enabled = !busy && name.isNotBlank() && members.isNotEmpty()
                    ) {
                        busy = true
                        scope.launch {
                            if (onSave(group?.id, name, members.toList())) {
                                adding = false
                                editing = null
                            } else {
                                failed = true
                            }
                            busy = false
                        }
                    }
                    if (group != null) {
                        LinkButton(onClick = {
                            if (!removing) {
                                removing = true
                            } else {
                                busy = true
                                scope.launch {
                                    onDelete(group.id)
                                    editing = null
                                }
                            }
                        }, enabled = !busy) {
                            Text(stringResource(if (removing) R.string.group_remove_confirm else R.string.group_remove))
                        }
                    }
                    LinkButton(onClick = {
                        editing = null
                        adding = false
                    }, enabled = !busy) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
        }
    }
}
