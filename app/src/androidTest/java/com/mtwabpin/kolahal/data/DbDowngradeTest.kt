// LAST_UPDATED: [2026-12-19 Sat 22:14]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.feeds.FeedDb
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A database from a newer Kolahal (a transfer from a phone with a newer version) opens, with its
 * data. Android's default refuses it at every open, which would crash home at every start.
 */
@RunWith(AndroidJUnit4::class)
class DbDowngradeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "downgrade-test.db"
    private val feedsName = "feeds-downgrade-test.db"

    @After
    fun tearDown() {
        context.deleteDatabase(name)
        context.deleteDatabase(feedsName)
    }

    @Test
    fun aNewerDatabaseOpensWithItsData() {
        context.deleteDatabase(name)
        val first = Db(context, name)
        val current = first.writableDatabase.version
        first.writableDatabase.apply {
            execSQL("INSERT INTO kv(scope, k, v) VALUES ('downgrade', 'kept', 'yes')")
            // What a later version would leave: a higher number, and a column this one doesn't know.
            execSQL("ALTER TABLE kv ADD COLUMN later TEXT")
            version = current + 5
        }
        first.close()

        val older = Db(context, name)
        val db = older.writableDatabase
        assertEquals(current, db.version)
        db.rawQuery("SELECT v FROM kv WHERE scope = 'downgrade' AND k = 'kept'", null).use { c ->
            c.moveToFirst()
            assertEquals("yes", c.getString(0))
        }
        // The next update runs the steps above this version again; they must be safe to run twice.
        older.upgrade(db, current - 1)
        older.close()
    }

    /**
     * The feed database from a newer Kolahal opens too, with its feeds in their order. A feed added
     * while the version was older has no position: when the steps run again at the next update, it
     * goes last, and the others keep their order.
     */
    @Test
    fun aNewerFeedDatabaseOpensWithItsFeedsInOrder() {
        context.deleteDatabase(feedsName)
        val first = FeedDb(context, feedsName)
        val current = first.writableDatabase.version
        first.writableDatabase.apply {
            execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (1, 'https://example.com/a', 1100, 1)")
            execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (2, 'https://example.com/b', 1200, 0)")
            execSQL("ALTER TABLE feeds ADD COLUMN later TEXT")
            version = current + 5
        }
        first.close()

        val older = FeedDb(context, feedsName)
        val db = older.writableDatabase
        assertEquals(current, db.version)
        fun order() = db.rawQuery("SELECT id FROM feeds ORDER BY ${FeedDb.ORDER}", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }
        assertEquals(listOf(2L, 1L), order())
        // As a Kolahal from before positions (feed database 4) adds a feed: it knows no position. The
        // next update brings that database up from 4, and runs its steps twice safely.
        db.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (3, 'https://example.com/c', 1300)")
        FeedDb.upgrade(db, BEFORE_POSITIONS)
        FeedDb.upgrade(db, BEFORE_POSITIONS)
        assertEquals(listOf(2L, 1L, 3L), order())
        assertEquals(2L, db.number("SELECT position FROM feeds WHERE id = 3"))
        older.close()
    }

    private companion object {
        /** The feed database before feeds had a position (version 5 added it). */
        const val BEFORE_POSITIONS = 4
    }
}
