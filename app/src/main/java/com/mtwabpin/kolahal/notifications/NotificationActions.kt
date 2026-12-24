// LAST_UPDATED: [2026-12-25 Fri 03:57]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import android.app.ActivityOptions
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Actions the terminal can take on a feed entry, and helpers for listener access. */
object NotificationActions {

    /**
     * True when the user granted Kolahal notification access. We ask Android directly, because the
     * setting that also stores it can be late to update.
     */
    fun isEnabled(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(
                ComponentName(
                    context,
                    KolahalNotificationListener::class.java
                )
            )

    /** Intent for the access screen. On API 30+ it is the page for this app; otherwise, or if that fails, the list. */
    fun settingsIntent(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 30) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    ComponentName(
                        context,
                        KolahalNotificationListener::class.java
                    ).flattenToString(),
                )
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (detail.resolveActivity(context.packageManager) != null) return detail
        }
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /**
     * Runs the notification's tap action if the notification is still showing. Like the shade, it
     * dismisses auto-cancel notifications. Returns false when the notification is gone or has no intent.
     */
    fun open(context: Context, key: String): Boolean {
        // Null when we couldn't ask, for example when access was just removed and the listener is
        // not unbound yet. Then the tap intent saved in the store still works. Only a real answer
        // without the notification means it is gone.
        val asked = KolahalNotificationListener.connected?.let { l ->
            runCatching {
                l.getActiveNotifications(arrayOf(key))
            }.getOrNull()
        }
        val sbn = asked?.firstOrNull()
        if (asked != null && sbn == null) {
            NotificationStore.markRemoved(key)
            return false
        }
        val pi = sbn?.notification?.contentIntent ?: NotificationStore.intent(key) ?: return false
        val sent = send(context, pi)
        if (sent && sbn != null && sbn.notification.flags and Notification.FLAG_AUTO_CANCEL != 0) dismiss(
            key
        )
        return sent
    }

    /** How sending an answer ended ([reply]). */
    enum class Sent {
        /** The app has the text. Whether it reached anyone only the app knows. */
        HANDED,

        /** The notification isn't there any more, or it is another chat's now. */
        GONE,

        /** The app took its reply box back: the notification has none now, or Android says the action is canceled. */
        REFUSED,

        /** Kolahal can't see the notifications now, so it can't tell whether this one is there. */
        UNKNOWN,
    }

    /**
     * Hands [text] to the app of [target]'s notification, through the notification's own reply box, as the shade
     * does. The notification is asked for again first: it must still be there and still be this chat's, as an app
     * may show another chat under the same key. Only `reply` calls this, for a line the user pressed Enter on.
     */
    fun reply(context: Context, target: ReplyTarget, text: String): Sent {
        val now = KolahalNotificationListener.connected?.let { l ->
            runCatching { l.getActiveNotifications(arrayOf(target.key)) }.getOrNull()
        } ?: return Sent.UNKNOWN
        val sbn = now.firstOrNull { it?.key == target.key }
        if (sbn == null) {
            NotificationStore.markRemoved(target.key)
            return Sent.GONE
        }
        val box = NotifActions.of(sbn.notification)?.reply ?: return Sent.REFUSED
        if (box.name != target.name || box.group != target.group) return Sent.GONE
        return if (send(context, box.intent, box.answer(text))) Sent.HANDED else Sent.REFUSED
    }

    /**
     * Presses button [index] of notification [key], called [title]. False when it is gone, isn't that button now, or
     * was posted again since [postTime]: Delete would then delete a message that the line isn't about.
     */
    fun press(context: Context, key: String, index: Int, title: String, postTime: Long): Boolean {
        if (NotificationStore.find(key)?.postTime != postTime) return false
        val button = NotificationStore.actions(key)?.buttons?.getOrNull(index)?.takeIf { it.title == title } ?: return false
        return send(context, button.intent)
    }

    /**
     * Whether [dismiss] can do anything for a line about [key]: its notification still shows, Kolahal may see it, and
     * it is the one the line is [about].
     */
    fun canDismiss(key: String, about: (Notif) -> Boolean): Boolean =
        KolahalNotificationListener.connected != null && NotificationStore.find(key)?.let { !it.removed && about(it) } == true

    /** Removes the notification from the shade. False when the listener isn't connected. */
    fun dismiss(key: String): Boolean {
        val listener = KolahalNotificationListener.connected ?: return false
        return runCatching { listener.cancelNotification(key) }.isSuccess.also {
            if (it) NotificationStore.markRemoved(key)
        }
    }

    /**
     * Dismisses the notification [key] if it is still showing, its post time is one [about] accepts (the line
     * deleted is about it, not about an earlier post of the same key), and it can be dismissed ([clearable]):
     * deleting its line does this (`notifs.dismiss-on-delete`). One that is gone, newer, or ongoing (music, a
     * call) is left as it is, and nothing is said.
     */
    fun dismissIfClearable(key: String, about: (postTime: Long) -> Boolean) {
        val listener = KolahalNotificationListener.connected ?: return
        val sbn = runCatching { listener.getActiveNotifications(arrayOf(key)) }.getOrNull()
            ?.firstOrNull { it?.key == key } ?: return
        if (about(sbn.postTime) && clearable(sbn.notification.flags)) dismiss(key)
    }

    /** Whether a notification with these [flags] can be dismissed, as by the shade's Clear all: not an ongoing one. */
    fun clearable(flags: Int): Boolean =
        flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_NO_CLEAR) == 0

    /** Dismisses every clearable notification. */
    fun dismissAll(): Boolean {
        val listener = KolahalNotificationListener.connected ?: return false
        return runCatching { listener.cancelAllNotifications() }.isSuccess
    }

    /** Sends [pi], with [fill] put into its intent if the app allows that. False when it was canceled. */
    private fun send(context: Context, pi: PendingIntent, fill: Intent? = null): Boolean = runCatching {
        // On Android 14+, the target can start an activity only if we lend it our foreground privilege.
        val options = if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic().setPendingIntentBackgroundActivityStartMode(
                if (Build.VERSION.SDK_INT >= 36) ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE
                else @Suppress("DEPRECATION") ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            ).toBundle()
        } else null
        pi.send(context, 0, fill, null, null, null, options)
    }.isSuccess
}
