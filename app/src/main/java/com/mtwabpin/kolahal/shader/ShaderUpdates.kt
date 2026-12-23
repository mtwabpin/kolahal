// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.script.PluginUpdates
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.widgets.ShaderUses
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installed shaders update by themselves, as plugins do and with them: `PluginUpdates` reads kolahal-scripts' list once a day
 * when home shows, for both, under the one setting (`plugins.auto-update`), and [update] is its part for shaders.
 * - Only those installed from kolahal-scripts that nobody edited, to the list's newer version ([toUpdate]). One that needs a
 *   newer Kolahal, or that this phone can't compile, isn't taken: the version at hand stays ([ShaderStore.update]).
 * - One log line names what was updated ([line]).
 * - A shader that is kept still where it is in use ([ShaderStill]) keeps its picture: the new version waits until that is
 *   drawn again.
 *
 * What an update from 1.15 or a restored backup left to do is done when home shows ([homeShown]), whatever the setting says:
 * the rest of the move ([Shaders.moveIn]), and the shaders the backup named without their code ([ShaderStore.wanted]).
 */
object ShaderUpdates {
    /** [homeShown]'s thread waits this long, so the first frame never waits for it. */
    private const val DELAY_MS = 10_000L

    private val running = AtomicBoolean(false)

    /** When [homeShown] last looked, in this process. */
    @Volatile
    private var lastTry: Long? = null

    /**
     * Something may still be to do: at each start, after a backup came in ([again]), and while it fails, such as on a full phone or
     * offline.
     */
    @Volatile
    private var left = true

    /** Looks again the next time home shows. */
    fun again() {
        left = true
        lastTry = null
    }

    /**
     * The shaders that update, each with its entry in [list]: installed from kolahal-scripts ([originOf]: what was recorded
     * at install), with the code that came ([codeOf]), whose entry has another file and doesn't need a Kolahal newer than
     * [kolahal]. [waiting]: the SHA-256 of a version that is here already and waits; that one isn't fetched again.
     */
    internal fun toUpdate(
        installed: List<String>,
        codeOf: (String) -> String?,
        originOf: (String) -> SharedShaders.Origin?,
        list: List<SharedShader>,
        kolahal: String,
        waiting: (String) -> String? = { null },
    ): List<SharedShader> {
        val official = list.filter { it.source == ScriptCatalog.SOURCE }.associateBy { it.name }
        return installed.mapNotNull { name ->
            val e = official[name] ?: return@mapNotNull null
            val origin = originOf(name)?.takeIf { it.source == ScriptCatalog.SOURCE } ?: return@mapNotNull null
            e.takeIf {
                SharedShaders.state(e, codeOf(name), origin, kolahal) == ScriptCatalog.State.UPDATE_AVAILABLE && waiting(name) != e.sha256
            }
        }
    }

    /** The log line naming the shaders [updated] ([PluginUpdates.label]): "Shaders updated: Rain 1.1, Pond 1.2". Null for none. */
    fun line(updated: List<String>): String? =
        if (updated.isEmpty()) null else "Shaders updated: ${updated.joinToString()}"

    /**
     * Home shows (MainActivity's onStart): does what is [left] on a thread of its own, at a low priority. On the main thread it
     * only looks at two values kept in memory, and starts the thread.
     */
    fun homeShown(context: Context) {
        if (underTest || !left) return
        val now = System.currentTimeMillis()
        if (!PluginUpdates.checkDue(true, null, lastTry, now)) return
        if (!running.compareAndSet(false, true)) return
        lastTry = now
        val app = context.applicationContext
        Thread({
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                Thread.sleep(DELAY_MS)
                if (instrumented()) {
                    underTest = true
                    return@Thread
                }
                // Before the work: a backup that comes in meanwhile asks again.
                left = false
                var done = false
                Quietly.run(app, "Setting up shaders") {
                    Shaders.moveIn(app)
                    done = installWanted(app)
                }
                if (!done) left = true
            } finally {
                running.set(false)
            }
        }, "shaders-left").start()
    }

    /** Set once [instrumented]: device tests run in this process, so nothing is moved or installed. */
    @Volatile
    private var underTest = false

    /** Whether device tests run in this process, as `PluginUpdates` asks it: they install the shaders they need, and keep lists of their own. */
    internal fun instrumented(): Boolean =
        runCatching { Class.forName("androidx.test.platform.app.InstrumentationRegistry") }.isSuccess

    /** Which shaders show a picture that is kept still (`screen.shader-still`): each in use anywhere but by words in a notification. */
    private fun keptStill(context: Context): (String) -> Boolean {
        if (!Config.get(context)[Keys.SHADER_STILL]) return { false }
        val uses = ShaderUses.now(context)
        return { name ->
            uses[name].orEmpty().any { it != ShaderUses.Use.WORDS } &&
                Shaders.source(context, name)?.let { ShaderStill.keeps(true, ShaderMeta.parse(it)) } == true
        }
    }

    /**
     * Installs the shaders a restored backup named without their code ([ShaderStore.wanted]), and says so in the log. True when
     * none is left; false to try again later, as offline. One the list doesn't have, or that [ShaderStore] refuses, isn't asked for again.
     */
    private fun installWanted(context: Context): Boolean {
        val catalog = ScriptCatalog(context)
        val store = ShaderStore(context, catalog)
        val wanted = store.wanted()
        if (wanted.isEmpty()) return true
        val source = catalog.sources().firstOrNull { it.builtIn } ?: return true
        val listing = catalog.listing(source)
        if (listing.error != null) return false
        val (installed, whole) = each(store, listing.shaders.filter { it.name in wanted }) { e, code ->
            store.install(e, code)
            true
        }
        if (installed.isNotEmpty()) say(context, "Shaders installed from your backup: ${installed.joinToString()}")
        if (whole) store.want(store.wanted() - wanted)
        return whole
    }

    /** What `PluginUpdates` runs from its one read of the list: updates each shader that [toUpdate] names. True when no download failed. */
    internal fun update(context: Context, catalog: ScriptCatalog, listing: ScriptCatalog.Listing): Boolean {
        val store = ShaderStore(context, catalog)
        val still = keptStill(context)
        // One that is no longer kept still, or in use, needn't wait.
        store.takeHeld(ShaderStill.count.value, still)
        val due = toUpdate(
            Shaders.names, { Shaders.source(context, it) }, store::origin, listing.shaders, BuildConfig.VERSION_NAME, store::waiting,
        )
        val (updated, whole) = each(store, due) { e, code -> store.update(e, code, ShaderStill.count.value.takeIf { still(e.name) }) }
        line(updated)?.let { say(context, it) }
        return whole
    }

    /** Downloads each of [entries] and has [take] take it: the names of those it took, for the log, and whether no download failed. */
    private fun each(store: ShaderStore, entries: List<SharedShader>, take: (SharedShader, String) -> Boolean): Pair<List<String>, Boolean> {
        var whole = true
        val taken = entries.mapNotNull { e ->
            try {
                val code = store.download(e)
                if (!take(e, code)) return@mapNotNull null
                val meta = ShaderMeta.parse(code)
                PluginUpdates.label(meta.title ?: e.title, meta.version ?: e.version, e.name)
            } catch (_: IOException) {
                whole = false
                null
            } catch (_: IllegalStateException) {
                null
            }
        }
        return taken to whole
    }

    private fun say(context: Context, text: String) = LogRepository.get(context).add(LogKind.INFO, text)
}
