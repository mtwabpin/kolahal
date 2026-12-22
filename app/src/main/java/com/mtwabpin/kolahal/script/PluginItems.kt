// LAST_UPDATED: [2026-12-23 Wed 00:29]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.NoteText
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.SharedNote
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.productivity.TodoFields
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.productivity.tellHome
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * `todos.add`, `notes.add` and `reminders.add` (`@uses add`): a plugin adds a todo, a note or a reminder.
 * - It only adds: what is there is not read for the plugin, changed or deleted.
 * - Each is made by the rules of the app's own pages, with their code: a todo as its page keeps one
 *   ([TodoFields.kept]), a note as Add to Notes makes one ([SharedNote]), a repeating reminder in the
 *   words of `remind` ([ReminderChoice.due]), from the time it is given on. So it looks and works like any other.
 * - A run adds [MAX] at most, all three together ([HostApi] counts them).
 * - Runs are in the `:script` process, so home is told of each ([tellHome]).
 */
object PluginItems {
    /** The `@uses` item. */
    const val USES = "add"

    /** What a run stops with when the permission is off. */
    internal const val OFF = "Adding todos, notes and reminders is off for this plugin"

    /** The most todos, notes and reminders a run adds, together. */
    const val MAX = 50

    /** The longest todo and the longest reminder, in characters: what the list calls give whole. */
    const val MAX_TEXT = HostData.MAX_TEXT

    /** The longest note, and the longest description of a todo, in characters. */
    const val MAX_LONG = SharedNote.MAX_CHARS

    internal val TODO_OPTIONS = listOf("description", "due", "allDay", "pinned", "tags")
    internal val NOTE_OPTIONS = listOf("title", "pinned")
    internal val REMINDER_OPTIONS = listOf("repeats")

    private const val TODO = "todos.add"
    private const val NOTE = "notes.add"
    private const val REMINDER = "reminders.add"

    /** Adds the todo that `todos.add` was called with, and returns its id. */
    internal fun addTodo(context: Context, text: Any?, opts: Any?, redact: (String) -> String): Long {
        val t = todo(text, opts, ZoneId.systemDefault(), redact)
        val id = TodoStore.get(context).add(t.text, t.description, t.dueDay, t.dueTime, t.remind, t.pinned, t.tags)
        tellHome(context, TodoStore.ACTION_CHANGED)
        return id
    }

    /** Adds the note that `notes.add` was called with, and returns its id. */
    internal fun addNote(context: Context, text: Any?, opts: Any?, redact: (String) -> String): Long {
        val n = note(text, opts, redact)
        val id = NoteStore.get(context).add(n.text, pinned = n.pinned)
        tellHome(context, NoteStore.ACTION_CHANGED)
        return id
    }

    /**
     * Adds the reminder that `reminders.add` was called with, sets its alarm, and returns its id.
     * Only so many reminders can have an alarm ([ReminderScheduler.MAX_ALARMS]). With that many set, it is an
     * error: a plugin that adds on a timer could otherwise take the alarms of your own reminders.
     */
    internal fun addReminder(context: Context, text: Any?, at: Any?, opts: Any?, redact: (String) -> String): Long {
        val r = reminder(text, at, opts, System.currentTimeMillis(), ZoneId.systemDefault(), redact)
        val store = ReminderStore.get(context)
        check(store.all().size < ReminderScheduler.MAX_ALARMS) {
            "$REMINDER: ${ReminderScheduler.MAX_ALARMS} reminders are set already\nDelete some on the Reminders page"
        }
        val made = store.add(r.at, r.text, r.rule, r.time)
        ReminderScheduler.schedule(context, made)
        // A todo's reminder changes with its todo, so this message is for both lists.
        tellHome(context, TodoStore.ACTION_CHANGED)
        return made.id
    }

    // ---- what the calls were given, read without Android ---------------------------------------

    /**
     * The todo of `todos.add(text, opts)`, as a todo's page would keep it: its text on one line, and a `#tag` typed
     * in it among its tags. `due` is in seconds. It is a day and a time to the minute in [zone], or with `allDay` the
     * day alone. [redact] masks the plugin's secrets.
     */
    internal fun todo(text: Any?, opts: Any?, zone: ZoneId, redact: (String) -> String = { it }): TodoStore.Fields {
        val said = words(TODO, "the text", text, MAX_TEXT, redact)
        val o = options(TODO, opts, TODO_OPTIONS)
        val tags = tags(o["tags"], redact)
        // The store keeps as many as a todo may have. A tag too many would be dropped without a word.
        val typed = TodoTags.split(TodoFields.oneLine(said)).tags
        require((tags + typed).distinct().size <= TodoTags.MAX) { "$TODO: a todo has at most ${TodoTags.MAX} tags\nA #tag in the text counts" }
        val due = o["due"]?.let { Instant.ofEpochMilli(millis(TODO, it, "due")).atZone(zone) }
        val allDay = flag(TODO, o, "allDay")
        require(due != null || !allDay) { "$TODO: allDay needs due\nThe day it is due, in seconds" }
        val kept = TodoFields.kept(
            TodoStore.Fields(""),
            TodoStore.Fields(
                text = said,
                description = o["description"]?.let { words(TODO, "description", it, MAX_LONG, redact) },
                dueDay = due?.toLocalDate(),
                dueTime = due?.toLocalTime()?.truncatedTo(ChronoUnit.MINUTES)?.takeIf { !allDay },
                pinned = flag(TODO, o, "pinned"),
                tags = tags,
            ),
        )
        require(kept.text.isNotEmpty()) { "$TODO: the todo has no text\nTags alone don't make one" }
        return kept
    }

    /** A note to add. */
    internal data class NewNote(val text: String, val pinned: Boolean)

    /** The note of `notes.add(text, opts)`: `title` is its first line, as in the Notes editor, and the text goes under it. */
    internal fun note(text: Any?, opts: Any?, redact: (String) -> String = { it }): NewNote {
        val body = words(NOTE, "the text", text, MAX_LONG, redact)
        val o = options(NOTE, opts, NOTE_OPTIONS)
        val title = o["title"]?.let { words(NOTE, "title", it, MAX_TEXT, redact) }.orEmpty()
        // Line breaks as the editor writes them, and none around the whole; a title is one line.
        val first = SharedNote.of(null, title)?.text.orEmpty()
        val rest = SharedNote.of(body)?.text.orEmpty()
        require(!NoteText.isBlank(first, rest)) { "$NOTE: the note is empty" }
        val whole = if (first.isEmpty()) rest else NoteText.join(first, rest)
        require(whole.length <= MAX_LONG) { tooLong(NOTE, "the note", MAX_LONG) }
        return NewNote(whole, flag(NOTE, o, "pinned"))
    }

    /** A reminder to add: [at] in milliseconds, and how it repeats, as [com.mtwabpin.kolahal.productivity.Reminder] has it. */
    internal data class NewReminder(val at: Long, val text: String, val rule: String? = null, val time: String? = null)

    /**
     * The reminder of `reminders.add(text, at, opts)` at [nowMs]. [time] is in seconds, still to come, and as far ahead
     * as `remind` allows. One that `repeats` first goes off on the first of its days at or after [time], at that time
     * of day, and never before [time]. It has no seconds, so a [time] with some counts as the next minute.
     */
    internal fun reminder(
        text: Any?,
        time: Any?,
        opts: Any?,
        nowMs: Long,
        zone: ZoneId,
        redact: (String) -> String = { it },
    ): NewReminder {
        // On one line, as `remind` reads a reminder's words.
        val said = ReminderPhrase.words(words(REMINDER, "the text", text, MAX_TEXT, redact)).joinToString(" ")
        require(said.isNotEmpty()) { "$REMINDER: the reminder has no text" }
        val at = Math.floorDiv(millis(REMINDER, time, "the time"), 1000L) * 1000
        require(at > nowMs) { "$REMINDER: that time has passed\nThe time is a moment, such as now plus 3600 seconds" }
        fun inReach(ms: Long) = require(ms - nowMs <= TimeSpec.MAX_DURATION_S * 1000) { "$REMINDER: that time is more than 100 years ahead" }
        inReach(at)
        val repeats = options(REMINDER, opts, REMINDER_OPTIONS)["repeats"] ?: return NewReminder(at, said)
        val start = Math.floorDiv(at + 59_999, 60_000L) * 60_000
        val local = LocalDateTime.ofInstant(Instant.ofEpochMilli(start), zone)
        val rule = (repeats as? String)?.let { rule(it, local) }
            ?: throw IllegalArgumentException("$REMINDER: repeats can't be read\nSuch as \"every day\", \"every weekday\", \"every mon,thu\", \"every month 15\" or \"every year 3 dec\"")
        // It gives the first of the rule's days after its "now". Just before the start, that can be the start itself.
        val due = checkNotNull(
            ReminderChoice.due(ReminderChoice.Time.At(local), ReminderChoice.Repeats.Rule(rule), local.minusNanos(1), nowMs, zone)
        ) { "$REMINDER: no time for $rule" }
        // Where the clock goes back, a time comes twice that night, and due has the first of the two. The start may be the second.
        val first = maxOf(due.at, start)
        inReach(first)
        return NewReminder(first, said, due.rule, due.time)
    }

    /**
     * How a reminder repeats, from the words `remind` takes (`every mon,thu`, [TimeSpec.parseRepeat]) or those that
     * `reminders.list` gives (`every Mon and Thu`, `on the 15th of every month`,
     * [com.mtwabpin.kolahal.productivity.Repeat.label]). `every` may be left out. A week, a month or a year alone repeats on
     * the day of [at]. Null when the words are none of these, or have a time of day: that is [at]'s.
     */
    internal fun rule(repeats: String, at: LocalDateTime): String? {
        val said = repeats.trim().lowercase(Locale.ROOT).removePrefix("every ").trim()
        if (said == "week") return ReminderChoice.rule(ReminderChoice.Repeats.Weekly, at.toLocalDate())
        val typed = said.replace(MONTHLY, "month $1").replace(YEARLY, "year ").replace(BETWEEN_DAYS, ",")
        // With the time after it, as ReminderChoice.words has it. A time of its own would leave one of the two unread.
        val clock = String.format(Locale.ROOT, "%02d:%02d", at.hour, at.minute)
        val words = listOf("every") + ReminderPhrase.words(typed) + clock
        val rule = TimeSpec.parseRepeat(words, at.toLocalDate().atTime(LocalTime.MIN))?.takeIf { it.consumed == words.size }?.rule
        // Monday to Friday by name are weekdays.
        return rule?.let { ReminderChoice.daysRule(ReminderChoice.daysOf(it)) ?: it }
    }

    private val MONTHLY = Regex("""^on the (\d+)\w* of every month$""")
    private val YEARLY = Regex("""^year on """)
    private val BETWEEN_DAYS = Regex("""\s*,\s*(?:and\s+)?|\s+and\s+""")

    /** [value], the [what] of [call], as the text to keep: no style marks, no secrets, and [max] characters at most. */
    private fun words(call: String, what: String, value: Any?, max: Int, redact: (String) -> String): String {
        val text = value as? String ?: throw IllegalArgumentException("$call: $what must be text")
        return redact(StyledText.strip(text)).also { require(it.length <= max) { tooLong(call, what, max) } }
    }

    private fun tooLong(call: String, what: String, max: Int) =
        String.format(Locale.ROOT, "%s: %s is over %,d characters", call, what, max)

    /** The `tags` of a todo, each as the app has it: lower case, without `#`. An empty Lua table arrives as a map. */
    private fun tags(value: Any?, redact: (String) -> String): List<String> {
        if (value == null || (value is Map<*, *> && value.isEmpty())) return emptyList()
        val list = value as? List<*> ?: throw IllegalArgumentException("$TODO: tags must be a list of words")
        return list.map { word ->
            (word as? String)?.let { TodoTags.of(redact(it)) } ?: throw IllegalArgumentException(
                "$TODO: '$word' can't be a tag\nA tag is a letter, then letters, digits, - and _, up to ${TodoTags.MAX_LENGTH} characters"
            )
        }.distinct()
    }

    /** [value], the [what] of [call], as milliseconds. */
    private fun millis(call: String, value: Any?, what: String): Long {
        val seconds = (value as? Number)?.toDouble()
            ?: throw IllegalArgumentException("$call: $what must be a number\nIt is in seconds, as every time in the API")
        return Fmt.millis(call, seconds, what)
    }

    /** The option [name], which is true or false, and false without it. */
    private fun flag(call: String, options: Map<*, *>, name: String): Boolean = when (val value = options[name]) {
        null -> false
        is Boolean -> value
        else -> throw IllegalArgumentException("$call: $name must be true or false")
    }

    /** The options table [opts] of [call]. A name that isn't in [known] is an error, so that a typo doesn't pass unseen. */
    private fun options(call: String, opts: Any?, known: List<String>): Map<*, *> {
        val map: Map<*, *> = when {
            // An empty table may arrive as a list.
            opts == null || (opts is List<*> && opts.isEmpty()) -> emptyMap<Any?, Any?>()
            opts is Map<*, *> -> opts
            else -> throw IllegalArgumentException("$call: its options must be a table/object\nOptions: ${known.joinToString()}")
        }
        val unknown = map.keys.map { it.toString() }.filter { it !in known }
        require(unknown.isEmpty()) { "$call: no option ${unknown.joinToString()}\nOptions: ${known.joinToString()}" }
        return map
    }
}
