// LAST_UPDATED: [2026-12-12 Sat 00:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository

/**
 * The plugin that a tap runs: a widget's ([WidgetActions.tap]), a plugin page's ([PluginPageRuns]) or
 * a log line's button's. Each looks it up the same way, and says the same when it can't run.
 */
internal object PluginTaps {
    /**
     * The plugin [name] when it is there and on. Otherwise the log says why, with the command that
     * helps as what Copy gives, and it returns null. Reads the database: not on the main thread.
     */
    fun startable(scripts: ScriptRepository, logs: LogRepository, name: String): Script? {
        val s = scripts.byName(name)
        when {
            s == null -> logs.add(
                LogKind.ERROR,
                "No plugin named '$name'\n'plugin ls' lists them",
                ctx = LogContext.of(LogContext.COPY to "plugin ls"),
            )

            !s.enabled -> logs.add(
                LogKind.INFO,
                "$name is off\n'plugin on $name' turns it on",
                ctx = LogContext.of(LogContext.COMMAND to "plugin on $name", LogContext.COPY to "plugin on $name"),
            )

            else -> return s
        }
        return null
    }
}
