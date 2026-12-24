// LAST_UPDATED: [2026-12-24 Thu 12:39]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.TimeFormats
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale

/**
 * How the Todo list orders its open todos, its Sort menu. The choice is remembered with the todos
 * ([TodoStore.sort]): the Todos card, the `todo` command's numbers and a plugin's `todos.list()`
 * follow it too.
 */
enum class TodoSort(val key: String, val label: String) {
    /** The order you give them: a todo goes last when it is added, and a drag or Move up and Move down move it. */
    CUSTOM("custom", "Custom"),

    /** The dated ones first, the soonest (the overdue ones) first; the others after them, in your order. */
    DUE("due", "By due date");

    companion object {
        /** The sort stored as [key]; Custom for none, or one this version doesn't know. */
        fun of(key: String?): TodoSort = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

/** The todo list's order, the same everywhere: the Todo window, the Todos card, `todo` and `todos.list()`. Pure. */
object TodoOrder {
    /** Your own order: by [Todo.position], then by id, which is the order they were added in. */
    private val custom: Comparator<Todo> = compareBy<Todo>({ it.position }, { it.id })

    /**
     * By due day, for todos that are not pinned: the dated ones first, the earliest day first, so the
     * overdue ones lead; on one day the one without a time first, then by time. The undated ones come
     * after, among themselves equal: the caller's next comparison (your order) decides.
     */
    private val byDue = Comparator<Todo> { a, b ->
        val ad = a.dueDay
        val bd = b.dueDay
        when {
            a.pinned || b.pinned -> 0
            ad == null && bd == null -> 0
            ad == null -> 1
            bd == null -> -1
            ad != bd -> ad.compareTo(bd)
            else -> compareValues(a.dueTime?.toSecondOfDay() ?: -1, b.dueTime?.toSecondOfDay() ?: -1)
        }
    }

    /**
     * The order of open todos: the pinned ones first, in your order (a pin keeps its place among them),
     * then the others, in your order or by due day ([sort]). Done or not plays no part: a done todo
     * is compared as if it were open, which gives it its [Todo.rank].
     */
    fun comparator(sort: TodoSort): Comparator<Todo> {
        val pinnedFirst = compareByDescending<Todo> { it.pinned }
        return when (sort) {
            TodoSort.CUSTOM -> pinnedFirst.then(custom)
            TodoSort.DUE -> pinnedFirst.then(byDue).then(custom)
        }
    }

    /**
     * [rows] as the list shows them: the open todos in the order of [sort] ([comparator]), then the
     * done ones in the order they come in (the store gives them the last one done first). Each todo
     * gets its [Todo.rank]: its place in that order among all of them, a done one's as if it were
     * open. A card that keeps a ticked todo in its place sorts by it.
     */
    fun arrange(rows: List<Todo>, sort: TodoSort): List<Todo> {
        val ranks = HashMap<Long, Int>(rows.size * 2)
        rows.sortedWith(comparator(sort)).forEachIndexed { i, t -> ranks[t.id] = i }
        val ranked = rows.map { it.copy(rank = ranks.getValue(it.id)) }
        return ranked.filter { !it.done }.sortedBy { it.rank } + ranked.filter { it.done }
    }

    /**
     * The todos in the group [todo] moves in with Move up and Move down, or a drag: the open ones
     * pinned as it is, in your order. Empty for a done todo.
     */
    fun group(all: List<Todo>, todo: Todo): List<Todo> =
        if (todo.done) emptyList() else all.filter { !it.done && it.pinned == todo.pinned }.sortedWith(custom)

    /**
     * The ids of [group] with [id] moved [by] places (−1 up, 1 down). Null when it can't move so far:
     * it is first or last already, or not in the group.
     */
    fun moved(group: List<Long>, id: Long, by: Int): List<Long>? {
        val from = group.indexOf(id)
        val to = from + by
        if (from < 0 || to !in group.indices) return null
        return group.toMutableList().apply { add(to, removeAt(from)) }
    }
}

/** A todo's due day as the list, the card and the log say it, and when its reminder goes. Pure. */
object TodoDue {
    /**
     * The due chip's words: "Yesterday", "Today", "Tomorrow", else the day ("Fri 19 Dec", with the
     * year when it isn't this year's), as [TimeFormats.dayName] says a day; with a time after it in
     * the clock's form ("Today 18:30", "Tomorrow 6:30 PM").
     */
    fun words(
        day: LocalDate,
        time: LocalTime?,
        today: LocalDate,
        clock24: Boolean,
        locale: Locale = Locale.getDefault(),
    ): String {
        val name = TimeFormats.dayName(day, today, locale)
        return if (time == null) name else name + " " + TimeFormats.clockFormat(clock24, locale).format(time)
    }

    /** [todo]'s chip words, or null when it has no due day. */
    fun words(todo: Todo, today: LocalDate, clock24: Boolean, locale: Locale = Locale.getDefault()): String? =
        todo.dueDay?.let { words(it, todo.dueTime, today, clock24, locale) }

    /** Whether a todo due on [day] is overdue on [today]: from the day after, as "Yesterday" and older. */
    fun overdue(day: LocalDate, today: LocalDate): Boolean = day.isBefore(today)

    /** When the reminder of a todo due on [day] at [time] goes, in milliseconds, in [zone]. */
    fun at(day: LocalDate, time: LocalTime, zone: ZoneId): Long =
        day.atTime(time).atZone(zone).toInstant().toEpochMilli()

    /** [day] at [time] as a plugin gets it (`todos.list()`'s `due`): seconds since 1970, midnight in [zone] for a day alone. */
    fun seconds(day: LocalDate, time: LocalTime?, zone: ZoneId): Long =
        day.atTime(time ?: LocalTime.MIDNIGHT).atZone(zone).toEpochSecond()

    /**
     * A typed todo and its due day: `pay rent due fri` is "pay rent", due on Friday. The last `due`
     * or `by` whose words after it are all a day ([TimeSpec.parseDue]) splits them. Without one, the last words do
     * when they are a day by the rule `remind` has ([ReminderPhrase.endsWithATime]): `call mom tomorrow`, `gym on fri`,
     * but not `pack for sat`. Else the whole text is the todo, as in "pay the dues" or "due date for the tax form".
     * Without Lab's Answers only `due` splits them.
     */
    fun split(typed: String, now: LocalDateTime): Pair<String, TimeSpec.Due?> {
        val words = Regex("\\S+").findAll(typed).toList()
        val more = Lab.has(Lab.Feature.ANSWERS)
        val dueWords = if (more) DUE_WORDS else setOf("due")
        for (i in words.indices.reversed()) {
            if (i == 0 || words[i].value.lowercase(Locale.ROOT) !in dueWords) continue
            val after = words.drop(i + 1).map { it.value }
            val due = TimeSpec.parseDue(after, now)?.takeIf { it.consumed == after.size } ?: continue
            return typed.substring(0, words[i].range.first).trim() to due
        }
        if (more) for (i in 1 until words.size) {
            val tail = words.drop(i).map { it.value }
            if (!ReminderPhrase.endsWithATime(tail)) continue
            // "due tomorrow" alone is no todo with a day. An hour before 6 more likely isn't one: "meet at 5".
            if (words[i - 1].value.lowercase(Locale.ROOT) in DUE_WORDS) break
            val due = TimeSpec.parseDue(tail, now)
                ?.takeIf { it.consumed == tail.size && (it.time == null || !TimeSpec.inTheSmallHours(it.day.atTime(it.time))) }
                ?: continue
            return typed.substring(0, words[i].range.first).trim() to due
        }
        return typed.trim() to null
    }

    private val DUE_WORDS = setOf("due", "by")

    /** A time of day as the table keeps it: minutes from midnight. */
    fun minutes(time: LocalTime): Int = time.hour * 60 + time.minute

    /** The time of day [minutes] from midnight, or null when it is no time of day (a hand-edited backup). */
    fun time(minutes: Int?): LocalTime? = minutes?.takeIf { it in 0 until 24 * 60 }?.let { LocalTime.of(it / 60, it % 60) }

    /** The day [text] (`2026-12-19`, as the table keeps it), or null. */
    fun day(text: String?): LocalDate? = text?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
}

/**
 * What becomes of a todo's reminder when the todo changes. [TodoStore] keeps one reminder for a todo
 * with a due time and Remind me, and carries out the [Plan]. Pure.
 */
object TodoReminder {
    /** What to do with a todo's reminder. */
    sealed interface Plan {
        /** Nothing: the reminder matches the todo, went off already, or there is none and none is due. */
        data object Keep : Plan

        /** The reminder is at the todo's time: it takes the todo's text, and its alarm stays as it was set. */
        data object Retext : Plan

        /** A reminder at [at], in milliseconds, in place of the one still to come, if there is one. */
        data class SetAt(val at: Long) : Plan

        /** The reminder still to come goes, its alarm too. */
        data object Cancel : Plan

        /** The todo is done and its reminder went off already: the notification goes. */
        data object TakeNotification : Plan
    }

    /** When [todo]'s reminder is due in [zone], in milliseconds. Null when it is done, or has no time or no Remind me. */
    fun due(todo: Todo, zone: ZoneId): Long? {
        if (todo.done || !todo.remind) return null
        val day = todo.dueDay ?: return null
        val time = todo.dueTime ?: return null
        return TodoDue.at(day, time, zone)
    }

    /**
     * What to do with [todo]'s reminder at [now] (milliseconds).
     * - [hasOne]: the todo has a reminder, one still to come or one that went off.
     * - [pending]: that reminder while it is still to come, else null.
     * - A pending one at the todo's time stays, also when that time has passed: its alarm may come
     *   late (Android delays one that isn't exact, or while the phone is idle), and it still goes off.
     * - Else a time ahead of [now] makes a reminder, and one that has passed makes none. With
     *   [passedFires] it makes one too, which goes off at once.
     */
    fun plan(
        todo: Todo,
        hasOne: Boolean,
        pending: Reminder?,
        now: Long,
        zone: ZoneId,
        passedFires: Boolean = false,
    ): Plan {
        val due = due(todo, zone)
        if (pending != null && pending.at == due) return if (pending.text == todo.text) Plan.Keep else Plan.Retext
        return when {
            due != null && (passedFires || due > now) -> Plan.SetAt(due)
            pending != null -> Plan.Cancel
            hasOne && todo.done -> Plan.TakeNotification
            else -> Plan.Keep
        }
    }
}
