// LAST_UPDATED: [2026-12-27 Sun 14:17]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

/**
 * Reads a command's usage line, the one that `help` shows (`feed [add <url>|rm] [id]`).
 * It is used for:
 * - completing options;
 * - running whole lines instantly (`torch on`).
 */
object UsageLine {
    /** A literal word in a usage line that can be completed: `work`, `ls`, `-l`, `--vs`. Not `<app>`, `0-100` or `30s`. */
    val OPTION = Regex("-{0,2}[a-z][a-z-]*")

    /**
     * One way to fill an argument place.
     * - [word]: the literal word. It is null for a value such as `<app>` or `0-100`.
     * - [takesValue]: true when a value follows the word (`add <url>`).
     */
    data class Choice(val word: String?, val takesValue: Boolean)

    /** Splits a usage line on spaces outside brackets: `feed [add <url>|rm] [id]` → `feed`, `[add <url>|rm]`, `[id]`. */
    fun tokens(usage: String): List<String> = split(usage, ' ').filter { it.isNotBlank() }

    /** Returns the ways to fill the argument place [token]. `[add <url>|rm|<id>]` → `add` with a value, `rm`, a value. */
    fun choices(token: String): List<Choice> =
        split(token.removeSurrounding("[", "]"), '|').map { alt ->
            val word = alt.trim().substringBefore(' ')
            if (word.matches(OPTION)) Choice(word, alt.trim().contains(' ')) else Choice(null, true)
        }

    /**
     * Returns true when [line] fills every argument place of [usage] and nothing is left to choose.
     * For each word of [line]:
     * - the word is an option of its place, and that option takes no value;
     * - no other option of that place starts with the word;
     * - a value could not go in that place instead.
     * Also, the usage line must have no more places after the last word.
     *
     * True: `torch on` for `torch [on|off]`.
     * False: `torch o`, `apps work` (`-l` may follow), `volume up` (a number could go there).
     */
    fun complete(line: String, usage: String): Boolean {
        val words = line.trim().lowercase().split(Regex("\\s+"))
        val places = tokens(usage).drop(1)
        return words.size >= 2 && words.size - 1 == places.size && words.drop(1).zip(places)
            .all { (word, place) ->
                val choices = choices(place)
                choices.all { it.word != null } &&
                        choices.any { it.word == word && !it.takesValue } &&
                        choices.none { it.word != word && it.word!!.startsWith(word) }
            }
    }

    /**
     * Returns true when [line] still needs something typed, by its command's [usage]:
     * - an argument that the usage line asks for is missing (`open` for `open <app>`, `config set` for `… <key> <v>`); or
     * - its last word takes a value (`feed add`).
     * A command alone needs nothing when its first argument is in brackets (`torch [on|off]`).
     */
    fun needsMore(line: String, usage: String): Boolean {
        val places = tokens(usage).drop(1)
        val args = line.trim().lowercase().split(Regex("\\s+")).drop(1)
        fun asked(place: String) = !place.startsWith("[")
        if (args.isEmpty()) return places.firstOrNull()?.let(::asked) == true
        if (places.drop(args.size).any(::asked)) return true
        return places.getOrNull(args.size - 1)?.let { choices(it) }.orEmpty().any { it.word == args.last() && it.takesValue }
    }

    /** Splits on [sep] where it is not inside `[]` or `<>`. */
    fun split(s: String, sep: Char): List<String> {
        val out = ArrayList<String>()
        var depth = 0
        val cur = StringBuilder()
        for (ch in s) {
            when (ch) {
                '[', '<' -> {
                    depth++; cur.append(ch)
                }

                ']', '>' -> {
                    depth--; cur.append(ch)
                }

                sep if depth == 0 -> {
                    out += cur.toString(); cur.clear()
                }

                else -> cur.append(ch)
            }
        }
        out += cur.toString()
        return out
    }
}
