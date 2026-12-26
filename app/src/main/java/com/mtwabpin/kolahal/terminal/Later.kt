// LAST_UPDATED: [2026-12-26 Sat 09:45]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.ProfileMemory
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.notifications.NotifFormat
import com.mtwabpin.kolahal.productivity.ReminderChoice
import com.mtwabpin.kolahal.productivity.ReminderChoice.TimeChip
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderScheduler
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.ReminderTarget
import com.mtwabpin.kolahal.productivity.TodoStore
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Which lines Remind me… is for, and what it takes from one. Pure, so it is tested on the JVM (LaterTest). */
object Later {
    /** What a line is about when it has actions of its own, or a time of its own already: Remind me… isn't for those. */
    private val OTHERS = setOf(
        LogContext.APPS, LogContext.TODO, LogContext.REMINDER, LogContext.PAST_REMINDER, LogContext.NOTE, LogContext.OPEN_NOTE,
        LogContext.EVENT, LogContext.PHONE, LogContext.ACTIVITY, LogContext.SHORTCUT, LogContext.RUN,
    )

    /**
     * Whether [entry] is something to come back to: a notification, a feed's line, a link or a result. Not a command's
     * echo, an error, a word from Kolahal, a line that only fills the prompt, or an app in a list.
     */
    fun offered(entry: LogEntry): Boolean {
        val ctx = entry.ctx
        val from = ctx.url != null || KolahalNotificationListener.CTX_KEY in ctx.values
        return entry.id >= 0 && (entry.kind == LogKind.OUTPUT || entry.kind == LogKind.SCRIPT) &&
                OTHERS.none { it in ctx.values } && (ctx.command == null || ctx.url != null) &&
                (from || ctx.pkg == null || entry.kind == LogKind.SCRIPT) && text(entry).isNotEmpty()
    }

    /** [entry]'s text as a reminder or a todo holds it: one plain line, cut where it is very long. */
    fun text(entry: LogEntry): String = NotifFormat.line(null, StyledText.plain(entry.text))

    /** The times offered at [now], of those the Reminders page has: This evening only while it is ahead. */
    fun chips(now: LocalDateTime): List<TimeChip> = ReminderChoice.chips(now) - TimeChip.IN_15_MIN
}

/**
 * Remind me… in a line's long-press sheet. It opens a sheet of its own ([UiEvent.RemindOfLine]) to choose when: in an hour,
 * this evening, tomorrow or at a time you pick; or a todo of the line instead. The reminder keeps the line's text and what a
 * tap on the line opens ([ReminderTarget]). What was set is in the log, and Undo takes both away.
 */
internal class LineLater(private val context: Context, private val host: LogLineActions.Host) {
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)

    /**
     * Remind me… for [entry], none when it isn't for it ([Later.offered]). A private space's line has none either: its text
     * would show on the Reminders page while the space is locked.
     */
    fun actions(entry: LogEntry): List<LogAction> {
        if (!Later.offered(entry)) return emptyList()
        entry.ctx.userSerial?.let { if (ProfileMemory.privateCheck(context)(it)) return emptyList() }
        return listOf(LogAction("Remind me…", icon = ActionIcon.Drawable(R.drawable.ic_schedule), place = LogLineActions.LINE) {
            host.emit(UiEvent.RemindOfLine(Later.text(entry), choices(entry)))
        })
    }

    /** The rows of its sheet: the times, one you pick, and Add to todos last. */
    private fun choices(entry: LogEntry): List<LogAction> {
        val clock24 = config[Keys.CLOCK_24H]
        return Later.chips(LocalDateTime.now()).map { chip ->
            LogAction(ReminderChoice.label(chip, clock24), icon = ActionIcon.Drawable(R.drawable.ic_schedule)) {
                // From the tap on: the sheet may have been open for a while.
                remind(entry, ReminderChoice.time(chip, LocalDateTime.now()), ReminderChoice.Repeats.Once)
            }
        } + LogAction("Pick a day and time…", icon = ActionIcon.Drawable(R.drawable.ic_calendar)) {
            host.pickTime { at, repeats -> remind(entry, ReminderChoice.Time.At(at), repeats) }
        } + LogAction("Add to todos", icon = ActionIcon.Drawable(R.drawable.ic_checklist)) { todo(entry) }
    }

    private fun remind(entry: LogEntry, time: ReminderChoice.Time?, repeats: ReminderChoice.Repeats) = host.io {
        val nowMs = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val now = LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMs), zone)
        val due = time?.let { ReminderChoice.due(it, repeats, now, nowMs, zone) }
        if (due == null) {
            logs.add(LogKind.ERROR, "That time has passed\nNo reminder was set")
            return@io
        }
        set(entry, due, nowMs, zone)
    }

    private fun set(entry: LogEntry, due: ReminderPhrase.When, nowMs: Long, zone: ZoneId) {
        val text = Later.text(entry)
        val store = ReminderStore.get(context)
        val r = saving("Couldn't save the reminder") {
            store.add(due.at, text, due.rule, due.time, ReminderTarget.of(entry.ctx, entry.source))
        } ?: return
        ReminderScheduler.schedule(context, r)
        val line = logs.add(
            LogKind.INFO, "Reminder set: $text\n${ReminderPhrase.said(due, nowMs, zone, config[Keys.CLOCK_24H])}",
            ctx = said(entry, LogContext.REMINDER to r.id.toString(), text),
        )
        ReminderScheduler.offNotice(context)?.let { logs.add(LogKind.INFO, it) }
        host.offerUndo("Reminder set") {
            store.remove(r.id)
            ReminderScheduler.cancel(context, r.id)
            logs.delete(line)
        }
    }

    /** The line's text as a todo, with its link in the description, where a tap opens it. */
    private fun todo(entry: LogEntry) = host.io {
        val text = Later.text(entry)
        val todos = TodoStore.get(context)
        val id = saving("Couldn't save the todo") { todos.add(text, description = ReminderTarget.of(entry.ctx)?.url) } ?: return@io
        val line = logs.add(LogKind.INFO, "Todo added: $text", ctx = said(entry, LogContext.TODO to id.toString(), text))
        host.offerUndo("Todo added") {
            todos.remove(id)
            logs.delete(line)
        }
    }

    /** The context of what the log says about [entry]: somebody's words stay out of backups there too ([LogContext.PERSONAL]). */
    private fun said(entry: LogEntry, about: Pair<String, String>, text: String) = LogContext.of(
        about,
        LogContext.COPY to text,
        LogContext.PERSONAL to if (entry.ctx.ofPeople(entry.source)) "1" else null,
    )

    private fun <T> saving(what: String, write: () -> T): T? = Saving.orSay(what, { logs.add(LogKind.ERROR, it) }, write)
}
