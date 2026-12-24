// LAST_UPDATED: [2026-12-24 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.UserManager
import androidx.core.net.toUri
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.script.Net

/**
 * What a tap on a reminder opens, for one made from a line of the log ([Reminder.opens]): the line's web link, or its
 * app. It is kept as a line's context is, with those keys alone, so the line a reminder logs opens it as any line does.
 * Not the notification it came from: that one may be another message by then. A line with other people's words
 * ([LogContext.ofPeople]) leaves its mark too, whether a tap opens anything or not: the lines that repeat the
 * reminder's text stay out of backups as that line does ([mark]).
 */
object ReminderTarget {
    private val APP = setOf(LogContext.PKG, LogContext.CLS, LogContext.USER)

    /** What a reminder of a line from [source] with [ctx] keeps, or null when a tap on it opens neither a web page nor an app and it is nobody's words. */
    fun of(ctx: LogContext, source: String? = null): LogContext? {
        val url = ctx.url?.let(Net::webUrl)
        val target = when {
            url != null -> mapOf(LogContext.URL to url)
            ctx.pkg != null -> ctx.values.filterKeys { it in APP }
            else -> emptyMap()
        }
        return LogContext(if (ctx.ofPeople(source)) target + PERSONAL else target).takeUnless { it.isEmpty }
    }

    /** Whether a tap opens something of [target]'s own: one may hold only the mark of somebody's words. */
    fun opens(target: LogContext?): Boolean = target?.url != null || target?.pkg != null

    /** Whether the reminder with [target] is of somebody's words. */
    fun ofPeople(target: LogContext?): Boolean = target != null && LogContext.PERSONAL in target.values

    /** What a line that repeats the text of a reminder with [target] has in its context for that, else nothing. */
    fun mark(target: LogContext?): Map<String, String> = if (ofPeople(target)) PERSONAL else emptyMap()

    private val PERSONAL = mapOf(LogContext.PERSONAL to "1")

    /** A target as it is stored ([LogContext.toJson]), or null. Anything else in it is dropped: a backup may be edited. */
    fun read(json: String?): LogContext? = json?.let { of(LogContext.fromJson(it)) }

    /**
     * What a tap on the reminder's notification starts for [target], or null for home. An app in another profile is
     * null too: an intent can't start it. Home has the reminder's line then, which opens it.
     */
    fun intent(context: Context, target: LogContext?): Intent? {
        if (target == null) return null
        target.url?.let { return Intent(Intent.ACTION_VIEW, it.toUri()) }
        val here = context.getSystemService(UserManager::class.java).getSerialNumberForUser(Process.myUserHandle())
        if (target.userSerial != null && target.userSerial != here) return null
        return target.pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
    }
}
