// LAST_UPDATED: [2026-12-25 Fri 00:29]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * What a run writes with `status` or `shader.give`. Each write makes home draw again, so a run makes [max]
 * of them, and a loop stops there. What it wrote last still counts: past [max], the last write under each
 * key waits, and goes out when the run ends ([end]). So a progress bar of a hundred steps ends on its
 * last step, or is gone when the plugin took it away.
 */
internal class RunWrites(private val max: Int) {
    private var count = 0
    private val waiting = LinkedHashMap<String, () -> Boolean>()

    /** Writes with [write], now or at the end. It returns whether it changed anything: only a change counts. */
    @Synchronized
    fun write(key: String, write: () -> Boolean) {
        if (count >= max) waiting[key] = write
        else if (write()) count++
    }

    /** The run ended: what waited is written. */
    @Synchronized
    fun end() {
        val last = waiting.values.toList()
        waiting.clear()
        last.forEach { it() }
    }
}
