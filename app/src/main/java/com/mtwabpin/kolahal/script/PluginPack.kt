// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.data.utf8Size
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * The files a plugin brings with it: shaders (`@shaders`), for its own page and pictures, and the web files (`@web`) of
 * its page's web cards, and the modules (`@modules`) that its code takes in with `require`. They are the plugin's: they
 * come and go with it, and the Shaders tab doesn't list its shaders.
 * - They come from Get plugins ([ScriptCatalog.install]), a backup ([restore]), a file or a folder ([ScriptImport]), and
 *   modules also from you ([PluginModules]). The plugin editor changes the text of modules and web files.
 * - A folder for each plugin, by its name: a [rename] moves it, and a delete deletes it.
 * - Everywhere they are one map, text by name: a shader's name has no dot (`rings`), a web file's has its ending
 *   (`lesson.html`), and a module's has its folder too (`modules/forecast.lua`), so the three never meet.
 */
object PluginPack {
    /** How many shaders one plugin can bring, and their bytes together. One alone has [ShaderMeta.MAX_BYTES]. */
    const val MAX_SHADERS = 8
    const val MAX_SHADER_BYTES = 256 * 1024L

    /**
     * The bytes of one web file, and of a plugin's web files together. How many there are has no limit. These are only a guard
     * against a damaged or hostile list, zip or backup: a course of 300 lessons takes 1 or 2 MB.
     */
    const val MAX_WEB_FILE = 1024 * 1024L
    const val MAX_WEB_BYTES = 16 * 1024 * 1024L

    /** How many modules one plugin can have, the bytes of one, and their bytes together. */
    const val MAX_MODULES = 8
    const val MAX_MODULE = 64 * 1024L
    const val MAX_MODULE_BYTES = 256 * 1024L

    /** What a module's name here starts with: the folder its file is in. */
    const val MODULES = "modules/"

    /** The folder of a web file in the repository and in a zip. Its name here is without it. */
    const val WEB_FILES = "web/"

    private val SHADER = Regex("[a-z0-9][a-z0-9-]{0,39}")
    private val WEB = Regex("[a-z0-9][a-z0-9-]{0,39}\\.(html|css|js|svg)")
    private val MODULE = Regex("modules/[a-z0-9][a-z0-9-]{0,39}\\.(lua|js)")

    /**
     * In the modules' folder: the id of this version of the files, another one at each [replace]. The database has the id of
     * the version that belongs to the code stored ([note]). Under it a line for each module, its SHA-256 and its name, so that
     * a reader knows whether what it read is of this version. No module's name starts with a dot.
     */
    private const val VERSION = "modules/.version"

    /**
     * In the folder: a line for each web file, its SHA-256 and its name. With it a plugin's row, read at each change of the list
     * and for each run, tells one version of the web files from another without reading them ([webSums]). A folder that an
     * older Kolahal wrote gets it at the start ([keepSums]).
     */
    private const val WEB_SUMS = ".web"

    /** How often [modules] reads again when the files changed under it, and how long it waits before. A swap of the folders takes less, and one update rarely follows another. */
    private const val READS = 60
    private const val READ_AGAIN_MS = 5L

    /** Held while a plugin's files change. */
    private val LOCK = Any()

    /** Runs [block] with no other change to any plugin's files in between: for one that reads them and writes what comes of it. */
    fun <T> holding(block: () -> T): T = synchronized(LOCK) { block() }

    private val _versions = MutableStateFlow(emptyMap<String, Int>())

    /**
     * How often each plugin's files changed in this process, by its name: a card that shows one reads it again then. Files
     * change in the main process alone, where the cards are. The other processes read a file each time they need it.
     * A delete, or a rename for the old name, counts nothing: a page still open then keeps what it shows, as its files are gone.
     */
    val versions: StateFlow<Map<String, Int>> = _versions.asStateFlow()

    private fun changed(plugin: String) = _versions.update { it + (plugin to (it[plugin] ?: 0) + 1) }

    /** The folder's name is from when plugins brought only shaders. */
    private fun root(context: Context) = File(context.filesDir, "plugin-shaders")

    /** The folder of [plugin]'s files. */
    fun dir(context: Context, plugin: String) = File(root(context), plugin)

    /** Whether a plugin's shader can be called [name]. Checked before a name from outside is part of a path. */
    fun isShader(name: String): Boolean = SHADER.matches(name)

    /** Whether a plugin's web file can be called [name], as [isShader]. */
    fun isWeb(name: String): Boolean = WEB.matches(name)

    /** Whether a module can be called [name], as `@modules` and `require` write it: a web file's name without its ending. */
    fun isModuleName(name: String): Boolean = SHADER.matches(name)

    /** Whether [name] is a module's here: its folder, its name and its language's ending ([moduleFile]). As [isShader]. */
    fun isModule(name: String): Boolean = MODULE.matches(name)

    /** What the module [name] of a plugin in [lang] is called here: `modules/forecast.lua`. */
    fun moduleFile(name: String, lang: ScriptLang): String = "$MODULES$name.${lang.ext}"

    /**
     * What the plugin editor's file [name], of a plugin in [lang], is called here. The editor has a module by its bare name
     * (`forecast`) and a web file as it is here (`lesson.html`), which always has a dot, and a module's name never has one.
     */
    fun editorFile(name: String, lang: ScriptLang): String = if (isWeb(name)) name else moduleFile(name, lang)

    /** The file that [name] is in. */
    private fun fileOf(name: String) = if (isWeb(name) || isModule(name)) name else "$name.${ShaderCatalog.EXT}"

    /** Whether a plugin can bring files of these names, each with its bytes in [sizes]. */
    fun fits(sizes: Map<String, Long>): Boolean {
        val (modules, others) = sizes.entries.partition { isModule(it.key) }
        val (web, shaders) = others.partition { isWeb(it.key) }
        return shaders.size <= MAX_SHADERS && shaders.all { isShader(it.key) && it.value in 1..ShaderMeta.MAX_BYTES } &&
                shaders.sumOf { it.value } <= MAX_SHADER_BYTES &&
                // A web file may be empty: you can take all of its text out in the editor.
                web.all { it.value in 0..MAX_WEB_FILE } && web.sumOf { it.value } <= MAX_WEB_BYTES &&
                // So may a module: one you just added is.
                modules.size <= MAX_MODULES && modules.all { it.value in 0..MAX_MODULE } && modules.sumOf { it.value } <= MAX_MODULE_BYTES
    }

    /** The code of the shader that [plugin] calls [name]: its own, else one of the Shaders tab's. Null for none. */
    fun shader(context: Context, plugin: String, name: String): String? {
        // The Shaders tab takes a few names more than a plugin's own shader can have.
        if (ShaderCatalog.nameOf("$name.${ShaderCatalog.EXT}") != name) return null
        return (if (isShader(name)) read(context, plugin, name) else null) ?: Shaders.sourceAnywhere(context, name)
    }

    /** The text of [plugin]'s web file [name], or null for none. */
    fun web(context: Context, plugin: String, name: String): String? =
        if (isWeb(name)) read(context, plugin, name) else null

    /** The text of [plugin]'s file [name], of any kind, or null for none. */
    fun text(context: Context, plugin: String, name: String): String? =
        if (isShader(name) || isWeb(name) || isModule(name)) read(context, plugin, name) else null

    /** Whether [plugin] has the file [name], of any kind. It isn't read. */
    fun has(context: Context, plugin: String, name: String): Boolean =
        (isShader(name) || isWeb(name) || isModule(name)) && file(context, plugin, name) != null

    private fun read(context: Context, plugin: String, name: String): String? =
        runCatching { file(context, plugin, name)?.readText() }.getOrNull()

    private fun file(context: Context, plugin: String, name: String): File? =
        if (!ScriptNames.NAME.matches(plugin)) null
        else File(current(root(context), plugin), fileOf(name)).takeIf { it.isFile }

    /**
     * The modules that [plugin]'s main file [code] names, text by name (`forecast`), in its order. One whose file isn't
     * there is left out. Empty, with nothing read, for a plugin without an `@modules` line.
     * - Only files of the plugin's language [lang] count, and only those the line names.
     * - It takes no lock, as the script list is read inside a step of the database, which [replace]'s change waits for. While
     *   [replace] is at work it reads the files that belong to the code stored ([folderFor]), all of one version: when they
     *   change while they are read, it reads them again. A file that isn't as its version has it counts as missing.
     */
    fun modules(context: Context, plugin: String, code: String, lang: ScriptLang): Map<String, String> =
        modules(root(context), plugin, code, lang) { stored(context, plugin) }

    internal fun modules(root: File, plugin: String, code: String, lang: ScriptLang, stored: () -> String? = { null }): Map<String, String> {
        val names = ScriptMeta.parse(code).modules
        if (names.isEmpty() || !ScriptNames.NAME.matches(plugin)) return emptyMap()
        var found = emptyMap<String, String>()
        repeat(READS) { read ->
            if (read > 0) Thread.sleep(READ_AGAIN_MS)
            val folder = folderFor(root, plugin, stored)
            val version = versionOf(folder)
            val texts = names.mapNotNull { name ->
                runCatching { File(folder, moduleFile(name, lang)).takeIf { it.isFile }?.readText() }.getOrNull()?.let { name to it }
            }.toMap()
            // No modules at all, and not because the folder was moved a moment ago.
            if (version == null && folderFor(root, plugin, stored) == folder && versionOf(folder) == null) return emptyMap()
            val sums = version?.sums.orEmpty()
            found = texts.filter { (name, text) -> sums[moduleFile(name, lang)] == sha256Hex(text.toByteArray()) }
            if (version != null && names.all { it in found || moduleFile(it, lang) !in sums }) return found
            // Nothing changed meanwhile: a file is damaged, and reading it again wouldn't help.
            if (version != null && folderFor(root, plugin, stored) == folder && versionOf(folder)?.id == version.id) return found
        }
        return found
    }

    /**
     * The web files that [plugin]'s main file [code] names, text by name (`lesson.html`), in its order. One whose file isn't
     * there is left out. Empty, with nothing read, for a plugin without an `@web` line. It reads them all, which may be several
     * MB: for the editor. What only compares them has [webSums].
     *
     * It takes no lock, as [modules]. Only files that come with modules have a version, so it looks at the folder: when that
     * is another one after the files were read, [replace] was at work, and it reads them again.
     */
    fun webFiles(context: Context, plugin: String, code: String): Map<String, String> =
        webFiles(root(context), plugin, code) { stored(context, plugin) }

    internal fun webFiles(root: File, plugin: String, code: String, stored: () -> String? = { null }): Map<String, String> =
        ofWeb(root, plugin, code, stored) { folder, names ->
            names.mapNotNull { name -> runCatching { File(folder, name).takeIf { it.isFile }?.readText() }.getOrNull()?.let { name to it } }.toMap()
        }

    /** The SHA-256 of each web file that [plugin]'s main file [code] names, by its name, as [webFiles]. Only [WEB_SUMS] is read, not the files. */
    fun webSums(context: Context, plugin: String, code: String): Map<String, String> =
        webSums(root(context), plugin, code) { stored(context, plugin) }

    internal fun webSums(root: File, plugin: String, code: String, stored: () -> String? = { null }): Map<String, String> =
        ofWeb(root, plugin, code, stored) { folder, names ->
            val sums = sumsIn(folder)
            names.mapNotNull { name -> sums[name]?.let { name to it } }.toMap()
        }

    /** The SHA-256 of each web file among [files], by its name. */
    fun sumsOf(files: Map<String, String>): Map<String, String> =
        files.filterKeys(::isWeb).mapValues { sha256Hex(it.value.toByteArray()) }

    /** The SHA-256 of each web file in [folder]: as [WEB_SUMS] has them, else from the files, until the next start has written it ([keepSums]). */
    private fun sumsIn(folder: File): Map<String, String> =
        runCatching { sums(File(folder, WEB_SUMS).readLines()) }.getOrNull()
            ?: sumsOf(folder.list().orEmpty().filter(::isWeb).mapNotNull { name -> runCatching { name to File(folder, name).readText() }.getOrNull() }.toMap())

    /** What [read] gives of the web files that [code] names, from the folder they are in. */
    private fun ofWeb(
        root: File, plugin: String, code: String, stored: () -> String?, read: (folder: File, names: List<String>) -> Map<String, String>,
    ): Map<String, String> {
        val names = ScriptMeta.parse(code).web
        if (names.isEmpty() || !ScriptNames.NAME.matches(plugin)) return emptyMap()
        fun now() = folderFor(root, plugin, stored).let { it to it.lastModified() }
        var found = emptyMap<String, String>()
        repeat(READS) { tried ->
            if (tried > 0) Thread.sleep(READ_AGAIN_MS)
            val before = now()
            found = read(before.first, names)
            if (now() == before) return found
        }
        return found
    }

    /** What [VERSION] says: the version's [id], and each module's SHA-256. */
    private class Version(val id: String, val sums: Map<String, String>) {
        fun text() = (listOf(id) + lines(sums)).joinToString("\n")
    }

    /** A line for each file of [sums], its SHA-256 and its name, as [VERSION] and [WEB_SUMS] have them. */
    private fun lines(sums: Map<String, String>): List<String> = sums.map { (name, sum) -> "$sum $name" }

    private fun sums(lines: List<String>): Map<String, String> = lines.associate { it.substringAfter(' ') to it.substringBefore(' ') }

    /** The version of the files in [folder]. Null for files without modules. */
    private fun versionOf(folder: File): Version? = runCatching { File(folder, VERSION).readLines() }.getOrNull()?.takeIf { it.isNotEmpty() }
        ?.let { lines -> Version(lines.first(), sums(lines.drop(1))) }

    /**
     * The folder with the files that belong to [plugin]'s code as it is stored. It is [current], but while the old folder is
     * still beside it: [replace] is at work then, or was when Kolahal ended. The new files count once the database has their
     * version ([stored]), which is written in one step with the code. Until then the old ones do: nobody has agreed to the new
     * ones yet, also when only a module differs.
     */
    private fun folderFor(root: File, plugin: String, stored: () -> String?): File {
        val dir = current(root, plugin)
        val old = old(root, plugin)
        if (dir == old || !old.exists()) return dir
        // Files without a version have no modules, neither these nor the old ones.
        val version = versionOf(dir) ?: return dir
        return if (version.id == stored()) dir else old
    }

    /** The version of [plugin]'s files that belongs to its code as it is stored, for those with modules. A change of them is another one. */
    internal fun stored(context: Context, plugin: String): String? = KvStore(context, Stores.PLUGIN_FILES).get(plugin)

    /** The version of [plugin]'s files on the phone. Null for files without modules, or without files. */
    internal fun versionHere(context: Context, plugin: String): String? = versionOf(current(root(context), plugin))?.id

    /**
     * Stores the [version] that [replace] gives its change as that of [plugin]'s files. For the same step of the database that
     * stores the plugin's code: from then on the new files count. Without a version, for files without modules, nothing.
     */
    fun note(context: Context, plugin: String, version: String) {
        if (version.isNotEmpty()) KvStore(context, Stores.PLUGIN_FILES).set(plugin, version)
    }

    /**
     * Makes the folders whole again when the process ended inside [replace] or [rename], and writes the [WEB_SUMS] that are missing.
     * Called at the start, before anything changes the files, with the [names] of the plugins there are.
     */
    fun settle(context: Context, names: Set<String>) = settle(root(context), names) { stored(context, it) }

    internal fun settle(root: File, names: Set<String>, stored: (String) -> String?) {
        synchronized(LOCK) {
            val found = root.list().orEmpty()
            found.filter { it.endsWith(FROM) }.forEach {
                // The rename was stored, or it wasn't: then the files are where they belong.
                if (it.removeSuffix(FROM) in names) finishRename(root, it.removeSuffix(FROM)) else File(root, it).delete()
            }
            found.filter { it.endsWith(OLD) }.map { it.removeSuffix(OLD) }.forEach { plugin -> settle(root, plugin) { stored(plugin) } }
        }
        for (plugin in names) keepSums(root, plugin)
    }

    /**
     * Writes the [WEB_SUMS] of [plugin]'s web files where it is missing, as in a folder that an older Kolahal wrote. Else each read of
     * the plugin's row would read them all. No file changes meanwhile, as [replace] waits for the lock. A reader, which takes none,
     * finds all of it or nothing. When a file can't be read, or there is no room, nothing is written: the next start tries again.
     */
    private fun keepSums(root: File, plugin: String): Unit = synchronized(LOCK) {
        if (!ScriptNames.NAME.matches(plugin)) return
        val folder = current(root, plugin)
        val sums = File(folder, WEB_SUMS)
        if (sums.exists()) return
        val web = folder.list().orEmpty().filter(::isWeb)
        if (web.isEmpty()) return
        val made = File(folder, "$WEB_SUMS.new")
        try {
            made.writeText(lines(sumsOf(web.associateWith { File(folder, it).readText() })).joinToString("\n"))
            made.renameTo(sums)
        } catch (_: IOException) {
            // The rows are read from the files, as before.
        } finally {
            made.delete()
        }
    }

    internal fun settle(root: File, plugin: String, stored: () -> String?): Unit = synchronized(LOCK) {
        finishRename(root, plugin)
        val dir = File(root, plugin)
        val old = old(root, plugin)
        if (!old.exists()) return
        if (dir.exists() && folderFor(root, plugin, stored) == dir) return remove(root, plugin, old)
        if (dir.exists()) remove(root, plugin, dir)
        old.renameTo(dir)
    }

    /** Deletes [folder], one of [plugin]'s. It is out of the way at once, so no reader finds half of it. */
    private fun remove(root: File, plugin: String, folder: File) {
        val gone = File(root, "$plugin.gone")
        gone.deleteRecursively()
        if (!folder.renameTo(gone)) folder.deleteRecursively()
        gone.deleteRecursively()
    }

    /**
     * The folder [plugin]'s files are in now: its own, or the one [replace] had set aside when its process ended between the
     * two renames. Every process reads by it, and none moves a folder for it, as [replace] may be at work in another one.
     */
    private fun current(root: File, plugin: String): File {
        val home = homeOf(root, plugin)
        val dir = File(root, home)
        // Moved in this moment, it is under its own name.
        return if (dir.exists()) dir else old(root, home).takeIf { it.exists() } ?: File(root, plugin)
    }

    /** The name of the folder [plugin]'s files are in: its own, or the one it had before a [rename] that isn't finished. */
    private fun homeOf(root: File, plugin: String): String {
        if (File(root, plugin).exists() || old(root, plugin).exists()) return plugin
        return runCatching { File(root, plugin + FROM).takeIf { it.exists() }?.readText() }.getOrNull()?.takeIf(ScriptNames.NAME::matches) ?: plugin
    }

    /** Where [replace] sets [plugin]'s files aside. No plugin's name has a dot. */
    private fun old(root: File, plugin: String) = File(root, plugin + OLD)

    /** The text of each file [plugin] brought, by name. Without its web files, which may be several MB, with [web] false. */
    fun all(context: Context, plugin: String, web: Boolean = true): Map<String, String> = all(root(context), plugin, web)

    internal fun all(root: File, plugin: String, web: Boolean = true): Map<String, String> = synchronized(LOCK) {
        files(root, plugin).filter { web || !isWeb(it.first) }.associate { (name, file) -> name to file.readText() }
    }

    /** The names of the files that [plugin] brought, in the order of [all]. None is read. */
    fun names(context: Context, plugin: String): List<String> = synchronized(LOCK) { files(root(context), plugin).map { it.first } }

    /** Each file of [plugin], with its name. The modules come last. */
    private fun files(root: File, plugin: String): List<Pair<String, File>> {
        val folder = current(root, plugin)
        val modules = File(folder, MODULES).listFiles().orEmpty().sortedBy { it.name }.map { MODULES + it.name to it }.filter { isModule(it.first) }
        return folder.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { file ->
            val name = file.name.removeSuffix(".${ShaderCatalog.EXT}")
            if (if (name == file.name) isWeb(name) else isShader(name)) name to file else null
        } + modules
    }

    /**
     * Makes [files], text by name, the ones [plugin] has, together with [change], which stores the plugin's code.
     * The files are written beside the old ones first, then the folders are swapped. When any of it fails, [change]
     * too, the old ones are back as they were and the error is thrown.
     *
     * [change] gets the version of the files, and hands it to [note] in the step of the database that stores the code. It is
     * empty for files without modules. The code and its modules are then of one version at every moment, for a run in another
     * process and also when Kolahal is ended in between.
     */
    fun <T> replace(context: Context, plugin: String, files: Map<String, String>, change: (version: String) -> T): T =
        replace(root(context), plugin, files, { stored(context, plugin) }, change)

    /** [replace], for files that change without the plugin's code. */
    fun <T> put(context: Context, plugin: String, files: Map<String, String>, change: () -> T): T =
        replace(context, plugin, files) { version -> change().also { note(context, plugin, version) } }

    internal fun <T> put(root: File, plugin: String, files: Map<String, String>, change: () -> T): T =
        replace(root, plugin, files, { null }) { change() }

    internal fun <T> replace(root: File, plugin: String, files: Map<String, String>, stored: () -> String?, change: (version: String) -> T): T = synchronized(LOCK) {
        require(files.keys.all { isShader(it) || isWeb(it) || isModule(it) }) { "a file's name can't be used" }
        settle(root, plugin, stored)
        val dir = File(root, plugin)
        // Its files are still under the name it had, and can't be moved.
        if (homeOf(root, plugin) != plugin) throw IOException(FAILED)
        if (files.isEmpty() && !dir.exists()) return change("")
        val webSums = sumsOf(files)
        val same = runCatching { webSums == sumsIn(current(root, plugin)) && files.filterKeys { !isWeb(it) } == all(root, plugin, web = false) }.getOrDefault(false)
        val new = File(root, "$plugin.new")
        val old = old(root, plugin)
        new.deleteRecursively()
        // Also over a version that had modules, and with no file at all: the folder says then that the old ones don't count.
        val marked = files.keys.any(::isModule) || File(dir, MODULES).exists()
        val version = if (marked) UUID.randomUUID().toString() else ""
        var placed = false
        var undone = false
        try {
            if (files.isNotEmpty() || marked) {
                if (!new.mkdirs()) throw IOException(FAILED)
                if (marked) {
                    if (!File(new, MODULES).mkdir()) throw IOException(FAILED)
                    val sums = files.filterKeys(::isModule).mapValues { sha256Hex(it.value.toByteArray()) }
                    File(new, VERSION).writeText(Version(version, sums).text())
                }
                if (webSums.isNotEmpty()) File(new, WEB_SUMS).writeText(lines(webSums).joinToString("\n"))
                for ((name, text) in files) File(new, fileOf(name)).writeText(text)
            }
            if (dir.exists() && !dir.renameTo(old)) throw IOException(FAILED)
            if (new.exists()) {
                if (!new.renameTo(dir)) throw IOException(FAILED)
                placed = true
            }
            change(version)
        } catch (e: Throwable) {
            // The database is asked: an error after the code was stored doesn't take its files back.
            undone = !marked || runCatching { stored() }.getOrNull() != version
            if (undone) {
                if (placed) remove(root, plugin, dir)
                if (old.exists()) old.renameTo(dir)
            }
            throw e
        } finally {
            new.deleteRecursively()
            if (!undone) {
                if (old.exists()) remove(root, plugin, old)
                if (files.isEmpty()) remove(root, plugin, dir)
            }
            // Also when it failed: the new files were there for a moment, and a card may have read them.
            if (!same) changed(plugin)
        }
    }

    /**
     * What a backup keeps of [plugin]'s files: its `shaders`, its `web` files and its `modules` (`forecast.lua`), text by
     * name. None of them is there without files of its kind.
     */
    fun saved(context: Context, plugin: String): Map<String, Map<String, String>> {
        val (modules, others) = all(context, plugin).entries.partition { isModule(it.key) }
        val (web, shaders) = others.partition { isWeb(it.key) }
        return mapOf("shaders" to shaders, "web" to web, "modules" to modules).filterValues { it.isNotEmpty() }
            .mapValues { (_, files) -> files.associate { it.key.removePrefix(MODULES) to it.value } }
    }

    /** The shaders and web files a backup has for a plugin ([saved]), text by name. Null when they can't be a plugin's. */
    fun read(saved: List<Map<*, *>>): Map<String, String>? =
        saved.flatMap { it.entries }.associate { (name, text) -> name.toString() to (text as? String ?: return null) }
            .takeIf { files -> files.keys.none(::isModule) && fits(sizes(files)) }

    /** The `modules` a backup has for a plugin ([saved]), text by name as here. Null when they can't be a plugin's. */
    fun readModules(saved: Map<*, *>): Map<String, String>? =
        saved.entries.associate { (name, text) -> MODULES + name to (text as? String ?: return null) }
            .takeIf { files -> files.keys.all(::isModule) && fits(sizes(files)) }

    /** The bytes of each of [files], for [fits]. */
    internal fun sizes(files: Map<String, String>): Map<String, Long> = files.mapValues { utf8Size(it.value) }

    /**
     * Makes [files], shaders and web files from a backup ([read]) or a zip, the ones [plugin] has. Its modules stay: they came
     * in with its code ([ScriptImport]). False when they can't be saved.
     */
    fun restore(context: Context, plugin: String, files: Map<String, String>): Boolean =
        runCatching { synchronized(LOCK) { put(context, plugin, files + modulesOf(context, plugin)) {} } }.isSuccess

    /** The modules among the files of [plugin] ([all]), named in its `@modules` line or not. */
    fun modulesOf(context: Context, plugin: String): Map<String, String> = all(context, plugin, web = false).filterKeys(::isModule)

    /** The files among those of [plugin] ([all]) that its editor changes, its modules and web files, named in the main file or not. */
    fun editable(context: Context, plugin: String): Map<String, String> = all(context, plugin).filterKeys { isModule(it) || isWeb(it) }

    /**
     * The plugin [from] is called [to] from now on, which [change] stores: that one step of the database and nothing else.
     * Before it, a note says that the files of [to] are in the folder of [from]. So they are found at every moment, also when
     * Kolahal ends before the folder has its new name, or can't rename it: that is done later then ([finishRename]).
     */
    fun rename(context: Context, from: String, to: String, change: () -> Unit) =
        rename(root(context), from, to, { stored(context, from) }, change)

    internal fun rename(root: File, from: String, to: String, stored: () -> String?, change: () -> Unit): Unit = synchronized(LOCK) {
        settle(root, from, stored)
        val home = homeOf(root, from)
        // Named back before its folder was moved, it is where it belongs.
        if (home != to) clear(root, to)
        val note = File(root, to + FROM)
        if (home != to && File(root, home).exists()) note.writeText(home)
        try {
            change()
        } catch (e: Throwable) {
            note.delete()
            throw e
        }
        File(root, from + FROM).delete()
        finishRename(root, to)
        changed(to)
    }

    /** Gives [plugin] the folder it still has under the name it had before, if any ([rename]). */
    private fun finishRename(root: File, plugin: String) {
        val note = File(root, plugin + FROM)
        if (!note.exists()) return
        val home = homeOf(root, plugin)
        if (home == plugin || !File(root, home).exists() || File(root, home).renameTo(File(root, plugin))) note.delete()
    }

    /**
     * Makes the name [plugin] free for one that is created: files left under it aren't its own. Those of a plugin that had the
     * name and couldn't be moved yet are moved now. Throws when they can't be.
     */
    fun free(context: Context, plugin: String) = free(root(context), plugin)

    internal fun free(root: File, plugin: String): Unit = synchronized(LOCK) {
        for (note in root.list().orEmpty().filter { it.endsWith(FROM) }) {
            val moved = note.removeSuffix(FROM)
            if (moved == plugin || homeOf(root, moved) != plugin || !File(root, plugin).exists()) continue
            finishRename(root, moved)
            if (File(root, plugin).exists()) throw IOException(FAILED)
        }
        clear(root, plugin)
    }

    /** Deletes what is under the name [plugin]. */
    private fun clear(root: File, plugin: String) {
        for (name in listOf(plugin, plugin + OLD, plugin + FROM)) File(root, name).takeIf { it.exists() }?.let { remove(root, plugin, it) }
    }

    /** [plugin] was deleted. */
    fun delete(context: Context, plugin: String): Unit = synchronized(LOCK) {
        val root = root(context)
        val home = homeOf(root, plugin)
        if (home != plugin) remove(root, plugin, File(root, home))
        clear(root, plugin)
        KvStore(context, Stores.PLUGIN_FILES).set(plugin, null)
    }

    /** "weather.from": the name that the plugin weather had, while its files are still in the folder by that name ([rename]). */
    private const val FROM = ".from"
    private const val OLD = ".old"

    private const val FAILED = "the plugin's files can't be saved"
}
