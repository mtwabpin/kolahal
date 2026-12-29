// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.TriggerDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * What the Rules window (`gui when`) does to the rules. [RulesViewModel] holds one.
 * - Writes run one at a time on their own thread, in the order they were asked for. The page follows [RuleStore.rules].
 * - Delete says so, with Undo, which puts the rule back in its place. Adding, saving and the switch say nothing when all
 *   went well: the page shows it.
 */
class RuleActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the page needs from the view model. */
    fun interface Host {
        /** Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log with [ctx]. */
        fun notice(text: String, undo: (() -> Unit)?, ctx: LogContext)
    }

    private val app = context.applicationContext
    private val store = RuleStore.get(app)
    private val config = Config.get(app)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    private fun say(text: String, ctx: LogContext = LogContext.EMPTY, undo: (() -> Unit)? = null) = host.notice(text, undo, ctx)

    /** Runs [block]. When it fails, the page says [what] and why. */
    private fun write(what: String = RuleWords.NOT_SAVED, block: () -> Unit) {
        scope.launch(writes) { Saving.orSay(what, { say(it) }, block) }
    }

    /** What the sheet's button does: adds [rule], or puts it in place of the one it was opened on. */
    fun save(rule: Rule) = write {
        if (rule.id == 0L) {
            if (store.add(rule) == null) say(RuleWords.FULL)
        } else {
            // Its switch stays as it is, also when it was turned while the sheet was open.
            val now = store.byId(rule.id)
            if (now == null || !store.replace(rule.copy(enabled = now.enabled))) say(RuleWords.GONE)
        }
    }

    fun turn(rule: Rule, on: Boolean) = write {
        if (!store.setEnabled(rule.id, on)) say(RuleWords.GONE)
    }

    /** Deletes [rule], as `when rm` does, with Undo. */
    fun delete(rule: Rule) = write(RuleWords.NOT_DELETED) {
        val gone = store.delete(rule.id) ?: return@write
        say(RuleWords.deleted(gone.rule, config[Keys.CLOCK_24H]), RuleWords.context(gone.rule)) { write { store.putBack(gone) } }
    }

    /** Runs its command, whatever its hours and also when it is off. What it does is in the log. */
    fun runNow(rule: Rule) = TriggerDispatcher.get(app).runNow(rule)
}
