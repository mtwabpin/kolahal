// LAST_UPDATED: [2026-12-22 Tue 23:45]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PluginDb
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptScheduler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * `plugin data <name> [clear]`: what a plugin keeps as a table in the log, and Clear with the log's
 * Undo, which puts back exactly what was there. Its code and options stay.
 */
@RunWith(AndroidJUnit4::class)
class PluginDataCommandTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)

    /** The Undo bars the commands offered: their words and their Undo. */
    private val offered = mutableListOf<Pair<String, () -> Unit>>()

    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun offerUndo(text: String, undo: () -> Unit) {
            offered += text to undo
        }
    })

    @get:Rule
    val logLines = LogLinesSince()

    @After
    fun tearDown() {
        for (s in scripts.all().filter { it.name.startsWith(PREFIX) }) {
            ScriptScheduler.cancel(context, s.id)
            scripts.delete(s.id)
            ScriptOptions(context).set(s.name, "mode", null)
        }
    }

    private fun create(code: String = "return 1"): Script = scripts.create(PREFIX, ScriptLang.LUA, code, true)

    private fun store(s: Script) = KvStore(context, ScriptRepository.scopeOf(s.id))

    @Test
    fun listsWhatItKeepsSortedByKeyOneLineEach() {
        val s = create()
        store(s).set("zeta", "last")
        store(s).set("alpha", "first\nsecond")
        val lines = commands.lines("plugin data $PREFIX")
        assertEquals(LogKind.INFO, lines[0].kind)
        assertTrue(lines[0].text, lines[0].text.startsWith("What $PREFIX keeps: 2 keys · "))
        assertTrue(lines[0].text, "'plugin data $PREFIX clear' clears it" in lines[0].text)
        val table = lines[1].text
        // Sorted by key, each value on one line of the table.
        assertTrue(table, table.indexOf("alpha") in 0 until table.indexOf("zeta"))
        assertTrue(table, "first second" in table)
        assertEquals(2, lines.size)
    }

    @Test
    fun aPluginThatKeepsNothingSaysSo() {
        create()
        assertEquals(listOf("$PREFIX keeps no data"), commands.run("plugin data $PREFIX"))
        assertEquals(listOf("$PREFIX keeps no data"), commands.run("plugin data $PREFIX clear"))
        assertTrue(offered.isEmpty())
    }

    @Test
    fun clearEmptiesItAndUndoPutsBackExactlyWhatWasThere() {
        val s = create("-- @option mode a The mode\nreturn 1")
        ScriptOptions(context).set(s.name, "mode", "b")
        store(s).set("count", "3")
        store(s).set("seen", "x")
        val before = store(s).all()

        val lines = commands.run("plugin data $PREFIX clear")
        assertEquals(listOf("Cleared what $PREFIX keeps, 2 keys\nIts code and settings stay"), lines)
        assertEquals(emptyMap<String, String>(), store(s).all())
        // Its code and options stay.
        assertEquals("-- @option mode a The mode\nreturn 1", scripts.byId(s.id)?.code)
        assertEquals("b", ScriptOptions(context).values(s.name, com.mtwabpin.kolahal.script.ScriptMeta.options(s.code))["mode"])

        // A key the plugin set after the clear goes on Undo: the store is as it was.
        store(s).set("new", "1")
        val (text, undo) = offered.single()
        assertEquals("$PREFIX's data cleared", text)
        undo()
        assertEquals(before, store(s).all())
    }

    /** The tables a plugin made go and come back with its keys, also when it has no keys. */
    @Test
    fun itsDatabaseIsClearedAndPutBackToo() {
        val s = create()
        val file = PluginDb.file(context, s.id)
        PluginDb.open(file).use { it.execSQL("CREATE TABLE weight (day TEXT)") }
        val shown = commands.run("plugin data $PREFIX").single()
        assertTrue(shown, shown.startsWith("What $PREFIX keeps: Database "))

        assertEquals(listOf("Cleared what $PREFIX keeps, its database\nIts code and settings stay"), commands.run("plugin data $PREFIX clear"))
        assertFalse(file.exists())
        offered.single().second()
        PluginDb.open(file).use { db ->
            assertTrue(db.rawQuery("SELECT name FROM sqlite_master WHERE name = 'weight'", null).use { it.moveToFirst() })
        }
    }

    @Test
    fun aWrongWordOrNoNameGivesTheUsage() {
        create()
        assertEquals(listOf("Usage: plugin data <name> [clear]"), commands.run("plugin data"))
        assertEquals(listOf("Usage: plugin data <name> [clear]"), commands.run("plugin data $PREFIX wipe"))
        assertTrue(commands.run("plugin data ${PREFIX}nope").single().startsWith("No plugin named"))
    }

    private companion object {
        const val PREFIX = "pdtest"
    }
}
