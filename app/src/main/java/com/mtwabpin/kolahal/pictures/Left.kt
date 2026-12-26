// LAST_UPDATED: [2026-12-26 Sat 11:18]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.Json
import java.io.File

/**
 * What a sample run ([com.mtwabpin.kolahal.terminal.pictures.SampleRun]) has to put right once it ends: the plugin [name] it puts in
 * place, with the hash of its [code] ([hashOf]) and its [id] once it is there, the widgets of that name that waited on the pages
 * ([placed]), and the last line of the log before it ([log]). It is on the disk while the run is on, so that the next start of
 * Kolahal finds one whose process died.
 */
internal data class Left(val name: String, val code: String, val id: Long?, val placed: Set<String>, val log: Long) {
    /**
     * Whether the plugin of this [name] with the id [there] and the code [text] is the one the run put in place. Without an [id] the
     * process died, or the name was taken, just when it was put there: then only the same code says so.
     */
    fun isIts(there: Long, text: String): Boolean = if (id != null) id == there else code == hashOf(text)

    /** Writes it whole or not at all: a half written one would leave the plugin there for good. */
    fun write(context: Context) {
        val file = file(context)
        val part = File(file.path + ".part")
        part.outputStream().use {
            it.write(encode().toByteArray())
            it.fd.sync()
        }
        check(part.renameTo(file)) { "The phone's storage can't be written." }
    }

    fun encode(): String =
        Json.stringify(mapOf("name" to name, "code" to code, "id" to id?.toString(), "placed" to placed.toList(), "log" to log.toString()))

    companion object {
        /** Not in a backup: it is about this phone and this moment. */
        fun file(context: Context) = File(context.noBackupFilesDir, "sample-plugin.json")

        fun hashOf(code: String): String = sha256Hex(code.toByteArray())

        /** The one that is there, or null. One that can't be read is dropped. */
        fun read(context: Context): Left? {
            val file = file(context)
            if (!file.exists()) return null
            return decode(file.readText()) ?: null.also { file.delete() }
        }

        /** Whether the plugin [id] is here only for its pictures. For a run of it, in any process: it reads the file and changes nothing. */
        fun isSample(context: Context, id: Long): Boolean =
            file(context).let { it.exists() && runCatching { decode(it.readText())?.id }.getOrNull() == id }

        fun decode(text: String): Left? = runCatching {
            val map = Json.decode(text) as Map<*, *>
            Left(
                map["name"] as String, map["code"] as String, (map["id"] as? String)?.toLong(),
                Json.listOrNull(map["placed"]).orEmpty().map { it.toString() }.toSet(), (map["log"] as String).toLong(),
            )
        }.getOrNull()
    }
}
