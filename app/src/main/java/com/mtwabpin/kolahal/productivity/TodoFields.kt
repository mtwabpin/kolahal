// LAST_UPDATED: [2026-12-23 Wed 02:10]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.time.ZoneId

/**
 * What a todo's fields may hold, whoever fills them: its page ([com.mtwabpin.kolahal.terminal.TodoActions]), a command,
 * or a plugin ([com.mtwabpin.kolahal.script.PluginItems]).
 */
object TodoFields {
    /**
     * Whether the change from [now] to [next] turns Remind me on, or moves its time, to a time
     * that isn't ahead of [at] (milliseconds) in [zone]. No reminder is made then. A todo changed
     * in other ways after its time doesn't count.
     */
    fun remindPassed(now: TodoStore.Fields, next: TodoStore.Fields, at: Long, zone: ZoneId): Boolean {
        if (!next.remind || (now.remind && now.dueDay == next.dueDay && now.dueTime == next.dueTime)) return false
        val day = next.dueDay ?: return false
        val time = next.dueTime ?: return false
        return TodoDue.at(day, time, zone) <= at
    }

    /** What a todo's page shows of [todo] and can change: all but whether it is done and its place. */
    fun fieldsOf(todo: Todo): TodoStore.Fields =
        TodoStore.Fields(todo.text, todo.description, todo.dueDay, todo.dueTime, todo.remind, todo.pinned, todo.tags)

    /**
     * The fields [next] as a todo's page keeps them, over [now], as the store would hold them: the
     * text on one line, a `#tag` typed in it moved to the tags ([TodoTags.split]), and text that
     * is empty, or only tags, kept as it was in [now]; the description trimmed, none when blank; a
     * time only with a day, Remind me only with a time.
     */
    fun kept(now: TodoStore.Fields, next: TodoStore.Fields): TodoStore.Fields {
        val typed = TodoTags.split(oneLine(next.text))
        val time = next.dueTime.takeIf { next.dueDay != null }
        return next.copy(
            text = typed.text.ifEmpty { now.text },
            description = next.description?.trim()?.takeIf { it.isNotEmpty() },
            dueTime = time,
            remind = next.remind && time != null,
            tags = TodoTags.merged(next.tags, typed.tags),
        )
    }

    /** [text] as a todo's text: trimmed, each line break (and the space around it) one space. A todo is one paragraph. */
    fun oneLine(text: String): String = text.trim().replace(Regex("\\s*[\\r\\n]+\\s*"), " ")
}
