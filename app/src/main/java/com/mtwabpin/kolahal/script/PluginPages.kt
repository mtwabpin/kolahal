// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.data.takeWhole

/**
 * The script side of plugin pages ([HostApi.pageShow]): the `event` of a run that a page's button or
 * card starts, and the message a run that could open a page sends the main process when it ends.
 */
object PluginPages {
    /** `event.name` of a run that a tap on a plugin's page starts: a button, a card, a row, a menu's entry or Try again. */
    const val EVENT = "page"

    /** The extra of [ended]'s message: the id of the widget whose options the run had, "" for the first. */
    const val EXTRA_INSTANCE = "instance"

    /** The extra of [ended]'s message from a run that showed no page: what it wrote to the log ([said]). */
    const val EXTRA_SAID = "said"

    /** The extra of [ended]'s message: what the page that started the run knows it by ([ScriptWorker.KEY_PAGE_RUN]). None for a run started elsewhere. */
    const val EXTRA_RUN = "run"

    /** The extra of [ended]'s message: the id of the plugin that ran. */
    const val EXTRA_ID = "id"

    /** How [EXTRA_RUN] starts for a run whose page is only pictured (`plugin pictures`): no window shows it. */
    const val FOR_PICTURES = "pictures-"

    /** How many of a run's lines a page that it left without one shows ([said]). */
    const val SAID_LINES = 5

    /** How long each of those lines may be, in characters. */
    const val SAID_CHARS = 300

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
     * What a run that ended without a page wrote to the log, for the page that waited for it: the
     * first of its own [lines] ([RunLog.said]), then the first line of the [error] that ended it, if
     * one did. At most [SAID_LINES] of them, each cut to [SAID_CHARS]; the error always has its place.
     */
    fun said(lines: List<String>, error: String?): List<String> {
        val failed = error?.lineSequence()?.firstOrNull { it.isNotBlank() }
        return (lines.take(if (failed != null) SAID_LINES - 1 else SAID_LINES) + listOfNotNull(failed))
            .map { it.takeWhole(SAID_CHARS) }
    }

    /**
     * Tells the main process that [script]'s run with [args] ended, with the page it showed ([json])
     * or none, and then with what it wrote to the log ([said]). [widget] is the id of the widget the
     * run was for: its page's taps are for that widget too. [run]: what its page knows it by. [id]: the script's own. Sent within the app only. It never
     * throws: the run's own end is on its way out.
     */
    fun ended(
        context: Context,
        script: String,
        args: List<String>,
        json: String?,
        widget: String = "",
        said: List<String> = emptyList(),
        run: String? = null,
        id: Long? = null,
    ) {
        runCatching {
            context.sendBroadcast(
                Intent(HostApi.ACTION_PAGE).setPackage(context.packageName)
                    .putExtra(HostApi.EXTRA_SCRIPT, script)
                    .putExtra(HostApi.EXTRA_ARGS, args.joinToString(" "))
                    .putExtra(EXTRA_INSTANCE, widget)
                    .putExtra(EXTRA_RUN, run)
                    .apply { if (id != null) putExtra(EXTRA_ID, id) }
                    .apply { if (json != null) putExtra(HostApi.EXTRA_PAGE, json) }
                    .apply { if (json == null && said.isNotEmpty()) putStringArrayListExtra(EXTRA_SAID, ArrayList(said)) }
            )
        }
    }
}
