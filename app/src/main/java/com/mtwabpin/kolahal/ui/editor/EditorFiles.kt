// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import android.content.Context
import android.os.Bundle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.terminal.CodePlace
import com.mtwabpin.kolahal.terminal.CodeSave
import com.mtwabpin.kolahal.terminal.FilesSave
import com.mtwabpin.kolahal.terminal.FilesToSave
import com.mtwabpin.kolahal.terminal.ModuleUndo
import com.mtwabpin.kolahal.terminal.SaveRequest
import java.io.File
import java.util.concurrent.TimeUnit

/** A message's line of code, and the words around it: "Saved · " [before], what is wrong there ([said]), and the [hint] for a tap. */
internal class EditorPlace(val at: CodePlace, val said: String, val before: String = "", val hint: String = "")

/** A file that was deleted in the editor: its name, the [undo] that brings it back, and what the editor had of it ([state]), unsaved text too. */
internal class DeletedFile(val name: String, val undo: ModuleUndo, val state: EditorState? = null)

/**
 * The files of one plugin in its editor: the [main] file, its modules and its web files, each with a text, a cursor, undo steps and a stored
 * copy of its own ([EditorState]). One of them shows ([current]). They share the message line.
 *
 * A module is called by its name, `forecast`, and a web file by its own, `lesson.html`: it always has a dot, and a module's
 * never has. Null is the main file.
 */
@Stable
internal class EditorFiles(
    plugin: String,
    private val ext: String,
    val main: EditorState,
    others: Map<String, EditorState> = emptyMap(),
    open: String? = null,
    private val messages: MutableState<EditorMessage?> = main.messages,
) {
    /** The plugin's name. */
    var plugin by mutableStateOf(plugin)

    private val states = mutableStateMapOf<String, EditorState>().apply { putAll(others) }

    /** The modules and then the web files, in the order of the `@modules` and `@web` lines. One that was deleted elsewhere stays, last, while it has unsaved text. */
    var names by mutableStateOf(others.keys.toList())
        private set

    /** The module or web file that shows, or null for the main file. */
    var open by mutableStateOf(open?.takeIf { it in others })
        private set

    /** The modules among the [names]. */
    val modules: List<String> get() = names.filterNot(PluginPack::isWeb)

    /** The web file that shows, or null when it is the main file or a module: the plugin's own code. */
    val openWeb: String? get() = open?.takeIf(PluginPack::isWeb)

    /** Whether another file was opened since the editor opened. */
    var switched by mutableStateOf(false)
        private set

    val current: EditorState get() = open?.let { states[it] } ?: main

    operator fun get(file: String?): EditorState? = if (file == null) main else states[file]

    /**
     * `weather.lua`, `forecast.lua`, `lesson.html`; a module that is called as its plugin has its folder in front, and so has a
     * web file that is called as the main file or a module (`web/quiz.js`).
     */
    fun label(file: String?): String = when {
        file == null -> "$plugin.$ext"
        PluginPack.isWeb(file) -> if (file == "$plugin.$ext" || modules.any { "$it.$ext" == file }) PluginPack.WEB_FILES + file else file
        file == plugin -> "${PluginPack.MODULES}$file.$ext"
        else -> "$file.$ext"
    }

    /** The files with unsaved text, the main file first. */
    val unsaved: List<String?> get() = (listOf(null) + names).filter { this[it]?.dirty == true }

    /** Shows [file] (null: the main file). The find bar stays as it is, and the keyboard too, or it comes up with [focus]. */
    fun open(file: String?, focus: Boolean = false) {
        val from = current
        val to = this[file] ?: return
        if (from === to) return
        to.findOpen = from.findOpen
        to.replaceOpen = from.replaceOpen
        to.query = from.query
        to.replacement = from.replacement
        to.ignoreCase = from.ignoreCase
        to.focused = from.focused
        to.takesFocus = from.focused || focus
        switched = true
        open = file
        // The message says where its line is as seen from the file that shows.
        messages.value?.let { m -> m.place?.let { messages.value = message(it, m.kind) } }
    }

    /** Opens the file of [place], at its line. */
    fun go(place: CodePlace) {
        if (this[place.module] == null) return
        open(place.module)
        current.goTo = place.line
    }

    /** What the message line says of [place]: "Line 12: …" in the file that shows, "forecast.lua, line 12: …" in another. A tap goes there. */
    fun message(place: EditorPlace, kind: EditorMessage.Kind): EditorMessage {
        val line = "ine ${place.at.line}: "
        val where = when {
            place.at.module != open -> "${label(place.at.module)}, l$line"
            place.before.isEmpty() -> "L$line"
            else -> "l$line"
        }
        return EditorMessage(place.before + where + place.said + place.hint, kind, place = place, action = {
            go(place.at)
            // It is there now, so the hint goes.
            messages.value = message(EditorPlace(place.at, place.said, place.before), kind)
        })
    }

    /** The unsaved text of every file, to save. [overwrite]: also the ones that changed elsewhere. */
    fun toSave(overwrite: Set<String?> = emptySet()): FilesToSave {
        fun request(file: String?) = this[file]!!.let { SaveRequest(it.value.text, it.saved, file in overwrite) }
        return FilesToSave(
            if (main.dirty) request(null) else null,
            unsaved.filterNotNull().associateWith(::request),
        )
    }

    /**
     * [files] were saved, as [save] says: those it held back keep their unsaved text. A file that the main file doesn't name
     * in its `@modules` or `@web` line any more leaves the editor.
     */
    fun saved(files: FilesToSave, save: FilesSave) {
        if (files.main != null || save.main != null) {
            val code = save.main ?: files.main!!.text
            // The save put the name of a deleted file in the line again. What was typed since stays, as unsaved text.
            if (code != main.value.text && main.value.text == (files.main?.text ?: main.saved)) main.replaceWithStored(code)
            main.saved = code
        }
        for ((name, request) in files.others) {
            val state = states[name] ?: continue
            if (name in save.held) continue
            state.saved = request.text
            if (name in save.names || state.dirty) continue
            if (messages.value?.text == DELETED_NOTE.format(label(name))) messages.value = null
            remove(name)
        }
    }

    /** What is said of the files that a save held back ([FilesSave.held]), or null for none. [saved]: whether it says that the others were saved. */
    fun held(held: Map<String, String>, saved: Boolean): String? {
        val (name, why) = held.entries.firstOrNull() ?: return null
        val more = if (held.size > 1) " (and ${held.size - 1} more)" else ""
        return (if (saved) "Saved, but not ${label(name)}: " else "${label(name)} isn't saved: ") + why + more
    }

    /** How many saves are under way ([saving]). */
    private var saves = 0

    /** What [stored] was given while a save was under way. */
    private var waiting: Pair<String, Map<String, String>>? = null

    /**
     * Saves [files] with [save], and takes in what was saved. What the plugin is stored with can be read before the save has
     * answered. It waits for the answer then, so the editor doesn't take its own save for a change made elsewhere.
     */
    suspend fun saving(files: FilesToSave, save: suspend (FilesToSave) -> FilesSave): FilesSave {
        saves++
        var written: String? = null
        try {
            return save(files).also {
                if (it.result !is CodeSave.Done) return@also
                saved(files, it)
                written = it.main
            }
        } finally {
            val (code, others) = waiting ?: (null to emptyMap())
            if (--saves == 0) {
                waiting = null
                // One from before the save is followed by the one that has it.
                if (code != null && (written == null || code == written)) stored(code, others)
            }
        }
    }

    /** The unsaved texts together, to copy: one as it is, several each under its name. [comment] starts a comment. */
    fun unsavedText(comment: String): String = unsaved.let { files ->
        if (files.size < 2) current.takeIf { files.isEmpty() }?.value?.text ?: this[files.single()]!!.value.text
        else files.joinToString("\n\n") { "$comment ${label(it)}\n${this[it]!!.value.text}" }
    }

    /** Whether the texts can't be changed for a moment ([EditorState.locked]): from the save before a change of the files until it is made. */
    var locked = false
        set(value) {
            field = value
            (states.values + main).forEach { it.locked = value }
        }

    /** True while the editor itself adds, renames, deletes or brings back a module: what is stored then is no change made elsewhere. */
    var changing = false

    /** A rename the editor asked for, from one name to the other: the file keeps its text, cursor and undo steps. */
    var renaming: Pair<String, String>? = null

    /** The module that the editor is deleting: it goes also with unsaved text, which its [DeletedFile] keeps. */
    var deleting: String? = null

    /** The files deleted here since the window opened, the last delete of each name. */
    private var deleted by mutableStateOf(emptyList<DeletedFile>())

    /** Those that can come back: no other file has the name now. */
    val restorable: List<DeletedFile> get() = deleted.filter { it.name !in names }

    fun deleted(file: DeletedFile) {
        deleted = deleted.filter { it.name != file.name } + file
    }

    /** [file] is stored again: the editor has it as it was, with its unsaved text, cursor and undo steps. */
    fun restored(file: DeletedFile) {
        deleted = deleted - file
        val stored = states[file.name] ?: return
        if (file.state != null && file.state.saved == stored.saved) states[file.name] = file.state
    }

    /** The files that were deleted elsewhere and stay for their unsaved text, once the message line said so. */
    private val lost = HashSet<String>()

    /** The plugin is stored with the main file [code] and the [others] ([Script.others]) now. Each file takes that in as [EditorState.storedChanged] says. */
    fun stored(code: String, others: Map<String, String>) {
        if (saves > 0) {
            waiting = code to others
            return
        }
        renaming?.let { (from, to) ->
            val state = states[from]
            if (state != null && to in others && from !in others) {
                states.remove(from)
                states[to] = state
                if (open == from) open = to
            }
        }
        main.storedChanged(code, label(null), quiet = changing)
        for ((name, text) in others) {
            val state = states[name]
            if (state == null) states[name] = EditorState(text, TextFieldValue(text, TextRange.Zero), messages = messages)
            else state.storedChanged(text, label(name), quiet = changing)
        }
        val gone = states.keys.filter { it !in others }
        for (name in gone) when {
            !states.getValue(name).dirty || name == deleting -> remove(name)
            lost.add(name) -> messages.value = EditorMessage(DELETED_NOTE.format(label(name)), EditorMessage.Kind.NOTE)
        }
        lost.retainAll(gone.toSet())
        names = others.keys.toList() + gone.filter { it in states }
    }

    /** Takes [file] out of the editor, with its unsaved text. The main file shows when it was open. */
    fun remove(file: String) {
        if (open == file) open(null)
        states.remove(file)
        lost.remove(file)
        names = names - file
    }

    companion object {
        private const val DELETED_NOTE = "%s was deleted. Its unsaved text stays here, and saving asks first"

        /** Stands for a saved copy that isn't the stored one any more: no text has it, so saving finds the change and asks. */
        internal const val CHANGED = "\u0000"

        /**
         * The most text of all files together that goes into the window's saved state, in characters: as much as
         * [EditorState.saver] puts there ([KEPT_TEXT_MAX], twice).
         */
        internal const val KEPT_MAX = 2 * KEPT_TEXT_MAX

        /**
         * Keeps the files while the window is in the background: which one is open, each cursor, the find bar, the
         * texts that aren't saved, and the files that were deleted here, to bring back. A saved text comes back from storage, so it isn't kept. Past [KEPT_MAX] together, a
         * text goes into a file ([drafts]). Of the copy a text was opened from, its SHA-256 is kept: enough to know whether
         * the stored one is still the same.
         *
         * [script] is the plugin as it is stored when they come back. Unsaved text that can't be read again, as there was no
         * space to keep it, is said to be lost.
         */
        fun saver(script: Script, drafts: EditorDrafts) = Saver<EditorFiles, Any>(
            save = { files ->
                var left = KEPT_MAX
                fun kept(text: String): Any = if (text.length <= left) text.also { left -= it.length } else arrayListOf(drafts.keep(text))
                val order = (listOf(files.open, null) + files.names).distinct()
                val gone = ArrayList<Any>()
                arrayListOf<Any>(files.open ?: false, files.current.keptFind(), gone).apply {
                    for (name in order) {
                        val state = files[name] ?: continue
                        val text = state.value.text
                        add(
                            arrayListOf(
                                name ?: false, state.value.selection.start, state.value.selection.end, if (state.dirty) kept(text) else false,
                                if (state.dirty) sha256Hex(state.saved.toByteArray()) else false,
                            )
                        )
                    }
                    for (file in files.restorable) file.undo.deleted?.let { (name, text) -> gone.add(arrayListOf(name, kept(text), ArrayList(file.undo.names))) }
                }
            },
            restore = { kept ->
                val list = kept as List<*>
                fun text(kept: Any?) = (kept as? String) ?: (kept as? List<*>)?.let { drafts.read(it.single() as String) }
                val messages = mutableStateOf<EditorMessage?>(null)
                val states = LinkedHashMap<String?, EditorState>()
                val lost = ArrayList<String?>()
                val others = script.others
                for (entry in list.drop(3)) {
                    val (name, start, end, typed, base) = entry as List<*>
                    val stored = if (name is String) others[name] else script.code
                    val back = text(typed)
                    if (back == null && typed != false) lost += name as? String
                    val text = back ?: stored ?: continue
                    val saved = when {
                        back == null -> text
                        base !is String || stored == text -> stored ?: CHANGED
                        stored != null && sha256Hex(stored.toByteArray()) == base -> stored
                        else -> CHANGED
                    }
                    val at = TextRange((start as Int).coerceIn(0, text.length), (end as Int).coerceIn(0, text.length))
                    states[name as? String] = EditorState(stored ?: text, TextFieldValue(text, at), saved, messages = messages)
                }
                of(script, states, list[0] as? String, messages).apply {
                    current.restoreFind(list[1] as List<*>)
                    for (entry in list[2] as List<*>) {
                        val (name, was, names) = entry as List<*>
                        val undo = ModuleUndo.ofDelete(script, name as String, text(was) ?: continue, (names as List<*>).filterIsInstance<String>())
                        deleted(DeletedFile(name, undo))
                    }
                    if (lost.isNotEmpty()) messages.value = EditorMessage(
                        "The unsaved text of ${lost.joinToString(", ", transform = ::label)} is lost: the phone had no space to keep it",
                        EditorMessage.Kind.ERROR,
                    )
                }
            },
        )

        /**
         * The files of [script] as its editor opens, at [place] when given. Texts that the last editor couldn't save ([unsaved])
         * are there again as unsaved text, and the message line says so.
         */
        internal fun opened(script: Script, place: CodePlace?, unsaved: FilesToSave?): EditorFiles {
            val others = script.others
            fun stored(file: String?) = if (file == null) script.code else others[file]
            val messages = mutableStateOf<EditorMessage?>(null)
            val states = LinkedHashMap<String?, EditorState>()
            val left = listOfNotNull(unsaved?.main?.let { null to it }) + unsaved?.others.orEmpty().toList()
            for ((file, request) in left) {
                val now = stored(file)
                if (now == request.text) continue
                val at = TextRange(if (file == null) request.text.length else 0)
                val saved = if (now != null && now == request.base) now else CHANGED
                // Typed over the stored copy, so Undo shows that one.
                states[file] = EditorState(now ?: request.text, TextFieldValue(now ?: request.text), saved, messages = messages)
                    .apply { edit(TextFieldValue(request.text, at)) }
            }
            val back = states.keys.toList()
            if (place != null) (states[place.module] ?: stored(place.module)?.let { EditorState(it, TextFieldValue(it), messages = messages) })?.let {
                it.value = it.value.copy(selection = selectionAtLine(it.value.text, place.line))
                it.flashLine = place.line
                states[place.module] = it
            }
            val files = of(script, states, place?.module, messages)
            if (back.isNotEmpty()) {
                val more = if (back.size > 1) " (and ${back.size - 1} more)" else ""
                val text = "Your unsaved text of ${files.label(back.first())} is here$more"
                messages.value = if (back.first() == files.open) EditorMessage(text, EditorMessage.Kind.NOTE)
                else EditorMessage("$text · tap to open it", EditorMessage.Kind.NOTE, action = {
                    files.open(back.first())
                    messages.value = null
                })
            }
            return files
        }

        /** The files of [script], as they are stored, but for those [states] has already. */
        internal fun of(script: Script, states: Map<String?, EditorState>, open: String?, messages: MutableState<EditorMessage?>): EditorFiles {
            fun state(text: String, at: Int) = EditorState(text, TextFieldValue(text, TextRange(at)), messages = messages)
            val stored = script.others
            val others = stored.mapValues { (name, text) -> states[name] ?: state(text, 0) } +
                states.entries.mapNotNull { (name, state) -> name?.takeIf { it !in stored }?.let { it to state } }
            return EditorFiles(script.name, script.lang.ext, states[null] ?: state(script.code, script.code.length), others, open, messages)
        }
    }
}

/**
 * Texts that are too long for a window's saved state, in the folder [dir] of the window's plugin: they are written as the
 * window goes to the background with text that can't be saved, and read when Android brings it back.
 */
internal class EditorDrafts(private val dir: File) {
    /** Writes [text], as far as the phone has the space: without it, [read] finds nothing. Returns the name to read it by: its SHA-256. */
    fun keep(text: String): String {
        val bytes = text.toByteArray()
        val name = sha256Hex(bytes)
        val file = File(dir, name)
        runCatching {
            dir.mkdirs()
            if (!file.isFile || file.length() != bytes.size.toLong()) file.writeBytes(bytes)
        }
        return name
    }

    /** The text [keep] wrote as [name], or null when it isn't there whole. */
    fun read(name: String): String? =
        runCatching { File(dir, name).readBytes() }.getOrNull()?.takeIf { sha256Hex(it) == name }?.decodeToString()

    /** The window opened anew, or closed: nothing is to come back. Drafts of other plugins that nobody came back for in a month go too. */
    fun clear() {
        dir.deleteRecursively()
        val old = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(30)
        dir.parentFile?.listFiles()?.filter { it.lastModified() < old }?.forEach { it.deleteRecursively() }
    }

    companion object {
        /** Those of the editor of plugin [id]. */
        fun of(context: Context, id: Long) = EditorDrafts(EditorTexts.drafts(context, id))
    }
}

/**
 * The unsaved text in [kept], the saved state of a window of Kolahal 1.17.0 or older whose editor had the main file only. Null for
 * none, and in the state of today's editor, which brings its text back by itself ([EditorFiles.saver]).
 *
 * Android keeps that state over an update of the app, but the editor that comes back then keeps its own in another place and form.
 * Mostly the text was saved as the window went to the background. This is for text that couldn't be, as the plugin had changed elsewhere.
 * What is looked for is the list that [EditorState.saver] makes.
 */
internal fun unsavedOfOneFile(kept: Any?): SaveRequest? = when (kept) {
    is Bundle -> runCatching {
        kept.classLoader = EditorFiles::class.java.classLoader
        @Suppress("DEPRECATION")
        kept.keySet().firstNotNullOfOrNull { unsavedOfOneFile(kept.get(it)) }
    }.getOrNull()

    is List<*> -> {
        val text = (kept.firstOrNull() as? List<*>)?.takeIf { it.size == 3 && it[1] is Int && it[2] is Int }
        if (kept.size == 7 && text != null && kept[2] is Boolean && kept[3] is Boolean && kept[6] is Boolean) {
            val (typed, saved) = text[0] as? String to kept[1] as? String
            if (typed != null && saved != null && typed != saved) SaveRequest(typed, saved) else null
        } else kept.firstNotNullOfOrNull(::unsavedOfOneFile)
    }

    else -> null
}

/** The files of [script] in its editor, kept over a rotation and the end of the process. It opens as [EditorFiles.opened] says. */
@Composable
internal fun rememberEditorFiles(script: Script, place: CodePlace?, unsaved: FilesToSave?): EditorFiles {
    val drafts = EditorDrafts.of(LocalContext.current, script.id)
    return rememberSaveable(script.id, saver = EditorFiles.saver(script, drafts)) {
        drafts.clear()
        EditorFiles.opened(script, place, unsaved)
    }
}
