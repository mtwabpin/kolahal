// LAST_UPDATED: [2026-12-24 Thu 16:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.script.ApiDoc
import com.mtwabpin.kolahal.script.ScriptWorker
import com.mtwabpin.kolahal.script.ScriptCheck
import com.mtwabpin.kolahal.terminal.CodePlace
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.ModuleEdit
import com.mtwabpin.kolahal.terminal.ModuleUndo
import com.mtwabpin.kolahal.terminal.PluginFilesEdits
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.copyText
import com.mtwabpin.kolahal.ui.fadeSwap
import com.mtwabpin.kolahal.ui.reference.ReferencePage
import com.mtwabpin.kolahal.ui.reference.ReferenceState
import com.mtwabpin.kolahal.ui.rememberPageMotion
import com.mtwabpin.kolahal.ui.theme.Term
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/**
 * Monospace editor for scripts. It has line numbers, light syntax coloring, undo/redo,
 * find/replace, API completion and inline docs. The editing itself is [CodeEditor]'s; this adds
 * what only a script has.
 * - On save, it reports what changed beyond the code (for example, a timer set by an `@every`
 *   line) and what [com.mtwabpin.kolahal.script.ScriptCheck] finds.
 * - Run is the floating button at the bottom end of the code; Save, the reference and Close are in
 *   the title row.
 * - A run's lines show under the code ([runLines]). A long press on Run runs the script with
 *   args or as an event ([RunWithDialog]). After a plain run of a script that takes them (a
 *   command, or `@on` / `@at`), the message line says so ([EditorLogic.RUN_WITH_HINT]).
 * - The reference ([ReferencePage]) reopens where it was after an insert: its search, tab, group
 *   and scroll are kept for the script while the editor is open ([ReferenceState]).
 * - When opened from an error, [jumpToLine] is selected and briefly highlighted. A line that comes
 *   later through [jumps] (the script opened again from an error) is gone to the same way.
 * - A message line above the symbol bar says what the last button did: saved, the run's result
 *   (from [lastRun] / [lastStatus]; tap it to go to a failing line), or how many replacements were made.
 * - It shows in a window of its own ([com.mtwabpin.kolahal.ui.editor.ScriptEditorActivity]), so the
 *   script can change elsewhere while it is open: [script] is the stored copy as it is now.
 *   - Changed, with nothing unsaved here: the editor shows it as it is now (Undo brings back what was there).
 *   - Changed, with unsaved text here: the message line says so, and saving asks first: Overwrite,
 *     or Reload, which shows the stored copy (Undo brings the text back). [onSave] never writes over
 *     a change it didn't see ([SaveRequest.base], [CodeSave.Changed]).
 *   - Deleted ([gone]): the text stays until the window closes. Closing with unsaved text asks first,
 *     and offers to copy it.
 * - [onClose] closes the window: with what was saved on the way out (Close, Back and Esc save
 *   unsaved changes first), or null when there was nothing to save. A save that fails keeps it open.
 *
 * With [edits], the editor has the plugin's modules too ([EditorFiles]). Null, while Lab's plugin files are off: the main file only,
 * and nothing of this.
 * - The button at the end of the symbol bar opens, adds, renames and deletes them ([EditorFilesButton]).
 * - Save, Run and closing save every file with unsaved text in one step ([ScriptEdits.saveFiles]). When one changed
 *   elsewhere, none is written, that file opens and the question is about it.
 * - A module that is too large stays open as unsaved text while the others are saved, and the message line says why. It
 *   doesn't keep the window open: the text is there the next time ([unsaved]), and [onKept] gets what to say of it.
 * - An error in a module says its file and line, and a tap opens it there. [jumpToModule]: the file of [jumpToLine].
 * - Adding, renaming, deleting and Undo change the main file's `@modules` line, so all is saved first. A deleted file can
 *   be brought back until the window closes, by a tap on the message and in the files' menu ([EditorFiles.restorable]).
 *
 * Keys:
 * - Ctrl+S saves; Ctrl+R saves and runs; Ctrl+Shift+R opens Run with.
 * - Tab accepts the first suggestion.
 * - Esc closes the find bar; otherwise it saves and closes the editor (Back does the same).
 * - The editing keys are [CodeEditor]'s.
 */
@Composable
fun ScriptEditor(
    script: Script,
    jumpToLine: Int?,
    lastRun: Long?,
    lastStatus: String?,
    onSave: suspend (SaveRequest) -> CodeSave,
    onRun: suspend (SaveRequest, List<String>, Map<String, Any?>?) -> CodeSave,
    runLines: suspend (since: Long) -> List<com.mtwabpin.kolahal.data.LogEntry>,
    onClose: (saved: CodeSave.Done?) -> Unit,
    gone: Boolean = false,
    jumps: Flow<CodePlace> = emptyFlow(),
    edits: PluginFilesEdits? = null,
    jumpToModule: String? = null,
    unsaved: FilesToSave? = null,
    onKept: (what: String) -> Unit = {},
) {
    val files = if (edits == null) {
        val main = rememberSaveable(script.id, saver = EditorState.saver(script.code, jumpToLine)) {
            EditorState(
                script.code,
                TextFieldValue(script.code, selectionAtLine(script.code, jumpToLine)),
                flashLine = jumpToLine
            )
        }
        remember(main) { EditorFiles(script.name, script.lang.ext, main) }
    } else rememberEditorFiles(script, jumpToLine?.let { CodePlace(jumpToModule, it) }, unsaved)
    val state = files.current
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val file = "${script.name}.${script.lang.ext}"

    var referenceOpen by remember { mutableStateOf(false) }
    // The reference reopens where it was: its search, tab, group and scroll, for this script.
    val reference = remember(script.id) { ReferenceState() }
    var runWithOpen by remember { mutableStateOf(false) }
    // The last run's lines. They stay under the code until closed or until the next run's lines come.
    var output by remember(script.id) {
        mutableStateOf<List<com.mtwabpin.kolahal.data.LogEntry>?>(
            null
        )
    }
    // The script changed elsewhere and saving would write over it: the question, and what Overwrite does.
    var conflict by remember { mutableStateOf<(() -> Unit)?>(null) }
    // The file that question is about, when it isn't the main one.
    var conflictIn by remember { mutableStateOf<String?>(null) }
    // The dialog for a new file's name, and the one for another name for a module.
    var adding by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    // Closing with unsaved text after the script was deleted: the question.
    var closingGone by remember { mutableStateOf(false) }

    /** Counts saves, so a slow check's result can't show after a later save's result. */
    var saves by remember(script.id) { mutableIntStateOf(0) }
    // For a run, the message waits for the recorded result.
    var runSince by remember(script.id) { mutableStateOf<Long?>(null) }
    // A plain Run (no arguments, no event) of a script that takes them: its result points to Run with….
    var runWithHint by remember(script.id) { mutableStateOf(false) }
    LaunchedEffect(state.message) {
        val m = state.message ?: return@LaunchedEffect
        // If a run never reports (the worker didn't start), stop waiting after the time limit.
        if (m.kind == EditorMessage.Kind.BUSY) {
            delay((ScriptWorker.MAX_TIMEOUT_MS + 15_000).milliseconds)
            if (state.message === m) {
                state.message = null; runSince = null
            }
        }
    }
    LaunchedEffect(lastRun, lastStatus) {
        val since = runSince ?: return@LaunchedEffect
        if (lastRun == null || lastRun < since) return@LaunchedEffect
        runSince = null
        val r = EditorLogic.runResult(lastStatus, ScriptWorker.TIMEOUT_MS / 1000)
        // The lines are written when the run ends, and its result just after, so they are ready here.
        val lines = runLines(since)
        output = lines
        val ran = if (lines.isEmpty() || r.failed) r.text else r.text.replace(
            "its output is in the log",
            "${lines.size} line${if (lines.size == 1) "" else "s"} below"
        )
        val text = if (runWithHint) "$ran · ${EditorLogic.RUN_WITH_HINT}" else ran
        val failure = if (edits == null) null else EditorLogic.failure(lastStatus)?.takeIf { files[it.at.module] != null }
        if (failure != null) {
            state.message = files.message(EditorPlace(failure.at, failure.said, hint = " · tap to go there"), EditorMessage.Kind.ERROR)
            return@LaunchedEffect
        }
        state.message = EditorMessage(
            text,
            if (r.failed) EditorMessage.Kind.ERROR else EditorMessage.Kind.OK,
            r.line
        )
    }
    // The stored copy changed elsewhere (a command, the script folder, an update).
    LaunchedEffect(script.code, if (edits == null) null else script.modules) {
        files.plugin = script.name
        if (edits == null) state.storedChanged(script.code, file) else files.stored(script.code, script.modules)
    }
    LaunchedEffect(script.name) { files.plugin = script.name }
    LaunchedEffect(gone) {
        if (gone) state.message = EditorMessage(GONE_NOTE.format(file), EditorMessage.Kind.NOTE)
    }
    // The same script opened again from an error's line.
    LaunchedEffect(jumps) { jumps.collect { files.go(it) } }

    val context = androidx.compose.ui.platform.LocalContext.current

    /**
     * "Saved", what saving changed, and the first issue [com.mtwabpin.kolahal.script.ScriptCheck] finds (a tap goes to its
     * line). One in a module says which. A tap goes nowhere then while the editor has the main file only.
     */
    fun savedMessage(text: String, changed: String?): EditorMessage {
        val head = listOfNotNull("Saved", changed).joinToString(" · ")
        val issues = com.mtwabpin.kolahal.script.PluginModules.issues(context, script, text)
        val first = issues.firstOrNull() ?: return EditorMessage(head, EditorMessage.Kind.OK)
        val more = if (issues.size > 1) " (and ${issues.size - 1} more)" else ""
        if (edits != null) return files.message(EditorPlace(CodePlace(first.file, first.line), first.text + more, "$head · "), EditorMessage.Kind.ERROR)
        return EditorMessage(
            "$head · ${first.place}: ${first.text}$more",
            EditorMessage.Kind.ERROR,
            first.line.takeIf { first.file == null }
        )
    }

    /**
     * What a save that wrote nothing does: asks before writing over a change made elsewhere ([retry]
     * is Overwrite), or says why. With [quiet] (leaving the app) it asks nothing: the text stays, and
     * the message line says that saving asks.
     */
    fun notSaved(result: CodeSave, quiet: Boolean, retry: () -> Unit) {
        when (result) {
            is CodeSave.Changed -> if (quiet) state.message =
                EditorMessage(CHANGED_NOTE.format(file), EditorMessage.Kind.NOTE) else conflict = retry

            CodeSave.Gone -> state.message = EditorMessage(GONE_NOTE.format(file), EditorMessage.Kind.ERROR)
            is CodeSave.Failed -> state.message =
                EditorMessage("Couldn't save: ${result.why}", EditorMessage.Kind.ERROR)

            is CodeSave.Done -> Unit
        }
    }

    /** The same for a plugin's files, of which [changed] changed elsewhere: the first one shows, and the question is about it. [retry] gets the file to overwrite. */
    fun changedElsewhere(changed: List<String?>, quiet: Boolean, retry: (String?) -> Unit) {
        val first = changed.first()
        if (quiet) {
            state.message = EditorMessage(CHANGED_NOTE.format(files.label(first)), EditorMessage.Kind.NOTE)
            return
        }
        files.open(first)
        conflictIn = first
        conflict = { retry(first) }
    }

    /**
     * [save] for all files with unsaved text, in one step ([PluginFilesEdits.save]). [overwrite]: those that are written also
     * when they changed elsewhere. [then] also runs when some were held back ([FilesSave.held]). [locks]: nothing can be typed
     * from here until [then] is done and unlocks the files, or the save wrote nothing.
     */
    fun saveAll(
        edits: PluginFilesEdits,
        quiet: Boolean,
        overwrite: Set<String?> = emptySet(),
        locks: Boolean = false,
        then: ((FilesSave) -> Unit)? = null,
    ) {
        val sent = files.toSave(overwrite)
        if (locks) files.locked = true
        if (sent.main == null && sent.modules.isEmpty()) {
            if (then != null) then(FilesSave(CodeSave.Done()))
            else if (!quiet) state.message = EditorMessage("No changes to save", EditorMessage.Kind.INFO)
            // Text that an earlier save left, and that is discarded by now, isn't to come back.
            else scope.launch(start = CoroutineStart.UNDISPATCHED) { edits.save(sent) }
            return
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val saved = files.saving(sent, edits::save)
            val result = saved.result
            if (result !is CodeSave.Done) {
                if (locks) files.locked = false
                if (result == CodeSave.Gone && then != null) closingGone = true
                else if (result is CodeSave.Changed) changedElsewhere(saved.changed, quiet) { saveAll(edits, false, overwrite + it, locks, then) }
                else notSaved(result, quiet) {}
                if (quiet && !saved.kept) state.message = EditorMessage(NOT_KEPT, EditorMessage.Kind.ERROR)
                return@launch
            }
            if (then != null) return@launch then(saved)
            files.held(saved.held, saved = saved.main != null)?.let {
                saves++
                state.message = EditorMessage(if (quiet && !saved.kept) NOT_KEPT else it, EditorMessage.Kind.ERROR)
                return@launch
            }
            if (!quiet) {
                val before = state.message
                val save = ++saves
                val main = files.main.saved
                val said = withContext(Dispatchers.Default) { savedMessage(main, result.changed) }
                if (save == saves && (state.message === before || state.message == null)) state.message = said
            }
        }
    }

    /**
     * With [quiet], it saves without a message (used when leaving the app). [overwrite]: also when the
     * script changed elsewhere. [then] runs after a save that wrote the text, in place of the message.
     */
    fun save(quiet: Boolean = false, overwrite: Boolean = false, then: ((CodeSave.Done) -> Unit)? = null) {
        if (edits != null) return saveAll(edits, quiet)
        if (!state.dirty && !overwrite) {
            if (!quiet) state.message = EditorMessage("No changes to save", EditorMessage.Kind.INFO)
            return
        }
        val text = state.value.text
        // Undispatched: the save starts within this call. When Android closes a window that is still on
        // screen, it stops and destroys it in one go, and a queued coroutine would never start.
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val result = onSave(SaveRequest(text, state.saved, overwrite))
            if (result !is CodeSave.Done) {
                if (result == CodeSave.Gone && then != null) closingGone = true
                else notSaved(result, quiet) { save(overwrite = true, then = then) }
                return@launch
            }
            state.saved = text
            if (then != null) return@launch then(result)
            // The check reads the whole script, so it runs off the main thread. Only the latest
            // save's result shows. It does not replace a message that came in the meantime; it is
            // fine if that message has since gone (timed out or tapped).
            if (!quiet) {
                val before = state.message
                val save = ++saves
                val saidSaved = withContext(Dispatchers.Default) { savedMessage(text, result.changed) }
                if (save == saves && (state.message === before || state.message == null)) state.message = saidSaved
            }
        }
    }

    /** [run] for a plugin's files: all with unsaved text are saved in one step, and the run has them all. */
    fun runAll(edits: PluginFilesEdits, args: List<String>, event: Map<String, Any?>?, overwrite: Set<String?> = emptySet()) {
        val sent = files.toSave(overwrite)
        runSince = System.currentTimeMillis()
        runWithHint = args.isEmpty() && event == null && EditorLogic.offersRunWith(files.main.value.text)
        val saving = EditorMessage("Saving…", EditorMessage.Kind.BUSY)
        state.message = saving
        scope.launch {
            val saved = files.saving(sent) { edits.run(it, args, event) }
            val result = saved.result
            if (result is CodeSave.Done) {
                files.held(saved.held, saved = saved.main != null)?.let {
                    runSince = null
                    state.message = EditorMessage("$it · not run", EditorMessage.Kind.ERROR)
                    return@launch
                }
                state.message = EditorMessage(
                    listOfNotNull("Saved", result.changed, "running…").joinToString(" · "),
                    EditorMessage.Kind.BUSY
                )
            } else {
                runSince = null
                if (state.message === saving) state.message = null
                if (result is CodeSave.Changed) changedElsewhere(saved.changed, quiet = false) { runAll(edits, args, event, overwrite + it) }
                else notSaved(result, quiet = false) {}
            }
        }
    }

    fun run(args: List<String> = emptyList(), event: Map<String, Any?>? = null, overwrite: Boolean = false) {
        if (edits != null) return runAll(edits, args, event)
        // Running saves the text first. It counts as saved only after the save succeeds, so a failed save keeps the edits.
        val text = state.value.text
        runSince = System.currentTimeMillis()
        runWithHint = args.isEmpty() && event == null && EditorLogic.offersRunWith(text)
        val saving = EditorMessage("Saving…", EditorMessage.Kind.BUSY)
        state.message = saving
        scope.launch {
            val result = onRun(SaveRequest(text, state.saved, overwrite), args, event)
            if (result is CodeSave.Done) {
                state.saved = text
                state.message = EditorMessage(
                    listOfNotNull("Saved", result.changed, "running…").joinToString(" · "),
                    EditorMessage.Kind.BUSY
                )
            } else {
                // It didn't run. A later run (for example, by its timer) is not the result of this one.
                runSince = null
                if (state.message === saving) state.message = null
                notSaved(result, quiet = false) { run(args, event, overwrite = true) }
            }
        }
    }

    /** Saves unsaved changes first, if there are any; it closes only when they are saved. */
    fun close() {
        when {
            files.unsaved.isEmpty() -> onClose(null)
            gone -> closingGone = true
            edits == null -> save(then = { onClose(it) })
            else -> saveAll(edits, quiet = false) { saved ->
                val held = files.held(saved.held, saved = false)
                if (held != null && !saved.kept) {
                    state.message = EditorMessage(NOT_KEPT, EditorMessage.Kind.ERROR)
                    return@saveAll
                }
                held?.let(onKept)
                onClose((saved.result as CodeSave.Done).takeIf { held == null || saved.main != null })
            }
        }
    }

    fun focusEditor() {
        runCatching { state.focus.requestFocus() }
        keyboard?.show()
    }

    /**
     * One change to the plugin's modules ([call]): it writes the main file too, so all is saved first, and read again after.
     * Nothing can be typed meanwhile. [then] runs once it is made.
     */
    fun change(edits: PluginFilesEdits, call: suspend () -> ModuleEdit, then: (ModuleUndo) -> Unit) {
        if (files.locked) return
        saveAll(edits, quiet = false, locks = true, then = {
            scope.launch {
                files.changing = true
                try {
                    when (val made = call()) {
                        is ModuleEdit.Done -> {
                            files.stored(made.undo.main, made.undo.modules(script.lang))
                            then(made.undo)
                        }

                        ModuleEdit.Gone -> notSaved(CodeSave.Gone, quiet = false) {}
                        is ModuleEdit.Failed -> state.message = EditorMessage(made.why, EditorMessage.Kind.ERROR)
                    }
                } finally {
                    files.changing = false
                    files.renaming = null
                    files.deleting = null
                    files.locked = false
                }
            }
        })
    }

    fun addFile(edits: PluginFilesEdits, name: String) = change(edits, { edits.add(name) }) {
        files.open(name, focus = true)
        // A file that was kept when its name was taken out of the line by hand.
        state.message = if (files.current.value.text.isEmpty()) null
        else EditorMessage("${files.label(name)} was still there: this is its text", EditorMessage.Kind.NOTE)
    }

    fun renameFile(edits: PluginFilesEdits, name: String, to: String) {
        val was = files.label(name)
        change(edits, { files.renaming = name to to; edits.rename(name, to) }) { made ->
            state.message = EditorMessage("Renamed $was to ${files.label(to)}", EditorMessage.Kind.OK)
            val before = state.message
            scope.launch {
                // A require that still has the old name.
                val texts = made.modules(script.lang)
                val left = withContext(Dispatchers.Default) {
                    ScriptCheck.check(made.main, script.lang, texts).firstOrNull { it.text.startsWith("require: '$name'") }
                } ?: return@launch
                if (state.message === before || state.message == null) state.message =
                    files.message(EditorPlace(CodePlace(left.file, left.line), left.text, "Renamed · "), EditorMessage.Kind.ERROR)
            }
        }
    }

    /** Brings back a file that was deleted here. */
    fun restoreFile(edits: PluginFilesEdits, file: DeletedFile) = change(edits, { edits.undo(file.undo) }) {
        files.restored(file)
        files.open(file.name)
        state.message = EditorMessage("${files.label(file.name)} is back", EditorMessage.Kind.OK)
    }

    fun deleteFile(edits: PluginFilesEdits, name: String) {
        val was = files.label(name)
        val had = files[name]
        change(edits, { files.deleting = name; edits.delete(name) }) { made ->
            val file = DeletedFile(name, made, had)
            files.deleted(file)
            state.message = EditorMessage("Deleted $was · tap to undo", EditorMessage.Kind.NOTE, action = { restoreFile(edits, file) })
        }
    }

    // ---- completion / docs ------------------------------------------------------------------

    val value = state.value
    val editorFocused = state.focused
    val suggestions = remember(value.text, value.selection, editorFocused, script.lang) {
        if (!editorFocused || !value.selection.collapsed) emptyList()
        else EditorLogic.completions(value.text, value.selection.end, script.lang)
    }
    val inlineDoc = remember(value.text, value.selection.end, editorFocused, script.lang) {
        if (!editorFocused) null
        else EditorLogic.docAt(value.text, value.selection.end, script.lang)
            ?.takeIf { it.kind != ApiDoc.Kind.KEYWORD }
    }

    fun accept(doc: ApiDoc) {
        val done = EditorLogic.accept(state.value.text, state.value.selection.end, doc) ?: return
        state.edit(TextFieldValue(done.text, TextRange(done.cursor)))
    }

    BackHandler { close() }
    // Leaving the app (or the system killing the process in the background) must not lose edits.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        save(
            quiet = true
        )
    }

    // The reference is a page over the code. The code keeps its text, cursor and scroll under it,
    // but gives up the focus, so the keyboard can't type into it unseen.
    val focusManager = LocalFocusManager.current
    var refocus by remember { mutableStateOf(false) }
    fun openReference() {
        refocus = state.focused
        focusManager.clearFocus()
        keyboard?.hide()
        referenceOpen = true
    }

    /** Closes the reference. The editor gets the focus back if it had it, or when something went in ([inserted]). */
    fun closeReference(inserted: Boolean) {
        referenceOpen = false
        if (inserted || refocus) focusEditor()
    }

    Box(Modifier.fillMaxSize()) {
        // Under the reference, TalkBack skips the code.
        Box(if (referenceOpen) Modifier.clearAndSetSemantics { } else Modifier) {
            CodeEditor(
                state = state,
                title = if (edits == null) "${script.name}.${script.lang.ext}" else files.label(files.open),
                lang = Syntax.of(script.lang),
                startLine = jumpToLine.takeIf { !files.switched && files.open == jumpToModule },
                onKey = { e ->
                    when {
                        e.isCtrlPressed && e.key == Key.S -> {
                            save(); true
                        }

                        e.isCtrlPressed && e.isShiftPressed && e.key == Key.R -> {
                            runWithOpen = true; true
                        }

                        e.isCtrlPressed && e.key == Key.R -> {
                            run(); true
                        }

                        else -> false
                    }
                },
                onTab = { shift ->
                    val first = suggestions.firstOrNull()
                    if (first != null && !shift) {
                        accept(first); true
                    } else false
                },
                onEscape = ::close,
                buttons = {
                    EditorIconButton(R.drawable.ic_help, "API reference") { openReference() }
                    EditorIconButton(R.drawable.ic_save, "Save") { save() }
                    EditorIconButton(R.drawable.ic_close, "Close") { close() }
                },
                // Run is the floating button, under the thumb; a hold opens Run with….
                floatingAction = EditorAction(
                    R.drawable.ic_play,
                    "Run",
                    onLongClick = { runWithOpen = true },
                    longClickLabel = "Run with…",
                ) { run() },
                belowCode = { maxHeight ->
                    // The output opens under the code and closes back down; a new run's lines take the old ones' place.
                    AnimatedContent(
                        targetState = output,
                        contentKey = { it != null },
                        transitionSpec = fadeSwap(),
                        label = "run output",
                    ) { lines -> if (lines != null) RunOutput(lines, maxHeight) { output = null } }
                },
                hint = {
                    if (inlineDoc != null) {
                        // The signature is code, so it keeps the code font. The words after it use the phone's font.
                        val small = Term.phoneText.fontSize * 0.85f
                        Text(
                            androidx.compose.ui.text.buildAnnotatedString {
                                withStyle(androidx.compose.ui.text.SpanStyle(fontFamily = Term.code.fontFamily)) {
                                    append(
                                        inlineDoc.signature
                                    )
                                }
                                append("  ")
                                append(inlineDoc.doc)
                            },
                            style = Term.phoneText.copy(color = Term.dim, fontSize = small),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Term.bg)
                                .padding(horizontal = 12.dp, vertical = 3.dp),
                        )
                    }
                },
                atSymbolsEnd = {
                    if (edits != null) EditorFilesButton(
                        files,
                        gone,
                        onOpen = { files.open(it) },
                        onAdd = { adding = true },
                        onRename = { renaming = it },
                        onDelete = { deleteFile(edits, it) },
                        onRestore = { restoreFile(edits, it) },
                    )
                },
                aboveSymbols = {
                    if (suggestions.isNotEmpty()) {
                        LazyRow(
                            Modifier
                                .fillMaxWidth()
                                .background(Term.surface.copy(alpha = 0.6f))
                                .testTag("completions")
                        ) {
                            items(suggestions.size) { i ->
                                val d = suggestions[i]
                                val label = d.member + when (d.kind) {
                                    ApiDoc.Kind.FUNCTION -> "()"
                                    ApiDoc.Kind.NAMESPACE -> "."
                                    else -> ""
                                }
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .widthIn(min = 48.dp)
                                        // Keep the editor (and the soft keyboard) focused while tapping.
                                        .clickable(onClickLabel = "Insert", role = Role.Button) { accept(d); runCatching { state.focus.requestFocus() } }
                                        .padding(horizontal = 12.dp),
                                ) {
                                    Text(
                                        label,
                                        style = Term.code.copy(
                                            color = if (d.kind == ApiDoc.Kind.KEYWORD) Term.prompt else Term.fg,
                                            fontWeight = if (i == 0) FontWeight.Bold else FontWeight.Normal,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
        // The reference comes in over the code from the side, as a page opened from it, and goes back out that way.
        val motion = rememberPageMotion()
        AnimatedVisibility(
            visible = referenceOpen,
            enter = motion.enter,
            exit = motion.exit,
            label = "reference",
        ) {
            Box {
                ReferencePage(
                    script.lang,
                    onBack = { closeReference(inserted = false) },
                    onPick = { doc ->
                        state.insert(doc.name + if (doc.kind == ApiDoc.Kind.FUNCTION) "(" else "")
                        closeReference(inserted = true)
                    },
                    onDirective = { line ->
                        // A directive is a line of its own. It goes above the line the cursor is on.
                        val done = EditorLogic.insertDirective(
                            state.value.text,
                            state.value.selection.min,
                            line
                        )
                        state.edit(TextFieldValue(done.text, TextRange(done.cursor)))
                        closeReference(inserted = true)
                    },
                    onIcon = { name ->
                        state.insert(
                            EditorLogic.iconInsert(
                                state.value.text,
                                state.value.selection.min,
                                name
                            )
                        )
                        closeReference(inserted = true)
                    },
                    onExample = { code ->
                        // An example goes in on lines of its own.
                        val done =
                            EditorLogic.insertBlock(state.value.text, state.value.selection.min, code)
                        state.edit(TextFieldValue(done.text, TextRange(done.cursor)))
                        closeReference(inserted = true)
                    },
                    ref = reference,
                )
                // On its way out after a pick or Back, the page takes no tap, and Back is the editor's again.
                if (!referenceOpen) {
                    Box(
                        Modifier
                            .matchParentSize()
                            .pointerInput(Unit) {
                                awaitPointerEventScope {
                                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                                }
                            },
                    )
                    BackHandler { close() }
                }
            }
        }
    }

    if (runWithOpen) {
        RunWithDialog(files.main.value.text, onDismiss = { runWithOpen = false }) { args, event ->
            runWithOpen = false
            run(args, event)
        }
    }

    conflict?.let { overwrite ->
        val about = conflictIn
        val done = { conflict = null; conflictIn = null }
        val stored = if (about == null) script.code else script.modules[about]
        if (stored != null) ChangedElsewhere(files.label(about), files[about] ?: state, stored, overwrite, done)
        else EditorQuestion(
            title = "${files.label(about)} was deleted",
            text = "It was deleted after you opened it here. Save it again with your text, or discard your text?",
            confirm = "Save" to { done(); overwrite() },
            other = "Discard" to { done(); about?.let(files::remove); Unit },
            onCancel = done,
        )
    }
    if (edits != null) {
        fun taken(name: String) = if (name in files.names) "$name.${script.lang.ext} is already there" else null
        if (adding) FileNameDialog("Add file", "Add", script.lang.ext, FILE_NAME_RULE, ::taken, onDismiss = { adding = false }) {
            adding = false
            addFile(edits, it)
        }
        renaming?.let { name ->
            FileNameDialog(
                "Rename ${files.label(name)}", "Rename", script.lang.ext, "Code that has require(\"$name\") needs the new name", ::taken,
                onDismiss = { renaming = null }, name = name,
            ) {
                renaming = null
                renameFile(edits, name, it)
            }
        }
    }
    if (closingGone) {
        EditorQuestion(
            title = "$file was deleted",
            text = "Your changes can't be saved to it. Copy them before closing?",
            confirm = "Copy and close" to {
                closingGone = false
                copyText(context, file, files.unsavedText(if (script.lang == ScriptLang.LUA) "--" else "//"))
                onClose(null)
            },
            other = "Close" to {
                closingGone = false
                onClose(null)
            },
            onCancel = { closingGone = false },
        )
    }
}

/**
 * The question when saving would write over a change made elsewhere to [file] (a script's or a
 * shader's), which is [stored] now: Overwrite does [overwrite]; Reload shows [stored] in the editor
 * ([state]), and Undo brings the text back. [done] closes the question, whatever the answer.
 */
@Composable
internal fun ChangedElsewhere(file: String, state: EditorState, stored: String, overwrite: () -> Unit, done: () -> Unit) {
    EditorQuestion(
        title = "$file changed elsewhere",
        text = "It was changed after you opened it here. Overwrite it with your text, or reload it? After a reload, Undo brings your text back.",
        confirm = "Overwrite" to {
            done()
            overwrite()
        },
        other = "Reload" to {
            done()
            state.replaceWithStored(stored)
            state.message = EditorMessage("Reloaded $file", EditorMessage.Kind.OK)
        },
        onCancel = done,
    )
}

/** What the message line says when text that can't be saved can't be kept for later either. */
private const val NOT_KEPT = "The unsaved text can't be kept on the phone. Copy it before you close this window"

/** What the message line says when the code changed elsewhere and the editor has unsaved text. */
internal const val CHANGED_NOTE = "%s changed elsewhere. Saving asks before it overwrites"

/** What the message line says once the script was deleted while open. */
private const val GONE_NOTE = "%s was deleted. Your text stays here until you close this window"

/**
 * A run's lines under the code, in plain text as the log shows them, with errors in red. ✕ closes it.
 * The lines take at most [maxHeight], read here, so only this part follows the code's height as it changes.
 */
@Composable
private fun RunOutput(
    lines: List<com.mtwabpin.kolahal.data.LogEntry>,
    maxHeight: () -> androidx.compose.ui.unit.Dp,
    onClose: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Term.surface.copy(alpha = 0.6f))
            .testTag("run-output")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp)
        ) {
            Text(
                if (lines.isEmpty()) "output · none" else "output · ${lines.size} line${if (lines.size == 1) "" else "s"}",
                style = Term.phoneText.copy(color = Term.dim),
                modifier = Modifier.weight(1f),
            )
            LabeledIconButton(
                R.drawable.ic_close,
                "Close output",
                onClick = onClose,
                tint = Term.dim
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight())
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            lines.forEach { e ->
                Text(
                    e.shownText,
                    style = Term.code.copy(color = if (e.kind == com.mtwabpin.kolahal.data.LogKind.ERROR) Term.error else Term.fg),
                    modifier = Modifier.padding(vertical = 2.dp),
                )
            }
        }
    }
}
