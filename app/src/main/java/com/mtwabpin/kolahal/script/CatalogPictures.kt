// LAST_UPDATED: [2026-12-26 Sat 10:36]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.sha256Hex
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * One picture of a shared plugin, as its list has it ([PluginPictures]): its [name], its file in the source, and its
 * [width] and [height] in pixels, so its place has its size before it is there.
 */
data class CatalogPicture(
    val name: PluginPictures.Name,
    val path: String,
    val size: Long,
    val sha256: String,
    val width: Int,
    val height: Int,
) {
    companion object {
        /**
         * The pictures of the plugin [plugin], from its entry's `pictures` ([list]), in their order: pages, widgets, what its
         * command prints. None without the key, and none when anything in it is wrong ([PluginPictures]): a plugin can be
         * installed without its pictures, so it is listed all the same.
         */
        internal fun read(plugin: String, list: Any?): List<CatalogPicture> {
            val pictures = (list as? List<*> ?: return emptyList()).map { item ->
                val m = item as? Map<*, *> ?: return emptyList()
                val name = (m["name"] as? String)?.let(PluginPictures::name) ?: return emptyList()
                fun number(key: String, most: Long) = (m[key] as? Number)?.toLong()?.takeIf { it in 1..most }
                CatalogPicture(
                    name = name,
                    path = "scripts/$plugin/${PluginPictures.FOLDER}/${name.file}".takeIf { it == m["path"] } ?: return emptyList(),
                    size = number("size", PluginPictures.MAX_BYTES) ?: return emptyList(),
                    sha256 = (m["sha256"] as? String)?.lowercase()?.takeIf(ScriptCatalog.SHA::matches) ?: return emptyList(),
                    width = number("width", PluginPictures.MAX_WIDTH.toLong())?.toInt() ?: return emptyList(),
                    height = number("height", PluginPictures.MAX_HEIGHT.toLong())?.toInt() ?: return emptyList(),
                )
            }.sortedBy { it.name }
            // The numbers of each kind are 1, 2, 3: none missing, none twice.
            val counted = pictures.groupBy { it.name.kind }.values.all { of -> of.map { it.name.number } == (1..of.size).toList() }
            return pictures.takeIf { counted && it.sumOf { p -> p.size } <= PluginPictures.MAX_ALL }.orEmpty()
        }
    }
}

/**
 * The pictures of shared plugins kept in [dir], each named by its SHA-256, so one is downloaded once. They take at most
 * [most] bytes: the least recently used go first. Android may clear the folder; then they are downloaded again.
 */
internal class KeptPictures(private val dir: File, private val most: Long = MAX_KEPT) {
    /** The bytes of [p]: those kept, or what [download] gives, which is then kept. It blocks. Two that ask for one picture download it once. */
    fun bytes(p: CatalogPicture, download: () -> ByteArray): ByteArray = synchronized(LOCKS.getOrPut(p.sha256) { Any() }) {
        val file = File(dir, p.sha256)
        runCatching { file.readBytes() }.getOrNull()?.takeIf { sha256Hex(it) == p.sha256 }?.let {
            file.setLastModified(System.currentTimeMillis())
            return it
        }
        // On a full phone the picture shows all the same, and isn't kept.
        download().also { runCatching { keep(file, it) } }
    }

    private fun keep(file: File, bytes: ByteArray) {
        dir.mkdirs()
        val part = File(dir, "${file.name}.part")
        try {
            part.writeBytes(bytes)
            part.renameTo(file)
        } finally {
            part.delete()
        }
        trim()
    }

    private fun trim() {
        var total = 0L
        dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }.forEach { f ->
            total += f.length()
            if (total > most) f.delete()
        }
    }

    companion object {
        /** The folder in the cache directory. */
        const val DIR = "plugin-pictures"
        private const val MAX_KEPT = 20L * 1024 * 1024
        private val LOCKS = ConcurrentHashMap<String, Any>()
    }
}
