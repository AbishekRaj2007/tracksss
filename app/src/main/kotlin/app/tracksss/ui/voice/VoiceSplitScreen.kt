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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.tracksss.core.voice.Allocation
import app.tracksss.core.voice.isConfirmation
import app.tracksss.core.voice.parseSplit
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonAliasEntity
import app.tracksss.data.PersonBalance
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
import kotlinx.coroutines.withContext

private enum class Mode { COMMAND, IDLE, CONFIRM, SAVING }

private data class Preview(val payment: PaymentItem, val allocation: Allocation, val people: Map<String, Long>)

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
    onSaved: (Long) -> Unit,
    listen: suspend (Context, () -> Unit) -> Heard = ::hear
) {
    val context = LocalContext.current
    val lifecycle = (LocalActivity.current as LifecycleOwner).lifecycle
    val opened = remember { System.currentTimeMillis() }
    val identities = remember(people, aliases) { voiceNames(people, aliases) }
    var transcript by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Long?>(null) }
    var mode by remember { mutableStateOf(Mode.IDLE) }
    var ready by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var review by remember { mutableStateOf<Preview?>(null) }
    var resumed by remember { mutableStateOf(lifecycle.currentState == Lifecycle.State.RESUMED) }
    var start by remember { mutableStateOf(true) }
    val command = remember(submitted, identities) { parseSplit(submitted, identities) }
    val choices = remember(payments, target, command) { voicePayments(payments, target, command?.total, opened) }
    val payment = choices.find { it.id == selected } ?: choices.singleOrNull().takeIf { selected == null }
    val latest by rememberUpdatedState(choices)

    fun submit(text: String) {
        mode = Mode.IDLE
        review = null
        message = null
        transcript = text
        submitted = text
    }

    fun begin() {
        ready = false
        message = null
        mode = if (review == null) Mode.COMMAND else Mode.CONFIRM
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

    // Bind the amount, people and specific debit before starting a separate confirmation utterance.
    LaunchedEffect(command, payment, submitted, resumed, people, selected) {
        if (review != null || !resumed || submitted.isEmpty() || mode != Mode.IDLE) return@LaunchedEffect
        if (command == null || payment == null) return@LaunchedEffect
        val allocation = command.allocate(payment.payment.amount) ?: return@LaunchedEffect
        review = Preview(payment, allocation, people.associate { it.name to it.id })
        begin()
    }

    val activeMode = mode
    val preview = review
    LaunchedEffect(activeMode, preview) {
        if (activeMode != mode) return@LaunchedEffect
        if (activeMode == Mode.SAVING && preview != null) {
            if (onSave(preview.payment, preview.allocation, preview.people)) {
                onSaved(preview.payment.id)
            } else {
                submit("")
                message = R.string.check_changed
            }
            return@LaunchedEffect
        }
        if (!resumed || mode == Mode.IDLE) return@LaunchedEffect
        val confirming = activeMode == Mode.CONFIRM
        if (confirming) withContext(Dispatchers.Main) { delay(650) }
        val result = listen(context) { ready = true }
        if (!resumed || mode != activeMode) return@LaunchedEffect
        mode = Mode.IDLE
        when {
            result.error != null -> message = result.error.message()
            result.words.trim().trimEnd('.', '!').equals("cancel", true) -> onBack()
            !confirming -> submit(result.words)
            isConfirmation(result.words) && preview != null && preview.payment in latest -> mode = Mode.SAVING
            else -> message = R.string.voice_unconfirmed
        }
    }

    val listening = mode == Mode.COMMAND || mode == Mode.CONFIRM
    val status = when {
        mode == Mode.SAVING -> R.string.voice_saving
        listening && !ready -> R.string.voice_starting
        mode == Mode.CONFIRM -> R.string.voice_say_confirm
        mode == Mode.COMMAND -> R.string.voice_listening
        message != null -> message!!
        preview != null -> R.string.voice_review
        submitted.isNotEmpty() && command == null -> R.string.voice_invalid
        target != null && choices.isEmpty() -> R.string.voice_mismatch
        choices.isEmpty() -> R.string.voice_wait
        payment == null -> R.string.voice_pick
        command != null -> R.string.voice_maths
        else -> R.string.voice_hint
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
                        stringResource(status),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center
                    )
                    (preview?.payment ?: payment)?.let { item ->
                        Text(item.payment.amount.rupees(), style = MaterialTheme.typography.displaySmall)
                        Text(item.title(), style = MaterialTheme.typography.titleMedium)
                        Text(dateAndTime(item.payment.occurredAt), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (preview != null) {
                SharesPanel(preview)
                Text(transcript, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MainButton(
                    stringResource(R.string.voice_confirm),
                    enabled =
                        mode != Mode.SAVING && preview.payment in choices
                ) {
                    mode = Mode.SAVING
                }
                OutlineButton(onClick = {
                    submit("")
                    start = true
                }, enabled = mode != Mode.SAVING) {
                    Text(stringResource(R.string.voice_redo))
                }
            } else {
                if (payment == null && choices.isNotEmpty()) {
                    choices.forEach { item ->
                        OutlineButton(onClick = { selected = item.id }) {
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
                Text(stringResource(R.string.voice_examples), color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun SharesPanel(preview: Preview) {
    Panel {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val allocation = preview.allocation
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
