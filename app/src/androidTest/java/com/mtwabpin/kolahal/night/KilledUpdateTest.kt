// LAST_UPDATED: [2026-12-23 Wed 23:28]
// REVIEWED: no
package com.mtwabpin.kolahal.night

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.script.LibraryTakeover
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.random.Random

/**
 * The first start after an update from 1.15, killed at any moment: nothing of the user's is lost.
 *
 * - [stoppedAtAnyWrite] runs by itself: the shaders' and the plugins' move, in this process, each stopped at random writes
 *   again and again before it may finish. A stopped write is lost, left half done, or done without the caller knowing.
 *   `--class com.mtwabpin.kolahal.night.KilledUpdateTest`, with `--arg seed=` and `--arg rounds=`.
 * - [seed] and [check] are for `tools/night-killed.sh`, which really kills the process: a test can't, as it lives in it.
 *   [seed] makes the data that 1.15 leaves behind, and [check] compares it after the kills. Without `phase` they are skipped.
 *
 * The seeded database is this version's, with the version number and the column taken back to 1.15's. The app's own data is
 * replaced by [seed]; the script keeps it and puts it back.
 */
@RunWith(AndroidJUnit4::class)
@NightTest
class KilledUpdateTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val shared = SharedPlugins()
    private val expected = File(context.filesDir, "night-expected.json")

    /** The shaders of 1.15, as the box has them. */
    private val box: Map<String, String> by lazy {
        buildMap {
            ZipInputStream(context.assets.open(ShaderBox.ASSET)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    if (name.endsWith(".agsl")) put(name.removeSuffix(".agsl"), zip.readBytes().toString(Charsets.UTF_8))
                }
            }
        }
    }

    // ---- in this process ----

    private class Killed : RuntimeException("killed here")

    @Test
    fun stoppedAtAnyWrite() {
        val findings = Findings("killed-in-process")
        val seed = argument("seed")?.toLongOrNull() ?: (System.currentTimeMillis() % 1_000_000)
        val rounds = argument("rounds")?.toIntOrNull() ?: 60
        val random = Random(seed)
        repeat(rounds) { round -> findings.watch("shaders, seed $seed, round $round") { shaders(findings, random, "shaders, seed $seed, round $round") } }
        plugins(findings, random, rounds, seed)
        findings.assertNone()
    }

    /** The box moved in a folder of the test's own. Each stop is a new process: a new [ShaderBox] on the same folder. */
    private fun shaders(findings: Findings, random: Random, done: String) {
        val dir = File(context.cacheDir, "night-shaders").apply { deleteRecursively(); mkdirs() }
        try {
            val recorded = HashMap<String, String>()
            val mine = "// the user's own\n" + box.getValue("pond")
            File(dir, "pond.agsl").writeText(mine)
            File(dir, "night-mine.agsl").writeText(mine)
            val gone = "rain"
            var left = 0
            fun open() = ShaderBox(
                dir, { true }, { context.assets.open(ShaderBox.ASSET) },
                write = { file, code ->
                    if (left-- == 0) {
                        when (random.nextInt(3)) {
                            0 -> Unit
                            // As Shaders.write: the other name first, so what is half written is never the shader itself.
                            1 -> File(dir, file.name + ".part").writeText(code.take(code.length / 2))
                            else -> Shaders.write(file, code)
                        }
                        throw Killed()
                    }
                    Shaders.write(file, code)
                },
                lock = this,
            )
            left = Int.MAX_VALUE
            open().removed(gone)
            repeat(random.nextInt(1, 7)) {
                left = random.nextInt(ShaderBox.NAMES.size + 2)
                try {
                    open().move { recorded += it }
                } catch (_: Killed) {
                }
                // Between two starts every shader still answers, from its file or from the box.
                val now = open()
                for (name in ShaderBox.NAMES - gone - "pond") {
                    val code = File(dir, "$name.agsl").takeIf { it.exists() }?.readText() ?: now.code(name)
                    if (code != box[name]) findings.add(done, "between two starts $name is ${if (code == null) "missing" else "changed"}")
                }
            }
            left = Int.MAX_VALUE
            open().move { recorded += it }
            for (name in ShaderBox.NAMES - gone - "pond") {
                val code = File(dir, "$name.agsl").takeIf { it.exists() }?.readText()
                if (code != box[name]) findings.add(done, "$name is ${if (code == null) "missing" else "changed"} at the end")
                if (recorded[name] != box[name]) findings.add(done, "$name isn't recorded as a shared one")
            }
            for (name in listOf("pond", "night-mine")) if (File(dir, "$name.agsl").readText() != mine) findings.add(done, "the user's $name changed")
            if ("pond" in recorded) findings.add(done, "the user's pond is recorded as a shared one")
            if (File(dir, "$gone.agsl").exists()) findings.add(done, "$gone, which the user removed, came back")
            if (!open().finished()) findings.add(done, "it isn't done at the end")
        } finally {
            dir.deleteRecursively()
        }
    }

    /** The library's plugins taken over, with the preferences' writes stopped. The real stores, put back after. */
    private fun plugins(findings: Findings, random: Random, rounds: Int, seed: Long) {
        val stores = listOf(Stores.SCRIPT_LIBRARY, Stores.SCRIPT_CATALOG, Stores.LIBRARY_UPDATES).map { it.open(context) }
        val saved = stores.map { it.all.toMap() }
        val library = library()
        val taken = library.filter { scripts.byName(it.name) != null }
        if (taken.isNotEmpty()) return findings.add("the plugins' move", "plugins named ${taken.map { it.name }} are there already: clear the app's data first")
        val made = ArrayList<Script>()
        try {
            made += library.map { scripts.create(it.name, it.lang, it.code) }
            val before = made.map { scripts.byId(it.id) }
            repeat(rounds) { round ->
                val done = "plugins, seed $seed, round $round"
                findings.watch(done) {
                    stores.forEach { it.edit().clear().commit() }
                    record(library)
                    repeat(random.nextInt(1, 5)) {
                        try {
                            LibraryTakeover.run(StoppedPrefs(context, stopAt = random.nextInt(4), written = random.nextBoolean()))
                        } catch (_: Killed) {
                        }
                    }
                    LibraryTakeover.run(context)
                    origins(findings, library, done)
                    if (made.map { scripts.byId(it.id) } != before) findings.add(done, "a plugin itself changed")
                    if (stores[0].all.isNotEmpty()) findings.add(done, "the library's records are still there")
                }
            }
        } finally {
            made.forEach {
                ScriptScheduler.cancel(context, it.id)
                scripts.delete(it.id)
            }
            stores.zip(saved).forEach { (prefs, was) -> putBack(prefs, was) }
        }
    }

    @SuppressLint("ApplySharedPref")
    private fun putBack(prefs: SharedPreferences, was: Map<String, Any?>) {
        val edit = prefs.edit().clear()
        for ((k, v) in was) when (v) {
            is Boolean -> edit.putBoolean(k, v)
            is Int -> edit.putInt(k, v)
            is Long -> edit.putLong(k, v)
            is Float -> edit.putFloat(k, v)
            is String -> edit.putString(k, v)
            is Set<*> -> edit.putStringSet(k, v.map { it.toString() }.toSet())
        }
        edit.commit()
    }

    /** A context whose preferences are stopped at the commit number [stopAt], which is [written] all the same or not. */
    private class StoppedPrefs(base: Context, private var stopAt: Int, private val written: Boolean) : ContextWrapper(base) {
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val real = super.getSharedPreferences(name, mode)
            return object : SharedPreferences by real {
                override fun edit(): SharedPreferences.Editor = Edit(real.edit())
            }
        }

        private inner class Edit(private val real: SharedPreferences.Editor) : SharedPreferences.Editor {
            private inline fun after(change: () -> Unit): SharedPreferences.Editor {
                change()
                return this
            }

            override fun putString(key: String?, value: String?) = after { real.putString(key, value) }
            override fun putStringSet(key: String?, values: MutableSet<String>?) = after { real.putStringSet(key, values) }
            override fun putInt(key: String?, value: Int) = after { real.putInt(key, value) }
            override fun putLong(key: String?, value: Long) = after { real.putLong(key, value) }
            override fun putFloat(key: String?, value: Float) = after { real.putFloat(key, value) }
            override fun putBoolean(key: String?, value: Boolean) = after { real.putBoolean(key, value) }
            override fun remove(key: String?) = after { real.remove(key) }
            override fun clear() = after { real.clear() }
            override fun commit(): Boolean {
                if (stopAt-- == 0) {
                    if (written) real.commit()
                    throw Killed()
                }
                return real.commit()
            }

            override fun apply() {
                commit()
            }
        }
    }

    // ---- the plugins of 1.15's library ----

    /** One plugin as 1.15 leaves it: its [code] now, what the library [recorded] for it, and the [origin] it must have after. */
    private class Kept(val name: String, val lang: ScriptLang, val code: String, val recorded: String?, val origin: String?)

    private fun library(): List<Kept> {
        val past = LibraryTakeover.parsePast(context.assets.open("library-1.15.txt").bufferedReader().use { it.readLines() })
        val known = shared.entries.filter { p -> LibraryTakeover.fingerprint(shared.code(p)) in past[p.file].orEmpty() }
        assertTrue("only ${known.size} of the shared plugins are still as in 1.15's library", known.size >= 4)
        val plain = known.drop(2).take(6).map { p -> shared.code(p).let { Kept(p.name, p.lang, it, recorded = it, origin = it) } }
        val edited = known[0].let { p -> shared.code(p).let { Kept(p.name, p.lang, "$it\n", recorded = it, origin = it) } }
        val unrecorded = known[1].let { p -> shared.code(p).let { Kept(p.name, p.lang, it, recorded = null, origin = it) } }
        return plain + edited + unrecorded + Kept("zznight-own", ScriptLang.LUA, "log('my own')", recorded = null, origin = null)
    }

    @SuppressLint("ApplySharedPref")
    private fun record(library: List<Kept>) {
        val edit = Stores.SCRIPT_LIBRARY.open(context).edit()
        for (k in library) if (k.recorded != null) edit.putString("installed:${k.name}", k.recorded)
        edit.commit()
    }

    private fun origins(findings: Findings, library: List<Kept>, done: String) {
        val catalog = ScriptCatalog(context)
        for (k in library) {
            val now = catalog.origin(k.name)
            if (now?.code != k.origin) findings.add(done, "${k.name}'s origin is ${if (now == null) "missing" else "another text"}")
            if (now != null && now.source != ScriptCatalog.SOURCE) findings.add(done, "${k.name}'s source is ${now.source}")
        }
    }

    // ---- for tools/night-killed.sh ----

    @Test
    fun seed() {
        assumeTrue("only for tools/night-killed.sh", argument("phase") == "seed")
        // This process started as the app does, and its own first start's work must be over before it is undone.
        Thread.sleep(8_000)
        val todos = TodoStore.get(context)
        repeat(20) { todos.add("Night todo $it", description = "with words", pinned = it == 0, tags = listOf("night")) }
        val notes = NoteStore.get(context)
        repeat(20) { notes.add("Night note $it\nשלום 😀", pinned = it == 0) }
        val reminders = ReminderStore.get(context)
        repeat(5) { reminders.add(System.currentTimeMillis() + (it + 2) * 86_400_000L, "Night reminder $it") }
        val prefs = AppPrefs.get(context)
        prefs.setAlias("zznight", "echo night")
        FeedRepository.get(context).add("https://night.invalid/feed.xml", "Night feed")
        for (k in library()) {
            scripts.byName(k.name)?.let { scripts.delete(it.id) }
            val s = scripts.create(k.name, k.lang, k.code)
            // No timer runs anything while the script kills the process.
            ScriptScheduler.cancel(context, s.id)
        }
        val config = Config.get(context)
        for ((key, value) in CONFIG) config.keep(key, value)
        // Each of them is on the storage before the process ends.
        Stores.PREFS.forEach { it.open(context).edit().commit() }

        // Now back to what 1.15 left: its shaders were in the app, and its plugins recorded as the library's.
        val dir = File(context.filesDir, Shaders.DIR)
        dir.deleteRecursively()
        dir.mkdirs()
        val mine = "// the user's own\n" + box.getValue("pond")
        File(dir, "pond.agsl").writeText(mine)
        File(dir, "night-mine.agsl").writeText(mine)
        cleared(Stores.SHADER_CATALOG.open(context))
        cleared(Stores.SCRIPT_CATALOG.open(context))
        cleared(Stores.SCRIPT_LIBRARY.open(context))
        cleared(Stores.LIBRARY_UPDATES.open(context))
        record(library())
        Stores.LAUNCHER.open(context).edit().putBoolean(Stores.INTRO_SHOWN, true).remove("repaired_for").commit()
        expected.writeText(state().toString())
        val db = Db.get(context).writableDatabase
        // The column came with this version. Older Androids can't drop one, and the upgrade then finds it there.
        runCatching { db.execSQL("ALTER TABLE scripts DROP COLUMN keeps_internet") }
        db.version = 16
        db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
    }

    @SuppressLint("ApplySharedPref")
    private fun cleared(prefs: SharedPreferences) {
        prefs.edit().clear().commit()
    }

    @Test
    fun check() {
        assumeTrue("only for tools/night-killed.sh", argument("phase") == "check")
        val findings = Findings("killed")
        val done = "after round ${argument("round") ?: "?"}"
        assertTrue("nothing was seeded", expected.exists())
        val before = JSONObject(expected.readText())
        val now = state()
        for (part in before.keys()) {
            val was = before.getJSONArray(part).let { a -> List(a.length()) { a.getString(it) } }
            val has = now.getJSONArray(part).let { a -> List(a.length()) { a.getString(it) } }
            for (lost in was - has.toSet()) findings.add(done, "$part: lost or changed: ${lost.take(200)}")
            for (extra in has - was.toSet()) findings.add(done, "$part: new or changed: ${extra.take(200)}")
            if (was.size != has.size) findings.add(done, "$part: ${was.size} before, ${has.size} now")
        }
        findings.watch("$done, the plugins' origins") { origins(findings, library(), done) }
        findings.watch("$done, the shaders") {
            val dir = File(context.filesDir, Shaders.DIR)
            val mine = "// the user's own\n" + box.getValue("pond")
            for (name in listOf("pond", "night-mine")) {
                if (File(dir, "$name.agsl").takeIf { it.exists() }?.readText() != mine) findings.add(done, "the user's shader $name is lost or changed")
            }
            val store = ShaderStore(context)
            for (name in ShaderBox.NAMES - "pond") {
                val code = File(dir, "$name.agsl").takeIf { it.exists() }?.readText()
                if (code != box[name]) findings.add(done, "the shader $name is ${if (code == null) "missing" else "changed"}")
                if (store.recorded(name) == null) findings.add(done, "the shader $name isn't recorded as a shared one")
            }
            if (!File(dir, "box-done").exists()) findings.add(done, "the shaders' move isn't done")
            dir.list().orEmpty().filter { it.endsWith(".part") }.forEach { findings.add(done, "a half written file is left: $it") }
        }
        val integrity = Db.get(context).readableDatabase.rawQuery("PRAGMA integrity_check", null).use { c -> if (c.moveToFirst()) c.getString(0) else "no answer" }
        if (integrity != "ok") findings.add(done, "the database is damaged: $integrity")
        findings.assertNone()
    }

    /** All that is the user's, as lines of text by kind. */
    private fun state(): JSONObject {
        val config = Config.get(context)
        fun lines(all: Iterable<Any?>) = JSONArray(all.map { it.toString() })
        return JSONObject()
            .put("todos", lines(TodoStore.get(context).all()))
            .put("notes", lines(NoteStore.get(context).all()))
            .put("reminders", lines(ReminderStore.get(context).all()))
            .put("aliases", lines(AppPrefs.get(context).aliases().toSortedMap().entries))
            .put("feeds", lines(FeedRepository.get(context).all().map { "${it.id} ${it.url}" }))
            .put("settings", lines(CONFIG.keys.map { "${it.key} ${config.stored(it)}" }))
            // What a run changes (when it ran last) isn't the user's.
            .put("plugins", lines(scripts.all().sortedBy { it.id }.map { listOf(it.id, it.name, it.lang, it.enabled, it.notify, it.intervalMin, it.atTimes, it.access.toSortedMap(), it.code.hashCode()) }))
    }

    private companion object {
        val CONFIG = mapOf(Keys.CLOCK_24H to "on", Keys.HOME_STYLE to "tty", Keys.SCREEN_SHADER to "pond", Keys.WIDGETS_SHOW to "on")
    }
}
