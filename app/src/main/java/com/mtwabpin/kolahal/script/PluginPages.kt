// LAST_UPDATED: [2026-12-11 Fri 18:04]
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

    /** The `event` of a run that a tap on the page starts. [label] is the tapped thing's, when it has one. */
    fun event(label: String?): Map<String, Any?> = buildMap {
        put("name", EVENT)
        if (label != null) put("label", label)
    }

    /**
     * Tells the main process that [script]'s run with [args] ended, with the page it showed ([json])
     * or none. Sent within the app only. It never throws: the run's own end is on its way out.
     */
    fun ended(context: Context, script: String, args: List<String>, json: String?) {
        runCatching {
            context.sendBroadcast(
                Intent(HostApi.ACTION_PAGE).setPackage(context.packageName)
                    .putExtra(HostApi.EXTRA_SCRIPT, script)
                    .putExtra(HostApi.EXTRA_ARGS, args.joinToString(" "))
                    .apply { if (json != null) putExtra(HostApi.EXTRA_PAGE, json) }
            )
        }
    }
}
