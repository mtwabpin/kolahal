// LAST_UPDATED: [2026-12-25 Fri 00:34]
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
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.widgets.ShaderUses
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Installed shaders update by themselves, as plugins do and with them: `PluginUpdates` reads kolahal-scripts' list once a day
 * when home shows, for both, under the one setting (`plugins.auto-update`), and [update] is its part for shaders.
 * - Only those installed from kolahal-scripts that nobody edited, to the list's newer version ([toUpdate]). One that needs a
 *   newer Kolahal, or that this phone can't compile, isn't taken: the version at hand stays ([ShaderStore.update]). The latter isn't
 *   downloaded again until the list has another one or Android was updated ([ShaderStore.refused]).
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

    /** When all was done but shaders that the list doesn't have ([absences]), in this process: the next day's list may. */
    @Volatile
    private var lastDone: Long? = null

    /** Looks again the next time home shows. */
    fun again() {
        left = true
        lastTry = null
        lastDone = null
    }

    /** That the list was without a shader a backup wants: on how many days in a row it was read ([times]), and the last of them ([day]). */
    data class Absence(val times: Int, val day: Long)

    /** On so many days in a row the list is without a wanted shader before it is given up. */
    internal const val MAX_ABSENCES = 3

    /**
     * The absences of the wanted shaders [missing] from the list read on [today], after those [before]. It counts once a day, and
     * only a list that was read [well]: this version's own. The general one, read while that isn't published, may lack them.
     */
    internal fun absences(before: Map<String, Absence>, missing: Collection<String>, well: Boolean, today: Long): Map<String, Absence> =
        missing.mapNotNull { name ->
            val was = before[name]
            val now = if (!well || was?.day == today) was else Absence((was?.times ?: 0) + 1, today)
            now?.let { name to it }
        }.toMap()

    /**
     * The shaders that update, each with its entry in [list]: installed from kolahal-scripts ([originOf]: what was recorded
     * at install), with the code that came ([codeOf]), whose entry has another file and doesn't need a Kolahal newer than
     * [kolahal]. Not to a version that the user undid ([com.mtwabpin.kolahal.script.UndoneUpdate]). [waiting]: the SHA-256
     * of a version that is here already and waits; that one isn't fetched again. [refused]: that of one this
     * phone couldn't draw, which isn't either.
     */
    internal fun toUpdate(
        installed: List<String>,
        codeOf: (String) -> String?,
        originOf: (String) -> SharedShaders.Origin?,
        list: List<SharedShader>,
        kolahal: String,
        waiting: (String) -> String? = { null },
        refused: (String) -> String? = { null },
    ): List<SharedShader> {
        val official = list.filter { it.source == ScriptCatalog.SOURCE }.associateBy { it.name }
        return installed.mapNotNull { name ->
            val e = official[name] ?: return@mapNotNull null
            val origin = originOf(name)?.takeIf { it.source == ScriptCatalog.SOURCE } ?: return@mapNotNull null
            e.takeIf {
                SharedShaders.state(e, codeOf(name), origin, kolahal) == ScriptCatalog.State.UPDATE_AVAILABLE && e.sha256 != origin.undone &&
                    waiting(name) != e.sha256 && refused(name) != e.sha256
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
        if (!PluginUpdates.checkDue(true, lastDone, lastTry, now)) return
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
                    // Unless a backup asked again meanwhile.
                    if (done && !left && ShaderStore(app).wanted().isNotEmpty()) {
                        lastDone = now
                        left = true
                    }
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
     * each that the list has was looked at; false to try again later, as offline. One that [ShaderStore] refuses, or whose name is
     * taken, isn't asked for again, and a line says why ([notRestored]).
     * One the list doesn't have stays wanted for the next days' lists, until it was missing [MAX_ABSENCES] times ([absences]).
     */
    internal fun installWanted(context: Context): Boolean {
        val catalog = ScriptCatalog(context)
        val store = ShaderStore(context, catalog)
        val taken = store.wantedButTaken()
        val wanted = store.wanted()
        if (taken.isNotEmpty()) {
            store.want(wanted)
            say(context, notRestored(taken.keys, taken.values))
        }
        if (wanted.isEmpty()) return true
        val source = catalog.sources().firstOrNull { it.builtIn } ?: return true
        val listing = catalog.listing(source)
        if (listing.error != null) return false
        val (installed, refused, whole) = each(store, listing.shaders.filter { it.name in wanted }) { e, code ->
            store.install(e, code)
            true
        }
        if (installed.isNotEmpty()) say(context, "Shaders installed from your backup: ${installed.joinToString()}")
        if (refused.isNotEmpty()) {
            store.want(store.wanted() - refused.keys)
            say(context, notRestored(refused.keys, refused.values))
        }
        if (!whole) return false
        val missing = wanted - listing.shaders.map { it.name }.toSet()
        val well = listing.shaders.any { it.folder != null && it.folder == ScriptSources.folderOf(BuildConfig.VERSION_NAME) }
        val counted = absences(store.absences, missing, well, System.currentTimeMillis() / PluginUpdates.DAY_MS)
        val gone = counted.filterValues { it.times >= MAX_ABSENCES }.keys
        // A backup that came in meanwhile may want more.
        store.want(store.wanted() - (wanted - missing.toSet()).toSet() - gone)
        store.absences = counted - gone
        if (gone.isNotEmpty()) say(context, notRestored(gone, listOf("${ScriptCatalog.SOURCE} doesn't have ${if (gone.size == 1) "it" else "them"}")))
        return true
    }

    /** The log line that names the shaders of a backup that don't come, with [why] under it, one reason to a line. */
    internal fun notRestored(names: Collection<String>, why: Collection<String>): String =
        (listOf("Not restored from your backup: ${names.joinToString()}") + why).joinToString("\n")

    /** What `PluginUpdates` runs from its one read of the list: updates each shader that [toUpdate] names. True when no download failed. */
    internal fun update(context: Context, catalog: ScriptCatalog, listing: ScriptCatalog.Listing): Boolean {
        val store = ShaderStore(context, catalog)
        val still = keptStill(context)
        // One that is no longer kept still, or in use, needn't wait.
        store.takeHeld(ShaderStill.count.value, still)
        val due = toUpdate(
            Shaders.names, { Shaders.source(context, it) }, store::origin, listing.shaders, BuildConfig.VERSION_NAME, store::waiting,
            store::refused,
        )
        val (updated, _, whole) = each(store, due) { e, code -> store.update(e, code, ShaderStill.count.value.takeIf { still(e.name) }) }
        line(updated)?.let { say(context, it) }
        return whole
    }

    /** What [each] did: the shaders [taken], named for the log, why each of the others was [refused], by name, and whether no download failed ([whole]). */
    private data class Done(val taken: List<String>, val refused: Map<String, String>, val whole: Boolean)

    /** Downloads each of [entries] and has [take] take it. */
    private fun each(store: ShaderStore, entries: List<SharedShader>, take: (SharedShader, String) -> Boolean): Done {
        var whole = true
        val refused = LinkedHashMap<String, String>()
        val taken = entries.mapNotNull { e ->
            try {
                val code = store.download(e)
                if (!take(e, code)) return@mapNotNull null
                val meta = ShaderMeta.parse(code)
                PluginUpdates.label(meta.title ?: e.title, meta.version ?: e.version, e.name)
            } catch (_: IOException) {
                whole = false
                null
            } catch (no: IllegalStateException) {
                refused[e.name] = no.message ?: "${e.name} can't be used"
                null
            }
        }
        return Done(taken, refused, whole)
    }

    private fun say(context: Context, text: String) = LogRepository.get(context).add(LogKind.INFO, text)
}
