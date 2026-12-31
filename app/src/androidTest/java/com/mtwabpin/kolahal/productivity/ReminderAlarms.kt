// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.shell

/** An alarm's first line in `dumpsys alarm` has its time in milliseconds: `Alarm{1a2b3c type 0 origWhen 1767225600000 …`, `when` before Android 12. */
private val ALARM = Regex("Alarm\\{\\w+ type \\d+ (?:origWhen|when) (\\d+)")

/**
 * The times the reminders' alarms that wait are set for, in milliseconds. dumpsys says an alarm's time on its first
 * line, and the receiver on the `tag=` line below it. It also lists alarms gone, in its histories further down.
 */
private fun reminderAlarmTimes(context: Context): List<Long> {
    val times = mutableListOf<Long>()
    var at = 0L
    val waiting = shell("dumpsys alarm").substringBefore("Allow while idle history").substringBefore("Removal history")
    for (line in waiting.lines().map(String::trim)) {
        ALARM.find(line)?.let { at = it.groupValues[1].toLong() }
        if (line.startsWith("tag=") && "${context.packageName}/" in line && line.endsWith(".ReminderReceiver")) times += at
    }
    return times
}

/**
 * Whether reminder [id] has its alarm, set for [at]: the time it is stored with, unless the test says another.
 * - The PendingIntent that [ReminderScheduler.schedule] sets the alarm with exists. [ReminderScheduler.cancel] cancels
 *   the PendingIntent too, so a canceled reminder has none, and one never set has none.
 * - An alarm that waits is for that time. The PendingIntent alone doesn't say so: it outlives an alarm that went off,
 *   and it is the same one after an edit or a snooze.
 *
 * A reminder that isn't stored has no time: the PendingIntent alone answers then.
 */
fun reminderAlarmSet(context: Context, id: Long, at: Long? = ReminderStore.get(context).byId(id)?.at): Boolean {
    PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, id)
            .setPackage(context.packageName),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) ?: return false
    return at == null || at in reminderAlarmTimes(context)
}
