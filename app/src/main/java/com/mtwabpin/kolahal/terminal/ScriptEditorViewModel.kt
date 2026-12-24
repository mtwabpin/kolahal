// LAST_UPDATED: [2026-12-24 Thu 16:05]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Lab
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
 * - [missing]: the script isn't there when the window opens (back from Recents after it was deleted).
 * - The editor's text is the screen's own ([com.mtwabpin.kolahal.ui.editor.ScriptEditor]): it is kept
 *   in the saved state and saved when the window goes to the background, as before.
 */
class ScriptEditorViewModel(app: Application) : AndroidViewModel(app) {
    private val edits = ScriptEdits(app)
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

    private val _missing = MutableStateFlow(false)

    /** True when the script wasn't there to open. The window closes. */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    /** Where the editor opens, the first time: an error's line. Null for none. */
    var start: CodePlace? = null
        private set

    /** The texts that the plugin's last editor couldn't save, for this one to open with. Null for none, and while [files] is. */
    var unsaved: FilesToSave? = null
        private set

    private val _jumps = Channel<CodePlace>(Channel.CONFLATED)

    /** Lines asked for once the editor is open: the same script opened again from an error's line. */
    val jumps: Flow<CodePlace> = _jumps.receiveAsFlow()

    /**
     * What edits the plugin's modules too. Null while Lab's plugin files are off: the editor has the main file only. It stays as
     * the window opened ([open]).
     */
    var files: PluginFilesEdits? = null
        private set

    /**
     * Opens script [id] at [place] when given. Later calls do nothing: the window was built again, its
     * script is open already. [withFiles]: whether the window had its modules too ([files]) before Android ended the process.
     * It has them again then, whatever Lab's switch says by now: the unsaved text it kept is of all files. Null for a new window.
     */
    fun open(id: Long, place: CodePlace?, withFiles: Boolean? = null) {
        if (this.id != null) return
        this.id = id
        files = if (withFiles ?: Lab.pluginFiles(Config.get(getApplication()))) Files() else null
        start = place?.takeIf(::shown)
        viewModelScope.launch {
            val s = withContext(io) {
                if (files != null) unsaved = edits.unsaved(id)
                edits.read(id)
            }
            if (s == null) _missing.value = true else _script.value = s
            // A change in the log can be a run's result, a rename, a change made elsewhere or a delete.
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            logs.version.drop(1).debounce(150).collect { read() }
        }
    }

    /** The same script was opened again, at [place]: the cursor goes there. */
    fun jump(place: CodePlace) {
        if (shown(place)) _jumps.trySend(place)
    }

    /** Whether the editor has the file of [place]. */
    private fun shown(place: CodePlace) = place.module == null || files != null

    /** The window is in front again: the script is read again, as it may have changed meanwhile. */
    fun onShown() {
        if (_script.value != null) viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val id = id ?: return
        val s = withContext(io) { edits.read(id) }
        if (s == null) {
            if (_script.value != null) _gone.value = true
        } else {
            _gone.value = false
            if (s != _script.value) _script.value = s
        }
    }

    /**
     * Saves the editor's text ([ScriptEdits.save]). The script is read again after a save. Once called, the
     * save goes on to its end, also when the caller is canceled because the window closes.
     */
    suspend fun save(request: SaveRequest): CodeSave =
        saves.async { after(withContext(io) { edits.save(id ?: return@withContext CodeSave.Gone, request) }) }.await()

    /** Saves the text and runs the script ([ScriptEdits.run]). */
    suspend fun run(request: SaveRequest, args: List<String>, event: Map<String, Any?>?): CodeSave =
        after(withContext(io) { edits.run(id ?: return@withContext CodeSave.Gone, request, args, event) })

    /** The calls of [files]. As [save], each goes on to its end once called, and the script is read again before it answers. */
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

    /**
     * What the editor shows next after [result]: the stored copy is read now, before the editor takes
     * the result, so the editor doesn't take its own save for a change made elsewhere.
     */
    private suspend fun after(result: CodeSave): CodeSave {
        when (result) {
            is CodeSave.Done, is CodeSave.Changed -> read()
            CodeSave.Gone -> _gone.value = true
            is CodeSave.Failed -> Unit
        }
        return result
    }

    /** What the script logged from [since] on: a run's output, for the editor. */
    suspend fun runLines(since: Long): List<LogEntry> {
        val name = _script.value?.name ?: return emptyList()
        return withContext(io) { edits.runLines(name, since) }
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
}
