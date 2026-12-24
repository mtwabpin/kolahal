// LAST_UPDATED: [2026-12-25 Fri 01:01]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

/** Pure helpers for reading and printing command arguments. */
object CommandParsing {
    /** The words that list what a command keeps (`plugin ls`), and those that take one away (`shader rm crt`): a command takes all of them, or none. */
    val LIST = setOf("ls", "list")
    val REMOVE = setOf("rm", "remove", "delete")

    /**
     * The commands whose first word is one of their own (`plugin get`, `torch on`), by [InstantRun.canonical] name.
     * It counts in any case ([words]), as a keyboard starts a word with a capital. A command that takes a text, a file
     * or an app's name there isn't one of them: it reads its words itself (`todo Done 2`, `edit Notes.txt`).
     */
    val OWN_WORD: Set<String> = setOf(
        "api", "apps", "backup", "brightness", "clear", "config", "crashes", "data", "dnd", "feed", "feeds", "font", "gui",
        "log", "media", "notifs", "plugin", "plugins", "private", "restart", "ring", "rotate", "scramble", "setup", "shader",
        "shaders", "status", "torch", "tty", "unlocks", "update", "volume", "wallpaper", "widget", "widgets", "work",
    )

    /** Whether the first word after [command], in any of its names, is one of its own ([OWN_WORD]). */
    fun takesOwnWord(command: String): Boolean = InstantRun.canonical(command) in OWN_WORD

    /** `on` or `off`, in any case. Null for any other word, and for none. */
    fun onOff(word: String?): Boolean? = when (word?.lowercase()) {
        "on" -> true
        "off" -> false
        else -> null
    }

    /** A command's words without its flags (`-w`, `--resume`): what is left names an app or a thing. */
    fun withoutFlags(args: List<String>): String =
        args.filterNot { it.startsWith("-") }.joinToString(" ")

    /**
     * Splits [s] into words. Put "…" or '…' around a word that contains spaces.
     * A quote opens only at the start of a word, so an apostrophe inside a word (`I'm`, `Domino's`) is just a letter.
     */
    fun tokenize(s: String): List<String> {
        val out = ArrayList<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (ch in s) {
            when {
                quote != null && ch == quote -> quote = null
                quote != null -> cur.append(ch)
                (ch == '"' || ch == '\'') && cur.isEmpty() -> quote = ch
                ch.isWhitespace() -> if (cur.isNotEmpty()) {
                    out += cur.toString(); cur.clear()
                }

                else -> cur.append(ch)
            }
        }
        if (cur.isNotEmpty()) out += cur.toString()
        return out
    }

    /** Whether [s] ends in an empty text of its own, `""` or `''`, which [tokenize] leaves out. */
    fun endsEmpty(s: String): Boolean = EMPTY_END.containsMatchIn(s)

    private val EMPTY_END = Regex("(?:^|\\s)(?:\"\"|'')\\s*$")

    /**
     * One command as it runs: its [name] in lowercase, what follows it as typed ([rest]), and that split into [args],
     * the first in lowercase where it is a word of the command's own ([OWN_WORD]).
     */
    data class Words(val name: String, val rest: String, val args: List<String>)

    /**
     * Reads [command]: one command of a line, without its filters ([Pipes.split]).
     * The dispatcher runs a command by these words, and the check for sensitive commands
     * ([InstantRun.isSensitive]) reads the same ones. So a quote can't hide a word from the check that the command sees.
     */
    fun words(command: String): Words {
        val rest = command.substringAfter(' ', "").trim()
        val name = command.substringBefore(' ').lowercase()
        val args = tokenize(rest)
        return Words(name, rest, if (takesOwnWord(name)) args.mapIndexed { i, word -> if (i == 0) word.lowercase() else word } else args)
    }

    /**
     * Whether `[command] [text]` runs as that one command, with [text] as its words. A name from outside
     * (a file's, an app's) may not: `&&` in it starts another command, `|` may start a filter, and quotes
     * and double spaces are dropped. A line made to be tapped or copied then names the thing in another way.
     */
    fun readsBack(command: String, text: String): Boolean {
        val line = "$command $text"
        return Chains.separators(line).isEmpty() && Pipes.split(line).size == 1 && words(line).args.joinToString(" ") == text
    }

    /**
     * Returns [line] with every kind of space (tab, no-break space, line break) replaced by a plain space.
     * This way the command name splits off the same way everywhere: when it runs, and when we check
     * whether it is sensitive.
     */
    fun spaces(line: String): String = if (line.none { it.isWhitespace() && it != ' ' }) line
    else buildString(line.length) { line.forEach { append(if (it.isWhitespace()) ' ' else it) } }

    /**
     * [text] with every script's digits as 0 to 9: the Arabic, Persian and Hindi keyboards type `٥` and `५`. Android's
     * `\d` and `isDigit` take them for digits, and `toDouble` throws on them, so a number is read from this.
     */
    fun plainDigits(text: String): String = if (text.none { it > '9' && it.isDigit() }) text
    else buildString(text.length) { text.forEach { append(if (it.isDigit()) '0' + Character.digit(it, 10) else it) } }

    /** The longest timer or feed interval: one week. Backup import allows the same. */
    const val MAX_INTERVAL_MIN = 7L * 24 * 60

    /** Parses "30m", "2h", "1d" or "45" (minutes), in any case. "off", "0" and "manual" give 0 (off). */
    fun parseInterval(s: String?): Int? {
        val w = s?.lowercase() ?: return null
        if (w == "off" || w == "0" || w == "manual") return 0
        val m = Regex("^(\\d+)([mhd]?)$").find(w) ?: return null
        // Check the limit before multiplying. `1500000d` must be rejected. It must not overflow to a
        // negative number ("timer off"), or to a huge number that wraps round to a few hours.
        val n = m.groupValues[1].toLongOrNull()?.takeIf { it <= MAX_INTERVAL_MIN } ?: return null
        val minutes = when (m.groupValues[2]) {
            "h" -> n * 60
            "d" -> n * 60 * 24
            else -> n
        }
        return minutes.takeIf { it <= MAX_INTERVAL_MIN }?.toInt()
    }

    /**
     * Returns the daily times in [args], the words after `script at <name>`.
     * Times can be separated by commas, spaces or both, as on an `@at` line.
     * So "8:00,18:30", "8:00, 18:30" and "8:00 18:30" each give two times.
     */
    fun clockWords(args: List<String>): List<String> =
        args.flatMap { it.split(',', ' ') }.filter { it.isNotBlank() }

    /**
     * What the words of `script at` ([clockWords]) set:
     * - [Times]: the times, sorted and without duplicates. The list is empty for `off`.
     * - [Bad]: the first word that is not a time.
     */
    sealed interface DailyTimes {
        data class Times(val times: List<String>) : DailyTimes
        data class Bad(val word: String) : DailyTimes
    }

    /** Reads [words] as `script at` does. Returns null when there are no words: that means "show usage", not `off`. */
    fun dailyTimes(words: List<String>): DailyTimes? {
        if (words.isEmpty()) return null
        if (onOff(words[0]) == false) return DailyTimes.Times(emptyList())
        val times = words.map {
            com.mtwabpin.kolahal.script.ScriptScheduler.normalizeTime(it) ?: return DailyTimes.Bad(
                it
            )
        }
        return DailyTimes.Times(times.distinct().sorted())
    }

    /**
     * Whether [typed] could be a typo of [name]: at most one letter off for a name of four letters
     * or fewer, two for a longer one.
     */
    fun isNear(typed: String, name: String): Boolean =
        editDistance(typed, name) <= (if (name.length <= 4) 1 else 2)

    /**
     * The name in [names] that [typed] is most likely a typo of ([isNear]), for "did you mean".
     * The closest wins; on a tie, the first in [names]. One-letter names are left out. Null when
     * none is near.
     */
    fun nearest(typed: String, names: Collection<String>): String? =
        names.filter { it.length > 1 && isNear(typed, it) }.minByOrNull { editDistance(typed, it) }

    /** Levenshtein distance, for "did you mean". */
    fun editDistance(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    fun formatInterval(min: Int): String = when {
        min % (60 * 24) == 0 -> "${min / (60 * 24)}d"
        min % 60 == 0 -> "${min / 60}h"
        else -> "${min}m"
    }
}
