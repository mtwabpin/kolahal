// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.ui.settings.Tables.Cell
import com.mtwabpin.kolahal.ui.settings.Tables.Column
import com.mtwabpin.kolahal.ui.settings.Tables.Field
import com.mtwabpin.kolahal.ui.settings.Tables.Kind
import com.mtwabpin.kolahal.ui.settings.Tables.Ref
import com.mtwabpin.kolahal.ui.settings.Tables.Row
import com.mtwabpin.kolahal.ui.settings.Tables.Sort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What Lab's Tables works out without Android: the SQL, what is hidden, widths, times and page ids. */
class TablesTest {
    private val kv = listOf(Column("scope", "TEXT", 1), Column("k", "TEXT", 2), Column("v", "TEXT"))
    private val log = listOf(Column("id", "INTEGER", 1), Column("text", "TEXT"))
    private val secretScope = "substr(CAST(\"kv\".\"scope\" AS TEXT), 1, 7) = 'secret:'"

    private fun text(value: String) = Cell(Kind.TEXT, value)

    @Test
    fun namesAndTextsAreQuoted() {
        assertEquals("\"select\"", TableSql.quoted("select"))
        assertEquals("\"a\"\"b\"", TableSql.quoted("a\"b"))
        assertEquals("\"a\"\"b\".\"x y\"", TableSql.quoted("a\"b", "x y"))
        assertEquals("'it''s'", TableSql.literal("it's"))
        assertEquals("%100\\%\\_\\\\%", TableSql.pattern("100%_\\"))
    }

    @Test
    fun theNewestRowsComeFirst() {
        val sql = TableSql("logs", log, "rowid")
        assertEquals(Sort(0, descending = true), sql.defaultSort)
        val page = sql.page(sql.defaultSort, 0, 200)
        assertTrue(page, page.startsWith("SELECT 'rowid = ' || rowid, typeof(\"logs\".\"id\"), "))
        assertTrue(page, "substr(\"logs\".\"text\", 1, 200)" in page)
        assertTrue(page, page.endsWith(" FROM \"logs\" ORDER BY \"logs\".\"id\" DESC, rowid DESC LIMIT 100 OFFSET 200"))
        assertEquals("SELECT count(*) FROM \"logs\"", sql.count(0))
    }

    @Test
    fun aTableWithoutRowNumbersGoesByItsKey() {
        val sql = TableSql("t", listOf(Column("b", "TEXT", 2), Column("a", "TEXT", 1)), rowid = null)
        assertEquals(Sort(null, descending = false), sql.defaultSort)
        val page = sql.page(sql.defaultSort, 0, 0)
        assertTrue(page, "ORDER BY \"t\".\"a\" ASC, \"t\".\"b\" ASC" in page)
        assertTrue(page, "'\"t\".\"a\" = ' || quote(\"t\".\"a\") || ' AND ' || '\"t\".\"b\" = ' || quote(\"t\".\"b\")" in page)
        assertEquals("rowid", TableSql.rowidWord(log))
        assertEquals("_rowid_", TableSql.rowidWord(listOf(Column("RowId", "TEXT"))))
        assertNull(TableSql.rowidWord(listOf(Column("rowid", ""), Column("oid", ""), Column("_rowid_", ""))))
    }

    @Test
    fun aSecondTapTurnsTheOrderRound() {
        val once = Sort(0, true).after(1)
        assertEquals(Sort(1, false), once)
        assertEquals(Sort(1, true), once.after(1))
    }

    @Test
    fun everyWordOfASearchIsBound() {
        val count = TableSql("logs", log, "rowid").count(2)
        assertEquals(2, Regex("LIKE \\?1 ESCAPE '\\\\'").findAll(count).count())
        assertEquals(2, Regex("LIKE \\?2 ESCAPE '\\\\'").findAll(count).count())
        assertTrue(count, "WHEN typeof(\"logs\".\"text\") = 'blob' THEN NULL" in count)
        assertEquals(listOf("a", "b"), Tables.words("  a  b "))
        assertEquals(8, Tables.words("1 2 3 4 5 6 7 8 9 10").size)
    }

    /** The value of a secret is behind the rule wherever the SQL uses it: in the rows, the search, the sort and the sheet. */
    @Test
    fun secretsAreLeftOutInTheSql() {
        val rule = TableSecrets.hides("kv", "v", kv.map { it.name })
        assertNotNull(rule)
        assertTrue(rule, secretScope in rule!!)
        val sql = TableSql("kv", kv, "rowid")
        val v = "\"kv\".\"v\""
        for (made in listOf(sql.page(Sort(2, true), 1, 0), sql.count(1), sql.field(2, "rowid = 1"))) {
            // Every CASE that gives the value starts with the rule, and nothing gives it outside one.
            val rest = made.replace("CASE WHEN $rule THEN NULL", "CASE HIDES").replace("CASE WHEN $rule THEN 'hidden'", "CASE HIDES")
            assertTrue(rest, "CASE HIDES" in rest)
            val outside = rest.replace(Regex("CASE HIDES.*? END"), "")
            assertFalse(outside, v in outside)
        }
        assertNull(TableSecrets.hides("kv", "scope", kv.map { it.name }))
    }

    @Test
    fun whatElseIsHidden() {
        val all = listOf("id", "password", "Access_Token", "apiKey", "url", "text", "etag")
        assertEquals("1", TableSecrets.hides("x", "password", all))
        assertEquals("1", TableSecrets.hides("x", "Access_Token", all))
        assertEquals("1", TableSecrets.hides("x", "apiKey", all))
        assertNull(TableSecrets.hides("x", "text", all))
        assertNull(TableSecrets.hides("x", "etag", all))
        val address = TableSecrets.hides("feeds", "url", all)
        assertTrue("$address", "'@'" in address!! && "'%token=%'" in address)
        // A column that kv gets later is hidden as its value is.
        assertTrue(secretScope in TableSecrets.hides("kv", "more", listOf("scope", "k", "v", "more"))!!)
    }

    @Test
    fun valuesAreShownByTheirKind() {
        assertEquals("NULL", Tables.cell(Kind.of("null"), null).text)
        assertEquals("34 bytes", Tables.cell(Kind.of("blob"), "34").text)
        assertEquals("1 byte", Tables.cell(Kind.BLOB, "1").text)
        assertEquals("Hidden", Tables.cell(Kind.of("hidden"), null).text)
        assertEquals("", Tables.cell(Kind.of("text"), "").text)
        assertTrue(Tables.cell(Kind.NULL, null).quiet)
        assertFalse(text("NULL").quiet)
        assertEquals("a b c", Tables.oneLine(text("a\nb\tc")).text)
    }

    @Test
    fun widthsComeFromTheNamesAndTheValues() {
        val columns = listOf(Column("id", ""), Column("a_long_name", ""), Column("text", ""))
        val rows = listOf(Row("1", listOf(text("1"), text("x"), text("y".repeat(200)))))
        assertEquals(listOf(6, 14, 32), Tables.widths(columns, rows))
        assertEquals(listOf(6, 14, 7), Tables.widths(columns, emptyList()))
        assertEquals("id: 1, a_long_name: x, text: z", Tables.says(columns, Row("1", listOf(text("1"), text("x"), text("z")))))
    }

    @Test
    fun onlyTheFirstColumnsOfAVeryWideTableAreSideBySide() {
        assertEquals(3, Tables.fitting(listOf(10, 20, 30), 60))
        assertEquals(2, Tables.fitting(listOf(10, 20, 30), 59))
        assertEquals(0, Tables.fitting(emptyList(), 60))
        assertEquals(233, Tables.fitting(List(999) { 856 }, 200_000))
    }

    @Test
    fun timesAreFoundByTheirNameAndTheirSize() {
        fun time(name: String, n: String, kind: Kind = Kind.INTEGER) = Tables.time(name, Cell(kind, n))
        for (name in listOf("ts", "at", "created", "added_at", "last_run", "due", "last_enqueue_time", "createdAt")) {
            assertEquals(name, 1_766_400_000_000, time(name, "1766400000000"))
            assertEquals(name, 1_766_400_000_000, time(name, "1766400000"))
        }
        assertNull(time("id", "1766400000"))
        assertNull(time("due_time", "540"))
        assertNull(time("at", "9223372036854775807"))
        assertNull(time("at", "1766400000", Kind.TEXT))
    }

    @Test
    fun copyIsALineForEachColumn() {
        val fields = listOf(Field("id", Cell(Kind.INTEGER, "5")), Field("text", text("a\nb")), Field("v", Tables.cell(Kind.HIDDEN, null)))
        assertEquals("id: 5\ntext: a\nb\nv: Hidden", Tables.copy(fields))
        assertEquals("text: abc…", Tables.copy(listOf(Field("text", text("abc"), length = 9))))
        assertEquals("id: 5\nte…", Tables.copy(fields, max = 8))
        // A character of two units counts once, as SQLite counts it.
        assertFalse(Field("t", text("😀"), length = 1).cut)
    }

    @Test
    fun aLongValueIsSplitAtItsLines() {
        assertEquals(listOf("abc"), Tables.pieces("abc", 3))
        assertEquals(listOf("ab", "cd", "e"), Tables.pieces("ab\ncd\ne", 3))
        assertEquals(listOf("abc", "def", "g"), Tables.pieces("abcdefg", 3))
        assertEquals(listOf("ab", "😀c"), Tables.pieces("ab😀c", 3))
    }

    @Test
    fun aPageIdHoldsAnyName() {
        for (ref in listOf(Ref("kolahal.db", "kv"), Ref("plugins/999999.db", "a\"b:c/d é%2F"), Ref("a:b", ""))) {
            assertEquals(ref, Tables.ref(Tables.pageId(ref)))
        }
        assertNull(Tables.ref(null))
        assertNull(Tables.ref(TABLES_PAGE))
        assertNull(Tables.ref("lab-table:x"))
        assertNull(Tables.ref("lab-table:%:x"))
    }

    @Test
    fun aPluginsDatabaseIsNamedByItsId() {
        assertEquals(12L, Tables.pluginOf("12.db"))
        for (other in listOf("12.db-wal", "12.db-shm", "12.db-journal", "x.db", "12", "-1.db", "../12.db")) assertNull(other, Tables.pluginOf(other))
    }

    @Test
    fun aFullTextTableHidesItsIndex() = assertEquals(
        listOf("notes", "other_content"),
        Tables.withoutShadows(listOf("notes", "notes_content", "notes_segdir", "notes_data", "other_content"), listOf("notes")),
    )

    @Test
    fun wordsOnThePages() {
        assertEquals("1 row", Tables.count(1, "row"))
        assertEquals("1,204 rows", Tables.count(1204, "row"))
        assertEquals("kolahal.db", Tables.subtitle("kolahal.db", null, null))
        assertEquals("kolahal.db, 1,204 rows", Tables.subtitle("kolahal.db", 1204, null))
        assertEquals("kolahal.db, 12 of 1,204 rows", Tables.subtitle("kolahal.db", 1204, 12))
        assertEquals("no such table: x (code 1)", Tables.problem(IllegalStateException("no such table: x (code 1), while compiling: SELECT secret")))
        assertEquals("IllegalStateException", Tables.problem(IllegalStateException()))
    }
}
