// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.script.ScriptScheduler

/**
 * Marks the thread that runs a rule's command. The command counts as one that a script sent ([ScriptScheduler.sentByScript]):
 * the plugins it starts can't send commands, and `log only` stays as it is.
 */
object RuleRun {
    private val now = ThreadLocal<Boolean>()

    fun <T> during(block: () -> T): T {
        val before = now.get()
        now.set(true)
        try {
            return ScriptScheduler.sentByScript(block)
        } finally {
            now.set(before)
        }
    }

    /** Whether this thread is running a rule's command. */
    val running: Boolean get() = now.get() == true
}
