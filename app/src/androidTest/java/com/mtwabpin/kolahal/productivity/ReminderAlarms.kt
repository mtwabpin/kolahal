// LAST_UPDATED: [2026-12-21 Mon 14:01]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import android.app.PendingIntent
import android.content.Context
import android.content.Intent

/**
 * Whether reminder [id] has its alarm set: the PendingIntent [ReminderScheduler.schedule] sets it
 * with exists. [ReminderScheduler.cancel] cancels the PendingIntent too, so a canceled reminder has
 * none, and one never set has none.
 */
fun reminderAlarmSet(context: Context, id: Long): Boolean =
    PendingIntent.getBroadcast(
        context,
        id.toInt(),
        Intent(context, ReminderReceiver::class.java).putExtra(ReminderScheduler.EXTRA_ID, id)
            .setPackage(context.packageName),
        PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
    ) != null
