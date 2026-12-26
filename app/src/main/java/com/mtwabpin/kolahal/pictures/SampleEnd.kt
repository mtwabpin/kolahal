// LAST_UPDATED: [2026-12-26 Sat 10:55]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.productivity.TodoStore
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
     */
    fun takeAway(context: Context) {
        val left = Left.read(context) ?: return
        val scripts = ScriptRepository.get(context)
        val done = runCatching {
            val script = scripts.byName(left.name)
            // Another one of that name isn't ours: the run stopped before its own was there.
            if (script != null && (left.id == null || left.id == script.id)) scripts.delete(script.id)
            scripts.setWidgetPlaced(left.name, left.placed)
            WidgetStates.forgetScript(context, left.name)
            if (left.todos.isNotEmpty()) {
                val todos = TodoStore.get(context)
                todos.all().forEach { todo -> left.todos[todo.id]?.takeIf { it != todo.done }?.let { was -> todos.setDone(todo.id, was) } }
            }
            val logs = LogRepository.get(context)
            logs.recent(MOST_LINES, afterId = left.log)
                .filter { it.source == left.name || it.ctx.values[LogContext.SCRIPT] == left.name }
                .forEach { logs.delete(it.id) }
        }.isSuccess
        if (done) Left.file(context).delete()
    }

    private const val MOST_LINES = 5_000
}
