// REVIEWED: no
package com.mtwabpin.kolahal.apps

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.apps.AppPrefs.Companion.HALF_LIFE_DAYS
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.readOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.exp

/**
 * Per-app user preferences, keyed by [AppEntry.key] (component + profile):
 * - hidden apps
 * - custom labels
 * - launch history for frecency ranking
 *
 * It also stores command aliases, and which are eager.
 */
class AppPrefs private constructor(context: Context) {
    private val apps = Stores.APPS.open(context)
    private val aliasPrefs = Stores.ALIASES.open(context)

    /**
     * Launch counts and times. They have their own file, so Android's cloud backup can leave them out
     * (data_extraction_rules.xml) but still back up pins, labels and hidden apps. They are moved out
     * of "apps" once.
     */
    private val usage = Stores.APP_USAGE.open(context).also { u ->
        val old = apps.all.filterKeys { it.startsWith("launch:") }
        if (old.isNotEmpty()) {
            u.edit { old.forEach { (k, v) -> putString(k, v as? String) } }
            apps.edit { old.keys.forEach(::remove) }
        }
    }

    private val _version = MutableStateFlow(0)
    val version: StateFlow<Int> = _version.asStateFlow()

    /**
     * Every app's launch stats, read from [usage] once and again after it changes. Ranking the apps
     * reads them for each match on each key, and each read of the file takes its lock.
     */
    @Volatile
    private var launches: Map<String, Pair<Double, Long>>? = null

    /** A restored backup writes [usage] too. Held here, as Android holds the listener only weakly. */
    private val usageChanged =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            launches = null
        }

    init {
        usage.registerOnSharedPreferenceChangeListener(usageChanged)
    }

    // ---- hidden / labels ------------------------------------------------------------------

    fun isHidden(key: String) = apps.readOrNull { getBoolean("hidden:$key", false) } == true

    fun setHidden(key: String, hidden: Boolean) {
        apps.edit { if (hidden) putBoolean("hidden:$key", true) else remove("hidden:$key") }
        _version.update { it + 1 }
    }

    fun label(key: String): String? = apps.readOrNull { getString("label:$key", null) }

    fun setLabel(key: String, label: String?) {
        apps.edit {
            if (label.isNullOrBlank()) remove("label:$key") else putString(
                "label:$key",
                label
            )
        }
        _version.update { it + 1 }
    }

    fun hiddenKeys(): List<String> =
        apps.all.filter { (k, v) -> k.startsWith("hidden:") && v == true }.keys.map { it.removePrefix("hidden:") }
            .sorted()

    fun labels(): Map<String, String> = apps.all.mapNotNull { (k, v) ->
        if (k.startsWith("label:") && v is String) k.removePrefix("label:") to v else null
    }.toMap()

    // ---- favorites ------------------------------------------------------------------------

    /** Pinned app keys in the user's order. They show first in the idle suggestion strip. */
    fun pinned(): List<String> = parsePinned(apps.readOrNull { getString(PINNED, null) })

    fun setPinned(key: String, pinned: Boolean) {
        val list = pinned().filter { it != key }.let { if (pinned) it + key else it }
        apps.edit { putString(PINNED, formatPinned(list)) }
        _version.update { it + 1 }
    }

    fun isPinned(key: String) = key in pinned()

    // ---- frecency -------------------------------------------------------------------------

    /**
     * Records a launch. It stores the score, decayed until now, plus one, with the time, as
     * "score:epochMillis". Older versions stored the launch count and the last launch time there.
     * That reads the same way at first. From the next launch on, the old launches fade.
     */
    fun recordLaunch(key: String) {
        // Read-modify-write, so two launches recorded at the same time both count.
        synchronized(this) {
            val now = System.currentTimeMillis()
            usage.edit { putString("launch:$key", "${frecency(key, now) + 1}:$now") }
            // The listener runs later, on the main thread: a second launch at once must read this one.
            launches = null
        }
        _version.update { it + 1 } // refreshes the "most used" suggestions
    }

    private fun launchStats(key: String): Pair<Double, Long> =
        (launches ?: readLaunches().also { launches = it })[key] ?: (0.0 to 0L)

    private fun readLaunches(): Map<String, Pair<Double, Long>> = usage.all.mapNotNull { (k, v) ->
        if (!k.startsWith("launch:") || v !is String) return@mapNotNull null
        val score = v.substringBefore(':').toDoubleOrNull() ?: 0.0
        val ts = v.substringAfter(':', "").toLongOrNull() ?: 0L
        k.removePrefix("launch:") to (score to ts)
    }.toMap()

    /**
     * Higher is better. Every launch adds one, and the sum halves every week ([HALF_LIFE_DAYS]). So an
     * app opened every day ranks first, and an app you stopped using fades, even if you open it once more.
     */
    fun frecency(key: String, now: Long = System.currentTimeMillis()): Double {
        val (score, ts) = launchStats(key)
        if (score <= 0.0) return 0.0
        return decayed(score, now - ts)
    }

    // ---- aliases --------------------------------------------------------------------------

    private var aliasCache: Map<String, String>? = null
    private var eagerCache: Set<String>? = null
    private val aliasLock = Any()

    /** Every alias, name to expansion, A–Z. The eager names ([eagerAliases]) aren't one. */
    fun aliases(): Map<String, String> = synchronized(aliasLock) {
        aliasCache ?: aliasPrefs.all
            .mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap().toSortedMap()
            .also { aliasCache = it }
    }

    fun alias(name: String): String? = aliases()[name]

    /**
     * The names of the eager aliases (`alias gg = gui --eager`): the prompt puts what one
     * stands for in place of its name as soon as the name is typed. They are a set under
     * [EAGER] in the aliases' file, so an alias stored before has none.
     */
    fun eagerAliases(): Set<String> = synchronized(aliasLock) {
        eagerCache ?: runCatching { aliasPrefs.getStringSet(EAGER, null) }.getOrNull().orEmpty().toSet()
            .also { eagerCache = it }
    }

    fun isEager(name: String): Boolean = name in eagerAliases()

    /**
     * Sets [name] to stand for [expansion], or removes it (null). [eager] marks it eager
     * ([eagerAliases]); an alias set again without it is a normal one.
     */
    fun setAlias(name: String, expansion: String?, eager: Boolean = false) {
        if (name == EAGER) return
        synchronized(aliasLock) {
            val flagged = eagerAliases()
            val now = if (expansion != null && eager) flagged + name else flagged - name
            aliasPrefs.edit {
                if (expansion == null) remove(name) else putString(name, expansion)
                if (now != flagged) {
                    if (now.isEmpty()) remove(EAGER) else putStringSet(EAGER, now)
                }
            }
            aliasCache = null
            eagerCache = null
        }
        _version.update { it + 1 }
    }

    /**
     * Has the aliases stand for [to] where they stood for [was], each by its name, in one write that is on the storage when
     * this returns: a plugin has another name. An eager one stays eager, and one that was changed since stays as it is.
     */
    fun rewriteAliases(was: Map<String, String>, to: Map<String, String>) {
        synchronized(aliasLock) {
            val now = aliases()
            val changed = to.filter { (name, text) -> now[name] == was[name] && text != now[name] }
            if (changed.isEmpty()) return
            aliasPrefs.edit(commit = true) { changed.forEach { (name, text) -> putString(name, text) } }
            aliasCache = null
        }
        _version.update { it + 1 }
    }

    companion object : Singleton<AppPrefs>(::AppPrefs, mainOnly = true) {
        /** The key of the pinned apps in the "apps" file: their keys, one per line, in order. */
        const val PINNED = "pinned"

        /** The key of the eager aliases' names in the "aliases" file. No alias has `=` in its name. */
        const val EAGER = "=eager"

        fun parsePinned(raw: String?): List<String> =
            raw?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()

        fun formatPinned(keys: List<String>): String = keys.joinToString("\n")

        private const val LN2 = 0.6931471805599453
        private const val HALF_LIFE_DAYS = 7.0

        /** Returns [score] after [ageMs], when it halves every [HALF_LIFE_DAYS]. */
        internal fun decayed(score: Double, ageMs: Long): Double =
            score * exp(-(ageMs.coerceAtLeast(0) / 86_400_000.0) * LN2 / HALF_LIFE_DAYS)
    }
}
