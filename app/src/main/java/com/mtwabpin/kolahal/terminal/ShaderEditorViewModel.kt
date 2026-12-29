// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The shader editor's window: one shader, by its name. Home's view model has no part in it; saving is
 * [ShaderEdits]', which home hears of ([EditorSaves]), as do the shader over home and the live
 * wallpaper, which read the file again ([Shaders.version]).
 *
 * - [opened] is the shader as it was read when the window opened.
 * - [stored] is its code as it is now, read again when the window comes back ([onShown]) and at each
 *   change of the shader files. A change made elsewhere (`shader reload`, an update, another file)
 *   shows: the editor then reads it, or says that saving asks first. Null once it was removed.
 * - [missing]: the shader isn't there when the window opens (back from Recents after it was removed).
 */
class ShaderEditorViewModel(app: Application) : AndroidViewModel(app) {
    private val edits = ShaderEdits(app)
    private val logs = LogRepository.get(app)
    private val io = Dispatchers.IO.limitedParallelism(1)

    // Not the view model's own scope: a save on the way out must end after the window is gone. Each save
    // ends by itself, so nothing is left running.
    private val saves = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var name: String? = null

    private val _opened = MutableStateFlow<ShaderEdit?>(null)

    /** The shader as it was read when the window opened. Null until then. */
    val opened: StateFlow<ShaderEdit?> = _opened.asStateFlow()

    private val _stored = MutableStateFlow<String?>(null)

    /** The shader's code as it is now; null once it was removed. */
    val stored: StateFlow<String?> = _stored.asStateFlow()

    private val _missing = MutableStateFlow(false)

    /** True when the shader wasn't there to open. The window closes. */
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    /** Opens shader [name]. Later calls do nothing: the window was built again, its shader is open already. */
    fun open(name: String) {
        if (this.name != null) return
        this.name = name
        viewModelScope.launch {
            val edit = withContext(io) { edits.open(name) }
            if (edit == null) return@launch run { _missing.value = true }
            _stored.value = edit.code
            _opened.value = edit
            Shaders.version.drop(1).collect { read() }
        }
    }

    /** The window is in front again: the shader is read again, as it may have changed meanwhile. */
    fun onShown() {
        if (_opened.value != null) viewModelScope.launch { read() }
    }

    private suspend fun read() {
        val name = name ?: return
        _stored.value = withContext(io) { edits.stored(name) }
    }

    /**
     * Saves the editor's text ([ShaderEdits.save]), and reads the stored code again. Once called, the save
     * goes on to its end, also when the caller is canceled because the window closes.
     */
    suspend fun save(request: SaveRequest): CodeSave {
        val name = name ?: return CodeSave.Gone
        return saves.async {
            val result = withContext(io) { edits.save(name, request) }
            read()
            result
        }.await()
    }

    /** The editor has no unsaved text: one that an earlier save left isn't to come back ([ShaderEdits.forget]). */
    fun discarded() {
        val name = name ?: return
        saves.launch(io) { edits.forget(name) }
    }

    /**
     * The window closes. [saved]: it saved the editor's changes on the way out, and the log says so,
     * with what the check found ([check]).
     */
    fun closed(saved: Boolean, check: Shaders.Check?) {
        val name = name ?: return
        if (!saved) return
        val problem = check?.problem ?: check?.warnings?.firstOrNull()
        val line = savedLine(name, problem)
        // Not on the view model's scope: the window is closing.
        CoroutineScope(Dispatchers.IO).launch {
            Quietly.storing(getApplication(), "Logging a message") { logs.add(if (problem != null) LogKind.ERROR else LogKind.INFO, line) }
        }
    }

    companion object {
        /** The log line for a shader saved as the window closed: "Saved rain.agsl", and the check's [problem] on a line of its own. */
        fun savedLine(name: String, problem: String?): String =
            listOfNotNull("Saved $name.${ShaderCatalog.EXT}", problem?.replaceFirstChar(Char::uppercase)).joinToString("\n")
    }
}
