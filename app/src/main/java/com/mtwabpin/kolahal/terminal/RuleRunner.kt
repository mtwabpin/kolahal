// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleHost
import com.mtwabpin.kolahal.rules.RuleLimits
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.terminal.commands.CommandProcessor
import com.mtwabpin.kolahal.terminal.commands.reason
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs the rules of `when` ([RuleHost]). Named in `resources/META-INF/services`, so a new name or package goes there too.
 *
 * - While a window of Kolahal is there, a rule runs on the command queue of the one [TerminalViewModel]
 *   ([SharedTerminal]), so it never runs in the middle of a command of yours, and what it opens opens as if you had typed it.
 * - Without one (Android started the process for a notification or a reminder) there is no view model, and none is made:
 *   it belongs to the windows and starts much that only they need. A [CommandProcessor] of its own runs the rule then, on a
 *   queue of its own, with [NoWindowUi] for what needs a window. An app opens in both ways, as Android lets the home app do that.
 */
class RuleRunner : RuleHost {
    override suspend fun run(context: Context, rule: Rule, happened: String?, busy: (Boolean, Set<String>) -> Unit) {
        val app = context.applicationContext
        var begun = false
        val model = withContext(Dispatchers.Main) { SharedTerminal.current }
        model?.forRule {
            begun = true
            run(app, it, rule, happened, busy)
        }?.join()
        // No window, or the last one went before the rule's turn came.
        if (!begun) withContext(queue) { run(app, processor(app), rule, happened, busy) }
    }

    private fun run(context: Context, processor: CommandProcessor, rule: Rule, happened: String?, busy: (Boolean, Set<String>) -> Unit) {
        val rules = RuleStore.get(context)
        // It may have waited for its turn: turned off, changed or deleted meanwhile, it doesn't run.
        if (happened != null && rules.byId(rule.id)?.let { it.enabled && it.copy(ranAt = rule.ranAt) == rule } != true) return
        val logs = LogRepository.get(context)
        runCatching {
            // Asked again each time: an alias in it may stand for something else since the rule was made.
            val refused = RuleLimits.refused(rule.run, AppPrefs.get(context).aliases(), reserved = TtyCommands.reserved(Config.get(context)))
            if (refused != null) {
                rules.setEnabled(rule.id, false)
                // Not the command: it may be one that is never logged, such as a plugin's secret.
                logs.add(LogKind.ERROR, "Rule turned off: when ${rule.on.kind.words}\n$refused", ctx = LogContext.of(LogContext.APART to "1"))
                return
            }
            rules.ran(rule.id, System.currentTimeMillis())
            processor.runRule(rule.run, happened ?: BY_HAND, busy)
        }.onFailure { logs.add(LogKind.ERROR, "Error: ${it.reason()}") }
    }

    private companion object {
        /** The log's line for a rule you run yourself. */
        const val BY_HAND = "Rule run now"

        /** The queue without a window: one rule at a time. */
        val queue = Dispatchers.IO.limitedParallelism(1)

        @Volatile
        private var alone: CommandProcessor? = null

        /** On [queue] only. */
        fun processor(context: Context): CommandProcessor =
            alone ?: CommandProcessor(context, NoWindowUi(context)).also { alone = it }
    }
}
