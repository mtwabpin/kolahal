// LAST_UPDATED: [2026-12-23 Wed 19:18]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.ShaderCatalog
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

/** What saving an editor's text came to ([ScriptEdits.save], [ShaderEdits.save]). */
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
 * Saves made in an editor's window, for home: the script editor and the shader editor are windows of
 * their own, with view models of their own, so home's view model doesn't see their saves happen. One
 * for the process, as the stores are.
 * - A script saved: home reads its scripts again (the list, the commands, the header and widgets).
 *   Its timers and access are set by the save itself ([ScriptEdits.save]).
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
class ScriptEdits(context: Context) {
    private val app = context.applicationContext
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)

    /** Script [id] as it is stored now, or null when it was deleted. */
    fun read(id: Long): Script? = scripts.byId(id)

    /**
     * Saves the editor's text as script [id]'s code ([saveCode]), unless the stored code changed since
     * the editor read it and [SaveRequest.overwrite] isn't set: then nothing is written and the answer
     * is [CodeSave.Changed]. Home hears of the save ([EditorSaves]).
     */
    fun save(id: Long, request: SaveRequest): CodeSave {
        val before = scripts.byId(id) ?: return CodeSave.Gone
        if (!request.overwrite && before.code != request.base && before.code != request.text) {
            return CodeSave.Changed(before.code)
        }
        return try {
            CodeSave.Done(saveCode(before, request.text)).also { EditorSaves.tell(EditorSaves.Saved.Script(id)) }
        } catch (e: Exception) {
            CodeSave.Failed(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Saves the text ([save]) and runs the script, with [args] and as [event] when given (the editor's
     * "Run with"). The log says "Running x…", as for `script run`. It runs only when it was saved.
     */
    fun run(id: Long, request: SaveRequest, args: List<String>, event: Map<String, Any?>?): CodeSave {
        val saved = save(id, request)
        if (saved !is CodeSave.Done) return saved
        val script = scripts.byId(id) ?: return CodeSave.Gone
        runNowWithText(app, script, args, event)
        logs.add(LogKind.INFO, runningText(script.name), ctx = LogContext.of(LogContext.SCRIPT to script.name))
        return saved
    }

    /** What script [name] logged from [since] on, oldest first: a run's output, for the editor. */
    fun runLines(name: String, since: Long): List<LogEntry> =
        logs.recent(limit = 200).filter { it.source == name && it.ts >= since }

    /**
     * Writes [code] over [before]'s, and applies its `@every` and `@at` lines to the script's timers:
     * - A new or changed line sets the timers.
     * - A removed line undoes what it had set. A timer set in the sheet stays.
     * - The timers are synced in every case, because whether the script waits for a network depends on the code.
     *
     * Returns what changed, such as "runs every 1h", or null.
     */
    private fun saveCode(before: Script, code: String): String? {
        scripts.saveCode(before.id, code, byUser = true)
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
 * A shader open in the editor: its [name] and its [code] as it was read. [bundled]: it comes with
 * Kolahal and the user has no file of it yet ([ShaderCatalog.Edit.COPY]); the first save makes one.
 */
data class ShaderEdit(val name: String, val code: String, val bundled: Boolean)

/**
 * What the shader editor does with a shader: read it and save it. Its window
 * ([ShaderEditorViewModel]) calls these; they read and write files, so each call is off the main thread.
 */
class ShaderEdits(context: Context) {
    private val app = context.applicationContext
    private val folder by lazy { ScriptFolder(app) }

    /**
     * Shader [name] to edit: the user's file, or the code of the one that comes with Kolahal
     * ([ShaderCatalog.edit]). Null when there is no such shader, or it can't be read.
     */
    fun open(name: String): ShaderEdit? {
        val how = ShaderCatalog.edit(name, Shaders.userNames) ?: return null
        val code = Shaders.source(app, name) ?: return null
        return ShaderEdit(name, code, bundled = how == ShaderCatalog.Edit.COPY)
    }

    /** Shader [name]'s code as it is now: the user's file, or Kolahal's. Null when there is none. */
    fun stored(name: String): String? = Shaders.source(app, name)

    /**
     * Saves the text as the user's shader [name] ([Shaders.save]), so home, the live wallpaper and the
     * Shaders screen read it again, and checks it as `shader check` does. When the script folder has a
     * file of it, that file gets the same code ([ShaderCommands.saveInFolder]); when it can't, the first
     * of the check's warnings says so.
     *
     * Unless [SaveRequest.overwrite] is set, nothing is written when the shader changed since the editor
     * read it ([CodeSave.Changed]), or was removed ([CodeSave.Gone]): saving would make it again.
     */
    fun save(name: String, request: SaveRequest): CodeSave {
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
