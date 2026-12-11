// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.content.Intent

/**
 * The script side of plugin pages ([HostApi.pageShow]): the `event` of a run that a page's button or
 * card starts, and the message a run that could open a page sends the main process when it ends.
 */
object PluginPages {
    /** `event.name` of a run that a tap on a plugin's page starts: a button, a card, a row or a menu action. */
    const val EVENT = "page"

    /** The extra of [ended]'s message: the id of the widget whose options the run had, "" for the first. */
    const val EXTRA_INSTANCE = "instance"

    /**
     * The `event` of a run that a tap on the page starts. [label] is the tapped thing's, when it has one.
     * [widget] is the id of the widget whose tap opened the page ([com.mtwabpin.kolahal.widgets.WidgetRef.id]):
     * a further widget's is in the event ([ScriptScheduler.INSTANCE]), so the run has that widget's
     * options and fills it, as a tap on that widget's card does. The first widget's, and a page that
     * `gui` opened, have none.
     */
    fun event(label: String?, widget: String = ""): Map<String, Any?> = buildMap {
        put("name", EVENT)
        if (label != null) put("label", label)
        if (widget.isNotEmpty()) put(ScriptScheduler.INSTANCE, widget)
    }

    /**
     * Tells the main process that [script]'s run with [args] ended, with the page it showed ([json])
     * or none. [widget] is the id of the widget the run was for: its page's taps are for that widget
     * too. Sent within the app only. It never throws: the run's own end is on its way out.
     */
    fun ended(context: Context, script: String, args: List<String>, json: String?, widget: String = "") {
        runCatching {
            context.sendBroadcast(
                Intent(HostApi.ACTION_PAGE).setPackage(context.packageName)
                    .putExtra(HostApi.EXTRA_SCRIPT, script)
                    .putExtra(HostApi.EXTRA_ARGS, args.joinToString(" "))
                    .putExtra(EXTRA_INSTANCE, widget)
                    .apply { if (json != null) putExtra(HostApi.EXTRA_PAGE, json) }
            )
        }
    }
}
