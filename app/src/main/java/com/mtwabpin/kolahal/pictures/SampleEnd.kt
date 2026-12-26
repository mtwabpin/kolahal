// LAST_UPDATED: [2026-12-26 Sat 11:18]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.sync.Mutex

/**
 * The end of a sample run ([com.mtwabpin.kolahal.terminal.pictures.SampleRun]): the plugin goes, with its data, its widget and its
 * lines in the log. What there is to take away is in [Left], so it is found after a crash as well.
 */
internal object SampleEnd {
    /** One sample run at a time, and [clean] never during one. */
    val one = Mutex()

    /** At the start of home's process: takes away the plugin of a sample run that the process before didn't end. Not on the main thread. */
    fun clean(context: Context) {
        if (!Left.file(context).exists() || !one.tryLock()) return
        try {
            takeAway(context)
        } finally {
            one.unlock()
        }
    }

    /**
     * Takes away the plugin of the last sample run, if any is left, and all it left behind. Does what it can: what fails is tried
     * again at the next start. Only with [one] held.
     * - A plugin of that name that isn't the run's ([Left.isIts]) is somebody's own. It stays, and so does all that goes by its name:
     *   its widgets, what they show and its lines in the log.
     */
    fun takeAway(context: Context) {
        val left = Left.read(context) ?: return
        val scripts = ScriptRepository.get(context)
        val done = runCatching {
            scripts.byName(left.name)?.takeIf { left.isIts(it.id, it.code) }?.let { scripts.delete(it.id) }
            if (scripts.byName(left.name) != null) return@runCatching
            scripts.setWidgetPlaced(left.name, left.placed)
            WidgetStates.forgetScript(context, left.name)
            val logs = LogRepository.get(context)
            logs.recent(MOST_LINES, afterId = left.log)
                .filter { it.source == left.name || it.ctx.values[LogContext.SCRIPT] == left.name }
                .forEach { logs.delete(it.id) }
        }.isSuccess
        if (done) Left.file(context).delete()
    }

    private const val MOST_LINES = 5_000
}
