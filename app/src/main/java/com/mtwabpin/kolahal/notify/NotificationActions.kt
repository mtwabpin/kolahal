// LAST_UPDATED: [2026-12-23 Wed 02:31]
// REVIEWED: no
package com.mtwabpin.kolahal.notify

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginTaps
import com.mtwabpin.kolahal.script.ScriptScheduler

/**
 * The buttons on a plugin's notification (`notify`'s `ctx.actions`).
 * - One with args runs the plugin with them ([NotificationActionReceiver]).
 * - One with a url opens it. Android leaves the notification then, as it only takes one away for a tap
 *   on the notification itself, and a receiver may not open another app.
 */
internal object NotificationActions {
    /** The run's `event.name`. */
    const val EVENT = "notification-action"

    /** One button: [url], a checked web link, or else [args]. */
    data class Button(val label: String, val args: String?, val url: String?)

    /** Whose buttons they are: the plugin's id and name. */
    class Plugin(val id: Long, val name: String)

    const val ACTION = "com.mtwabpin.kolahal.NOTIFICATION_ACTION"
    const val EXTRA_ID = "id"
    const val EXTRA_NAME = "name"
    const val EXTRA_NOTIFICATION = "notification"
    const val EXTRA_LABEL = "label"
    const val EXTRA_ARGS = "args"

    /** Adds [buttons] of [plugin]'s notification [notification] to [to]. */
    fun add(context: Context, to: NotificationCompat.Builder, plugin: Plugin, notification: Int, buttons: List<Button>) =
        buttons.forEachIndexed { i, b ->
            // The intent's action tells the buttons apart too: two equal request codes alone would share one intent.
            val key = "${plugin.id}/$notification/$i"
            val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            val tap = if (b.url != null) PendingIntent.getActivity(
                context, key.hashCode(),
                Intent(Intent.ACTION_VIEW, b.url.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags,
            ) else PendingIntent.getBroadcast(
                context, key.hashCode(),
                Intent(context, NotificationActionReceiver::class.java)
                    .setAction("$ACTION/$key")
                    .putExtra(EXTRA_ID, plugin.id)
                    .putExtra(EXTRA_NAME, plugin.name)
                    .putExtra(EXTRA_NOTIFICATION, notification)
                    .putExtra(EXTRA_LABEL, b.label)
                    .putExtra(EXTRA_ARGS, b.args.orEmpty()),
                flags,
            )
            to.addAction(0, b.label, tap)
        }
}

/**
 * A tap on a button of a plugin's notification: takes the notification away and runs the plugin with
 * the button's args, in the background. Only a plugin that is still there and on runs; for another
 * the log and a short notice say why not. The id and the name must both match, as a deleted plugin's id can go
 * to the next one. Not exported: only Kolahal's own notifications send here.
 */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action?.startsWith(NotificationActions.ACTION) != true) return
        val name = intent.getStringExtra(NotificationActions.EXTRA_NAME) ?: return
        val id = intent.getLongExtra(NotificationActions.EXTRA_ID, -1)
        val label = intent.getStringExtra(NotificationActions.EXTRA_LABEL).orEmpty()
        val args = intent.getStringExtra(NotificationActions.EXTRA_ARGS).orEmpty()
        runCatching {
            NotificationManagerCompat.from(context).cancel(name, intent.getIntExtra(NotificationActions.EXTRA_NOTIFICATION, 0))
        }
        val app = context.applicationContext
        val result = goAsync()
        Thread {
            try {
                val refused = { why: String -> notice(app, why) }
                val script = PluginTaps.startable(ScriptRepository.get(app), LogRepository.get(app), name, refused)
                if (script != null) {
                    if (script.id != id) refused("$name isn't the plugin that sent this")
                    else ScriptScheduler.runIfOn(
                        app, script, CommandParsing.tokenize(args),
                        mapOf("name" to NotificationActions.EVENT, "label" to label),
                    )
                }
            } catch (e: Exception) {
                // On this bare thread it would end home's process.
                Quietly.report(app, "A notification's button", e)
            } finally {
                result.finish()
            }
        }.start()
    }

    private fun notice(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
    }
}
