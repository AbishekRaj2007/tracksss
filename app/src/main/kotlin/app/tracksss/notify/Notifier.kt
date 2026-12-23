package app.tracksss.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import app.tracksss.MainActivity
import app.tracksss.R
import app.tracksss.core.Money
import app.tracksss.core.parse.Direction
import app.tracksss.core.parse.PaymentKind
import app.tracksss.data.PaymentItem
import app.tracksss.data.PersonBalance
import app.tracksss.data.RepaymentQuestion
import app.tracksss.data.voiceEligible

/** Shows a notification for each new payment, with the buttons that save opening the app. */
class Notifier(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    init {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(PAYMENTS, text(R.string.channel_payments), NotificationManager.IMPORTANCE_DEFAULT),
                NotificationChannel(DUE, text(R.string.channel_due), NotificationManager.IMPORTANCE_DEFAULT)
            )
        )
    }

    /** @param question set when the payment looks like someone settling a debt. */
    fun paymentAdded(item: PaymentItem, question: RepaymentQuestion?) {
        // Withdrawals, card bills and transfers between own accounts need no decision.
        if (item.kind != PaymentKind.NORMAL && item.kind != PaymentKind.REPAYMENT) return
        val payment = item.payment
        val isDebit = payment.direction == Direction.DEBIT
        val amount = rupees(payment.amount)
        val name = item.name
        val title = when {
            name == null -> text(if (isDebit) R.string.notify_paid else R.string.notify_received, amount)
            isDebit -> text(R.string.notify_paid_to, amount, name)
            else -> text(R.string.notify_received_from, amount, name)
        }
        val builder = Notification.Builder(context, PAYMENTS)
            .setContentTitle(title)
            .setContentIntent(open(MainActivity.OPEN_PAYMENT, item.id))
        val offerVoice = item.voiceEligible()
        if (offerVoice) {
            builder.addAction(action(R.string.voice_split, open(MainActivity.OPEN_VOICE, item.id), R.drawable.ic_mic))
        }
        if (item.isSplit) {
            builder.setContentText(text(R.string.voice_matched))
        } else if (item.kind == PaymentKind.REPAYMENT) {
            builder.setContentText(text(R.string.repayment_saved))
        } else if (question != null) {
            builder
                .setContentText(repaymentQuestion(question))
                .addAction(action(R.string.yes, answer(NotificationReceiver.REPAID, item.id, question.person.id)))
                .addAction(action(R.string.no, answer(NotificationReceiver.NOT_REPAID, item.id)))
        } else {
            // This opens a screen, so it must be an activity intent. Android 12+ blocks opening one from a receiver.
            val loan = if (isDebit) R.string.kind_lent else R.string.kind_borrowed
            builder
                .apply { if (isDebit) addAction(action(R.string.split, open(MainActivity.OPEN_SPLIT, item.id))) }
                .addAction(action(loan, open(MainActivity.OPEN_LOAN, item.id)))
                .apply { if (!offerVoice) addAction(action(R.string.ok, answer(NotificationReceiver.OK, item.id))) }
        }
        show(PAYMENTS, item.id, builder)
    }

    private fun repaymentQuestion(question: RepaymentQuestion): String {
        val person = question.person
        return if (person.balance.paise > 0) {
            text(R.string.notify_repaid_to_me, person.name, rupees(person.balance))
        } else {
            text(R.string.notify_repaid_by_me, person.name, rupees(Money(0) - person.balance))
        }
    }

    fun due(entryId: Long, person: PersonBalance) {
        val theyOwe = person.balance.paise > 0
        val amount = rupees(if (theyOwe) person.balance else Money(0) - person.balance)
        val title = text(if (theyOwe) R.string.owes_you else R.string.you_owe_person, person.name, amount)
        val builder = Notification.Builder(context, DUE)
            .setContentTitle(title)
            .setContentText(text(R.string.due_today))
            .setContentIntent(open(MainActivity.OPEN_PERSON, person.id))
        show(DUE, entryId, builder)
    }

    fun cancelPayment(paymentId: Long) = manager.cancel(PAYMENTS, paymentId.toInt())

    /** After a restore the numbers in these notifications belong to other payments. */
    fun cancelAll() = manager.cancelAll()

    private fun show(channel: String, id: Long, builder: Notification.Builder) {
        if (!isAllowed()) return
        val notification = builder
            .setSmallIcon(R.drawable.ic_notification)
            .setAutoCancel(true)
            // Hides amounts and names on the lock screen when the phone is set to hide sensitive content.
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .build()
        manager.notify(channel, id.toInt(), notification)
    }

    private fun isAllowed() = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun action(label: Int, intent: PendingIntent, icon: Int = R.drawable.ic_notification) =
        Notification.Action.Builder(Icon.createWithResource(context, icon), text(label), intent)
            .build()

    private fun open(action: String, id: Long): PendingIntent = PendingIntent.getActivity(
        context,
        id.toInt(),
        Intent(context, MainActivity::class.java)
            .setAction(action)
            .putExtra(EXTRA_ID, id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun answer(action: String, id: Long, personId: Long = 0): PendingIntent = PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(
            context,
            NotificationReceiver::class.java
        ).setAction(action).putExtra(EXTRA_ID, id).putExtra(EXTRA_PERSON, personId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun rupees(amount: Money) = text(R.string.amount, amount.format())

    private fun text(id: Int, vararg values: Any): String = context.getString(id, *values)

    companion object {
        const val EXTRA_PERSON = "person_id"
        const val EXTRA_ID = "id"
        private const val PAYMENTS = "payments"
        private const val DUE = "due"
    }
}
