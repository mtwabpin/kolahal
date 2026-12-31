// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import androidx.core.database.sqlite.transaction
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.KeptInternet
import com.mtwabpin.kolahal.script.PlannedRun
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.PluginSetups
import com.mtwabpin.kolahal.script.PluginWallpaper
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.script.ShareTargets
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.widgets.PlacedIds
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.IOException

enum class ScriptLang(val ext: String) {
    LUA("lua"),
    JS("js");

    companion object {
        fun of(value: String): ScriptLang? = when (value.lowercase().removePrefix(".")) {
            "lua" -> LUA
            "js", "javascript" -> JS
            else -> null
        }
    }
}

data class Script(
    val id: Long,
    val name: String,
    val lang: ScriptLang,
    val code: String,
    /** 0 means manual only. WorkManager enforces a 15-minute minimum for periodic runs. */
    val intervalMin: Int,
    val enabled: Boolean,
    val notify: Boolean,
    val lastRun: Long?,
    val lastStatus: String?,
    /** Daily run times as "HH:mm", in addition to (or instead of) the interval. */
    val atTimes: List<String> = emptyList(),
    /** The user's access switches: item to on or off ([ScriptAccess]). A missing item is undecided. */
    val access: Map<String, Boolean> = emptyMap(),
    /** When its code or name last changed. Null for a script not changed since Kolahal 0.5.1. */
    val changedAt: Long? = null,
    /**
     * The service lines you read About this service for ([ServiceNotice]), as their fingerprint
     * ([ScriptMeta.Service.fingerprint]). Null when you never did. While it differs from the code's,
     * turning the script on shows the notice first ([ServiceNotice.due]).
     */
    val serviceSeen: String? = null,
    /** It has no `@uses internet` line and may have the internet all the same, as it did before the line was needed ([KeptInternet]). */
    val keepsInternet: Boolean = false,
    /**
     * The modules its `@modules` line names, text by name, for `require` ([PluginPack.modules]). One whose file is missing
     * isn't in it. Empty for a plugin without the line.
     */
    val modules: Map<String, String> = emptyMap(),
    /** The SHA-256 of each web file its `@web` line names, by name ([PluginPack.webSums]): to compare it by. */
    val webSums: Map<String, String> = emptyMap(),
    /** The texts of these web files, by name, for the editor. Empty but in what [ScriptRepository.withWeb] returns: together they may be several MB. */
    val web: Map<String, String> = emptyMap(),
) {
    /** Its files beside the main one that the editor opens: its modules by `forecast`, then its web files by `lesson.html` ([PluginPack.editorFile]), if they were read ([web]). */
    val others: Map<String, String> get() = if (web.isEmpty()) modules else modules + web

    /** What its code does and its header says, read from its main file and its modules ([ScriptMeta.Parsed]). */
    val parsed: ScriptMeta.Parsed get() = ScriptMeta.parse(code, modules)

    /** All its code as one text, to compare by or to keep something by: its main file, and its modules and the SHA-256 of its web files after it if it has any. */
    val allCode: String
        get() = (modules + webSums).let { files -> if (files.isEmpty()) code else code + files.entries.joinToString("") { (name, text) -> "\u0000$name\u0000$text" } }

    /** What `require` can give a run of it: each name of its `@modules` line, with its text, or null when its file is missing. */
    val required: Map<String, String?> get() = ScriptMeta.parse(code).modules.associateWith { modules[it] }

    val grants: ScriptAccess.Grants get() = ScriptAccess.grants(code, access, keepsInternet)

    /** Its widget is on: Add widget offers it, and its cards show ([PluginParts]). */
    val widgetOn: Boolean get() = PluginParts.widgetOn(access)

    /** Its page is on: `gui <name>` opens it, and `page.show` may ([PluginParts]). */
    val pageOn: Boolean get() = PluginParts.pageOn(access)
}

class ScriptRepository private constructor(private val context: Context) {
    private val db get() = Db.get(context)

    fun all(): List<Script> = query(null, null)

    fun byName(name: String): Script? = query("name = ?", arrayOf(name)).firstOrNull()

    fun byId(id: Long): Script? = query("id = ?", arrayOf(id.toString())).firstOrNull()

    /** Only the id of the script [name], or null when there is none: a check a web card's page makes at each call ([com.mtwabpin.kolahal.web.WebData]). */
    fun idOf(name: String): Long? = db.readableDatabase.rawQuery("SELECT id FROM scripts WHERE name = ?", arrayOf(name)).use { c ->
        if (c.moveToFirst()) c.getLong(0) else null
    }

    /** Whether the script [id] is there and on. */
    fun isOn(id: Long): Boolean = db.readableDatabase.rawQuery("SELECT enabled FROM scripts WHERE id = ?", arrayOf(id.toString())).use { c ->
        c.moveToFirst() && c.getInt(0) != 0
    }

    /** [s] with the texts of its web files ([Script.web]). Those of [had], as it was read before, are taken when they are the same. */
    fun withWeb(s: Script, had: Script? = null): Script = when {
        s.webSums.isEmpty() -> s
        had != null && had.webSums == s.webSums && had.web.keys == s.webSums.keys -> s.copy(web = had.web)
        else -> s.copy(web = PluginPack.webFiles(context, s.name, s.code))
    }

    /** Only the access of script [id] ([Script.access]), or null when it is gone: a check a run makes at each call, with no code to read. */
    fun accessOf(id: Long): Map<String, Boolean>? =
        db.readableDatabase.rawQuery(
            "SELECT access FROM scripts WHERE id = ?",
            arrayOf(id.toString())
        ).use { c ->
            if (c.moveToFirst()) ScriptAccess.parse(c.getString(0)) else null
        }

    /**
     * The script [id] for a run: its code and its modules of one version. An update changes the two one after the other
     * ([PluginPack.replace]), and a run may read in between, from another process: it reads again then, for half a second at most.
     */
    fun forRun(id: Long): Script? {
        var s = byId(id) ?: return null
        if (s.required.isEmpty()) return s
        repeat(10) {
            // Asked before the code is read and after its modules are: the same version means that nothing changed in between.
            val version = PluginPack.stored(context, s.name)
            val now = byId(id) ?: return null
            if (now.name == s.name && PluginPack.stored(context, now.name) == version && now.required.values.none { it == null }) return now
            s = now
            Thread.sleep(50)
        }
        return s
    }

    /** Whether [script] has to be set up before anything of it runs ([PluginSetups.blocked]). */
    internal fun notSetUp(script: Script): Boolean = PluginSetups.blocked(context, script)

    /** When script [id]'s code last changed ([Script.changedAt]): 0 for never, or when it is gone. No code is read. */
    fun changedAtOf(id: Long): Long =
        db.readableDatabase.rawQuery("SELECT changed_at FROM scripts WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getLong(0) else 0
        }

    /**
     * Creates a new script.
     * - A script created switched on (one of yours) may use what it declares.
     * - Code from a file, a folder or a backup comes with [enabled] false, and asks when switched on.
     * - [serviceSeen]: the fingerprint of the service lines you just read About this service for, if you did.
     * - [keepsInternet]: it comes from a backup and had the internet before the line was needed ([KeptInternet.fromBackup]).
     * - [files]: the files it brings ([PluginPack]), which are put in place together with it.
     */
    fun create(
        name: String,
        lang: ScriptLang,
        code: String,
        enabled: Boolean = true,
        serviceSeen: String? = null,
        keepsInternet: Boolean = false,
        files: Map<String, String>? = null,
    ): Script {
        checkSize(code)
        // Nothing from an earlier script with this name carries over: no status line a run left behind, no widget content, no values.
        StatusLines.clear(context, name)
        ShaderValues.forget(context, name)
        WidgetStates.forgetScript(context, name)
        db.writableDatabase.delete("kv", "scope = ?", arrayOf(SecretStore.scope(name)))
        val row = ContentValues().apply {
            put("name", name)
            put("lang", lang.ext)
            put("code", code)
            put("enabled", if (enabled) 1 else 0)
            val placed = placedAccess(name, code)
            if (enabled || placed.isNotEmpty()) put(
                "access",
                ScriptAccess.encode(
                    (if (enabled) ScriptAccess.allowUndecided(
                        code,
                        emptyMap()
                    ) else emptyMap()) + placed
                )
            )
            put("changed_at", System.currentTimeMillis())
            serviceSeen?.let { put("service_seen", it) }
            put(KeptInternet.COLUMN, if (keepsInternet && KeptInternet.mayKeep(code)) 1 else 0)
        }
        if (byName(name) == null) PluginPack.free(context, name)
        placing(name, files) { version ->
            db.writableDatabase.transaction {
                insertOrThrow("scripts", null, row)
                PluginPack.note(context, name, version)
            }
        }
        changed()
        return byName(name)!!
    }

    /**
     * Runs [write], which stores the code of the plugin [name], together with [files], all it has then ([PluginPack.replace]).
     * Null leaves its files alone. [write] is that one step of the database and nothing else, the version of the files with it
     * ([PluginPack.note]): when it throws, nothing is stored and the old files are back. What follows from the change comes
     * after, so that its failure can't do that.
     */
    private fun <T> placing(name: String, files: Map<String, String>?, write: (version: String) -> T): T =
        if (files == null) write("") else PluginPack.replace(context, name, files, write)

    /** Whether [files] ([placing]) give [s] other modules with the main file [code] than it has. */
    private fun otherModules(s: Script, code: String, files: Map<String, String>?): Boolean =
        files != null && PluginModules.texts(files, s.lang).filterKeys { it in ScriptMeta.modules(code) } != s.modules

    /**
     * Whether any widget is already placed under [name], for a script whose [code] has a `@widget`
     * line: one a backup restored before its script, or one a deleted script left on the page. It is
     * this script's widget, so its `widget` access is on: the placed list decides it. The list
     * belongs to the main process.
     *
     * The access says only that the script has a widget on the page. Which of its widgets are
     * there is in the name's `widget.placed` row, which the list wrote when they were placed
     * ([setWidgetPlaced]). So a script that takes a name whose only widget is `#2` fills that one.
     */
    private fun widgetPlaced(name: String, code: String): Boolean =
        ScriptMeta.widget(code) != null && runCatching {
            widgetsPage?.placedOf(name)?.isNotEmpty()
        }.getOrNull() == true

    /**
     * The widgets page's list of placed widgets. It belongs to the main process: null in the
     * `:script` process, which can't follow it. This is the only way from here to [WidgetHost], for
     * two things: whether a name's widget is placed ([widgetPlaced]), and a rename ([rename]).
     * The access itself is written from there, never asked for from here ([setWidgetPlaced]).
     */
    private val widgetsPage: WidgetHost?
        get() = if (Singleton.inScriptProcess) null else WidgetHost.get(
            context
        )

    /**
     * The `widget` access that [code] gets under [name]: on when its widget is placed ([widgetPlaced]),
     * nothing otherwise. A new script starts with it, and so does code that gains its `@widget` line.
     */
    private fun placedAccess(name: String, code: String): Map<String, Boolean> =
        if (widgetPlaced(name, code)) mapOf(ScriptAccess.WIDGET to true) else emptyMap()

    /**
     * Saves new code for a script.
     * - [byUser] (typed in the editor): for a switched-on script, what the code newly declares with
     *   `@uses` is allowed, because you wrote it, but for its files, which need a folder first
     *   ([ScriptAccess.needsFolder]). What an update left for you to decide stays undecided.
     * - Code from elsewhere (a shared plugin's update): what it newly declares stays off,
     *   `@on` events included, and a line offers to allow it. Its widgets' content is marked
     *   outdated ([WidgetStates.markOutdated]), so the page runs the new code when it next shows them.
     * - What was allowed and the code no longer declares is forgotten. If a later version declares it
     *   again, it is new again: allowed for your own code, asked for code from elsewhere. What
     *   you switched off stays off.
     * - A pin at the top ([ScriptAccess.HEADER]) stays, even while the code doesn't call `status()`:
     *   it is your choice of where its line shows, not something the code may do.
     * - Its place on the widgets page ([ScriptAccess.WIDGET]) stays in the same way: the placed list decides it.
     *   Code that gains a `@widget` line while a widget of its name waits on the page has it on at once.
     * - Changed code has the internet only with its `@uses` line, also when the code before had it without ([KeptInternet]).
     * - Code that no longer declares `files` gives its folder up ([PluginFolders]).
     * - Its service lines (`@connects`, `@service`, `@terms`, `@content`): yours count as read. Code from
     *   elsewhere that changes them, in a switched-on script you haven't read them for, switches it off,
     *   and a line offers to read About this service and turn it on ([ServiceNotice.due]). Code that
     *   gains its first `@connects` stays on: it reached any address before, and the line only narrows
     *   that. Its notice shows when it is next turned on. Code from elsewhere that drops the line, and
     *   still declares the internet, may reach any website: a switched-on script is switched off, and a line
     *   offers to turn it on ([ScriptAccess.askToTurnOnWithoutConnects]).
     * - [files]: all its files from now on, put in place together with the code ([placing]). Null leaves them alone. With
     *   other modules the code is changed even when its main file is the same.
     * - [base]: the code this one was made from. When the stored one is another by now, or the script is gone, nothing is
     *   written and it throws [CodeChanged].
     */
    fun saveCode(id: Long, code: String, byUser: Boolean = false, files: Map<String, String>? = null, base: String? = null) {
        checkSize(code)
        val was = byId(id) ?: return
        val modulesChanged = otherModules(was, code, files)
        // The placed list is the main process's own, so it is read before the database's step, not inside it.
        val placed = placedAccess(was.name, code)
        var asks = emptyList<String>()
        var serviceOff = false
        var connectsGone = false
        val s = change(id, files) { found ->
            if (base != null && found.code != base) throw CodeChanged()
            val change = ScriptAccess.saved(found, code, byUser)
            put("code", code)
            put("access", ScriptAccess.encode(change.access + placed))
            put("changed_at", System.currentTimeMillis())
            put(KeptInternet.COLUMN, if (change.keepsInternet) 1 else 0)
            // You gave it a screen of its own: its timers go. (An update's go later, as you may undo it: [dropScreenTimers].)
            if (byUser && ScriptMeta.isScreen(code)) {
                put("interval_min", 0)
                putNull("at_times")
            }
            asks = change.asks
            val service = ScriptMeta.parse(code).service.fingerprint
            // The lines before the change: null for code without `@connects`, which reached any address.
            val before = ScriptMeta.parse(found.code).service.fingerprint
            if (byUser) {
                service?.let { put("service_seen", it) }
            } else if (found.enabled && before != null && service != before && ServiceNotice.due(code, found.serviceSeen)) {
                put("enabled", 0)
                serviceOff = true
            } else if (found.enabled && before != null && service == null && ScriptAccess.INTERNET in ScriptMeta.uses(code)) {
                // Code that drops its `@connects` may reach any website: a wider change than a new host.
                put("enabled", 0)
                connectsGone = true
            }
        } ?: if (base == null) return else throw CodeChanged()
        if (serviceOff || connectsGone) {
            StatusLines.clear(context, s.name)
            ShaderValues.forget(context, s.name)
            WidgetStates.forgetScript(context, s.name)
            if (connectsGone) ScriptAccess.askToTurnOnWithoutConnects(context, s.name)
            else ScriptAccess.askToReadService(context, s.name)
        }
        // Code that no longer sets a status line leaves none behind on its card, in `status` or pinned.
        val now = ScriptMeta.parse(code, PluginPack.modules(context, s.name, code, s.lang))
        if ((modulesChanged || s.parsed.setsStatus) && !now.setsStatus) StatusLines.clear(
            context,
            s.name
        )
        // The same for the values it gives shaders: those it no longer names go.
        ShaderValues.forget(context, s.name, keep = ScriptMeta.gives(code).toSet())
        // The same for its widgets: code without its `@widget` line leaves no content behind, on any of them.
        if (ScriptMeta.widget(s.code) != null && ScriptMeta.widget(code) == null) WidgetStates.forgetScript(
            context,
            s.name
        )
        // An update's widgets keep what the old code showed until the page runs the new code: the
        // next time it shows them, as for content that is old.
        if (!byUser && (WidgetStates.outdatedBy(s.code, code) || modulesChanged && ScriptMeta.widget(code) != null))
            WidgetStates.markOutdated(context, s.name)
        forgetRemovedSecrets(s.name, code)
        forgetFolderUnlessUsed(id, code)
        if (!byUser && s.enabled) ScriptAccess.askToAllow(context, s.name, asks, "now requests")
    }

    /**
     * Reads the script [id] and writes what [block] puts for it, in one transaction: no other write
     * to the database comes between the read and the write, from this process or the `:script` one.
     * - Every write that makes the access from the stored one goes through here. So a change made
     *   beside it (a switch set by hand, a widget placed or removed) is never written over with
     *   what was read before it.
     * - [block] gets the script as stored now, and only decides what to write. It writes nothing
     *   itself and tells nobody: what follows from the change comes after this returns.
     * Returns the script as it was read, or null when there is no such script.
     */
    private fun change(id: Long, block: ContentValues.(Script) -> Unit): Script? {
        var wrote = false
        val read = db.writableDatabase.transaction { write(id, block).also { wrote = it?.second == true }?.first }
        if (wrote) changed()
        return read
    }

    /** [change], in which [block] puts new code, together with the script's [files] ([placing]). */
    private fun change(id: Long, files: Map<String, String>?, block: ContentValues.(Script) -> Unit): Script? {
        if (files == null) return change(id, block)
        val name = byId(id)?.name ?: return null
        val read = try {
            placing(name, files) { version ->
                db.writableDatabase.transaction {
                    PluginPack.note(context, name, version)
                    // Gone, or called something else since: its files go back to what they were.
                    write(id, block)?.first?.takeIf { it.name == name } ?: throw Gone()
                }
            }
        } catch (_: Gone) {
            return null
        }
        changed()
        return read
    }

    /** The script [id] as it was, and whether [block] wrote anything: the inside of [change]'s transaction. */
    private fun SQLiteDatabase.write(id: Long, block: ContentValues.(Script) -> Unit): Pair<Script, Boolean>? {
        val s = byId(id) ?: return null
        val values = ContentValues().apply { block(s) }
        if (values.size() > 0) update("scripts", values, "id = ?", arrayOf(id.toString()))
        return s to (values.size() > 0)
    }

    private class Gone : Exception()

    /** The code changed since it was read ([saveCode]). */
    class CodeChanged : Exception()

    /** Forgets the values of `@secret` lines that the code no longer has, instead of keeping them unseen. */
    private fun forgetRemovedSecrets(script: String, code: String) {
        SecretStore(context).forgetUndeclared(script, ScriptMeta.secrets(code).map { it.name })
    }

    /** Gives up the folder of the plugin [id] when its [code] doesn't declare `files`: nothing could use it. */
    private fun forgetFolderUnlessUsed(id: Long, code: String) {
        if (PluginFolders.USES !in ScriptMeta.uses(code)) PluginFolders.clear(context, id)
    }

    /**
     * Code from a file, a folder or a backup replaces an existing script's code.
     * - The script is switched off.
     * - What it was allowed goes back to undecided, so switching it on asks again. What you switched
     *   off stays off. Its place on the widgets page ([ScriptAccess.WIDGET]) stays: the placed list decides it.
     *   New code with a `@widget` line has it on when a widget of its name waits on the page.
     * - It has the internet only with its `@uses` line, unless the code is the same as before, or [keepsInternet]: it
     *   comes from a backup and had the internet before the line was needed ([KeptInternet.fromBackup]).
     * - Its secret values ([com.mtwabpin.kolahal.script.SecretStore]) stay for the sites they were set
     *   for, except for `@secret` lines it no longer has.
     * - Its folder ([PluginFolders]) stays while it declares `files`, for when you allow that again.
     * - [files]: as for [saveCode].
     */
    fun replaceCode(id: Long, code: String, keepsInternet: Boolean = false, files: Map<String, String>? = null) {
        checkSize(code)
        val was = byId(id) ?: return
        val placed = placedAccess(was.name, code)
        val s = change(id, files) { now ->
            val change = ScriptAccess.replaced(now, code, keepsInternet)
            put("code", code)
            put("enabled", 0)
            put("access", ScriptAccess.encode(change.access + placed))
            put("changed_at", System.currentTimeMillis())
            put(KeptInternet.COLUMN, if (change.keepsInternet) 1 else 0)
        } ?: return
        // Its timers follow a changed `@every` or `@at` line, as after an edit. A timer set in its sheet stays.
        setInterval(id, ScriptMeta.intervalAfter(s.code, code, s.intervalMin))
        setAtTimes(id, ScriptMeta.timesAfter(s.code, code, s.atTimes))
        forgetRemovedSecrets(s.name, code)
        forgetFolderUnlessUsed(id, code)
        StatusLines.clear(context, s.name)
        ShaderValues.forget(context, s.name)
        // What its widgets showed came from the old code. They stay placed, and say the script is off.
        WidgetStates.forgetScript(context, s.name)
    }

    /** A script's last run as stored: when it ended, and its result ([recordRun]). */
    data class Run(val at: Long?, val status: String?)

    /**
     * What tells home that the script list changed ([fingerprint]), in two parts:
     * - [scripts]: writes from this process ([version]), and the scripts there are and which are on;
     * - [runs]: each script's last run, by id. The script process records runs ([recordRun]) and
     *   nothing else, so when only these moved, the list needs only them again ([withRuns]).
     */
    data class Fingerprint(val scripts: String, val runs: Map<Long, Run>)

    /**
     * Changes whenever the script list would change: writes from this process ([version]) and runs
     * that the script process records. It is cheap because it reads no code. Home uses it to skip
     * reading every script again.
     */
    fun fingerprint(): Fingerprint = db.readableDatabase.rawQuery(
        "SELECT id, enabled, last_run, last_status FROM scripts",
        null,
    ).use { c ->
        val runs = HashMap<Long, Run>()
        var on = 0
        var maxId = 0L
        while (c.moveToNext()) {
            val id = c.getLong(0)
            if (c.getInt(1) != 0) on++
            maxId = maxOf(maxId, id)
            runs[id] = Run(if (c.isNull(2)) null else c.getLong(2), c.getString(3))
        }
        Fingerprint("${version.get()}:${runs.size}:$on:$maxId", runs)
    }

    /**
     * Puts back the code, access, switch, timers and change time that [before] had. Undo after an update or
     * a reset uses it, so the copy is exactly as it was: on again when the update switched it off
     * ([saveCode]), with the timers it had ([followSuggested]). Its options were never changed. Its place on the widgets page stays
     * as it is now: the placed list decides it, and the widget may have been placed or removed since
     * [before] was read. Its files stay allowed only if it still has its folder ([PluginFolders]). [files]: those it brought,
     * as they were ([placing]).
     */
    fun putBack(before: Script, files: Map<String, String>? = null) {
        val access = if (PluginFolders.of(context, before.id) != null) before.access
        else before.access.filterNot { (item, on) -> on && item == PluginFolders.USES }
        change(before.id, files) { now ->
            put("code", before.code)
            put("enabled", if (before.enabled) 1 else 0)
            put("interval_min", before.intervalMin)
            if (before.atTimes.isEmpty()) putNull("at_times") else put("at_times", before.atTimes.joinToString(","))
            put(
                "access",
                ScriptAccess.encode(ScriptAccess.keepingWidget(access, now.access))
            )
            if (before.changedAt == null) putNull("changed_at") else put(
                "changed_at",
                before.changedAt
            )
            put(KeptInternet.COLUMN, if (before.keepsInternet) 1 else 0)
        }
    }

    /**
     * Remembers that you read About this service for the service lines whose fingerprint is
     * [fingerprint] ([Script.serviceSeen]).
     */
    fun setServiceSeen(id: Long, fingerprint: String) = update(id) { put("service_seen", fingerprint) }

    /** Sets a script's timer. One with a screen of its own has none. */
    fun setInterval(id: Long, minutes: Int) {
        val every = if (minutes > 0 && isScreen(id)) 0 else minutes
        update(id) { put("interval_min", every) }
    }

    /**
     * Switches a script on or off. [grant] is the user's approval for what the script declares that
     * nobody decided yet (the Scripts screen's dialog, `script on`, an install the user started).
     * Without it, those items stay off, and the caller offers a line to allow them ([ScriptAccess.askForNew]).
     */
    fun setEnabled(id: Long, enabled: Boolean, grant: Boolean = false) {
        val s = change(id) { now ->
            put("enabled", if (enabled) 1 else 0)
            if (enabled && grant) put(
                "access",
                ScriptAccess.encode(ScriptAccess.allowUndecided(now.code, now.access, now.keepsInternet))
            )
        } ?: return
        // Clear its status line either way. If switched off, the line would come back stale. If switched on,
        // a line left by a run while it was off would show.
        if (enabled != s.enabled) {
            StatusLines.clear(context, s.name)
            ShaderValues.forget(context, s.name)
            // Its widgets' content goes for the same reasons. The widgets stay placed.
            WidgetStates.forgetScript(context, s.name)
        }
    }

    /**
     * Applies the timers and notifications that [code] suggests (`@every`, `@at`, `@notify`), for a script just added.
     * With [notifications] false, `@notify` is left out and the script's notifications stay off.
     */
    fun applySuggested(id: Long, code: String, notifications: Boolean = true) {
        ScriptMeta.every(code)
            ?.let { setInterval(id, it.coerceAtLeast(ScriptScheduler.MIN_INTERVAL_MIN)) }
        ScriptMeta.at(code).takeIf { it.isNotEmpty() }?.let { setAtTimes(id, it) }
        if (notifications && ScriptMeta.notifies(code)) setNotify(id, true)
    }

    /**
     * After an update of the shared copy [id] from the version [from] to [to]: the timers that nobody changed follow what the new
     * version suggests, and the others stay ([ScriptMeta.intervalUpdated]).
     */
    fun followSuggested(id: Long, from: String, to: String) {
        val s = byId(id) ?: return
        ScriptMeta.intervalUpdated(from, to, s.intervalMin).let { if (it != s.intervalMin) setInterval(id, it) }
        ScriptMeta.timesUpdated(from, to, s.atTimes).let { if (it != s.atTimes) setAtTimes(id, it) }
    }

    /**
     * Switches one access item. See [ScriptAccess].
     * - The item is changed in the access as stored at that moment ([change]), so two switches set
     *   at the same time are both kept.
     * - [ScriptAccess.WIDGET] is not switched here, and a call for it changes nothing: the placed
     *   list sets it ([setWidgetPlaced]).
     * - Its files switched off give up its folder ([PluginFolders]). The files in it stay.
     */
    fun setAccess(id: Long, item: String, allowed: Boolean) {
        if (item == ScriptAccess.WIDGET) return
        change(id) { s -> put("access", ScriptAccess.encode(s.access + (item to allowed))) }
        if (item == PluginFolders.USES && !allowed) PluginFolders.clear(context, id)
    }

    /** The rows that say which widgets of each name are on the page ([Stores.WIDGET_PLACED]). */
    private val placedRows get() = KvStore(context, Stores.WIDGET_PLACED)

    /**
     * Makes the database say which widgets of the name [name] are on the widgets page: [ids], as the
     * placed list has them ([PlacedIds]). The list is the truth. The database keeps two copies of
     * it, where the `:script` process can read them:
     * - the name's `widget.placed` row: the ids. With no id there is no row.
     * - the `widget` access of the script with that name: on when any of its widgets is placed.
     *
     * Both are written in one step, so a run never reads one without the other.
     * - Only [WidgetHost] calls it, from the list, and a sample run for pictures, for a plugin that no page has. The copies never go the other way.
     * - The row is written whether or not a script has the name: a widget can wait on the page for
     *   its script, and the script that takes the name must find which widget it is.
     * - The access is written only when it differs, and every other item is kept ([ScriptAccess.following]).
     * Returns the script as it is then, or null when no script has the name.
     */
    fun setWidgetPlaced(name: String, ids: Set<String>): Script? {
        var wrote = false
        val script = db.writableDatabase.transaction {
            placedRows.set(name, ids.takeIf { it.isNotEmpty() }?.let(PlacedIds::encode))
            // The script as stored now: a switch set a moment ago is in it, and a rename has moved it away.
            val now = byName(name) ?: return@transaction null
            val access =
                ScriptAccess.following(now.access, ids.isNotEmpty()) ?: return@transaction now
            update(
                "scripts",
                ContentValues().apply { put("access", ScriptAccess.encode(access)) },
                "id = ?",
                arrayOf(now.id.toString())
            )
            wrote = true
            now.copy(access = access)
        }
        if (wrote) changed()
        return script
    }

    /**
     * Makes the database say what the whole placed list says, in one step. [placed] has the ids of
     * the widgets on the page, by script name ([PlacedIds.of]).
     * - Every name on the page has its `widget.placed` row, and the row of any other name goes.
     * - Every script's `widget` access is on when a widget of its name is placed, and off otherwise.
     * It writes only what differs.
     */
    fun followPlaced(placed: Map<String, Set<String>>) {
        val wanted =
            placed.filterValues { it.isNotEmpty() }.mapValues { PlacedIds.encode(it.value) }
        var wrote = false
        db.writableDatabase.transaction {
            val rows = placedRows.all()
            placedRows.setAll((rows.keys - wanted.keys).associateWith { null } + wanted.filter { (name, row) -> rows[name] != row })
            // Only the name and the access are read: no script's code is held while the database is locked.
            val changes = ArrayList<Pair<Long, Map<String, Boolean>>>()
            rawQuery("SELECT id, name, access FROM scripts", null).use { c ->
                while (c.moveToNext()) ScriptAccess.following(
                    ScriptAccess.parse(c.getString(2)),
                    c.getString(1) in wanted
                )?.let { changes += c.getLong(0) to it }
            }
            for ((id, access) in changes) update(
                "scripts",
                ContentValues().apply { put("access", ScriptAccess.encode(access)) },
                "id = ?",
                arrayOf(id.toString())
            )
            wrote = changes.isNotEmpty()
        }
        if (wrote) changed()
    }

    /** Sets a script's daily times. One with a screen of its own has none. */
    fun setAtTimes(id: Long, times: List<String>) {
        val none = times.isEmpty() || isScreen(id)
        update(id) {
            if (none) putNull("at_times") else put("at_times", times.joinToString(","))
        }
    }

    fun setNotify(id: Long, notify: Boolean) = update(id) { put("notify", if (notify) 1 else 0) }

    /** Switches the widget or the page of script [id] ([PluginParts.WIDGET], [PluginParts.PAGE]), in the access as stored at that moment ([change]). */
    fun setPart(id: Long, key: String, on: Boolean) {
        change(id) { s -> put("access", ScriptAccess.encode(PluginParts.set(s.access, key, on))) }
    }

    /**
     * Records the last run's time and result, [status]. A script writes its error's text, so the log's style
     * marks are taken out ([StyledText.strip]), as `plugin ls` shows it, and it is cut to [STATUS_MAX].
     */
    fun recordRun(id: Long, status: String) = update(id) {
        put("last_run", System.currentTimeMillis())
        put("last_status", StyledText.strip(status).takeWhole(STATUS_MAX))
    }

    /** What script [id]'s last run came to ([recordRun], [recordStopped]): null for none yet, or when it is gone. No code is read. */
    fun lastStatusOf(id: Long): String? =
        db.readableDatabase.rawQuery("SELECT last_status FROM scripts WHERE id = ?", arrayOf(id.toString())).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

    /**
     * Records that a run which began [at] ended with no result of its own ([status]), as its process did. Not when a later
     * run, or that one, has its result already.
     */
    fun recordStopped(id: Long, at: Long, status: String) {
        val row = ContentValues().apply {
            put("last_run", at)
            put("last_status", status)
        }
        val noted = db.writableDatabase.update(
            "scripts", row, "id = ? AND (last_run IS NULL OR last_run < ?)", arrayOf(id.toString(), at.toString())
        )
        if (noted > 0) changed()
    }

    /**
     * Renames a script. Check the name first (`ScriptNames.invalid`).
     * - Its secrets and its status line (with its bar and refresh), stored by name, move with it.
     * - So does everything its widgets keep: what each one shows, and each further widget's own options.
     * - So do the files it brought ([PluginPack]).
     * - What names it in a command of yours follows its name: rules, aliases, gestures and header taps, and the
     *   screensaver that is this script ([PluginMentions]).
     * - A copy from Get plugins becomes yours. It no longer gets updates.
     * - Lines already in the log keep the old name.
     */
    fun rename(id: Long, to: String) {
        val s = byId(id) ?: return
        if (s.name == to) return
        check(byName(to) == null) { "there is a plugin named $to" }
        PluginPack.rename(context, s.name, to) { storeRename(s, to) }
        forgetOrigin(s.name)
        changed()
        // Its placed widgets follow the name. The list of placed widgets belongs to the main process.
        runCatching { widgetsPage?.renameScript(s.name, to) }
        // So do the shaders' parameters that follow its values.
        if (!Singleton.inScriptProcess) {
            ShaderParams.renameScript(context, s.name, to)
            ShaderValues.load(context)
            Quietly.run(context, "Renaming ${s.name} in your commands") { PluginMentions(context, s).renamed(to) }
        }
        WidgetStates.bump()
    }

    /** The name of [s] is [to] now, for all that the database keeps by it, in one step ([rename]). */
    private fun storeRename(s: Script, to: String) {
        db.writableDatabase.transaction {
            update(
                "scripts",
                ContentValues().apply {
                    put("name", to); put(
                    "changed_at",
                    System.currentTimeMillis()
                )
                },
                "id = ?",
                arrayOf(s.id.toString())
            )
            delete("kv", "scope = ?", arrayOf(SecretStore.scope(to)))
            update(
                "kv",
                ContentValues().apply { put("scope", SecretStore.scope(to)) },
                "scope = ?",
                arrayOf(SecretStore.scope(s.name))
            )
            // Its options, and what you set for each of its further widgets.
            moveNamed(
                "scope",
                ScriptOptions.scope(s.name),
                ScriptOptions.furtherScopes(s.name),
                ScriptOptions.scope(to),
                ScriptOptions.furtherScopes(to)
            )
            // Its status line, the values it gives shaders, and which of its widgets are on the page. The placed list writes that row
            // again in a moment ([WidgetHost.renameScript]). Moved here, a run in between does not find the
            // script with its `widget` access on and no row, which would read as "the first widget is placed".
            // The version of its files too, which move after this.
            for (scope in listOf(Stores.STATUS, Stores.STATUS_EXTRAS, Stores.SHADER_VALUES, Stores.WIDGET_PLACED, Stores.PLUGIN_FILES)) {
                delete("kv", "scope = ? AND k = ?", arrayOf(scope, to))
                update(
                    "kv",
                    ContentValues().apply { put("k", to) },
                    "scope = ? AND k = ?",
                    arrayOf(scope, s.name)
                )
            }
            // What each of its widgets shows, and when it was set.
            for (scope in listOf(Stores.WIDGET, Stores.WIDGET_META)) moveNamed(
                "k",
                s.name,
                WidgetRef.further(s.name),
                to,
                WidgetRef.further(to),
                scope
            )
        }
    }

    /**
     * A WHERE clause for "[column] is [name], or starts with [further]", and its arguments. With
     * [further] as what a further widget's entry starts with (`weather#`), it matches everything
     * kept for a script and for each of its widgets, and nothing of a script with a longer name.
     * The match is exact, never LIKE: `_` is in script names, and LIKE reads it as any character.
     */
    private fun namedOrFurther(
        column: String,
        name: String,
        further: String
    ): Pair<String, List<String>> =
        "($column = ? OR substr($column, 1, ${further.length}) = ?)" to listOf(name, further)

    /**
     * Moves what the `kv` table keeps under a script's name to another name, inside a transaction.
     * [column] is where the name is: `scope`, or `k` within the one [scope].
     * - The entry [from] becomes [to].
     * - Each further widget's entry keeps its id: one that starts with [fromFurther] (`weather#2`)
     *   then starts with [toFurther] (`sky#2`).
     * - What was kept under the new name goes first ([namedOrFurther]).
     */
    private fun SQLiteDatabase.moveNamed(
        column: String,
        from: String,
        fromFurther: String,
        to: String,
        toFurther: String,
        scope: String? = null
    ) {
        val inScope = if (scope == null) "" else "scope = ? AND "
        val scopeArgs = listOfNotNull(scope)
        val (target, targetArgs) = namedOrFurther(column, to, toFurther)
        delete("kv", inScope + target, (scopeArgs + targetArgs).toTypedArray())
        update(
            "kv",
            ContentValues().apply { put(column, to) },
            "$inScope$column = ?",
            (scopeArgs + from).toTypedArray()
        )
        execSQL(
            "UPDATE kv SET $column = ? || substr($column, ${fromFurther.length + 1}) WHERE ${inScope}substr($column, 1, ${fromFurther.length}) = ?",
            (listOf(toFurther) + scopeArgs + fromFurther).toTypedArray(),
        )
    }

    /** Stops treating the script as a copy from Get plugins, so it gets no updates. */
    private fun forgetOrigin(name: String) = ScriptCatalog(context).forget(name)

    fun delete(id: Long) {
        delete(id, keep = null)
    }

    /** Deletes the script [id] with all that is its own, but for [keep], its database and data files moved aside ([deleteForUndo]). */
    private fun delete(id: Long, keep: PluginData.Kept?) {
        // Its timers, secrets, options, status line and widget content are deleted with it.
        ScriptScheduler.cancel(context, id)
        val name = byId(id)?.also {
            SecretStore(context).clear(it.name)
            // Its options, and what you set for each of its further widgets.
            val (options, args) = namedOrFurther(
                "scope",
                ScriptOptions.scope(it.name),
                ScriptOptions.furtherScopes(it.name)
            )
            db.writableDatabase.delete("kv", options, args.toTypedArray())
            StatusLines.clear(context, it.name)
            ShaderValues.forget(context, it.name)
            // What its widgets showed goes. The widgets stay on the page and say the script was removed,
            // until you remove them or a script takes the name again. So the name's `widget.placed`
            // row stays too: it belongs to the placed list.
            WidgetStates.forgetScript(context, it.name)
            // The ids it gave its widgets go too, unless one of them is still placed.
            runCatching { widgetsPage?.scriptDeleted(it.name) }
            forgetOrigin(it.name)
        }?.name
        db.writableDatabase.delete("scripts", "id = ?", arrayOf(id.toString()))
        db.writableDatabase.delete("kv", "scope = ?", arrayOf(scopeOf(id)))
        // By its id, which the next plugin may get. After its row is gone, so no run of it finds them again.
        PluginFolders.clear(context, id)
        PluginWallpaper.forget(context, id)
        PluginDb.delete(context, id, except = keep?.database)
        PluginDataFiles.delete(context, id, except = keep?.files)
        EditorTexts.delete(context, id)
        // The last errors of its quiet runs, its further widgets' too, and of the runs Kolahal started by itself.
        val error = ScriptRun.errorKey(id, "")
        KvStore(context, Stores.WORKER).run {
            set(error, null)
            deleteStartingWith("$error#")
        }
        name?.let { PluginPack.delete(context, it) }
        changed()
    }

    /** All that [deleteForUndo] took away with [script], as it was stored, for [undelete]. */
    class Deleted internal constructor(
        val script: Script,
        internal val row: ContentValues,
        internal val named: List<ContentValues>,
        internal val runs: List<PlannedRun>,
        internal val files: Map<String, String>,
        internal val origin: String?,
        internal val data: PluginData.Kept,
        internal val unsaved: String?,
        /** The highest id given to one of its further widgets ([WidgetHost.exportGiven]), or null when none was. */
        internal val given: Int?,
    ) {
        /** The rules that ran it, which the delete turned off, by their ids. */
        internal var rules: List<Long> = emptyList()
    }

    /**
     * Deletes the script [id] as [delete] does, and returns what brings it back ([undelete]). Null when nothing can: it was
     * gone already, or a run keeps its database open for long ([inUse]), and then it is deleted all the same.
     * The rules that ran it are turned off, as they would open an app of a similar name from then on, or fail each time
     * ([PluginMentions]). [rulesOff] is told how many, when there were any.
     */
    fun deleteForUndo(id: Long, rulesOff: (Int) -> Unit = {}, inUse: () -> Unit = {}): Deleted? {
        val s = byId(id) ?: return null
        val row = rows("scripts", "id = ?", listOf(id.toString())).firstOrNull() ?: return null
        val named = named(s.name).flatMap { (where, args) -> rows("kv", where, args) }
        val runs = PlannedRuns.of(context, id)
        // No timer starts it from here on.
        ScriptScheduler.cancel(context, id)
        val data = try {
            PluginData.clear(context, s, deleted = true)
        } catch (_: IOException) {
            delete(id)
            turnOffRules(s, rulesOff)
            inUse()
            return null
        }
        val deleted = Deleted(s, row, named, runs, PluginPack.all(context, s.name), ScriptCatalog(context).recorded(s.name), data, EditorTexts.take(context, id), runCatching { widgetsPage?.exportGiven()?.get(s.name) }.getOrNull())
        delete(id, keep = data)
        deleted.rules = turnOffRules(s, rulesOff)
        return deleted
    }

    /** Turns off the rules that ran [s], which is deleted, tells [rulesOff] how many, and returns their ids. Never throws: the Undo comes after it. */
    private fun turnOffRules(s: Script, rulesOff: (Int) -> Unit): List<Long> {
        var off = emptyList<Long>()
        Quietly.run(context, "Turning off the rules of ${s.name}") { off = PluginMentions(context, s).turnOffRules() }
        if (off.isNotEmpty()) rulesOff(off.size)
        return off
    }

    /**
     * Brings [deleted] back as it was: its code, switches, timers and the runs it set, its options and keys, its files, what
     * it stored, its status line, what its widgets showed and the text its editor couldn't save. What it stored for a widget
     * removed since stays that widget's alone: its id isn't given again ([com.mtwabpin.kolahal.widgets.GivenIds]). The caller sets its timers again ([ScriptScheduler.sync]).
     * - Its folder can't come back, as Kolahal gave up the access to it: its files are off until it has one ([PluginFolders]).
     * - Its place on the widgets page is as the placed list has it now ([placedAccess]).
     * - The rules that ran it are on again.
     * False, with nothing changed, when a script has taken its name since. Throws when only what it stored couldn't be put back.
     */
    fun undelete(deleted: Deleted): Boolean {
        val s = deleted.script
        if (byName(s.name) != null || byId(s.id) != null) return false
        val access = s.access.filterNot { (item, on) -> on && item == PluginFolders.USES }
        val row = ContentValues(deleted.row)
        row.put("access", ScriptAccess.encode(ScriptAccess.keepingWidget(access, placedAccess(s.name, s.code))))
        PluginPack.free(context, s.name)
        placing(s.name, deleted.files) { version ->
            db.writableDatabase.transaction {
                PluginPack.note(context, s.name, version)
                insertOrThrow("scripts", null, row)
                deleted.named.forEach { insertWithOnConflict("kv", null, it, SQLiteDatabase.CONFLICT_REPLACE) }
            }
        }
        PlannedRuns.putBack(context, s.id, deleted.runs)
        EditorTexts.putBack(context, s.id, deleted.unsaved)
        ScriptCatalog(context).record(s.name, deleted.origin)
        deleted.given?.let { n -> runCatching { widgetsPage?.importGiven(mapOf(s.name to n)) } }
        changed()
        if (!Singleton.inScriptProcess) ShaderValues.load(context)
        WidgetStates.bump()
        if (deleted.rules.isNotEmpty()) RuleStore.get(context).setEnabled(deleted.rules, on = true)
        PluginData.restore(context, s, deleted.data)
        return true
    }

    /** Where the `kv` table keeps what is stored by the name [script] and goes with a delete, as WHERE clauses with their arguments. */
    private fun named(script: String): List<Pair<String, List<String>>> = listOf(
        "scope = ?" to listOf(SecretStore.scope(script)),
        namedOrFurther("scope", ScriptOptions.scope(script), ScriptOptions.furtherScopes(script)),
    ) + listOf(Stores.STATUS, Stores.STATUS_EXTRAS, Stores.SHADER_VALUES, Stores.WIDGET, Stores.WIDGET_META).map { scope ->
        val (where, args) = namedOrFurther("k", script, WidgetRef.further(script))
        "scope = ? AND $where" to listOf(scope) + args
    }

    private fun rows(table: String, where: String, args: List<String>): List<ContentValues> =
        db.readableDatabase.rows(table, where, *args.toTypedArray())

    /** After every write: the caches reload, and the share menus of other apps have what the plugins take now. */
    private fun changed() {
        val now = version.incrementAndGet()
        written.update { maxOf(it, now) }
        ShareTargets.sync(context)
    }

    private fun update(id: Long, block: ContentValues.() -> Unit) {
        db.writableDatabase.update(
            "scripts",
            ContentValues().apply(block),
            "id = ?",
            arrayOf(id.toString())
        )
        changed()
    }

    private fun query(where: String?, args: Array<String>?): List<Script> {
        val out = ArrayList<Script>()
        db.readableDatabase.query("scripts", null, where, args, null, null, "name").use { c ->
            while (c.moveToNext()) c.toScript()?.let(out::add)
        }
        return out
    }

    private fun Cursor.toScript(): Script? {
        val lang = ScriptLang.of(getString(getColumnIndexOrThrow("lang"))) ?: return null
        val lastRunIdx = getColumnIndexOrThrow("last_run")
        val script = Script(
            id = getLong(getColumnIndexOrThrow("id")),
            name = getString(getColumnIndexOrThrow("name")),
            lang = lang,
            code = getString(getColumnIndexOrThrow("code")),
            intervalMin = getInt(getColumnIndexOrThrow("interval_min")),
            enabled = getInt(getColumnIndexOrThrow("enabled")) != 0,
            notify = getInt(getColumnIndexOrThrow("notify")) != 0,
            lastRun = if (isNull(lastRunIdx)) null else getLong(lastRunIdx),
            lastStatus = getString(getColumnIndexOrThrow("last_status")),
            atTimes = getString(getColumnIndexOrThrow("at_times"))?.split(',')
                ?.filter { it.isNotBlank() }.orEmpty(),
            access = ScriptAccess.parse(getString(getColumnIndexOrThrow("access"))),
            changedAt = getColumnIndexOrThrow("changed_at").let {
                if (isNull(it)) null else getLong(
                    it
                )
            },
            serviceSeen = getString(getColumnIndexOrThrow("service_seen")),
            keepsInternet = getInt(getColumnIndexOrThrow(KeptInternet.COLUMN)) != 0,
        ).let { s ->
            // Each row of each list comes by here: the code is only read closer when it can have the line.
            if ("@modules" !in s.code || ScriptMeta.modules(s.code).isEmpty()) s
            else s.copy(modules = PluginPack.modules(context, s.name, s.code, s.lang))
        }.let { s ->
            if ("@web" !in s.code || ScriptMeta.parse(s.code).web.isEmpty()) s
            else s.copy(webSums = PluginPack.webSums(context, s.name, s.code))
        }
        // A script with a screen of its own has no timers, whatever was stored before it had the screen.
        val timed = script.intervalMin > 0 || script.atTimes.isNotEmpty()
        return if (timed && ScriptMeta.isScreen(script.code)) script.copy(intervalMin = 0, atTimes = emptyList()) else script
    }

    /** Whether [id] is a script with a screen of its own, which has no timers ([ScriptMeta.isScreen]). */
    private fun isScreen(id: Long) = byId(id)?.let { ScriptMeta.isScreen(it.code) } == true

    /**
     * Forgets the timers stored for scripts that have a screen of their own since. They count for
     * nothing from the start ([toScript]); this is so that they don't come back later. Not done when
     * the code changes, so that undoing an update brings the timer back with the code.
     */
    fun dropScreenTimers() {
        val ids = ArrayList<Long>()
        db.readableDatabase.rawQuery(
            "SELECT id, code FROM scripts WHERE interval_min > 0 OR at_times IS NOT NULL",
            null
        ).use { c -> while (c.moveToNext()) if (ScriptMeta.isScreen(c.getString(1))) ids += c.getLong(0) }
        ids.forEach { id ->
            update(id) {
                put("interval_min", 0)
                putNull("at_times")
            }
        }
    }

    /**
     * Makes the plugins' files whole, when Kolahal was stopped in the middle of an update or a rename of one ([PluginPack.settle]).
     * Called at the start. Not while the database is set aside as damaged: it can't say what belongs to what.
     */
    fun settleModules() {
        if (DamagedDb.held(context, DamagedDb.MAIN)) return
        val names = db.readableDatabase.rawQuery("SELECT name FROM scripts", null).use { c ->
            buildSet { while (c.moveToNext()) add(c.getString(0)) }
        }
        PluginPack.settle(context, names)
    }

    companion object : Singleton<ScriptRepository>(::ScriptRepository) {
        /**
         * The most a plugin's code may take, in bytes as stored. A row is read through a window of 2 MB: a larger one could
         * never be read again, and with it neither the plugins, nor the log, nor a backup.
         */
        const val MAX_CODE = KvStore.MAX_VALUE

        /** Whether [code] is small enough to be stored ([MAX_CODE]). */
        fun fits(code: String): Boolean = KvStore.storedSize(code) <= MAX_CODE

        private fun checkSize(code: String) = require(fits(code)) { "The code is over ${MAX_CODE / 1024} KB" }

        /**
         * [list] with each script's last run from [runs] (by id, as [fingerprint] read them). A script
         * whose run didn't change stays the same object. Null when a script of [list] is not in
         * [runs]: then the list must be read whole.
         */
        fun withRuns(list: List<Script>, runs: Map<Long, Run>): List<Script>? {
            return list.map { s ->
                val run = runs[s.id] ?: return null
                if (run.at == s.lastRun && run.status == s.lastStatus) s
                else s.copy(lastRun = run.at, lastStatus = run.status)
            }
        }

        /**
         * The longest last-run status kept (an error's first line). A row larger than the 2 MB cursor
         * window can't be read back, and every script list would fail on it.
         */
        const val STATUS_MAX = 200

        fun scopeOf(scriptId: Long) = Stores.SCRIPT_PREFIX + scriptId

        /** Incremented on every write in this process. Caches compare it to know when to reload. */
        val version = java.util.concurrent.atomic.AtomicLong()

        private val written = MutableStateFlow(0L)

        /** [version], for who acts on a change by itself: 0 until the first write. */
        val changes: StateFlow<Long> = written.asStateFlow()
    }
}
