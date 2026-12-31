// REVIEWED: no
package com.mtwabpin.kolahal.web

/**
 * What the pages of web cards ask of home, done one after another in the order it came, and what has to wait for it: a run
 * that a page asks for, and that of Back, find what was saved before them. Pure, so JVM tests cover it.
 *
 * [execute] runs something on the one thread for the work, [main] on the main thread, and [later] there after so many
 * milliseconds. Main thread only.
 */
internal class WebOrder(
    private val execute: (() -> Unit) -> Unit,
    private val main: (() -> Unit) -> Unit,
    private val later: (Long, () -> Unit) -> Unit,
) {
    /** How much of each plugin's isn't done yet. */
    private val left = HashMap<String, Int>()

    /** Does [work] for a page of [plugin]'s after all that came before, and then [then] with what it gave. [work] never throws. */
    fun <T> work(plugin: String, work: () -> T, then: (T) -> Unit) {
        left[plugin] = (left[plugin] ?: 0) + 1
        execute {
            val got = work()
            main {
                val more = left.getValue(plugin) - 1
                if (more == 0) left -= plugin else left[plugin] = more
                then(got)
            }
        }
    }

    /** Runs [block] once all that [plugin]'s pages asked for before is done: at once when it is. With [most], after so many milliseconds at the latest. */
    fun after(plugin: String, most: Long? = null, block: () -> Unit) {
        if (plugin !in left) return block()
        var ran = false
        val once = {
            if (!ran) {
                ran = true
                block()
            }
        }
        work(plugin, {}) { once() }
        if (most != null) later(most, once)
    }
}
