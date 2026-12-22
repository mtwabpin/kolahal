// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.commands.Chains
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

    /**
     * The commands of [line] ([Chains]), each with its first word expanded as [expand] does. An alias may
     * stand for several (`alias morning = wifi on && weather`): each of those expands too. A name that led
     * to a command isn't expanded in it again, so `hn = hn && echo done` runs the plugin `hn` and says
     * done once. Null when a command is empty (`a &&`).
     */
    fun commands(line: String, reserved: Set<String>, lookup: (String) -> String?): List<String>? =
        commands(line, reserved, emptySet(), lookup)

    /** [commands] of a [line] that the aliases [from] led to, at most [LEVELS] of them. */
    private fun commands(line: String, reserved: Set<String>, from: Set<String>, lookup: (String) -> String?): List<String>? {
        val parts = Chains.split(line)
        if (parts.size > 1 && parts.any { it.isEmpty() }) return null
        val out = ArrayList<String>()
        for (part in parts) {
            val names = from.toMutableSet()
            var current = Pipes.spaced(part)
            var several = false
            while (!several && names.size < LEVELS) {
                val head = current.substringBefore(' ')
                if (head.lowercase() in reserved || head in names) break
                val expansion = lookup(head) ?: break
                names += head
                current = Pipes.spaced(expansion + " " + current.substringAfter(' ', ""))
                several = Chains.separators(current).isNotEmpty()
            }
            if (several) out.addAll(commands(current, reserved, names, lookup) ?: return null)
            else out.add(current)
        }
        return out
    }

    /** What an `alias …` line asks for. */
    sealed interface Request {
        /** `alias`: list them all. */
        data object ShowAll : Request

        /** `alias m`: show one. */
        data class Show(val name: String) : Request

        /** `alias m = open maps`, and with `--eager`, [eager]. */
        data class Define(val name: String, val expansion: String, val eager: Boolean = false) : Request

        /** A name or an expansion is missing. */
        data object Usage : Request

        /** The name is a built-in command's. */
        data class BuiltIn(val name: String) : Request

        /** The name has a space or an `=` in it (only the Aliases page can give one). */
        data class BadName(val name: String) : Request

        /** The expansion leads back to [name] through the alias [via]: `a = b`, `b = a`. */
        data class Loop(val name: String, val via: String) : Request

        /** A misspelt [EAGER] ([misspelt]): `--eagr`. */
        data class UnknownOption(val word: String) : Request
    }

    /** The word that marks an alias eager: at the end of the line, or right after `alias`. */
    const val EAGER = "--eager"

    /**
     * Reads the words after `alias`.
     * - The name is lowercased, because typed lines are matched in lowercase. So `alias Help = …`
     *   can't hide behind the built-in.
     * - [EAGER] at the end, outside quotes, or right after `alias`, marks it eager. It isn't
     *   part of the expansion. A misspelling of it there ([misspelt]) is a mistake
     *   ([Request.UnknownOption]), so it never joins the expansion. Any other `--word` is part of the
     *   expansion: `alias la = ls --all`.
     * - Quotes around the whole expansion are dropped, and what they hold is kept as written, spaces
     *   too: `'gui '` stands for `gui ` with its space. Without quotes the expansion is trimmed.
     * - [lookup] says what another alias stands for, to find a circle ([define]).
     */
    fun parse(rest: String, reserved: Set<String>, lookup: (String) -> String? = { null }): Request {
        var text = rest.trim()
        var eager = false
        // Right after `alias`: --eager, or a misspelling of it.
        val first = text.substringBefore(' ')
        if (first == EAGER) {
            eager = true
            text = text.removePrefix(EAGER).trim()
        } else if (misspelt(first)) return Request.UnknownOption(first)
        if (text.isEmpty()) return if (eager) Request.Usage else Request.ShowAll
        val name = text.substringBefore('=').trim().substringBefore(' ').lowercase()
        if ('=' !in text) return Request.Show(name)
        var value = text.substringAfter('=').trim()
        // The last word, outside quotes: --eager, or a misspelling of it, which never joins the expansion.
        val last = value.substringAfterLast(' ')
        val before = value.dropLast(last.length)
        if (outsideQuotes(before) && '\'' !in last && '"' !in last) {
            if (last == EAGER) {
                eager = true
                value = before.trim()
            } else if (misspelt(last)) return Request.UnknownOption(last)
        }
        return define(name, unquoted(value), eager, reserved, lookup)
    }

    /**
     * Whether [word] looks like a misspelt [EAGER]: what follows the dashes starts with `e` and is
     * one edit from `eager` (`--eagr`, `--eagre`, `--eagerr`). Other words, such as `--ear`,
     * `--pager` or `--all`, are part of the expansion.
     */
    fun misspelt(word: String): Boolean {
        if (!word.startsWith("--") || word == EAGER) return false
        val w = word.lowercase().removePrefix("--")
        return w.startsWith("e") && distance(w, EAGER.removePrefix("--")) <= 1
    }

    /**
     * The edit distance between [a] and [b]: insertions, deletions, changes of one letter and swaps
     * of two letters side by side.
     */
    private fun distance(a: String, b: String): Int {
        val d = Array(a.length + 1) { i -> IntArray(b.length + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
            }
        }
        return d[a.length][b.length]
    }

    /**
     * What an eager alias's [expansion] puts in the prompt, and whether Enter is pressed after
     * it: when its last word is [RET] (`restart RET`), the line without it, and true.
     */
    fun typed(expansion: String): Pair<String, Boolean> = when {
        expansion == RET -> "" to true
        expansion.endsWith(" $RET") -> expansion.dropLast(RET.length + 1) to true
        else -> expansion to false
    }

    /**
     * What an alias's [expansion] runs as wherever its name is expanded other than by typing it (Enter,
     * the quick menu, a gesture, a picked suggestion): an [eager] one's closing [RET] is dropped ([typed]), as the line
     * is run anyway.
     */
    fun running(expansion: String, eager: Boolean): String = if (eager) typed(expansion).first else expansion

    /** The last word of an eager alias that presses Enter after the rest is in the prompt ([typed]). */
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
        eager: Boolean,
        reserved: Set<String>,
        lookup: (String) -> String?,
    ): Request {
        if (name.isEmpty() || expansion.isBlank()) return Request.Usage
        if (name.any { it.isWhitespace() || it == '=' }) return Request.BadName(name)
        if (name in reserved) return Request.BuiltIn(name)
        loopVia(name, expansion, reserved, lookup)?.let { return Request.Loop(name, it) }
        return Request.Define(name, expansion, eager)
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
     * How `alias` shows an alias: `gg = 'gui '  (eager)`. An expansion that starts or ends with
     * a space is in quotes, so the space shows.
     */
    fun shown(name: String, expansion: String, eager: Boolean): String =
        "$name = ${quotedIfSpaced(expansion)}" + if (eager) "  (eager)" else ""

    /** [expansion] in quotes when it starts or ends with a space, so the space shows. */
    fun quotedIfSpaced(expansion: String): String = when {
        expansion == expansion.trim() -> expansion
        '\'' in expansion -> "\"$expansion\""
        else -> "'$expansion'"
    }
}
