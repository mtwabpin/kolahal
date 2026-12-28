// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.takeWhole
import java.io.File
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** What `files.zip` puts in a zip ([HostApi.filesZip]): its entries as the script wrote them, checked, and the writing. */
internal object PluginZip {
    /** One file of the zip: [name] there, or null for the name that [file] has. It has either [text] or [file], as the script names it. */
    class Entry(val name: String?, val text: String?, val file: String?)

    /** One file of the zip, ready to be written. */
    class Part(val name: String, val text: String?, val file: File?)

    private const val MAX_NAME = 240
    private const val LIST = "files.zip expects a list of files\nEach a file, or { name, file } or { name, text }"

    /** Reads the second argument of `files.zip`. Throws with what to write instead. */
    fun entries(raw: Any?): List<Entry> {
        val list = Json.listOrNull(raw) ?: throw IllegalArgumentException(LIST)
        if (list.isEmpty()) throw IllegalArgumentException(LIST)
        return list.mapIndexed { i, item ->
            val at = "files.zip: file ${i + 1}: "
            if (item is String) return@mapIndexed Entry(null, null, item)
            val map = item as? Map<*, *> ?: throw IllegalArgumentException(LIST)
            val unknown = map.keys.map { it.toString() }.filter { it !in FIELDS }
            if (unknown.isNotEmpty()) throw IllegalArgumentException("${at}no field ${unknown.joinToString { "'${it.takeWhole(24)}'" }}\nUse ${FIELDS.joinToString()}")
            fun text(key: String) = map[key]?.let { it as? String ?: throw IllegalArgumentException("$at$key is a text") }
            val name = text("name")
            val text = text("text")
            val file = text("file")
            if ((text == null) == (file == null)) throw IllegalArgumentException("${at}give it either file or text")
            if (text != null && name == null) throw IllegalArgumentException("${at}a text needs a name")
            Entry(name, text, file)
        }
    }

    /**
     * Why a file in a zip can't be named [name], or null when it can. Whoever unpacks the zip gets the file at that place,
     * so a name never leads out of the folder it is unpacked in.
     */
    fun nameProblem(name: String): String? = when {
        name.isBlank() -> "A file in a zip needs a name"
        name.length > MAX_NAME -> "The name in the zip is over $MAX_NAME characters"
        name.any { it.isISOControl() } || '\\' in name -> "A name in a zip can't have a \\ or a line break"
        name.startsWith("/") || name.split('/').any { it.isBlank() || it == "." || it == ".." } ->
            "$name can't be a name in a zip\nUse a name such as notes/today.txt"
        else -> null
    }

    /** Writes [parts] to [out] as a zip. [going] is asked before each of them. */
    fun write(parts: List<Part>, out: OutputStream, going: () -> Unit) {
        // Not closed when something fails: that would end the zip properly, with the rest missing.
        val zip = ZipOutputStream(out)
        for (part in parts) {
            going()
            zip.putNextEntry(ZipEntry(part.name))
            if (part.file != null) part.file.inputStream().use { it.copyTo(zip, BUFFER) }
            else zip.write(part.text.orEmpty().toByteArray())
            zip.closeEntry()
        }
        zip.finish()
        zip.flush()
    }

    /** Throws when two of [names] are the same: the later one would hide the first. */
    fun distinct(names: List<String>) {
        names.groupBy { it.lowercase() }.values.firstOrNull { it.size > 1 }?.let {
            throw IllegalArgumentException("files.zip: two files are named ${it.last()}\nGive one another name")
        }
    }

    private val FIELDS = listOf("name", "file", "text")
    private const val BUFFER = 64 * 1024
}
