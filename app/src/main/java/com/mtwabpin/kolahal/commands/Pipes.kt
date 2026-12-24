// LAST_UPDATED: [2026-12-24 Thu 14:59]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.commands.Pipes.keepsItsWords
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository.Pending
import com.mtwabpin.kolahal.data.StyledText
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Shell-style filters over a command's output: `help | grep app`, `history | tail 5`,
 * `feed read | grep -v sponsored | head 3`, `contacts | count`.
 *
 * Rules:
 * - A new stage starts only at a `|` followed by a known filter. So `lua a or b`, `js x || y`
 *   and `=` maths are never split.
 * - A `|` with no space before it stays in the stage if that stage keeps its words as typed
 *   ([keepsItsWords]). So `grep head|tail` is one pattern.
 * - Error lines always pass through.
 * - Output that a command prints later (network replies, scripts) is not captured.
 * - `t` keeps its whole line, `|` included: Termux's shell runs it. So does `reply`: it is a message.
 * - At the end of the line, a [TAKERS] name takes what is left: `help | grep feed | copy`.
 * - The [TAKERS], `tac` and most options of the filters are Lab's Answers ([Lab.Feature.ANSWERS]). Without it they are text.
 */
object Pipes {
    private val PLAIN_FILTERS = listOf("grep", "head", "tail", "count", "wc", "sort", "uniq")
    val FILTERS: List<String> get() = if (Lab.has(Lab.Feature.ANSWERS)) PLAIN_FILTERS + "tac" else PLAIN_FILTERS

    /** The filters that `help` names. `wc` is another name for `count`. */
    val SHOWN: List<String> get() = listOf("grep", "head", "tail", "sort", "uniq", "tac", "count").filter { it in FILTERS }

    /** What takes the output on, last in a line, by what each does with it. */
    val TAKERS: Map<String, String> = linkedMapOf(
        "copy" to "Copy the output",
        "share" to "Share the output with an app",
        "note" to "Save the output as a note",
        "search" to "Search the web for the output",
        "tts" to "Speak the output aloud",
    )

    private val PLAIN_SPLIT = Regex("""(?<!\|)(\s*)\|\s*(?=(?:${PLAIN_FILTERS.joinToString("|")})\b)""")
    private val SPLIT = Regex(
        """(?<!\|)(\s*)\|\s*(?=(?:${PLAIN_FILTERS.joinToString("|")}|tac)\b|(${TAKERS.keys.joinToString("|")})\s*$)"""
    )

    /** Commands whose arguments are a regex, code, or words that are kept or sent exactly as typed. */
    private val KEEP_WORDS = setOf(
        "grep",
        "lua",
        "js",
        "alias",
        "config",
        "echo",
        "todo",
        "note",
        "remind",
        "timer",
        "alarm",
        "sms",
        "url",
        "rename"
    )

    /**
     * Commands whose words are a text to keep, send or look up, or code: `todo wash up | share` is a todo. What the
     * others print can go on to a [TAKERS] name, and so can what these print: with no words (`todo | copy`), or after a
     * filter (`remind | grep tea | copy`), which ends the text ([inOwnText]).
     */
    private val OWN_TEXT = KEEP_WORDS - setOf("grep", "echo", "config") + setOf("search", "yt", "wiki", "maps", "play", "tts")

    /** Whether a `|` after [stages], the first of them [command]'s, is still in the text of an [OWN_TEXT] command. */
    private fun inOwnText(command: String, stages: List<String>) =
        command in OWN_TEXT && stages.size == 1 && ' ' in stages[0].trim()

    /** The name in [TAKERS] that takes the output of a line split into [stages], or null. */
    fun taker(stages: List<String>): String? = stages.takeIf { it.size > 1 }?.last()?.takeIf { it in TAKERS }

    private val AT_A_PIPE = Regex("""^(.*[^\s|]\s*\|\s*)([a-z]*)$""")

    /**
     * What may follow the pipe that [line] ends with, or the start of a name after it (`help | gr`): the line up to that name,
     * and each name with what it does. Null when the line doesn't end so, or its command keeps the `|` as text.
     */
    fun offers(line: String): Pair<String, List<Pair<String, String>>>? {
        if (!Lab.has(Lab.Feature.ANSWERS)) return null
        val (before, typed) = AT_A_PIPE.matchEntire(line)?.destructured ?: return null
        val command = InstantRun.canonical(line.trimStart().substringBefore(' ').substringBefore('|'))
        if (wholeLine(command) || line.trimStart().startsWith("=")) return null
        if (inOwnText(command, split(before.trimEnd().removeSuffix("|")))) return null
        val names = (SHOWN_HELP + TAKERS).filter { it.key.startsWith(typed) && it.key != typed }.toList()
        return if (names.isEmpty()) null else before to names
    }

    /** What each filter in [SHOWN] does. */
    private val SHOWN_HELP: Map<String, String> = linkedMapOf(
        "grep" to "Only the lines with a text",
        "head" to "The first lines",
        "tail" to "The last lines",
        "sort" to "In order; -n by number, -r the other way",
        "uniq" to "Without repeats",
        "tac" to "The last line first",
        "count" to "How many lines",
    )

    private fun keepsItsWords(stage: String): Boolean {
        val t = stage.trimStart()
        return t.startsWith("=") || InstantRun.canonical(t.substringBefore(' ')) in KEEP_WORDS || t.count { it == '"' } % 2 == 1 || t.count { it == '\'' } % 2 == 1
    }

    /** Commands whose whole line is theirs: `t` hands it to Termux's shell, its own `|` included, and `reply` to somebody. */
    private val WHOLE_LINE = setOf("t")

    private fun wholeLine(command: String) = command in WHOLE_LINE || LabCommands.isReply(command)

    fun split(line: String): List<String> {
        if (wholeLine(InstantRun.canonical(line.trimStart().substringBefore(' ')))) return listOf(line.trim()).filter { it.isNotEmpty() }
        val stages = ArrayList<String>()
        var start = 0
        val more = Lab.has(Lab.Feature.ANSWERS)
        for (pipe in (if (more) SPLIT else PLAIN_SPLIT).findAll(line)) {
            val stage = line.substring(start, pipe.range.first)
            if (more && pipe.groupValues[2].isNotEmpty() && inOwnText(InstantRun.canonical(line.trimStart().substringBefore(' ')), stages + stage)) continue
            if (pipe.groupValues[1].isEmpty() && keepsItsWords(stage)) continue
            stages += stage
            start = pipe.range.last + 1
        }
        stages += line.substring(start)
        return stages.map { it.trim() }.filter { it.isNotEmpty() }
    }

    /**
     * Returns [line] with a space around each filter's `|`. Then the first word is always the
     * command, which is how checks and aliases read the line.
     */
    fun spaced(line: String): String = split(line).joinToString(" | ")

    /**
     * What a [TAKERS] name is given of [lines]: a single answer's value (`= 5*3`: 15), else the text of each line with its
     * second column. Hints under an output stay out; without an output, they are all there is.
     */
    fun text(lines: List<Pending>): String {
        val data = lines.filter { it.kind != LogKind.ERROR && it.kind != LogKind.COMMAND }
        val taken = data.filter { it.kind != LogKind.INFO }.ifEmpty { data }
        taken.singleOrNull()?.ctx?.copy?.let { return StyledText.plain(it).trim() }
        return taken.joinToString("\n") { p ->
            listOfNotNull(p.text, p.ctx.values[LogContext.DESC]?.takeIf { it.isNotBlank() })
                .joinToString("  ") { StyledText.plain(it) }.trimEnd()
        }.trim('\n')
    }

    /**
     * Whether one of [lines] has somebody else's words in it ([LogContext.ofPeople]), or is of an app in the private space
     * ([isPrivate], by the profile's serial). What a [TAKERS] name makes of them stays out of backups too.
     */
    fun ofPeople(lines: List<Pending>, isPrivate: (Long) -> Boolean): Boolean =
        lines.any { it.ctx.ofPeople(it.source) || it.ctx.userSerial?.let(isPrivate) == true }

    fun apply(lines: List<Pending>, stages: List<String>): Result<List<Pending>> = runCatching {
        var out = lines
        for (stage in stages) out = applyStage(out, stage)
        out
    }

    private fun applyStage(lines: List<Pending>, stage: String): List<Pending> {
        val parts = stage.split(Regex("\\s+"))
        val name = parts[0].lowercase()
        val args = parts.drop(1)
        // Letters may stand together, as in a shell: `sort -rn` is `sort -r -n`.
        val more = Lab.has(Lab.Feature.ANSWERS)
        val flags = if (more) args.filter { FLAGS.matches(it) }.flatMap { it.drop(1).toList() }.toSet()
        else if ("-r" in args) setOf('r') else emptySet()
        // Errors and the echoed command are not data. They pass through every stage unchanged.
        val (keep, data) = lines.partition { it.kind == LogKind.ERROR || it.kind == LogKind.COMMAND }
        val result = when (name) {
            "grep" -> {
                val isOption = { arg: String -> if (more) GREP_FLAGS.matches(arg) else arg == "-v" || arg == "-i" }
                val options = args.filter(isOption).flatMap { it.drop(1).toList() }.toSet()
                val pattern = args.filterNot(isOption).joinToString(" ").let { if (more) unquoted(it) else it }
                require(pattern.isNotEmpty()) { "Usage: … | grep [-v] <pattern>" }
                val literal = Regex.escape(pattern)
                val word = { p: String -> if ('w' in options) "\\b(?:$p)\\b" else p }
                val regex = runCatching { Regex(word(if ('F' in options) literal else pattern), RegexOption.IGNORE_CASE) }
                    .getOrElse { Regex(word(literal), RegexOption.IGNORE_CASE) }
                val found = GREP_LIMIT.run { data.filter { regex.containsMatchIn(searchable(it)) != ('v' in options) } }
                if ('c' in options) counted(found) else found
            }

            "head" -> data.take(count(args))
            "tail" -> data.takeLast(count(args))
            "sort" -> {
                val byText = compareBy<Pending> { it.text.lowercase() }
                val order = if ('n' in flags || 'h' in flags) compareBy<Pending> { amount(it) }.then(byText) else byText
                val sorted = data.sortedWith(if ('r' in flags) order.reversed() else order)
                if ('u' in flags) sorted.distinctBy { it.text } else sorted
            }

            "uniq" -> if ('c' in flags) {
                data.groupBy { it.text }.values.map { same -> same[0].copy(text = "${same.size} ${StyledText.plain(same[0].text)}") }
            } else data.distinctBy { it.text }

            "tac" -> data.asReversed()
            "count", "wc" -> counted(data)

            else -> throw IllegalArgumentException("Unknown filter '$name' (${FILTERS.joinToString()})")
        }
        return keep + result
    }

    private val FLAGS = Regex("^-[a-z]+$")

    /**
     * The options of `grep`: `-v` leaves the matches out, `-c` counts them, `-w` matches whole words and `-F` the text
     * as it is. `-i` and `-E` change nothing: any case and a regex are the default.
     */
    private val GREP_FLAGS = Regex("^-[vicwEF]+$")

    /** [pattern] without the quotes a shell needs around it. */
    private fun unquoted(pattern: String): String =
        if (pattern.length > 2 && pattern[0] in "\"'" && pattern.last() == pattern[0] && pattern.count { it == pattern[0] } == 2)
            pattern.substring(1, pattern.length - 1) else pattern

    /** One line: how many [lines] there are. */
    private fun counted(lines: List<Pending>): List<Pending> = listOf(
        lines.firstOrNull()?.copy(kind = LogKind.OUTPUT, text = "${lines.size}", ctx = LogContext.EMPTY)
            ?: Pending(LogKind.OUTPUT, "0", null, LogContext.EMPTY, System.currentTimeMillis())
    )

    private val AMOUNT = Regex("(-?\\d[\\d,]*(?:\\.\\d+)?)\\s*([a-zA-Z]+)?")
    private val SPAN = Regex("^(?:\\d+[dhms]\\s*)+$")

    /** What a unit after a number multiplies it by, in `sort -n`: sizes in bytes, and lengths of time in seconds. */
    private val SCALES: Map<String, Double> = mapOf(
        "kb" to 1e3, "k" to 1e3, "mb" to 1e6, "gb" to 1e9, "tb" to 1e12, "kib" to 1024.0, "mib" to 1048576.0, "gib" to 1073741824.0,
        "s" to 1.0, "m" to 60.0, "h" to 3600.0, "d" to 86400.0,
    )

    /**
     * The number that `sort -n` goes by: the one in the row's second column (`1h 20m`, `1.2 GB`), else the first in its
     * text. A row without one comes first, as in a shell.
     */
    private fun amount(p: Pending): Double {
        val column = p.ctx.values[LogContext.DESC]?.let(StyledText::plain)?.takeIf { it.any(Char::isDigit) }
        val text = column ?: StyledText.plain(p.text)
        val start = AMOUNT.find(text) ?: return Double.NEGATIVE_INFINITY
        fun value(m: MatchResult): Double =
            (m.groupValues[1].replace(",", "").toDoubleOrNull() ?: 0.0) * (SCALES[m.groupValues[2].lowercase()] ?: 1.0)
        // `1h 20m` is one amount in two parts.
        val parts = AMOUNT.findAll(text, start.range.first).toList()
        val span = parts.indices.reversed().firstOrNull { SPAN.matches(text.substring(start.range.first, parts[it].range.last + 1)) }
        return if (span == null) value(start) else parts.take(span + 1).sumOf(::value)
    }

    /**
     * The text to search: the line's text, plus the right-hand description in two-column rows
     * (help, config, script ls), and the arguments under it in `help`.
     */
    private fun searchable(p: Pending): String =
        listOfNotNull(
            p.text,
            p.ctx.values[LogContext.DESC],
            p.ctx.values[LogContext.ARGS]
        ).joinToString(" ")

    /** Reads the count from `head 5`, `head -5`, `head -n5` or `head -n 5`. The default is 10. */
    private fun count(args: List<String>): Int {
        val raw = if (args.firstOrNull() == "-n") args.getOrNull(1) else args.firstOrNull()
            ?.removePrefix("-")?.removePrefix("n")
        return raw?.toIntOrNull()?.coerceIn(0, 10_000) ?: 10
    }
}

private val GREP_LIMIT = MatchLimit(ms = 1_000, maxThreads = 2)

/**
 * Runs a match on its own thread and waits up to [ms] for it. This way a pattern that backtracks
 * forever (`(.*.*)*x`) can't block the commands after it.
 *
 * Android's regex engine is native and can't be stopped. So a slow match keeps running, at the
 * lowest priority, until it ends or Kolahal restarts. At most [maxThreads] matches run at once.
 */
internal class MatchLimit(private val ms: Long, private val maxThreads: Int) {
    private val running = AtomicInteger()

    fun <T> run(match: () -> T): T {
        if (running.incrementAndGet() > maxThreads) {
            running.decrementAndGet()
            throw IllegalArgumentException("grep: earlier patterns are still running; restart stops them")
        }
        // Free the slot inside the task, before the result is returned. Then a caller that has its
        // result can start the next match at once. If we freed it later, the slot could still look taken.
        val task = FutureTask {
            try {
                match()
            } finally {
                running.decrementAndGet()
            }
        }
        val thread = Thread(task).apply { isDaemon = true; start() }
        return try {
            task.get(ms, TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            thread.priority = Thread.MIN_PRIORITY
            throw IllegalArgumentException("grep: pattern too slow, try a simpler one; restart stops it")
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }
}
