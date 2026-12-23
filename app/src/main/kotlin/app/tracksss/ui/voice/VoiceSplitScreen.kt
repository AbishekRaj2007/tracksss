package app.tracksss.ui.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.categorise.Category
import app.tracksss.core.voice.Allocation
import app.tracksss.core.voice.VoiceCommand
import app.tracksss.core.voice.correctSplit
import app.tracksss.core.voice.isConfirmation
import app.tracksss.core.voice.parseSplitWithGroups
import app.tracksss.core.voice.parseVoiceCommand
import app.tracksss.data.FriendGroup
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonAliasEntity
import app.tracksss.data.PersonBalance
import app.tracksss.data.RepaymentQuestion
import app.tracksss.data.voiceNames
import app.tracksss.data.voicePayments
import app.tracksss.ui.FormColumn
import app.tracksss.ui.LedgerField
import app.tracksss.ui.LinkButton
import app.tracksss.ui.MainButton
import app.tracksss.ui.OutlineButton
import app.tracksss.ui.Panel
import app.tracksss.ui.ScreenFrame
import app.tracksss.ui.SummaryPanel
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.rupees
import app.tracksss.ui.title
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Mode { COMMAND, IDLE, CONFIRM, SAVING }

private data class Preview(
    val payment: PaymentItem?,
    val total: Money,
    val allocation: Allocation,
    val people: Map<String, Long>
)

private fun SpeechIssue.message() = when (this) {
    SpeechIssue.PERMISSION -> R.string.voice_permission
    SpeechIssue.LANGUAGE -> R.string.voice_language
    SpeechIssue.UNAVAILABLE -> R.string.voice_unavailable
    SpeechIssue.NO_SPEECH -> R.string.voice_retry
    SpeechIssue.BUSY -> R.string.voice_busy
}

@Composable
internal fun VoiceSplitScreen(
    target: Long?,
    payments: List<PaymentItem>,
    people: List<PersonBalance>,
    aliases: List<PersonAliasEntity>,
    onBack: () -> Unit,
    onSettings: () -> Unit,
    onManual: (Long) -> Unit,
    onSave: suspend (PaymentItem, Allocation, Map<String, Long>) -> Boolean,
    onQueue: suspend (Money, Allocation, Map<String, Long>, Long) -> Boolean,
    onSaved: (Long?) -> Unit,
    groups: List<FriendGroup> = emptyList(),
    categories: Map<String, Category> = emptyMap(),
    repayments: List<RepaymentQuestion> = emptyList(),
    saveAssistant: suspend (AssistantAction) -> Boolean = { false },
    rememberName: suspend (String, PersonBalance) -> Boolean = { _, _ -> false },
    listen: (suspend (Context, () -> Unit, (String) -> Unit) -> Heard)? = null
) {
    val learningScope = rememberCoroutineScope()
    var learning by remember { mutableStateOf<String?>(null) }
    var learningBusy by remember { mutableStateOf(false) }
    var learningFailed by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycle = (LocalActivity.current as LifecycleOwner).lifecycle
    val opened = remember { System.currentTimeMillis() }
    val identities = remember(people, aliases) { voiceNames(people, aliases) }
    val groupNames = remember(groups, people) {
        val byId = people.associate { it.id to it.name }
        groups.mapNotNull { group ->
            val names = group.memberIds.mapNotNull(byId::get)
            if (names.size == group.memberIds.size) group.name to names else null
        }.toMap()
    }
    var transcript by remember { mutableStateOf("") }
    var partial by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    var mode by remember { mutableStateOf(Mode.IDLE) }
    var ready by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var action by remember { mutableStateOf<AssistantAction?>(null) }
    var review by remember { mutableStateOf<Preview?>(null) }
    var resumed by remember { mutableStateOf(lifecycle.currentState == Lifecycle.State.RESUMED) }
    var start by remember { mutableStateOf(true) }
    val assistant = remember(submitted, identities, categories, target) {
        if (target == null) parseVoiceCommand(submitted, identities, categories.keys.toList()) else null
    }
    val command =
        remember(submitted, identities, groupNames, assistant) {
            if (assistant == null) parseSplitWithGroups(submitted, identities, groupNames) else null
        }
    val choices = remember(payments, target, command) { voicePayments(payments, target, command?.statedTotal, opened) }
    val payment = choices.find { it.id == selected } ?: choices.singleOrNull().takeIf { selected == null }
    val latest by rememberUpdatedState(choices)

    fun submit(text: String) {
        mode = Mode.IDLE
        review = null
        action = null
        message = null
        transcript = text
        submitted = text
    }

    fun begin() {
        partial = ""
        ready = false
        message = null
        mode = if (review == null && action == null) Mode.COMMAND else Mode.CONFIRM
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) start = true else message = R.string.voice_permission
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            resumed = lifecycle.currentState == Lifecycle.State.RESUMED
            if (event == Lifecycle.Event.ON_PAUSE && mode != Mode.SAVING) mode = Mode.IDLE
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(resumed, start) {
        if (!start || !resumed) return@LaunchedEffect
        start = false
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            begin()
        } else {
            consent.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(assistant, people) {
        if (action != null || mode != Mode.IDLE) return@LaunchedEffect
        action = when (val request = assistant) {
            is VoiceCommand.CashExpense -> AssistantAction(request)

            is VoiceCommand.Repayment -> {
                val person = people.find { it.name == request.person }
                val balance = person?.balance?.paise ?: 0L
                val due = if (request.received) balance else -balance
                if (request.cash && person != null && request.amount.paise in 1..due) {
                    AssistantAction(request, person.id)
                } else {
                    null
                }
            }

            else -> null
        }
    }

    // Freeze the spoken total and shares. A pending confirmation may only match the exact total.
    val total = command?.statedTotal ?: payment?.payment?.amount
    LaunchedEffect(command, payment, submitted, resumed, people, selected) {
        if (review != null || !resumed || submitted.isEmpty() || mode != Mode.IDLE) return@LaunchedEffect
        if (command == null || total == null) return@LaunchedEffect
        val allocation = command.allocate(total) ?: return@LaunchedEffect
        review = Preview(payment, total, allocation, people.associate { it.name to it.id })
        if (payment != null || target == null) {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                begin()
            }
        }
    }

    val activeMode = mode
    val preview = review
    LaunchedEffect(activeMode, preview, action) {
        if (activeMode != mode) return@LaunchedEffect
        if (activeMode == Mode.SAVING && action != null) {
            val draft = checkNotNull(action)
            val saved = saveAssistant(draft)
            submit("")
            message = if (saved) R.string.voice_entry_saved else R.string.check_changed
            return@LaunchedEffect
        }
        if (activeMode == Mode.SAVING && preview != null) {
            val saved = if (preview.payment != null) {
                onSave(preview.payment, preview.allocation, preview.people)
            } else {
                target == null && onQueue(preview.total, preview.allocation, preview.people, opened)
            }
            if (saved) {
                onSaved(preview.payment?.id)
            } else {
                submit("")
                message = R.string.check_changed
            }
            return@LaunchedEffect
        }
        if (!resumed || mode == Mode.IDLE) return@LaunchedEffect
        val confirming = activeMode == Mode.CONFIRM
        if (confirming) withContext(Dispatchers.Main) { delay(650) }
        val onReady = { ready = true }
        val onPartial = { words: String ->
            if (resumed && mode == activeMode) partial = words
        }
        // Only offer names during dictation. Confirmation always requires a separate, explicit final result.
        val hints = if (confirming) {
            emptyList()
        } else {
            listOf("split", "rupees", "equally", "rest mine") + (groupNames.keys + identities.keys).filter { name ->
                name.length in 2..40 && name.all { it.isLetter() || it == ' ' }
            }.take(40)
        }
        val result = listen?.invoke(context, onReady, onPartial) ?: hear(context, hints, onReady, onPartial)
        if (!resumed || mode != activeMode) return@LaunchedEffect
        mode = Mode.IDLE
        if (!confirming && result.error != null && partial.isNotBlank()) transcript = partial
        partial = ""
        when {
            result.error != null -> message = result.error.message()

            result.words.trim().trimEnd('.', '!').equals("cancel", true) -> onBack()

            !confirming -> submit(result.words)

            isConfirmation(result.words) && action != null -> mode = Mode.SAVING

            isConfirmation(result.words) && preview != null &&
                (preview.payment?.let { it in latest } ?: (target == null)) -> mode = Mode.SAVING

            else -> {
                val revised = preview?.let { correctSplit(result.words, it.allocation, identities) }
                if (preview != null && revised != null) {
                    review = preview.copy(allocation = revised)
                    message = R.string.voice_corrected
                } else {
                    message = R.string.voice_unconfirmed
                }
            }
        }
    }

    val listening = mode == Mode.COMMAND || mode == Mode.CONFIRM
    val status = when {
        mode == Mode.SAVING -> R.string.voice_saving
        listening && !ready -> R.string.voice_starting
        mode == Mode.CONFIRM && action != null -> R.string.voice_confirm_entry
        mode == Mode.CONFIRM -> R.string.voice_say_confirm
        mode == Mode.COMMAND -> R.string.voice_listening
        message != null -> message!!
        assistant != null -> R.string.voice_assistant_result
        preview != null -> R.string.voice_review
        submitted.isNotEmpty() && command == null -> R.string.voice_invalid
        target != null && choices.isEmpty() -> R.string.voice_mismatch
        command != null && total == null && choices.isEmpty() -> R.string.voice_need_total
        command != null && total != null -> R.string.voice_maths
        choices.isEmpty() -> R.string.voice_wait
        payment == null -> R.string.voice_pick
        else -> R.string.voice_hint
    }
    val interim = remember(partial, identities, groupNames) { parseSplitWithGroups(partial, identities, groupNames) }
    val interimTotal = interim?.statedTotal
    val liveShares = if (mode == Mode.COMMAND && interimTotal != null) interim.allocate(interimTotal) else null
    val nameToLearn = learning
    if (nameToLearn != null && preview != null) {
        AlertDialog(
            onDismissRequest = { if (!learningBusy) learning = null },
            title = { Text(stringResource(R.string.voice_learn_title, nameToLearn)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.voice_learn_hint))
                    if (learningFailed) Text(stringResource(R.string.check_changed))
                    for (person in people.filter { owner ->
                        preview.allocation.others.none { it.first == owner.name }
                    }) {
                        LinkButton(onClick = {
                            learningBusy = true
                            learningScope.launch {
                                if (rememberName(nameToLearn, person)) {
                                    val shares = preview.allocation.others.map { (name, share) ->
                                        (if (name == nameToLearn) person.name else name) to share
                                    }
                                    review = preview.copy(allocation = preview.allocation.copy(others = shares))
                                    learning = null
                                    message = R.string.voice_corrected
                                } else {
                                    learningFailed = true
                                }
                                learningBusy = false
                            }
                        }, enabled = !learningBusy) { Text(person.name) }
                    }
                }
            },
            confirmButton = {
                LinkButton(onClick = { learning = null }, enabled = !learningBusy) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
    ScreenFrame(stringResource(R.string.voice_split), onBack) { padding ->
        FormColumn(padding) {
            SummaryPanel {
                Column(
                    Modifier.fillMaxWidth().padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        painterResource(R.drawable.ic_mic),
                        null,
                        Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        stringResource(R.string.voice_engine),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        stringResource(status),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    if (listening && partial.isNotBlank()) {
                        Text(partial, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                    }
                    (preview?.total ?: interimTotal ?: total)?.let {
                        Text(it.rupees(), style = MaterialTheme.typography.displaySmall)
                    }
                    if (preview != null && preview.payment == null && target == null) {
                        Text(stringResource(R.string.voice_pending_hint), textAlign = TextAlign.Center)
                    } else if (liveShares == null && assistant == null) {
                        (preview?.payment ?: payment)?.let { item ->
                            Text(item.title(), style = MaterialTheme.typography.titleMedium)
                            Text(dateAndTime(item.payment.occurredAt), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            if (assistant != null) {
                AssistantResult(
                    assistant, action, people, payments, categories, repayments, mode == Mode.SAVING,
                    onBank = { action = it },
                    onConfirm = { mode = Mode.SAVING }
                )
                Text(transcript, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LinkButton(onClick = {
                    val spoken = transcript
                    submit("")
                    transcript = spoken
                }, enabled = mode != Mode.SAVING) { Text(stringResource(R.string.voice_edit)) }
                LinkButton(onClick = {
                    submit("")
                    start = true
                }, enabled = mode != Mode.SAVING) {
                    Text(stringResource(R.string.voice_new_request))
                }
            } else if (preview != null) {
                SharesPanel(preview.allocation)
                Text(transcript, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val newNames = preview.allocation.others.map { it.first }.filterNot { it in preview.people }
                if (newNames.isNotEmpty()) {
                    Text(
                        stringResource(R.string.voice_new_people, newNames.joinToString(", ")),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                for (name in newNames) {
                    if (people.any { owner -> preview.allocation.others.none { it.first == owner.name } }) {
                        LinkButton(onClick = {
                            mode = Mode.IDLE
                            learningFailed = false
                            learning = name
                        }, enabled = mode != Mode.SAVING) {
                            Text(stringResource(R.string.voice_learn_action, name))
                        }
                    }
                }
                if (preview.payment == null && target != null) {
                    Text(stringResource(R.string.voice_mismatch), color = MaterialTheme.colorScheme.error)
                }
                if (preview.payment == null && target == null && choices.isNotEmpty() && mode != Mode.SAVING) {
                    Text(stringResource(R.string.voice_pick))
                    PaymentChoices(choices) { item ->
                        review = preview.copy(payment = item)
                        begin()
                    }
                }
                MainButton(
                    stringResource(if (preview.payment == null) R.string.voice_queue else R.string.voice_confirm),
                    enabled = mode != Mode.SAVING && (preview.payment?.let { it in choices } ?: (target == null))
                ) {
                    mode = Mode.SAVING
                }
                LinkButton(onClick = {
                    mode = Mode.IDLE
                    partial = ""
                    submitted = ""
                    message = null
                    review = null
                }, enabled = mode != Mode.SAVING) {
                    Text(stringResource(R.string.voice_edit))
                }
                OutlineButton(onClick = {
                    selected = null
                    submit("")
                    start = true
                }, enabled = mode != Mode.SAVING) {
                    Text(stringResource(R.string.voice_redo))
                }
            } else {
                if (liveShares != null) {
                    SharesPanel(liveShares)
                } else if (payment == null && choices.isNotEmpty()) {
                    PaymentChoices(choices) { selected = it.id }
                }
                Text(
                    stringResource(
                        if (target ==
                            null
                        ) {
                            R.string.voice_assistant_examples
                        } else {
                            R.string.voice_examples
                        }
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LedgerField(
                    transcript,
                    {
                        mode = Mode.IDLE
                        message = null
                        submitted = ""
                        transcript = it
                    },
                    label = { Text(stringResource(R.string.voice_command)) },
                    modifier = Modifier.fillMaxWidth()
                )
                if (transcript.isNotBlank()) {
                    MainButton(stringResource(R.string.voice_preview)) { submit(transcript) }
                }
                if (payment != null) {
                    LinkButton(onClick = { onManual(payment.id) }) {
                        Text(stringResource(R.string.voice_manual))
                    }
                }
            }
            if (mode != Mode.SAVING) {
                if (listening) {
                    LinkButton(onClick = { mode = Mode.IDLE }) { Text(stringResource(R.string.voice_stop)) }
                } else {
                    OutlineButton(onClick = { start = true }) { Text(stringResource(R.string.voice_listen)) }
                }
                if (message == R.string.voice_permission) {
                    LinkButton(onClick = onSettings) { Text(stringResource(R.string.open_settings)) }
                }
                LinkButton(onClick = onBack) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

@Composable
internal fun PaymentChoices(choices: List<PaymentItem>, pick: (PaymentItem) -> Unit) {
    choices.forEach { item ->
        OutlineButton(onClick = { pick(item) }) {
            Text(
                stringResource(
                    R.string.voice_choice,
                    item.title(),
                    item.payment.amount.rupees(),
                    dateAndTime(item.payment.occurredAt)
                )
            )
        }
    }
}

@Composable
private fun SharesPanel(allocation: Allocation) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val yours = stringResource(R.string.you) to allocation.yours
            for ((name, amount) in listOf(yours) + allocation.others) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(name, Modifier.weight(1f))
                    Text(
                        amount.rupees(),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
