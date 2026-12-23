// LAST_UPDATED: [2026-12-23 Wed 21:13]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.sha256Hex
import java.io.IOException

/**
 * Until 1.15, Kolahal came with a library of plugins, and each update of the app updated the copies nobody had edited. They
 * are in kolahal-scripts since, the same files. So each copy from the library is recorded as installed from there, in the
 * version it has, and [PluginUpdates] updates it from then on.
 * - A copy nobody edited has the text the library installed, or that of any version the library had ([PAST]): some old copies
 *   have no record of what was installed. The next check updates it.
 * - An edited copy stays as it is, and shows as edited, against the text it was installed as.
 * - A plugin of the person's own, or one from a source they added, that only has the name of a library plugin is left alone.
 *
 * Only the record of where a copy came from changes, not its code, switches, timers, access, options or data. Nobody is asked.
 *
 * It runs once after the update, before anything asks where a plugin came from ([once]), and again after a backup is
 * restored ([run]): an older one has the library's records. Stopped partway, it runs again and gives the same records.
 */
object LibraryTakeover {
    /** Every version of each library file: `<file> <the first 16 hex digits of its SHA-256>`, in assets. */
    private const val PAST = "library-1.15.txt"

    /** In [Stores.LIBRARY_UPDATES], which stays on this phone: whether it ran here. */
    private const val DONE = "taken_over"

    /** The key of what a copy of [name] was installed as, in [Stores.SCRIPT_LIBRARY] and [Stores.SCRIPT_CATALOG]. */
    private const val INSTALLED = "installed:"

    @Volatile
    private var done = false

    /**
     * Runs it unless it already ran on this phone. True when it ran now or before. False when it couldn't, as on a full
     * phone: that is logged, and the next call tries again. Later calls only read a field, so they may come from anywhere.
     */
    fun once(context: Context): Boolean {
        if (done) return true
        // The records belong to the main process.
        if (Singleton.inScriptProcess) return false
        synchronized(this) {
            if (done) return true
            if (Stores.LIBRARY_UPDATES.open(context).getBoolean(DONE, false)) done = true
            else Quietly.run(context, "Updating library plugins") { run(context) }
            return done
        }
    }

    /** Records every library copy now. Throws when the plugins can't be read or a record can't be written: nothing is lost then. */
    fun run(context: Context) = synchronized(this) {
        val library = Stores.SCRIPT_LIBRARY.open(context)
        val catalog = Stores.SCRIPT_CATALOG.open(context)
        val past = past(context)
        val records = ScriptRepository.get(context).all().mapNotNull { s ->
            origin(
                s,
                library = library.getString(INSTALLED + s.name, null),
                shared = ScriptCatalog.originIn(catalog.getString(INSTALLED + s.name, null)),
                past = past["${s.name}.${s.lang.ext}"],
            )?.let { s.name to it }
        }
        // The library's records go only once the others are stored. In between, it could be done again.
        val stored = catalog.edit().apply { records.forEach { (name, o) -> putString(INSTALLED + name, o.text()) } }.commit()
        if (!stored || !library.edit().clear().commit()) throw IOException("the phone's storage can't be written")
        // What was here before, the names an app update had updated, goes with it.
        Stores.LIBRARY_UPDATES.open(context).edit().clear().putBoolean(DONE, true).commit()
        done = true
    }

    /**
     * What [script] is recorded as, or null to leave it alone.
     * - [library]: the text the library installed it as, null when that isn't recorded.
     * - [shared]: what it is recorded as from Get plugins, if it is.
     * - [past]: the fingerprints of every version of the library's file with its name and language, null when the library had none.
     *
     * With both records, the other one is right when it is of the code the plugin has: a run that was stopped wrote it, or an
     * update since. Otherwise the library's text says what was installed.
     */
    internal fun origin(
        script: Script,
        library: String?,
        shared: ScriptCatalog.Origin?,
        past: Set<String>?,
    ): ScriptCatalog.Origin? {
        if (past == null) return null
        if (shared != null && (library == null || shared.source != ScriptCatalog.SOURCE || shared.code == script.code)) return null
        val installed = when {
            script.code == library || fingerprint(script.code) in past -> script.code
            else -> library ?: return null
        }
        return ScriptCatalog.Origin(sha256Hex(installed.toByteArray()), installed, ScriptCatalog.SOURCE)
    }

    /** Every version of each library file, by the file's name. */
    private fun past(context: Context): Map<String, Set<String>> =
        context.assets.open(PAST).bufferedReader().use { parsePast(it.readLines()) }

    internal fun parsePast(lines: List<String>): Map<String, Set<String>> =
        lines.filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.split(' ') }
            .groupBy({ it[0] }, { it[1] })
            .mapValues { it.value.toSet() }

    internal fun fingerprint(code: String): String = sha256Hex(code.toByteArray()).take(16)
}
