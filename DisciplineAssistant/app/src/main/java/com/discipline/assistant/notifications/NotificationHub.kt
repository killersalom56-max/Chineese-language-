package com.discipline.assistant.notifications

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.discipline.assistant.data.Prefs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class CapturedNotification(
    val key: String,
    val pkg: String,
    val appLabel: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val replyAction: Notification.Action?
) {
    val canReply get() = replyAction != null
}

/**
 * Only notifications from apps the user explicitly enabled in Settings are exposed.
 * Everything else is ignored (only the package name is remembered so Settings can list the app).
 */
class NotificationHub : NotificationListenerService() {

    override fun onListenerConnected() = rebuild()

    override fun onListenerDisconnected() {
        _feed.value = emptyList()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        Prefs.get(this).markSeen(sbn.packageName)
        rebuild()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) = rebuild()

    private fun rebuild() {
        val read = Prefs.get(this).readPackages
        val active = try {
            activeNotifications ?: emptyArray()
        } catch (_: Exception) {
            emptyArray()
        }
        _feed.value = active
            .filter {
                it.packageName in read && it.packageName != packageName && it.isClearable &&
                    (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0
            }
            .map { toCaptured(it) }
            .sortedByDescending { it.postedAt }
            .take(30)
    }

    private fun toCaptured(sbn: StatusBarNotification): CapturedNotification {
        val n = sbn.notification
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
            ?.toString().orEmpty()
        val action = n.actions?.firstOrNull { a -> a.remoteInputs?.any { it.allowFreeFormInput } == true }
        return CapturedNotification(
            sbn.key, sbn.packageName, labelFor(this, sbn.packageName), title, text, sbn.postTime, action
        )
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        private val _feed = MutableStateFlow<List<CapturedNotification>>(emptyList())
        val feed: StateFlow<List<CapturedNotification>> = _feed
        @Volatile private var instance: NotificationHub? = null

        fun labelFor(ctx: Context, pkg: String): String = try {
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (_: Exception) {
            pkg
        }

        /** Refresh after the user changes the allow-list in Settings. */
        fun refresh() = instance?.rebuild()

        /** Sends [text] through the notification's inline-reply action. Respects the per-app reply allow-list. */
        fun reply(ctx: Context, key: String, text: String): Boolean {
            val item = _feed.value.firstOrNull { it.key == key } ?: return false
            if (item.pkg !in Prefs.get(ctx).replyPackages) return false
            val action = item.replyAction ?: return false
            val inputs = action.remoteInputs ?: return false
            val results = Bundle()
            inputs.forEach { results.putCharSequence(it.resultKey, text) }
            val intent = Intent()
            RemoteInput.addResultsToIntent(inputs, intent, results)
            return try {
                action.actionIntent.send(ctx, 0, intent)
                true
            } catch (_: PendingIntent.CanceledException) {
                false
            }
        }
    }
}
