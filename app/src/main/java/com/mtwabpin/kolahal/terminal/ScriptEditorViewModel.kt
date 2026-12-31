// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The script editor's window: one script, by its id, so a rename doesn't lose the window. Home's view
 * model has no part in it; saving and running are [ScriptEdits]', which home hears of ([EditorSaves]).
 *
 * - [script] is the script as stored now, read again when the window comes back ([onShown]) and at
 *   each change of the log, which every script command and every run writes to. So the title follows
 *   a rename, a run's result comes in ([Script.lastRun]), and a change made elsewhere shows: the
 *   editor then reads it, or says that saving asks first.
 * - [gone] turns true when the script was deleted while its window is open. The editor keeps the text.
 * - When the phone can't read the script while its window is open, the one read before stays, and the log says so
 *   ([Quietly.storing]).
 * - [closes]: the script isn't there when the window opens (back from Recents after it was deleted), or can't be read.
 * - The editor's text is the screen's own ([com.mtwabpin.kolahal.ui.editor.ScriptEditor]): it is kept
 *   in the saved state and saved when the window goes to the background, as before.
 */
class ScriptEditorViewModel @JvmOverloads constructor(
    app: Application,
    private val edits: ScriptEdits = ScriptEdits(app),
) : AndroidViewModel(app) {
    private val logs = LogRepository.get(app)

    /** The stores are read and written here, one call at a time and in order. */
    private val io = Dispatchers.IO.limitedParallelism(1)

    // Not the view model's own scope: a save on the way out must end after the window is gone. Each save
    // ends by itself, so nothing is left running.
    private val saves = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var id: Long? = null

    private val _script = MutableStateFlow<Script?>(null)

    /** The script as stored now; after it was deleted, as it was last. Null until it is read. */
    val script: StateFlow<Script?> = _script.asStateFlow()

    private val _gone = MutableStateFlow(false)

    /** True once the script was deleted while the window is open. */
    val gone: StateFlow<Boolean> = _gone.asStateFlow()

    private val _closes = MutableStateFlow<String?>(null)

    /** Why there is no script to open, once that is known: the window says it and closes. */
    val closes: StateFlow<String?> = _closes.asStateFlow()

    /** Where the editor opens, the first time: an error's line. Null for none. */
    var start: CodePlace? = null
        private set

    /** The texts that the plugin's last editor couldn't save, for this one to open with. Null for none. */
    var unsaved: FilesToSave? = null
        private set

    private val _jumps = Channel<CodePlace>(Channel.CONFLATED)

    /** Lines asked for once the editor is open: the same script opened again from an error's line. */
    val jumps: Flow<CodePlace> = _jumps.receiveAsFlow()

    /** What saves, runs and changes the plugin's files. */
    val files: PluginFilesEdits = Files()

    /**
     * Opens script [id] at [place] when given. Later calls do nothing: the window was built again, its
     * script is open already. [left]: the main file's text that this window had before Kolahal was updated, and couldn't save.
     */
    fun open(id: Long, place: CodePlace?, left: SaveRequest? = null) {
        if (this.id != null) return
        this.id = id
        start = place
        viewModelScope.launch {
            withContext(io) {
                val kept = edits.unsaved(id)
                unsaved = if (left == null) kept else FilesToSave(left, kept?.others.orEmpty())
            }
            val stored = stored(id)
            when {
                stored == null -> _closes.value = UNREADABLE
                stored.script == null -> _closes.value = DELETED
                else -> _script.value = stored.script
            }
            // A change in the log can be a run's result, a rename, a change made elsewhere or a delete.
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            logs.version.drop(1).debounce(150).collect { read() }
        }
    }

    /** The same script was opened again, at [place]: the cursor goes there. */
    fun jump(place: CodePlace) {
        _jumps.trySend(place)
    }

    /** The window is in front again: the script is read again, as it may have changed meanwhile. */
    fun onShown() {
        if (_script.value != null) viewModelScope.launch { read() }
    }

    /** What is stored: [script], or null when it was deleted. */
    private class Stored(val script: Script?)

    /** Reads script [id]. Null when the phone can't read it now, which the log then says. */
    private suspend fun stored(id: Long): Stored? = withContext(io) {
        var stored: Stored? = null
        Quietly.storing(getApplication(), "Reading a plugin") { stored = Stored(edits.read(id, had = _script.value)) }
        stored
    }

    private suspend fun read() {
        val id = id ?: return
        val stored = stored(id) ?: return
        val s = stored.script
        if (s == null) {
            if (_script.value != null) _gone.value = true
        } else {
            _gone.value = false
            if (s != _script.value) _script.value = s
        }
    }

    /**
     * The calls of [files]. Once called, each goes on to its end, also when the caller is canceled because the window closes. The
     * script is read again before it answers, so the editor doesn't take its own save for a change made elsewhere.
     */
    private inner class Files : PluginFilesEdits {
        private suspend fun <T> call(gone: T, block: (Long) -> T): T =
            saves.async { withContext(io) { block(id ?: return@withContext gone) }.also { read() } }.await()

        private suspend fun edit(block: (Long) -> ModuleEdit) = call(ModuleEdit.Gone, block)

        override suspend fun save(files: FilesToSave) = call(FilesSave(CodeSave.Gone)) { edits.saveFiles(it, files) }

        override suspend fun run(files: FilesToSave, args: List<String>, event: Map<String, Any?>?) =
            call(FilesSave(CodeSave.Gone)) { edits.runFiles(it, files, args, event) }

        override suspend fun add(module: String) = edit { edits.addModule(it, module) }
        override suspend fun rename(module: String, to: String) = edit { edits.renameModule(it, module, to) }
        override suspend fun delete(module: String) = edit { edits.deleteModule(it, module) }
        override suspend fun undo(change: ModuleUndo) = edit { edits.undo(change) }
    }

    /** What the script logged from [since] on: a run's output, for the editor. None when the phone can't read the log. */
    suspend fun runLines(since: Long): List<LogEntry> {
        val name = _script.value?.name ?: return emptyList()
        return withContext(io) {
            var lines = emptyList<LogEntry>()
            Quietly.storing(getApplication(), "Reading what a run logged") { lines = edits.runLines(name, since) }
            lines
        }
    }

    /**
     * The window closes. [saved]: it saved the editor's changes on the way out, and the log says so,
     * with what saving changed.
     */
    fun closed(saved: CodeSave.Done?) {
        val s = _script.value ?: return
        if (saved != null) say(ScriptEdits.savedLine(s, saved.changed))
    }

    /** The window closes with text that couldn't be saved and is kept ([unsaved]). [what] says which and why. */
    fun kept(what: String) = say("$what\nThe text is there when you open the plugin's editor again")

    private fun say(line: String) {
        // Not on the view model's scope: the window is closing.
        CoroutineScope(Dispatchers.IO).launch { Quietly.storing(getApplication(), "Logging a message") { logs.add(LogKind.INFO, line) } }
    }

    companion object {
        const val DELETED = "That plugin was deleted"
        const val UNREADABLE = "Couldn't read that plugin"
    }
}
