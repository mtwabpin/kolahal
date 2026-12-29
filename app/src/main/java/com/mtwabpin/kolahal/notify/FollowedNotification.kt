// REVIEWED: no
package com.mtwabpin.kolahal.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.StatusLine
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.script.FollowRules
import com.mtwabpin.kolahal.script.LineFollower
import kotlin.math.roundToInt

/**
 * The notification of `follow`: a plugin's status line outside Kolahal ([LineFollower] decides what and when).
 *
 * It asks to be one of Android 16's Live Updates (`setRequestPromotedOngoing`): a chip in the status bar, and a place on the lock screen
 * and on the always-on display, as far as the phone's maker shows them. For that Android wants a title, `setOngoing`, the plain, big text
 * or progress style, no views of our own and no `setColorized`. On older versions it is an ordinary notification that stays.
 *
 * On a lock screen that hides private notifications only the plugin's name shows ([publicOne]). Live Updates keep to that too.
 */
internal object FollowedNotification {
    /** Shared by all that are followed, one after the other: there is one at a time. */
    const val ID = 1

    /** The bar's length: Android takes whole numbers. */
    private const val BAR = 100

    fun canPost(context: Context): Boolean = Notifier.canPost(context, Notifier.CHANNEL_FOLLOWED)

    /**
     * Whether you can turn Live Updates on for Kolahal, and they are off. The first Android 16 says that they are off too, but it
     * shows none and has no page to turn them on ([liveUpdatesPage]).
     */
    fun liveUpdatesOff(context: Context): Boolean =
        liveUpdatesPage(context) != null && !NotificationManagerCompat.from(context).canPostPromotedNotifications()

    /** Android's page that turns Live Updates on or off for Kolahal, or null on a phone that has none. */
    fun liveUpdatesPage(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .takeIf { it.resolveActivity(context.packageManager) != null }
    }

    /** Shows [line] of the plugin [name], in place of the line shown before. Nothing sounds or pops up. */
    fun post(context: Context, name: String, line: StatusLine) {
        if (!canPost(context)) return
        runCatching {
            @Suppress("MissingPermission")
            NotificationManagerCompat.from(context).notify(Notifier.CHANNEL_FOLLOWED, ID, build(context, name, line))
        }
    }

    /** Takes it away. Android doesn't send [FollowedReceiver.DISMISSED] for this. */
    fun cancel(context: Context) {
        NotificationManagerCompat.from(context).cancel(Notifier.CHANNEL_FOLLOWED, ID)
    }

    private fun build(context: Context, name: String, line: StatusLine) = base(context, name).apply {
        val (title, text) = FollowRules.parts(line.text)
        setContentTitle(title)
        text?.let { setContentText(it) }
        setSubText(name)
        setCategory(if (line.progress != null) NotificationCompat.CATEGORY_PROGRESS else NotificationCompat.CATEGORY_STATUS)
        // Without this the chip shows the icon alone.
        FollowRules.chip(line.text)?.let { setShortCriticalText(it) }
        line.progress?.let { setStyle(bar(it, line.color)) }
        setPublicVersion(publicOne(context, name))
        setContentIntent(
            PendingIntent.getActivity(
                context, Notifier.CHANNEL_FOLLOWED.hashCode(),
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        )
        addAction(0, "Refresh", button(context, FollowedReceiver.REFRESH))
        addAction(0, "Stop following", button(context, FollowedReceiver.STOP))
        setDeleteIntent(button(context, FollowedReceiver.DISMISSED))
        setOngoing(true)
        setRequestPromotedOngoing(true)
    }.build()

    /** What a lock screen shows that hides private notifications. */
    private fun publicOne(context: Context, name: String) = base(context, name).setContentTitle(name).build()

    private fun base(context: Context, name: String) = NotificationCompat.Builder(context, Notifier.CHANNEL_FOLLOWED)
        .setSmallIcon(R.drawable.ic_stat_terminal)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOnlyAlertOnce(true)
        // The time would take the chip's place when there is no text for it.
        .setShowWhen(false)

    /** The bar at [progress], in the line's [color]. Before Android 16 it is a plain bar. */
    private fun bar(progress: Float, color: ColorRole?) = NotificationCompat.ProgressStyle()
        .setProgressSegments(
            listOf(NotificationCompat.ProgressStyle.Segment(BAR).apply { colorOf(color)?.let { setColor(it) } })
        )
        .setProgress((progress * BAR).roundToInt())

    /**
     * The color of a status line's role. The theme's colors are for its own background, not for Android's, which is light or dark
     * by itself: these are read on both. Null for the accent and the text: Android's own color.
     */
    private fun colorOf(role: ColorRole?): Int? = when (role) {
        null, ColorRole.ACCENT, ColorRole.TEXT -> null
        ColorRole.LINK, ColorRole.INFO -> 0xFF3B82C4.toInt()
        ColorRole.MUTED -> 0xFF8A8A8A.toInt()
        ColorRole.GOOD -> 0xFF3D9A50.toInt()
        ColorRole.WARN -> 0xFFC98A1B.toInt()
        ColorRole.BAD -> 0xFFD0483E.toInt()
    }

    private fun button(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, action.hashCode(), Intent(context, FollowedReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

/**
 * The buttons of the followed line's notification, and its end when you swipe it away. All of them are quiet: the notification
 * is what you look at. Not exported: only Kolahal's own notification sends here.
 */
class FollowedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val action = intent.action
        val result = goAsync()
        Thread {
            try {
                when (action) {
                    REFRESH -> LineFollower.get(app).refreshNow()
                    STOP, DISMISSED -> LineFollower.get(app).stop()
                }
            } catch (e: Exception) {
                // On this bare thread it would end home's process.
                Quietly.report(app, "A followed line's button", e)
            } finally {
                result.finish()
            }
        }.start()
    }

    companion object {
        const val REFRESH = "com.mtwabpin.kolahal.FOLLOW_REFRESH"
        const val STOP = "com.mtwabpin.kolahal.FOLLOW_STOP"
        const val DISMISSED = "com.mtwabpin.kolahal.FOLLOW_DISMISSED"
    }
}
