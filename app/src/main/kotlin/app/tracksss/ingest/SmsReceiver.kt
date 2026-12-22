package app.tracksss.ingest

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony.Sms
import app.tracksss.TracksssApp
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.data.IncomingAlert
import app.tracksss.data.PaymentOrigin
import kotlinx.coroutines.launch

/** Handles each SMS as it arrives. If this is ever missed, the next inbox scan finds the message. */
class SmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Sms.Intents.SMS_RECEIVED_ACTION) return
        val parts = Sms.Intents.getMessagesFromIntent(intent)?.filterNotNull().orEmpty()
        val first = parts.firstOrNull() ?: return
        val alert =
            IncomingAlert(
                source = AlertSource.SMS,
                sender = first.displayOriginatingAddress.orEmpty(),
                // A long SMS arrives in several parts.
                body = parts.joinToString("") { it.displayMessageBody.orEmpty() },
                receivedAt = System.currentTimeMillis(),
                sentAt = first.timestampMillis.takeIf { it > 0 },
                smsId = null
            )
        val app = context.applicationContext as TracksssApp
        val pending = goAsync()
        app.scope.launch {
            try {
                app.announce(app.repository.process(listOf(alert), PaymentOrigin.AUTOMATIC))
            } finally {
                pending.finish()
            }
        }
    }
}
