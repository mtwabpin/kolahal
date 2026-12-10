// LAST_UPDATED: [2026-12-10 Thu 13:49]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.Pipes

/**
 * Aliases (`alias m = open maps`): how a line expands, and what an `alias …` line asks for.
 * [CommandProcessor] keeps them in [com.mtwabpin.kolahal.apps.AppPrefs]. These functions take
 * what they need as arguments, so JVM tests check them without a phone.
 */
object Aliases {
    /** How many times one line may expand: an alias may name another, this deep. */
    const val LEVELS = 5

    /**
     * [line] with its first word expanded through the aliases, at most [LEVELS] times and never in
     * a circle. [lookup] says what a word stands for (null: it isn't an alias).
     * - A built-in name ([reserved]) is never expanded, even if an alias of it got in some other
     *   way (an old backup).
     * - Each `|` gets a space on both sides, so `hf|head 5` is the alias `hf` and a filter.
     */
    fun expand(line: String, reserved: Set<String>, lookup: (String) -> String?): String {
        var current = Pipes.spaced(line)
        val seen = HashSet<String>()
        repeat(LEVELS) {
            val head = current.substringBefore(' ')
            if (head.lowercase() in reserved) return current
            if (!seen.add(head)) return current
            val expansion = lookup(head) ?: return current
            current = Pipes.spaced(expansion + " " + current.substringAfter(' ', ""))
        }
        return current
    }

    /** What an `alias …` line asks for. */
    sealed interface Request {
        /** `alias`: list them all. */
        data object ShowAll : Request

        /** `alias m`: show one. */
        data class Show(val name: String) : Request

        /** `alias m = open maps`, and with `--aggressive`, [aggressive]. */
        data class Define(val name: String, val expansion: String, val aggressive: Boolean = false) : Request

        /** A name or an expansion is missing. */
        data object Usage : Request

        /** The name is a built-in command's. */
        data class BuiltIn(val name: String) : Request

        /** The name has a space or an `=` in it (only the Aliases page can give one). */
        data class BadName(val name: String) : Request

        /** The expansion leads back to [name] through the alias [via]: `a = b`, `b = a`. */
        data class Loop(val name: String, val via: String) : Request

        /** A misspelt [AGGRESSIVE] ([misspelt]): `--agressive`. */
        data class UnknownOption(val word: String) : Request
    }

    /** The word that marks an alias aggressive: at the end of the line, or right after `alias`. */
    const val AGGRESSIVE = "--aggressive"

    /**
     * Reads the words after `alias`.
     * - The name is lowercased, because typed lines are matched in lowercase. So `alias Help = …`
     *   can't hide behind the built-in.
     * - [AGGRESSIVE] at the end, outside quotes, or right after `alias`, marks it aggressive. It isn't
     *   part of the expansion. A misspelling of it there ([misspelt]) is a mistake
     *   ([Request.UnknownOption]), so it never joins the expansion. Any other `--word` is part of the
     *   expansion: `alias la = ls --all`.
     * - Quotes around the whole expansion are dropped, and what they hold is kept as written, spaces
     *   too: `'gui '` stands for `gui ` with its space. Without quotes the expansion is trimmed.
     * - [lookup] says what another alias stands for, to find a circle ([define]).
     */
    fun parse(rest: String, reserved: Set<String>, lookup: (String) -> String? = { null }): Request {
        var text = rest.trim()
        var aggressive = false
        // Right after `alias`: --aggressive, or a misspelling of it.
        val first = text.substringBefore(' ')
        if (first == AGGRESSIVE) {
            aggressive = true
            text = text.removePrefix(AGGRESSIVE).trim()
        } else if (misspelt(first)) return Request.UnknownOption(first)
        if (text.isEmpty()) return if (aggressive) Request.Usage else Request.ShowAll
        val name = text.substringBefore('=').trim().substringBefore(' ').lowercase()
        if ('=' !in text) return Request.Show(name)
        var value = text.substringAfter('=').trim()
        // The last word, outside quotes: --aggressive, or a misspelling of it, which never joins the expansion.
        val last = value.substringAfterLast(' ')
        val before = value.dropLast(last.length)
        if (outsideQuotes(before) && '\'' !in last && '"' !in last) {
            if (last == AGGRESSIVE) {
                aggressive = true
                value = before.trim()
            } else if (misspelt(last)) return Request.UnknownOption(last)
        }
        return define(name, unquoted(value), aggressive, reserved, lookup)
    }

    /**
     * Whether [word] looks like a misspelt [AGGRESSIVE]: it starts with `--ag`, or what follows the
     * dashes is at most two edits from `aggressive` (`--agressive`, `--aggresive`).
     */
    fun misspelt(word: String): Boolean {
        if (!word.startsWith("--") || word == AGGRESSIVE) return false
        val w = word.lowercase()
        return w.startsWith("--ag") || distance(w.removePrefix("--"), AGGRESSIVE.removePrefix("--")) <= 2
    }

    /** The edit distance between [a] and [b]: insertions, deletions and changes of one letter. */
    private fun distance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /**
     * What an aggressive alias's [expansion] puts in the prompt, and whether Enter is pressed after
     * it: when its last word is [RET] (`restart RET`), the line without it, and true.
     */
    fun typed(expansion: String): Pair<String, Boolean> = when {
        expansion == RET -> "" to true
        expansion.endsWith(" $RET") -> expansion.dropLast(RET.length + 1) to true
        else -> expansion to false
    }

    /** The last word of an aggressive alias that presses Enter after the rest is in the prompt ([typed]). */
    const val RET = "RET"

    /**
     * Whether [name] may stand for [expansion], the rules of `alias` and of the Aliases page: a
     * [Request.Define] when it may.
     * - A name and an expansion are needed ([Request.Usage]), and the name is one word without `=`.
     * - A built-in name ([reserved]) can't be an alias.
     * - The expansion may not lead back to [name] through other aliases ([lookup]): `a = b` with
     *   `b = a`. One that starts with its own name (`ls = ls -a`) is fine: that word isn't expanded again.
     */
    fun define(
        name: String,
        expansion: String,
        aggressive: Boolean,
        reserved: Set<String>,
        lookup: (String) -> String?,
    ): Request {
        if (name.isEmpty() || expansion.isBlank()) return Request.Usage
        if (name.any { it.isWhitespace() || it == '=' }) return Request.BadName(name)
        if (name in reserved) return Request.BuiltIn(name)
        loopVia(name, expansion, reserved, lookup)?.let { return Request.Loop(name, it) }
        return Request.Define(name, expansion, aggressive)
    }

    /** The alias through which [expansion] leads back to [name], or null when it doesn't. */
    private fun loopVia(name: String, expansion: String, reserved: Set<String>, lookup: (String) -> String?): String? {
        val first = head(expansion)
        if (first == name) return null
        var word = first
        val seen = HashSet<String>()
        repeat(LEVELS) {
            if (word.lowercase() in reserved || !seen.add(word)) return null
            val next = head(lookup(word) ?: return null)
            if (next == name) return first
            word = next
        }
        return null
    }

    private fun head(line: String) = Pipes.spaced(line).substringBefore(' ')

    /** Whether [text] closes every quote it opens. */
    private fun outsideQuotes(text: String) = text.count { it == '\'' } % 2 == 0 && text.count { it == '"' } % 2 == 0

    /** [value] without the quotes around it, and what they hold as written; [value] itself when no quotes hold all of it. */
    private fun unquoted(value: String): String =
        if (value.length >= 2 && (value[0] == '\'' || value[0] == '"') && value.last() == value[0]) value.substring(1, value.length - 1)
        else value

    /**
     * How `alias` shows an alias: `gg = 'gui '  (aggressive)`. An expansion that starts or ends with
     * a space is in quotes, so the space shows.
     */
    fun shown(name: String, expansion: String, aggressive: Boolean): String =
        "$name = ${quotedIfSpaced(expansion)}" + if (aggressive) "  (aggressive)" else ""

    /** [expansion] in quotes when it starts or ends with a space, so the space shows. */
    fun quotedIfSpaced(expansion: String): String = when {
        expansion == expansion.trim() -> expansion
        '\'' in expansion -> "\"$expansion\""
        else -> "'$expansion'"
    }
}
