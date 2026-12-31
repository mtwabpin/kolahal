// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository

/**
 * The plugin that a tap runs: a widget's ([com.mtwabpin.kolahal.terminal.WidgetActions.tap]), a plugin page's ([com.mtwabpin.kolahal.terminal.PluginPageRuns]) or
 * a log line's button's. Each looks it up the same way, and says the same when it can't run.
 */
internal object PluginTaps {
    /**
     * The plugin [name] when it is there, on, and set up ([PluginSetups]). Otherwise the log says why, with the command that
     * helps as what Copy gives, [refused] gets the line's first line (a plugin's page shows it), and
     * it returns null. Reads the database: not on the main thread.
     */
    fun startable(scripts: ScriptRepository, logs: LogRepository, name: String, refused: (String) -> Unit = {}): Script? {
        val s = scripts.byName(name)
        val (kind, text, ctx) = when {
            s == null -> Triple(LogKind.ERROR, "No plugin named '$name'\n'plugin ls' lists them", LogContext.of(LogContext.COPY to "plugin ls"))
            !s.enabled -> Triple(
                LogKind.INFO,
                "$name is off\n'plugin on $name' turns it on",
                LogContext.of(LogContext.COMMAND to "plugin on $name", LogContext.COPY to "plugin on $name"),
            )

            scripts.notSetUp(s) -> PluginSetups.line(s).let { (line, context) -> Triple(LogKind.INFO, line, context) }
            else -> return s
        }
        logs.add(kind, text, ctx = ctx)
        refused(text.substringBefore('\n'))
        return null
    }
}
