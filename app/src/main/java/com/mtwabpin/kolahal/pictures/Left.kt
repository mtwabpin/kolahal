// LAST_UPDATED: [2026-12-26 Sat 10:50]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import android.content.Context
import com.mtwabpin.kolahal.script.Json
import java.io.File

/**
 * What a sample run ([com.mtwabpin.kolahal.terminal.pictures.SampleRun]) has to put right once it ends: the plugin [name] it puts in
 * place, with its [id] once it is there, the widgets of that name that waited on the pages ([placed]), the last line of the log
 * before it ([log]), and which [todos] were done, for a plugin that may tick them. It is on the disk while the run is on, so
 * that the next start of Kolahal finds one whose process died.
 */
internal data class Left(val name: String, val id: Long?, val placed: Set<String>, val log: Long, val todos: Map<Long, Boolean>) {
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

    fun encode(): String = Json.stringify(
        mapOf(
            "name" to name, "id" to id?.toString(), "placed" to placed.toList(), "log" to log.toString(),
            "done" to todos.filterValues { it }.keys.map { it.toString() }, "open" to todos.filterValues { !it }.keys.map { it.toString() },
        )
    )

    companion object {
        /** Not in a backup: it is about this phone and this moment. */
        fun file(context: Context) = File(context.noBackupFilesDir, "sample-plugin.json")

        /** The one that is there, or null. One that can't be read is dropped. */
        fun read(context: Context): Left? {
            val file = file(context)
            if (!file.exists()) return null
            return decode(file.readText()) ?: null.also { file.delete() }
        }

        fun decode(text: String): Left? = runCatching {
            val map = Json.decode(text) as Map<*, *>
            fun ids(key: String) = Json.listOrNull(map[key]).orEmpty().map { it.toString().toLong() }
            Left(
                map["name"] as String, (map["id"] as? String)?.toLong(), Json.listOrNull(map["placed"]).orEmpty().map { it.toString() }.toSet(),
                (map["log"] as String).toLong(), ids("done").associateWith { true } + ids("open").associateWith { false },
            )
        }.getOrNull()
    }
}
