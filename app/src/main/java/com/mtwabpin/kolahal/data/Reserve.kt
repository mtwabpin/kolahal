// LAST_UPDATED: [2026-12-23 Wed 20:02]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.database.sqlite.SQLiteFullException
import android.util.Log
import androidx.annotation.VisibleForTesting
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.random.Random

/**
 * About 1 MB of the phone's storage that Kolahal keeps for itself. SQLite needs a little room to open a database, also an
 * undamaged one. On a phone with none left, home couldn't start, and the person needs home to free some. So when a database
 * doesn't open for lack of room, the reserve is given up ([KeptDb]).
 *
 * Home makes it again at a later start, once the phone has room. Either process may give it up. It is in no backup.
 */
internal object Reserve {
    @VisibleForTesting
    const val SIZE = 1024 * 1024

    /** With less free than this, the phone may soon be full again, and needs the space more. */
    private const val ENOUGH = 50L * 1024 * 1024

    @VisibleForTesting
    fun file(context: Context) = File(context.noBackupFilesDir, "reserve")

    /** What [keep] writes before it is whole. */
    private fun part(context: Context) = File(file(context).path + ".part")

    /** Whether [e], from a database that couldn't be opened or read, comes from a phone with no room left. */
    fun isPhoneFull(context: Context, e: Throwable): Boolean =
        e is SQLiteFullException || context.noBackupFilesDir.usableSpace < SIZE

    /** Frees the space. Nothing happens when the other process did it already. */
    fun giveUp(context: Context) {
        part(context).delete()
        if (file(context).delete()) Log.w("Kolahal", "no room to open a database: the reserve is given up")
    }

    /** Makes the reserve when there is none and the phone has room. Home calls it once, after its first frame, off the main thread. */
    @Synchronized
    fun keep(context: Context) {
        val file = file(context)
        if (file.exists() || context.noBackupFilesDir.usableSpace < ENOUGH) return
        val part = part(context)
        try {
            // Random bytes: a file system may store zeros, or what it can compress, in less.
            FileOutputStream(part).use {
                it.write(Random.nextBytes(SIZE))
                it.fd.sync()
            }
            if (!part.renameTo(file)) part.delete()
        } catch (e: IOException) {
            Log.w("Kolahal", "the reserve can't be made", e)
            part.delete()
        }
    }
}
