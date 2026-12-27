// LAST_UPDATED: [2026-12-27 Sun 14:17]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.Immutable
import com.mtwabpin.kolahal.apps.AppEntry

/**
 * The ghost text (`prompt.ghost`): the rest of the best match, dimmed after what is typed in the prompt, as in
 * the fish shell. A swipe right on the prompt takes it ([PromptActions.takeGhost]).
 * - [typed]: the prompt's text it was made for. For any other text it says nothing.
 * - [rest]: what shows after it.
 * - [line]: the whole line, or an app's name.
 * - [runs]: the swipe runs [line]. Otherwise it only puts [fill] in the prompt, and Enter runs it.
 * - [app]: the app the swipe opens, instead of a line to run.
 */
@Immutable
data class Ghost(
    val typed: String,
    val rest: String,
    val line: String,
    val runs: Boolean,
    val app: AppEntry? = null,
    val fill: String = line,
) {
    companion object {
        /**
         * The ghost text for [text], or null when nothing continues it. Pure, so the rules are tested on the JVM (GhostTest).
         * - First the newest line of [history] that starts with [text]. A mistyped one is left out ([knows]: its first word
         *   is a command, an alias or a plugin's, or it names an app), and so is one that named an item by its number,
         *   which may be another item by now ([Completer.staleNumbered]).
         * - Then the first of the suggestions ([rows]) that continues it: a line, or an app by its name. None once [text] is a
         *   whole command, which Enter runs.
         * - [waits]: what the line does is hard to undo or may cost something, so it is only filled in.
         * - [unfinished]: a suggested line that still needs something typed. An earlier line ran as it is.
         */
        fun of(
            text: String,
            history: List<String>,
            knows: (String) -> Boolean,
            rows: () -> List<Suggestion>,
            waits: (String) -> Boolean,
            unfinished: (String) -> Boolean,
        ): Ghost? {
            val typed = text.trimStart()
            // `=` shows its answer above the prompt, and `/` searches the log.
            if (typed.isBlank() || typed[0] == '=' || typed[0] == '/') return null
            history.firstOrNull { it.continues(typed) && !Completer.staleNumbered(it) && knows(it) }
                ?.let { return Ghost(text, it.substring(typed.length), it, runs = !waits(it)) }
            val offered = rows()
            val first = offered.firstOrNull()
            if (first is Suggestion.Completion && first.enter && first.replacement.trim().equals(typed.trim(), ignoreCase = true)) return null
            return offered.firstNotNullOfOrNull { row ->
                when (row) {
                    is Suggestion.App -> listOf(row.app.label, row.line).firstOrNull { it.continues(typed) }
                        ?.let { Ghost(text, it.substring(typed.length), it, runs = true, app = row.app) }

                    is Suggestion.Completion -> row.replacement.trimEnd().takeIf { row.big == null && it.continues(typed) }
                        ?.let { Ghost(text, it.substring(typed.length), it, runs = !waits(it) && !unfinished(it), fill = row.replacement) }
                }
            }
        }

        private fun String.continues(typed: String): Boolean =
            length > typed.length && startsWith(typed, ignoreCase = true) && substring(typed.length).isNotBlank()
    }
}
