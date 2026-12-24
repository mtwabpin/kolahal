// LAST_UPDATED: [2026-12-24 Thu 12:19]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.media.session.PlaybackState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.control.LastPlayer
import com.mtwabpin.kolahal.control.NowPlaying
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.DayPlan
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.ShownEvent
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoDue
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.terminal.AgendaRead
import com.mtwabpin.kolahal.terminal.OwnData
import com.mtwabpin.kolahal.terminal.OwnFeed
import com.mtwabpin.kolahal.terminal.OwnTap
import com.mtwabpin.kolahal.terminal.OwnTaps
import com.mtwabpin.kolahal.terminal.WidgetCardActions
import com.mtwabpin.kolahal.timeToAct
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.home.rememberZoneChanges
import com.mtwabpin.kolahal.ui.home.rememberToday
import com.mtwabpin.kolahal.widgets.AgendaDays
import com.mtwabpin.kolahal.widgets.Shortcut
import com.mtwabpin.kolahal.widgets.Shortcuts
import com.mtwabpin.kolahal.widgets.TodoCardTag
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The built-in cards' pure parts: what each draws for Kolahal's own data. A card is a description
 * of one of the kinds a script can use too, made here in the main process. It is never stored.
 *
 * A row's tap is `WidgetTap(args = <words>)` with one of the widget's few words ([OwnTaps]). The
 * words go to [WidgetCardActions.own], not to a script, and a command is never among them.
 */
internal object OwnCards {
    /** The built-in widgets that [OwnWidget] draws. Battery and network has a card of its own. */
    private val DRAWN = setOf(
        WidgetSource.TODOS,
        WidgetSource.REMINDERS,
        WidgetSource.NOTES,
        WidgetSource.SHORTCUTS,
        WidgetSource.MEDIA,
        WidgetSource.AGENDA
    )

    /** Whether [OwnWidget] draws the built-in widget [id]. */
    fun draws(id: String?): Boolean = id in DRAWN

    /** The icons of Kolahal's own cards, which an empty one shows ([EmptyCard]). */
    const val TODOS_ICON = "check"
    const val REMINDERS_ICON = "bell"
    const val AGENDA_ICON = "calendar"
    const val MEDIA_ICON = "music"
    const val NOTES_ICON = "book"
    const val SHORTCUTS_ICON = "bolt"

    /** What an empty Todos or Reminders card's button says ([EmptyAdd]): it opens the window, ready to type one. */
    const val ADD_TODO = "Add todo"
    const val ADD_REMINDER = "Add reminder"

    /** The most todos a card holds. No card is tall enough for more. */
    const val MAX_TODOS = 50

    /** The Reminders card shows the next reminder and the two after it. */
    const val MAX_REMINDERS = 3

    /** A tall card ([listForm]) shows as many after the next one as fit, up to this many. */
    const val MAX_REMINDERS_TALL = 12

    /** A reminder's text in the lead's label, which is at most 60 characters with its time. */
    private const val MAX_LEAD_TEXT = 36

    /** A large Notes card shows the first three notes: the pinned ones, then the newest. */
    const val MAX_NOTES = 3
    private const val MAX_NOTE = 500
    private const val MAX_NOTE_LINE = 120

    private val BREAKS = Regex("""\s*[\r\n]+\s*""")

    private fun cut(text: String, max: Int): String =
        if (text.length <= max) text else text.takeWhole(max - 1).trimEnd() + "…"

    /** A card that only says [words], in the middle, under its [icon] ([EmptyCard]): "No notes yet". */
    fun quiet(id: String, words: String, icon: String): WidgetSpec.Rows =
        WidgetSpec.Rows(
            base = WidgetBase(title = WidgetSource.builtinTitle(id), icon = icon),
            items = emptyList(),
            empty = words
        )

    /**
     * A built-in card for a screen reader, in one sentence ([WidgetWords.description]).
     * - A card that tells the time ([WidgetWords.timed]: the agenda) is said as it is at [nowMs],
     *   in milliseconds: an event that has ended is not said, and one that goes on is "now". Its
     *   times of day are written as [clock24] says, as the card draws them.
     * - For any other card the moment and the clock's form are not read, so they can be left out.
     */
    fun said(
        spec: WidgetSpec,
        nowMs: Long = 0L,
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = false,
        locale: Locale = Locale.getDefault()
    ): String =
        WidgetWords.description(
            spec.base.title,
            spec,
            if (WidgetWords.timed(spec)) nowMs / 1000 else 0L,
            zone,
            clock24,
            locale
        )

    // ---- shortcuts --------------------------------------------------------------------------

    /** What the Shortcuts card says while its list is empty. A tap on the card opens the editor. */
    const val NO_SHORTCUTS = "No shortcuts yet. Tap to add commands."

    /**
     * The Shortcuts card: a button for each shortcut of [list], with its label and its icon. Null
     * for an empty list: the card then says how to add some ([NO_SHORTCUTS]).
     *
     * A button's tap holds its place in the list (`run 2`), never its command. The view model looks
     * the command up in your list when the button is tapped.
     */
    fun shortcuts(list: List<Shortcut>): WidgetSpec.Buttons? {
        if (list.isEmpty()) return null
        return WidgetSpec.Buttons(
            base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.SHORTCUTS)),
            items = list.take(Shortcuts.MAX).mapIndexed { i, s ->
                WidgetSpec.Button(
                    label = s.label,
                    tap = WidgetTap(args = OwnTaps.run(i), label = "run"),
                    icon = s.icon
                )
            },
        )
    }

    // ---- now playing ------------------------------------------------------------------------

    /** What the Now playing card says with no media session to show. */
    const val NOTHING_PLAYING = "Nothing playing"

    /** What the Now playing card says without notification access. A tap on the card asks for it. */
    const val ALLOW_NOTIFICATIONS = "Allow notification access"

    /**
     * Whether the Now playing card shows [p]: a session that plays or is paused, however long ago.
     * The header hides a paused one after a while. The card keeps it, so that you can start it again.
     * A session with no state, or in an error, has nothing to control ([NowPlaying.controllable]).
     */
    fun shows(p: NowPlaying?): Boolean = p != null && p.controllable

    /**
     * The Now playing card for the session [p]: the track, the artist, the app, and where the track
     * is. The card's three buttons send `prev`, `toggle` and `next` ([OwnTaps]).
     * - The position moves by itself only while the track really plays. While it buffers it stands.
     * - A position that is not known is 0, and so is a length that is not known.
     * - It has the session's cover, and its bar sends `seek <ms>` when the player can seek.
     */
    fun media(p: NowPlaying): WidgetSpec.Media = WidgetSpec.Media(
        base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.MEDIA)),
        title = p.title?.trim()?.takeIf { it.isNotEmpty() },
        artist = p.artist?.trim()?.takeIf { it.isNotEmpty() },
        app = p.app,
        playing = p.playing,
        position = p.position.coerceAtLeast(0),
        positionAt = p.positionAt,
        speed = if (p.state == PlaybackState.STATE_PLAYING) p.speed else 0f,
        duration = p.duration.coerceAtLeast(0),
        canSeek = p.canSeek,
        cover = p.cover,
        ground = p.largeCover,
    )

    /**
     * The Now playing card with nothing playing, for the player that played last ([LastPlayer]):
     * its app, its last track when known, and Play, which sends `resume`. It has no position, no
     * cover and no other button.
     */
    fun lastPlayed(last: LastPlayer): WidgetSpec.Media = WidgetSpec.Media(
        base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.MEDIA)),
        title = last.title?.trim()?.takeIf { it.isNotEmpty() },
        artist = last.artist?.trim()?.takeIf { it.isNotEmpty() },
        app = last.app,
        playing = false,
        position = 0,
        positionAt = 0,
        speed = 0f,
        duration = 0,
        lastPlayed = true,
    )

    /**
     * What the Now playing card shows.
     * - Without notification access ([allowed]): "Allow notification access". Nothing else can be known.
     * - A [session] the card [shows]: its track ([media]).
     * - Else the player that played [last], when there is one: its last track and Play ([lastPlayed]).
     * - Else "Nothing playing".
     */
    fun nowPlaying(allowed: Boolean, session: NowPlaying?, last: LastPlayer?): WidgetSpec = when {
        !allowed -> quiet(WidgetSource.MEDIA, ALLOW_NOTIFICATIONS, MEDIA_ICON)
        session != null && shows(session) -> media(session)
        last != null -> lastPlayed(last)
        else -> quiet(WidgetSource.MEDIA, NOTHING_PLAYING, MEDIA_ICON)
    }

    // ---- agenda -----------------------------------------------------------------------------

    /** What the Agenda card says without the calendar permission. A tap on the card asks for it. */
    const val ALLOW_CALENDAR = "Allow calendar access"
    private const val MAX_EVENT_TITLE = 80
    private const val MAX_EVENT_WHERE = 60

    /**
     * The colors of calendars on the Agenda card, by calendar id. A card's colors are roles of
     * the theme, so a calendar's own color can't be sent. These three say nothing good or bad:
     * "good", "warn" and "bad" on a birthday would read as a status.
     */
    private val CALENDAR_COLORS =
        listOf(StyledText.ColorRole.ACCENT, StyledText.ColorRole.INFO, StyledText.ColorRole.LINK)

    /** The color of the calendar [id] on the Agenda card: the same for every event of that calendar. */
    fun calendarColor(id: Long): StyledText.ColorRole =
        CALENDAR_COLORS[Math.floorMod(id, CALENDAR_COLORS.size.toLong()).toInt()]

    /**
     * The Agenda card for the calendar's [events], as [Agenda.query] gave them at [now] (in
     * milliseconds): the events of [days] days from today, at most [WidgetJson.MAX_EVENTS].
     * - [Agenda.shown] says which events count, and when each starts and ends. A script's
     *   `calendar.events` gives the same list.
     * - The card's body puts an event on the phone's day of its start, and drops it when its end
     *   has come ([WidgetWords.agenda]). So an all-day event starts and ends at midnights on the
     *   phone, and every event has its end, also one with no length. Without an end it would stay
     *   all day on the card, and go at the next read of the calendar.
     * - An event has its place, and a color for its calendar ([calendarColor]).
     * - An event's tap holds its id and its start (`event 41 1800000000000`), so the right time of
     *   a repeating event opens.
     */
    fun agenda(events: List<AgendaEvent>, zone: ZoneId, now: Long, days: Int): WidgetSpec.Agenda =
        WidgetSpec.Agenda(
            // Its icon shows when it is empty ([EmptyCard]).
            base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.AGENDA), icon = AGENDA_ICON),
            events = Agenda.shown(events, zone, now, days).take(WidgetJson.MAX_EVENTS).map(::event),
            days = days,
            empty = if (days == 1) "Nothing left today" else "No events in the next $days days",
        )

    /** The calendar event [e] on the Agenda card. */
    private fun event(e: ShownEvent) = WidgetSpec.Event(
        title = cut(e.title.trim(), MAX_EVENT_TITLE),
        starts = e.starts,
        ends = e.ends,
        allDay = e.allDay,
        where = e.where?.let { cut(it.trim(), MAX_EVENT_WHERE) }
            ?.takeIf { it.isNotEmpty() },
        color = calendarColor(e.calendar),
        tap = WidgetTap(args = OwnTaps.event(e.id, e.begin), label = "open event"),
    )

    /**
     * The Agenda card with [reminders] and [todos] among the [events] ([WidgetParts.PLANS]), in the
     * order of [DayPlan.group], at most [WidgetJson.MAX_EVENTS] in all.
     * - The events are the ones [agenda] shows, one of several days once.
     * - A reminder goes at its time. A tap opens its Edit in the Reminders window.
     * - A todo at a time stays until its day is over. One for any time, or overdue, is an all-day entry
     *   that says so ([WidgetSpec.Plan]). A tap on its box ticks it, and one on its words opens it.
     * - With [ask], the last entry asks for calendar access: there are no events without it.
     */
    fun plans(
        events: List<AgendaEvent>,
        reminders: List<Reminder>,
        todos: List<Todo>,
        zone: ZoneId,
        now: Long,
        days: Int,
        ask: Boolean = false,
    ): WidgetSpec.Agenda {
        val shown = Agenda.shown(events, zone, now, days).associateByTo(HashMap()) { it.id to it.begin }
        val entries = DayPlan.group(events, reminders, todos, zone, now, days).flatMap { (day, items) ->
            val midnight = day.atStartOfDay(zone).toEpochSecond()
            items.mapNotNull { item ->
                when (item) {
                    // Taken out as it is used: an event of several days is one entry, on its first.
                    is DayPlan.Event -> shown.remove(item.event.id to item.event.begin)?.let(::event)
                    is DayPlan.Remind -> WidgetSpec.Event(
                        title = cut(item.reminder.text.trim(), MAX_EVENT_TITLE),
                        starts = item.at / 1000,
                        // No length, so it goes when its time comes.
                        ends = item.at / 1000,
                        tap = WidgetTap(args = OwnTaps.reminder(item.reminder.id), label = "open reminder"),
                        plan = WidgetSpec.Plan(WidgetSpec.Plan.Kind.REMINDER),
                    )
                    is DayPlan.Task -> {
                        val time = item.todo.dueTime?.takeIf { !item.overdue }
                        WidgetSpec.Event(
                            title = cut(item.todo.text.trim(), MAX_EVENT_TITLE),
                            starts = time?.let { TodoDue.at(day, it, zone) / 1000 } ?: midnight,
                            allDay = time == null,
                            tap = OwnDesigns.openTap(item.todo),
                            plan = WidgetSpec.Plan(
                                WidgetSpec.Plan.Kind.TODO,
                                when {
                                    item.overdue -> WidgetSpec.Plan.Place.OVERDUE
                                    time == null -> WidgetSpec.Plan.Place.ANY_TIME
                                    else -> WidgetSpec.Plan.Place.TIMED
                                },
                                markTap = OwnDesigns.doneTap(item.todo),
                            ),
                        )
                    }
                }
            }
        }
        val asks = if (!ask) emptyList() else listOf(
            WidgetSpec.Event(
                title = ALLOW_CALENDAR,
                starts = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toEpochSecond(),
                allDay = true,
                tap = WidgetTap(args = OwnTaps.ALLOW, label = "allow calendar access"),
                plan = WidgetSpec.Plan(WidgetSpec.Plan.Kind.ASK, WidgetSpec.Plan.Place.ANY_TIME),
            )
        )
        return WidgetSpec.Agenda(
            base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.AGENDA), icon = AGENDA_ICON),
            events = entries.take(WidgetJson.MAX_EVENTS - asks.size) + asks,
            days = days,
            empty = if (days == 1) "Nothing left today" else "Nothing in the next $days days",
        )
    }

    // ---- todos ------------------------------------------------------------------------------

    /**
     * The todos a card shows, in the list's order ([com.mtwabpin.kolahal.productivity.TodoOrder]:
     * the pinned ones first, then your order or by due day, as the Todo window's Sort says): the open
     * ones, and the ones in [kept]. [kept] are the todos ticked on this card a moment ago. Such a todo
     * keeps its place ([Todo.rank]), shown as done and struck through, so that a second tap can undo a
     * slip of the finger. It leaves the card a moment later ([DoneDots.GONE_MS]), or when the page is
     * turned away.
     */
    fun todosShown(list: List<Todo>, kept: Set<Long>): List<Todo> =
        list.filter { !it.done || it.id in kept }.sortedWith(compareBy({ it.rank }, { it.id }))

    /**
     * The Todos card: a row for each of [todosShown], at most [MAX_TODOS], with its `done` (drawn as a
     * dot, [DoneMark.DOT]), and an open todo's due day at its end where there is room ("Tomorrow",
     * "Today 18:30", [TodoDue.words] from [today], the clock as [clock24] says). Only its text: no
     * description. The dot is the done control ([WidgetSpec.Row.markTap]): a tap on it marks its todo
     * done, and on a done row's opens it again. A tap on the rest of the row, its words, opens the
     * todo's page in the Todo window ([OwnDesigns.openTap]). The row names the todo by its id, which
     * stays the same when the list changes. With a [tag] of its own ([TodoCardTag]), [list] is that tag's
     * todos, and its title says it: "Todos · work".
     */
    fun todos(
        list: List<Todo>,
        kept: Set<Long> = emptySet(),
        today: LocalDate = LocalDate.now(),
        clock24: Boolean = false,
        tag: String? = null,
    ): WidgetSpec.Rows = WidgetSpec.Rows(
        // Its icon shows when it is empty ([EmptyCard]).
        base = WidgetBase(title = TodoCardTag.title(tag), icon = TODOS_ICON),
        items = todosShown(list, kept).take(MAX_TODOS).map { t ->
            WidgetSpec.Row(
                title = t.text,
                trailing = if (t.done) null else TodoDue.words(t, today, clock24),
                tap = OwnDesigns.openTap(t),
                done = t.done,
                markTap = OwnDesigns.markTap(t),
            )
        },
        empty = when {
            list.isNotEmpty() -> "Nothing open"
            tag != null -> "No todos tagged $tag"
            else -> "No todos yet"
        },
    )

    /** The Todos card for a screen reader, with its [tag] when it has one. Each row is an item of its own, so this only counts them. */
    fun todosSaid(list: List<Todo>, tag: String? = null): String {
        val title = TodoCardTag.title(tag)
        return when (val open = list.count { !it.done }) {
            0 -> if (list.isEmpty()) "$title: no todos yet" else "$title: nothing open"
            else -> "$title: $open open"
        }
    }

    // ---- reminders --------------------------------------------------------------------------

    /**
     * When a reminder is due, short, for the end of a row: "18:30" today, "Mon" in the next six
     * days, else "20 Nov". [at] and [now] are in milliseconds.
     */
    fun shortWhen(
        at: Long,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault()
    ): String {
        val t = Instant.ofEpochMilli(at).atZone(zone)
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val day = t.toLocalDate()
        return when {
            !day.isAfter(today) -> TimeFormats.clockFormat(clock24, locale).format(t)
            day.isBefore(today.plusDays(7)) -> t.format(DateTimeFormatter.ofPattern("EEE", locale))
            else -> t.format(DateTimeFormatter.ofPattern("d MMM", locale))
        }
    }

    /**
     * The time from [now] to [at] as a number and its unit, for a lead: "42" "min", "13" "h",
     * "2" "days". Minutes are rounded up: 9 minutes and a second is "10" "min". A time that has come is "now".
     */
    fun untilParts(at: Long, now: Long): Pair<String, String?> {
        val left = at - now
        if (left <= 0) return "now" to null
        val minutes = (left + 59_999) / 60_000
        return when {
            minutes < 60 -> "$minutes" to "min"
            minutes < 48 * 60 -> "${minutes / 60}" to "h"
            else -> "${minutes / (24 * 60)}" to "days"
        }
    }

    /**
     * The Reminders card for [list], which is soonest first.
     * - The next reminder is the card's lead: the time to it big ("42 min"), and under it its text,
     *   when it is due and how it repeats ("Call the bank · 22:22 · every Mon").
     * - The next [most] after it are rows: the text, and when it is due at the end, short
     *   ([shortWhen]), so the text keeps its room.
     * - The card is made again each minute, so the time counts down with no run.
     */
    fun reminders(
        list: List<Reminder>,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        most: Int = MAX_REMINDERS,
    ): WidgetSpec.Rows {
        val next = list.firstOrNull()
        return WidgetSpec.Rows(
            // Orange, as the mockup has it: a reminder is something due.
            base = WidgetBase(
                title = WidgetSource.builtinTitle(WidgetSource.REMINDERS),
                color = StyledText.ColorRole.WARN,
                // Its icon shows when it is empty ([EmptyCard]).
                icon = REMINDERS_ICON,
            ),
            items = list.drop(1).take(most).map { r ->
                WidgetSpec.Row(
                    title = r.text,
                    trailing = shortWhen(r.at, now, zone, clock24, locale)
                )
            },
            empty = "No reminders",
            lead = next?.let { r ->
                val (value, unit) = untilParts(r.at, now)
                // A rule that can't be read has no words. It must not end the card: such a reminder fires once.
                val repeat =
                    r.repeat?.let { rule -> runCatching { " · ${Repeat.label(rule)}" }.getOrNull() }
                        .orEmpty()
                WidgetSpec.Lead(
                    value,
                    unit,
                    cut(r.text.trim(), MAX_LEAD_TEXT) + " · " + TimeFormats.whenLabel(
                        r.at,
                        now,
                        zone,
                        clock24,
                        locale,
                        capital = true
                    ) + repeat
                )
            },
        )
    }

    // ---- notes ------------------------------------------------------------------------------

    /**
     * The Notes card for [list], which is the pinned notes first, then the most recently edited ([com.mtwabpin.kolahal.productivity.NoteStore.all]). Null with no notes: the card then says so ([quiet]).
     * - With [count] 1 it is the first note, with its line breaks.
     * - With more, it is the first [count] notes, each on one line of its own.
     * - The caption is when the first note was last edited, then a count of the notes that are not
     *   shown: "Fri 13 Nov 18:05 · +2 more". The date is always written out, never "today", so the
     *   caption is still right after midnight with no new read.
     */
    fun notes(
        list: List<Note>,
        count: Int = 1,
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = true,
        locale: Locale = Locale.getDefault()
    ): WidgetSpec.Text? {
        if (list.isEmpty()) return null
        val shown = list.take(count.coerceIn(1, MAX_NOTES))
        val text = if (shown.size == 1) cut(
            shown[0].text.trim(),
            MAX_NOTE
        ) else shown.joinToString("\n") {
            "• " + cut(
                it.text.trim().replace(BREAKS, " "),
                MAX_NOTE_LINE
            )
        }
        val more = list.size - shown.size
        val written = Instant.ofEpochMilli(list[0].updated).atZone(zone)
        val at = written.format(TimeFormats.dayFormat(locale)) + " " + TimeFormats.clockFormat(
            clock24,
            locale
        ).format(written)
        return WidgetSpec.Text(
            base = WidgetBase(title = WidgetSource.builtinTitle(WidgetSource.NOTES)),
            text = text,
            caption = if (more > 0) "$at · +$more more" else at,
        )
    }
}

/** For a card with no feed: a list that is never read. The card stays empty. */
private val NOT_READ: StateFlow<Nothing?> = MutableStateFlow(null)

/** A card this tall is "large" ([com.mtwabpin.kolahal.widgets.WidgetSizes.box]): it has room for more than one note. */
private val LARGE = 150.dp

/**
 * Draws the built-in widget [id] ([OwnCards.draws]), [height] tall. Call it inside [com.mtwabpin.kolahal.ui.theme.GuiTheme].
 * - Kolahal fills the card from its own data, live: [own] is what the view model reads for it. No
 *   script runs, and nothing is stored for the card.
 * - A card collects only the flow it shows. With no [own] it stays empty: a card drawn without a
 *   view model, in a test.
 * - [actions] takes the taps and the long-press. With null the card takes no touches: this is the
 *   Widgets screen.
 * - [agendaDays] are the days the Agenda card shows, its own ([AgendaDays.of]).
 * - [todoTag] is the tag whose todos the Todos card shows, its own ([com.mtwabpin.kolahal.widgets.TodoCardTag]); null for all.
 */
@Composable
internal fun OwnWidget(
    id: String,
    height: Dp,
    actions: WidgetCardActions?,
    own: OwnFeed?,
    agendaDays: Int = AgendaDays.DEFAULT,
    todoTag: String? = null,
) {
    when (id) {
        WidgetSource.TODOS -> TodosWidget(height, actions, own, todoTag)
        WidgetSource.REMINDERS -> RemindersWidget(height, actions, own)
        WidgetSource.NOTES -> NotesWidget(height, actions, own)
        WidgetSource.SHORTCUTS -> ShortcutsWidget(height, actions, own)
        WidgetSource.MEDIA -> MediaWidget(height, actions, own)
        WidgetSource.AGENDA -> AgendaWidget(height, actions, own, agendaDays)
    }
}

/**
 * The card of the built-in widget [id], around [spec]. With a null [spec] the card stays empty for
 * a moment: its data is not read yet.
 * - A tap on the card sends [cardTap] to [WidgetCardActions.own], and a tap on a row sends the row's
 *   own words. [onRowTap] sees a row's words first.
 * - [cardTaps] false: the card takes no tap of its own, so a tap that misses a row or a button does
 *   nothing and the page stays. The long-press still arranges the widgets.
 * - [listOpens]: "+3 more" and the list's name send [cardTap] too ([LocalListOpen]), with or
 *   without [cardTaps]. The Todos card has both on.
 * - While the page is in view, and each time home comes back to it, the card says so
 *   ([WidgetCardActions.ownShown]), so that old data is read again. With [againMs] it says so
 *   again that often while the card can be seen ([cardSeen]): for data that changes with no sign, as a calendar does.
 * - [body] draws the card in a look of its own, in place of [spec]'s kind: Todos and Reminders in
 *   Next, Notes in Stack ([OwnDesigns]). [spec] still says what the card is ([WidgetCard]).
 * - [addLabel]: an empty card's button says it ("Add todo", [EmptyAdd]), where the card takes taps,
 *   and a tap opens the window ready to type a new one.
 */
@Composable
private fun OwnCard(
    id: String,
    height: Dp,
    spec: WidgetSpec?,
    description: String,
    actions: WidgetCardActions?,
    cardTap: String,
    cardTapLabel: String,
    onRowTap: ((String) -> Unit)? = null,
    againMs: Long? = null,
    cardTaps: Boolean = true,
    listOpens: Boolean = false,
    body: OwnBody? = null,
    addLabel: String? = null,
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Filled when the page comes into view; read again every [againMs] only while the card can be seen.
    if (actions != null && LocalWidgetsShown.current) LaunchedEffect(id, actions, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { actions.ownShown(id) }
    }
    if (actions != null && againMs != null && cardSeen()) LaunchedEffect(
        id,
        actions,
        lifecycle,
        againMs
    ) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                delay(againMs)
                actions.ownShown(id)
            }
        }
    }
    val onClick: (() -> Unit)? =
        remember(actions, id, cardTap) { actions?.let { a -> { a.own(id, cardTap) } } }
    val onLongClick: (() -> Unit)? = remember(actions) { actions?.let { a -> { a.longPress() } } }
    val onTap: ((WidgetTap) -> Unit)? = remember(actions, id, onRowTap) {
        actions?.let { a ->
            { tap: WidgetTap ->
                tap.args?.let { words ->
                    onRowTap?.invoke(words)
                    a.own(id, words)
                }
                Unit
            }
        }
    }
    // An empty card's button, where the card takes taps: the window, ready to type a new one ([OwnTaps.NEW]).
    val add = remember(actions, id, addLabel) {
        addLabel?.let { label -> actions?.let { a -> EmptyAdd(label) { a.own(id, OwnTaps.NEW) } } }
    }
    CompositionLocalProvider(LocalListOpen provides onClick?.takeIf { listOpens }, LocalEmptyAdd provides add) {
        WidgetCard(
            title = spec?.base?.title ?: WidgetSource.builtinTitle(id) ?: id,
            height = height,
            spec = spec,
            note = if (spec == null) CardNote.WAITING else null,
            description = description,
            modifier = Modifier.testTag("widget:${WidgetSource.builtin(id)}"),
            onClick = onClick?.takeIf { cardTaps },
            onClickLabel = cardTapLabel,
            onLongClick = onLongClick,
            onTap = onTap,
            body = body,
        )
    }
}

/**
 * The built-in Shortcuts card: a button for each command you picked in the Widgets screen.
 * - A button runs its command as if you had typed it, as a gesture runs the command you set for it.
 * - A tap on the card while the list is empty opens the editor. With buttons, a tap beside them
 *   does nothing: a near miss doesn't leave the page. The long-press opens Arrange widgets, where
 *   Edit shortcuts is.
 * - It has no data to read again, and nothing to run.
 */
@Composable
private fun ShortcutsWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?) {
    val list by (own?.shortcuts ?: NOT_READ).collectAsStateWithLifecycle()
    val buttons = remember(list) { list?.let { OwnCards.shortcuts(it) } }
    val spec: WidgetSpec? = remember(list, buttons) {
        list?.let {
            buttons ?: OwnCards.quiet(
                WidgetSource.SHORTCUTS,
                OwnCards.NO_SHORTCUTS,
                OwnCards.SHORTCUTS_ICON
            )
        }
    }
    val description = remember(spec) { spec?.let { OwnCards.said(it) } ?: "Shortcuts" }
    OwnCard(
        WidgetSource.SHORTCUTS,
        height,
        spec,
        description,
        actions,
        cardTap = OwnTaps.EDIT,
        cardTapLabel = "edit shortcuts",
        cardTaps = buttons == null
    )
}

/** For a card with no feed: nothing plays, nothing played before, and nothing says that access is missing. */
private val NO_SESSION: StateFlow<NowPlaying?> = MutableStateFlow(null)
private val NO_PLAYER: StateFlow<LastPlayer?> = MutableStateFlow(null)
private val ALLOWED: StateFlow<Boolean> = MutableStateFlow(true)

/**
 * The built-in Now playing card: the track, the artist, the app and the position, with previous,
 * play or pause, and next. The cover is there when the player gives one, and the bar moves the
 * track when the player can seek.
 * - It shows the media session that the header's line shows, live. Kolahal follows the sessions
 *   for as long as it has notification access, whichever page is in view, so the card has nothing
 *   to start. Each time the page comes into view it asks whether the access is still there.
 * - A button answers every tap: there is no 2-second wait between two taps. A tap beside the
 *   buttons opens the app that plays.
 * - With no session it shows the player that played last, with Play ([OwnCards.lastPlayed]), or
 *   "Nothing playing" when none did. Without notification access it says "Allow notification
 *   access", and a tap asks for it.
 */
@Composable
private fun MediaWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?) {
    val playing by (own?.playing ?: NO_SESSION).collectAsStateWithLifecycle()
    val allowed by (own?.mediaAllowed ?: ALLOWED).collectAsStateWithLifecycle()
    val last by (own?.lastPlayer ?: NO_PLAYER).collectAsStateWithLifecycle()
    val spec: WidgetSpec =
        remember(playing, allowed, last) { OwnCards.nowPlaying(allowed, playing, last) }
    val description = remember(spec) { OwnCards.said(spec) }
    val app = (spec as? WidgetSpec.Media)?.app
    OwnCard(
        id = WidgetSource.MEDIA,
        height = height,
        spec = spec,
        description = description,
        actions = actions,
        cardTap = if (allowed) OwnTaps.OPEN else OwnTaps.ALLOW,
        cardTapLabel = if (!allowed) "allow notification access" else if (app != null) "open $app" else "open the player",
    )
}

/** For a card with no feed: a calendar that is never read. The card stays empty. */
private val NO_AGENDA: StateFlow<AgendaRead> = MutableStateFlow(AgendaRead.NOT_READ)

/** While the Agenda card stays in view, it asks for the calendar again this often. */
private const val AGENDA_AGAIN_MS = 15 * 60_000L

/**
 * The built-in Agenda card: the phone's calendar for today and the next days.
 * - The view model reads the calendar on an IO thread when the page comes into view, and every 15
 *   minutes while it stays there, but at most once in a minute. An event that has ended drops out
 *   by itself in between.
 * - A tap on an event opens it in the calendar app. A tap on the card opens the Agenda window
 *   ([com.mtwabpin.kolahal.terminal.GuiWindow.AGENDA]), as `gui agenda` does, in every look.
 * - Without the calendar permission the card says "Allow calendar access", and a tap asks for it.
 * - With Lab's reminders and todos in the agenda, and the card's own switch for them on ([WidgetParts.PLANS]), those show among the events ([OwnCards.plans]), and
 *   they are there without the calendar permission too: the ask is then one row under them, in Plain
 *   and Tonal. A ticked todo leaves at once, and Undo is in the card's corner for a while.
 */
@Composable
private fun AgendaWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?, agendaDays: Int) {
    val read by (own?.agenda ?: NO_AGENDA).collectAsStateWithLifecycle()
    // Nothing is read yet: the card stays empty, and does not say "allow" before it knows.
    val known = read.at != 0L
    // The minute's tick, from the header's clock, and the phone's zone. In a new zone the days are other days.
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val clock24 = rememberClock24()
    // The days it shows: the card's own ([AgendaDays]); the card fills with as many of its events as fit.
    val days = OwnData.agendaDays(agendaDays)
    val plans = Lab.has(Lab.Feature.AGENDA) && WidgetParts.PLANS in LocalShownParts.current
    val reminders by (own?.reminders?.takeIf { plans } ?: NOT_READ).collectAsStateWithLifecycle()
    val todos by (own?.todos?.takeIf { plans } ?: NOT_READ).collectAsStateWithLifecycle()
    // On a new day the todos due yesterday are overdue, and a repeating reminder's days move on.
    val today = rememberToday()
    // The ask has a row in the looks whose rows can be without a time.
    val rowAsks = LocalWidgetLook.current.let { it == WidgetLook.PLAIN || it == WidgetLook.TONAL }
    val (undo, ticked) = rememberTickUndo(WidgetSource.AGENDA, todos, actions)
    val planned: WidgetSpec.Agenda? = remember(read, zone, days, plans, reminders, todos, today, rowAsks, undo != null) {
        val r = reminders
        val t = todos
        if (!plans || !known || r == null || t == null) return@remember null
        val now = System.currentTimeMillis()
        val all = OwnCards.plans(read.events, r, t, zone, now, days)
        when {
            read.allowed -> all
            // With nothing to show, the ask is the card, as without them, once a last tick's Undo is gone.
            all.events.isEmpty() && undo == null -> null
            rowAsks -> OwnCards.plans(read.events, r, t, zone, now, days, ask = true)
            else -> all
        }
    }
    // The lists of the plans are not read yet: the card waits for them too.
    val waits = plans && (reminders == null || todos == null)
    val spec: WidgetSpec? = remember(read, zone, days, planned, waits) {
        when {
            !known || waits -> null
            planned != null -> planned
            !read.allowed -> OwnCards.quiet(WidgetSource.AGENDA, OwnCards.ALLOW_CALENDAR, OwnCards.AGENDA_ICON)
            else -> OwnCards.agenda(read.events, zone, read.at, days)
        }
    }
    // The agenda's words tell the time, so they are made again by the minute, as its body is drawn:
    // an event that has ended is not said. The times are in the form the card writes them.
    val now = if (WidgetWords.timed(spec)) minute.time else 0L
    val description = remember(spec, now, zone, clock24) {
        spec?.let { OwnCards.said(it, now, zone, clock24) } ?: "Agenda"
    }
    val ask = known && !read.allowed && planned == null
    CompositionLocalProvider(LocalListUndo provides undo, LocalAgendaPlans provides (planned != null)) {
        OwnCard(
            id = WidgetSource.AGENDA,
            height = height,
            spec = spec,
            description = description,
            actions = actions,
            cardTap = if (ask) OwnTaps.ALLOW else OwnTaps.OPEN,
            cardTapLabel = if (ask) "allow calendar access" else "open the agenda",
            onRowTap = ticked.takeIf { plans },
            againMs = AGENDA_AGAIN_MS,
        )
    }
}

/**
 * Undo for a todo ticked on the built-in card [id], for [DoneDots.UNDO_MS] after its tick and while it is
 * done in [list]. The second value takes the words of each tap on the card: a tick starts the wait.
 * Leaving the page takes the Undo away.
 */
@Composable
private fun rememberTickUndo(id: String, list: List<Todo>?, actions: WidgetCardActions?): Pair<ListUndo?, (String) -> Unit> {
    var undoing by remember { mutableStateOf<Long?>(null) }
    val wait = remember { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inView = LocalWidgetsShown.current
    LaunchedEffect(inView) {
        if (!inView) {
            wait[0]?.cancel()
            undoing = null
        }
    }
    val onTap: (String) -> Unit = remember(id) {
        { words ->
            (OwnTaps.parse(id, words) as? OwnTap.SetTodo)?.let { tap ->
                wait[0]?.cancel()
                undoing = tap.id.takeIf { tap.done }
                if (tap.done) wait[0] = scope.launch {
                    delay(timeToAct(context, DoneDots.UNDO_MS))
                    undoing = null
                }
            }
        }
    }
    val todo = remember(list, undoing) { undoing?.let { u -> list?.firstOrNull { it.id == u && it.done } } }
    val undo = remember(todo, actions, id) {
        todo?.let { t ->
            ListUndo(t.text, OwnDesigns.undoTap(t), actions?.let { a ->
                { tap: WidgetTap ->
                    tap.args?.let { words ->
                        onTap(words)
                        a.own(id, words)
                    }
                    Unit
                }
            })
        }
    }
    return undo to onTap
}

/**
 * The built-in Todos card: the open todos, each with a dot at its start ([DoneMark.DOT]).
 * - A tap on a row's dot, the 48 dp at its start, marks its todo done. The row is struck through and
 *   dimmed at once, and after [DoneDots.STRUCK_MS] it fades out and the rows under it move up
 *   ([DoneDots.GONE_MS]). A tap on its dot before then opens the todo again. A tap on a todo's words
 *   opens its page in the Todo window ([com.mtwabpin.kolahal.terminal.OwnTap.OpenTodo]). The small
 *   Bold card and a narrow card ([NarrowCard]), which have no dots, open it on a tap too.
 * - For [DoneDots.UNDO_MS] after a tick the card has Undo ([LocalListUndo]), which opens the todo
 *   ticked last again, back in its place.
 * - A tap anywhere else on the card, "+3 more" and the name over a large card's rows among it,
 *   opens the Todo window ([com.mtwabpin.kolahal.terminal.GuiWindow.TODO]), as `gui todo` does: there
 *   a todo opens, and its text and due day change.
 * - In the Next look the next todo is large, with a check, and a ring counts the ticked ones
 *   ([OwnDesigns.nextTodos]); the check ticks it, and a tap on its words opens its page. Undo opens the todo ticked last again, until the page is turned away.
 *   A todo ticked on a tall card's rows under it is struck through and leaves as in the other looks.
 * - Turning the page away forgets the ticks: a struck row leaves, and Undo goes.
 */
@Composable
private fun TodosWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?, tag: String?) {
    val all by (own?.todos ?: NOT_READ).collectAsStateWithLifecycle()
    // With a tag of its own, only that tag's todos ([TodoTags.filter]).
    val list = remember(all, tag) { all?.let { TodoTags.filter(it, tag) } }
    // The todos ticked on a row here that wait to leave, struck through. Each leaves [DoneDots.GONE_MS] after its tick.
    var kept by remember { mutableStateOf(emptySet<Long>()) }
    // The todo ticked last here, for the Next look's Undo. It is forgotten with [kept].
    var last by remember { mutableStateOf<Long?>(null) }
    // The todo the other looks' Undo brings back, for [DoneDots.UNDO_MS] after its tick.
    var undoing by remember { mutableStateOf<Long?>(null) }
    // The waits for those, so a new tick of the same todo starts its own.
    val leaving = remember { HashMap<Long, Job>() }
    val undoWait = remember { arrayOfNulls<Job>(1) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val inView = LocalWidgetsShown.current
    LaunchedEffect(inView) {
        if (!inView) {
            leaving.values.forEach { it.cancel() }
            leaving.clear()
            undoWait[0]?.cancel()
            kept = emptySet()
            last = null
            undoing = null
        }
    }
    val clock24 = rememberClock24()
    val today = rememberToday()
    val spec = remember(list, kept, clock24, tag, today) { list?.let { OwnCards.todos(it, kept, today, clock24, tag) } }
    val next = LocalWidgetLook.current.drawnFor(WidgetKind.LIST, WidgetSource.TODOS) == WidgetLook.NEXT
    // With no todos at all the card says so, in any look.
    val design = remember(list, last, next, tag, kept) {
        list?.takeIf { next && it.isNotEmpty() }?.let { OwnDesigns.nextTodos(it, last, tag, kept) }
    }
    val description = remember(list, design) {
        design?.let(OwnDesigns::nextSaid) ?: list?.let { OwnCards.todosSaid(it, tag) } ?: TodoCardTag.title(tag)
    }
    val body = remember(design) { design?.let(::nextTodosBody) }
    // The Next look's large todo, which a tap on its check marks done: it leaves at once, the next one in its place.
    val nextShown by rememberUpdatedState(design?.next?.id)
    val onRowTap: (String) -> Unit = remember {
        { words ->
            (OwnTaps.parse(WidgetSource.TODOS, words) as? OwnTap.SetTodo)?.let {
                val id = it.id
                leaving.remove(id)?.cancel()
                if (it.done) {
                    if (id != nextShown) {
                        kept = kept + id
                        leaving[id] = scope.launch {
                            delay(DoneDots.GONE_MS)
                            leaving.remove(id)
                            kept = kept - id
                        }
                    }
                    last = id
                    undoing = id
                    undoWait[0]?.cancel()
                    undoWait[0] = scope.launch {
                        delay(timeToAct(context, DoneDots.UNDO_MS))
                        if (undoing == id) undoing = null
                    }
                } else {
                    kept = kept - id
                    last = null
                    if (undoing == id) undoing = null
                }
            }
        }
    }
    // Undo in the other looks: the todo ticked last, while it is still done and the wait lasts.
    val undoTodo = remember(list, undoing) { undoing?.let { id -> list?.firstOrNull { it.id == id && it.done } } }
    val undo = remember(undoTodo, actions, next) {
        undoTodo?.takeIf { !next }?.let { t ->
            val tap = OwnDesigns.undoTap(t)
            ListUndo(t.text, tap, actions?.let { a ->
                { u: WidgetTap ->
                    u.args?.let { words ->
                        onRowTap(words)
                        a.own(WidgetSource.TODOS, words)
                    }
                    Unit
                }
            })
        }
    }
    CompositionLocalProvider(LocalDoneMark provides DoneMark.DOT, LocalListUndo provides undo) {
        OwnCard(
            WidgetSource.TODOS,
            height,
            spec,
            description,
            actions,
            cardTap = OwnTaps.OPEN,
            cardTapLabel = "open todos",
            onRowTap = onRowTap,
            listOpens = true,
            body = body,
            addLabel = OwnCards.ADD_TODO,
        )
    }
}

/**
 * The built-in Reminders card: the next reminder and the ones after it, with the time to each: three at
 * most, or in a tall card as many as fit.
 * The header's minute tick makes the card again, so the time counts down with no run. A tap opens
 * the Reminders window ([com.mtwabpin.kolahal.terminal.GuiWindow.REMINDERS]), as `gui reminders` does.
 * In the Next look the next one is a pill that empties as its time comes, and the later ones are
 * points on a line ([OwnDesigns.timeline]).
 */
@Composable
private fun RemindersWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?) =
    BoxWithConstraints(propagateMinConstraints = true) {
        // The card's body, inside its room.
        val tall = listForm(maxWidth - PAGE_SIDES_DP.dp, height - PAGE_EDGES_DP.dp, LocalOnPage.current) != null
        RemindersCard(height, actions, own, if (tall) OwnCards.MAX_REMINDERS_TALL else OwnCards.MAX_REMINDERS)
    }

/** The Reminders card ([RemindersWidget]) with [most] reminders after the next one. */
@Composable
private fun RemindersCard(height: Dp, actions: WidgetCardActions?, own: OwnFeed?, most: Int) {
    val list by (own?.reminders ?: NOT_READ).collectAsStateWithLifecycle()
    val clock24 = rememberClock24()
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    // The rows hold their times as words, in the clock's form, so the description says them as they are drawn.
    val spec = remember(list, minute, zone, clock24, most) {
        list?.let {
            OwnCards.reminders(
                it,
                minute.time,
                zone,
                clock24,
                most = most
            )
        }
    }
    val description = remember(spec) { spec?.let { OwnCards.said(it) } ?: "Reminders" }
    val next = LocalWidgetLook.current.drawnFor(WidgetKind.LIST, WidgetSource.REMINDERS) == WidgetLook.NEXT
    val design = remember(list, minute, zone, clock24, next, most) {
        list?.takeIf { next }?.let { OwnDesigns.timeline(it, minute.time, zone, clock24, most = most) }
    }
    val body = remember(design) { design?.let(::timelineBody) }
    OwnCard(
        WidgetSource.REMINDERS,
        height,
        spec,
        description,
        actions,
        cardTap = OwnTaps.OPEN,
        cardTapLabel = "open reminders",
        body = body,
        addLabel = OwnCards.ADD_REMINDER,
    )
}

/**
 * The built-in Notes card: the first note, or the first three in a large card, pinned ones first. A tap opens the
 * Notes window ([com.mtwabpin.kolahal.terminal.GuiWindow.NOTES]), as `gui notes` does. In the Stack
 * look the first note is on a stack of sheets, with + for a new note ([OwnDesigns.stack]).
 */
@Composable
private fun NotesWidget(height: Dp, actions: WidgetCardActions?, own: OwnFeed?) {
    val list by (own?.notes ?: NOT_READ).collectAsStateWithLifecycle()
    val stack = LocalWidgetLook.current.drawnFor(WidgetKind.TEXT, WidgetSource.NOTES) == WidgetLook.STACK
    // The stack shows the first note alone, so a screen reader hears that one too.
    val count = if (height >= LARGE && !stack) OwnCards.MAX_NOTES else 1
    val clock24 = rememberClock24()
    val zone = remember(rememberZoneChanges()) { ZoneId.systemDefault() }
    val spec: WidgetSpec? = remember(list, count, clock24, zone) {
        list?.let {
            OwnCards.notes(it, count, zone, clock24) ?: OwnCards.quiet(
                WidgetSource.NOTES,
                "No notes yet",
                OwnCards.NOTES_ICON
            )
        }
    }
    val description = remember(spec) { spec?.let { OwnCards.said(it) } ?: "Notes" }
    val design = remember(list, clock24, zone, stack) {
        list?.takeIf { stack }?.let { OwnDesigns.stack(it, zone, clock24) }
    }
    val body = remember(design) { design?.let(::noteStackBody) }
    OwnCard(
        WidgetSource.NOTES,
        height,
        spec,
        description,
        actions,
        cardTap = OwnTaps.OPEN,
        cardTapLabel = "open notes",
        body = body,
    )
}

