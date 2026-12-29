// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.text.input.TextFieldValue
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * The editor for a shader's code (AGSL): shader [name], opened with [code]. The editing is
 * [CodeEditor]'s, as in the script editor; this adds what a shader needs:
 * - Save (the floating button at the bottom end of the code) writes the user's file through [onSave], then shows what `shader check` finds
 *   ([shaderSavedMessage]): the compiler's error at its line (a tap goes there), or what keeps the
 *   shader from being used. A shader that doesn't pass is saved all the same, as an imported file is.
 * - Close, Back and Esc save unsaved changes through [onSave] first, then call [onClose] with `saved` true
 *   and what the check found. When the save fails, the editor stays open with the text and says why, as
 *   Save does. Leaving the app saves it without a message.
 * - It takes up to 64 KB of text ([ShaderMeta.MAX_BYTES] characters), the most a shader's file has.
 * - It shows in a window of its own ([ShaderEditorActivity]), so the shader can change elsewhere while it
 *   is open: [stored] is its code as it is now. As in the script editor, a change shows at once when
 *   nothing here is unsaved; otherwise saving asks first (Overwrite or Reload). Removed (null): saving
 *   asks whether to make it again.
 * - A text that the last editor couldn't save ([unsaved]) is there again as unsaved text, and the message line says so.
 *   [onDiscarded] is told when the app is left with nothing unsaved, so it doesn't come back.
 *
 * There is no Run, API reference or completion: those are a script's.
 *
 * Keys:
 * - Ctrl+S saves.
 * - Esc closes the find bar; otherwise it closes the editor (Back does the same).
 * - The editing keys are [CodeEditor]'s.
 */
@Composable
fun ShaderEditor(
    name: String,
    code: String,
    onSave: suspend (SaveRequest) -> CodeSave,
    onClose: (saved: Boolean, check: Shaders.Check?) -> Unit,
    stored: String? = code,
    unsaved: SaveRequest? = null,
    onDiscarded: () -> Unit = {},
) {
    val limit = EditorLimit(ShaderMeta.MAX_BYTES, ShaderMeta.MAX_BYTES)
    val file = "$name.${ShaderCatalog.EXT}"
    val state = rememberSaveable(name, saver = EditorState.saver(code, null, limit)) {
        val at = selectionAtLine(code, null)
        if (unsaved == null) EditorState(code, TextFieldValue(code, at), limit = limit)
        // Typed over the stored code, so Undo shows that one.
        else EditorState(code, TextFieldValue(code, at), if (unsaved.base == code) code else EditorFiles.CHANGED, limit = limit).apply {
            edit(TextFieldValue(unsaved.text, selectionAtLine(unsaved.text, null)))
            message = EditorMessage("Your unsaved text of $file is here", EditorMessage.Kind.NOTE)
        }
    }
    val scope = rememberCoroutineScope()

    /** Counts saves, so a slow save's result can't show after a later save's result. */
    var saves by remember(name) { mutableIntStateOf(0) }
    // Saving would write over a change made elsewhere: what Overwrite does.
    var conflict by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Saving would make a removed shader again: what Save does.
    var removed by remember { mutableStateOf<(() -> Unit)?>(null) }

    // The stored code changed or was removed elsewhere.
    LaunchedEffect(stored) {
        if (stored == null) state.message = EditorMessage("$file was removed. Saving asks whether to make it again", EditorMessage.Kind.NOTE)
        // A text from before a change ([unsaved]) says that it is here; saving asks first all the same.
        else if (stored != code || state.saved != EditorFiles.CHANGED) state.storedChanged(stored, file)
    }

    /**
     * With [quiet], it saves without a message (used when leaving the app). [overwrite]: also when the shader
     * changed or was removed elsewhere. [then] runs after a save that succeeded, with what the check found.
     */
    fun save(quiet: Boolean = false, overwrite: Boolean = false, then: ((Shaders.Check?) -> Unit)? = null) {
        if (!state.dirty && !overwrite) {
            if (quiet) onDiscarded() else state.message = EditorMessage("No changes to save", EditorMessage.Kind.INFO)
            return
        }
        val text = state.value.text
        val save = ++saves
        // Undispatched: the save starts within this call. When Android closes a window that is still on
        // screen, it stops and destroys it in one go, and a queued coroutine would never start.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            // Saving writes a file and compiles the shader: onSave does it off the main thread.
            val result = try {
                onSave(SaveRequest(text, state.saved, overwrite))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CodeSave.Failed(e.message ?: e.javaClass.simpleName)
            }
            val retry = { save(overwrite = true, then = then) }
            when (result) {
                is CodeSave.Done -> {
                    state.saved = text
                    if (then != null) return@launch then(result.check)
                    if (!quiet && save == saves) state.message = shaderSavedMessage(result.check)
                }

                is CodeSave.Changed -> if (quiet) state.message =
                    EditorMessage(CHANGED_NOTE.format(file), EditorMessage.Kind.NOTE) else conflict = retry

                CodeSave.Gone -> if (!quiet) removed = retry
                is CodeSave.Failed -> state.message =
                    EditorMessage("Couldn't save: ${result.why}", EditorMessage.Kind.ERROR)
            }
        }
    }

    /** Saves the changes first, if there are any; it closes only when they are saved. */
    fun close() {
        if (state.dirty) save(then = { check -> onClose(true, check) }) else onClose(false, null)
    }

    BackHandler { close() }
    // Leaving the app (or the system killing the process in the background) must not lose edits.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        save(quiet = true)
    }

    CodeEditor(
        state = state,
        title = file,
        lang = Syntax.AGSL,
        startLine = null,
        onKey = { e ->
            if (e.isCtrlPressed && e.key == Key.S) {
                save(); true
            } else false
        },
        onTab = { false },
        onEscape = ::close,
        buttons = {
            EditorIconButton(R.drawable.ic_close, "Close") { close() }
        },
        floatingAction = EditorAction(R.drawable.ic_save, "Save") { save() },
    )

    conflict?.let { overwrite ->
        ChangedElsewhere(file, state, stored ?: state.saved, overwrite) { conflict = null }
    }
    removed?.let { saveAgain ->
        EditorQuestion(
            title = "$file was removed",
            text = "It was removed after you opened it here. Save makes it again with your text.",
            confirm = "Save" to {
                removed = null
                saveAgain()
            },
            other = "Close" to {
                removed = null
                onClose(false, null)
            },
            onCancel = { removed = null },
        )
    }
}

/**
 * What the message line says after a save, from what [check] found (null: the file can't be read):
 * - "Saved · compiles" when nothing is wrong;
 * - otherwise, in red, why it can't be used, at the compiler's line when it gives one (a tap goes there),
 *   or the first header line that is left out; "(and 1 more)" when there is more.
 */
internal fun shaderSavedMessage(check: Shaders.Check?): EditorMessage {
    if (check == null) return EditorMessage("Saved · it can't be read", EditorMessage.Kind.ERROR)
    val problem = check.problem
    val found = listOfNotNull(problem?.let { "can't be used: $it" }) + check.warnings
    val first = found.firstOrNull()
        ?: return EditorMessage("Saved · ${ShaderCommands.checkLines(check).first()}", EditorMessage.Kind.OK)
    val head = if (problem != null) "Saved" else "Saved · ${ShaderCommands.checkLines(check).first()}"
    val more = if (found.size > 1) " (and ${found.size - 1} more)" else ""
    return EditorMessage("$head · $first$more", EditorMessage.Kind.ERROR, check.line.takeIf { problem != null })
}
