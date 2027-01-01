// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.SqlCheck.Data
import com.mtwabpin.kolahal.script.SqlCheck.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The check that keeps a plugin's SQL in the plugin's own database ([SqlCheck]). The process that runs it may open every
 * file of the app, so each way out that SQLite has is tried here, as is the SQL that plugins really write.
 */
class SqlCheckTest {
    private fun why(sql: String, inTransaction: Boolean = false): String? =
        try {
            SqlCheck.statement(sql, inTransaction)
            null
        } catch (e: SqlCheck.Refused) {
            e.message
        }

    private fun refused(vararg sqls: String) {
        for (sql in sqls) assertNotNull("this passed: $sql", why(sql))
    }

    private fun passes(kind: Kind, vararg sqls: String) {
        for (sql in sqls) {
            assertNull(sql, why(sql))
            assertEquals(sql, kind, SqlCheck.statement(sql).kind)
        }
    }

    // ---- ways out --------------------------------------------------------------------------

    @Test
    fun noStatementReachesAnotherFile() = refused(
        "ATTACH DATABASE '/data/data/com.mtwabpin.kolahal/databases/kolahal.db' AS k",
        "attach 'kolahal.db' as k",
        "AtTaCh 'kolahal.db' as k",
        "ATTACH\n'kolahal.db'\nAS k",
        "ATTACH/**/'kolahal.db'/**/AS/**/k",
        "/* a note */ ATTACH 'kolahal.db' AS k",
        "-- a note\nATTACH 'kolahal.db' AS k",
        "  \t\r\n ATTACH 'kolahal.db' AS k",
        "\uFEFFATTACH 'kolahal.db' AS k",
        ";ATTACH 'kolahal.db' AS k",
        ";;; ATTACH 'kolahal.db' AS k",
        "DETACH main",
        "VACUUM",
        "VACUUM INTO '/sdcard/x.db'",
        "VACUUM main INTO 'x.db'",
        "EXPLAIN ATTACH 'kolahal.db' AS k",
        "EXPLAIN VACUUM INTO 'x.db'",
        "EXPLAIN EXPLAIN ATTACH 'kolahal.db' AS k",
        "EXPLAIN QUERY PLAN ATTACH 'kolahal.db' AS k",
        "WITH a AS (SELECT 1) ATTACH 'kolahal.db' AS k",
    )

    @Test
    fun oneStatementAtATime() {
        refused(
            "SELECT 1; ATTACH 'kolahal.db' AS k",
            "SELECT 1;ATTACH 'kolahal.db' AS k;",
            "SELECT 1;\n-- a note\nDELETE FROM weight",
            "INSERT INTO weight VALUES (1); INSERT INTO weight VALUES (2)",
            "CREATE TABLE a (b); DROP TABLE a",
            // A quote that ends, whatever it looks like.
            "SELECT 'it''s'; ATTACH 'x' AS k",
            "SELECT 'a\\'; ATTACH 'x' AS k --'",
            "SELECT \"a\"\"b\"; ATTACH 'x' AS k",
            "SELECT [a]]; ATTACH 'x' AS k",
            "SELECT `a```; ATTACH 'x' AS k",
            "SELECT 1 /* /* */; ATTACH 'x' AS k /* */",
            "SELECT 1 -- a\n; ATTACH 'x' AS k",
        )
        assertTrue(why("SELECT 1; SELECT 2")!!.startsWith("One statement a call"))
        // One at the end is no second statement, and one in a text is text.
        passes(Kind.READ, "SELECT 1;", "SELECT 1 ; ;\n", "SELECT 1; -- done", "SELECT '; ATTACH ''x'' AS k'", "SELECT 1 /* ; ATTACH */")
    }

    /** SQLite gets the statement without its comments and without what is around it. */
    @Test
    fun sqliteGetsWhatWasChecked() {
        assertEquals("SELECT  1", SqlCheck.statement("\uFEFF;SELECT/* a */ 1;").sql)
        assertEquals("SELECT 1", SqlCheck.statement("\n;SELECT 1; -- done").sql)
        assertEquals("SELECT 'a -- b', \"c /* d\"", SqlCheck.statement("SELECT 'a -- b', \"c /* d\"").sql)
    }

    /** What SQLite would read in another way than the check does. */
    @Test
    fun charactersThatSqliteReadsDifferently() = refused(
        "SELECT 1\u0000; ATTACH 'x' AS k",
        "SELECT '\uFFFE'",
        // Half of a pair takes the quote after it along.
        "SELECT '\uD83D', load_extension('x'), ''",
        "SELECT '\uDE00'",
        "SELECT 'open",
        "SELECT \"open",
        "SELECT `open",
        "SELECT [open",
        "SELECT 1 /* open",
        "SELECT (1",
        "SELECT 1)",
        "SELECT x'0'",
        "SELECT x'zz'",
        "SELECT 1abc",
        "SELECT 1 \u000B",
        "SELECT 1 \\ 2",
        "SELECT {a}",
        "SELECT\u00A01",
        "SELECT\u20281",
    )

    @Test
    fun anEmojiAndOtherLettersAreText() = passes(
        Kind.READ, "SELECT '🙂', 'é日', größe, 日 FROM \"dämmerung 🙂\"",
    )

    @Test
    fun onlyKnownFunctionsAreCalled() {
        refused(
            "SELECT load_extension('/data/x.so')",
            "SELECT LOAD_EXTENSION ('x')",
            "SELECT load_extension/**/('x')",
            "SELECT load_extension--\n('x')",
            // SQLite calls a function by a quoted name too.
            "SELECT \"load_extension\"('x')",
            "SELECT [load_extension]('x')",
            "SELECT `load_extension`('x')",
            // Android 9 and 10 have it, and it deletes a file.
            "SELECT _DELETE_FILE('/data/data/com.mtwabpin.kolahal/databases/kolahal.db')",
            "SELECT readfile('x')",
            "SELECT writefile('x', 'y')",
            "SELECT edit('x')",
            "SELECT fts3_tokenizer('simple', x'00')",
            "SELECT zeroblob(1000000000)",
            "SELECT * FROM fsdir('/')",
            "SELECT * FROM fsdir",
            "SELECT * FROM zipfile('x.zip')",
            "SELECT * FROM a JOIN dbstat('main')",
            "DELETE FROM weight WHERE load_extension('x')",
            "INSERT INTO weight VALUES (load_extension('x'))",
            "INSERT INTO weight (day) SELECT load_extension('x')",
            "UPDATE weight SET kg = load_extension('x')",
            "SELECT 1 ORDER BY load_extension('x')",
            "CREATE TABLE t (a DEFAULT (load_extension('x')))",
            "CREATE TABLE t (a CHECK (load_extension(a)))",
            "CREATE TABLE t (a, b AS (load_extension(a)))",
            "CREATE TABLE t AS SELECT load_extension('x')",
            "CREATE TABLE t AS SELECT load_extension(1)",
            "CREATE INDEX i ON t (load_extension(a))",
            "CREATE INDEX i ON t (a) WHERE load_extension(a)",
            "CREATE VIEW v AS SELECT load_extension('x')",
            "CREATE VIEW v (a) AS SELECT load_extension('x')",
            "ALTER TABLE t ADD COLUMN a DEFAULT (load_extension('x'))",
            "WITH load_extension(a) AS (SELECT 1) SELECT load_extension('x')",
            // Here `materialized` and `not` are no part of a WITH: the first is only the column's name.
            "SELECT _DELETE_FILE('/data/x') AS materialized",
            "SELECT 1, _DELETE_FILE('/data/x') AS materialized",
            "SELECT _DELETE_FILE('/data/x') AS materialized, (1)",
            "SELECT 1, _DELETE_FILE('/data/x') AS materialized FROM (SELECT 1)",
            "SELECT 1, _DELETE_FILE('/data/x') AS not",
            "SELECT _DELETE_FILE('/data/x') AS (SELECT 1)",
            "WITH a AS (SELECT _DELETE_FILE('/data/x') AS materialized) SELECT * FROM a",
            "EXPLAIN SELECT load_extension('x')",
        )
        assertEquals("evil() can't be used here\nIt isn't one of the functions a plugin can call", why("SELECT evil(1)"))
    }

    @Test
    fun onlyKnownPragmas() {
        refused(
            "PRAGMA journal_mode = DELETE",
            "PRAGMA journal_mode",
            "PRAGMA temp_store_directory = '/sdcard'",
            "PRAGMA data_store_directory = '/sdcard'",
            "PRAGMA writable_schema = ON",
            "PRAGMA main.writable_schema = 1",
            "PRAGMA /**/ writable_schema(1)",
            "PRAGMA \"writable_schema\" = 1",
            "PRAGMA trusted_schema = ON",
            "PRAGMA mmap_size = 0",
            "PRAGMA max_page_count = 1073741823",
            "PRAGMA database_list",
            "PRAGMA wal_checkpoint(TRUNCATE)",
            "PRAGMA locking_mode = EXCLUSIVE",
            "PRAGMA key = 'x'",
            "PRAGMA table_info",
            "PRAGMA table_info(a, b)",
            "PRAGMA other.table_info(a)",
            "PRAGMA user_version = ?",
            "PRAGMA user_version = 1 + 1",
            "PRAGMA foreign_keys = ?",
            "PRAGMA foreign_keys = maybe",
            "PRAGMA",
            "PRAGMA =",
            // Some of them run while they are prepared, so an EXPLAIN of one does what it says.
            "EXPLAIN PRAGMA writable_schema = ON",
            "EXPLAIN QUERY PLAN PRAGMA journal_mode = DELETE",
            // The same as tables, in every way to write a name.
            "SELECT * FROM pragma_database_list",
            "SELECT * FROM pragma_database_list()",
            "SELECT * FROM \"pragma_database_list\"",
            "SELECT * FROM 'pragma_database_list'",
            "SELECT * FROM [PRAGMA_DATABASE_LIST]",
            "SELECT * FROM main.pragma_journal_mode",
        )
        passes(
            Kind.READ,
            "PRAGMA user_version", "PRAGMA foreign_keys", "PRAGMA table_info(weight)", "PRAGMA main.table_info('weight')",
            "PRAGMA index_list = weight", "SELECT name FROM pragma_table_info('weight')",
        )
        passes(Kind.OTHER, "PRAGMA user_version = 3", "PRAGMA user_version(3)", "PRAGMA user_version = -1")
        for ((sql, on) in listOf("PRAGMA foreign_keys = ON" to true, "pragma foreign_keys=0" to false, "PRAGMA foreign_keys(true)" to true)) {
            val statement = SqlCheck.statement(sql)
            assertEquals(sql, Kind.FOREIGN_KEYS, statement.kind)
            assertEquals(sql, on, statement.on)
        }
    }

    /** Android keeps count of transactions, so SQL never begins or ends one. */
    @Test
    fun transactionsAreTheAppsOwn() {
        refused(
            "BEGIN", "BEGIN IMMEDIATE", "COMMIT", "END", "END TRANSACTION", "ROLLBACK", "SAVEPOINT a", "RELEASE a", "ROLLBACK TO a",
            "INSERT OR ROLLBACK INTO weight VALUES (1)",
            "UPDATE OR ROLLBACK weight SET kg = 1",
            "CREATE TABLE t (a UNIQUE ON CONFLICT ROLLBACK)",
            "CREATE TRIGGER t AFTER INSERT ON a BEGIN SELECT RAISE(ROLLBACK, 'no'); END",
        )
        assertEquals("BEGIN can't be used here\nUse db.transaction, which commits by itself", why("begin"))
    }

    @Test
    fun virtualTablesHaveKnownModules() {
        refused(
            "CREATE VIRTUAL TABLE t USING csv(filename = '/sdcard/x.csv')",
            "CREATE VIRTUAL TABLE t USING \"fts4\"(a)",
            "CREATE VIRTUAL TABLE t USING zipfile('x.zip')",
            "CREATE VIRTUAL TABLE t USING dbstat",
            "CREATE VIRTUAL TABLE t USING fts4aux(main, u)",
            // They trust tables with names that anyone may write to.
            "CREATE VIRTUAL TABLE t USING fts5(a)",
            "CREATE VIRTUAL TABLE t USING rtree(id, x0, x1)",
            "CREATE VIRTUAL TABLE t",
            // FTS4 puts these in SQL of its own, as the names of functions.
            "CREATE VIRTUAL TABLE t USING fts4(a, compress=load_extension, uncompress=b)",
            "CREATE VIRTUAL TABLE t USING fts4(a, \"compress=load_extension\")",
            "CREATE VIRTUAL TABLE t USING fts4(a, 'uncompress'=b)",
        )
        passes(
            Kind.OTHER,
            "CREATE VIRTUAL TABLE t USING fts4(title, body)",
            "CREATE VIRTUAL TABLE IF NOT EXISTS t USING fts4(title, tokenize=unicode61)",
        )
    }

    /** Full-text search trusts the tables it keeps, so a plugin can't write to them. */
    @Test
    fun theTablesOfTextSearchAreNotWritten() {
        refused(
            "INSERT INTO notes_segdir VALUES (0, 0, 0, 0, 0, x'00')",
            "UPDATE \"notes_segments\" SET block = x'00'",
            "DELETE FROM main.notes_docsize",
            "DROP TABLE notes_segdir",
            "UPDATE notes_stat SET value = x'00'",
            "CREATE TRIGGER g AFTER INSERT ON a BEGIN UPDATE notes_stat SET value = x'ff'; END",
            "ALTER TABLE a RENAME TO notes_segdir",
        )
        passes(Kind.READ, "SELECT count(*) FROM notes_segdir")
        passes(Kind.CHANGE, "INSERT INTO sensor_data VALUES (1)", "UPDATE page_content SET a = 1", "DELETE FROM daily_stats")
    }

    @Test
    fun sqlitesOwnTablesAndOtherDatabases() {
        refused(
            "INSERT INTO sqlite_stat1 VALUES ('a', 'b', '1')",
            "SELECT * FROM sqlite_dbpage",
            "SELECT * FROM 'sqlite_dbpage'",
            "SELECT * FROM sqlite_dbdata",
            "CREATE TEMP TABLE t (a)",
            "CREATE TEMPORARY VIEW v AS SELECT 1",
            "CREATE TEMP TRIGGER t AFTER INSERT ON a BEGIN SELECT 1; END",
            "CREATE TABLE temp.t (a)",
            "CREATE TABLE k.t (a)",
        )
        passes(Kind.READ, "SELECT name FROM sqlite_master WHERE type = 'table'", "SELECT name FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'")
        passes(Kind.OTHER, "CREATE TABLE main.t (a)")
    }

    @Test
    fun whatIsNoSql() {
        refused("", "  ", ";", "-- nothing", "hello", "'SELECT' 1", "\"SELECT\" 1", "(SELECT 1)", ".tables", "GRANT ALL", "SELECT 1".repeat(200_000))
        assertEquals("There is no SQL", why(" ; "))
        assertEquals("SQL can't start with hello", why("hello"))
    }

    // ---- values ----------------------------------------------------------------------------

    @Test
    fun eachPlainMarkIsAValue() {
        assertEquals(2, SqlCheck.statement("SELECT * FROM weight WHERE day > ? AND kg < ? AND note = '?' -- ?").params)
        assertEquals(0, SqlCheck.statement("SELECT 1").params)
        refused("SELECT ?1", "SELECT :day", "SELECT @day", "SELECT \$day", "SELECT a\$b", "SELECT #1")
        assertTrue(why("SELECT :day")!!.startsWith("Mark each value with a plain ?"))
    }

    // ---- what plugins write ----------------------------------------------------------------

    @Test
    fun ordinaryReading() = passes(
        Kind.READ,
        "SELECT * FROM weight",
        "select day, kg from weight where kg between ? and ? order by day desc limit 7",
        "SELECT DISTINCT substr(day, 1, 7) AS month, round(avg(kg), 1) AS kg FROM weight GROUP BY month HAVING count(*) > 2",
        "SELECT a.day, b.kg FROM weight a LEFT JOIN weight b USING (day) WHERE a.day IN (SELECT day FROM steps) AND NOT EXISTS (SELECT 1)",
        "SELECT CASE WHEN (kg > 70) THEN (1) ELSE (0) END FROM weight",
        "SELECT kg, lag(kg) OVER (ORDER BY day), sum(kg) FILTER (WHERE kg > 1) OVER w FROM weight WINDOW w AS (PARTITION BY day)",
        "SELECT CAST(kg AS TEXT), CAST(kg AS varchar(20)), kg COLLATE NOCASE, -1.5e3, .5, 0x1F, x'00ff' FROM weight",
        "SELECT day || ' ' || kg, data ->> '$.a', kg << 1, ~kg, kg % 2 <> 0 FROM weight",
        "SELECT strftime('%Y-%m-%d', 'now', 'localtime'), date('now', '-7 days')",
        "SELECT json_extract(data, '$.a') FROM t, json_each(t.data)",
        "SELECT * FROM notes WHERE notes MATCH ? AND (title LIKE ? OR body GLOB 'a*')",
        "SELECT snippet(notes) FROM notes",
        "SELECT 1 UNION ALL SELECT 2 EXCEPT SELECT (3)",
        "VALUES (1, 2), (3, 4)",
        "WITH week (day, kg) AS (SELECT day, kg FROM weight LIMIT 7) SELECT avg(kg) FROM week",
        "WITH RECURSIVE n(i) AS (SELECT 1 UNION ALL SELECT i + 1 FROM n WHERE i < 9) SELECT i FROM n",
        "WITH a AS (SELECT 1), b AS (SELECT 2) SELECT * FROM a, b",
        "WITH a (x) AS MATERIALIZED (SELECT 1), b (y) AS NOT MATERIALIZED (SELECT 2) SELECT * FROM a, b",
        "SELECT \"day\", [kg], `note` FROM \"weight\"",
        "SELECT attach, vacuum FROM \"attach\" WHERE note = 'ATTACH'",
        "EXPLAIN QUERY PLAN SELECT * FROM weight",
        "EXPLAIN DELETE FROM weight",
    )

    @Test
    fun ordinaryChanges() {
        passes(
            Kind.CHANGE,
            "INSERT INTO weight VALUES (?, ?)",
            "INSERT INTO weight (day, kg) VALUES (?, ?), (?, ?)",
            "INSERT INTO main.weight(day, kg) SELECT day, kg FROM old",
            "INSERT OR REPLACE INTO weight VALUES (?, ?)",
            "INSERT OR IGNORE INTO weight VALUES (?, ?)",
            "REPLACE INTO weight VALUES (?, ?)",
            "INSERT INTO weight VALUES (?, ?) ON CONFLICT (day) DO UPDATE SET kg = excluded.kg WHERE kg > 1",
            "UPDATE weight SET kg = kg + 1, note = replace(note, 'a', 'b') WHERE day = ?",
            "DELETE FROM weight WHERE day < date('now', '-1 year')",
            "WITH old AS (SELECT day FROM weight) DELETE FROM weight WHERE day IN (SELECT day FROM old)",
        )
        assertTrue(SqlCheck.statement("INSERT INTO a VALUES (1)").inserts)
        assertTrue(SqlCheck.statement("WITH b AS (SELECT 1) INSERT INTO a SELECT * FROM b").inserts)
        assertFalse(SqlCheck.statement("DELETE FROM a").inserts)
        assertTrue(SqlCheck.statement("DELETE FROM a RETURNING id").returning)
        assertFalse(SqlCheck.statement("DELETE FROM a WHERE b = 'returning'").returning)
    }

    @Test
    fun ordinaryTables() = passes(
        Kind.OTHER,
        "CREATE TABLE IF NOT EXISTS weight (day TEXT PRIMARY KEY, kg REAL NOT NULL DEFAULT 0) WITHOUT ROWID",
        "CREATE TABLE t(id INTEGER PRIMARY KEY AUTOINCREMENT, price DECIMAL(10, 2), name varchar(20) UNIQUE, CHECK (price > 0))",
        "CREATE TABLE t (a REFERENCES weight (day) ON DELETE CASCADE, b, FOREIGN KEY (b) REFERENCES weight(day), UNIQUE (a, b), PRIMARY KEY (a))",
        "CREATE TABLE \"my table\" (\"a b\" TEXT DEFAULT (datetime('now')))",
        "CREATE TABLE copy AS SELECT * FROM weight",
        "CREATE UNIQUE INDEX IF NOT EXISTS by_day ON weight (day DESC, lower(note)) WHERE kg > 0",
        "CREATE VIEW heavy (day) AS SELECT day FROM weight WHERE kg > 80",
        "CREATE TRIGGER log AFTER UPDATE OF kg ON weight FOR EACH ROW WHEN new.kg <> old.kg BEGIN " +
            "INSERT INTO changes_of VALUES (old.day, CASE WHEN new.kg > 1 THEN 1 ELSE 0 END); UPDATE weight SET n = n + 1; END",
        "CREATE TRIGGER stop BEFORE DELETE ON weight BEGIN SELECT RAISE(ABORT, 'no'); END;",
        "DROP TABLE IF EXISTS weight",
        "DROP TRIGGER log",
        "ALTER TABLE weight ADD COLUMN note TEXT DEFAULT ''",
        "ALTER TABLE weight ADD COLUMN price DECIMAL(10, 2)",
        "ALTER TABLE weight RENAME TO kilos",
        "REINDEX",
        "ANALYZE",
    )

    @Test
    fun aTriggerEndsTheStatement() = refused(
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN SELECT 1; END; ATTACH 'x' AS k",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN SELECT 1; END; ATTACH 'x' AS k; END",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN SELECT 1; END; SELECT 1; END",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN ATTACH 'x' AS k; END",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN PRAGMA writable_schema = 1; END",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN SELECT load_extension('x'); END",
        "CREATE TRIGGER t AFTER INSERT ON a; ATTACH 'x' AS k; BEGIN SELECT 1; END",
        "CREATE TRIGGER t AFTER INSERT ON a BEGIN END",
        "CREATE TRIGGER t AFTER INSERT ON a",
        "SELECT 1; SELECT 2; END",
    )

    /** They speak of the statement before, which only a transaction keeps on the same connection. */
    @Test
    fun changesNeedATransaction() {
        assertEquals("changes() works only inside db.transaction\ndb.exec gives { changes, id }", why("SELECT changes()"))
        refused("SELECT last_insert_rowid()", "INSERT INTO a VALUES (total_changes())")
        assertNull(why("SELECT changes()", inTransaction = true))
        assertNull(why("INSERT INTO b VALUES (last_insert_rowid())", inTransaction = true))
        assertNull(why("CREATE TRIGGER t AFTER INSERT ON a BEGIN INSERT INTO b VALUES (last_insert_rowid()); END"))
    }

    // ---- with a data database ---------------------------------------------------------------

    private fun sent(sql: String, data: Data) = SqlCheck.statement(sql, data = data).sql

    private fun refusedWith(data: Data, vararg sqls: String) {
        for (sql in sqls) assertNotNull("this passed: $sql", runCatching { SqlCheck.statement(sql, data = data) }.exceptionOrNull() as? SqlCheck.Refused)
    }

    /** `data` is read by any run of a plugin that has it, also in a change of the plugin's own tables. */
    @Test
    fun dataIsReadAnywhere() {
        for (data in listOf(Data.READ, Data.WRITE)) for (sql in listOf(
            "SELECT * FROM data.words WHERE id = ?",
            "SELECT w.word, s.seen FROM data.words w JOIN main.seen s ON s.id = w.id",
            "WITH a AS (SELECT * FROM data.words) SELECT count(*) FROM a",
            "SELECT data FROM words",
            "SELECT * FROM (SELECT id FROM data.words) WHERE id IN (SELECT id FROM seen)",
            "PRAGMA data.table_info(words)",
            "PRAGMA data.user_version",
            "EXPLAIN QUERY PLAN SELECT * FROM data.words",
        )) {
            assertEquals(sql, Kind.READ, SqlCheck.statement(sql, data = data).kind)
            assertEquals("SQLite gets it as it is", sql, sent(sql, data))
        }
    }

    /** SQLite looks for a table in each database, so a change says which: a plugin's own. */
    @Test
    fun aChangeIsOfThePluginsOwnTables() {
        for ((sql, sent) in listOf(
            "INSERT INTO seen SELECT id FROM data.words" to "INSERT INTO main.seen SELECT id FROM data.words",
            "INSERT OR REPLACE INTO seen(id) VALUES (?)" to "INSERT OR REPLACE INTO main.seen(id) VALUES (?)",
            "REPLACE INTO \"seen\" VALUES (?)" to "REPLACE INTO main.\"seen\" VALUES (?)",
            "UPDATE seen SET n = n + 1" to "UPDATE main.seen SET n = n + 1",
            "UPDATE OR IGNORE seen SET n = 1" to "UPDATE OR IGNORE main.seen SET n = 1",
            "DELETE FROM seen WHERE id IN (SELECT id FROM data.words)" to "DELETE FROM main.seen WHERE id IN (SELECT id FROM data.words)",
            "WITH a AS (SELECT 1) DELETE FROM seen" to "WITH a AS (SELECT 1) DELETE FROM main.seen",
            "WITH replace(x) AS (SELECT 1) UPDATE seen SET n = 2" to "WITH replace(x) AS (SELECT 1) UPDATE main.seen SET n = 2",
            "DROP TABLE seen" to "DROP TABLE main.seen",
            "DROP INDEX IF EXISTS by_n" to "DROP INDEX IF EXISTS main.by_n",
            "ALTER TABLE seen ADD COLUMN note TEXT" to "ALTER TABLE main.seen ADD COLUMN note TEXT",
            "DELETE FROM main.seen" to "DELETE FROM main.seen",
        )) {
            assertEquals(sql, sent, sent(sql, Data.READ).replace("  ", " "))
            assertFalse(sql, SqlCheck.statement(sql, data = Data.READ).onlyData)
            // A plugin without data files has one database: nothing is added.
            if ("data." !in sql) assertEquals(sql, sent(sql, Data.NONE))
        }
    }

    @Test
    fun onlyASetupChangesData() {
        val changes = listOf(
            "INSERT INTO data.words VALUES (?, ?)",
            "INSERT OR REPLACE INTO data.words(id) VALUES (?)",
            "REPLACE INTO DATA.words VALUES (?)",
            "insert into \"data\".words values (1)",
            "INSERT INTO [data].words VALUES (1)",
            "INSERT INTO `data`.words VALUES (1)",
            "INSERT INTO data /* a note */ . words VALUES (1)",
            "UPDATE data.words SET word = 'x'",
            "UPDATE OR IGNORE data.words SET word = 'x'",
            "DELETE FROM data.words",
            "WITH a AS (SELECT 1) DELETE FROM data.words",
            "CREATE TABLE data.words (id INTEGER PRIMARY KEY, word TEXT)",
            "CREATE TABLE IF NOT EXISTS data.words (id)",
            "CREATE TABLE data.copy AS SELECT * FROM words",
            "CREATE INDEX data.by_word ON words (word)",
            "CREATE VIEW data.short AS SELECT * FROM words",
            "CREATE VIRTUAL TABLE data.found USING fts4(word)",
            "DROP TABLE data.words",
            "DROP INDEX IF EXISTS data.by_word",
            "ALTER TABLE data.words ADD COLUMN note TEXT",
            "PRAGMA data.user_version = 3",
            "REINDEX data.words",
            "ANALYZE data",
            "ANALYZE data.words",
        )
        refusedWith(Data.READ, *changes.toTypedArray())
        refusedWith(Data.NONE, *changes.filter { it.startsWith("CREATE") }.toTypedArray())
        for (sql in changes) assertTrue(sql, SqlCheck.statement(sql, data = Data.WRITE).onlyData)
        assertEquals(
            "data can only be changed in a setup\nKeep your own tables in main, without data. before the name",
            runCatching { SqlCheck.statement("DELETE FROM data.words", data = Data.READ) }.exceptionOrNull()?.message,
        )
        // Without a name these would be of both.
        refusedWith(Data.READ, "REINDEX", "ANALYZE")
    }

    /** A plugin attaches nothing itself, in a setup neither, and reaches no third database. */
    @Test
    fun noDataDatabaseOpensAWayOut() {
        for (data in Data.entries) refusedWith(
            data,
            "ATTACH DATABASE 'kolahal.db' AS k",
            "ATTACH 'x' AS data",
            "DETACH data",
            "DETACH DATABASE data",
            "VACUUM data",
            "VACUUM data INTO 'x'",
            "PRAGMA data.journal_mode = DELETE",
            "PRAGMA data.writable_schema = 1",
            "PRAGMA data.max_page_count = 100",
            "CREATE TABLE temp.words (id)",
            "CREATE TABLE k.words (id)",
            "INSERT INTO data.words VALUES (1); ATTACH 'x' AS k",
        )
    }

    /** What a setup's statement changes decides whether the plugin gets a database of its own. */
    @Test
    fun aSetupCanChangeBoth() {
        for (sql in listOf("INSERT INTO words VALUES (1)", "CREATE TABLE seen (id)", "UPDATE main.seen SET n = 1", "DROP TABLE seen", "REINDEX", "ANALYZE")) {
            assertFalse(sql, SqlCheck.statement(sql, data = Data.WRITE).onlyData)
        }
        assertTrue(SqlCheck.statement("INSERT INTO data.a SELECT * FROM data.b", data = Data.WRITE).selects)
        assertFalse(SqlCheck.statement("INSERT INTO data.a VALUES (?)", data = Data.WRITE).selects)
        // An UPDATE can read another table without a SELECT. The FROM of a DELETE only names the table it changes.
        assertTrue(SqlCheck.statement("UPDATE data.a SET n = mine.n FROM mine WHERE mine.id = a.id", data = Data.WRITE).selects)
        assertTrue(SqlCheck.statement("UPDATE data.a SET n = 1 FROM mine", data = Data.WRITE).onlyData)
        assertFalse(SqlCheck.statement("UPDATE data.a SET \"from\" = 1", data = Data.WRITE).selects)
        assertFalse(SqlCheck.statement("DELETE FROM data.a WHERE id = 1", data = Data.WRITE).selects)
        // A table after IN is read as well, without a SELECT.
        assertTrue(SqlCheck.statement("DELETE FROM data.a WHERE id IN seen", data = Data.WRITE).selects)
        assertTrue(SqlCheck.statement("DELETE FROM data.a WHERE id NOT IN \"seen\"", data = Data.WRITE).selects)
        assertFalse(SqlCheck.statement("DELETE FROM data.a WHERE id IN (1, 2)", data = Data.WRITE).selects)
        assertFalse(SqlCheck.statement("CREATE INDEX data.by_word ON a (word)", data = Data.WRITE).selects)
        // As the device tests of a setup that is stopped have it.
        assertTrue(SqlCheck.statement("CREATE TABLE data.n AS WITH RECURSIVE c(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM c) SELECT count(*) AS n FROM c", data = Data.WRITE).selects)
    }

    // ---- a database from a backup ----------------------------------------------------------

    /** What a database lists of itself, as SQLite writes it down. */
    @Test
    fun aDatabaseMadeByAPluginPasses() {
        for (sql in listOf(
            "CREATE TABLE weight (day TEXT PRIMARY KEY, kg REAL)",
            "CREATE INDEX by_kg ON weight (kg)",
            // SQLite's own, and Android's.
            "CREATE TABLE sqlite_sequence(name,seq)",
            "CREATE TABLE sqlite_stat1(tbl,idx,stat)",
            "CREATE TABLE sqlite_stat4(tbl,idx,neq,nlt,ndlt,sample)",
            "CREATE TABLE android_metadata (locale TEXT)",
            // What CREATE TABLE … AS SELECT leaves.
            "CREATE TABLE copy(\n  day TEXT,\n  kg REAL\n)",
            // The tables of text search.
            "CREATE VIRTUAL TABLE notes USING fts4(title, body)",
            "CREATE TABLE 'notes_content'(docid INTEGER PRIMARY KEY, 'c0title', 'c1body')",
            "CREATE TABLE 'notes_segments'(blockid INTEGER PRIMARY KEY, block BLOB)",
            "CREATE TABLE 'notes_segdir'(level INTEGER,idx INTEGER,start_block INTEGER,leaves_end_block INTEGER,end_block INTEGER,root BLOB,PRIMARY KEY(level, idx))",
            "CREATE TABLE 'notes_docsize'(docid INTEGER PRIMARY KEY, size BLOB)",
            "CREATE TABLE 'notes_stat'(id INTEGER PRIMARY KEY, value BLOB)",
            "CREATE TABLE 'n5_config'(k PRIMARY KEY, v) WITHOUT ROWID",
            "CREATE TABLE \"area_node\"(nodeno INTEGER PRIMARY KEY,data)",
        )) assertNull(sql, SqlCheck.schema(sql))
    }

    @Test
    fun aDatabaseMadeToDoHarmDoesNot() {
        for (sql in listOf(
            "CREATE TRIGGER t AFTER INSERT ON weight BEGIN SELECT load_extension('x'); END",
            "CREATE VIEW weight AS SELECT _DELETE_FILE('x') AS day",
            "CREATE VIEW weight AS SELECT * FROM pragma_database_list",
            "CREATE TABLE weight (day CHECK (load_extension(day)))",
            "CREATE TABLE weight (day DEFAULT (writefile('a', 'b')))",
            "CREATE INDEX i ON weight (load_extension(day))",
            "CREATE VIRTUAL TABLE t USING csv(filename='x')",
            "CREATE VIRTUAL TABLE t USING fts4(a, compress=load_extension)",
            "SELECT 1",
            "PRAGMA writable_schema = 1",
            "",
        )) assertNotNull("this passed: $sql", SqlCheck.schema(sql))
    }
}
