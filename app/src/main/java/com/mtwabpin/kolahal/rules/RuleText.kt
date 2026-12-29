// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.productivity.TimeSpec
import java.time.LocalTime

/**
 * A rule as one line, what follows `when`:
 *
 *     headset: open music && media play
 *     charger between 22:00 and 6:00: dnd on && brightness 10
 *     notification from rides has "arriving": ring normal
 *
 * That is the event ([RuleKind.words]), for a notification `from <app>`, `has <words>`, then `after <time>` or
 * `between <time> and <time>`, a colon, and the command line. All after the colon is the command, `&&` and `|` included.
 *
 * Pure, so it is tested on the JVM (RuleTextTest).
 */
object RuleText {
    sealed interface Read {
        /** [rule] has no id yet: [RuleStore.add] gives it one. */
        data class Ok(val rule: Rule) : Read

        /** [message]: what is wrong, and under it an example or what is possible. */
        data class Bad(val message: String) : Read
    }

    /** The command that makes a rule. */
    const val WHEN = "when"

    const val FROM = "from"
    const val HAS = "has"
    const val AFTER = "after"
    const val BETWEEN = "between"
    const val AND = "and"
    val JOINERS = setOf(FROM, HAS, AFTER, BETWEEN)

    const val EXAMPLE = "when headset: open music"

    /** Reads [text]. [app] finds the installed app of a name, null when there is none. */
    fun read(text: String, app: (String) -> RuleApp?): Read {
        val colon = colon(text)
            ?: return Read.Bad("A rule needs a colon and a command after what happens\nFor example: $EXAMPLE")
        val run = text.substring(colon + 1).trim()
        if (run.isEmpty()) return Read.Bad("What should it run?\nFor example: $EXAMPLE")
        return when (val on = event(text.substring(0, colon), app)) {
            is Event.Bad -> Read.Bad(on.message)
            is Event.Ok -> Read.Ok(Rule(on = on.on, hours = on.hours, run = run))
        }
    }

    private sealed interface Event {
        class Ok(val on: RuleEvent, val hours: Hours?) : Event
        class Bad(val message: String) : Event
    }

    private fun event(text: String, app: (String) -> RuleApp?): Event {
        val words = words(text)
        val kindEnd = words.indexOfFirst { it.isJoiner }.let { if (it < 0) words.size else it }
        val named = words.take(kindEnd).joinToString(" ") { it.text }
        val kind = RuleKind.named(named) ?: return Event.Bad(unknown(named))
        var from: RuleApp? = null
        var has: String? = null
        var hours: Hours? = null
        var at = kindEnd
        while (at < words.size) {
            val joiner = words[at].text.lowercase()
            val end = (at + 1 until words.size).firstOrNull { words[it].isJoiner } ?: words.size
            val value = words.subList(at + 1, end)
            val said = value.joinToString(" ") { it.text }
            at = end
            when (joiner) {
                FROM -> {
                    if (!kind.hasApp) return Event.Bad("Only a notification is from an app\nFor example: when notification from messages: torch on")
                    if (said.isEmpty()) return Event.Bad("From which app?\nFor example: when notification from messages: torch on")
                    from = app(said) ?: return Event.Bad("No app called '$said'\nWrite its name as 'apps' shows it")
                }

                HAS -> {
                    if (!kind.hasText) return Event.Bad("'${kind.words}' has no text to look in\nOnly a notification, a reminder and a todo do")
                    if (said.isEmpty()) return Event.Bad("Which words?\nFor example: when notification has \"arriving\": ring normal")
                    has = said
                }

                AFTER -> hours = Hours(clock(said) ?: return Event.Bad(badTime(said)))
                else -> {
                    val and = value.indexOfFirst { !it.quoted && it.text.equals(AND, ignoreCase = true) }
                    if (and < 0) return Event.Bad("Between which times?\nFor example: when charger between 22:00 and 6:00: dnd on")
                    val first = value.take(and).joinToString(" ") { it.text }
                    val last = value.drop(and + 1).joinToString(" ") { it.text }
                    val start = clock(first) ?: return Event.Bad(badTime(first))
                    val stop = clock(last) ?: return Event.Bad(badTime(last))
                    if (start == stop) return Event.Bad("The two times are the same\nFor example: when charger between 22:00 and 6:00: dnd on")
                    hours = Hours(start, stop)
                }
            }
        }
        return Event.Ok(RuleEvent(kind, from, has), hours)
    }

    private fun unknown(named: String): String {
        if (named.isEmpty()) return "When what?\nFor example: $EXAMPLE"
        // `battery`, `dnd`: a side is missing.
        val sides = RuleKind.entries.filter { it.words.startsWith("${named.lowercase()} ") }.map { it.words }
        if (sides.isNotEmpty()) return "'$named' needs one more word\n${sides.joinToString(" or ")}"
        val near = CommandParsing.nearest(named, RuleKind.entries.map { it.words })
        return "No event called '$named'\n" + (near?.let { "Did you mean '$it'?" } ?: "'help when' lists them")
    }

    private fun badTime(said: String) = if (said.isEmpty()) "At what time?\nFor example: after 22:00" else "'$said' is not a time\nWrite 22:00 or 10pm"

    private fun clock(said: String): LocalTime? = TimeSpec.parseClock(said, allowBareHour = true)

    /** The rule as [read] reads it, times in 24 hours. */
    fun write(rule: Rule): String = event(rule.on, rule.hours) + ": " + rule.run

    /** The part of it before the colon. */
    fun event(on: RuleEvent, hours: Hours?): String = buildString {
        append(on.kind.words)
        on.app?.let { append(" $FROM ${name(it.name)}") }
        on.words?.takeIf { it.isNotBlank() }?.let { append(" $HAS ${quoted(it)}") }
        hours?.let { append(if (it.to == null) " $AFTER ${it.from}" else " $BETWEEN ${it.from} $AND ${it.to}") }
    }

    /** What it waits for, in words: `The phone starts charging, after 10 PM`. [clock] writes a time as the phone does. */
    fun title(on: RuleEvent, hours: Hours?, clock: (LocalTime) -> String): String = buildString {
        append(on.kind.title)
        on.app?.let { append(" from ${it.name}") }
        on.words?.takeIf { it.isNotBlank() }?.let { append(" with \"$it\"") }
        hours?.let { append(if (it.to == null) ", after ${clock(it.from)}" else ", ${clock(it.from)} to ${clock(it.to)}") }
    }

    /** [title] in the middle of a line: `Rule added: a headset connects`. */
    fun said(on: RuleEvent, hours: Hours?, clock: (LocalTime) -> String): String = title(on, hours, clock).let { t ->
        // "Do Not Disturb" is a name.
        if (on.kind == RuleKind.DND_ON || on.kind == RuleKind.DND_OFF) t else t.replaceFirstChar { it.lowercaseChar() }
    }

    /** An app's name as typed: in quotes only when a word of it would be read as something else. */
    fun name(name: String): String = if (words(name).any { it.isJoiner } || ':' in name || name.any { it == '"' || it == '\'' }) quoted(name) else name.lowercase()

    /** In the quotes that [text] doesn't have. With both in it, its double ones become typographic. */
    private fun quoted(text: String): String = when {
        '"' !in text -> "\"$text\""
        '\'' !in text -> "'$text'"
        else -> "\"${text.replace('"', '”')}\""
    }

    /**
     * Where the event ends: the first colon outside quotes that isn't inside a time (`after 22:00: dnd on`).
     * Null when there is none.
     */
    fun colon(text: String): Int? {
        var quote: Char? = null
        for ((i, ch) in text.withIndex()) when {
            quote != null -> if (ch == quote) quote = null
            (ch == '"' || ch == '\'') && (i == 0 || text[i - 1].isWhitespace()) -> quote = ch
            ch == ':' -> if (!(i > 0 && text[i - 1].isDigit() && text.getOrNull(i + 1)?.isDigit() == true)) return i
        }
        return null
    }

    /** The command line of the rule that [line], a `when …` line, makes, or null when it is another line or has none yet. */
    fun commandOf(line: String): String? = commandStart(line)?.let { line.substring(it).trim() }

    /** Where the command line of a rule starts in [line], just after its colon, or null as for [commandOf]. */
    fun commandStart(line: String): Int? {
        val command = line.indexOfFirst { !it.isWhitespace() }
        if (command < 0 || !line.startsWith("$WHEN ", command, ignoreCase = true)) return null
        val rule = command + WHEN.length + 1
        return colon(line.substring(rule))?.let { rule + it + 1 }
    }

    private class Word(val text: String, val quoted: Boolean) {
        val isJoiner: Boolean get() = !quoted && text.lowercase() in JOINERS
    }

    /** [text]'s words, as [CommandParsing.tokenize] splits them, each with whether it was in quotes. */
    private fun words(text: String): List<Word> {
        val out = ArrayList<Word>()
        val now = StringBuilder()
        var quote: Char? = null
        var quoted = false
        fun end() {
            if (now.isNotEmpty()) out += Word(now.toString(), quoted)
            now.clear()
            quoted = false
        }
        for (ch in text) when {
            quote != null && ch == quote -> quote = null
            quote != null -> now.append(ch)
            (ch == '"' || ch == '\'') && now.isEmpty() -> {
                quote = ch
                quoted = true
            }

            ch.isWhitespace() -> end()
            else -> now.append(ch)
        }
        end()
        return out
    }
}
