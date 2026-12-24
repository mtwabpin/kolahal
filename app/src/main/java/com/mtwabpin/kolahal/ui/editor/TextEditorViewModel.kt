// LAST_UPDATED: [2026-12-25 Fri 01:09]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.documents.Documents
import com.mtwabpin.kolahal.documents.LineEnding
import com.mtwabpin.kolahal.documents.TextDocument
import com.mtwabpin.kolahal.documents.TextFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds

/**
 * The text editor's view model: one file open in [com.mtwabpin.kolahal.ui.TextEditorActivity].
 * - It holds the editor's state ([EditorState]), so the text, cursor and undo history live through
 *   a rotation or any other change that makes Android build the window again.
 * - It asks the Model ([TextDocument]) to read, save and keep drafts, off the main thread and one
 *   call at a time, and turns the answers into what the screen shows.
 * - The file's text is never put in the saved instance state: that must stay under about 1 MB.
 *   After Android has closed the editor, the text comes back from the file and its draft. Only
 *   the cursor and the wrap choice are saved.
 */
class TextEditorViewModel(app: Application, private val saved: SavedStateHandle) :
    AndroidViewModel(app) {
    /** What the window shows. */
    sealed interface Phase {
        data object Loading : Phase

        /** The editor, on [state]. */
        class Editing internal constructor(internal val state: EditorState) : Phase

        /** The file can't be shown. [title] says what, [why] in a sentence or two. */
        data class Failed(val title: String, val why: String) : Phase
    }

    /** What the activity must do: only it can open pickers and windows. */
    sealed interface Event {
        /** Close this window: the file is closed. */
        data object Close : Event

        /** Ask where to save the text as another file. */
        data object AskSaveAs : Event

        /** The text now lives in [uri]. Open that file, and close this window. */
        data class Moved(val uri: Uri) : Event

        /** Ask for the same file again, from its folder. The picker starts in [folder] when it is known. */
        data class AskFromFolder(val folder: Uri?) : Event
    }

    var phase by mutableStateOf<Phase>(Phase.Loading)
        private set

    /** The file's name, for the title and the window's name in Recents. */
    var name by mutableStateOf("")
        private set

    /** Whether long lines wrap. It starts from the kind of file ([EditorLogic.wrapsByDefault]). */
    var wrap by mutableStateOf(false)
        private set

    /** True while the editor asks whether to overwrite a file that changed since it was read. */
    var askOverwrite by mutableStateOf(false)
        private set

    /** True while the editor asks what to do with unsaved changes before it closes. */
    var askClose by mutableStateOf(false)
        private set

    /**
     * True when Android may have given the file read-only, and opening it again from its folder can
     * help: a file from the picker's Recent, or one another app shared to read only. The menu then
     * offers "Open from its folder…".
     */
    var reopenHelps by mutableStateOf(false)
        private set

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 4)
    val events: SharedFlow<Event> = _events

    private var uri: Uri? = null

    /**
     * A picker's answer that came while the file was still being read. Android had closed the editor behind the
     * picker: the window is built again, and its answer comes before the text is back. It runs once the text shows.
     */
    private var answer: (() -> Unit)? = null

    @Volatile
    private var document: TextDocument? = null
    private val editing get() = (phase as? Phase.Editing)?.state

    /** The Model's calls run here: one at a time and in order, so a draft can't be written after a newer one. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    /** The file work on [io] that is waiting or running ([onFile]). Leaving the editor waits only when there is none. */
    private val fileWork = java.util.concurrent.atomic.AtomicInteger()

    /** Runs [block] on [io], counted in [fileWork] while it waits and runs. */
    private suspend fun <T> onFile(block: suspend CoroutineScope.() -> T): T {
        fileWork.incrementAndGet()
        try {
            return withContext(io, block)
        } finally {
            fileWork.decrementAndGet()
        }
    }

    /** The file is closed, or its text moved to another file: no draft is written for it any more. */
    @Volatile
    private var done = false

    /**
     * The text that needs no draft written: the one last written, or one the user discarded.
     * It is the same object as the editor's text, not only equal to it. Read and set on [io] only,
     * in the order of the Model's calls.
     */
    private var drafted: String? = null

    /** Opens the file at [uri]. Later calls do nothing: the window is built again, the file is already open. */
    fun open(uri: Uri) {
        if (this.uri != null) return
        this.uri = uri
        val app = getApplication<Application>()
        name = TextDocument.nameIn(uri.toString())
        val source = Documents.source(app)
        source.refusal(uri)?.let {
            phase = Phase.Failed("Can't open this", "$it.")
            return
        }
        reopenHelps = source.reopenHelps(uri)
        viewModelScope.launch {
            val doc = Documents.open(app, uri)
            val opened = onFile {
                // Whatever goes wrong, the window says so instead of stopping.
                runCatching { doc.open() }.getOrElse {
                    TextDocument.Opened.Unavailable(
                        it.message ?: it.javaClass.simpleName, null
                    )
                }
                    .also {
                        if (it is TextDocument.Opened.Ready) runCatching {
                            Documents.remember(
                                app,
                                uri,
                                doc.name
                            )
                        }
                    }
            }
            document = doc
            name = doc.name
            wrap = saved[KEY_WRAP] ?: EditorLogic.wrapsByDefault(doc.name)
            when (opened) {
                is TextDocument.Opened.Ready -> show(opened.text, opened.saved, notes(doc, opened))
                is TextDocument.Opened.Refused -> phase =
                    Phase.Failed("Can't edit ${doc.name}", opened.why)

                is TextDocument.Opened.Unavailable -> {
                    val draft = opened.draft
                    if (draft == null) {
                        // It can't be opened again from the recent list either. One that its app still has stays
                        // there: a file in the cloud opens again once there is internet.
                        if (!opened.listed) onFile { Documents.forget(app, uri.toString()) }
                        phase = Phase.Failed("Can't open ${doc.name}", "${opened.why}.")
                    } else {
                        show(
                            draft, "", EditorMessage(
                                "${opened.why}. Your unsaved text is here · tap to save it as another file",
                                EditorMessage.Kind.ERROR,
                                action = { _events.tryEmit(Event.AskSaveAs) },
                            )
                        )
                    }
                }
            }
            answer?.also { answer = null }?.invoke()
        }
    }

    /**
     * What to say when a file opens, or null: unsaved text came back, it can't be written, or it
     * will be slow. When the file was opened read-only and opening it from its folder can help, a
     * tap on the message does that.
     */
    private fun notes(doc: TextDocument, opened: TextDocument.Opened.Ready): EditorMessage? {
        val readOnly = !doc.writable
        // The message has two lines: what a tap does comes first, so it is not cut off.
        val notes = listOfNotNull(
            when {
                !readOnly -> null
                reopenHelps -> READ_ONLY_REOPEN
                else -> "Kolahal can't write this file: use Save as"
            },
            when {
                opened.changedSince -> "Your unsaved changes are back. The file has changed since: saving asks first"
                opened.restored -> "Your unsaved changes are back"
                else -> null
            },
            "Mixed line endings: saving writes them all as ${doc.format.lineEnding.name}".takeIf { doc.format.mixed },
            "A big file: typing is slow".takeIf { opened.text.length >= TextFiles.SLOW_FROM },
        )
        if (notes.isEmpty()) return null
        return EditorMessage(
            notes.joinToString(" · "),
            EditorMessage.Kind.NOTE,
            action = if (readOnly && reopenHelps) ::askFromFolder else null
        )
    }

    private fun show(text: String, savedText: String, message: EditorMessage?) {
        // A file opens at its start. After Android closed the editor, the cursor is where it was.
        val start = (saved.get<Int>(KEY_START) ?: 0).coerceIn(0, text.length)
        val end = (saved.get<Int>(KEY_END) ?: start).coerceIn(0, text.length)
        val state = EditorState(
            initial = text,
            value = TextFieldValue(text, TextRange(start, end)),
            saved = savedText,
            limit = EditorLimit(TextFiles.MAX_CHARS, TextFiles.MAX_LINES),
        )
        state.message = message
        phase = Phase.Editing(state)
        // A draft follows the typing, a moment after it stops.
        viewModelScope.launch {
            snapshotFlow { state.value.text }.drop(1).collectLatest { typed ->
                delay(DRAFT_AFTER)
                keepDraft(typed).join()
            }
        }
    }

    /** Writes [text] as the draft, after the Model's earlier calls. The write is not canceled with the view model. */
    @Suppress("StringReferentialEquality")
    private fun keepDraft(text: String) = background.launch(io) {
        val doc = document ?: return@launch
        // Identity on purpose: a cheap check for the very string already written. An equal copy only costs one more write.
        if (done || text === drafted) return@launch
        runCatching { doc.keepDraft(text) }.onSuccess { drafted = text }
    }

    /**
     * The window is leaving the screen. Android may close the editor at any time from now on.
     * - The draft is written before this returns: a draft is a small file of the app's own, so that
     *   takes a moment. It waits two seconds at most when nothing is ahead of it on [io], and only
     *   0.3 seconds behind other file work (a slow save to a file in the cloud), so the phone does not
     *   stop. The draft is still written after that work.
     * - The cursor and the wrap choice go into the saved state. The text itself doesn't: it comes
     *   back from the file and the draft.
     */
    fun onHidden() {
        val state = editing ?: return
        saved[KEY_START] = state.value.selection.start
        saved[KEY_END] = state.value.selection.end
        saved[KEY_WRAP] = wrap
        val idle = fileWork.get() == 0
        val job = keepDraft(state.value.text)
        runBlocking { withTimeoutOrNull(if (idle) 2_000 else 300) { job.join() } }
    }

    /**
     * The window is on screen again. If the file changed meanwhile:
     * - with no unsaved changes, the editor shows the file as it is now;
     * - with unsaved changes, it says so. Saving then asks before it overwrites.
     */
    fun onShown() {
        val doc = document ?: return
        val state = editing ?: return
        if (done) return
        viewModelScope.launch {
            // A quick look, as this runs each time the window comes back. Saving looks properly.
            if (!onFile { runCatching { doc.changedOnDisk(quick = true) }.getOrDefault(false) }) return@launch
            val changed = EditorMessage(
                "This file changed on disk. Saving asks before it overwrites",
                EditorMessage.Kind.NOTE
            )
            if (state.dirty) state.message = changed else reload(
                doc,
                state,
                "The file changed on disk: this is how it is now",
                ifTyped = changed
            )
        }
    }

    /**
     * Reads the file again and shows it, as one undo step, with [said] on the message line.
     *
     * The document moves on to the new file only once the editor shows it ([TextDocument.adopt]).
     * If the user typed while the file was read, the editor keeps their text and says [ifTyped].
     * The document then still knows the file as it was, so a save finds the change and asks.
     */
    private suspend fun reload(
        doc: TextDocument,
        state: EditorState,
        said: String,
        ifTyped: EditorMessage?
    ) {
        val before = state.value.text
        when (val read = onFile { doc.reread() }) {
            is TextDocument.Reread.Text -> {
                if (state.value.text != before) {
                    ifTyped?.let { state.message = it }
                    return
                }
                val fresh = read.fresh
                state.history.checkpoint()
                state.edit(
                    TextFieldValue(
                        fresh.text,
                        TextRange(state.value.selection.start.coerceAtMost(fresh.text.length))
                    )
                )
                state.history.checkpoint()
                state.saved = fresh.text
                onFile { doc.adopt(fresh) }
                name = doc.name
                state.message = EditorMessage(said, EditorMessage.Kind.OK)
            }

            is TextDocument.Reread.Refused -> state.message = EditorMessage(
                "This file changed on disk, and can't be edited now. ${read.why}",
                EditorMessage.Kind.NOTE
            )

            is TextDocument.Reread.Unavailable -> state.message = EditorMessage(
                "${read.why}. What you see is the text from before",
                EditorMessage.Kind.NOTE
            )
        }
    }

    /** Saves the text to the file. [overwrite]: also when the file changed since it was read. [then] runs once it is saved. */
    fun save(overwrite: Boolean = false, then: () -> Unit = {}) {
        val doc = document ?: return
        val state = editing ?: return
        askOverwrite = false
        if (!state.dirty && !overwrite) {
            state.message = EditorMessage("No changes to save", EditorMessage.Kind.INFO)
            return then()
        }
        val text = state.value.text
        val busy = EditorMessage("Saving…", EditorMessage.Kind.BUSY)
        state.message = busy
        viewModelScope.launch {
            val result = onFile { doc.save(text, overwrite) }
            if (state.message === busy) state.message = null
            when (result) {
                is TextDocument.Saved.Done -> {
                    // The file ends with a line break that the text didn't have: the editor shows what the file holds.
                    if (result.text != text && state.value.text == text) state.edit(
                        state.value.copy(
                            text = result.text
                        )
                    )
                    state.saved = result.text
                    state.message = EditorMessage("Saved", EditorMessage.Kind.OK)
                    then()
                }

                TextDocument.Saved.Changed -> askOverwrite = true
                // Android may let Kolahal write the same file from its folder. Save as is in the menu too.
                is TextDocument.Saved.Failed -> state.message = if (reopenHelps) EditorMessage(
                    "Not saved: ${result.why} · tap to open it from its folder",
                    EditorMessage.Kind.ERROR, action = ::askFromFolder,
                ) else EditorMessage(
                    "Couldn't save: ${result.why} · tap to save as another file",
                    EditorMessage.Kind.ERROR, action = { _events.tryEmit(Event.AskSaveAs) },
                )
            }
        }
    }

    /** The user's answer to "the file changed": not to overwrite. */
    fun keepTheirs() {
        askOverwrite = false
    }

    /** Asks the activity for a place to save the text as another file. */
    fun askSaveAs() {
        askOverwrite = false
        askClose = false
        _events.tryEmit(Event.AskSaveAs)
    }

    /**
     * The picker's answer to Save as: writes the text to [to]. The editor then moves to that file,
     * in a window of its own, because a window stands for one file.
     * - What is typed while the copy is written moves along, as [to]'s draft ([moveTyped]).
     * - [openElsewhere]: [to] is open in another editor window, which doesn't read drafts again. If
     *   something was typed meanwhile, this window then stays, with the text.
     */
    fun saveAs(to: Uri?, openElsewhere: Boolean = false) {
        if (to == null) return
        if (phase == Phase.Loading) {
            answer = { saveAs(to, openElsewhere) }
            return
        }
        val doc = document ?: return
        val state = editing ?: return
        // The same file, picked again to replace it.
        if (to == uri) return save(overwrite = true)
        val text = state.value.text
        val app = getApplication<Application>()
        state.message = EditorMessage("Saving…", EditorMessage.Kind.BUSY)
        viewModelScope.launch {
            when (val result = onFile { doc.saveCopy(to.toString(), text) }) {
                is TextDocument.Saved.Done -> {
                    Documents.keepPermission(app, to)
                    val stays = moveTyped(doc, state, to, text, openElsewhere)
                    if (stays != null) {
                        state.message = EditorMessage(
                            "The copy is saved, but not your last changes: $stays",
                            EditorMessage.Kind.ERROR
                        )
                        return@launch
                    }
                    state.saved = state.value.text
                    state.message = null
                    _events.emit(Event.Moved(to))
                }

                is TextDocument.Saved.Failed -> state.message =
                    EditorMessage("Couldn't save: ${result.why}", EditorMessage.Kind.ERROR)

                TextDocument.Saved.Changed -> Unit
            }
        }
    }

    /**
     * [to] was written with [copied]. Text typed since is kept as [to]'s draft, again until nothing more
     * was typed meanwhile. From then on no draft is written for this address. Returns why the text
     * can't move, or null when all of it is at [to].
     */
    private suspend fun moveTyped(
        doc: TextDocument,
        state: EditorState,
        to: Uri,
        copied: String,
        openElsewhere: Boolean
    ): String? {
        var there = copied
        while (state.value.text != there) {
            if (openElsewhere) return "that file is open in another window"
            val typed = state.value.text
            val earlier = there
            val moved = onFile {
                // Set here, in the order of the Model's calls: a draft on its way can't come after this.
                done = true
                runCatching { doc.moveTypedTo(to.toString(), copied, typed, earlier) }
                    .also { if (it.getOrNull() != true) done = false }
            }
            moved.exceptionOrNull()?.let { return it.message ?: it.javaClass.simpleName }
            if (!moved.getOrThrow()) return "that file has unsaved changes of its own"
            there = typed
        }
        done = true
        return null
    }

    /** Asks the activity for the same file again, picked in its folder. The picker starts there when the folder is known. */
    fun askFromFolder() {
        val uri = uri ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val folder = onFile { runCatching { Documents.source(app).folderOf(uri) }.getOrNull() }
            _events.emit(Event.AskFromFolder(folder))
        }
    }

    /**
     * The picker's answer to "Open from its folder": the same file at [to], an address where Kolahal
     * may write. The editor moves there, in a window of its own, as after Save as.
     * - Unsaved text moves with it, as [to]'s draft ([TextDocument.moveDraftTo]). If [to] is not the
     *   same file, saving there asks first.
     * - This address leaves the recent list: the file is listed by its new address.
     * - [openElsewhere]: [to] is open in another editor window already. That window would not show
     *   the moved text, and its own typing would write over it. So nothing moves, and the editor says so.
     */
    fun reopened(to: Uri?, openElsewhere: Boolean = false) {
        if (to == null) return
        if (phase == Phase.Loading) {
            answer = { reopened(to, openElsewhere) }
            return
        }
        val doc = document ?: return
        val state = editing ?: return
        val from = uri ?: return
        if (to == from) {
            state.message = EditorMessage(
                "That is the same read-only file. Open the file inside its folder",
                EditorMessage.Kind.NOTE
            )
            return
        }
        if (openElsewhere) {
            state.message = EditorMessage(
                "That file is open in another window. Close it there, then try again",
                EditorMessage.Kind.NOTE
            )
            return
        }
        val text = state.value.text
        val dirty = state.dirty
        val app = getApplication<Application>()
        viewModelScope.launch {
            val moved = onFile {
                // From now on no draft is written for this address: the text lives at the new one.
                done = true
                runCatching {
                    !dirty || doc.moveDraftTo(
                        to.toString(),
                        text
                    )
                }.also { if (it.getOrNull() != true) done = false }
            }
            when {
                moved.isFailure -> state.message = EditorMessage(
                    "Couldn't move your changes: ${moved.exceptionOrNull()?.message}",
                    EditorMessage.Kind.ERROR
                )

                !moved.getOrThrow() -> state.message = EditorMessage(
                    "That file has unsaved changes of its own. Save or discard them there first",
                    EditorMessage.Kind.ERROR,
                )

                else -> {
                    onFile { Documents.forget(app, from.toString()) }
                    _events.emit(Event.Moved(to))
                }
            }
        }
    }

    /** Throws the unsaved changes away and shows the file as it is. Undo brings the text back. */
    fun revert() {
        val doc = document ?: return
        val state = editing ?: return
        viewModelScope.launch {
            val typed = state.value.text
            // No draft of what was thrown away is written again: by a write on its way, or on leaving just now.
            onFile {
                doc.discardDraft()
                drafted = typed
            }
            // If the user types on meanwhile, their text stays, and a new draft follows it.
            reload(doc, state, "Changes discarded. Undo brings them back", ifTyped = null)
        }
    }

    fun toggleWrap() {
        wrap = !wrap
    }

    /** Close: at once when nothing is unsaved, otherwise the editor asks first. */
    fun close() {
        if (editing?.dirty == true) askClose = true else finish()
    }

    /** The answer to "unsaved changes": save them, then close. If more was typed during the save, it asks again. */
    fun saveAndClose() {
        askClose = false
        save(then = ::close)
    }

    /** The answer to "unsaved changes": lose them, and close. */
    fun discardAndClose() {
        askClose = false
        done = true
        val doc = document
        background.launch(io) { runCatching { doc?.discardDraft() } }
        finish()
    }

    /** The answer to "unsaved changes": stay. */
    fun stay() {
        askClose = false
    }

    private fun finish() {
        done = true
        _events.tryEmit(Event.Close)
    }

    /** What the menu says about the file: its encoding, line endings and length. */
    fun details(): String {
        val format = document?.format
        val text = editing?.value?.text.orEmpty()
        val lines = text.count { it == '\n' } + 1
        return listOfNotNull(
            "UTF-8" + if (format?.bom == true) " with BOM" else "",
            when (format?.lineEnding) {
                LineEnding.CRLF -> "CRLF line endings"
                LineEnding.CR -> "CR line endings"
                else -> null
            },
            "$lines line${if (lines == 1) "" else "s"}",
            "${"%,d".format(java.util.Locale.ROOT, text.length)} characters",
        ).joinToString(" · ")
    }

    private companion object {
        const val KEY_START = "cursor.start"
        const val KEY_END = "cursor.end"
        const val KEY_WRAP = "wrap"

        /** The note on a file Android opened read-only, when opening it again from its folder can help. A tap does that. */
        const val READ_ONLY_REOPEN = "Read Only - Reopen again to edit"

        /** How long after the last key the draft is written. */
        val DRAFT_AFTER = 800.milliseconds

        /** Draft writes run here, so one that started is finished even if its window is closed meanwhile. */
        val background = CoroutineScope(SupervisorJob())
    }
}
