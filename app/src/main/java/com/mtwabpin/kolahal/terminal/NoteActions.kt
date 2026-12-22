// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.NoteText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * The Notes window's editor (`gui notes`): which note is open, and its saves. [NotesViewModel] holds one.
 * - The open note is a [Draft]: its title and body fields' text. It lives here, not on the screen,
 *   so a save when the screen goes away still has it.
 * - What is typed is saved [SAVE_AFTER] after the last key, and when the editor closes ([close]):
 *   Back, or the window closing. The window saves it too when it goes to the background ([flush]).
 * - A save writes the one note. Nothing reads the whole list while a note is typed.
 * - A new note left empty is not kept. An existing note emptied and left is deleted, with Undo, as
 *   Delete in the menu does ([delete]).
 * - Writes run one at a time on their own thread, in the order they were asked for.
 * - A save that fails (the storage is full) says so, and what is typed stays in the editor: the next
 *   save tries again, and Back opens the editor again.
 */
class NoteActions(context: Context, private val scope: CoroutineScope, private val host: Host) {
    /** What the editor needs from the view model. */
    fun interface Host {
        /** Shows [text] on the window's page, with Undo when [undo] is given, and writes it in the log. */
        fun notice(text: String, undo: (() -> Unit)?)
    }

    private val store = NoteStore.get(context)
    private val writes = Dispatchers.IO.limitedParallelism(1)

    /**
     * A note in the editor. [start] is the note as it was opened, null for a new one.
     * - [title] and [body] are its fields: its first line, and the lines after it.
     * - [edited] is when it was last saved, null while a new note isn't yet.
     */
    class Draft internal constructor(val start: Note?) {
        val title = TextFieldState(NoteText.split(start?.text.orEmpty()).first)
        val body = TextFieldState(NoteText.split(start?.text.orEmpty()).second)

        private val _edited = MutableStateFlow(start?.updated)
        val edited: StateFlow<Long?> = _edited.asStateFlow()

        /** The note's id once it is in the database. Read and written on the writes' thread only. */
        internal var id: Long? = start?.id

        /** The note as last written, never empty: what Undo of a delete puts back. */
        internal var saved: Note? = start
        internal var autosave: Job? = null

        /** Whether the last save failed. Read and written on the writes' thread only. */
        internal var failed = false

        internal fun savedAt(note: Note) {
            saved = note
            _edited.value = note.updated
        }

        /** The fields' text now, as a note's text. Read it on the main thread. */
        internal fun typed(): Pair<String, String> = title.text.toString() to body.text.toString()
    }

    private val _draft = MutableStateFlow<Draft?>(null)

    /** The note open in the editor, or null while the list shows. */
    val draft: StateFlow<Draft?> = _draft.asStateFlow()

    /** Opens the editor on a new note. */
    fun openNew() = show(Draft(null))

    /** Opens the editor on [note]. */
    fun open(note: Note) = show(Draft(note))

    /**
     * Opens note [id] in the editor: a tap on the line `note <text>` printed, which opened the Notes
     * window. A note deleted since says so instead.
     */
    fun openById(id: Long) {
        scope.launch {
            val note = withContext(writes) { runCatching { store.byId(id) }.getOrNull() }
            if (note == null) return@launch host.notice("Note not found\nIt was deleted", undo = null)
            open(note)
        }
    }

    @OptIn(FlowPreview::class)
    private fun show(draft: Draft) {
        close()
        _draft.value = draft
        draft.autosave = scope.launch {
            snapshotFlow { draft.title.text to draft.body.text }
                .drop(1)
                .debounce(SAVE_AFTER)
                .collect { (title, body) -> write(draft, title.toString(), body.toString()) }
        }
    }

    /** Saves what is typed now, and keeps the editor open: the app went to the background. */
    fun flush() {
        val d = _draft.value ?: return
        val (title, body) = d.typed()
        scope.launch { write(d, title, body) }
    }

    /**
     * Closes the editor and saves the note. An empty one is not kept: a new one is dropped, one that
     * was there before is deleted, with Undo. When it can't be saved, the editor opens on it again,
     * unless another note is open by then; not with [last], as the window itself closes.
     */
    fun close(last: Boolean = false) {
        val d = _draft.value ?: return
        _draft.value = null
        d.autosave?.cancel()
        val (title, body) = d.typed()
        scope.launch {
            if (!NoteText.isBlank(title, body)) {
                if (!write(d, title, body, closing = true) && !last) reopen(d)
                return@launch
            }
            val gone = withContext(writes) {
                saving(NOT_DELETED) {
                    d.id?.let { id ->
                        store.remove(id)
                        // One made in this editor and emptied again is dropped as a new empty one is.
                        d.saved?.takeIf { d.start != null }
                    }
                }
            } ?: return@launch
            host.notice("Deleted empty note") { putBack(gone) }
        }
    }

    /** Opens the editor on [d] again: its last save or its delete failed. */
    private fun reopen(d: Draft) {
        if (_draft.value == null) show(d)
    }

    /**
     * Delete in the editor's menu: deletes the note and closes the editor, with Undo. Undo keeps what
     * was typed. When it can't be deleted, the editor opens on it again.
     */
    fun delete() {
        val d = _draft.value ?: return
        _draft.value = null
        d.autosave?.cancel()
        val (title, body) = d.typed()
        scope.launch {
            // A new note that was never saved has nothing to delete.
            val saved = withContext(writes) { d.saved.takeIf { d.id != null } } ?: return@launch
            withContext(writes) { saving(NOT_DELETED) { store.remove(saved.id) } } ?: return@launch reopen(d)
            val gone = if (NoteText.isBlank(title, body)) saved
            else saved.copy(text = NoteText.join(title, body), updated = System.currentTimeMillis())
            host.notice("Deleted note") { putBack(gone) }
        }
    }

    /** Delete in a note's long-press menu on the list: deletes [note], with Undo, which puts it back as it was. */
    fun remove(note: Note) {
        scope.launch {
            withContext(writes) { saving(NOT_DELETED) { store.remove(note.id) } } ?: return@launch
            host.notice("Deleted note") { putBack(note) }
        }
    }

    /**
     * Pin to top or Unpin in a note's long-press menu on the list: [pinned] true puts [note] in the
     * Pinned group, false back to its place by its last edit. The list reads the notes again.
     */
    fun pin(note: Note, pinned: Boolean) {
        scope.launch(writes) { saving(NOT_SAVED) { store.setPinned(note.id, pinned) } }
    }

    private fun putBack(note: Note) {
        scope.launch(writes) { saving(NOT_SAVED) { store.restore(note) } }
    }

    /** Runs [block]. When it fails, the page says [what] and why, and this returns null. */
    private fun <T> saving(what: String, block: () -> T): T? =
        Saving.orSay(what, { host.notice(it, undo = null) }, block)

    /**
     * Writes the note of [title] and [body], unless it is empty or as it was. False when it can't be
     * stored: [d] stays as last saved, so the next save tries again. The page says so at the first
     * failure, not again at each pause in typing, and once more when the editor is [closing].
     */
    private suspend fun write(d: Draft, title: String, body: String, closing: Boolean = false): Boolean = withContext(writes) {
        if (NoteText.isBlank(title, body)) return@withContext true
        val text = NoteText.join(title, body)
        if (text == d.saved?.text) return@withContext true
        val told = d.failed && !closing
        val note = Saving.orSay(NOT_SAVED, { if (!told) host.notice(it, undo = null) }) {
            val now = System.currentTimeMillis()
            val id = d.id
            if (id == null) Note(store.add(text, now), text, now, now)
            else {
                val was = d.saved ?: Note(id, text, now, now)
                // A pinned note stays pinned: an edit sets only the text and the time.
                val note = was.copy(text = text, updated = now)
                // Deleted meanwhile (`notes rm`): the editor still has it, so it comes back.
                if (!store.edit(id, text, now)) store.restore(note)
                note
            }
        }
        d.failed = note == null
        if (note != null) {
            d.id = note.id
            d.savedAt(note)
        }
        note != null
    }

    companion object {
        /** How long after the last key the note is saved. */
        val SAVE_AFTER = 600.milliseconds

        /** What a save and a delete that fail say, over the reason. */
        const val NOT_SAVED = "Couldn't save the note"
        const val NOT_DELETED = "Couldn't delete the note"
    }
}
