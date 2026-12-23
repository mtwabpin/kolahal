// LAST_UPDATED: [2026-12-23 Wed 10:37]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.Shaders
import java.io.File
import java.io.IOException

/**
 * The shaders a plugin brings with it (`@shaders`), for its own page and pictures. They are the plugin's: they come and
 * go with it, and the Shaders tab doesn't list them.
 * - They come from Get more plugins ([ScriptCatalog.install]) or a backup ([restore]).
 * - A folder for each plugin, by its name: a rename moves it, and a delete deletes it.
 */
object PluginShaders {
    /** How many shaders one plugin can bring, and their bytes together. One alone has [ShaderMeta.MAX_BYTES]. */
    const val MAX = 8
    const val MAX_ALL = 256 * 1024L

    private val NAME = Regex("[a-z0-9][a-z0-9-]{0,39}")

    /** Held while a plugin's shaders change. */
    private val LOCK = Any()

    private fun root(context: Context) = File(context.filesDir, "plugin-shaders")

    /** The folder of [plugin]'s shaders. */
    fun dir(context: Context, plugin: String) = File(root(context), plugin)

    /** Whether a plugin's shader can be called [name]. Checked before a name from outside is part of a path. */
    fun valid(name: String): Boolean = NAME.matches(name)

    /** Whether a plugin can bring shaders of these [names], each with its bytes in [sizes]. */
    fun fits(names: List<String>, sizes: List<Long>): Boolean =
        names.size <= MAX && names.all(::valid) && names.distinct().size == names.size &&
                sizes.all { it in 1..ShaderMeta.MAX_BYTES } && sizes.sum() <= MAX_ALL

    /** The code of the shader that [plugin] calls [name]: its own, else one of the Shaders tab's. Null for none. */
    fun source(context: Context, plugin: String, name: String): String? {
        val file = "$name.${ShaderCatalog.EXT}"
        // The Shaders tab takes a few names more than a plugin's own shader can have.
        if (ShaderCatalog.nameOf(file) != name) return null
        val own = if (valid(name)) runCatching { File(dir(context, plugin), file).takeIf { it.isFile }?.readText() }.getOrNull() else null
        return own ?: Shaders.sourceAnywhere(context, name)
    }

    /** The code of each shader [plugin] brought, by name. */
    fun all(context: Context, plugin: String): Map<String, String> = all(root(context), plugin)

    internal fun all(root: File, plugin: String): Map<String, String> = synchronized(LOCK) {
        File(root, plugin).listFiles().orEmpty()
            .filter { it.extension == ShaderCatalog.EXT && valid(it.nameWithoutExtension) }
            .sortedBy { it.name }
            .associate { it.nameWithoutExtension to it.readText() }
    }

    /**
     * Makes [shaders], code by name, the ones [plugin] has, together with [change], which changes the plugin itself.
     * The files are written beside the old ones first, then the folders are swapped. When any of it fails, [change]
     * too, the old ones are back as they were and the error is thrown.
     */
    fun <T> put(context: Context, plugin: String, shaders: Map<String, String>, change: () -> T): T =
        put(root(context), plugin, shaders, change)

    internal fun <T> put(root: File, plugin: String, shaders: Map<String, String>, change: () -> T): T = synchronized(LOCK) {
        require(shaders.keys.all(::valid)) { "a shader's name can't be used" }
        val dir = File(root, plugin)
        if (shaders.isEmpty() && !dir.exists()) return change()
        // No plugin's name has a dot.
        val new = File(root, "$plugin.new")
        val old = File(root, "$plugin.old")
        new.deleteRecursively()
        old.deleteRecursively()
        var placed = false
        try {
            if (shaders.isNotEmpty()) {
                if (!new.mkdirs()) throw IOException(FAILED)
                for ((name, code) in shaders) File(new, "$name.${ShaderCatalog.EXT}").writeText(code)
            }
            if (dir.exists() && !dir.renameTo(old)) throw IOException(FAILED)
            if (shaders.isNotEmpty()) {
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
        }
    }

    /** Puts back the shaders a backup has for [plugin], code by name as the file has them ([saved]). False when they can't be a plugin's. */
    fun restore(context: Context, plugin: String, saved: Map<*, *>): Boolean {
        val shaders = saved.entries.associate { (name, code) -> name.toString() to (code as? String ?: return false) }
        if (!fits(shaders.keys.toList(), shaders.values.map { it.toByteArray().size.toLong() })) return false
        return runCatching { put(context, plugin, shaders) {} }.isSuccess
    }

    /** The plugin [from] is now called [to]. */
    fun rename(context: Context, from: String, to: String): Unit = synchronized(LOCK) {
        dir(context, to).deleteRecursively()
        dir(context, from).takeIf { it.exists() }?.renameTo(dir(context, to))
    }

    /** [plugin] was deleted. */
    fun delete(context: Context, plugin: String): Unit = synchronized(LOCK) { dir(context, plugin).deleteRecursively() }

    private const val FAILED = "the plugin's shaders can't be saved"
}
