// LAST_UPDATED: [2026-12-24 Thu 00:06]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoTags
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/**
 * What a typed line that is no command and no app can become: a reminder, a todo, a note or a web
 * search. Each [Offer] is a command line ([Offer.line]), so what it saves, and what the log says,
 * is what the command does. The suggestions show them when nothing else matches ([Completer]). Pure.
 */
object SaveLine {
    /** What a line can become: its row's words, and the command that does it. In the rows' order, the first nearest the thumb. */
    enum class Kind(val label: String, val command: String) {
        REMIND("Remind me", "remind"),
        TODO("Add a todo", "todo"),
        NOTE("Save as a note", "note"),
        SEARCH("Search the web", "search"),
    }

    /**
     * One row: the [line] it runs, and what it [says] beside its label, as the command will read it
     * ("dentist, Mon 28 Dec 10:30"). [due]: a reminder's time alone, for a chip, which has room for no
     * more. [timeFirst]: the line starts with that time (`fri 8am gym`). [exact]: that time is a clock time
     * or a span ([isExact]), not only a day.
     */
    data class Offer(
        val kind: Kind,
        val line: String,
        val says: String,
        val due: String? = null,
        val timeFirst: Boolean = false,
        val exact: Boolean = false,
    )

    /** The moment the line is read at, and how times are written. */
    class Moment(val ms: Long, val zone: ZoneId, val clock24: Boolean, val locale: Locale = Locale.getDefault()) {
        val local: LocalDateTime = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
    }

    /** Shorter lines get no rows: a word is still being typed. */
    private const val SHORTEST = 3

    /**
     * The rows for [typed]: a reminder first, when `remind` reads a time in it ([ReminderPhrase]), then a
     * todo, a note and a search. Commands turned [off] are left out, and so is a line that a command would
     * not take as its own words (`a | grep b` has a filter, `a && b` is two commands).
     */
    fun offers(typed: String, off: Set<String>, now: Moment): List<Offer> {
        val text = typed.trim()
        if (text.length < SHORTEST || Pipes.split(text).size > 1) return emptyList()
        val words = ReminderPhrase.words(text)
        val read = ReminderPhrase.read(words, now.local, now.ms, now.zone) as? ReminderPhrase.Good
        return listOfNotNull(
            read?.let { reminder(text, words, it, now) } ?: onDay(words, now),
            todo(text, words, read, now),
            Offer(Kind.NOTE, "note $text", text),
            Offer(Kind.SEARCH, "search $text", text),
        ).filter { it.kind.command !in off && Chains.separators(it.line).isEmpty() && Pipes.split(it.line).size == 1 }
    }

    /** The words that `remind` takes as a subcommand when they come first: `remind cancel gym at 9:00` would cancel one. */
    private val REMIND_WORDS = setOf("ls", "list", "rm", "cancel", "remove", "past", "--yes")

    private fun reminder(text: String, words: List<String>, read: ReminderPhrase.Good, now: Moment): Offer {
        // The line as typed, but with its time first when its first word would be a subcommand.
        val line = if (words.first().lowercase() in REMIND_WORDS) "${timeOf(words, read)} ${read.text}" else text
        return remind(line, read, now, exact = isExact(words, read))
    }

    private fun remind(line: String, read: ReminderPhrase.Good, now: Moment, exact: Boolean): Offer {
        val due = TimeFormats.whenLabel(read.due.at, now.ms, now.zone, now.clock24, now.locale, capital = true) +
                read.due.rule?.let { ", then ${Repeat.label(it)}" }.orEmpty()
        return Offer(Kind.REMIND, "remind $line", "${read.text}, $due", due, timeFirst = read.due.from == 0, exact = exact)
    }

    /**
     * A reminder for a line that ends in a day's whole name (`pay rent friday`), which `remind` reads only with
     * the day first. The hour goes with it, so a number after it stays text (`12 monkeys friday`). Null after a
     * word that belongs to the day: `pack for friday` would lose its end, and `next friday` is another day.
     */
    private fun onDay(words: List<String>, now: Moment): Offer? {
        if (words.size < 2 || words.last().lowercase(Locale.ROOT) !in DAYS ||
            words[words.size - 2].lowercase(Locale.ROOT) in BEFORE_A_DAY
        ) return null
        val line = listOf(words.last(), TimeSpec.DEFAULT_TIME.toString()) + words.dropLast(1)
        val read = ReminderPhrase.read(line, now.local, now.ms, now.zone) as? ReminderPhrase.Good ?: return null
        return remind(line.joinToString(" "), read, now, exact = false)
    }

    private val DAYS = DayOfWeek.entries.mapTo(HashSet()) { it.name.lowercase(Locale.ROOT) }
    private val BEFORE_A_DAY = setOf("for", "by", "until", "till", "before", "after", "from", "since", "this", "next", "last", "the")

    /**
     * Whether [read]'s time can't be taken for the line's other words: a clock time (`10:30`, `6pm`, `at 9`) or
     * `in` and a span (`in 10 min`). Left out, as they are as often something else:
     * - a day alone, and whole days: `sunday roast recipe`, `around the world in 80 days`;
     * - a span without `in`: `3d printer`, `90s music`;
     * - a number that is only maybe a time: `fri 2 tickets`, `ubuntu 22.04`. After a day or `at`, 9.15 is one;
     * - a time before 6:00 without am, which `remind` asks about ([ReminderPhrase.When.askFirst]): `john 3:16`.
     */
    private fun isExact(words: List<String>, read: ReminderPhrase.Good): Boolean {
        val time = words.subList(read.due.from, read.due.from + read.due.consumed).map { it.lowercase(Locale.ROOT) }
        if (read.due.relative) return time.first() == "in" && (TimeSpec.relativeSeconds(time) ?: 0) % 86_400 != 0L
        // The clock time is always the last word of the time.
        val last = time.last()
        val before = time.getOrNull(time.size - 2)
        return when {
            AM_PM.matches(last) -> true
            read.due.askFirst -> false
            before == "at" -> last.first().isDigit()
            else -> ReminderPhrase.isClock(last) && (':' in last || before != null)
        }
    }

    private val AM_PM = Regex("^\\d{1,2}(?:[:.]\\d{2})?[ap]m$")

    /** The words of [read]'s time, as typed. */
    private fun timeOf(words: List<String>, read: ReminderPhrase.Good): String =
        words.subList(read.due.from, read.due.from + read.due.consumed).joinToString(" ")

    /**
     * A todo, due at the time in the line when `todo` can read it as a due day (it can't read `every mon`).
     * Null when only tags are left (`#work`).
     */
    private fun todo(text: String, words: List<String>, read: ReminderPhrase.Good?, now: Moment): Offer? {
        val typed = if (read == null || todoOf(text, now).second != null) text
        else "${read.text} due ${timeOf(words, read)}".takeIf { todoOf(it, now).second != null } ?: text
        val (name, due) = todoOf(typed, now)
        if (name.isBlank()) return null
        val says = due?.let { ", due " + TodoDue.words(it.day, it.time, now.local.toLocalDate(), now.clock24, now.locale) }.orEmpty()
        // `todo add`: its text may start with a word that is a subcommand (`remove the old tyres`).
        return Offer(Kind.TODO, "todo add $typed", name + says)
    }

    /** What `todo add` makes of [typed]: its text without the tags and the due day, and that day. */
    private fun todoOf(typed: String, now: Moment): Pair<String, TimeSpec.Due?> =
        TodoDue.split(TodoTags.split(typed).text, now.local)

    /**
     * Whether Enter takes [offer]: only a reminder at an [Offer.exact] time, which says what the line is for.
     * The others wait for a tap, one with only a day too (`sunday roast recipe`). A line whose first word
     * [head] is a slip of a command that may hold a time (`remnd call mom at 18:30`), or of one of the user's
     * [own] (an alias, a plugin), keeps its "Did you mean" instead. [names]: every command a first word can
     * be. A slip of any other command isn't one here: in `pay rent fri 9am`, `pay` is a word, though `play` is
     * a command.
     */
    fun takesEnter(offer: Offer, head: String, names: Collection<String>, own: (String) -> Boolean): Boolean {
        if (offer.kind != Kind.REMIND || !offer.exact) return false
        if (offer.timeFirst) return true
        val meant = CommandParsing.nearest(head, names) ?: return true
        return meant !in HOLD_A_TIME && !own(meant)
    }

    /** The built-in commands whose line may hold a time. */
    private val HOLD_A_TIME = setOf("remind", "reminders", "timer", "alarm", "alarms", "todo", "note", "notes", "agenda", "plugin")
}
