// LAST_UPDATED: [2026-12-24 Thu 12:03]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

/**
 * `a && b && c`, as in a shell: runs `a`, then `b` if `a` succeeded, and so on. At the first
 * command that fails, the rest don't run.
 *
 * Rules:
 * - A pipe binds tighter: `help | grep feed && feeds` is `(help | grep feed) && feeds`.
 * - `&&` inside quotes is text (`note "milk && eggs"`). A quote opens only at the start of a word,
 *   as in [CommandParsing.tokenize], so an apostrophe inside a word (`don't`) is just a letter.
 * - A single `&` is text (`url https://x.test/?a=1&b=2`).
 * - The spaces around `&&` are optional, as in a shell.
 * - `alias`, `js`, `t` and `reply` keep the rest of the line, `&&` included: an alias's definition may hold
 *   `&&`, in JavaScript `&&` is code, `t` hands the line to Termux's shell, and `reply` sends it to somebody.
 */
object Chains {
    const val AND = "&&"

    /** Commands whose words run to the end of the line, `&&` included. */
    private val TAKE_THE_REST = setOf("alias", "js", "t")

    private fun takesTheRest(part: String) =
        InstantRun.canonical(part.trimStart().substringBefore(' ')).let { it in TAKE_THE_REST || LabCommands.isReply(it) }

    /** Where each `&&` that separates two commands starts in [line]. */
    fun separators(line: String): List<Int> {
        val out = ArrayList<Int>()
        var quote: Char? = null
        var partStart = 0
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                quote != null -> if (ch == quote) quote = null
                (ch == '"' || ch == '\'') && (i == partStart || line[i - 1].isWhitespace()) -> quote = ch
                line.startsWith(AND, i) -> {
                    if (takesTheRest(line.substring(partStart, i))) return out
                    out += i
                    i += AND.length
                    partStart = i
                    continue
                }
            }
            i++
        }
        return out
    }

    /** The commands of [line], trimmed, in order. An empty one (`a &&`, `&& b`) is an empty string. */
    fun split(line: String): List<String> {
        val parts = ArrayList<String>()
        var start = 0
        for (at in separators(line)) {
            parts += line.substring(start, at).trim()
            start = at + AND.length
        }
        parts += line.substring(start).trim()
        return parts
    }

    /** Where the last command of [line] starts, just after its last `&&`. Null when [line] has none. */
    fun lastStart(line: String): Int? = separators(line).lastOrNull()?.plus(AND.length)

    /** How one command of a chain ended. */
    sealed interface Ended {
        data object Ok : Ended
        data object Failed : Ended

        /**
         * It left work running (a script run, a feed fetch, a download). [outcome] waits for that
         * work and says whether it succeeded.
         */
        class Later(val outcome: suspend () -> Boolean) : Ended
    }

    /**
     * Runs [parts] in order with [start], which runs one now. After one that failed, the rest don't
     * run. After one that left work running, [later] gets the rest of the chain, to run once that
     * work has succeeded; the last part's work isn't waited for.
     */
    fun run(parts: List<String>, start: (String) -> Ended, later: (suspend () -> Unit) -> Unit) {
        for ((i, part) in parts.withIndex()) {
            when (val ended = start(part)) {
                Ended.Failed -> return
                Ended.Ok -> Unit
                is Ended.Later -> {
                    val rest = parts.drop(i + 1)
                    if (rest.isNotEmpty()) later { if (ended.outcome()) run(rest, start, later) }
                    return
                }
            }
        }
    }
}
