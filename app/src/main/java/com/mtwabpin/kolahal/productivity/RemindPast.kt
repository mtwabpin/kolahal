// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

/**
 * What `remind past …` asks for, read from the words after `remind`. Pure.
 * - `remind past` lists the reminders that went off ([List]); `remind past clear` clears them
 *   ([Clear]); `remind past rm <n> …` removes those ([Remove]), by their numbers in the list or `#id`.
 * - Any other words after `past` are a reminder's text, read as `remind` reads it ([ReminderPhrase]):
 *   `remind past due bills at 18:00`. A time first is a reminder too: `remind 10m past due bills`.
 */
sealed interface RemindPast {
    data object List : RemindPast
    data object Clear : RemindPast
    data class Remove(val refs: kotlin.collections.List<String>) : RemindPast

    companion object {
        /** A number in the list, or an id. */
        private val REF = Regex("#?\\d+")

        /** The subcommand [w] names, or null when they are a reminder. */
        fun of(w: kotlin.collections.List<String>): RemindPast? {
            if (w.firstOrNull()?.lowercase() != "past") return null
            val sub = w.getOrNull(1)?.lowercase()
            return when {
                w.size == 1 -> List
                w.size == 2 && sub == "clear" -> Clear
                sub in setOf("rm", "remove") && (w.size <= 3 || w.drop(2).all(REF::matches)) -> Remove(w.drop(2))
                else -> null
            }
        }

        /** What a tap on a past reminder's line puts in the prompt: it again, in 10 minutes. */
        fun again(p: PastReminder): String = "remind 10m ${p.text}"
    }
}
