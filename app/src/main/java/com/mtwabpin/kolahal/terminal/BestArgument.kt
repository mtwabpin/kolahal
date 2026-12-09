// LAST_UPDATED: [2026-12-09 Wed 11:41]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

/**
 * The value Enter takes for an argument chosen from a fixed list, when what is typed can be only one of
 * them: `gui fe` runs `gui feeds`. [Completer.enterLine] asks it for the last word of the line, and the
 * suggestion row of that value is the highlighted one.
 *
 * The lists aren't ordered by how likely each value is, so only a single match counts: `gui s` (settings,
 * scripts, shaders, setup) picks nothing, and Enter runs the line as typed.
 */
object BestArgument {
    /** A value starts with what is typed, whatever the case. */
    val PREFIX: (value: String, typed: String) -> Boolean = { value, typed -> value.startsWith(typed, ignoreCase = true) }

    /**
     * The one value of [values] that [typed] starts, or null when Enter runs the line as typed:
     * - nothing is typed, or a number (`usage 7`, `volume 5`: a number is a value of its own), or a flag (`-w`).
     *   With [numbersStart] a number counts as the start of a value instead: names such as `2fa` (`gui 2`);
     * - [typed] is a whole value already ([isWhole], or one of [values], whatever the case), even when longer
     *   ones start with it;
     * - no value or several start with it ([starts]). [values] holds every spelling the command takes there,
     *   also those Enter never picks: `feed re` is `read`, `refresh` or `remove`, so nothing;
     * - the one that does isn't [offered]: the suggestions don't show it (`script on` offers only the scripts
     *   that are off), or it is a word Enter never picks (`refresh`, `clear`).
     */
    fun of(
        typed: String,
        values: Collection<String>,
        isWhole: (String) -> Boolean = { false },
        offered: Collection<String> = values,
        starts: (value: String, typed: String) -> Boolean = PREFIX,
        numbersStart: Boolean = false,
    ): String? {
        val t = typed.trim()
        if (t.isEmpty() || (!numbersStart && t.all(Char::isDigit)) || t.startsWith('-')) return null
        if (isWhole(t) || values.any { it.equals(t, ignoreCase = true) }) return null
        val one = values.filter { starts(it, t) }.distinctBy { it.lowercase() }.singleOrNull() ?: return null
        return one.takeIf { offered.any { o -> o.equals(one, ignoreCase = true) } }
    }
}
