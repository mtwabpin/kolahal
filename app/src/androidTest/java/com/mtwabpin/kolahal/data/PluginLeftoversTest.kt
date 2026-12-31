// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentValues
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginDataFiles
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptRun
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.shader.ShaderValues
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * What a plugin keeps is in some twenty places, by its name or its id. This fills them, renames the plugin and deletes it, and then
 * looks everywhere, not only where it filled: what is left under the old name, the new one or the id would go to the next plugin of
 * that name, or stay on the phone for good. A new place needs a line in [fill].
 */
@RunWith(AndroidJUnit4::class)
class PluginLeftoversTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val first = "lo-first"
    private val second = "lo-second"

    @After
    fun tearDown() {
        for (name in listOf(first, second)) repo.byName(name)?.let { repo.delete(it.id) }
    }

    /** Puts something in each place that belongs to the plugin [id], called [name]. */
    private fun fill(id: Long, name: String) {
        val options = ScriptOptions(context)
        options.set(name, "city", "Pune")
        options.set(name, "city", "Agra", widget = "2")
        SecretStore(context).set(name, "KEY", "value-1234", listOf("example.com"))
        StatusLines.set(context, name, "its line", StatusLines.encodeExtras(0.5f, null))
        ShaderValues.give(context, name, "level", "0.5")
        for (scope in listOf(Stores.WIDGET, Stores.WIDGET_META)) for (key in listOf(name, "$name#2")) KvStore(context, scope).set(key, "{}")
        ScriptCatalog(context).record(name, "{}")
        PluginPack.put(context, name, mapOf("glow" to "half4 main(float2 p) { return half4(1); }")) {}
        KvStore(context, ScriptRepository.scopeOf(id)).set("seen", "42")
        KvStore(context, Stores.PLUGIN_FOLDERS).set("$id", "content://example/tree/one")
        KvStore(context, Stores.WORKER).run {
            set("wallpaper:$id", "1")
            set(ScriptRun.errorKey(id, ""), "failed")
            set(ScriptRun.errorKey(id, "2"), "failed")
        }
        Db.get(context).writableDatabase.insertOrThrow(PlannedRuns.TABLE, null, ContentValues().apply {
            put("script", id)
            put("id", "later")
            put("at", System.currentTimeMillis() + 86_400_000)
        })
        PluginDb.file(context, id).apply { parentFile!!.mkdirs() }.writeText("a database")
        PluginDataFiles.want(context, id, listOf(PluginDataFiles.take(context, id, "words.json", "[]".byteInputStream())))
        PluginDataFiles.database(context, id).writeText("a database")
        EditorTexts.unsaved(context, id).apply { parentFile!!.mkdirs() }.writeText("{}")
    }

    /**
     * Everything Kolahal has stored, a line for each: the rows of the tables that name plugins, the keys of the preference files, and
     * the files. Not the log, whose lines keep the name they were written with.
     */
    private fun everything(): Set<String> = buildSet {
        val db = Db.get(context).readableDatabase
        for ((table, columns) in listOf("kv" to "scope || ' ' || k", "scripts" to "id || ' ' || name", PlannedRuns.TABLE to "script || ' ' || id"))
            db.rawQuery("SELECT $columns FROM $table", null).use { c -> while (c.moveToNext()) add("$table ${c.getString(0)}") }
        for (file in Stores.PREFS) file.open(context).all.keys.forEach { add("$file $it") }
        for (folder in listOf(context.filesDir, context.noBackupFilesDir, context.getDatabasePath("kolahal.db").parentFile!!))
            folder.walkTopDown().forEach { add("file " + it.relativeTo(folder.parentFile!!).path.replace(File.separatorChar, ' ')) }
    }

    /** Those of [stored] that have the word [name]: `option:lo-first#2`, `script:12`, `12.db`. */
    private fun of(name: String, stored: Set<String>): List<String> =
        stored.filter { Regex("(^|[ :])${Regex.escape(name)}($|[ #.:])").containsMatchIn(it) }.sorted()

    @Test
    fun aRenamedAndDeletedPluginLeavesNothing() {
        val before = everything()
        val id = repo.create(first, ScriptLang.LUA, "return 1", enabled = false).id
        fill(id, first)
        val filled = of(first, everything() - before)
        // The test looks in the right places: nothing it filled goes unseen.
        assertEquals(
            "$filled", emptyList<String>(),
            listOf("kv option:$first city", "kv option:$first#2 city", "kv secret:$first KEY", "kv status $first", "kv shader.values $first", "kv widget $first#2", "script_catalog installed:$first") - filled.toSet(),
        )

        repo.rename(id, second)
        assertEquals(emptyList<String>(), of(first, everything() - before))

        repo.delete(id)
        val left = everything() - before
        assertEquals(emptyList<String>(), of(second, left))
        assertEquals(emptyList<String>(), of("$id", left))
    }
}
