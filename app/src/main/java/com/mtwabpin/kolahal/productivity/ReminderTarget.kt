// LAST_UPDATED: [2026-12-24 Thu 11:49]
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
 * Not the notification it came from: that one may be another message by then.
 */
object ReminderTarget {
    private val APP = setOf(LogContext.PKG, LogContext.CLS, LogContext.USER)

    /** The target of a line with [ctx], or null when a tap on it opens neither a web page nor an app. */
    fun of(ctx: LogContext): LogContext? {
        ctx.url?.let(Net::webUrl)?.let { return LogContext.of(LogContext.URL to it) }
        return if (ctx.pkg == null) null else LogContext(ctx.values.filterKeys { it in APP })
    }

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
