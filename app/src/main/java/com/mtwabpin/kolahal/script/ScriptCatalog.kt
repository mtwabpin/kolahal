// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.FullBackup
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.data.utf8Size
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.SharedShader
import com.mtwabpin.kolahal.shader.SharedShaders
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okio.Buffer
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Plugins shared in Kolahal's own sources and in those the user added ([ScriptSources]): the one place Kolahal gets plugins
 * from. Used by Plugins → Get plugins, and by `plugin get`.
 * - Each repository's GitHub Action checks its scripts. It publishes index.json, with each file's
 *   SHA-256, on GitHub Pages. Only Kolahal's own are reviewed before a script is added.
 * - This class reads each list only when asked and keeps it for an hour. A source that can't be
 *   read keeps its last list, with the error, and the other sources still show. kolahal-scripts' list
 *   is also read once a day, for the plugins that update by themselves ([PluginUpdates]).
 * - It asks each source for the list of this Kolahal's version first, and for the general list
 *   when the source has none ([ScriptSources.read]). The files of a list are read from the folder
 *   the list came from.
 * - It installs a script only when the downloaded file matches its list. The files a script brings, shaders and web
 *   files ([PackFile]), are checked the same way, and go in and out with it ([PluginPack]).
 * - A source's list may have shaders too ([SharedShader]). They are read with the scripts, from the
 *   same file; [com.mtwabpin.kolahal.shader.ShaderStore] installs them.
 */
class ScriptCatalog(private val context: Context) {
    data class Entry(
        override val name: String,
        val lang: ScriptLang,
        val path: String,
        override val title: String,
        override val desc: String,
        override val author: String,
        override val version: String,
        override val tags: List<String>,
        /** What it declares with `@uses`, in [ScriptMeta.USES] order. */
        val uses: List<String>,
        val on: List<String>,
        val command: Boolean,
        val every: Int?,
        val at: List<String>,
        override val requires: String?,
        val sha256: String,
        /** The name of the source that lists it ([ScriptSources.Source.name]). */
        override val source: String = SOURCE,
        override val folder: String? = null,
        /** The shaders it brings, as its `@shaders` line names them. */
        val shaders: List<PackFile> = emptyList(),
        /** The web files it brings, as its `@web` line names them. */
        val web: List<PackFile> = emptyList(),
        /** Its modules, as its `@modules` line names them. */
        val modules: List<PackFile> = emptyList(),
        /** The data files its setup downloads, as its `@data` line names them ([PluginDataFiles]). They aren't among [files]: those are installed with it. */
        val data: List<PackFile> = emptyList(),
        /** Its pictures, in their order. They are no part of [files] nor of [stamp]: another picture is no update. */
        val pictures: List<CatalogPicture> = emptyList(),
    ) : ScriptSources.Listed {
        /** Every file it brings. */
        val files: List<PackFile> get() = shaders + web + modules

        /** One of Kolahal's templates. The app has its own copies to start from ([PluginTemplates]), so Get plugins leaves these out. */
        val isTemplate: Boolean get() = source == SOURCE && name.startsWith(PluginTemplates.PREFIX)

        /**
         * Tells this version from another: the file's SHA-256, or with files it brings, one hash of the file's and of
         * each of theirs, its data files' too. What was installed is recorded with it, so a changed shader alone is an update.
         */
        val stamp: String = if (files.isEmpty() && data.isEmpty()) sha256 else sha256Hex(
            (listOf(sha256) + (files + data).sortedBy { it.name }.map { "${it.name} ${it.sha256}" }).joinToString("\n").toByteArray()
        )
    }

    /** One file that a script in a list brings: its [name] as [PluginPack] has it, and its file in the source. */
    data class PackFile(val name: String, val path: String, val size: Long, val sha256: String)

    /** Where a shared script stands on this phone, or a shared shader ([SharedShaders.state]). */
    enum class State {
        NOT_INSTALLED,
        INSTALLED,

        /** Your copy was installed from here, and the repository has a newer one. */
        UPDATE_AVAILABLE,

        /** You edited the copy installed from here. It is never replaced without asking. */
        MODIFIED,

        /**
         * One of your own scripts, a built-in command or an app already has the name, or you
         * installed a script of that name from another source ([installedFrom]).
         */
        NAME_TAKEN,

        /** Its `@requires` names a newer Kolahal. */
        NEEDS_NEWER,
    }

    private val prefs by lazy { Stores.SCRIPT_CATALOG.open(context) }

    /** [prefs], for the records of what was installed. Those from the library that came with Kolahal until 1.15 are among them ([LibraryTakeover]). */
    private val records: android.content.SharedPreferences
        get() {
            LibraryTakeover.once(context)
            return prefs
        }

    private val sourcePrefs by lazy { Stores.SCRIPT_SOURCES.open(context) }

    // ---- sources ---------------------------------------------------------------------------

    /** The addresses of the sources the user added, in the order added. */
    fun added(): List<String> = sourcePrefs.getString(ADDED, null)
        ?.let { runCatching { (Json.parse(it) as? List<*>)?.map { a -> a.toString() } }.getOrNull() }
        .orEmpty()

    private fun setAdded(list: List<String>) =
        sourcePrefs.edit(commit = true) {
            if (list.isEmpty()) remove(ADDED) else putString(
                ADDED,
                Json.stringify(list)
            )
        }

    /** Every source in order: Kolahal's own first. */
    fun sources(): List<ScriptSources.Source> = ScriptSources.list(added())

    /** Adds [source] at the end. False when it is a source already. */
    fun add(source: ScriptSources.Source): Boolean = synchronized(LOCK) {
        val before = added()
        val after = ScriptSources.adding(before, source)
        if (after == before) return false
        setAdded(after)
        true
    }

    /** Removes the added source that [name] means ([ScriptSources.find]) and forgets its list. Null when there is none. */
    fun remove(name: String): ScriptSources.Source? = synchronized(LOCK) {
        val source = ScriptSources.find(sources(), name)?.takeUnless { it.builtIn } ?: return null
        setAdded(ScriptSources.removing(added(), source.name))
        cacheFile(source).delete()
        Parsed.byFile.remove(cacheFile(source).path)
        prefs.edit { remove(fetchedKey(source)) }
        Errors.byIndex.remove(source.index)
        source
    }

    /** Adds the sources of a backup's [saved] list that aren't here yet. What isn't a source goes into [skipped]. */
    fun restore(saved: List<*>, skipped: MutableList<String>) = synchronized(LOCK) {
        setAdded(ScriptSources.fromBackup(added(), saved, skipped))
    }

    // ---- the lists -------------------------------------------------------------------------

    /**
     * One source's list: its scripts, when it was last read, and why the last try failed (null when
     * it didn't). A list that can't be read again keeps the scripts it had. [shaders]: the shaders
     * beside its scripts, if it has any.
     */
    data class Listing(
        val source: ScriptSources.Source,
        val entries: List<Entry>,
        val readAt: Long?,
        val error: String?,
        val shaders: List<SharedShader> = emptyList(),
    ) {
        /** What Get plugins lists of it: all but Kolahal's templates ([Entry.isTemplate]). */
        val offered: List<Entry> = entries.filterNot { it.isTemplate }
    }

    /** What one index.json lists. [by]: the version of Kolahal that read it, for a list kept ([readKept]). */
    private class Index(
        val scripts: List<Entry>,
        val shaders: List<SharedShader>,
        val by: String? = null
    )

    private fun listing(source: ScriptSources.Source, index: Index?, error: String?) =
        Listing(source, index?.scripts.orEmpty(), readAt(source), error, index?.shaders.orEmpty())

    private fun cacheFile(s: ScriptSources.Source) =
        File(
            context.filesDir,
            if (s == ScriptSources.DEFAULT) "script-catalog.json" else "script-catalog-${
                sha256Hex(s.index.toByteArray()).take(16)
            }.json"
        )

    private fun fetchedKey(s: ScriptSources.Source) =
        if (s == ScriptSources.DEFAULT) "fetched" else "fetched:${s.index}"

    /** When the list kept of [s] was read; null when none is kept, also when only its time is left. */
    private fun readAt(s: ScriptSources.Source) = prefs.getLong(fetchedKey(s), 0).takeIf { it > 0 && cacheFile(s).exists() }

    /** Every source's list from the last download, in source order. Null when no list is kept yet. */
    fun cached(): List<Entry>? =
        sources().mapNotNull { cached(it) }.takeIf { it.isNotEmpty() }?.flatten()

    /** [source]'s list from the last download, or null when there is none yet. */
    fun cached(source: ScriptSources.Source): List<Entry>? = index(source)?.scripts

    /** Every source's shaders from the last download, in source order. */
    fun cachedShaders(): List<SharedShader> = sources().flatMap { index(it)?.shaders.orEmpty() }

    private fun index(source: ScriptSources.Source): Index? {
        val file = cacheFile(source).takeIf { it.exists() } ?: return null
        // The Scripts screen asks at each change to the scripts (a run, a save). The list is parsed
        // again only when the file changed: a new download.
        val stamp = file.lastModified() to file.length()
        Parsed.byFile[file.path]?.takeIf { it.first == stamp }?.let { return it.second }
        return runCatching { readKept(file.readText(), source) }.getOrNull()
            ?.also { Parsed.byFile[file.path] = stamp to it }
    }

    /** A kept list ([keep], [ScriptSources.kept]), with the folder it came from. */
    private fun readKept(text: String, source: ScriptSources.Source): Index {
        val kept = ScriptSources.kept(text)
        return parse(kept.list, source, kept.folder, kept.by)
    }

    /** Each list parsed last, by its file, with the file's time and size: one for the whole app. */
    private object Parsed {
        val byFile = ConcurrentHashMap<String, Pair<Pair<Long, Long>, Index>>()
    }

    /** Why each source's last read failed, by its address, until it is read again: one for the whole app. */
    private object Errors {
        val byIndex = ConcurrentHashMap<String, String>()
    }

    /** Each source's list as kept, without going online: for `script sources`. */
    fun kept(): List<Listing> =
        sources().map { listing(it, index(it), Errors.byIndex[it.index]) }

    /** Each source's list, in source order ([listing]). */
    fun listings(refresh: Boolean = false): List<Listing> = sources().map { listing(it, refresh) }

    /**
     * [source]'s list: the copy kept for an hour, or a download when [refresh] is true or there is
     * no copy. A copy another version of Kolahal read is downloaded again. When the download fails,
     * the listing has the copy kept (if any) and the error.
     */
    fun listing(source: ScriptSources.Source, refresh: Boolean = false): Listing {
        if (!refresh && System.currentTimeMillis() - prefs.getLong(
                fetchedKey(source),
                0
            ) < KEEP_MS
        ) {
            index(source)?.takeIf { it.by == BuildConfig.VERSION_NAME }
                ?.let { return listing(source, it, null) }
        }
        return try {
            val read = ScriptSources.read(source, BuildConfig.VERSION_NAME) {
                get(it, MAX_INDEX).toString(Charsets.UTF_8)
            }
            val index = parse(ScriptSources.root(read.text), source, read.folder)
            keep(source, read.text, read.folder)
            Errors.byIndex.remove(source.index)
            listing(source, index, null)
        } catch (e: Exception) {
            val why = if (unreachable(e)) UNREACHABLE else e.message ?: e.javaClass.simpleName
            Errors.byIndex[source.index] = why
            listing(source, index(source), why)
        }
    }

    /**
     * Keeps [raw] as [source]'s list, read now from version [folder] (null: the general list), with
     * the folder and this Kolahal's version ([readKept]). When it can't be written, as on a full phone, the list kept before stays.
     */
    @androidx.annotation.VisibleForTesting
    internal fun keep(source: ScriptSources.Source, raw: String, folder: String? = null) {
        val text = ScriptSources.keptText(ScriptSources.Read(raw, folder), BuildConfig.VERSION_NAME)
        // One at a time: the daily check and Get more may read the list together.
        synchronized(Parsed) { Saving.file(cacheFile(source), text) }
        Parsed.byFile.remove(cacheFile(source).path)
        prefs.edit(commit = true) { putLong(fetchedKey(source), System.currentTimeMillis()) }
    }

    /** The list [root], read from [source]'s version [folder] (null: the general list) by Kolahal [by]. */
    private fun parse(
        root: Map<*, *>,
        source: ScriptSources.Source,
        folder: String?,
        by: String? = null
    ): Index {
        val format = (root["format"] as? Number)?.toInt()
        if (format != FORMAT) {
            throw IOException(if (format != null && format > FORMAT) "its plugin list is newer than this Kolahal: update it" else "its index.json isn't a plugin list")
        }
        fun Map<*, *>.str(key: String) = listText(this[key])
        fun Map<*, *>.list(key: String) = (this[key] as? List<*>).orEmpty().map { it.toString() }
        // Keep one entry per name, because the screen uses the name as the list key.
        val scripts =
            (root["scripts"] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>().mapNotNull { m ->
                val name =
                    m.str("name")?.takeIf(ScriptNames.NAME::matches) ?: return@mapNotNull null
                val lang = m.str("lang")?.let(ScriptLang::of) ?: return@mapNotNull null
                // Accept only a file in the script's own folder, never a path that leaves scripts/.
                val path = m.str("path")?.takeIf { it == "scripts/$name/$name.${lang.ext}" }
                    ?: return@mapNotNull null
                val sha =
                    m.str("sha256")?.lowercase()?.takeIf(SHA::matches) ?: return@mapNotNull null
                val shaders = packFiles(name, "shaders", m["shaders"]) ?: return@mapNotNull null
                val web = packFiles(name, "web", m["web"]) ?: return@mapNotNull null
                // They are in the script's own language, so that one name is one file.
                val modules = packFiles(name, "modules", m["modules"])
                    ?.takeIf { files -> files.all { it.name.endsWith(".${lang.ext}") } } ?: return@mapNotNull null
                val data = dataFiles(name, m["data"]) ?: return@mapNotNull null
                Entry(
                    name = name,
                    lang = lang,
                    path = path,
                    title = m.str("title") ?: name,
                    desc = m.str("desc").orEmpty(),
                    author = m.str("author").orEmpty(),
                    version = m.str("version").orEmpty(),
                    tags = m.list("tags"),
                    uses = ScriptMeta.USES.filter { it in m.list("uses") },
                    on = ScriptMeta.EVENTS.filter { it in m.list("on") },
                    // One with a screen of its own is a command only, whatever the list says ([ScriptMeta.isScreen]).
                    command = m["command"] == true || ScreenSession.USES in m.list("uses"),
                    every = (m["every"] as? Number)?.toInt()?.takeIf { it > 0 && ScreenSession.USES !in m.list("uses") },
                    at = m.list("at"),
                    requires = m.str("requires"),
                    sha256 = sha,
                    source = source.name,
                    folder = folder,
                    shaders = shaders,
                    web = web,
                    modules = modules,
                    data = data,
                    pictures = CatalogPicture.read(name, m["pictures"]),
                )
            }.distinctBy { it.name }
        return Index(scripts, SharedShaders.parse(root["shaders"], source.name, folder), by)
    }

    /** Downloads [e]'s file from its source and checks it against the list. Throws when it doesn't match (the list changed, so refresh it). */
    fun download(e: Entry): String = download(e, e.path, e.sha256, MAX_SCRIPT, "script")

    /** Downloads the file [f] that [e] brings, as [download] does [e]'s own file. [going] is told how many bytes there are more each time. */
    fun download(e: Entry, f: PackFile, going: (Int) -> Unit = {}): String = checked(get(address(e, f.path), f.size, going), f.sha256, e.name, "plugin")

    /** The bytes of [p], a picture of [e]: kept in the cache directory ([KeptPictures]), or downloaded and checked against the list. */
    fun picture(e: Entry, p: CatalogPicture): ByteArray = KeptPictures(File(context.cacheDir, KeptPictures.DIR)).bytes(p) {
        val bytes = get(address(e, p.path), p.size)
        if (bytes.size.toLong() != p.size || sha256Hex(bytes) != p.sha256) throw IOException("a picture of ${e.name} doesn't match the plugin list")
        bytes
    }

    /**
     * The text of every file that [e] brings, by name: all of them, or it throws ([PackDownload]). A file that the plugin has on
     * the phone as the list has it isn't downloaded again, nor is one that [here] gives. [code] is its main file, from [download]:
     * when that names other files than the list, nothing is downloaded, as [install] would refuse them all. [track] counts what comes,
     * with the data that the setup downloads after it ([missingData]).
     */
    internal suspend fun files(e: Entry, code: String, track: PluginDownloads.Track? = null, here: (PackFile) -> String? = { null }): Map<String, String> {
        if (!namesFilesOf(e, code)) throw IllegalStateException(mismatch(e))
        return PackDownload.all(
            e.files,
            { here(it) ?: PluginPack.text(context, e.name, it.name) },
            coming = { track?.expect(it + missingData(e)) },
        ) { f -> download(e, f) { track?.add(it.toLong()) } }
    }

    /** How many bytes of the data files of [e] this phone doesn't have yet. */
    internal fun missingData(e: Entry): Long {
        val id = ScriptRepository.get(context).byName(e.name)?.id
        val files = dataFiles(e)
        return (if (id == null) files.distinctBy { it.sha256 } else PluginDataFiles.missing(context, id, files)).sumOf { it.size }
    }

    /** [files], for a thread of its own. An interrupt of it ends the downloads. */
    internal fun downloadFiles(e: Entry, code: String): Map<String, String> = runBlocking { files(e, code) }

    /** The data files of [e] as the phone keeps them, each with the address its setup downloads it from. */
    internal fun dataFiles(e: Entry): List<DataFile> = e.data.map { DataFile(it.name, it.size, it.sha256, address(e, it.path)) }

    /**
     * Downloads the file of [e] at [path] in its source, at most [max] bytes, and checks it against
     * the list ([sha256]). [kind] is the list's word in the error: a script or a shader list.
     * The file is read from the folder of the list [e] is in ([address]).
     */
    internal fun download(
        e: ScriptSources.Listed,
        path: String,
        sha256: String,
        max: Long,
        kind: String
    ): String {
        return checked(get(address(e, path), max), sha256, e.name, kind)
    }

    /** The address of the file of [e] at [path]: under the folder of the list [e] is in. */
    internal fun address(e: ScriptSources.Listed, path: String): String {
        val source = sources().firstOrNull { it.name == e.source }
            ?: throw IOException("${e.source} isn't one of your sources")
        return source.folderBase(e.folder) + path
    }

    fun state(e: Entry, installed: List<Script>): State {
        if (e.requires != null && ScriptMeta.isNewer(
                e.requires,
                BuildConfig.VERSION_NAME
            )
        ) return State.NEEDS_NEWER
        val mine = installed.firstOrNull { it.name == e.name }
            ?: return if (ScriptNames.clash(
                    context,
                    e.name
                ) != null
            ) State.NAME_TAKEN else State.NOT_INSTALLED
        val origin = origin(e.name) ?: return State.NAME_TAKEN
        if (origin.source != e.source) return State.NAME_TAKEN
        return when {
            origin.edited(mine) -> State.MODIFIED
            origin.sha256 != e.stamp -> State.UPDATE_AVAILABLE
            else -> State.INSTALLED
        }
    }

    /**
     * Installs [e] with [code] from [download].
     * - A new script gets the timers it suggests. With [switchOn], it is switched on: [allow] gives
     *   the answers for what it declares, and anything not in [allow] is allowed, as `script on`
     *   does, so the caller has asked first ([InstallConsent]). Without it, the script stays off and nothing
     *   it declares is decided yet: the daily check installs so, should the copy be deleted meanwhile.
     * - Over the copy installed from the same source, it updates the code. Anything newly declared
     *   starts off, with a line to allow it. A timer you never changed follows the new version's
     *   suggestion; one you set or switched off stays ([ScriptRepository.followSuggested]).
     * [replace] lets it overwrite a copy you edited.
     *
     * [files]: the text of each file it brings, its modules too, by name, all from [download]. They change together with
     * the code, or not at all ([PluginPack.replace]).
     */
    fun install(
        e: Entry,
        code: String,
        allow: Map<String, Boolean> = emptyMap(),
        replace: Boolean = false,
        switchOn: Boolean = true,
        /** The fingerprint of the service lines read in About this service, if they were ([ScriptRepository.setServiceSeen]). */
        serviceSeen: String? = null,
        files: Map<String, String> = emptyMap(),
    ): Script {
        val repo = ScriptRepository.get(context)
        // What installing grants comes from the file, so the file must declare what the list (and the sheet) says.
        val uses = ScriptMeta.uses(code)
        // The internet is left out: a list that an older tool made doesn't know the name. The sheet and `plugin get` ask by the file.
        if (uses - ScriptAccess.INTERNET != e.uses.toSet() - ScriptAccess.INTERNET || !namesFilesOf(e, code) || e.files.mapTo(HashSet()) { it.name } != files.keys ||
            ScriptMeta.data(code).toSet() != e.data.mapTo(HashSet()) { it.name })
            throw IllegalStateException(mismatch(e))
        if (ScriptMeta.needsNewer(
                code,
                BuildConfig.VERSION_NAME
            )
        ) throw IllegalStateException("${e.name} needs Kolahal ${ScriptMeta.requires(code)}")
        val existing = repo.byName(e.name)
        val installed = Origin(e.stamp, code, e.source, PluginModules.texts(files, e.lang), PluginPack.sumsOf(files))
        val setup = existing?.let { PluginDataFiles.state(context, it.id) }
        val ran = existing != null && setup != null && PluginSetup.ran(existing.parsed, setup, existing.enabled)
        val script = if (existing == null) {
            ScriptNames.clash(context, e.name)?.let { throw IllegalStateException(it) }
            changing(e.name, installed) { repo.create(e.name, e.lang, code, enabled = false, serviceSeen = serviceSeen, files = files) }.also { s ->
                repo.applySuggested(s.id, code)
                if (switchOn) {
                    allow.filterKeys { it in uses }
                        // Its files are allowed with a folder, once it is installed.
                        .filterNot { (item, on) -> on && ScriptAccess.needsFolder(item) }
                        .forEach { (item, on) -> repo.setAccess(s.id, item, on) }
                    repo.setEnabled(s.id, true, grant = true)
                }
            }
        } else {
            val origin = origin(e.name)
                ?: throw IllegalStateException("you have your own plugin named ${e.name}")
            if (origin.source != e.source) throw IllegalStateException("you installed ${e.name} from ${origin.source}")
            if (existing.lang != e.lang) throw IllegalStateException("your ${e.name} is a ${existing.lang.ext} plugin")
            if (origin.edited(existing) && !replace) throw IllegalStateException("you edited ${e.name}; replace it to install this version")
            // Read before the code changes, so the update doesn't switch it off to ask again.
            serviceSeen?.let { repo.setServiceSeen(existing.id, it) }
            if (ran && setup != null && PluginSetup.blocked(ScriptMeta.parse(code), setup)) PluginDataFiles.expect(context, existing.id, origin.sha256)
            changing(e.name, installed) { repo.saveCode(existing.id, code, files = files) }
            repo.followSuggested(existing.id, origin.code, code)
            existing
        }
        return repo.byId(script.id)!!.also {
            // Its setup downloads them. Before the timers are set, which starts the setup that an update needs.
            PluginDataFiles.want(context, it.id, dataFiles(e), of = e.stamp, auto = ran && PluginSetup.needed(it.parsed))
            ScriptScheduler.sync(context, it)
            // A script left off asks for its secrets when it is switched on.
            if (it.enabled) ScriptAccess.askForSecrets(context, it)
        }
    }

    /**
     * What is known of a copy installed from here: whether you [edited] it, whether its source's
     * list has a [newer] version, and the [source] it came from.
     */
    data class Copy(val edited: Boolean, val newer: Boolean, val source: String = SOURCE)

    /**
     * Your copy [s] compared with what was installed from here and with [latest], its entry in the list
     * (null when the list isn't kept, or no longer has it). Null when [s] wasn't installed from here.
     * A version that needs a newer Kolahal doesn't count as newer, nor one of another source.
     */
    fun copy(s: Script, latest: Entry?): Copy? {
        val origin = origin(s.name) ?: return null
        val newer =
            latest != null && latest.source == origin.source && latest.stamp != origin.sha256 &&
                    (latest.requires == null || !ScriptMeta.isNewer(
                        latest.requires,
                        BuildConfig.VERSION_NAME
                    ))
        return Copy(edited = origin.edited(s), newer = newer, source = origin.source)
    }

    /**
     * What was recorded when [name] was installed from here, as stored. Undo after an update puts it back with [record]. Where
     * the record has two versions ([changing]), only the one that the plugin has.
     */
    fun recorded(name: String): String? {
        val raw = records.getString("installed:$name", null)
        return if (fields(raw)?.containsKey(BEFORE) == true) origin(name)?.text() else raw
    }

    /** Sets what [recorded] returned. Null forgets it. */
    fun record(name: String, raw: String?) = records.edit {
        if (raw == null) remove("installed:$name") else putString(
            "installed:$name",
            raw
        )
    }

    /**
     * Runs [change], which gives the plugin [name] the code and files that [origin] is the record of. The record is on the
     * storage first, with the version before ([Origin.text]): Kolahal may end between the two, and the record fits the plugin
     * either way. When [change] throws and the plugin is as it was, so is its record. Throws when the record can't be stored.
     */
    internal fun <T> changing(name: String, origin: Origin, change: () -> T): T {
        val repo = ScriptRepository.get(context)
        val had = repo.byName(name)?.allCode
        // One without its plugin is of an install that was cut short.
        val before = if (had == null) null else recorded(name)
        val was = if (had == null) null else origin(name)
        try {
            commit(name, origin.text(before = was))
            return change().also { if (was != null) record(name, origin.text()) }
        } catch (failed: Exception) {
            record(name, if (repo.byName(name)?.allCode == had) before else origin.text())
            throw failed
        }
    }

    /** Records [raw] for [name], on the storage when this returns. Throws when that can't be. */
    private fun commit(name: String, raw: String) {
        if (!records.edit().putString("installed:$name", raw).commit()) throw IOException("the phone's storage can't be written")
    }

    /**
     * What was [recorded] of each plugin on the phone that a backup is from, by name: [data] is its raw data. A restore takes
     * those of the plugins it brings; what is recorded of the others here stays. Null when the backup says nothing of it, as
     * one from before Get plugins.
     */
    fun recordsIn(data: Map<*, *>): Map<String, String>? =
        if ((data["prefs"] as? Map<*, *>)?.get(Stores.SCRIPT_CATALOG.name) !is Map<*, *>) null
        else FullBackup.texts(data, Stores.SCRIPT_CATALOG).filterKeys { it.startsWith("installed:") }.mapKeys { it.key.removePrefix("installed:") }

    /** Forgets that [name] was installed from here, because it was renamed or deleted. */
    fun forget(name: String) = records.edit { remove("installed:$name") }

    /** The source that [name] was installed from. Null when it wasn't installed from Get plugins. */
    fun installedFrom(name: String): String? = origin(name)?.source

    /** Whether [name] was installed from here, by its record alone: quick, for completion on the main thread. */
    fun isCopy(name: String): Boolean = prefs.contains("installed:$name")

    /**
     * A copy installed from here: its entry's [Entry.stamp] then ([sha256]) and the [code] installed, and the [source] it came
     * from. A record from before sources has no source: it came from kolahal-scripts. [modules]: those installed with it, text
     * by name; without any, the record says nothing of them.
     *
     * [webSums]: the SHA-256 of each web file installed with it, by name. All records are in memory together, so they don't have
     * the texts, which may be several MB. A record from before the editor opened web files has none, also of a plugin that
     * brought some ([recordWeb]). [web]: the texts, as they were installed, of web files that the editor changed since. A record
     * of Kolahal 1.27 or older has the text of each one there, and no [webSums]: they are made from those ([originIn]).
     *
     * [undone]: the version that the user undid ([UndoneUpdate]).
     */
    internal data class Origin(
        val sha256: String, val code: String, val source: String, val modules: Map<String, String> = emptyMap(),
        val webSums: Map<String, String> = emptyMap(), val web: Map<String, String> = emptyMap(), val undone: String? = null,
    ) {
        /**
         * As it is stored ([originIn]). [before]: the record of the version that this one is about to replace, for as long as
         * that isn't done ([changing]). A Kolahal that doesn't know it skips over it.
         */
        fun text(before: Origin? = null): String = Json.stringify(fields() + if (before != null) mapOf(BEFORE to before.fields()) else emptyMap())

        private fun fields(): Map<String, Any> = buildMap {
            put("sha256", sha256)
            put("code", code)
            put("source", source)
            if (modules.isNotEmpty()) put("modules", modules)
            if (webSums.isNotEmpty()) put("webSums", webSums)
            if (web.isNotEmpty()) put("web", web)
            putAll(UndoneUpdate.field(undone))
        }

        /** Whether you changed [s] since it was installed: its main file, one of its modules, or one of its web files, if the record has them. */
        fun edited(s: Script): Boolean = s.code != code || s.modules != modules || webSums.isNotEmpty() && s.webSums != webSums
    }

    /**
     * To be called before the web files [changing] of the plugin [name] are changed in the editor. Their texts are kept in the
     * record, as they were installed, to compare with later ([compare]). Past [MAX_KEPT] together they aren't: Compare
     * downloads such a file.
     *
     * The record of a copy installed before the editor opened web files doesn't say anything of them. Nobody could change them until
     * now, so those here are the ones installed, and they are recorded as that: from then on the copy counts as edited when they
     * differ ([Origin.edited]). Throws when that can't be stored, as an update would then write over the change.
     */
    fun recordWeb(name: String, changing: Set<String>) {
        if (changing.isEmpty()) return
        val origin = origin(name) ?: return
        val sums = webOf(name, origin).ifEmpty { return }
        val web = LinkedHashMap(origin.web)
        var left = MAX_KEPT - web.values.sumOf(::utf8Size)
        for (file in changing - web.keys) {
            val text = PluginPack.web(context, name, file) ?: continue
            if (sha256Hex(text.toByteArray()) != sums[file] || utf8Size(text) > left) continue
            left -= utf8Size(text)
            web[file] = text
        }
        if (sums != origin.webSums || web != origin.web) commit(name, origin.copy(webSums = sums, web = web).text())
    }

    /** The SHA-256 of the web files that [name] was installed with, [origin]: those recorded, else those here that the code installed names ([recordWeb]). */
    private fun webOf(name: String, origin: Origin): Map<String, String> =
        origin.webSums.ifEmpty { PluginPack.webSums(context, name, origin.code) }

    /** What was installed from here under [name], if anything. [PluginUpdates] reads it too. */
    internal fun origin(name: String): Origin? = originIn(records.getString("installed:$name", null)) { ScriptRepository.get(context).byName(name) }

    /**
     * The text that your copy of [name] is compared with: its source's version. That is what was installed, unless [latest], its
     * entry in the list, is another version: then that one is downloaded. Null when it wasn't installed from here.
     */
    fun sourceCode(name: String, latest: Entry?, fetch: (Entry) -> String = { download(it) }): String? {
        val origin = origin(name) ?: return null
        if (latest == null || latest.source != origin.source || latest.stamp == origin.sha256) return origin.code
        return fetch(latest)
    }

    /**
     * What differs between your copy [s] and its source's version ([sourceCode]): in its main file, its modules and its web
     * files ([PluginModules.compare]). Of the web files, only those that differ are read or downloaded, by their SHA-256. Null when it
     * wasn't installed from here. Throws an [IOException] when a file can't be downloaded.
     */
    suspend fun compare(
        s: Script, latest: Entry?, fetch: (Entry) -> String = { download(it) }, fetchFile: (Entry, PackFile) -> String = { e, f -> download(e, f) },
    ): List<PluginModules.FileDiff>? {
        val origin = origin(s.name) ?: return null
        val code = sourceCode(s.name, latest, fetch) ?: return null
        // The version compared with, when it isn't the one installed.
        val other = latest?.takeIf { it.source == origin.source && it.stamp != origin.sha256 }
        if (other != null && !namesFilesOf(other, code)) throw IOException(mismatch(other))
        val web = other?.web?.associate { it.name to it.sha256 } ?: webOf(s.name, origin)
        val differ = (web.keys + s.webSums.keys).filter { web[it] != s.webSums[it] }.toSet()
        val theirs = if (other != null) {
            val files = PackDownload.all(other.modules + other.web.filter { it.name in differ }, here = { null }) { fetchFile(other, it) }
            PluginModules.texts(files, other.lang) + files.filterKeys(PluginPack::isWeb)
        } else origin.modules + differ.filter { it in web }.associateWith { name -> installedWeb(s.name, name, web.getValue(name), origin, latest, fetchFile) }
        val yours = differ.filter { it in s.webSums }.associateWith { PluginPack.web(context, s.name, it).orEmpty() }
        return PluginModules.compare(s.copy(web = yours), code, theirs)
    }

    /**
     * The text of the web file [file] of [name] as it was installed, with the SHA-256 [sum]: the one here, when only the `@web` line
     * no longer names it, else the one recorded ([recordWeb]), else a download, while [latest], the plugin's entry in the list, has it.
     */
    private fun installedWeb(name: String, file: String, sum: String, origin: Origin, latest: Entry?, fetch: (Entry, PackFile) -> String): String =
        PluginPack.web(context, name, file)?.takeIf { sha256Hex(it.toByteArray()) == sum }
            ?: origin.web[file]
            ?: latest?.web?.firstOrNull { it.name == file && it.sha256 == sum }?.let { fetch(latest, it) }
            ?: throw IOException("the list no longer has the $file you installed")

    /** Downloads [url], at most [max] bytes, over https only ([request]). An address that doesn't exist throws [ScriptSources.Missing]. */
    private fun get(url: String, max: Long, going: (Int) -> Unit = {}): ByteArray {
        reader?.let { read -> return read(url).also { going(it.size) } }
        val request = request(url)
        Net.client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) {
                val why = "HTTP ${resp.code} from ${request.url.host}"
                throw if (ScriptSources.missing(resp.code)) ScriptSources.Missing(why) else IOException(why)
            }
            val source = resp.body.source()
            val bytes = Buffer()
            while (bytes.size <= max) {
                val more = source.read(bytes, READ)
                if (more < 0) break
                going(more.toInt())
            }
            if (bytes.size > max) throw IOException("${request.url.encodedPath} is too large")
            return bytes.readByteArray()
        }
    }

    companion object {
        /** How many bytes of a download are read at once, at most. */
        private const val READ = 64L * 1024

        /** kolahal-scripts' name ([ScriptSources.DEFAULT]). */
        const val SOURCE = "kolahal-scripts"

        /** Reads an address in place of the network, for tests. Null: the network. */
        @androidx.annotation.VisibleForTesting
        @Volatile
        internal var reader: ((String) -> ByteArray)? = null

        /** Why a list couldn't be read, when nothing answered: the phone is offline, or the site can't be reached ([unreachable]). */
        const val UNREACHABLE = "it can't be reached"

        /** What a message says when [unreachable] is why something wasn't downloaded. */
        const val OFFLINE = "Can't reach GitHub\nCheck your internet connection"

        /** Whether [e] says that nothing answered, as when the phone is offline. An answer that is no list is another matter. */
        internal fun unreachable(e: Throwable): Boolean = when (e) {
            is java.net.UnknownHostException, is java.net.SocketException, is java.io.InterruptedIOException -> true
            else -> false
        }

        /**
         * The record [raw] of a copy ([Origin.text]), or null when there is none or it can't be read. Where it has the version
         * before too, that one while [plugin] still has it. With a change of its shaders alone both fit, and then it is
         * installed once more.
         */
        internal fun originIn(raw: String?, plugin: () -> Script? = { null }): Origin? {
            val m = fields(raw) ?: return null
            val origin = originOf(m) ?: return null
            val before = (m[BEFORE] as? Map<*, *>)?.let(::originOf) ?: return origin
            val mine = plugin() ?: return origin
            return if (before.edited(mine)) origin else before
        }

        private fun originOf(m: Map<*, *>): Origin? {
            val web = texts(m["web"])
            return Origin(
                m["sha256"]?.toString() ?: return null,
                m["code"]?.toString() ?: return null,
                m["source"]?.toString()?.let(ScriptSources::nameNow) ?: SOURCE,
                texts(m["modules"]),
                texts(m["webSums"]).ifEmpty { PluginPack.sumsOf(web) },
                web,
                UndoneUpdate.of(m),
            )
        }

        /** The stored record [raw] as its fields. */
        private fun fields(raw: String?): Map<*, *>? = raw?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() }

        /** In a record: the one of the version before ([Origin.text]). */
        private const val BEFORE = "before"

        /** The files a record has under one of its keys, [saved], text by name. */
        private fun texts(saved: Any?): Map<String, String> =
            (saved as? Map<*, *>).orEmpty().entries.associate { (name, text) -> name.toString() to text.toString() }

        /** The key of the added sources' addresses in [Stores.SCRIPT_SOURCES]. */
        private const val ADDED = "added"
        private val LOCK = Any()

        /** The index.json `format` that this Kolahal reads. */
        private const val FORMAT = 1
        private const val KEEP_MS = 60 * 60 * 1000L

        /** The largest list read. A plugin with 300 files takes about 60 KB of it, as each has its name, path, size and SHA-256. */
        private const val MAX_INDEX = 8L * 1024 * 1024

        /** The most that a record keeps of the texts of changed web files, together ([recordWeb]). */
        private const val MAX_KEPT = 256 * 1024L

        /** Whether the main file [code] names the files that the list has for [e], and no others. */
        internal fun namesFilesOf(e: Entry, code: String): Boolean =
            (ScriptMeta.shaders(code) + ScriptMeta.web(code) + PluginModules.named(code, e.lang)).toSet() == e.files.mapTo(HashSet()) { it.name }

        private fun mismatch(e: Entry) = "${e.name} doesn't match the plugin list; refresh it and try again"

        /** The text of a downloaded file of [name], from its [bytes], when its SHA-256 is the list's. [kind] is as for [download]. */
        internal fun checked(bytes: ByteArray, sha256: String, name: String, kind: String): String {
            if (sha256Hex(bytes) != sha256) throw IOException("$name doesn't match the $kind list; refresh it and try again")
            return bytes.toString(Charsets.UTF_8)
        }

        /** The repository's check allows 64 KB per script (rules.mjs's MAX_BYTES). */
        internal const val MAX_SCRIPT = 64L * 1024
        internal val SHA = Regex("^[0-9a-f]{64}$")

        /**
         * The request for [url], a list or a file of a source. It ends at a hop that isn't https, so a redirect to plain http
         * isn't followed: whoever answers there could send another list, and the code that matches it.
         */
        internal fun request(url: String): Request = Request.Builder().url(url).header("User-Agent", "Kolahal/${BuildConfig.VERSION_NAME}")
            .tag(Net.HopCheck::class.java, httpsHops)
            .build()

        private val httpsHops = Net.HopCheck { hop -> if (!hop.url.isHttps) throw IOException("plugins and shaders are only fetched over https") }

        /**
         * The files of the script [plugin]'s entry in a list, from its [kind], `shaders`, `web` or `modules` ([list]): none without
         * one. Null when Kolahal can't install them as they are written, and then the script isn't listed: a name that
         * can't be of its kind or is there twice, a file outside `scripts/<plugin>/<kind>/`, no SHA-256, or too many or
         * too large.
         */
        internal fun packFiles(plugin: String, kind: String, list: Any?): List<PackFile>? {
            if (list == null) return emptyList()
            val files = (list as? List<*> ?: return null).map { item ->
                val m = item as? Map<*, *> ?: return null
                val listed = m["name"]?.toString() ?: return null
                // The list names a module's file, as it is in its folder: forecast.lua.
                val name = if (kind == "modules") PluginPack.MODULES + listed else listed
                val known = when (kind) {
                    "web" -> PluginPack.isWeb(name)
                    "modules" -> PluginPack.isModule(name)
                    else -> PluginPack.isShader(name)
                }
                if (!known) return null
                val path = "scripts/$plugin/$kind/" + if (kind == "shaders") "$name.${ShaderCatalog.EXT}" else listed
                val size = (m["size"] as? Number)?.toLong() ?: return null
                // One on the phone may be empty, as its text can be deleted there ([PluginPack.fits]).
                if (kind == "web" && size < 1) return null
                val sha = m["sha256"]?.toString()?.lowercase()?.takeIf(SHA::matches) ?: return null
                if (m["path"] != path) return null
                PackFile(name, path, size, sha)
            }
            val sizes = files.associate { it.name to it.size }
            return files.takeIf { sizes.size == it.size && PluginPack.fits(sizes) }
        }

        /** The data files of the script [plugin]'s entry in a list ([list]), as [packFiles] reads the others: they are in its `data` folder. */
        internal fun dataFiles(plugin: String, list: Any?): List<PackFile>? {
            if (list == null) return emptyList()
            val files = (list as? List<*> ?: return null).map { item ->
                val m = item as? Map<*, *> ?: return null
                val name = m["name"]?.toString()?.takeIf(PluginDataFiles::isData) ?: return null
                val size = (m["size"] as? Number)?.toLong() ?: return null
                val sha = m["sha256"]?.toString()?.lowercase()?.takeIf(SHA::matches) ?: return null
                val path = "scripts/$plugin/${PluginDataFiles.DATA_FILES}$name"
                if (m["path"] != path) return null
                PackFile(name, path, size, sha)
            }
            val sizes = files.associate { it.name to it.size }
            return files.takeIf { sizes.size == it.size && PluginDataFiles.fits(sizes) }
        }

        /**
         * A text of a list's entry ([value]) as Kolahal shows it, or null when it is blank. A list comes
         * from outside, so the log's style marks are taken out ([StyledText.strip]): its text can't
         * make a link or a tag in Kolahal's own lines.
         */
        internal fun listText(value: Any?): String? =
            value?.toString()?.let(StyledText::strip)?.takeIf { it.isNotBlank() }
    }
}
