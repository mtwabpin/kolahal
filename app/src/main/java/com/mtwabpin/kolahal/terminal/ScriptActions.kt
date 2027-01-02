// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.script.InstallConsent
import com.mtwabpin.kolahal.script.LineFollower
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.DataFile
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginDownloads
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginModules
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.PluginFile
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.PluginSetups
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptFiles
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.script.UndoneUpdate
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.terminal.commands.reason
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetRef
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private const val KEY_BANNER_HIDDEN = "banner_hidden"

/**
 * The actions that the script screens perform on scripts:
 * - switches, timers, keys and options;
 * - script files;
 * - installing from Get plugins.
 *
 * The view model holds one as `scriptActions`.
 */
class ScriptActions(
    private val context: Context,
    private val scope: CoroutineScope,
    private val scriptList: MutableStateFlow<List<Script>>,
    private val host: Host,
) {
    /** What these actions need from the view model. */
    interface Host {
        fun io(block: suspend () -> Unit)
        fun fileOp(label: String, block: suspend () -> Unit)

        /** Shows [text] on the page and logs it. With [undo], the page offers Undo for a while. */
        fun notice(text: String, error: Boolean = false, undo: (() -> Unit)? = null)

        /** As [notice], and Copy on the logged line gives [copy]: the one command that [text] suggests. */
        fun notice(text: String, copy: String)
        fun show(text: String)
        fun emit(event: UiEvent)
        fun openEditor(script: Script)
        fun setCommandScripts(list: List<Script>)

        /** Runs [cmd] as a command Kolahal itself sends: it and what it says are in the log. */
        fun runCommand(cmd: String)
    }

    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    private fun io(block: suspend () -> Unit) = host.io(block)
    private fun fileOp(label: String, block: suspend () -> Unit) = host.fileOp(label, block)
    private fun notice(text: String, error: Boolean = false, undo: (() -> Unit)? = null) =
        host.notice(text, error, undo)

    private fun show(text: String) = host.show(text)
    private fun openEditor(script: Script) = host.openEditor(script)

    /**
     * The only writer of [scriptList] and of the command scripts ([Host.setCommandScripts]): every
     * read runs on its one thread, so an older read can't be written after a newer one.
     */
    private val listReads = ScriptListReads(
        fingerprint = { scripts.fingerprint() },
        all = { scripts.all() },
        write = { list ->
            scriptList.value = list
            host.setCommandScripts(list)
        },
    )

    fun refreshScripts() = io { listReads.read() }

    /**
     * The log's reload reads the scripts with this, and so does the pages' window while it shows over home:
     * only when they changed since the last read ([ScriptRepository.fingerprint]). True if they did.
     */
    suspend fun refreshScriptsIfChanged(): Boolean = listReads.readIfChanged()

    private val changes = ScriptChanges(context)

    /** Applies a script change outside the main thread, then refreshes the manager list. */
    private fun change(block: () -> Unit) = io {
        block()
        listReads.read()
    }

    /** The switch on the Scripts screen. When there is something to decide, the screen asks first and uses [enableScript]. */
    fun setScriptEnabled(s: Script, on: Boolean, serviceSeen: String? = null) = change {
        // About this service was read for these lines ([ServiceAsks.before]).
        serviceSeen?.let { scripts.setServiceSeen(s.id, it) }
        changes.enabled(s, on)
        if (on) changes.noFilesWithoutFolder(s.id)
        if (on) scripts.byId(s.id)?.let { ScriptAccess.askForSecrets(context, it) }
    }

    /**
     * Switches [s] on with the user's answers about what it asks to use. [choices] maps each item to allowed or
     * not. Files turned on there ask for a folder once it is on, and stay off until one is picked.
     */
    fun enableScript(s: Script, choices: Map<String, Boolean>, serviceSeen: String? = null) = change {
        serviceSeen?.let { scripts.setServiceSeen(s.id, it) }
        val asksFolder = choices[PluginFolders.USES] == true && PluginFolders.name(context, s.id) == null
        (if (asksFolder) choices + (PluginFolders.USES to false) else choices)
            .forEach { (item, on) -> scripts.setAccess(s.id, item, on) }
        changes.enabled(s, true)
        changes.noFilesWithoutFolder(s.id)
        if (asksFolder) pickPluginFolder(s)
        scripts.byId(s.id)?.let { ScriptAccess.askForSecrets(context, it) }
    }

    /**
     * Sets one access switch. Pinning or unpinning updates the top of home at once. The switch of its
     * folder ([PluginFolders]), turned on without one that opens, asks for the folder and stays as it is
     * until one is picked ([onPluginFolderPicked]). Pinning says so when the pinned header is off, as nothing shows then.
     */
    fun setScriptAccess(s: Script, item: String, on: Boolean) = change {
        if (on && item == PluginFolders.USES && PluginFolders.name(context, s.id) == null) pickPluginFolder(s)
        else changes.access(s, item, on)
        if (on && item == ScriptAccess.HEADER && !Config.get(context)[Keys.HEADER_PINNED]) {
            host.notice("${s.name}: pinned to the top" + ScriptAccess.PINNED_HIDDEN, copy = ScriptAccess.SHOW_PINNED)
        }
    }

    // ---- a plugin's folder ----------------------------------------------------------------

    /** Goes up by one when a plugin gets a folder, so its sheet and its card read it again. */
    private val _folderVersion = MutableStateFlow(0)
    val folderVersion: StateFlow<Int> = _folderVersion.asStateFlow()

    /** Why the last folder picked for a plugin wasn't taken. Its sheet shows the notice with this text: the page's own is behind the sheet. */
    @Volatile
    var folderRefused: String? = null
        private set

    /** Opens Android's folder picker for [s]: Change folder, Pick a folder, and its switch without one. */
    fun pickPluginFolder(s: Script) = host.emit(UiEvent.PickPluginFolder(s.id))

    /**
     * The folder picker's answer for the plugin [id]. A picker closed without a folder changes nothing and
     * says nothing. A folder it can't have is refused, saying why ([PluginFolders.set]). With a folder, its
     * switch goes on.
     */
    fun onPluginFolderPicked(id: Long, uri: Uri?) {
        if (uri == null) return
        fileOp("setting the plugin's folder") {
            // Deleted, or edited so that it uses none, while the picker was open.
            val s = scripts.byId(id)?.takeIf { PluginFolders.USES in ScriptMeta.uses(it.code) } ?: return@fileOp
            val refused = PluginFolders.set(context, id, uri)
            if (refused != null) {
                folderRefused = refused
                notice(refused, error = true)
                return@fileOp
            }
            changes.access(s, PluginFolders.USES, true)
            _folderVersion.update { it + 1 }
            listReads.read()
        }
    }

    /**
     * The long-press menu of a pinned script's line at the top: run it, follow it outside Kolahal ([LineFollower]) or stop that,
     * unpin it, or edit it.
     */
    fun statusActions(name: String): List<LogAction> {
        val s = scripts.byName(name) ?: return listOf(
            LogAction("Clear this line") {
                io {
                    StatusLines.clear(
                        context,
                        name
                    ); logs.onStatusChanged()
                }
            },
        )
        val pinned = ActionPlace.Group("pinned", "")
        val followed = LineFollower.get(context).followed.value?.id == s.id
        return listOf(
            LogAction("Run $name now", short = "Run now", icon = ActionIcon.Drawable(R.drawable.ic_play), place = pinned) {
                io { ScriptScheduler.runNow(context, s) }
            },
            LogAction(
                if (followed) "Stop following $name" else "Follow $name",
                short = if (followed) "Stop following" else "Follow",
                icon = ActionIcon.Drawable(R.drawable.ic_picture_in_picture),
                place = pinned,
            ) { host.runCommand(if (followed) "unfollow" else "follow $name") },
            LogAction("Unpin $name", short = "Unpin", icon = ActionIcon.Drawable(R.drawable.ic_vertical_align_top), place = pinned) {
                setScriptAccess(s, ScriptAccess.HEADER, false)
                io {
                    logs.add(
                        LogKind.INFO,
                        "$name: unpinned\n'plugin pin $name' pins it again",
                        ctx = LogContext.of(LogContext.SCRIPT to name, LogContext.COPY to "plugin pin $name")
                    )
                }
            },
            LogAction("Edit $name.${s.lang.ext}", short = "Edit", icon = ActionIcon.Drawable(R.drawable.ic_code), place = pinned) { openEditor(s) },
        )
    }

    fun setScriptNotify(s: Script, on: Boolean) {
        change { scripts.setNotify(s.id, on) }
        if (on) host.emit(UiEvent.RequestNotificationPermission)
    }

    /**
     * Switches the widget or the page of [s] ([PluginParts.WIDGET], [PluginParts.PAGE]). Its widgets,
     * switched on again, run once to fill their cards.
     */
    fun setScriptPart(s: Script, key: String, on: Boolean) = change {
        scripts.setPart(s.id, key, on)
        if (on && key == PluginParts.WIDGET) accessAllowed(context, s.name)
    }

    fun setScriptInterval(s: Script, minutes: Int) = change { changes.interval(s, minutes) }

    /**
     * Sets daily times from text like "08:00, 18:30", read the same way as `script at`.
     * "off" or empty text clears the times. Returns false if a word is not a time. Without
     * [switchOn] the times don't switch the script on.
     */
    fun setScriptTimes(s: Script, raw: String, switchOn: Boolean = true): Boolean {
        val times =
            when (val read = CommandParsing.dailyTimes(CommandParsing.clockWords(listOf(raw)))) {
                null -> emptyList()
                is CommandParsing.DailyTimes.Bad -> return false
                is CommandParsing.DailyTimes.Times -> read.times
            }
        change { changes.times(s, times, switchOn) }
        return true
    }

    /** Runs [s] now, with [args] and as [event] when given (Run with… on its sheet). */
    fun runScriptNow(
        s: Script,
        args: List<String> = emptyList(),
        event: Map<String, Any?>? = null
    ) =
        io { notice(runNowWithText(context, s, args, event)) }

    /** Renames [s] ([ScriptRepository.rename]). The sheet checks the name while the user types it. */
    fun renameScript(s: Script, to: String) = io {
        changes.rename(s, to)?.let { return@io notice(it, error = true) }
        listReads.read()
        notice("Renamed ${s.name}.${s.lang.ext} to $to.${s.lang.ext}")
    }

    /**
     * Deletes [s]: Delete on its sheet, and Uninstall in Get more, each after its question. The message, which begins with
     * [said], offers Undo: it brings the plugin back with everything it had ([ScriptRepository.undelete]). When nothing can,
     * the message says so ([ScriptChanges.delete]).
     */
    fun deleteScript(s: Script, said: String = "Deleted") = io {
        val (text, deleted) = changes.delete(s, said)
        listReads.read()
        notice(text, undo = deleted?.let { { undelete(it) } })
    }

    private fun undelete(deleted: ScriptRepository.Deleted) = io {
        val (said, failed) = changes.undelete(deleted)
        listReads.read()
        notice(said, error = failed)
    }

    /**
     * New plugin's Create: a plugin of your own from [template], a word of [PluginTemplates.KINDS], or null for the basic one.
     * It opens in the editor. A template that goes online shows About this service first. The one for a command
     * doesn't: `plugin new <name> --cmd` never did.
     */
    fun newScript(name: String, lang: ScriptLang, template: String? = null) {
        val clean = name.trim().lowercase()
        // The name's form and the built-in names at once; whether a plugin has the name, from the store.
        ScriptNames.invalid(clean, ScriptNames.builtIn(context)) { false }?.let {
            show(it)
            return
        }
        io {
            if (scripts.byName(clean) != null) return@io notice(
                ScriptNames.alreadyExists(clean),
                error = true
            )
            val code = changes.starterCode(clean, lang, template)
            fun create(serviceSeen: String?) = io {
                val s = changes.create(clean, lang, code, serviceSeen)
                listReads.read()
                openEditor(s)
            }
            if (template == null || template == PluginTemplates.COMMAND) create(null)
            else ServiceAsks.before(clean, code, null, then = ::create)
        }
    }

    fun importScriptFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        fileOp("import") {
            val r = ScriptFiles(context).import(uris)
            refreshScriptCaches()
            val came = r.created + r.updated
            val text = buildList {
                // One fact to a line: what came in, that it is off, then what was left out.
                if (r.created.isNotEmpty()) add("Added ${r.created.joinToString()}")
                if (r.updated.isNotEmpty()) add("Updated ${r.updated.joinToString()}")
                offUntilOn(came)?.let { add(it) }
                if (r.shaders.isNotEmpty()) add("Shaders ${r.shaders.joinToString()}, in Shaders")
                if (r.skipped.isNotEmpty()) add("Skipped ${r.skipped.joinToString()}")
            }.joinToString("\n").ifEmpty { "Nothing imported" }
            val turnOn = turnOnCommand(came)
            if (turnOn != null) host.notice(text, turnOn)
            else notice(text, error = came.isEmpty() && r.shaders.isEmpty())
        }
    }

    /**
     * The script, by its id, that waits for the "save as" picker. The window that opened the picker
     * keeps it in its saved state, so it survives process death ([com.mtwabpin.kolahal.ui.WindowAsks.start]).
     */
    @Volatile
    var pendingExport: Long? = null

    /** Remembers the script that waits for the "save as" picker ([pendingExport]). */
    fun beginExportScript(s: Script) {
        pendingExport = s.id
    }

    fun finishExportScript(uri: Uri?) {
        val id = pendingExport ?: return
        pendingExport = null
        if (uri == null) return
        fileOp("export") {
            val s = scripts.byId(id) ?: throw IllegalStateException("the plugin was deleted")
            ScriptFiles(context).export(s, uri)
            notice("Exported ${PluginFile.nameFor(s)}")
        }
    }

    // ---- updates and resets of shared copies ----------------------------------------------

    /** A copy to bring to the version of its source, [shared]. */
    class Restore(val script: Script, val shared: ScriptCatalog.Entry)

    /**
     * Brings each copy in [list] to the shared version. Its options, access and pinning stay, and so do the timers you
     * changed: the others follow the version ([ScriptCatalog.install]). The notice offers Undo, which puts every copy back as
     * it was, with the text it was installed from, so it shows as edited or older again.
     */
    fun restore(list: List<Restore>) {
        if (list.isEmpty()) return
        val keys = list.map { it.shared.key }.toSet()
        _getting.update { it + keys }
        fileOp("update") {
            try {
                restoreNow(list)
            } finally {
                _getting.update { it - keys }
            }
        }
    }

    /** A copy as it was before [restore], for Undo. */
    private class Before(
        val script: Script,
        val sharedOrigin: String?,
        val secrets: Map<String, String>,
        val files: Map<String, String>,
        /** The data files its version has, and which one in the list that is ([com.mtwabpin.kolahal.script.SetupState.of]). */
        val data: Pair<List<DataFile>, String?>,
        /** The data it was set up with, or null if it never was. */
        val old: PluginDataFiles.Old?,
    )

    private suspend fun restoreNow(list: List<Restore>) {
        val done = ArrayList<Before>()
        val failed = ArrayList<String>()
        // The words for one copy: an edited copy with nothing newer is reset, anything else is updated.
        var reset = false
        for (r in list) {
            val now = scripts.byId(r.script.id) ?: continue
            val before = Before(
                now,
                // The daily check doesn't bring back the version that Undo takes away.
                UndoneUpdate.mark(scriptCatalog.recorded(now.name), r.shared.stamp),
                secretStore.kept(now.name),
                PluginPack.all(context, now.name),
                PluginDataFiles.state(context, now.id).let { it.wanted to it.of },
                runCatching { PluginDataFiles.keepOld(context, now.id) }.getOrNull(),
            )
            // What is new of its data comes after it, which the next copy doesn't wait for.
            val updated = CompletableDeferred<Result<Unit>>()
            io {
                PluginDownloads.following(r.shared) { track ->
                    var data = 0L
                    val result = runCatching {
                        data = scriptCatalog.missingData(r.shared)
                        val copy = scriptCatalog.copy(now, r.shared)
                        if (copy != null && copy.edited && !copy.newer) reset = true
                        scriptCatalog.install(r.shared, sharedScriptCode(r.shared), replace = true, files = sharedScriptFiles(r.shared, track))
                    }
                    _getting.update { it - r.shared.key }
                    updated.complete(result.map { })
                    result.onSuccess { track.data(context, it, data) }
                }
            }
            updated.await().onSuccess { done += before }.onFailure {
                before.old?.let { old -> PluginDataFiles.dropOld(context, old) }
                failed += "${now.name} (${it.reason()})"
            }
        }
        refreshScriptCaches()
        if (done.isEmpty() && failed.isEmpty()) return
        val file = done.singleOrNull()?.script?.let { "${it.name}.${it.lang.ext}" }
        val text = listOfNotNull(
            when {
                done.isEmpty() -> null
                file != null && list.size == 1 && reset -> "$file is back to the shared version"
                file != null && list.size == 1 -> "$file is updated"
                else -> "${done.size} ${if (done.size == 1) "plugin" else "plugins"} updated"
            },
            if (failed.isEmpty()) null else (if (done.isEmpty()) "Not updated: " else "not updated: ") + failed.joinToString(
                ", "
            ),
        ).joinToString(" · ")
        if (done.isEmpty()) return notice(text, error = true)
        notice(text, error = failed.isNotEmpty(), undo = { io { putBack(done) } })
    }

    /** Undo of [restore]: each copy gets its code, files, timers, access and recorded original back. */
    private suspend fun putBack(done: List<Before>) {
        for (b in done) {
            scripts.byId(b.script.id) ?: continue
            // Its data first: the older code fits it, and no setup of that is due then.
            runCatching { PluginSetups.cancel(context, b.script.id).result.get() }
            if (b.old == null || !PluginDataFiles.putOld(context, b.script.id, b.old)) {
                PluginDataFiles.want(context, b.script.id, b.data.first, of = b.data.second)
            }
            val origin = ScriptCatalog.originIn(b.sharedOrigin)
            if (origin != null) scriptCatalog.changing(b.script.name, origin) { scripts.putBack(b.script, b.files) }
            else {
                scripts.putBack(b.script, b.files)
                scriptCatalog.record(b.script.name, b.sharedOrigin)
            }
            secretStore.putBack(b.script.name, b.secrets)
            scripts.byId(b.script.id)?.let { ScriptScheduler.sync(context, it) }
        }
        logs.onStatusChanged()
        refreshScriptCaches()
        val one = done.singleOrNull()?.script
        notice(if (one != null) "${one.name}.${one.lang.ext} is as it was" else "${done.size} plugins are as they were")
    }

    // ---- notes on the Scripts tab ----------------------------------------------------------

    /**
     * What the Plugins tab notes above its list. [bannerHiddenFor]: the copies that the banner was about when the user closed
     * it. It shows again when they change.
     */
    data class PageNotes(val bannerHiddenFor: String?)

    private val pagePrefs by lazy { Stores.SCRIPTS_PAGE.open(context) }

    private val _pageNotes = MutableStateFlow<PageNotes?>(null)

    /** Null until [loadPageNotes] read them. */
    val pageNotes: StateFlow<PageNotes?> = _pageNotes.asStateFlow()

    fun loadPageNotes() = io {
        _pageNotes.value = PageNotes(pagePrefs.getString(KEY_BANNER_HIDDEN, null))
    }

    /** The user closed the banner about copies that differ. [signature] names them and their states. */
    fun hideBanner(signature: String) {
        _pageNotes.update { it?.copy(bannerHiddenFor = signature) }
        io { pagePrefs.edit { putString(KEY_BANNER_HIDDEN, signature) } }
    }

    // ---- script secrets ------------------------------------------------------------------

    val secretStore by lazy { SecretStore(context) }

    /** Goes up by one when a secret is set or cleared, so sheets that show "set" or "not set" refresh. */
    private val _secretsVersion = MutableStateFlow(0)
    val secretsVersion: StateFlow<Int> = _secretsVersion.asStateFlow()

    /** Returns the names from the `@secret` lines of [s] that have a value. */
    fun secretsSet(s: Script): Set<String> =
        ScriptMeta.secrets(s.code).filter { secretStore.isSet(s.name, it) }
            .mapTo(HashSet()) { it.name }

    /**
     * Sets [secret] for [script], for the sites that its line names. A null value clears it.
     * The log says which secret changed, but never shows the value.
     */
    fun setSecret(script: String, secret: ScriptMeta.Secret, value: String?) = io {
        secretStore.set(script, secret.name, value, secret.hosts)
        _secretsVersion.value++
        logs.add(
            LogKind.INFO,
            "$script: ${secret.name} " + if (value.isNullOrBlank()) "cleared" else "set",
            ctx = LogContext.of(LogContext.SCRIPT to script)
        )
    }

    // ---- the runs a plugin set ------------------------------------------------------------

    /** Goes up by one when a run a plugin set is cancelled here, so its sheet and its card read them again. */
    private val _plannedVersion = MutableStateFlow(0)
    val plannedVersion: StateFlow<Int> = _plannedVersion.asStateFlow()

    /** ✕ beside a run on the plugin's sheet: cancels the waiting run of [s] with this [id] ([PlannedRuns]). */
    fun cancelPlannedRun(s: Script, id: String) = io {
        PlannedRuns.cancel(context, s.id, id)
        _plannedVersion.update { it + 1 }
    }

    // ---- stored data ----------------------------------------------------------------------

    /**
     * Goes up by one when a plugin's stored data is cleared or put back, here or by `plugin data`
     * ([dataChanged]), so the sheet's Stored data row and the Stored data page read it again.
     */
    val dataVersion: StateFlow<Int> = dataChanges.asStateFlow()

    /** What [s] keeps ([PluginData]), sorted by key. Off the main thread. */
    fun storedData(s: Script): Map<String, String> = PluginData.read(context, s)

    /** How much of the phone what [s] keeps takes ([PluginData.Size]). Off the main thread. */
    fun dataSize(s: Script): PluginData.Size = PluginData.size(context, s)

    /** Whether the data files of [s] can be downloaded anew: it is on, and the phone knows where each is from. Off the main thread. */
    fun canDownloadAgain(s: Script): Boolean {
        val files = PluginDataFiles.state(context, s.id).wanted.filter { it.name in s.parsed.data }
        return s.enabled && !scripts.notSetUp(s) && files.isNotEmpty() && files.all { it.url != null }
    }

    /**
     * Download again on the Stored data page: the data files of [s] are downloaded anew and set up, and what it saved itself stays.
     * It goes on with the data it has until then. Where it is, [ComingData.flow] says.
     */
    fun downloadAgain(s: Script) = io {
        PluginDataFiles.again(context, s.id, on = true)
        nextDataNow(s)
    }

    /** The button of the bar that says where the next data of [s] is ([ComingData.button]). */
    fun startNextData(s: Script) = io { nextDataNow(s) }

    private suspend fun nextDataNow(s: Script) {
        withContext(Dispatchers.IO) { PluginSetups.startNow(context, s) }?.let { host.notice(it, error = true) }
    }

    /** Cancel on the Stored data page while the data of [s] is downloaded anew: the data it has stays as it is. */
    fun stopDownloadAgain(s: Script) = io {
        withContext(Dispatchers.IO) {
            PluginSetups.cancel(context, s.id).result.get()
            PluginDataFiles.again(context, s.id, on = false)
        }
    }

    /**
     * Clear data on the Stored data page: clears what [s] keeps, and says so with Undo, which puts back
     * exactly what was there. Its code, options and secrets stay. Nothing is said when it kept nothing. While a run
     * keeps its database for long, nothing is cleared and the page says so.
     */
    fun clearData(s: Script) {
        io {
            val kept = try {
                PluginData.clear(context, s)
            } catch (e: IOException) {
                return@io host.notice(e.message.orEmpty(), error = true)
            }
            dataChanged()
            if (kept.isEmpty) return@io
            offerBack(s, kept, "Cleared what ${s.name} keeps, ${kept.what}")
        }
    }

    /** Says [text] with Undo, which puts [kept] back. While a run uses the database that can't be done, and Undo is offered again. */
    private fun offerBack(s: Script, kept: PluginData.Kept, text: String) {
        host.notice(text, undo = {
            io {
                try {
                    PluginData.restore(context, s, kept)
                } catch (e: PluginDb.Busy) {
                    offerBack(s, kept, e.message.orEmpty())
                } catch (e: IOException) {
                    host.notice(e.message.orEmpty(), error = true)
                }
                dataChanged()
            }
        })
    }

    // ---- script options ------------------------------------------------------------------

    /**
     * Goes up by one when an option changes, so sheets that show its value refresh. `script set`
     * moves it too ([optionSet]).
     */
    val optionsVersion: StateFlow<Int> = optionChanges.asStateFlow()

    /**
     * Returns the `@option` values of [s] (yours or the defaults), and the names of the ones you set.
     * With [widget], the id of one of its further widgets ([WidgetRef.id]): the values that
     * widget's runs read, and the names of the ones you set for that widget only.
     */
    fun optionValues(s: Script, widget: String = ""): Pair<Map<String, String>, Set<String>> {
        val declared = ScriptMeta.options(s.code)
        val store = ScriptOptions(context)
        return store.values(s.name, declared, widget) to store.changed(s.name, declared, widget)
    }

    /** The values you set for [s], or for its further widget [widget], that its options can't use, by name ([ScriptOptions.unused]). */
    fun optionsUnused(s: Script, widget: String = ""): Map<String, String> =
        ScriptOptions(context).unused(s.name, ScriptMeta.options(s.code), widget)

    /**
     * Sets [option] for [script], from its Scripts sheet. A null value resets it to its default.
     * It is the option of the script's first widget, so it goes as [setWidgetOption] goes for it:
     * the placed widgets that read the value run again.
     */
    fun setOption(script: String, option: String, value: String?) =
        setWidgetOption(WidgetRef(script), option, value)

    /**
     * Sets [option] for the widget [ref], from its settings page (from Arrange widgets). Then it asks
     * for one quiet run of each placed widget that reads the new value, so its card shows what the
     * value gives ([ScriptOptions.readers]).
     * - A further widget's value is for that widget only, and only that widget runs. A null value
     *   makes it follow the script again.
     * - The first widget's options are the script's own, as [setOption] and `script set` set them.
     *   Its further widgets that have no value of their own follow the script, so they run too.
     * - Each run goes after a run of that widget that is already there, and is not dropped for it:
     *   that one may have read the old value.
     */
    fun setWidgetOption(ref: WidgetRef, option: String, value: String?) = io {
        writeOption(ref, option, value)
        runReaders(context, ref, option)
    }

    /** Stores [value] for [option] of the script itself ([ref] is its first widget) or of one further widget, and says so in the log. */
    private fun writeOption(ref: WidgetRef, option: String, value: String?) {
        ScriptOptions(context).set(ref.script, option, value, ref.id)
        optionChanges.update { it + 1 }
        val reset = if (ref.first) "reset to default" else "follows the plugin again"
        logs.add(
            LogKind.INFO,
            "${ref.titled(ref.script)}: $option " + if (value == null) reset else "= $value",
            ctx = LogContext.of(LogContext.SCRIPT to ref.script)
        )
    }

    /** A secret that the terminal asks for (`script secret`). The prompt is shown over home. */
    data class SecretPrompt(val script: String, val name: String)

    private val _secretPrompt = MutableStateFlow<SecretPrompt?>(null)
    val secretPrompt: StateFlow<SecretPrompt?> = _secretPrompt.asStateFlow()

    fun askSecret(script: Script, name: String) {
        _secretPrompt.value = SecretPrompt(script.name, name)
    }

    fun closeSecretPrompt() {
        _secretPrompt.value = null
    }

    // ---- Get plugins (kolahal-scripts) ------------------------------------------------

    val scriptCatalog by lazy { ScriptCatalog(context) }

    /**
     * The shared plugins of every source, in source order, without Kolahal's templates, and whether they are loading.
     * [sources] has each source's own list, when it was read and its error if it couldn't be read.
     */
    data class SharedScripts(
        val entries: List<ScriptCatalog.Entry> = emptyList(),
        val loading: Boolean = false,
        val sources: List<ScriptCatalog.Listing> = emptyList(),
    ) {
        constructor(sources: List<ScriptCatalog.Listing>) : this(
            sources.flatMap { it.offered },
            sources = sources
        )

        /** The shared shaders of every source, in source order ([ShaderActions]). */
        val shaders: List<SharedShader> get() = sources.flatMap { it.shaders }

        /** The sources that couldn't be read. */
        val failed: List<ScriptCatalog.Listing> get() = sources.filter { it.error != null }
    }

    @androidx.annotation.VisibleForTesting
    internal val _shared = MutableStateFlow(SharedScripts())
    val sharedScripts: StateFlow<SharedScripts> = _shared.asStateFlow()

    private val sharedLock = Any()

    /** The names in the lists kept, once [sharedNames] asked for them. */
    @Volatile
    private var keptNames: List<String> = emptyList()
    private val keptAsked = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * The names `plugin get` completes, `source/name` for one that another source has first. Until Get plugins or `plugin get`
     * read the lists, those of the lists kept: they are read off the main thread at the first key, so that one has none yet.
     */
    fun sharedNames(): List<String> {
        val shown = _shared.value.entries
        if (shown.isNotEmpty()) return names(shown)
        if (keptAsked.compareAndSet(false, true)) scope.launch(Dispatchers.IO) {
            runCatching { keptNames = names(scriptCatalog.kept().flatMap { it.offered }) }
        }
        return keptNames
    }

    private fun names(all: List<ScriptCatalog.Entry>): List<String> = all.map { ScriptSources.ref(all, it) }

    /**
     * Shows the sources there are now, in order: with the list just [read] where there is one, else with
     * the copy kept. Reading takes a while, and a source may be added or removed meanwhile: one that is
     * gone doesn't come back, and one that came stays.
     */
    private fun showShared(read: List<ScriptCatalog.Listing>, loading: Boolean) = synchronized(sharedLock) {
        val lists = read.associateBy { it.source }
        _shared.value = SharedScripts(scriptCatalog.kept().map { lists[it.source] ?: it }).copy(loading = loading)
    }

    /**
     * Loads every source's list. Each uses its cached copy (kept for an hour), or its address when
     * [refresh] is true. A source that can't be read keeps what it had, with the error.
     */
    fun loadSharedScripts(refresh: Boolean = false) {
        _shared.value = _shared.value.copy(loading = true)
        scope.launch(Dispatchers.IO) {
            showShared(scriptCatalog.listings(refresh), loading = false)
        }
    }

    /**
     * Adds [source] and reads its list. Says how many plugins and shaders it has, or why
     * it can't be read (it stays added). One that is a source already is only said.
     */
    fun addSource(source: ScriptSources.Source) {
        io {
            if (!scriptCatalog.add(source)) return@io notice("${source.name} is a source already")
            showShared(emptyList(), loading = true)
            // Reading it uses the network, so it runs outside the serial command queue: commands don't wait for a slow site.
            fileOp("adding the source") {
                val read = scriptCatalog.listing(source)
                showShared(listOf(read), loading = false)
                val has = listOf(ScriptSources.scriptCount(read.offered.size)) +
                        listOfNotNull(read.shaders.size.takeIf { it > 0 }?.let(ScriptSources::shaderCount))
                notice(
                    if (read.error != null) "Added ${source.name}\nCan't read it: ${read.error}"
                    else "Added ${source.name}\n${has.joinToString(" and ")}",
                    error = read.error != null,
                )
            }
        }
    }

    /** Removes the added source [source]. Its scripts that you installed stay. Undo adds it again. */
    fun removeSource(source: ScriptSources.Source) {
        io {
            scriptCatalog.remove(source.name) ?: return@io
            showShared(emptyList(), loading = false)
            notice("Removed ${source.name}", undo = { addSource(source) })
        }
    }

    /** Downloaded code, keyed by SHA-256. It is downloaded once for a script's sheet, and then installed from this copy. */
    @androidx.annotation.VisibleForTesting
    internal val sharedCode = java.util.concurrent.ConcurrentHashMap<String, String>()

    suspend fun sharedScriptCode(e: ScriptCatalog.Entry): String =
        withContext(Dispatchers.IO) { sharedCode.getOrPut(e.sha256) { scriptCatalog.download(e) } }

    /** What differs between your copy [s] and its source's version ([ScriptCatalog.compare]). Its code is downloaded once too. */
    suspend fun compare(s: Script, latest: ScriptCatalog.Entry?): List<PluginModules.FileDiff>? = withContext(Dispatchers.IO) {
        scriptCatalog.compare(s, latest, { e -> sharedCode.getOrPut(e.sha256) { scriptCatalog.download(e) } }, ::sharedFile)
    }

    /**
     * The text of each file that [e] brings, by its name ([ScriptCatalog.files]). Its modules and shaders are downloaded once too.
     * Its web files aren't kept here: they may be several MB, and [sharedCode] stays for as long as Kolahal runs. [track] counts what comes.
     */
    internal suspend fun sharedScriptFiles(e: ScriptCatalog.Entry, track: PluginDownloads.Track? = null): Map<String, String> = withContext(Dispatchers.IO) {
        scriptCatalog.files(e, sharedScriptCode(e), track) { sharedCode[it.sha256] }.also { all -> (e.modules + e.shaders).forEach { sharedCode[it.sha256] = all.getValue(it.name) } }
    }

    /** The text of the one file [f] that [e] brings, to read on its sheet. */
    suspend fun sharedScriptFile(e: ScriptCatalog.Entry, f: ScriptCatalog.PackFile): String = withContext(Dispatchers.IO) { sharedFile(e, f) }

    private fun sharedFile(e: ScriptCatalog.Entry, f: ScriptCatalog.PackFile): String =
        if (PluginPack.isWeb(f.name)) sharedCode[f.sha256] ?: scriptCatalog.download(e, f)
        else sharedCode.getOrPut(f.sha256) { scriptCatalog.download(e, f) }

    /** What is being downloaded and installed or updated, by [ScriptSources.Listed.key]: its buttons are off until that is done. How far it is, is in [PluginDownloads]. */
    private val _getting = MutableStateFlow(emptySet<String>())
    val getting: StateFlow<Set<String>> = _getting.asStateFlow()

    /** Runs [block] as an install of [e] that its row shows ([getting], [PluginDownloads]). Offline, one message says so. */
    internal fun installing(e: ScriptSources.Listed, block: suspend (PluginDownloads.Track) -> Unit) {
        _getting.update { it + e.key }
        fileOp("install") {
            try {
                PluginDownloads.following(e, block)
            } catch (x: IOException) {
                if (!ScriptCatalog.unreachable(x)) throw x
                notice(ScriptCatalog.OFFLINE, error = true)
            } finally {
                _getting.update { it - e.key }
            }
        }
    }

    /**
     * Install or Update on the row of [e] in Get more.
     * - One that needs nobody's word is installed at once, on, with the timers it suggests. Otherwise one sheet asks first
     *   ([InstallConsent]), and agreeing installs it, on and allowed.
     * - An update shows About this service first when that changed, as on the plugin's page ([ServiceAsks.before]).
     * - Another tap while it is being installed does nothing.
     */
    fun getShared(e: ScriptCatalog.Entry) {
        if (e.key in _getting.value) return
        installing(e) { track ->
            val code = sharedScriptCode(e)
            // Downloaded before the question, so that agreeing to it installs.
            val files = sharedScriptFiles(e, track)
            val installed = scripts.all()
            when (scriptCatalog.state(e, installed)) {
                ScriptCatalog.State.NOT_INSTALLED -> {
                    val consent = InstallConsent.of(e, code)
                    if (consent == null) installNow(e, track, files)
                    else InstallAsks.show(consent) {
                        installSharedScript(e, consent.allow, serviceSeen = consent.notice?.fingerprint, files = files, had = track.done)
                    }
                }

                ScriptCatalog.State.UPDATE_AVAILABLE -> {
                    // With nothing to ask, it goes on here and now, as the same download.
                    var asks = false
                    var now = false
                    ServiceAsks.before(e.name, code, installed.firstOrNull { it.name == e.name }?.serviceSeen) { seen ->
                        if (asks) installSharedScript(e, serviceSeen = seen, files = files, had = track.done) else now = true
                    }
                    asks = true
                    if (now) installNow(e, track, files)
                }

                else -> Unit
            }
        }
    }

    /**
     * Installs or updates [e]. The page shows About this service first ([ServiceAsks.before]). The message after an
     * install offers Undo, which deletes the plugin again unless its code was changed since.
     * - [allow]: the user's answers for the access it declares.
     * - [replace]: overwrite your own edits.
     * - [serviceSeen]: the fingerprint of the service lines just read in About this service, if they were.
     * - [files]: the files it brings ([sharedScriptFiles]), [had] bytes of them downloaded just now. Null downloads them first.
     */
    fun installSharedScript(
        e: ScriptCatalog.Entry,
        allow: Map<String, Boolean> = emptyMap(),
        replace: Boolean = false,
        serviceSeen: String? = null,
        files: Map<String, String>? = null,
        had: Long = 0,
    ) {
        installing(e) { track ->
            if (files != null) {
                track.expect(had + scriptCatalog.missingData(e))
                track.add(had)
            }
            installNow(e, track, files ?: sharedScriptFiles(e, track), allow, replace, serviceSeen)
        }
    }

    /**
     * [installSharedScript], as the download that [track] counts, with its [files] here. Once it is installed its button is there
     * again, and its data follows ([PluginDownloads.Track.data]). The message comes when that is ready too, so what it says is installed opens at once.
     */
    private suspend fun installNow(
        e: ScriptCatalog.Entry,
        track: PluginDownloads.Track,
        files: Map<String, String>,
        allow: Map<String, Boolean> = emptyMap(),
        replace: Boolean = false,
        serviceSeen: String? = null,
    ) {
        val code = sharedScriptCode(e)
        val data = scriptCatalog.missingData(e)
        val update = scripts.byName(e.name) != null
        // Files turned on in the dialog ask for a folder once it is installed, and stay off until one is picked.
        val asksFolder = !update && allow[PluginFolders.USES] == true
        val answers = if (asksFolder) allow + (PluginFolders.USES to false) else allow
        val s = scriptCatalog.install(e, code, answers, replace, serviceSeen = serviceSeen, files = files)
        changes.noFilesWithoutFolder(s.id)
        if (asksFolder) pickPluginFolder(s)
        refreshScriptCaches()
        _getting.update { it - e.key }
        val came = track.data(context, s, data)
        if (came != PluginDownloads.Data.NONE) refreshScriptCaches()
        val said = PluginDownloads.said(came, s.name, update)?.let { "\n$it" }.orEmpty()
        if (update) notice("Updated ${s.name}.${s.lang.ext} to ${e.version}$said", error = came == PluginDownloads.Data.FAILED)
        else notice(
            "Installed ${s.name}.${s.lang.ext}" + said.ifEmpty { if (e.command) "\nRun it as '${s.name}'" else "" },
            error = came == PluginDownloads.Data.FAILED,
            undo = { takeBack(s) },
        )
    }

    /** Undo of an install: deletes [s], unless its place was taken or its code changed since. */
    private fun takeBack(s: Script) = io {
        if (scripts.byId(s.id)?.let { it.name == s.name && it.allCode == s.allCode } == true) {
            scripts.delete(s.id)
            listReads.read()
            notice("Deleted ${s.name}")
        }
    }

    /** Refreshes the scripts list and the command names after edits or imports, not only when the log changes. */
    suspend fun refreshScriptCaches() = listReads.read()

    companion object {
        /**
         * The line of an import that says the scripts that came in are off, and how to turn them on.
         * [files] are their files, as `chess.lua`. One script is named in the command; for several the
         * command says `<name>`. Null when none came in.
         */
        internal fun offUntilOn(files: List<String>): String? = when (files.size) {
            0 -> null
            1 -> "Off until you turn it on with 'plugin on ${scriptName(files.single())}'"
            else -> "Off until you turn them on with 'plugin on <name>'"
        }

        /** What Copy gives on an import's line: the command that turns on its one script ([offUntilOn]). Null for none or several. */
        internal fun turnOnCommand(files: List<String>): String? =
            files.singleOrNull()?.let { "plugin on ${scriptName(it)}" }

        /** A script's name from its file's name: `chess.lua` is `chess`. A script's name has no dot. */
        private fun scriptName(file: String): String = file.substringBeforeLast('.')

        /** [dataVersion]: one for the process, because `plugin data <name> clear` clears it too. */
        private val dataChanges = MutableStateFlow(0)

        /** A plugin's stored data was just cleared or put back: the sheets and pages that show it read it again. */
        fun dataChanged() = dataChanges.update { it + 1 }

        /** [optionsVersion]: one for the process, because `script set` changes options too. */
        private val optionChanges = MutableStateFlow(0)

        /**
         * `script set` (or `--reset`) just wrote [option] of [script], and said so in the log. As
         * after [setOption]: sheets that show the value read it again, and the placed widgets that
         * read it run again. Call it off the main thread.
         */
        fun optionSet(context: Context, script: String, option: String) {
            optionChanges.update { it + 1 }
            runReaders(context, WidgetRef(script), option)
        }

        /**
         * An access switch of [script] was just turned on. A card whose run a switch stopped says so
         * and its tap leads to Scripts, until a run ends another way: so each placed widget of the
         * script runs again, and the card is filled at once. A script with no widget placed asks for
         * nothing. Call it off the main thread.
         */
        fun accessAllowed(context: Context, script: String) {
            val placed = WidgetHost.get(context).placedOf(script)
            if (placed.isEmpty()) return
            val known = ScriptRepository.get(context).byName(script)
                ?.takeIf { it.enabled && ScriptMeta.widget(it.code) != null } ?: return
            placed.forEach { ScriptScheduler.refreshWidget(context, known, it.id, again = true) }
        }

        /**
         * Asks for one quiet run of each placed widget that reads [option] as just set for [ref]
         * ([ScriptOptions.readers]). A script with no widget placed asks for nothing.
         */
        private fun runReaders(context: Context, ref: WidgetRef, option: String) {
            val placed = WidgetHost.get(context).placedOf(ref.script)
            if (placed.isEmpty()) return
            // Without its `@widget` line, or switched off, a run stores nothing for a card.
            val script = ScriptRepository.get(context).byName(ref.script)
                ?.takeIf { it.enabled && ScriptMeta.widget(it.code) != null } ?: return
            val options = ScriptOptions(context)
            val declared = ScriptMeta.options(script.code)
            ScriptOptions.readers(ref, placed) {
                option in options.changed(
                    script.name,
                    declared,
                    it.id
                )
            }
                .forEach { ScriptScheduler.refreshWidget(context, script, it.id, again = true) }
        }
    }
}
