// LAST_UPDATED: [2026-12-23 Wed 23:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.terminal.OwnTaps
import com.mtwabpin.kolahal.widgets.TodoCardTag
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetTap
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/**
 * What a built-in card draws in a look of its own, in place of its kind's body
 * ([WidgetCard]'s `body`): the box it gets, and what a tap inside it sends.
 */
internal typealias OwnBody = @Composable (box: WidgetSizes.Box, onTap: ((WidgetTap) -> Unit)?) -> Unit

/** The room around a look of its own inside its card: a Plain card's, and a little more at the sides of a small one. */
internal fun ownRoom(box: WidgetSizes.Box): PaddingValues = when (box) {
    WidgetSizes.Box.LARGE -> PaddingValues(horizontal = 16.dp, vertical = 14.dp)
    WidgetSizes.Box.WIDE -> PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    WidgetSizes.Box.SMALL -> PaddingValues(horizontal = 12.dp, vertical = 8.dp)
}

/**
 * The pure parts of the looks that only Kolahal's own cards have: Next for Todos and Reminders,
 * Stack for Notes ([com.mtwabpin.kolahal.widgets.WidgetLook.NEXT],
 * [com.mtwabpin.kolahal.widgets.WidgetLook.STACK]). The card's words for a screen reader and its
 * taps are the ones [OwnCards] gives, except where a look says more.
 */
internal object OwnDesigns {
    // ---- todos: the next one first ----------------------------------------------------------

    /**
     * The Todos card in the Next look.
     * - [done] of [total] are ticked: the ring. [open] are the open ones in the list's order (the
     *   pinned ones first, [Todo.rank]), at most [OwnCards.MAX_TODOS]: the first is [next], the large
     *   one with its check.
     * - [undo] is the todo ticked last on this card, while it is still done: a tap on Undo opens it
     *   again, as a second tap on a ticked row does in the other looks.
     * - [tag]: the card's own tag ([TodoCardTag]), whose todos these are; null for all. The title says it.
     * - [follow]: a tall card's rows under its top row, in the list's order: the open ones after the two
     *   that row names, the next one and the "then" one, and those ticked on a row that wait to leave,
     *   struck through. So no todo is on the card twice.
     */
    @Immutable
    data class NextTodos(
        val done: Int,
        val total: Int,
        val open: List<Todo>,
        val undo: Todo?,
        val tag: String? = null,
        val follow: List<Todo> = open.drop(2),
    ) {
        /** How many are open, also those past [OwnCards.MAX_TODOS]. */
        val left: Int get() = total - done

        val next: Todo? get() = open.firstOrNull()

        /** How full the ring is. */
        val fraction: Float get() = if (total == 0) 0f else done.toFloat() / total

        /** What the ring says: "3/7". */
        val count: String get() = "$done/$total"
    }

    /**
     * The Next look of [list], all todos as the store gives them, or those of the card's [tag]. [last]
     * is the todo ticked last on the card, or null. [kept] are the todos ticked on a tall card's rows
     * that wait to leave, struck through ([OwnCards.todosShown]): they stay among its rows
     * ([NextTodos.follow]), in their place, and leave when the card forgets them.
     */
    fun nextTodos(list: List<Todo>, last: Long? = null, tag: String? = null, kept: Set<Long> = emptySet()): NextTodos {
        val open = list.filter { !it.done }.sortedWith(compareBy({ it.rank }, { it.id })).take(OwnCards.MAX_TODOS)
        val top = open.take(2).map { it.id }.toSet()
        return NextTodos(
            done = list.count { it.done },
            total = list.size,
            open = open,
            undo = last?.let { id -> list.firstOrNull { it.id == id && it.done } },
            tag = tag,
            follow = OwnCards.todosShown(list, kept).filter { it.id !in top }.take(OwnCards.MAX_TODOS - top.size),
        )
    }

    /** "4 left", or "All done" when none is open. */
    fun leftWords(t: NextTodos): String = if (t.left > 0) "${t.left} left" else "All done"

    /**
     * What a card's top row says under the next todo: the one after it, and with [rest] how many come
     * after that: "then Renew the passport · +2". Null when the next is the last one open. A tall card
     * lists the rest as rows ([NextTodos.follow]) and counts what is left out under them, so its line has no count.
     */
    fun thenWords(t: NextTodos, rest: Boolean = true): String? {
        val after = t.open.getOrNull(1) ?: return null
        val more = t.left - 2
        return "then ${after.text}" + if (rest && more > 0) " · +$more" else ""
    }

    /** How many open todos a tall card leaves out with the first [shown] of its rows under its top row: its "+3 more". A ticked row there is no open todo. */
    fun followMore(t: NextTodos, shown: Int): Int =
        (t.left - minOf(2, t.open.size) - t.follow.take(shown).count { !it.done }).coerceAtLeast(0)

    /**
     * The rows of a tall card two cells wide, under its next todo: every one after it. The second one is
     * among them, as this card has no "then" line ([thenWords]).
     */
    fun afterNext(t: NextTodos): List<Todo> = listOfNotNull(t.open.getOrNull(1)) + t.follow

    /** How many open todos that card leaves out with the first [shown] of [afterNext] on it. A ticked row there is no open todo. */
    fun afterNextMore(t: NextTodos, shown: Int): Int =
        (t.left - minOf(1, t.open.size) - afterNext(t).take(shown).count { !it.done }).coerceAtLeast(0)

    /** The height of the line with Undo and "+3 more" under the todos, in dp. */
    const val FOOT_DP = 20

    /**
     * The height of a todo's row under the next one, in dp: a row to tap, as tall as a list's
     * ([TAP_ROW_DP]), or as its line of [lineDp] where a larger font makes that taller.
     */
    fun followRowDp(lineDp: Int): Int = WidgetWords.textRowDp(TAP_ROW_DP, lineDp)

    /**
     * How many of the [count] rows of a tall card ([NextTodos.follow]) it shows in the [roomDp] under its top
     * row, each [followRowDp] tall with [ROW_GAP_DP] between two: as many as fit. The foot line
     * ([FOOT_DP]) is kept for "+3 more" only when rows are left out. Undo is on the top row's line.
     */
    fun followShown(count: Int, roomDp: Int, lineDp: Int): Int =
        WidgetWords.rowsShown(count, roomDp, followRowDp(lineDp), FOOT_DP, ROW_GAP_DP)

    /**
     * The height of each of the [shown] rows of a tall card, in dp, in the [roomDp] under its top row:
     * [followRowDp], or more where the rows have room to share, up to a list's tallest row
     * ([WidgetWords.ROW_MAX_DP]). With [more] left out, the foot line and its gap are kept first.
     */
    fun followHeightDp(shown: Int, roomDp: Int, lineDp: Int, more: Boolean): Float {
        val least = followRowDp(lineDp)
        if (shown <= 0) return least.toFloat()
        val room = roomDp - if (more) FOOT_DP + ROW_GAP_DP else 0
        val share = (room + ROW_GAP_DP).toFloat() / shown - ROW_GAP_DP
        return share.coerceIn(least.toFloat(), maxOf(least, WidgetWords.ROW_MAX_DP).toFloat())
    }

    /**
     * The card for a screen reader: "Todos: 4 open, 3 of 7 done. Next: Book the dentist". The
     * check and Undo are items of their own.
     */
    fun nextSaid(t: NextTodos): String {
        val open = if (t.left > 0) "${t.left} open" else "nothing open"
        val next = t.next?.let { ". Next: ${it.text}" }.orEmpty()
        return "${TodoCardTag.title(t.tag)}: $open, ${t.done} of ${t.total} done$next"
    }

    /** The check's tap, and a row's: mark [todo] done. The words are the Plain card's ([OwnCards.todos]). */
    fun doneTap(todo: Todo): WidgetTap =
        WidgetTap(args = OwnTaps.done(todo.id), label = "mark as done")

    /** Undo's tap: open [todo] again. */
    fun undoTap(todo: Todo): WidgetTap =
        WidgetTap(args = OwnTaps.undo(todo.id), label = "mark as not done")

    /** The tap of a todo's words: its page in the Todo window. */
    fun openTap(todo: Todo): WidgetTap =
        WidgetTap(args = OwnTaps.open(todo.id), label = OPEN_TODO)

    /** What a tap on a todo's words does, for a screen reader. */
    const val OPEN_TODO = "open todo"

    /** A todo's dot ([WidgetSpec.Row.markTap]): ticks [todo], or opens it again once it is done. */
    fun markTap(todo: Todo): WidgetTap = if (todo.done) undoTap(todo) else doneTap(todo)

    // ---- reminders: a timeline --------------------------------------------------------------

    /** The pill empties over this last stretch before a reminder: full an hour before, empty at its time. */
    const val PILL_MS = 60 * 60_000L

    /**
     * The next reminder in the Next look: its [text], the time to it ([until]: "in 42m"), when it
     * is due with how it repeats ([time]: "19:30 · every Mon"), and how full its pill
     * is ([left], 1 an hour or more before, 0 at its time).
     */
    @Immutable
    data class Due(val text: String, val until: String, val time: String, val left: Float)

    /** A later reminder on the line: its [text] and when it is due, short ([OwnCards.shortWhen]). */
    @Immutable
    data class Later(val text: String, val time: String)

    /** The Reminders card in the Next look: the [next] one and the [later] ones, at most [OwnCards.MAX_REMINDERS], or more in a tall card. */
    @Immutable
    data class Timeline(val next: Due, val later: List<Later>)

    /**
     * The time from [now] to [at] as the terminal writes a span ([TimeFormats.duration]),
     * from [OwnCards.untilParts] and its rounding: "in 42m", "in 13h", "in 2d", or "now" when the time has come.
     */
    fun untilWords(at: Long, now: Long): String {
        val (value, unit) = OwnCards.untilParts(at, now)
        val letter = when (unit) {
            null -> return value
            "min" -> "m"
            "h" -> "h"
            else -> "d"
        }
        return "in $value$letter"
    }

    /** How full the pill is at [now] for a reminder at [at]: the part of the last hour that is left ([PILL_MS]). */
    fun pillLeft(at: Long, now: Long): Float = ((at - now).toFloat() / PILL_MS).coerceIn(0f, 1f)

    /**
     * The Next look of [list], which is soonest first, at [now] (milliseconds), with [most] later ones at most. Null with no
     * reminders: the card then says so. It is made again each minute, so the pill empties and the
     * time counts down with no run and no read.
     */
    fun timeline(
        list: List<Reminder>,
        now: Long,
        zone: ZoneId,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
        most: Int = OwnCards.MAX_REMINDERS,
    ): Timeline? {
        val r = list.firstOrNull() ?: return null
        // A rule that can't be read has no words. It must not end the card: such a reminder fires once.
        val repeat = r.repeat?.let { rule -> runCatching { " · ${Repeat.label(rule)}" }.getOrNull() }.orEmpty()
        val time = TimeFormats.whenLabel(r.at, now, zone, clock24, locale, capital = true) + repeat
        return Timeline(
            Due(r.text.trim(), untilWords(r.at, now), time, pillLeft(r.at, now)),
            list.drop(1).take(most).map {
                Later(it.text.trim(), OwnCards.shortWhen(it.at, now, zone, clock24, locale))
            },
        )
    }

    /** What a one-row card says beside the pill: "19:30 · then Water plants, Wed". */
    fun pillLine(t: Timeline): String =
        t.later.firstOrNull()?.let { "${t.next.time} · then ${it.text}, ${it.time}" } ?: t.next.time

    // ---- notes: a stack of paper ------------------------------------------------------------

    /**
     * The Notes card in the Stack look: the first note's [text] (a pinned one, or else the newest), when it was written ([at], with
     * its date always written out, as the Plain card's caption), and how many notes there are.
     */
    @Immutable
    data class NoteStack(val text: String, val at: String, val count: Int) {
        /** The sheets behind the top one: one for each other note, at most two. */
        val behind: Int get() = (count - 1).coerceIn(0, 2)
    }

    /** The Stack look of [list], which has the pinned notes first, then the newest. Null with no notes: the card then says so. */
    fun stack(
        list: List<Note>,
        zone: ZoneId = ZoneId.systemDefault(),
        clock24: Boolean = true,
        locale: Locale = Locale.getDefault()
    ): NoteStack? {
        val first = OwnCards.notes(list, 1, zone, clock24, locale) ?: return null
        val written = Instant.ofEpochMilli(list[0].updated).atZone(zone)
        val at = written.format(TimeFormats.dayFormat(locale)) + " " +
                TimeFormats.clockFormat(clock24, locale).format(written)
        return NoteStack(first.text, at, list.size)
    }

    /** "3 notes", "1 note". */
    fun countWords(count: Int): String = if (count == 1) "1 note" else "$count notes"

    /** The tap of the + that starts a new note ([OwnTaps.NEW]). */
    val NEW_NOTE = WidgetTap(args = OwnTaps.NEW, label = "new note")
}
