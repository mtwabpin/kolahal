// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.database.sqlite.SQLiteException
import androidx.annotation.VisibleForTesting
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.EditorTexts
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * An editor's text to save: [text] as typed, and [base], the stored code it was opened or last saved
 * from. When the stored code is no longer [base], someone else changed it meanwhile (a `script` or
 * `shader` command, the script folder read again, an update), and saving asks first. [overwrite] is
 * the answer Overwrite.
 */
data class SaveRequest(val text: String, val base: String, val overwrite: Boolean = false)

/** What saving an editor's text came to ([ScriptEdits.saveFiles], [ShaderEdits.save]). */
sealed interface CodeSave {
    /**
     * Written. [changed]: what saving changed beyond the code, such as "runs every 1h" (scripts).
     * [check]: what `shader check` finds in it (shaders); null when the file can't be read.
     */
    data class Done(val changed: String? = null, val check: Shaders.Check? = null) : CodeSave

    /** Nothing written: the stored code changed since [SaveRequest.base], and is [stored] now. */
    data class Changed(val stored: String) : CodeSave

    /** Nothing written: the script was deleted, or the shader removed. */
    data object Gone : CodeSave

    /** Nothing written, because of [why]. */
    data class Failed(val why: String) : CodeSave
}

/**
 * The files of a plugin that have unsaved text in its editor, to save in one go ([ScriptEdits.saveFiles]): the [main] file,
 * null when it has none, and the [others], its modules by `forecast` and its web files by `lesson.html` ([Script.others]).
 */
class FilesToSave(val main: SaveRequest?, val others: Map<String, SaveRequest> = emptyMap())

/**
 * What saving [FilesToSave] came to: [result], for all of them together.
 * - [changed]: with [CodeSave.Changed], the files that changed elsewhere, null for the main one.
 * - [names]: with [CodeSave.Done], the modules and web files that the stored main file names.
 * - [main]: with [CodeSave.Done], the main file's code as it is stored now. Null when nothing was written.
 * - [held]: with [CodeSave.Done], the modules and web files that weren't written as there is no room for them, by name, and why: "it is over
 *   64 KB". The other files were.
 * - [kept]: whether the texts that weren't written are kept for the next time the editor opens ([UnsavedTexts]).
 */
data class FilesSave(
    val result: CodeSave,
    val changed: List<String?> = emptyList(),
    val names: List<String> = emptyList(),
    val main: String? = null,
    val held: Map<String, String> = emptyMap(),
    val kept: Boolean = true,
)

/** A line of a plugin's code, 1-based: in the module [module] (`forecast`), or in the main file when null. */
data class CodePlace(val module: String?, val line: Int)

/** What the plugin editor calls to edit a plugin's modules and web files too. Each call reads the plugin again before it answers. */
interface PluginFilesEdits {
    /** [ScriptEdits.saveFiles] */
    suspend fun save(files: FilesToSave): FilesSave

    /** [ScriptEdits.runFiles] */
    suspend fun run(files: FilesToSave, args: List<String>, event: Map<String, Any?>?): FilesSave

    /** [ScriptEdits.addModule], with an empty file. */
    suspend fun add(module: String): ModuleEdit

    /** [ScriptEdits.renameModule] */
    suspend fun rename(module: String, to: String): ModuleEdit

    /** [ScriptEdits.deleteModule] */
    suspend fun delete(module: String): ModuleEdit

    /** [ScriptEdits.undo] */
    suspend fun undo(change: ModuleUndo): ModuleEdit
}

/** What adding, renaming or deleting a module came to ([ScriptEdits.addModule]). */
sealed interface ModuleEdit {
    /** Done. [ScriptEdits.undo] with [undo] takes it back. */
    data class Done(val undo: ModuleUndo) : ModuleEdit

    /** Nothing changed: the plugin was deleted. */
    data object Gone : ModuleEdit

    /** Nothing changed, because of [why], which is said as it is. */
    data class Failed(val why: String) : ModuleEdit
}

/**
 * A plugin before and after one change to its modules, for Undo. What the change touches is the `@modules` line of the main
 * file, and the modules' files.
 */
class ModuleUndo internal constructor(
    internal val id: Long,
    internal val before: Code,
    internal val after: Code,
) {
    /** The main file's code after the change. */
    val main: String get() = after.main

    /** The modules after the change that the main file names, in its order, by `forecast`. */
    fun modules(lang: ScriptLang): Map<String, String> {
        val texts = PluginModules.texts(after.files, lang)
        return ScriptMeta.modules(main).mapNotNull { name -> texts[name]?.let { name to it } }.toMap()
    }

    /** The same with the web files, which the change left alone: [Script.others] after it. */
    fun others(lang: ScriptLang): Map<String, String> =
        modules(lang) + ScriptMeta.web(main).mapNotNull { name -> after.files[name]?.let { name to it } }

    /** The names on the `@modules` line before the change. */
    internal val names: List<String> get() = ScriptMeta.modules(before.main)

    /** The file that the change deleted, or null when it did something else. */
    private val file: String? =
        (before.files.keys - after.files.keys).singleOrNull()?.takeIf { before.files.size == after.files.size + 1 }

    /** The module that the change deleted ([ScriptEdits.deleteModule]) and its text, or null when it did something else. */
    internal val deleted: Pair<String, String>? get() = file?.let { PluginModules.nameOf(it) to before.files.getValue(it) }

    /** The main file, and the modules and web files by their names in [PluginPack], also one that no line names. */
    internal data class Code(val main: String, val files: Map<String, String>)

    internal companion object {
        /** The Undo of a delete of [module] from [script], made again from what an editor kept of it: its [text], and the [names] there were ([ModuleUndo.names]). */
        fun ofDelete(script: Script, module: String, text: String, names: List<String>) = ModuleUndo(
            script.id,
            Code(ScriptMeta.withModules("", script.lang, names), mapOf(PluginPack.moduleFile(module, script.lang) to text)),
            Code("", emptyMap()),
        )
    }
}

/**
 * Saves made in an editor's window, for home: the script editor and the shader editor are windows of
 * their own, with view models of their own, so home's view model doesn't see their saves happen. One
 * for the process, as the stores are.
 * - A script saved: home reads its scripts again (the list, the commands, the header and widgets).
 *   Its timers and access are set by the save itself ([ScriptEdits.saveFiles]).
 * - A shader saved: what home last found wrong with it is forgotten ([ShaderActions.forget]). The
 *   shader over home and the live wallpaper read the file again by themselves ([Shaders.version]).
 */
object EditorSaves {
    sealed interface Saved {
        data class Script(val id: Long) : Saved
        data class Shader(val name: String) : Saved
    }

    // A save is told without waiting: home and the pages' window read again anyway when they come back.
    private val _saves = MutableSharedFlow<Saved>(extraBufferCapacity = 16)
    val saves: SharedFlow<Saved> = _saves

    fun tell(saved: Saved) {
        _saves.tryEmit(saved)
    }
}

/**
 * What the script editor does with a script: save its code, run it, and read a run's lines back. Its
 * window ([ScriptEditorViewModel]) calls these; they read and write the stores, so each call is off
 * the main thread, one at a time.
 */
class ScriptEdits @VisibleForTesting internal constructor(context: Context, private val byId: (Long) -> Script?) {
    constructor(context: Context) : this(context, ScriptRepository.get(context)::byId)

    private val app = context.applicationContext
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)

    /**
     * Script [id] as it is stored now, with the texts of its web files, or null when it was deleted. [had]: as it was read
     * before, so that they are only read again when one changed.
     */
    fun read(id: Long, had: Script? = null): Script? = byId(id)?.let { scripts.withWeb(it, had) }

    /** The texts of script [id] that the editor's last save didn't write ([saveFiles]), or null for none. */
    fun unsaved(id: Long): FilesToSave? = UnsavedTexts.of(app, id).read()

    /** Runs the script [id] as it is stored. Null once it is on its way, else [CodeSave.Gone], or [CodeSave.Failed] when it can't be read. */
    private fun start(id: Long, args: List<String>, event: Map<String, Any?>?): CodeSave? {
        val script = try {
            byId(id) ?: return CodeSave.Gone
        } catch (e: SQLiteException) {
            if (!Quietly.isPhones(e)) throw e
            return failed(e)
        }
        runNowWithText(app, script, args, event)
        logs.add(LogKind.INFO, runningText(script.name), ctx = LogContext.of(LogContext.SCRIPT to script.name))
        return null
    }

    /**
     * Saves the main file, the modules and the web files of the plugin [id] that have unsaved text, all in one step ([saveCode]). Each is
     * compared with what is stored first: when one changed since the editor read it, and [SaveRequest.overwrite] isn't set for
     * it, nothing is written, and [FilesSave.changed] says which. Home hears of the save ([EditorSaves]).
     *
     * A file that was deleted meanwhile counts as changed. With [SaveRequest.overwrite] it is there again, its name too.
     *
     * A file whose name was taken out of the main file's line by hand is kept with the plugin, its text saved like any other,
     * and is there again once the line names it.
     *
     * A file there is no room for holds up no other file: it isn't written, and [FilesSave.held] says why. Every text that
     * wasn't written is kept for the next time the editor opens ([unsaved]), but for a plugin that was deleted. That holds too
     * when the phone can't read what is stored.
     */
    fun saveFiles(id: Long, files: FilesToSave): FilesSave = PluginPack.holding {
        val saved = try {
            compareAndSave(id, files)
        } catch (e: Exception) {
            FilesSave(failed(e))
        }
        val left = when (saved.result) {
            CodeSave.Gone -> FilesToSave(null)
            is CodeSave.Done -> FilesToSave(null, files.others.filterKeys { it in saved.held })
            else -> files
        }
        // Still held: a delete of the plugin meanwhile waits, and then takes this with it ([com.mtwabpin.kolahal.data.EditorTexts]).
        saved.copy(kept = runCatching { UnsavedTexts.of(app, id).keep(left) }.isSuccess)
    }

    /** What a save came to that [e] ended. */
    private fun failed(e: Exception) = CodeSave.Failed(e.message ?: e.javaClass.simpleName)

    private fun compareAndSave(id: Long, files: FilesToSave): FilesSave {
        val before = byId(id) ?: return FilesSave(CodeSave.Gone)
        val stored = PluginPack.editable(app, before.name)
        fun file(name: String) = PluginPack.editorFile(name, before.lang)
        fun changed(request: SaveRequest, now: String?) = !request.overwrite && now != request.base && now != request.text
        val changed = listOfNotNull(files.main).filter { changed(it, before.code) }.map { null } +
            files.others.filter { (name, it) -> changed(it, stored[file(name)]) }.keys
        if (changed.isNotEmpty()) return FilesSave(CodeSave.Changed(before.code), changed)
        val main = files.main?.text ?: before.code
        /** The main file, with the names of those of [others] that were deleted meanwhile in their line again. */
        fun naming(others: Set<String>): String {
            val (names, web) = ScriptMeta.modules(main) to ScriptMeta.web(main)
            val (webAgain, again) = others.filter { file(it) !in stored && it !in names && it !in web }.partition(PluginPack::isWeb)
            val code = if (again.isEmpty()) main else ScriptMeta.withModules(main, before.lang, names + again)
            return if (webAgain.isEmpty()) code else ScriptMeta.withWeb(code, before.lang, web + webAgain)
        }
        val (after, held) = withRoom(before, naming(files.others.keys), stored, files.others.mapValues { it.value.text })
        if (files.main == null && files.others.size == held.size) return FilesSave(CodeSave.Done(), names = namesIn(before.code), held = held)
        val code = naming(files.others.keys - held.keys)
        return FilesSave(
            try {
                ScriptCatalog(app).recordWeb(before.name, after.filter { (name, text) -> PluginPack.isWeb(name) && stored[name] != text }.keys)
                CodeSave.Done(saveCode(before, code, after.takeIf { it != stored })).also { EditorSaves.tell(EditorSaves.Saved.Script(id)) }
            } catch (_: ScriptRepository.CodeChanged) {
                return compareAndSave(id, files)
            },
            names = namesIn(code),
            main = code,
            held = held,
        )
    }

    /** The files beside it that the main file [code] names, as [FilesSave.names]. */
    private fun namesIn(code: String): List<String> = ScriptMeta.modules(code) + ScriptMeta.web(code)

    /**
     * The files of the plugin [s] once the [texts] of its modules and web files are saved over the [stored] ones, as far as there is room
     * for them, and those left out, with why. A text that makes its file smaller, or larger by less, goes first, so few are left out.
     */
    private fun withRoom(s: Script, main: String, stored: Map<String, String>, texts: Map<String, String>): Pair<Map<String, String>, Map<String, String>> {
        fun bytes(text: String?) = text.orEmpty().toByteArray().size
        var files = stored
        val held = LinkedHashMap<String, String>()
        for ((name, text) in texts.entries.sortedBy { bytes(it.value) - bytes(stored[PluginPack.editorFile(it.key, s.lang)]) }) {
            val more = files + (PluginPack.editorFile(name, s.lang) to text)
            val most = if (PluginPack.isWeb(name)) PluginPack.MAX_WEB_FILE else PluginPack.MAX_MODULE
            val why = if (bytes(text) > most) "it is over ${size(most)}" else tooLarge(s.name, main, s.lang, more)
            if (why == null) files = more else held[name] = why.replaceFirstChar(Char::lowercase)
        }
        return files to held
    }

    /**
     * Saves the files ([saveFiles]) and runs the plugin, with [args] and as [event] when given (the editor's "Run with"). The log
     * says "Running x…", as for `script run`. It doesn't run when one of the files wasn't saved.
     */
    fun runFiles(id: Long, files: FilesToSave, args: List<String>, event: Map<String, Any?>?): FilesSave {
        val saved = saveFiles(id, files)
        if (saved.result !is CodeSave.Done || saved.held.isNotEmpty()) return saved
        return start(id, args, event)?.let { FilesSave(it) } ?: saved
    }

    /**
     * Saves the editor's text as the module [module] (`forecast`) of the plugin [id], as [saveFiles] does for several files:
     * [SaveRequest.base] is the module's text as the editor read it. The main file and the timers stay as they are.
     * [CodeSave.Gone] when the plugin was deleted, or no longer has the module.
     */
    fun saveModule(id: Long, module: String, request: SaveRequest): CodeSave = PluginPack.holding {
        try {
            val before = byId(id) ?: return@holding CodeSave.Gone
            val stored = before.modules[module] ?: return@holding CodeSave.Gone
            if (!request.overwrite && stored != request.base && stored != request.text) return@holding CodeSave.Changed(stored)
            if (stored == request.text) return@holding CodeSave.Done()
            val files = PluginPack.editable(app, before.name) + (PluginPack.moduleFile(module, before.lang) to request.text)
            tooLarge(before.name, before.code, before.lang, files)?.let { return@holding CodeSave.Failed(it) }
            CodeSave.Done(saveCode(before, before.code, files)).also { EditorSaves.tell(EditorSaves.Saved.Script(id)) }
        } catch (_: ScriptRepository.CodeChanged) {
            saveModule(id, module, request)
        } catch (e: Exception) {
            failed(e)
        }
    }

    /**
     * Adds the module [module] with [text] to the plugin [id]: its file, and its name at the end of the `@modules` line,
     * which is made when there is none. A name the line has already, with its file missing, gets the file. A file that was
     * kept when its name was taken out of the line by hand is taken as it is: [text] is for one that isn't there.
     * The main file is written, so its text is to be saved first ([saveFiles]).
     */
    fun addModule(id: Long, module: String, text: String = ""): ModuleEdit = editModules(id) { s, files ->
        val names = s.parsed.modules
        val file = PluginPack.moduleFile(module, s.lang)
        val kept = files[file]
        when {
            !PluginPack.isModuleName(module) -> throw Refused(BAD_NAME)
            module in s.modules -> throw Refused("${s.name} already has $module.${s.lang.ext}")
            module !in names && names.size >= PluginPack.MAX_MODULES -> throw Refused(TOO_MANY)
            kept != null && text.isNotBlank() && text != kept -> throw Refused(unnamed(s, module))
        }
        ScriptMeta.withModules(s.code, s.lang, (names + module).distinct()) to files + (file to (kept ?: text))
    }

    /**
     * Calls the module [module] of the plugin [id] [to]: its file, and its name in the `@modules` line, where it is. A
     * `require` of the old name is code, and stays: [com.mtwabpin.kolahal.script.ScriptCheck] points it out.
     */
    fun renameModule(id: Long, module: String, to: String): ModuleEdit = editModules(id) { s, files ->
        val text = s.modules[module] ?: throw Refused("${s.name} has no $module.${s.lang.ext}")
        when {
            !PluginPack.isModuleName(to) -> throw Refused(BAD_NAME)
            to in s.parsed.modules -> throw Refused("${s.name} already has $to.${s.lang.ext}")
            PluginPack.moduleFile(to, s.lang) in files -> throw Refused(unnamed(s, to))
        }
        ScriptMeta.withModules(s.code, s.lang, s.parsed.modules.map { if (it == module) to else it }) to
                files - PluginPack.moduleFile(module, s.lang) + (PluginPack.moduleFile(to, s.lang) to text)
    }

    /** Deletes the module [module] of the plugin [id]: its file, and its name in the `@modules` line. With no name left, the line goes. */
    fun deleteModule(id: Long, module: String): ModuleEdit = editModules(id) { s, files ->
        if (module !in s.parsed.modules) throw Refused("${s.name} has no $module.${s.lang.ext}")
        ScriptMeta.withModules(s.code, s.lang, s.parsed.modules - module) to files - PluginPack.moduleFile(module, s.lang)
    }

    /**
     * Takes back one change to the modules. What was saved since stays: in the main file only its `@modules` line is put back.
     * Refused when that line or one of the files it touched changed again since: it would undo that too. A deleted module
     * comes back whatever changed since, but for another file of its name or no room: only its own name goes in the line.
     */
    fun undo(change: ModuleUndo): ModuleEdit = editModules(change.id) { s, files ->
        val (before, after) = change.before to change.after
        val touched = (before.files.keys + after.files.keys).filter { before.files[it] != after.files[it] }
        val names = s.parsed.modules
        val deleted = change.deleted?.first
        when {
            deleted != null && touched.any { it in files } -> throw Refused("${s.name} already has $deleted.${s.lang.ext}")
            deleted != null && deleted !in names && names.size >= PluginPack.MAX_MODULES -> throw Refused(TOO_MANY)
            touched.any { files[it] != after.files[it] } || deleted == null && names != ScriptMeta.modules(after.main) ->
                throw Refused("${s.name} changed since")
        }
        val main = when {
            s.code == after.main -> before.main
            deleted != null -> ScriptMeta.withModules(s.code, s.lang, PluginModules.putBack(names, deleted, change.names))
            else -> ScriptMeta.withModules(s.code, s.lang, change.names)
        }
        main to files - touched.toSet() + before.files.filterKeys { it in touched }
    }

    /** What is said of a file that was kept when its name was taken out of the line, and would be written over. */
    private fun unnamed(s: Script, module: String) = "${s.name} still has an older $module.${s.lang.ext}. Add $module to its @modules line to see it"

    /** Why a change to the modules isn't made: [message] is what is said. */
    private class Refused(override val message: String) : Exception(message)

    /** Makes one change to the modules of the plugin [id]: [change] gets and gives its modules and web files, and gives its main file. Both are written, or neither. */
    private fun editModules(id: Long, change: (Script, Map<String, String>) -> Pair<String, Map<String, String>>): ModuleEdit = PluginPack.holding {
        try {
            val s = byId(id) ?: return@holding ModuleEdit.Gone
            val files = PluginPack.editable(app, s.name)
            val (main, after) = change(s, files)
            tooLarge(s.name, main, s.lang, after)?.let { throw Refused(it) }
            saveCode(s, main, after)
            EditorSaves.tell(EditorSaves.Saved.Script(id))
            ModuleEdit.Done(ModuleUndo(id, ModuleUndo.Code(s.code, files), ModuleUndo.Code(main, after)))
        } catch (_: ScriptRepository.CodeChanged) {
            editModules(id, change)
        } catch (e: Exception) {
            ModuleEdit.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * What is said of [files], the modules and web files that [plugin] would have with the main file [code], when they are more or
     * larger than a plugin can have. Null when they fit. A file that was kept when its name was taken out of the line by hand
     * counts too. It is nobody's to delete unasked, so when they would fit without such files, the words name them.
     */
    private fun tooLarge(plugin: String, code: String, lang: ScriptLang, files: Map<String, String>): String? {
        val sizes = PluginPack.sizes(files)
        val (web, modules) = sizes.keys.partition(PluginPack::isWeb)
        return modulesTooLarge(plugin, code, lang, sizes - web.toSet()) ?: webTooLarge(plugin, code, sizes - modules.toSet())
    }

    /** [tooLarge], for the modules alone, by the bytes of each. */
    private fun modulesTooLarge(plugin: String, code: String, lang: ScriptLang, sizes: Map<String, Long>): String? {
        if (PluginPack.fits(sizes)) return null
        val large = sizes.entries.firstOrNull { it.value > PluginPack.MAX_MODULE }
        val named = PluginModules.named(code, lang)
        val kept = sizes.keys.filter { it !in named }.map { it.removePrefix(PluginPack.MODULES) }
        return when {
            large != null -> "${large.key.removePrefix(PluginPack.MODULES)} is over ${PluginPack.MAX_MODULE / 1024} KB"
            kept.isNotEmpty() && PluginPack.fits(sizes.filterKeys { it in named }) -> {
                val them = if (kept.size == 1) "it" else "them"
                "$plugin still has ${kept.joinToString(" and ")}, which ${if (kept.size == 1) "takes" else "take"} up the room. To delete $them, add ${kept.joinToString(" and ") { it.substringBeforeLast('.') }} to its @modules line"
            }
            sizes.size > PluginPack.MAX_MODULES -> TOO_MANY
            else -> "The modules are over ${PluginPack.MAX_MODULE_BYTES / 1024} KB together"
        }
    }

    /**
     * [tooLarge], for the web files alone. The editor doesn't delete one, so its words say how to empty it. A plugin can have
     * many: of those that no line names, only a few are named.
     */
    private fun webTooLarge(plugin: String, code: String, sizes: Map<String, Long>): String? {
        if (PluginPack.fits(sizes)) return null
        val large = sizes.entries.firstOrNull { it.value > PluginPack.MAX_WEB_FILE }
        val named = ScriptMeta.web(code).toSet()
        val kept = sizes.keys - named
        return when {
            large != null -> "${large.key} is over ${size(PluginPack.MAX_WEB_FILE)}"
            kept.isNotEmpty() && PluginPack.fits(sizes - kept) -> {
                val (take, them) = if (kept.size == 1) "takes" to "it" else "take" to "them"
                val names = if (kept.size > 3) kept.take(3).joinToString() + " and ${kept.size - 3} more" else kept.joinToString(" and ")
                "$plugin still has $names, which $take up the room. To empty $them, add $names to its @web line"
            }
            else -> "The web files are over ${size(PluginPack.MAX_WEB_BYTES)} together"
        }
    }

    /** `64 KB`, `1 MB`. */
    private fun size(bytes: Long) = if (bytes < 1024 * 1024) "${bytes / 1024} KB" else "${bytes / (1024 * 1024)} MB"

    /** What script [name] logged from [since] on, oldest first: a run's output, for the editor. */
    fun runLines(name: String, since: Long): List<LogEntry> =
        logs.recent(limit = 200).filter { it.source == name && it.ts >= since }

    /**
     * Writes [code] over [before]'s, and applies its `@every` and `@at` lines to the script's timers:
     * - A new or changed line sets the timers.
     * - A removed line undoes what it had set. A timer set in the sheet stays.
     * - The timers are synced in every case, because whether the script waits for a network depends on the code.
     *
     * [others]: all its modules and web files, when one changes with it ([ScriptRepository.saveCode]: all of it is written, or
     * nothing). Null leaves them alone.
     *
     * Throws [ScriptRepository.CodeChanged], with nothing written, when the stored code isn't [before]'s any more.
     *
     * Returns what changed, such as "runs every 1h", or null.
     */
    private fun saveCode(before: Script, code: String, others: Map<String, String>? = null): String? {
        val files = others?.let { PluginPack.all(app, before.name, web = false).filterKeys(PluginPack::isShader) + it }
        scripts.saveCode(before.id, code, byUser = true, files = files, base = before.code)
        val notes = ArrayList<String>()
        val minutes = ScriptMeta.intervalAfter(before.code, code, before.intervalMin)
        if (minutes != before.intervalMin) {
            scripts.setInterval(before.id, minutes)
            notes += if (minutes == 0) "timer off" else "runs every ${CommandParsing.formatInterval(minutes)}"
        }
        val times = ScriptMeta.timesAfter(before.code, code, before.atTimes)
        if (times != before.atTimes) {
            scripts.setAtTimes(before.id, times)
            notes += if (times.isEmpty()) "no daily times" else "daily at ${times.joinToString(", ")}"
        }
        val after = scripts.byId(before.id)
        after?.let { ScriptScheduler.sync(app, it) }
        if (notes.isNotEmpty() && !before.enabled) notes += "once it's on"
        // Saving allows what the code newly declares (pasted code too). When that gives it the
        // internet together with private data it didn't have, the message says what it can now do.
        val pair = after?.let { ScriptAccess.privateWithInternet(it.grants) }.orEmpty()
        val had = ScriptAccess.privateWithInternet(before.grants)
        if (pair.any { it !in had }) {
            notes += "it " + ScriptAccess.canRead(pair)
        }
        return notes.joinToString(PARTS).ifEmpty { null }
    }

    companion object {
        /** Between the parts of what a save changed ([saveCode]): the editor's message line shows them on one line. */
        private const val PARTS = " · "

        private const val BAD_NAME = "A module's name has small letters, digits and -, at most 40"
        private const val TOO_MANY = "A plugin can have ${PluginPack.MAX_MODULES} modules"

        /**
         * What the log says when the editor closed with changes it saved: "Saved clock.lua", then each
         * thing that changed on a line of its own ("Runs every 1h", "Daily at 08:00").
         */
        fun savedLine(script: Script, changed: String?): String =
            (listOf("Saved ${script.name}.${script.lang.ext}") +
                    changed?.split(PARTS).orEmpty().map { it.replaceFirstChar(Char::uppercase) })
                .joinToString("\n")
    }
}

/**
 * A shader open in the editor: its [name], its [code] as it was read, and the text that the editor's last save
 * didn't write ([unsaved]), or null for none.
 */
data class ShaderEdit(val name: String, val code: String, val unsaved: SaveRequest? = null)

/**
 * What the shader editor does with a shader: read it and save it. Its window
 * ([ShaderEditorViewModel]) calls these; they read and write files, so each call is off the main thread.
 */
class ShaderEdits(context: Context) {
    private val app = context.applicationContext
    private val folder by lazy { ScriptFolder(app) }

    /**
     * Shader [name] to edit. Null when there is no such shader, or it can't be read.
     */
    fun open(name: String): ShaderEdit? = Shaders.source(app, name)?.let { code ->
        ShaderEdit(name, code, UnsavedTexts.ofShader(app, name).read()?.main?.takeIf { it.text != code })
    }

    /** Shader [name]'s code as it is now. Null when there is none. */
    fun stored(name: String): String? = Shaders.source(app, name)

    /**
     * Saves the text as the user's shader [name] ([Shaders.save]), so home, the live wallpaper and the
     * Shaders screen read it again, and checks it as `shader check` does. When the script folder has a
     * file of it, that file gets the same code ([ShaderCommands.saveInFolder]); when it can't, the first
     * of the check's warnings says so.
     *
     * Unless [SaveRequest.overwrite] is set, nothing is written when the shader changed since the editor
     * read it ([CodeSave.Changed]), or was removed ([CodeSave.Gone]): saving would make it again.
     *
     * A text that wasn't written is kept for the next time the editor opens ([ShaderEdit.unsaved]), but for a shader that
     * was removed.
     */
    fun save(name: String, request: SaveRequest): CodeSave {
        val result = compareAndSave(name, request)
        val left = request.takeIf { result is CodeSave.Changed || result is CodeSave.Failed }
        runCatching { UnsavedTexts.ofShader(app, name).keep(FilesToSave(left)) }
        // Removed meanwhile, perhaps before the text was kept: it goes with the shader.
        if (!Shaders.exists(name)) forget(name)
        return result
    }

    /** The text that an earlier save of shader [name] left isn't to come back: it was discarded. */
    fun forget(name: String) {
        EditorTexts.unsavedShader(app, name).delete()
    }

    private fun compareAndSave(name: String, request: SaveRequest): CodeSave {
        if (!request.overwrite) {
            val stored = Shaders.source(app, name) ?: return CodeSave.Gone
            if (stored != request.base && stored != request.text) return CodeSave.Changed(stored)
        }
        return try {
            Shaders.save(app, name, request.text)
            EditorSaves.tell(EditorSaves.Saved.Shader(name))
            val inFolder = ShaderCommands.saveInFolder(folder, name, request.text)
            val check = Shaders.check(app, name)
            CodeSave.Done(
                check = if (check == null || inFolder == null) check
                else with(check) { Shaders.Check(problem, sets, unset, animated, params, pace, listOf(inFolder) + warnings, line, image) },
            )
        } catch (e: Exception) {
            CodeSave.Failed(e.message ?: e.javaClass.simpleName)
        }
    }
}
