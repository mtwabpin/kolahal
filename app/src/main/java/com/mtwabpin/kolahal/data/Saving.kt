// LAST_UPDATED: [2026-12-28 Mon 18:26]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteFullException
import kotlinx.coroutines.CancellationException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * Saving what the user wrote (a note, a todo, a reminder, a theme) when the save can fail: a write to
 * the database, or to a file, throws when the phone's storage is full.
 * - [orSay] runs a save, and says it when it fails: nothing is lost without a word, and no failed
 *   save ends home's process.
 * - [file] writes a file whole or not at all, so a failed save keeps the file that was there.
 */
object Saving {
    /** What a failed save says under its first line when the storage is full. */
    const val FULL = "The phone's storage is full"

    /**
     * Runs [write] and returns what it returns. When it throws, [say] gets [what] (`Couldn't save the
     * note`) with the reason on the line under it ([failed]), and this returns null.
     */
    inline fun <T> orSay(what: String, say: (String) -> Unit, write: () -> T): T? = try {
        write()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        say(failed(what, e))
        null
    }

    /** [what], and why under it: the storage is full, or what [e] says. */
    fun failed(what: String, e: Throwable): String {
        val reason = if (full(e)) FULL
        else e.message?.lines()?.firstOrNull { it.isNotBlank() }?.trim()?.takeWhole(160) ?: e.javaClass.simpleName
        return "$what\n$reason"
    }

    /** Whether [e] says that the storage is full: as SQLite says it, or as a file's write does. */
    private fun full(e: Throwable): Boolean = generateSequence(e) { it.cause }.take(5).any { cause ->
        val said = cause.message.orEmpty()
        cause is SQLiteFullException || "disk is full" in said || "ENOSPC" in said
    }

    /**
     * Writes [text] to [file], and makes its folder first when there is none. The text goes to a file
     * beside it (`name.part`), is forced to the disk, and then takes its name: after a power loss there is the
     * old file or the new one, never an empty one. A write that fails throws, and leaves [file] as it was.
     */
    fun file(file: File, text: String) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        try {
            FileOutputStream(part).use { out ->
                out.write(text.toByteArray())
                out.fd.sync()
            }
            if (!part.renameTo(file)) throw IOException("${file.name} can't be written")
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }
}
