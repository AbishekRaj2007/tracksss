package app.tracksss.ui.voice

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.tracksss.R
import app.tracksss.data.PaymentItem
import app.tracksss.data.PendingVoice
import app.tracksss.data.voiceEligible
import app.tracksss.ui.LinkButton
import app.tracksss.ui.Panel
import app.tracksss.ui.dateAndTime
import app.tracksss.ui.rupees

@Composable
internal fun PendingPanel(
    draft: PendingVoice,
    payments: List<PaymentItem>,
    link: (PaymentItem) -> Unit,
    discard: () -> Unit
) {
    var expanded by rememberSaveable(draft.id) { mutableStateOf(false) }
    var removing by rememberSaveable(draft.id) { mutableStateOf(false) }
    Panel(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.pending_voice, draft.total.rupees()),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
            Text(dateAndTime(draft.createdAt), style = MaterialTheme.typography.bodySmall)
            val yours = draft.shares.fold(draft.total) { amount, share -> amount - share.second }
            Text(stringResource(R.string.your_share, yours.rupees()))
            for ((name, share) in draft.shares) {
                Text("$name  ·  ${share.rupees()}")
            }
            LinkButton(onClick = {
                expanded = !expanded
                removing = false
            }) {
                Text(stringResource(if (expanded) R.string.pending_hide else R.string.pending_manage))
            }
            if (expanded) {
                val disputed = payments.mapNotNull { it.payment.possibleDuplicateOf }.toSet()
                val choices = payments.filter {
                    it.voiceEligible() && it.id !in disputed && it.payment.amount == draft.total
                }.sortedBy { kotlin.math.abs(it.payment.occurredAt - draft.createdAt) }
                Text(stringResource(R.string.pending_explain))
                if (choices.isNotEmpty()) {
                    Text(stringResource(R.string.pending_link))
                    PaymentChoices(choices, link)
                }
                LinkButton(onClick = { if (removing) discard() else removing = true }) {
                    Text(stringResource(if (removing) R.string.pending_remove_confirm else R.string.pending_remove))
                }
            }
        }
    }
}
