// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import android.content.ClipboardManager
import android.database.sqlite.SQLiteDatabase
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Lab's Tables, on databases of its own: reading any table, never a secret, and never a crash. */
@RunWith(AndroidJUnit4::class)
class TablesPageTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val plugins = TableReader.pluginsFolder(context)
    private val pluginsWere = plugins.exists()
    private val open = ArrayList<SQLiteDatabase>()

    /** A database in WAL mode, kept open as the app keeps its own, so that what is written is still beside the file. */
    private fun database(file: File, vararg statements: String): SQLiteDatabase {
        file.parentFile!!.mkdirs()
        SQLiteDatabase.deleteDatabase(file)
        return SQLiteDatabase.openOrCreateDatabase(file, null).also { db ->
            open += db
            db.enableWriteAheadLogging()
            statements.forEach(db::execSQL)
        }
    }

    private fun own(vararg statements: String) = database(context.getDatabasePath(DB), *statements)

    @After
    fun tearDown() {
        open.forEach { it.close() }
        SQLiteDatabase.deleteDatabase(context.getDatabasePath(DB))
        SQLiteDatabase.deleteDatabase(File(plugins, PLUGIN))
        if (!pluginsWere) plugins.delete()
    }

    private val odd = arrayOf(
        "CREATE TABLE \"a\"\"b\" (\"select\" INTEGER PRIMARY KEY, \"x y\" TEXT, at INTEGER, data BLOB, big TEXT)",
        "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 250) " +
                "INSERT INTO \"a\"\"b\" SELECT i, 'word ' || i, 1766400000000, NULL, NULL FROM n",
        "UPDATE \"a\"\"b\" SET data = zeroblob(34) WHERE \"select\" = 250",
        // Three million characters: more than Android's cursor holds.
        "UPDATE \"a\"\"b\" SET big = hex(zeroblob(1500000)) WHERE \"select\" = 249",
    )

    private val byKey = arrayOf(
        "CREATE TABLE bykey (name TEXT, n REAL, note TEXT, PRIMARY KEY (name, n)) WITHOUT ROWID",
        "INSERT INTO bykey VALUES ('it''s', 1.5, 'second'), ('b', 2.25, 'first')",
    )

    @Test
    fun aTableIsReadAPageAtATime() {
        own(*odd)
        TableReader(context, DB).use { reader ->
            val sql = reader.sql("a\"b")
            val first = reader.page(sql, sql.defaultSort, emptyList(), 0)
            assertEquals(100, first.size)
            assertEquals(listOf("250", "word 250", "1766400000000", "34 bytes", "NULL"), first[0].cells.map { it.text })
            assertEquals("a cell is cut short", 200, first[1].cells[4].text.length)
            assertEquals("50", reader.page(sql, sql.defaultSort, emptyList(), 200)[0].cells[0].text)
            assertEquals(50, reader.page(sql, sql.defaultSort, emptyList(), 200).size)
            assertEquals("1", reader.page(sql, Tables.Sort(0, false), emptyList(), 0)[0].cells[0].text)
            // Every word, anywhere, and a % is only a %.
            assertEquals(listOf("25"), reader.page(sql, sql.defaultSort, listOf("word 25", "d 25"), 0).map { it.cells[0].text }.filter { it.length == 2 })
            assertEquals(0L, reader.count(sql, listOf("%")))
            assertEquals(250L, reader.count(sql, listOf("WORD")))

            val big = reader.fields(sql, first[1])!!.last()
            assertEquals(Tables.VALUE_MAX, big.cell.text.length)
            assertEquals(3_000_000L, big.length)
            assertTrue(big.cut)
        }
    }

    @Test
    fun aTableWithoutRowNumbersIsReadByItsKey() {
        own(*byKey)
        TableReader(context, DB).use { reader ->
            val sql = reader.sql("bykey")
            val rows = reader.page(sql, sql.defaultSort, emptyList(), 0)
            assertEquals(listOf("b", "it's"), rows.map { it.cells[0].text })
            assertEquals("1.5", rows[1].cells[1].text)
            assertEquals("second", reader.fields(sql, rows[1])!!.last().cell.text)
        }
    }

    @Test
    fun theConnectionCanOnlyRead() {
        own("CREATE TABLE t (a)", "INSERT INTO t VALUES (1)")
        val before = context.getDatabasePath(DB).readBytes()
        val databases = TableReader.databases(context)
        assertTrue(databases.any { it.id == "kolahal.db" || it.id == DB })
        assertTrue("reading changed the file", before.contentEquals(context.getDatabasePath(DB).readBytes()))
        // One that isn't there isn't made.
        val none = context.getDatabasePath("tables-none.db")
        try {
            TableReader(context, none.name).use { it.tables() }
            fail("read a database that isn't there")
        } catch (_: Exception) {
        }
        assertFalse(none.exists())
    }

    /** A damaged file says so. Android's own handling would delete it. */
    @Test
    fun aDamagedDatabaseIsKept() {
        val file = context.getDatabasePath(DB).apply { parentFile!!.mkdirs(); writeText("not a database ".repeat(400)) }
        assertNotNull(TableReader.databases(context).first { it.id == DB }.problem)
        assertTrue(file.exists())
        assertEquals(6000L, file.length())
    }

    @Test
    fun aPluginsDatabaseIsListedByThePlugin() {
        database(
            File(plugins, PLUGIN),
            "CREATE TABLE \"a/b:c\" (x)",
            "CREATE VIEW looks AS SELECT 1",
            "CREATE VIRTUAL TABLE words USING fts4(body)",
            "INSERT INTO words VALUES ('hello there')",
        )
        File(plugins, "notes.db").writeText("not a plugin's")
        try {
            val found = TableReader.databases(context)
            assertTrue(found.none { "notes" in it.id || it.id == Tables.PLUGINS || it.id.endsWith("-wal") })
            // Its plugin is gone, so it has its file's name.
            val database = found.single { it.id == "plugins/$PLUGIN" }
            assertEquals(PLUGIN, database.title)
            assertTrue(database.plugin)
            // Kolahal's own come first, the main one before the rest. WorkManager's comes last.
            val work = "androidx.work.workdb"
            assertTrue(found.indexOf(database) > found.indexOfLast { !it.plugin && it.id != work })
            assertTrue(found.indexOfFirst { it.id == "kolahal.db" } <= 0)
            assertTrue(found.none { it.id == work } || found.last().id == work)
            assertEquals(listOf("a/b:c", "words"), database.tables.map { it.name })
        } finally {
            File(plugins, "notes.db").delete()
        }
        TableReader(context, "plugins/$PLUGIN").use { reader ->
            val sql = reader.sql("words")
            assertEquals("hello there", reader.page(sql, sql.defaultSort, emptyList(), 0)[0].cells[0].text)
        }
    }

    private fun show(table: String, database: String = DB) = compose.setContent { GuiTheme { TablePage(Tables.Ref(database, table)) {} } }

    private fun row(text: String) = hasContentDescription(text, substring = true)

    @Test
    fun thePageSortsSearchesAndOpensARow() {
        own(*odd)
        show("a\"b")
        compose.waitForNode(row("select: 250, x y: word 250"))
        compose.waitForNode(hasText("$DB, 250 rows"))
        compose.onNode(hasText("select") and hasStateDescription("Sorted descending")).assertIsDisplayed()

        // The next page is read before the end shows.
        compose.onNodeWithTag("table-rows").performScrollToIndex(99)
        compose.waitFor("the second page isn't read") {
            runCatching { compose.onNodeWithTag("table-rows").performScrollToIndex(150) }.isSuccess
        }
        compose.waitForNode(row("select: 100,"))

        compose.onNode(hasText("select") and hasStateDescription("Sorted descending")).performClick()
        compose.waitForNode(row("select: 1, x y: word 1,"))
        compose.onNode(hasText("select") and hasStateDescription("Sorted ascending")).assertIsDisplayed()

        compose.onNodeWithTag("table-search").performTextReplacement("word 249")
        compose.waitForNode(hasText("$DB, 1 of 250 rows"))
        compose.onNode(row("select: 249,")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasTestTag("table-row-sheet"))
        compose.onNodeWithTag("table-row-sheet").assertIsDisplayed()
        compose.onNodeWithText("1766400000000").assertIsDisplayed()
    }

    /** Side by side its columns would be wider than Compose can lay out. */
    @Test
    fun aTableOfVeryManyColumnsOpens() {
        val names = List(600) { "column_%03d_with_a_name_of_length".format(it) }
        own(
            "CREATE TABLE wide (${names.joinToString { "$it TEXT" }})",
            "INSERT INTO wide (${names.first()}, ${names.last()}) VALUES ('here', 'there')",
        )
        show("wide")
        compose.waitForText(" of 600 columns", substring = true, ms = 30_000)
        val first = row("${names.first()}: here,")
        compose.waitForNode(first)
        compose.onNode(first).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasTestTag("table-row-sheet"), ms = 30_000)
    }

    @Test
    fun aTableThatGoesSaysSo() {
        val db = own(*byKey)
        show("bykey")
        compose.waitForNode(row("name: b,"))
        db.execSQL("DROP TABLE bykey")
        compose.onNodeWithTag("table-search").performTextReplacement("first")
        compose.waitForText("Can't be read: ", substring = true)
        assertTrue(TableReader.databases(context).first { it.id == DB }.tables.isEmpty())
    }

    /** Whether anything on the screen holds [text]: a text, a description, a field's content. */
    private fun onScreen(text: String) = compose.onAllNodes(
        SemanticsMatcher("holds the text") { node -> node.config.any { (_, value) -> text in value.toString() } },
        useUnmergedTree = true,
    ).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun aSecretIsNowhere() {
        own(
            "CREATE TABLE kv (scope TEXT NOT NULL, k TEXT NOT NULL, v TEXT, PRIMARY KEY (scope, k))",
            "INSERT INTO kv VALUES ('script:1', 'plain', 'visible'), ('script:1', 'access_token', '$SECRET'), " +
                    "('option:x', 'site', 'https://me:$SECRET@example.com/feed'), ('secret:/assistant', 'service', '$SECRET')",
        )
        TableReader(context, DB).use { reader ->
            val sql = reader.sql("kv")
            for (sort in listOf(sql.defaultSort, Tables.Sort(2, false), Tables.Sort(2, true))) {
                val rows = reader.page(sql, sort, emptyList(), 0)
                assertEquals(3, rows.count { it.cells[2].kind == Tables.Kind.HIDDEN })
                for (row in rows) {
                    assertFalse(SECRET in Tables.says(sql.columns, row) || SECRET in row.id.orEmpty())
                    assertFalse(SECRET in Tables.copy(reader.fields(sql, row)!!))
                }
            }
            assertEquals(0L, reader.count(sql, listOf(SECRET.take(6))))
            assertEquals(1L, reader.count(sql, listOf("visible")))
        }

        show("kv")
        compose.waitForNode(row("k: service, v: Hidden"))
        compose.waitForNode(row("k: plain, v: visible"))
        assertFalse(onScreen(SECRET))

        compose.onNode(row("k: service")).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasContentDescription("Copy the row") or hasText("Copy"))
        assertFalse(onScreen(SECRET))
        compose.onAllNodes(hasContentDescription("Copy the row") or hasText("Copy")).onFirst().performClick()
        val copied = compose.runOnUiThread {
            context.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
        }
        assertEquals("scope: secret:/assistant\nk: service\nv: Hidden", copied)

        // The sheet slides away before the search under it is used.
        compose.waitFor("the sheet is still there") {
            compose.onAllNodes(hasText("Copy")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithTag("table-search").performTextReplacement(SECRET.take(6))
        compose.waitForText("No row matches", substring = true)
        assertFalse(onScreen(SECRET))
    }

    /** Lab → Tables → a table, and Back the same way. */
    @Test
    fun backGoesFromTheTableToTheListToLab() {
        val app = context.applicationContext as Application
        Config.get(app).set(Keys.LAB_ON, "on")
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.settingsCategory.value = TABLES_PAGE
        }
        compose.setContent { KolahalTheme { SettingsScreen(vm) } }
        val todos = Tables.Ref("kolahal.db", "todos")
        compose.waitFor("the tables aren't listed") {
            runCatching { compose.onNode(hasScrollToKeyAction()).performScrollToKey(Tables.pageId(todos)) }.isSuccess
        }
        compose.onNodeWithText("todos").performClick()
        compose.waitFor("the table isn't open") { vm.settingsCategory.value == Tables.pageId(todos) }
        compose.waitForNode(hasText("Search rows"))
        compose.pressBack()
        compose.waitFor("Back didn't go to the list") { vm.settingsCategory.value == TABLES_PAGE }
        compose.pressBack()
        compose.waitFor("Back didn't go to Lab") { vm.settingsCategory.value == LAB_CATEGORY }
        assertNull(Tables.ref(vm.settingsCategory.value))
    }

    private companion object {
        const val DB = "tables-test.db"

        /** No plugin has this id. */
        const val PLUGIN = "999999.db"
        const val SECRET = "hunter2-sealed-value"
    }
}
