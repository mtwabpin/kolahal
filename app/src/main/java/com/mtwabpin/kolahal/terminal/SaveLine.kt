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
     * more. [timeFirst]: the line starts with that time (`fri 8am gym`).
     */
    data class Offer(
        val kind: Kind,
        val line: String,
        val says: String,
        val due: String? = null,
        val timeFirst: Boolean = false,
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
            read?.let { reminder(text, words, it, now) },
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
        val due = TimeFormats.whenLabel(read.due.at, now.ms, now.zone, now.clock24, now.locale, capital = true) +
                read.due.rule?.let { ", then ${Repeat.label(it)}" }.orEmpty()
        return Offer(Kind.REMIND, "remind $line", "${read.text}, $due", due, timeFirst = read.due.from == 0)
    }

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
     * Whether Enter takes [offer]: only a reminder, whose time says what the line is for. The others wait
     * for a tap. A line whose first word [head] is a slip of a command that may hold a time (`remnd call mom
     * at 18:30`), or of one of the user's [own] (an alias, a plugin), keeps its "Did you mean" instead.
     * [names]: every command a first word can be. A slip of any other command isn't one here: in `pay rent
     * fri 9am`, `pay` is a word, though `play` is a command.
     */
    fun takesEnter(offer: Offer, head: String, names: Collection<String>, own: (String) -> Boolean): Boolean {
        if (offer.kind != Kind.REMIND) return false
        if (offer.timeFirst) return true
        val meant = CommandParsing.nearest(head, names) ?: return true
        return meant !in HOLD_A_TIME && !own(meant)
    }

    /** The built-in commands whose line may hold a time. */
    private val HOLD_A_TIME = setOf("remind", "reminders", "timer", "alarm", "alarms", "todo", "note", "notes", "agenda", "plugin")
}
