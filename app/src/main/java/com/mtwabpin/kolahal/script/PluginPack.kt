// LAST_UPDATED: [2026-12-24 Thu 13:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException

/**
 * The files a plugin brings with it: shaders (`@shaders`), for its own page and pictures, and the web files (`@web`) of
 * its page's web cards, and the modules (`@modules`) that its code takes in with `require`. They are the plugin's: they
 * come and go with it, and the Shaders tab doesn't list its shaders.
 * - They come from Get plugins ([ScriptCatalog.install]), a backup ([restore]), a file or a folder ([ScriptImport]), and
 *   modules also from you ([PluginModules]).
 * - A folder for each plugin, by its name: a rename moves it, and a delete deletes it.
 * - Everywhere they are one map, text by name: a shader's name has no dot (`rings`), a web file's has its ending
 *   (`lesson.html`), and a module's has its folder too (`modules/forecast.lua`), so the three never meet.
 */
object PluginPack {
    /** How many shaders one plugin can bring, and their bytes together. One alone has [ShaderMeta.MAX_BYTES]. */
    const val MAX_SHADERS = 8
    const val MAX_SHADER_BYTES = 256 * 1024L

    /** How many web files one plugin can bring, the bytes of one, and their bytes together. */
    const val MAX_WEB = 12
    const val MAX_WEB_FILE = 64 * 1024L
    const val MAX_WEB_BYTES = 256 * 1024L

    /** How many modules one plugin can have, the bytes of one, and their bytes together. */
    const val MAX_MODULES = 8
    const val MAX_MODULE = 64 * 1024L
    const val MAX_MODULE_BYTES = 256 * 1024L

    /** What a module's name here starts with: the folder its file is in. */
    const val MODULES = "modules/"

    private val SHADER = Regex("[a-z0-9][a-z0-9-]{0,39}")
    private val WEB = Regex("[a-z0-9][a-z0-9-]{0,39}\\.(html|css|js|svg)")
    private val MODULE = Regex("modules/[a-z0-9][a-z0-9-]{0,39}\\.(lua|js)")

    /** In the modules' folder: the SHA-256 of the main file they came with ([folderFor]). No module's name starts with a dot. */
    private const val MAIN = "modules/.main"

    /** Held while a plugin's files change. */
    private val LOCK = Any()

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

    /** The file that [name] is in. */
    private fun fileOf(name: String) = if (isWeb(name) || isModule(name)) name else "$name.${ShaderCatalog.EXT}"

    /** Whether a plugin can bring files of these names, each with its bytes in [sizes]. */
    fun fits(sizes: Map<String, Long>): Boolean {
        val (modules, others) = sizes.entries.partition { isModule(it.key) }
        val (web, shaders) = others.partition { isWeb(it.key) }
        return shaders.size <= MAX_SHADERS && shaders.all { isShader(it.key) && it.value in 1..ShaderMeta.MAX_BYTES } &&
                shaders.sumOf { it.value } <= MAX_SHADER_BYTES &&
                web.size <= MAX_WEB && web.all { it.value in 1..MAX_WEB_FILE } && web.sumOf { it.value } <= MAX_WEB_BYTES &&
                // A module may be empty: one you just added is.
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

    private fun read(context: Context, plugin: String, name: String): String? =
        if (!ScriptNames.NAME.matches(plugin)) null
        else runCatching { File(current(root(context), plugin), fileOf(name)).takeIf { it.isFile }?.readText() }.getOrNull()

    /**
     * The modules that [plugin]'s main file [code] names, text by name (`forecast`), in its order. One whose file isn't
     * there is left out. Empty, with nothing read, for a plugin without an `@modules` line.
     * - Only files of the plugin's language [lang] count, and only those the line names.
     * - It takes no lock, as the script list is read inside a step of the database, which [put]'s change waits for. While
     *   [put] is at work it reads the files that belong to [code] ([folderFor]).
     */
    fun modules(context: Context, plugin: String, code: String, lang: ScriptLang): Map<String, String> =
        modules(root(context), plugin, code, lang)

    internal fun modules(root: File, plugin: String, code: String, lang: ScriptLang): Map<String, String> {
        val names = ScriptMeta.parse(code).modules
        if (names.isEmpty() || !ScriptNames.NAME.matches(plugin)) return emptyMap()
        val folder = folderFor(root, plugin, code)
        return names.mapNotNull { name ->
            runCatching { File(folder, moduleFile(name, lang)).takeIf { it.isFile }?.readText() }.getOrNull()?.let { name to it }
        }.toMap()
    }

    /**
     * The folder with the files that belong to the main file [code] of [plugin]. It is [current], but for the moments in
     * which [put] has swapped the folders and the new code isn't stored yet: the new folder names another main file then,
     * and the old one is still beside it.
     */
    private fun folderFor(root: File, plugin: String, code: String): File {
        val dir = current(root, plugin)
        val old = old(root, plugin)
        if (dir == old || !old.exists()) return dir
        val main = runCatching { File(dir, MAIN).readText() }.getOrNull() ?: return dir
        return if (main == hashOf(code)) dir else old
    }

    private fun hashOf(code: String) = sha256Hex(code.toByteArray())

    /**
     * Makes the folders whole again when the process ended inside [put], so that the modules are those of the code stored
     * ([code], read once no other change is at work). Called at the start, before anything changes the files.
     */
    fun settle(context: Context, plugin: String, code: () -> String?) = settle(root(context), plugin, code)

    internal fun settle(root: File, plugin: String, code: () -> String?): Unit = synchronized(LOCK) {
        if (!old(root, plugin).exists()) return
        mend(root, plugin)
        val old = old(root, plugin)
        if (!old.exists()) return
        val dir = File(root, plugin)
        if (folderFor(root, plugin, code() ?: return) == old) {
            dir.deleteRecursively()
            old.renameTo(dir)
        } else old.deleteRecursively()
    }

    /**
     * The folder [plugin]'s files are in now: its own, or the one [put] had set aside when its process ended between the
     * two renames. Every process reads by it, and none moves a folder for it, as [put] may be at work in another one.
     */
    private fun current(root: File, plugin: String): File {
        val dir = File(root, plugin)
        return if (dir.exists()) dir else old(root, plugin).takeIf { it.exists() } ?: dir
    }

    /** Where [put] sets [plugin]'s files aside. No plugin's name has a dot. */
    private fun old(root: File, plugin: String) = File(root, "$plugin.old")

    /** Puts back what an interrupted [put] left aside, before the folders change. */
    private fun mend(root: File, plugin: String) {
        val dir = File(root, plugin)
        current(root, plugin).takeIf { it != dir }?.renameTo(dir)
    }

    /** The text of each file [plugin] brought, by name. */
    fun all(context: Context, plugin: String): Map<String, String> = all(root(context), plugin)

    internal fun all(root: File, plugin: String): Map<String, String> = synchronized(LOCK) {
        val folder = current(root, plugin)
        val modules = File(folder, MODULES).listFiles().orEmpty().sortedBy { it.name }
            .filter { isModule(MODULES + it.name) }.associate { MODULES + it.name to it.readText() }
        folder.listFiles().orEmpty().sortedBy { it.name }.mapNotNull { file ->
            val name = file.name.removeSuffix(".${ShaderCatalog.EXT}")
            if (if (name == file.name) isWeb(name) else isShader(name)) name to file.readText() else null
        }.toMap() + modules
    }

    /**
     * Makes [files], text by name, the ones [plugin] has, together with [change], which changes the plugin itself.
     * The files are written beside the old ones first, then the folders are swapped. When any of it fails, [change]
     * too, the old ones are back as they were and the error is thrown.
     *
     * [main]: the plugin's code once [change] is done. It is noted beside the modules, so a run in another process that
     * reads in between never gets the modules of one version with the main file of the other ([modules]).
     */
    fun <T> put(context: Context, plugin: String, files: Map<String, String>, main: String?, change: () -> T): T =
        put(root(context), plugin, files, main, change)

    fun <T> put(context: Context, plugin: String, files: Map<String, String>, change: () -> T): T =
        put(root(context), plugin, files, null, change)

    internal fun <T> put(root: File, plugin: String, files: Map<String, String>, change: () -> T): T =
        put(root, plugin, files, null, change)

    internal fun <T> put(root: File, plugin: String, files: Map<String, String>, main: String?, change: () -> T): T = synchronized(LOCK) {
        require(files.keys.all { isShader(it) || isWeb(it) || isModule(it) }) { "a file's name can't be used" }
        val dir = File(root, plugin)
        mend(root, plugin)
        if (files.isEmpty() && !dir.exists()) return change()
        val same = runCatching { files == all(root, plugin) }.getOrDefault(false)
        val new = File(root, "$plugin.new")
        val old = old(root, plugin)
        new.deleteRecursively()
        old.deleteRecursively()
        var placed = false
        try {
            if (files.isNotEmpty()) {
                if (!new.mkdirs()) throw IOException(FAILED)
                // Also over a version that had modules: a run of that one needs to know that these files aren't its own.
                if (files.keys.any(::isModule) || File(dir, MODULES).exists()) {
                    if (!File(new, MODULES).mkdir()) throw IOException(FAILED)
                    main?.let { File(new, MAIN).writeText(hashOf(it)) }
                }
                for ((name, text) in files) File(new, fileOf(name)).writeText(text)
            }
            if (dir.exists() && !dir.renameTo(old)) throw IOException(FAILED)
            if (files.isNotEmpty()) {
                if (!new.renameTo(dir)) throw IOException(FAILED)
                placed = true
            }
            change()
        } catch (e: Throwable) {
            if (placed) dir.deleteRecursively()
            if (old.exists()) old.renameTo(dir)
            throw e
        } finally {
            new.deleteRecursively()
            old.deleteRecursively()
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
    internal fun sizes(files: Map<String, String>): Map<String, Long> = files.mapValues { it.value.toByteArray().size.toLong() }

    /**
     * Makes [files], shaders and web files from a backup ([read]) or a zip, the ones [plugin] has. Its modules stay: they came
     * in with its code ([ScriptImport]). False when they can't be saved.
     */
    fun restore(context: Context, plugin: String, files: Map<String, String>): Boolean =
        runCatching { synchronized(LOCK) { put(context, plugin, files + modulesOf(context, plugin)) {} } }.isSuccess

    /** The modules among the files of [plugin] ([all]), named in its `@modules` line or not. */
    fun modulesOf(context: Context, plugin: String): Map<String, String> = all(context, plugin).filterKeys(::isModule)

    /** The plugin [from] is now called [to]. */
    fun rename(context: Context, from: String, to: String): Unit = synchronized(LOCK) {
        delete(context, to)
        mend(root(context), from)
        dir(context, from).takeIf { it.exists() }?.renameTo(dir(context, to))
        changed(to)
    }

    /** [plugin] was deleted. */
    fun delete(context: Context, plugin: String): Unit = synchronized(LOCK) {
        dir(context, plugin).deleteRecursively()
        old(root(context), plugin).deleteRecursively()
    }

    private const val FAILED = "the plugin's files can't be saved"
}
