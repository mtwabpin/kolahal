// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.shader.ShaderUpdates
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Shared plugins update by themselves:
 * - Only copies installed from Kolahal's own sources ([ScriptSources.OWN]) that nobody edited, to the
 *   list's newer version, unless that one needs a newer Kolahal ([toUpdate]). A source the user added
 *   is never read for it, and of Kolahal's own those after kolahal-scripts only with a plugin from there ([alsoRead]).
 * - At most once a day, when home shows ([homeShown]): at a start, and each time it comes back to the
 *   front. No job runs in the background. A check that fails (offline, a list that can't be read)
 *   says nothing and doesn't count: the next time home shows tries again, after [RETRY_MS].
 * - kolahal-scripts' list is read once for everything that updates from it ([updaters]): the plugins here, and shaders ([ShaderUpdates]).
 * - Each update is [ScriptCatalog.install], as Update in Get plugins does, with the same checks:
 *   the file against the list's SHA-256, its `@uses` against the list's. What the new version newly
 *   declares starts off, with a line to allow it, and a changed About this service switches it off to
 *   ask again ([ScriptRepository.saveCode]).
 * - A timer nobody changed follows the new version's suggestion. One set or switched off by hand stays.
 * - One log line names what was updated ([line]), and one each a plugin that runs again only once its data is there ([PluginSetups.waits]). There is no Undo: only copies you never edited update.
 * - A version you updated to by hand and undid isn't installed again; the next one is ([UndoneUpdate]).
 * - `plugins.auto-update` off: nothing is read or updated ([on]).
 */
object PluginUpdates {
    /** At most one check a day. */
    const val DAY_MS = 24 * 60 * 60 * 1000L

    /** After a check that failed, the next waits this long, so a phone offline isn't asked at every return home. */
    const val RETRY_MS = 15 * 60 * 1000L

    /** The check waits this long after home shows: never while home draws its first frame. */
    private const val DELAY_MS = 10_000L

    /** What an update needs on the storage beside its files: the plugin's new record and row. */
    private const val SPARE = 2L * 1024 * 1024

    /** When the last check that read the list ended, in [Stores.WORKER]: about this phone. */
    private const val CHECKED = "plugin-updates:checked"

    private val running = AtomicBoolean(false)

    /** The last successful check, once read from [CHECKED] ([known]). */
    @Volatile
    private var lastCheck: Long? = null

    @Volatile
    private var known = false

    /** When the last check began, in this process. */
    @Volatile
    private var lastTry: Long? = null

    /**
     * Whether a check is due [now]: with automatic updates [on], none in [RETRY_MS] after the last try,
     * and none in a day after the [lastCheck] that succeeded. A clock set back before either counts as
     * a day gone.
     */
    fun checkDue(on: Boolean, lastCheck: Long?, lastTry: Long?, now: Long): Boolean {
        if (!on) return false
        if (lastTry != null && now - lastTry in 0 until RETRY_MS) return false
        return lastCheck == null || now - lastCheck !in 0 until DAY_MS
    }

    /**
     * The [installed] plugins that update, each with its entry in the official [list]: copies
     * installed from that one of Kolahal's own sources ([originOf]: what was recorded at install), not edited since,
     * whose entry has other code or files ([ScriptCatalog.Entry.stamp]) in the same language, and doesn't need a Kolahal newer
     * than [kolahal]. Not to a version that the user undid ([UndoneUpdate]). A plugin the list no longer has, or one from a
     * source the user added, stays.
     */
    internal fun toUpdate(
        installed: List<Script>,
        originOf: (String) -> ScriptCatalog.Origin?,
        list: List<ScriptCatalog.Entry>,
        kolahal: String,
    ): List<Pair<Script, ScriptCatalog.Entry>> {
        val official = list.filter { ScriptSources.isOwn(it.source) }.associateBy { it.key }
        return installed.mapNotNull { s ->
            val origin = originOf(s.name) ?: return@mapNotNull null
            val e = official["${origin.source}/${s.name}"] ?: return@mapNotNull null
            val updates = !origin.edited(s) &&
                    e.stamp != origin.sha256 &&
                    e.stamp != origin.undone &&
                    e.lang == s.lang &&
                    (e.requires == null || !ScriptMeta.isNewer(e.requires, kolahal))
            if (updates) s to e else null
        }
    }

    /** Of Kolahal's own sources, those after kolahal-scripts that one of the plugins [installed] is from: their lists are read too. */
    internal fun alsoRead(installed: List<Script>, originOf: (String) -> ScriptCatalog.Origin?): List<ScriptSources.Source> {
        val from = installed.mapNotNullTo(HashSet()) { originOf(it.name)?.source }
        return (ScriptSources.OWN - ScriptSources.DEFAULT).filter { it.name in from }
    }

    /** One updated plugin in the log line: its `@title` (or [name]) and its `@version`, as "Daily mood 2.6". */
    fun label(title: String?, version: String?, name: String): String =
        listOfNotNull(title?.takeIf { it.isNotBlank() } ?: name, version?.takeIf { it.isNotBlank() })
            .joinToString(" ")

    /** The log line naming the plugins [updated] ([label]): "Plugins updated: Daily mood 2.6, Live chess 3.0". Null for none. */
    fun line(updated: List<String>): String? =
        if (updated.isEmpty()) null else "Plugins updated: " + updated.joinToString(", ")

    /**
     * Home shows (MainActivity's onStart): checks for updates on a thread of its own, when one is due.
     * On the main thread it only compares two times kept in memory, and starts the thread. The thread
     * waits [DELAY_MS] first, at a low priority, so the first frame never waits for it.
     */
    fun homeShown(context: Context) {
        if (underTest || !on(context)) return
        if (known && !checkDue(true, lastCheck, lastTry, System.currentTimeMillis())) return
        if (!running.compareAndSet(false, true)) return
        val app = context.applicationContext
        Thread({
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                Thread.sleep(DELAY_MS)
                if (instrumented()) {
                    underTest = true
                    return@Thread
                }
                val store = KvStore(app, Stores.WORKER)
                if (!known) {
                    lastCheck = store.get(CHECKED)?.toLongOrNull()
                    known = true
                }
                val now = System.currentTimeMillis()
                if (checkDue(on(app), lastCheck, lastTry, now)) {
                    lastTry = now
                    if (check(app)) {
                        lastCheck = now
                        store.set(CHECKED, now.toString())
                    }
                }
            } catch (_: Throwable) {
                // Silent: the next time home shows tries again.
            } finally {
                running.set(false)
            }
        }, "plugin-updates").start()
    }

    /** Whether shared plugins update by themselves: `plugins.auto-update`. Off, nothing is read or updated. */
    private fun on(context: Context): Boolean = Config.get(context)[Keys.PLUGINS_AUTO_UPDATE]

    /** Set once [instrumented]: device tests run in this process, so nothing is checked. */
    @Volatile
    private var underTest = false

    /**
     * Whether device tests run in this process: their APK shares the app's class loader. They keep lists
     * of their own as kolahal-scripts' ([ScriptCatalog.keep]), which a check would replace with the real one.
     */
    private fun instrumented(): Boolean =
        runCatching { Class.forName("androidx.test.platform.app.InstrumentationRegistry") }.isSuccess

    /**
     * Updates something from [listing], a list of Kolahal's own as just read, with [catalog] to download from it, and says so in
     * the log. True when no download failed; false to try the whole check again later.
     */
    internal fun interface Updater {
        fun update(context: Context, catalog: ScriptCatalog, listing: ScriptCatalog.Listing): Boolean
    }

    /** What updates from the one read of kolahal-scripts' list, in order. */
    private val updaters: List<Updater> = listOf(Updater(::updatePlugins), Updater(ShaderUpdates::update))

    /**
     * Reads kolahal-scripts' list now, for each of the [updaters], and after it the others with plugins here ([alsoRead]). True when
     * the first was read and none asks to try again later. One of the others that can't be read waits for the next day's check.
     */
    private fun check(context: Context): Boolean {
        // The plugins from the library that came with Kolahal until 1.15 update too, once they are recorded.
        if (!LibraryTakeover.once(context)) return false
        val catalog = ScriptCatalog(context)
        // Today's list, not the copy kept for an hour.
        val listing = catalog.listing(ScriptSources.DEFAULT, refresh = true)
        if (listing.error != null) return false
        val others = alsoRead(ScriptRepository.get(context).all(), catalog::origin)
        return allDone(
            updaters.map { u -> { u.update(context, catalog, listing) } } +
                others.map { source ->
                    {
                        val other = catalog.listing(source, refresh = true)
                        other.error != null || updatePlugins(context, catalog, other)
                    }
                }
        )
    }

    /** Runs each of [updates], also after one that failed. True when none asks to try again later. */
    internal fun allDone(updates: List<() -> Boolean>): Boolean = updates.map { it() }.all { it }

    /**
     * Updates each plugin [toUpdate] names. An update [ScriptCatalog.install] refuses (the file no longer matches the list's
     * `@uses`) is skipped until the next day's check.
     */
    private fun updatePlugins(context: Context, catalog: ScriptCatalog, listing: ScriptCatalog.Listing): Boolean {
        val due = toUpdate(
            ScriptRepository.get(context).all(),
            catalog::origin,
            listing.entries,
            BuildConfig.VERSION_NAME
        )
        var failed = false
        val waiting = ArrayList<Pair<String, Pair<String, LogContext>>>()
        val updated = due.mapNotNull { (_, e) ->
            // On a full phone it would be downloaded for nothing, and again at each try. The next day's check looks again.
            if (context.filesDir.usableSpace < e.files.sumOf { it.size } + SPARE) return@mapNotNull null
            try {
                val code = catalog.download(e)
                val script = catalog.install(e, code, switchOn = false, files = catalog.downloadFiles(e, code))
                PluginSetups.waits(context, script)?.let { waiting += e.name to it }
                label(ScriptMeta.title(code) ?: e.title, ScriptMeta.version(code) ?: e.version, e.name)
            } catch (_: IOException) {
                failed = true
                null
            } catch (_: Exception) {
                null
            }
        }
        line(updated)?.let { LogRepository.get(context).add(LogKind.INFO, it) }
        for ((name, said) in waiting) LogRepository.get(context).add(LogKind.INFO, said.first, name, said.second)
        return !failed
    }
}
