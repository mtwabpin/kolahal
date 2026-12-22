// LAST_UPDATED: [2026-12-22 Tue 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

import android.content.Context
import android.os.Build
import com.mtwabpin.kolahal.data.Singleton
import java.io.File

/**
 * The kind of every profile this phone has had, by serial number, which Android never gives twice.
 *
 * Android 15 and newer list the private space only for the home app, and no version lists a profile that was
 * deleted. Lines in the log and apps in the settings still name such a profile, by its serial alone. So its kind is
 * kept from when it was listed ([AppRepository] adds what it finds at each load, and the notification listener a
 * space it hears from), and what belongs to a private space stays hidden ([PrivateSpace.lockedSerials]) and stays on
 * the phone ([privateCheck]).
 *
 * [file] has one profile per line, its serial and its kind. It is in noBackupFilesDir: another phone's serials name
 * other profiles.
 */
class ProfileMemory internal constructor(private val file: File) {
    @Volatile
    private var known: Map<Long, ProfileKind>? = null

    /** The kinds by serial. Empty until the first [remember] on this phone. */
    fun kinds(): Map<Long, ProfileKind> = known ?: synchronized(this) { known ?: read().also { known = it } }

    /** Adds [found]. A profile that was kept as another kind gets the one in [found]. */
    fun remember(found: Map<Long, ProfileKind>) {
        synchronized(this) {
            val before = kinds()
            val all = before + found
            if (all == before) return
            known = all
            // A failed write (a full disk) is made good by the next change or start: this process knows them anyway.
            runCatching {
                val part = File(file.path + ".tmp")
                part.writeText(all.entries.joinToString("\n") { (serial, kind) -> "$serial\t${kind.name}" })
                if (!part.renameTo(file)) part.delete()
            }
        }
    }

    private fun read(): Map<Long, ProfileKind> = runCatching {
        file.readLines().mapNotNull { line ->
            val serial = line.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
            val name = line.substringAfter('\t', "")
            ProfileKind.entries.firstOrNull { it.name == name }?.let { serial to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    companion object : Singleton<ProfileMemory>({ ProfileMemory(File(it.noBackupFilesDir, "profiles.tsv")) }) {
        /** Whether this Android has private spaces: from Android 15. */
        val hasPrivateSpaces: Boolean get() = Build.VERSION.SDK_INT >= 35

        /**
         * Says of a profile's serial whether it is a private space's, for what leaves the phone: as Android lists it now,
         * else as it is remembered. A serial that neither knows counts as one ([PrivateSpace.isPrivate]).
         */
        fun privateCheck(context: Context): (Long) -> Boolean {
            val kinds = get(context).kinds() + AppRepository.kindsListed(context)
            return { serial -> PrivateSpace.isPrivate(kinds[serial], hasPrivateSpaces) }
        }
    }
}
