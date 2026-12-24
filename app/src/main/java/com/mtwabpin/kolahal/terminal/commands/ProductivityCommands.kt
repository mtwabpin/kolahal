// LAST_UPDATED: [2026-12-25 Fri 03:41]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.AgendaList
import com.mtwabpin.kolahal.productivity.CanceledReminder
import com.mtwabpin.kolahal.productivity.ClockWords
import com.mtwabpin.kolahal.productivity.DayPlan
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.RemindPast
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderGroups
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.ReminderTarget
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.TimeSpec
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoFields
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.productivity.isItemText
import com.mtwabpin.kolahal.productivity.pickRef
import com.mtwabpin.kolahal.productivity.pickRefs
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.terminal.TodoActions
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import java.util.Locale

/**
 * The commands todo, note / notes, remind / reminders, timer, alarm / alarms, stopwatch and agenda.
 * They live outside [CommandProcessor], so the dispatcher needs only one line per command.
 */
class ProductivityCommands(context: Context, private val ui: TerminalUi) : CommandGroup(context) {
    private val conf = Config.get(context)
    private val todos = TodoStore.get(context)
    private val notes = NoteStore.get(context)
    private val reminders = ReminderStore.get(context)

    /** Runs [name], one of [com.mtwabpin.kolahal.commands.CommandCatalog.PRODUCTIVITY]. [rest] is the raw argument text. */
    fun run(name: String, rest: String) {
        when (name) {
            "todo" -> todo(rest)
            "note" -> if (rest.isBlank()) listNotes(null) else addNote(rest)
            "notes" -> notes(rest)
            "remind" -> remind(rest)
            "reminders" -> listReminders()
            "timer" -> timer(rest)
            "alarm" -> alarm(rest)
            "alarms" -> startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "stopwatch" -> {
                // Android has no stopwatch intent. The clock app's stopwatch is one tab away.
                startActivity(Intent(AlarmClock.ACTION_SHOW_TIMERS))
                info("Opened the clock app\nAndroid can't open its stopwatch directly")
            }

            "agenda" -> agenda(rest)
        }
    }


    private fun words(s: String) = s.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /**
     * The items of [list] that [refs] name (`notes rm 1 2`), as [pickRefs] picks them: all of them or none. Null, and it has
     * said so, when there is no word ([usage]) or one names nothing ([none], the start of what is said). [lists] shows them with their numbers.
     */
    private fun <T> picked(refs: List<String>, list: List<T>, usage: String, none: String, lists: String, id: (T) -> Long): List<T>? {
        val found = pickRefs(refs, list, id)
        if (refs.isNotEmpty() && found.missing == null) return found.items
        val said = if (refs.isEmpty()) "Usage: $usage" else "$none '${found.missing}'"
        error("$said\n'$lists' lists them with numbers", LogContext.of(LogContext.COPY to lists))
        return null
    }

    // ---- todo ----------------------------------------------------------------------------------

    private fun todo(rest: String) {
        val w = words(rest)
        val sub = w.firstOrNull()?.lowercase()
        val all = todos.all()
        fun none(ref: String) = error("No todo '$ref'\n'todo' lists them with numbers", LogContext.of(LogContext.COPY to "todo"))
        fun pick(): Todo? = pickRef(w.getOrNull(1), all) { it.id }.also { if (it == null) none(w.getOrNull(1).orEmpty()) }
        // `todo done 1 2`: every one named, or none of them when one isn't there.
        fun pickAll(): List<Todo>? = pickRefs(w.drop(1), all) { it.id }.let { picked ->
            picked.missing?.let(::none)
            picked.items.takeIf { picked.missing == null }
        }
        // A word alone is a subcommand. With more words after it, it is the todo text (`todo clear out the garage`), and
        // so is one that takes a number, with words that are none (`todo pin up the poster`).
        // A tag alone (`todo #work`) lists the todos tagged so.
        if (w.size == 1 && sub != null && TodoTags.isTyped(sub)) return listTodos(all, includeDone = false, tag = TodoTags.of(sub))
        if (sub in TODO_NUMBERED && isItemText(w, more = sub in TODO_NUMBER_AND_MORE)) return addTodo(rest.trim())
        when (sub) {
            null -> listTodos(all, includeDone = false)
            "ls", "list" -> if (w.size == 1) listTodos(
                all,
                includeDone = false
            ) else addTodo(rest.trim())

            "all" -> if (w.size == 1) listTodos(all, includeDone = true) else addTodo(rest.trim())
            "add" -> addTodo(rest.trim().substringAfter(' ', "").trim())
            "done", "undo", "toggle" -> {
                if (w.size < 2) return error("Usage: todo $sub <n> …")
                val picked = pickAll() ?: return
                // One is put back with a tap on its line. Several have one Undo.
                val was = if (picked.size > 1) picked.mapNotNull { todos.peek(it.id) } else emptyList()
                picked.forEach { t ->
                    val done = when (sub) {
                        "done" -> true
                        "toggle" -> !t.done
                        else -> false
                    }
                    todos.setDone(t.id, done)
                    todoLine(t.copy(done = done), null, info = true)
                }
                if (was.isNotEmpty()) ui.offerUndo("${was.size} todos ${if (sub == "toggle") "changed" else TodoActions.ticked(sub == "done").lowercase()}") {
                    todos.restore(was)
                }
            }

            "rm", "remove", "delete" -> {
                if (w.size < 2) return error("Usage: todo rm <n> …")
                val gone = (pickAll() ?: return).mapNotNull { t -> todos.take(t.id)?.also { info("Removed todo: ${t.text}") } }
                if (gone.isNotEmpty()) ui.offerUndo(if (gone.size == 1) "Deleted todo" else "Deleted ${gone.size} todos") { todos.restore(gone) }
            }

            "edit" -> {
                if (w.size < 3) return error("Usage: todo edit <n> <new text>")
                val t = pick() ?: return
                // A tag typed in the new text is added to the todo's.
                val typed = TodoTags.split(rest.trim().substringAfter(' ').trim().substringAfter(' ').trim())
                if (typed.text.isBlank()) return error("Usage: todo edit <n> <new text>")
                val tags = TodoTags.merged(t.tags, typed.tags)
                todos.edit(t.id, typed.text)
                if (tags != t.tags) todos.setTags(t.id, tags)
                todoLine(t.copy(text = typed.text, tags = tags), null, info = true)
            }

            "due" -> {
                if (w.size < 3) return error(DUE_USAGE)
                val t = pick() ?: return
                val spec = w.drop(2)
                if (spec.size == 1 && spec[0].lowercase() == "none") {
                    todos.setDue(t.id, null, null)
                    return todoLine(t.copy(dueDay = null, dueTime = null, remind = false), null, info = true)
                }
                val due = TimeSpec.parseDue(spec, LocalDateTime.now())?.takeIf { it.consumed == spec.size }
                    ?: return error(DUE_USAGE)
                todos.setDue(t.id, due.day, due.time)
                val now = t.copy(dueDay = due.day, dueTime = due.time, remind = t.remind && due.time != null)
                todoLine(now, null, info = true)
                // Its Remind me moved to a time that has passed: say that none goes off. A done one has none.
                val passed = TodoFields.remindPassed(
                    TodoFields.fieldsOf(t),
                    TodoFields.fieldsOf(now),
                    System.currentTimeMillis(),
                    ZoneId.systemDefault(),
                )
                if (passed && !t.done) info(TodoActions.PASSED)
            }

            "pin", "unpin" -> {
                if (w.size < 2) return error("Usage: todo $sub <n> …")
                val pin = sub == "pin"
                pickAll()?.forEach { t ->
                    todos.setPinned(t.id, pin)
                    info((if (pin) "Pinned to the top: " else if (t.pinned) "Unpinned: " else "Not pinned: ") + t.text)
                }
            }

            "tag", "untag" -> {
                if (w.size < 3) return error("Usage: todo $sub <n> <tag>")
                val t = pick() ?: return
                val named = w.drop(2).map { it to TodoTags.of(it) }
                named.firstOrNull { it.second == null }?.let { (word, _) ->
                    return error("Not a tag: '$word'\n$TAG_RULE")
                }
                val given = named.mapNotNull { it.second }.distinct()
                if (sub == "untag" && given.none(t.tags::contains)) return error("Todo ${w[1]} has no tag ${TodoTags.words(given)}")
                val tags = if (sub == "tag") TodoTags.merged(t.tags, given) else t.tags - given.toSet()
                if (sub == "tag" && t.tags.size + given.count { it !in t.tags } > TodoTags.MAX) {
                    return error("A todo has at most ${TodoTags.MAX} tags\n'todo untag ${w[1]} <tag>' takes one away")
                }
                todos.setTags(t.id, tags)
                todoLine(t.copy(tags = tags), null, info = true)
            }

            "clear" -> if (w.size > 1) addTodo(rest.trim()) else {
                val gone = todos.takeDone()
                if (gone.isEmpty()) return info("No finished todos to clear")
                info("Cleared ${gone.size} finished todo${if (gone.size == 1) "" else "s"}")
                ui.offerUndo(TodoActions.deletedFinished(gone.size)) { todos.restore(gone) }
            }

            else -> addTodo(rest.trim())
        }
    }

    /**
     * Adds the todo [typed]: its text, its tags typed in it (`#home`, [TodoTags.split]), and its due day
     * when it ends with `due <when>` ([TodoDue.split]): `todo add Pay rent #home due fri`.
     */
    private fun addTodo(typed: String) {
        val tagged = TodoTags.split(typed)
        val (text, due) = TodoDue.split(tagged.text, LocalDateTime.now())
        if (text.isBlank()) return error("Usage: todo add <text> [#tag] [due <when>]")
        val id = todos.add(text, dueDay = due?.day, dueTime = due?.time, tags = tagged.tags)
        val all = todos.all()
        val pos = all.indexOfFirst { it.id == id } + 1
        todoLine(
            all.firstOrNull { it.id == id } ?: Todo(id, text, false, dueDay = due?.day, dueTime = due?.time, tags = tagged.tags),
            pos,
            info = true,
        )
        info("${all.count { !it.done }} open")
    }

    /**
     * Lists the open todos, with [includeDone] the done ones too, each numbered by its place in the
     * whole list, so `todo done 3` ticks the one shown as 3. With a [tag] (`todo #work`), only those
     * tagged so, and the count under them is theirs.
     */
    private fun listTodos(all: List<Todo>, includeDone: Boolean, tag: String? = null) {
        if (tag != null) return listTagged(all, tag)
        val shown = if (includeDone) all else all.filter { !it.done }
        val doneCount = all.count { it.done }
        if (shown.isEmpty()) {
            return info(
                if (all.isEmpty()) "No todos\n'todo <text>' adds one"
                else "Nothing open, $doneCount done\n'todo all' shows them\n'todo clear' removes them"
            )
        }
        shown.forEach { t -> todoLine(t, all.indexOf(t) + 1) }
        info(
            "${all.size - doneCount} open" + (if (doneCount > 0) ", $doneCount done" else "") +
                    "\nTap one to toggle it, long-press to edit or delete" +
                    if (doneCount > 0 && includeDone) "\n'todo clear' removes the done ones" else ""
        )
    }

    /** `todo #work`: the open todos tagged [tag], numbered by their places in the whole list, and how many there are. */
    private fun listTagged(all: List<Todo>, tag: String) {
        val tagged = TodoTags.filter(all, tag)
        val shown = tagged.filter { !it.done }
        if (shown.isEmpty()) {
            return info(
                if (tagged.isEmpty()) "No todos tagged #$tag\n'todo <text> #$tag' adds one"
                else "Nothing open tagged #$tag, ${tagged.size} done"
            )
        }
        shown.forEach { t -> todoLine(t, all.indexOf(t) + 1) }
        info("${shown.size} open tagged #$tag")
    }

    /**
     * Prints one todo. A tap toggles it. The tap uses the id, so the line stays correct after the list
     * changes. An open todo with a due day has its chip's words after it, and its tags before them:
     * "[ ] Pay rent #home · Tomorrow".
     */
    private fun todoLine(t: Todo, pos: Int?, info: Boolean = false) {
        val due = if (t.done) null else TodoDue.words(t, LocalDate.now(), conf[Keys.CLOCK_24H])
        val text = (if (pos != null) "${
            pos.toString().padStart(2)
        }. " else "") + (if (t.done) "[x] " else "[ ] ") + t.text +
                (if (t.tags.isEmpty()) "" else " " + TodoTags.words(t.tags)) + due?.let { " · $it" }.orEmpty()
        val ctx = todoCtx(t) + LogContext.ALIGNED
        if (info) info(text, ctx) else out(text, ctx)
    }

    private fun todoCtx(t: Todo) = LogContext.of(
        LogContext.RUN to "todo toggle #${t.id}",
        LogContext.TODO to t.id.toString(),
        LogContext.TODO_DONE to if (t.done) "1" else "0",
        LogContext.COPY to t.text,
    )

    // ---- notes ---------------------------------------------------------------------------------

    private fun addNote(text: String) {
        if (text.isBlank()) return usage("note")
        val id = notes.add(text.trim())
        // A tap opens it in the Notes screen's editor; a list's lines copy their note.
        info("Note saved", noteCtx(id, text.trim()) + mapOf(LogContext.OPEN_NOTE to id.toString()))
    }

    private fun notes(rest: String) {
        val w = words(rest)
        when (w.firstOrNull()?.lowercase()) {
            null, "ls", "list" -> listNotes(null)
            "grep", "find", "search" -> {
                val q = rest.trim().substringAfter(' ', "").trim()
                if (q.isEmpty()) return error("Usage: notes grep <text>")
                listNotes(q)
            }

            "rm", "remove", "delete" -> {
                val gone = picked(w.drop(1), notes.all(), "notes rm <n> …", "No note", "notes") { it.id } ?: return
                gone.forEach { n ->
                    notes.remove(n.id)
                    info("Removed note: ${n.text}")
                }
                ui.offerUndo(if (gone.size == 1) "Deleted note" else "Deleted ${gone.size} notes") { gone.forEach(notes::restore) }
            }

            "add" -> addNote(rest.trim().substringAfter(' ', ""))
            // `notes milk`: the notes with that text.
            else -> if (Lab.has(Lab.Feature.ANSWERS)) listNotes(rest.trim()) else error("Usage: notes [grep <text>|rm <n>]\n'note <text>' adds one")
        }
    }

    private fun listNotes(query: String?) {
        val all = notes.all()
        if (all.isEmpty()) return info("No notes\n'note <text>' saves one")
        val fmt = DateTimeFormatter.ofPattern(
            if (conf[Keys.CLOCK_24H]) "d MMM HH:mm" else "d MMM h:mm a",
            Locale.getDefault()
        )
        val zone = ZoneId.systemDefault()
        var shown = 0
        all.forEachIndexed { i, n ->
            if (query != null && !n.text.contains(query, ignoreCase = true)) return@forEachIndexed
            shown++
            out(
                "${(i + 1).toString().padStart(2)}. ${n.text}",
                // An item each: a long note wraps over several lines.
                noteCtx(
                    n.id,
                    n.text
                ) + mapOf(
                    // A pinned note is listed first ([NoteStore.all]), and says so.
                    LogContext.DESC to (if (n.pinned) "pinned, " else "") + fmt.format(
                        Instant.ofEpochMilli(n.updated).atZone(zone)
                    )
                ) + LogContext.ALIGNED + LogContext.ITEM,
            )
        }
        info(
            if (query != null && shown == 0) "No note contains '$query'"
            else "$shown note${if (shown == 1) "" else "s"}\nTap one to copy it\n'notes rm <n>' removes one"
        )
    }

    private fun noteCtx(id: Long, text: String) =
        LogContext.of(LogContext.NOTE to id.toString(), LogContext.COPY to text)

    // ---- reminders -----------------------------------------------------------------------------

    private fun remind(rest: String) {
        var w = words(rest)
        // `--yes` comes from a tap on the question below, or from a user who typed it on purpose.
        val confirmed = w.firstOrNull()?.lowercase() == "--yes"
        if (confirmed) w = w.drop(1)
        // `past` alone, or with clear or rm, is the history; with other words, it starts a reminder's text.
        when (val past = RemindPast.of(w)) {
            null -> Unit
            RemindPast.List -> return listPast()
            RemindPast.Clear -> {
                val gone = reminders.clearPast()
                if (gone.isEmpty()) return info("No past reminders to clear")
                val said = "Cleared ${gone.size} past reminder${if (gone.size == 1) "" else "s"}"
                info(said)
                return ui.offerUndo(said) { reminders.putBack(gone) }
            }

            is RemindPast.Remove -> {
                val named = picked(past.refs, reminders.past(), "remind past rm <n> …", "No past reminder", "remind past") { it.id } ?: return
                val gone = named.mapNotNull { p ->
                    reminders.removePast(p.id)?.also { info("Removed from history: ${p.text}", LogContext(ReminderTarget.mark(p.opens))) }
                }
                if (gone.isEmpty()) return
                return ui.offerUndo(if (gone.size == 1) "Removed from history" else "Removed ${gone.size} from history") { reminders.putBack(gone) }
            }
        }
        val sub = w.firstOrNull()?.lowercase()
        when {
            sub == null || (w.size == 1 && (sub == "ls" || sub == "list")) -> return listReminders()
            // With words that are no number and a time, it is a reminder: `remind cancel the gym at 6pm`.
            sub in REMIND_CANCEL && !(isItemText(w) && hasTime(w)) -> {
                val named = picked(w.drop(1), reminders.all(), "remind rm <n> …", "No reminder", "reminders") { it.id } ?: return
                val gone = named.mapNotNull { r ->
                    CanceledReminder.cancel(context, r.id)
                        ?.also { info("Canceled reminder: ${r.text}", LogContext(ReminderTarget.mark(r.opens))) }
                }
                if (gone.isNotEmpty()) ui.offerUndo(if (gone.size == 1) "Canceled reminder" else "Canceled ${gone.size} reminders") {
                    gone.forEach { it.putBack(context) }
                }
                return
            }
        }
        // `remind me to call mom at 6pm`, as people say it.
        w = ReminderPhrase.withoutMe(w)
        val zone = ZoneId.systemDefault()
        val nowMs = System.currentTimeMillis()
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone)
        // The Reminders window (`gui reminders`) reads its field the same way.
        val read = ReminderPhrase.read(w, now, nowMs, zone)
        if (read is ReminderPhrase.Bad) return error(read.message)
        val (due, text) = read as ReminderPhrase.Good
        // For a time in the small hours, ask first. A duration (like 10m) is clearly meant, so don't ask.
        val opens = madeFrom(text)
        val personal = LogContext(ReminderTarget.mark(opens))
        if (!personal.isEmpty) logs.markPersonal()
        if (!confirmed && due.askFirst) return askAboutTheSmallHours(w, due, text, now, personal)
        val at = due.at
        // The user can tap the question twice, so don't add the same reminder again.
        if (confirmed && reminders.all()
                .any { it.at == at && it.text == text && it.repeat == due.rule }
        ) return info("Already set: $text", personal)
        val r = reminders.add(at, text, due.rule, due.time, opens)
        ReminderScheduler.schedule(context, r)
        info(
            "Reminder set: $text\n${ReminderPhrase.said(due, System.currentTimeMillis(), zone, conf[Keys.CLOCK_24H])}",
            reminderCtx(r),
        )
        if (!Notifier.canPost(context, Notifier.CHANNEL_REMINDERS)) {
            fix(
                "Notifications are off\nThe reminder will only appear in the log\nTap to allow them",
                "allow send-notifications"
            )
        }
        if (!ReminderScheduler.canBeExact(context)) {
            info(
                "Exact alarms are off\nThe reminder may be up to an hour late\nTap to allow them",
                LogContext.of(LogContext.RUN to "allow alarms")
            )
        }
    }

    /** Whether the words [w] after `remind` have a time, first or last. */
    private fun hasTime(w: List<String>): Boolean {
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        return ReminderPhrase.find(w, LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone), now, zone) != null
    }

    /**
     * Says how the time was read, but sets nothing. The user sets the reminder with a tap: on this
     * reading, or on the other reading if there is one.
     */
    private fun askAboutTheSmallHours(
        w: List<String>,
        due: ReminderPhrase.When,
        text: String,
        now: LocalDateTime,
        personal: LogContext,
    ) {
        fun label(at: LocalDateTime) =
            whenLabel(at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())

        val then = due.rule?.let { ", then ${Repeat.label(it)}" }.orEmpty()
        info("Not set yet: $text\n${label(due.local).replaceFirstChar { it.uppercase() }} is before 6 AM", personal)
        val words =
            if (due.rule != null) w.joinToString(" ") else TimeSpec.exactWords(due.local, text)
        info(
            "Tap to set it for ${label(due.local)}$then",
            personal + mapOf(LogContext.RUN to "remind --yes $words")
        )
        // Only for a time that comes first: the other reading moves its last word to the start of the text.
        if (due.from == 0) TimeSpec.otherReading(w, due.consumed, now)?.let {
            info(
                "Or tap to set it for ${label(it.at)}: ${it.text}",
                personal + mapOf(
                    LogContext.RUN to "remind --yes ${
                        TimeSpec.exactWords(
                            it.at,
                            it.text
                        )
                    }"
                )
            )
        }
    }

    private fun listReminders() {
        val all = reminders.all()
        if (all.isEmpty()) return info("No reminders\nFor example: remind 10m tea\nremind tomorrow 9:00 call mom\nremind every mon 19:00 bins")
        val nowMs = System.currentTimeMillis()
        all.forEachIndexed { i, r ->
            out(
                "${(i + 1).toString().padStart(2)}. ${r.text}",
                reminderCtx(r) + mapOf(
                    LogContext.DESC to "${whenLabel(r.at)} · in ${
                        TimeSpec.formatDuration(
                            ((r.at - nowMs) / 1000).coerceAtLeast(
                                0
                            )
                        )
                    }" +
                            r.repeat?.let { " · ${Repeat.label(it)}" }.orEmpty(),
                ) + LogContext.ALIGNED + LogContext.ITEM,
            )
        }
        info("Tap one to put 'remind rm' in the prompt\nOr long-press it → Cancel reminder")
    }

    /**
     * `remind past`: the reminders that went off, the last one first, numbered as `remind past rm`
     * takes them, each with when it went off ("Today 09:00"), as `reminders` lists the pending ones.
     * A tap puts `remind 10m <text>` in the prompt, as the line a reminder writes when it goes off
     * does; a long press offers Remove from history. All of them: the history is kept until it is
     * deleted, as notes are, and listed whole as `notes` lists them.
     */
    private fun listPast() {
        val all = reminders.past()
        if (all.isEmpty()) return info("No past reminders\nA reminder that went off once is kept here")
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val clock24 = conf[Keys.CLOCK_24H]
        all.forEachIndexed { i, p ->
            out(
                "${(i + 1).toString().padStart(2)}. ${p.text}",
                LogContext.of(
                    LogContext.COMMAND to RemindPast.again(p),
                    LogContext.PAST_REMINDER to p.id.toString(),
                    LogContext.COPY to p.text,
                ) + ReminderTarget.mark(p.opens) + mapOf(
                    LogContext.DESC to ReminderGroups.pastLabel(p.at, nowMs, zone, clock24),
                ) + LogContext.ALIGNED + LogContext.ITEM,
            )
        }
        info(
            "${all.size} past reminder${if (all.size == 1) "" else "s"}\n" +
                    "Tap one to put 'remind 10m' in the prompt\nOr long-press it → Remove from history\n" +
                    "'remind past clear' clears them"
        )
    }

    private fun reminderCtx(r: Reminder) = LogContext.of(
        LogContext.REMINDER to r.id.toString(),
        LogContext.COPY to r.text,
    ) + ReminderTarget.mark(r.opens)

    /**
     * What a reminder with this [text] kept of the line it was made from, when that line was somebody's words: a tap on
     * the line of one that went off puts it in the prompt again, and it is still theirs. Null for any other text.
     */
    private fun madeFrom(text: String): LogContext? =
        (reminders.all().map { it.text to it.opens } + reminders.past().map { it.text to it.opens })
            .firstOrNull { (t, opens) -> t == text && ReminderTarget.ofPeople(opens) }?.second

    /** A reminder's time as [TimeFormats.whenLabel] says it: "18:30", "tomorrow 09:00", "Fri 23 Oct 08:00". */
    private fun whenLabel(at: Long): String = TimeFormats.whenLabel(
        at,
        System.currentTimeMillis(),
        ZoneId.systemDefault(),
        conf[Keys.CLOCK_24H]
    )

    // ---- clock app -----------------------------------------------------------------------------

    private fun timer(rest: String) {
        val w = words(rest)
        if (w.isEmpty()) return startActivity(Intent(AlarmClock.ACTION_SHOW_TIMERS))
        val (seconds, label) = ClockWords.timer(w)
            ?: return error("Usage: timer <5m|1h30m|90s|25> [label]")
        if (seconds > 86_400) return error("Timers can be at most 24h")
        val intent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds.toInt())
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        if (label.isNotEmpty()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        startActivity(intent)
        info("Timer ${TimeSpec.formatDuration(seconds)}" + if (label.isNotEmpty()) " — $label" else "")
    }

    private fun alarm(rest: String) {
        val w = words(rest)
        if (w.isEmpty()) return startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
        val now = LocalDateTime.now()
        val (time, rule, label) = when (val read = ClockWords.alarm(w, now)) {
            is ClockWords.Alarm.At -> read
            // The clock app takes a time, and days that repeat, but not one day: a reminder does.
            is ClockWords.Alarm.OtherDay -> return fix(
                "The clock app can't be given a day\nTap to set a reminder for ${
                    whenLabel(read.at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli())
                }",
                "remind --yes ${TimeSpec.exactWords(read.at, read.label.ifEmpty { "Alarm" })}"
            )

            is ClockWords.Alarm.Passed -> return error("${read.time} has passed today")
            null -> return error("Usage: alarm <HH:MM|7am> [label]")
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, time.hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, time.minute)
        // Calendar counts the days from Sunday, 1.
        if (rule != null) intent.putExtra(
            AlarmClock.EXTRA_DAYS,
            ReminderChoice.daysOf(rule).mapTo(ArrayList()) { it.value % 7 + Calendar.SUNDAY }
        )
        if (label.isNotEmpty()) intent.putExtra(AlarmClock.EXTRA_MESSAGE, label)
        startActivity(intent)
        info(
            "Alarm ${
                String.format(
                    Locale.ROOT,
                    "%02d:%02d",
                    time.hour,
                    time.minute
                )
            }" + (if (rule != null) " ${Repeat.label(rule)}" else "") + if (label.isNotEmpty()) " — $label" else ""
        )
    }

    // ---- agenda --------------------------------------------------------------------------------

    /**
     * The events of the next days, and with Lab's switch the reminders and todos among them, in the order
     * [DayPlan.group] gives them. Without calendar access the reminders and todos show, and a line after them asks for it. With none of
     * those either, or with them turned off (`agenda.todos`), the ask is all there is.
     */
    private fun agenda(rest: String) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val (from, days) = Agenda.daysOf(words(rest), today, DEFAULT_AGENDA_DAYS)
            ?: return error("Usage: agenda [<days>|<day>]\nDay: tomorrow, fri, 14 march, week, next week or weekend")
        val allowed = Agenda.hasPermission(context)
        val plans = Lab.has(Lab.Feature.AGENDA) && conf[Keys.AGENDA_PLANS]
        val grouped = DayPlan.group(
            if (allowed) Agenda.query(context, from, days, zone) else emptyList(),
            if (plans) reminders.all() else emptyList(),
            if (plans) todos.open() else emptyList(),
            zone,
            System.currentTimeMillis(),
            days,
            from,
        )
        if (!allowed && grouped.isEmpty()) {
            return fix("Agenda needs calendar access\nTap to allow it", "allow calendar")
        }
        if (grouped.isEmpty()) {
            val day = TimeFormats.dayFormat()
            return info(
                when {
                    from == today && days == 1 -> "Nothing left on your calendar today"
                    from == today -> "Nothing on your calendar in the next $days days"
                    days > 1 -> "Nothing on your calendar from ${day.format(from)} to ${day.format(from.plusDays(days - 1L))}"
                    from == today.plusDays(1) -> "Nothing on your calendar tomorrow"
                    else -> "Nothing on your calendar on ${day.format(from)}"
                }
            )
        }
        val is24h = conf[Keys.CLOCK_24H]
        val timeFmt = TimeFormats.clockFormat(is24h)
        val dayFmt = TimeFormats.dayFormat()
        fun span(e: AgendaEvent): String {
            val b = timeFmt.format(Instant.ofEpochMilli(e.begin).atZone(zone))
            val en = timeFmt.format(Instant.ofEpochMilli(e.end).atZone(zone))
            return if (e.end <= e.begin) b else "$b–$en"
        }

        fun time(item: DayPlan.Item): String = when (item) {
            is DayPlan.Event -> if (item.event.allDay) AgendaList.ALL_DAY else span(item.event)
            is DayPlan.Remind -> timeFmt.format(Instant.ofEpochMilli(item.at).atZone(zone))
            is DayPlan.Task -> AgendaList.todoTime(item, is24h)
        }

        // At least as wide as "All day", so the titles line up from one day to the next.
        val width = maxOf(7, grouped.flatMap { it.second }.maxOf { time(it).length })
        grouped.forEach { (day, items) ->
            val label = when (day) {
                today -> "Today · "
                today.plusDays(1) -> "Tomorrow · "
                else -> ""
            } + dayFmt.format(day)
            // A gap above each day; what is in it is one line each, close together.
            info(label, LogContext(LogContext.ITEM))
            items.forEach { item ->
                val start = time(item).padEnd(width) + "  "
                when (item) {
                    is DayPlan.Event -> item.event.let { e ->
                        out(
                            start + e.title,
                            LogContext.of(
                                LogContext.EVENT to e.id.toString(),
                                LogContext.BEGIN to e.begin.toString(),
                                LogContext.END to e.end.toString(),
                                LogContext.COPY to e.title,
                            ) + LogContext.ALIGNED,
                        )
                    }
                    is DayPlan.Remind -> out(start + "Reminder: " + item.reminder.text, reminderCtx(item.reminder) + LogContext.ALIGNED)
                    is DayPlan.Task -> agendaTodo(start, item, today, is24h)
                }
            }
        }
        if (!allowed) info(
            "Calendar events need calendar access\nTap to allow it",
            LogContext.of(LogContext.RUN to "allow calendar") + LogContext.ITEM
        )
    }

    /** A todo's line in the agenda after its time ([start]): as `todo` writes it, and a tap ticks it the same. The day is said only once it is overdue. */
    private fun agendaTodo(start: String, task: DayPlan.Task, today: LocalDate, clock24: Boolean) {
        val t = task.todo
        val due = if (task.overdue) TodoDue.words(t, today, clock24) else null
        out(
            start + "[ ] " + t.text + (if (t.tags.isEmpty()) "" else " " + TodoTags.words(t.tags)) + due?.let { " · $it" }.orEmpty(),
            todoCtx(t) + LogContext.ALIGNED
        )
    }

    companion object {
        const val DEFAULT_AGENDA_DAYS = 3

        /** Opens one calendar instance in the calendar app. */
        fun eventIntent(ctx: LogContext): Intent? {
            val id = ctx.values[LogContext.EVENT]?.toLongOrNull() ?: return null
            return Intent(Intent.ACTION_VIEW, Agenda.eventUri(id)).apply {
                ctx.values[LogContext.BEGIN]?.toLongOrNull()
                    ?.let { putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, it) }
                ctx.values[LogContext.END]?.toLongOrNull()
                    ?.let { putExtra(CalendarContract.EXTRA_EVENT_END_TIME, it) }
            }
        }

        val TODO_SUBCOMMANDS = listOf("add", "done", "undo", "edit", "due", "pin", "unpin", "tag", "untag", "rm", "all", "clear")

        /**
         * The `todo` subcommands that name a todo by its number (`todo pin 3`), with their other
         * spellings. Every one of [TODO_SUBCOMMANDS] but add, all and clear is here.
         */
        val TODO_NUMBERED = listOf("done", "undo", "toggle", "edit", "due", "pin", "unpin", "tag", "untag", "rm", "remove", "delete")

        /** Those of [TODO_NUMBERED] that take more after the number (`todo due 3 fri`). */
        private val TODO_NUMBER_AND_MORE = setOf("edit", "due", "tag", "untag")

        /** The words that cancel a reminder by its number (`remind rm 2`). */
        private val REMIND_CANCEL = setOf("rm", "cancel", "remove")

        /** The `notes` subcommands that name a note by its number, with their other spellings. */
        val NOTES_NUMBERED = listOf("rm", "remove", "delete")

        /** The `remind` subcommands that name a reminder by its number (`remind rm 2`, `remind past rm 2`). */
        val REMIND_NUMBERED = listOf("rm", "cancel", "remove", "past rm", "past remove")

        /** What makes a tag, said under a word that is none; `feed tag` says it too. */
        internal const val TAG_RULE = "A tag starts with a letter: letters, digits, - and _, up to 24"

        /** What `todo due` says when its words are not a todo and a day. */
        private const val DUE_USAGE =
            "Usage: todo due <n> <when|none>\nWhen: today, tomorrow, fri, 19 dec or 19 dec 18:30\n'none' takes the date away"
        val NOTES_SUBCOMMANDS = listOf("grep", "rm")
    }
}
