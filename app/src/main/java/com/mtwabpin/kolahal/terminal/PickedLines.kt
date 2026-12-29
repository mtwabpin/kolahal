// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The log lines picked to copy, star or delete together: Select lines in a line's sheet picks the first, then a tap on a line
 * picks it or lets it go. Each thing done with them, and letting the last one go, ends it.
 */
class PickedLines(private val logs: LogRepository, private val host: Host) {
    interface Host {
        /** Runs [block] beside the main thread, after the deletes before it. */
        fun io(block: suspend () -> Unit)
        fun copy(lines: List<LogEntry>)

        /** Dismisses the notifications that [lines] are about, if deleting a line does that ([DismissOnDelete]). */
        fun dismiss(lines: List<LogEntry>)

        /** Shows Undo for a few seconds. Any thread. */
        fun offerUndo(offer: UndoOffer)

        /** Says that so many [lines] couldn't be deleted. Any thread. */
        fun notDeleted(lines: Int)
    }

    private val _ids = MutableStateFlow<Set<Long>?>(null)

    /** The lines picked, by id. Null while none are being picked. */
    val ids: StateFlow<Set<Long>?> = _ids.asStateFlow()

    val on: Boolean get() = _ids.value != null

    fun start(entry: LogEntry) {
        _ids.value = setOf(entry.id)
    }

    /** Picks [entry], or lets it go. False when no lines are being picked: then the tap is the line's own. */
    fun toggle(entry: LogEntry): Boolean {
        if (!on) return false
        _ids.update { toggled(it.orEmpty(), entry.id) }
        return true
    }

    fun end() {
        _ids.value = null
    }

    fun copy() = done { host.copy(it) }

    /** Stars them all, or with [starred] false takes the stars away. */
    fun star(starred: Boolean) = done { lines -> lines.filter { it.starred != starred }.forEach { logs.setStarred(it.id, starred) } }

    /** Deletes them, with Undo. Their notifications go once Undo no longer shows, as after a swipe. */
    fun delete() = done { picked ->
        val lines = picked.filter { runCatching { logs.delete(it.id) }.isSuccess }
        if (lines.size < picked.size) host.notDeleted(picked.size - lines.size)
        if (lines.isNotEmpty()) host.offerUndo(
            // One step in the log, as one line's delete is: they fade out, and in again on Undo.
            UndoOffer(deletedText(lines.size), expire = { host.dismiss(lines) }, oneLine = true) { host.io { lines.forEach(logs::restore) } }
        )
    }

    /** Ends the picking and hands [work] the lines as they are now, in the log's order. One deleted meanwhile isn't among them. */
    private fun done(work: (List<LogEntry>) -> Unit) {
        val ids = _ids.value ?: return
        end()
        host.io { logs.byIds(ids).sortedBy { it.id }.takeIf { it.isNotEmpty() }?.let(work) }
    }

    companion object {
        /** [ids] with [id] picked, or let go. Null once none is left. */
        internal fun toggled(ids: Set<Long>, id: Long): Set<Long>? = (if (id in ids) ids - id else ids + id).takeIf { it.isNotEmpty() }

        internal fun deletedText(count: Int): String = if (count == 1) "Line deleted" else "$count lines deleted"
    }
}
