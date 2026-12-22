package app.tracksss.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.tracksss.TracksssApp
import app.tracksss.core.parse.PaymentKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Handles the notification buttons that don't need to open the app. */
class NotificationReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TracksssApp
        val paymentId = intent.getLongExtra(Notifier.EXTRA_ID, 0)
        val pending = goAsync()
        app.scope.launch {
            try {
                when (intent.action) {
                    REPAID -> app.loans.questionFor(paymentId).first()?.let {
                        app.loans.record(paymentId, PaymentKind.REPAYMENT, it.person.name)
                    }

                    NOT_REPAID -> app.loans.notARepayment(paymentId)
                }
                app.notifier.cancelPayment(paymentId)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val OK = "app.tracksss.OK"
        const val REPAID = "app.tracksss.REPAID"
        const val NOT_REPAID = "app.tracksss.NOT_REPAID"
    }
}
