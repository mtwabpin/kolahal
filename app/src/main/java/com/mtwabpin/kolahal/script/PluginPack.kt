// LAST_UPDATED: [2026-12-23 Wed 16:35]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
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
 * its page's web cards. They are the plugin's: they come and go with it, and the Shaders tab doesn't list its shaders.
 * - They come from Get more plugins ([ScriptCatalog.install]) or a backup ([restore]).
 * - A folder for each plugin, by its name: a rename moves it, and a delete deletes it.
 * - Everywhere they are one map, text by name: a shader's name has no dot (`rings`), a web file's has its ending
 *   (`lesson.html`), so the two never meet.
 */
object PluginPack {
    /** How many shaders one plugin can bring, and their bytes together. One alone has [ShaderMeta.MAX_BYTES]. */
    const val MAX_SHADERS = 8
    const val MAX_SHADER_BYTES = 256 * 1024L

    /** How many web files one plugin can bring, the bytes of one, and their bytes together. */
    const val MAX_WEB = 12
    const val MAX_WEB_FILE = 64 * 1024L
    const val MAX_WEB_BYTES = 256 * 1024L

    private val SHADER = Regex("[a-z0-9][a-z0-9-]{0,39}")
    private val WEB = Regex("[a-z0-9][a-z0-9-]{0,39}\\.(html|css|js|svg)")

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

    /** The file that [name] is in. */
    private fun fileOf(name: String) = if (isWeb(name)) name else "$name.${ShaderCatalog.EXT}"

    /** Whether a plugin can bring files of these names, each with its bytes in [sizes]. */
    fun fits(sizes: Map<String, Long>): Boolean {
        val (web, shaders) = sizes.entries.partition { isWeb(it.key) }
        return shaders.size <= MAX_SHADERS && shaders.all { isShader(it.key) && it.value in 1..ShaderMeta.MAX_BYTES } &&
                shaders.sumOf { it.value } <= MAX_SHADER_BYTES &&
                web.size <= MAX_WEB && web.all { it.value in 1..MAX_WEB_FILE } && web.sumOf { it.value } <= MAX_WEB_BYTES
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
        current(root, plugin).listFiles().orEmpty().sortedBy { it.name }.mapNotNull { file ->
            val name = file.name.removeSuffix(".${ShaderCatalog.EXT}")
            if (if (name == file.name) isWeb(name) else isShader(name)) name to file.readText() else null
        }.toMap()
    }

    /**
     * Makes [files], text by name, the ones [plugin] has, together with [change], which changes the plugin itself.
     * The files are written beside the old ones first, then the folders are swapped. When any of it fails, [change]
     * too, the old ones are back as they were and the error is thrown.
     */
    fun <T> put(context: Context, plugin: String, files: Map<String, String>, change: () -> T): T =
        put(root(context), plugin, files, change)

    internal fun <T> put(root: File, plugin: String, files: Map<String, String>, change: () -> T): T = synchronized(LOCK) {
        require(files.keys.all { isShader(it) || isWeb(it) }) { "a file's name can't be used" }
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
     * What a backup keeps of [plugin]'s files: its `shaders` and its `web` files, text by name. Neither is there
     * without files of its kind.
     */
    fun saved(context: Context, plugin: String): Map<String, Map<String, String>> {
        val (web, shaders) = all(context, plugin).entries.partition { isWeb(it.key) }
        return mapOf("shaders" to shaders, "web" to web).filterValues { it.isNotEmpty() }
            .mapValues { (_, files) -> files.associate { it.key to it.value } }
    }

    /** The files a backup has for a plugin ([saved]), text by name. Null when they can't be a plugin's. */
    fun read(saved: List<Map<*, *>>): Map<String, String>? =
        saved.flatMap { it.entries }.associate { (name, text) -> name.toString() to (text as? String ?: return null) }
            .takeIf { files -> fits(files.mapValues { it.value.toByteArray().size.toLong() }) }

    /** Makes [files], read from a backup ([read]), the ones [plugin] has. False when they can't be saved. */
    fun restore(context: Context, plugin: String, files: Map<String, String>): Boolean =
        runCatching { put(context, plugin, files) {} }.isSuccess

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
