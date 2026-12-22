package app.tracksss.ingest

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import app.tracksss.TracksssApp
import app.tracksss.core.dedupe.AlertSource
import app.tracksss.core.parse.notificationBody
import app.tracksss.data.IncomingAlert
import app.tracksss.data.PaymentOrigin
import kotlinx.coroutines.launch

/**
 * Reads payments from the notifications of the apps the user allowed. Android delivers every app's notifications here,
 * so the content of any other app must never be looked at.
 */
class PaymentAppListener : NotificationListenerService() {
    /** Also catches what was posted while Android had this stopped, as long as it is still showing. */
    override fun onListenerConnected() = handle { activeNotifications.orEmpty().toList() }

    override fun onNotificationPosted(notification: StatusBarNotification) = handle { listOf(notification) }

    private fun handle(posted: () -> List<StatusBarNotification>) {
        val app = applicationContext as TracksssApp
        // Android can disconnect the listener at any moment, and then this isn't allowed any more.
        val notifications = runCatching(posted).getOrDefault(emptyList())
        app.scope.launch {
            val allowed = app.allowedApps()
            val alerts = notifications.filter { it.packageName in allowed }.mapNotNull(::alertFrom)
            if (alerts.isNotEmpty()) app.announce(app.repository.process(alerts, PaymentOrigin.AUTOMATIC))
        }
    }

    companion object {
        private const val NOT_NEWS =
            Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE

        fun component(context: Context) = ComponentName(context, PaymentAppListener::class.java)

        fun hasAccess(context: Context) =
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)

        /** Asks Android to start the listener again if it was stopped. Does nothing while it is running. */
        fun reconnect(context: Context) {
            if (!hasAccess(context)) return
            try {
                requestRebind(component(context))
            } catch (_: SecurityException) {
                // Access was turned off just now.
            }
        }

        /** Null for notifications that can't be about a finished payment. */
        fun alertFrom(posted: StatusBarNotification): IncomingAlert? {
            val notification = posted.notification
            if (notification.flags and NOT_NEWS != 0) return null
            fun text(key: String) = notification.extras.getCharSequence(key)?.toString()
            val title = text(Notification.EXTRA_TITLE)
            val isChat = notification.category == Notification.CATEGORY_MESSAGE ||
                notification.extras.containsKey(Notification.EXTRA_MESSAGES)
            val body = notificationBody(
                title = title.takeUnless { isChat },
                text = text(Notification.EXTRA_TEXT),
                longText = text(Notification.EXTRA_BIG_TEXT)
            )
            if (body.isEmpty()) return null
            return IncomingAlert(
                source = AlertSource.NOTIFICATION,
                sender = posted.packageName,
                body = body,
                receivedAt = posted.postTime,
                sentAt = notification.`when`.takeIf { it > 0 },
                smsId = null,
                chatName = if (isChat) title.orEmpty() else null
            )
        }
    }
}
