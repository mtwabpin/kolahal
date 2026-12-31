// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.feeds.FeedDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * An update from a released Kolahal keeps every row, and ends with the tables a new install has. The databases are those
 * in the test assets, `databases/kolahal-<version>.sql` and `feeds-<version>.sql`: the `CREATE` statements of that release's
 * source, its number, and rows in every table. A release that raises a database's version adds its file there (the unit
 * test ReleasedDbFilesTest fails until it is there), and this test takes it up by itself.
 */
@RunWith(AndroidJUnit4::class)
class ReleasedDbUpgradeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val released = "released-test.db"
    private val fresh = "released-fresh-test.db"

    @Before
    @After
    fun clean() {
        for (name in listOf(released, fresh)) context.deleteDatabase(name)
    }

    @Test
    fun kolahalsDatabaseKeepsItsRows() = each("kolahal-") { Db(context, it) }

    @Test
    fun theFeedsDatabaseKeepsItsRows() = each("feeds-") { FeedDb(context, it) }

    private fun each(prefix: String, open: (String) -> SQLiteOpenHelper) {
        val files = instrumentation.context.assets.list(FOLDER).orEmpty().filter { it.startsWith(prefix) }
        assertTrue("${prefix}1.0.0.sql" in files)
        for (file in files) {
            clean()
            val before = make(file)
            open(released).use { updated ->
                open(fresh).use { new ->
                    val db = updated.writableDatabase
                    assertEquals("$file: version", new.writableDatabase.version, db.version)
                    for ((table, rows) in before) {
                        assertTrue("$file: no rows in $table to test with", rows.values.isNotEmpty())
                        assertEquals("$file: $table", rows, read(db, table, rows.columns))
                    }
                    assertEquals("$file: columns", columns(new.writableDatabase), columns(db))
                    assertEquals("$file: indexes", indexes(new.writableDatabase), indexes(db))
                }
            }
        }
    }

    /** Makes the [released] database from [file], and returns what is in its tables. */
    private fun make(file: String): Map<String, Rows> {
        val sql = instrumentation.context.assets.open("$FOLDER/$file").bufferedReader().use { it.readText() }
        val path = context.getDatabasePath(released).apply { parentFile!!.mkdirs() }
        return SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            sql.lines().filterNot { it.startsWith("--") }.joinToString("\n").split(";\n").filter { it.isNotBlank() }.forEach(db::execSQL)
            tables(db).associateWith { table -> read(db, table, columns(db).getValue(table).map { it.first() }) }
        }
    }

    private data class Rows(val columns: List<String>, val values: List<List<String?>>)

    private fun read(db: SQLiteDatabase, table: String, columns: List<String>) =
        Rows(columns, all(db, "SELECT ${columns.joinToString()} FROM $table ORDER BY rowid"))

    private fun tables(db: SQLiteDatabase): List<String> =
        all(db, "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name != 'android_metadata' ORDER BY name")
            .map { it.first()!! }

    /** Each table's columns by name: its name, type, whether it may be null, its default and its place in the key. */
    private fun columns(db: SQLiteDatabase): Map<String, List<List<String>>> = tables(db).associateWith { table ->
        all(db, "PRAGMA table_info($table)").map { row -> row.drop(1).map { it.toString() } }.sortedBy { it.first() }
    }

    private fun indexes(db: SQLiteDatabase): List<List<String?>> =
        all(db, "SELECT name, sql FROM sqlite_master WHERE type = 'index' ORDER BY name")

    private fun all(db: SQLiteDatabase, sql: String): List<List<String?>> = db.rawQuery(sql, null).use { c ->
        buildList { while (c.moveToNext()) add(List(c.columnCount) { c.getString(it) }) }
    }

    private companion object {
        const val FOLDER = "databases"
    }
}
