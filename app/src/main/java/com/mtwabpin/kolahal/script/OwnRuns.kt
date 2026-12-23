// LAST_UPDATED: [2026-12-23 Wed 23:30]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import java.time.LocalDate

/**
 * The errors of the runs Kolahal starts by itself: a timer's (`@every`), a daily time's (`@at`), a
 * planned one's (`schedule`) and an event's (`@on`). A site that is down would else write the same
 * red line every hour. So an error that is the same as that of the last run of its [kind] is not
 * logged again until such a run works. The Plugins tab has the last run's error either way.
 */
internal object OwnRuns {
    private const val AT = "at"

    /**
     * What started a run with this `event.name`: "every", "at", "schedule" or the event's name. Each
     * is a kind of its own, as a plugin may do other things for each: an unlock that works says
     * nothing about the timer. Null for any other run, whose error is always logged.
     */
    fun kind(on: String?): String? =
        on?.takeIf { it == ScriptScheduler.EVERY || it == AT || it == PlannedRuns.USES || it in ScriptMeta.EVENTS }

    /**
     * Where the last error of the script's runs of [kind] is, in the store of [ScriptRun.errorKey]:
     * `refresh-error:12#@every`. No widget's id has an "@", and it goes with the script as theirs do.
     */
    fun errorKey(scriptId: Long, kind: String): String = ScriptRun.errorKey(scriptId, "") + "#@" + kind

    /**
     * What stands before the kept error. The same error under another stamp is logged again:
     * - after the code changed ([changedAt]), so a fix that did not help says so.
     * - for a daily time and a planned run, on another day ([today]). Such a run is one you count on
     *   at its time, and days may lie between two of them.
     */
    fun stamp(kind: String, changedAt: Long?, today: LocalDate): String {
        val day = if (kind == AT || kind == PlannedRuns.USES) " $today" else ""
        return "${changedAt ?: 0}$day\n"
    }
}
