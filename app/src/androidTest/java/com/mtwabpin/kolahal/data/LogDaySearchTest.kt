// LAST_UPDATED: [2026-12-24 Thu 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.commands.LogQuery
import com.mtwabpin.kolahal.data.Lab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** A search of a day (`/@yesterday`): the database finds that day's lines, with its index of times. */
@RunWith(AndroidJUnit4::class)
class LogDaySearchTest {
    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val lab = LabOn(Lab.Feature.LOG_SEARCH)
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val zone = ZoneId.systemDefault()

    /** A day long before any line the phone has, so only this test's lines are on it. */
    private val today = LocalDate.of(2001, 5, 16)

    private fun add(text: String, day: LocalDate, time: LocalTime = LocalTime.NOON, ctx: LogContext = LogContext.EMPTY) = logs.restore(
        LogEntry(logs.maxId() + 1, day.atTime(time).atZone(zone).toInstant().toEpochMilli(), LogKind.OUTPUT, null, text, ctx)
    )

    private fun query(text: String) = LogQuery.parse(LogQuery.wordsOf(text)!!, today, zone) { emptySet() }

    private fun found(text: String): List<String> {
        val query = query(text)
        val narrowed = logs.search(query.words, match = query::matches, narrowBy = query.sql)
        // The database only leaves out lines that would not match.
        assertEquals(text, logs.search(query.words, match = query::matches), narrowed)
        return narrowed.entries.map { it.text }
    }

    @Test
    fun aDaysLinesAreFound() {
        add("two days ago", today.minusDays(2))
        add("yesterday's first", today.minusDays(1), LocalTime.MIDNIGHT)
        add("yesterday's parcel", today.minusDays(1), LocalTime.of(23, 59, 59), LogContext.of(LogContext.URL to "https://example.com"))
        add("today's first", today, LocalTime.MIDNIGHT)
        assertEquals(listOf("yesterday's parcel", "yesterday's first"), found("/@yesterday"))
        assertEquals(listOf("yesterday's parcel"), found("/@yesterday parcel"))
        assertEquals(listOf("yesterday's parcel"), found("/@links @yesterday @14may"))
        assertEquals(listOf("today's first", "two days ago"), found("/@today @2001-05-14"))
        assertEquals(emptyList<String>(), found("/@13may"))
    }

    /** One day or several, with anything else asked for: the index of times is what finds the lines. */
    @Test
    fun theIndexOfTimesFindsThem() {
        for (text in listOf("/@yesterday", "/@today @13may", "/@today @links @starred", "/@fri @feeds")) {
            val sql = query(text).sql!!
            val plan = Db.get(context).readableDatabase.rawQuery(
                "EXPLAIN QUERY PLAN SELECT id, ts, text FROM logs WHERE (id > ? OR starred = 1) AND ${sql.where} ORDER BY id DESC",
                (listOf("0") + sql.args).toTypedArray(),
            ).use { c -> buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("detail"))) } }
            assertTrue("$text: $plan", plan.any { "logs_ts" in it })
        }
    }

    /** The log of version 17 gets the index at the update, and the step is safe to run twice. */
    @Test
    fun anUpdateAddsTheIndex() {
        val name = "log-by-time-test.db"
        context.deleteDatabase(name)
        try {
            Db(context, name).use { helper ->
                val db = helper.writableDatabase
                fun indexes() = db.number("SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = 'logs_ts'")
                assertEquals(1L, indexes())
                db.execSQL("DROP INDEX logs_ts")
                db.execSQL("INSERT INTO logs (ts, kind, text) VALUES (1, 'info', 'kept')")
                helper.upgrade(db, 17)
                helper.upgrade(db, 17)
                assertEquals(1L, indexes())
                assertEquals(1L, db.number("SELECT COUNT(*) FROM logs WHERE text = 'kept'"))
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
