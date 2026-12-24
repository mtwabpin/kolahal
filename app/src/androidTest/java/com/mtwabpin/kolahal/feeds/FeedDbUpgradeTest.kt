// LAST_UPDATED: [2026-12-24 Thu 11:58]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The feed database from version 1 to 2: its rows stay, and items and feeds get the columns for
 * pictures, authors, durations, comment counts, times and icons. Items stored before get what they
 * lack at the next fetch. From 2 to 3, items get `saved`; from 3 to 4, feeds get `removed`; from 4
 * to 5, feeds get `position`, in the order of their ids; from 5 to 6, feeds get `history`, on, and
 * items `log_only`, off; from 6 to 7, feeds get `tags`, none.
 */
@RunWith(AndroidJUnit4::class)
class FeedDbUpgradeTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun columns(db: SQLiteDatabase, table: String): List<String> =
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(c.getColumnIndexOrThrow("name"))) }
        }

    @Test
    fun version1KeepsItsRowsAndGetsTheNewColumns() {
        val db = SQLiteDatabase.create(null)
        try {
            // The tables of version 1, as onCreate made them, with a feed and a read item.
            db.execSQL(
                "CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, title TEXT, added_at INTEGER NOT NULL, " +
                        "last_fetch INTEGER, last_status TEXT, etag TEXT, last_modified TEXT, notify INTEGER NOT NULL DEFAULT 0, " +
                        "interval_min INTEGER NOT NULL DEFAULT 60, enabled INTEGER NOT NULL DEFAULT 1)",
            )
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE, " +
                        "guid TEXT NOT NULL, title TEXT NOT NULL, link TEXT, published_text TEXT, summary TEXT, fetched_at INTEGER NOT NULL, " +
                        "read INTEGER NOT NULL DEFAULT 0, UNIQUE (feed_id, guid))",
            )
            db.execSQL("INSERT INTO feeds (id, url, title, added_at, etag) VALUES (1, 'https://example.com/feed', 'Example', 1000, '\"v1\"')")
            db.execSQL(
                "INSERT INTO items (feed_id, guid, title, link, published_text, summary, fetched_at, read) " +
                        "VALUES (1, 'g1', 'One', 'https://example.com/1', 'Wed, 02 Dec 2026 15:56:39 GMT', 'A summary', 2000, 1)",
            )
            // Both processes may open the database after an update: the step runs once.
            FeedDb.upgrade(db, 1)
            FeedDb.upgrade(db, 1)
            val itemColumns = columns(db, "items")
            for (c in listOf("image", "author", "duration_s", "comments", "published")) assertTrue("$c in $itemColumns", c in itemColumns)
            assertTrue("icon" in columns(db, "feeds"))
            db.rawQuery(
                "SELECT title, link, published_text, summary, fetched_at, read, image, author, duration_s, comments, published FROM items WHERE guid = 'g1'",
                null,
            ).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("One", c.getString(0))
                assertEquals("https://example.com/1", c.getString(1))
                assertEquals("Wed, 02 Dec 2026 15:56:39 GMT", c.getString(2))
                assertEquals("A summary", c.getString(3))
                assertEquals(2000L, c.getLong(4))
                assertEquals(1, c.getInt(5))
                for (i in 6..10) assertTrue("column $i is empty", c.isNull(i))
            }
            db.rawQuery("SELECT title, etag, icon FROM feeds WHERE id = 1", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Example", c.getString(0))
                assertEquals("\"v1\"", c.getString(1))
                assertTrue(c.isNull(2))
            }
        } finally {
            db.close()
        }
    }

    /** From version 2 to 3: items keep their rows and get `saved`, off. */
    @Test
    fun version2GetsSavedOff() {
        val db = SQLiteDatabase.create(null)
        try {
            db.execSQL("CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, added_at INTEGER NOT NULL)")
            // The items table of version 2, with a read item.
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE, " +
                        "guid TEXT NOT NULL, title TEXT NOT NULL, link TEXT, published_text TEXT, summary TEXT, fetched_at INTEGER NOT NULL, " +
                        "read INTEGER NOT NULL DEFAULT 0, image TEXT, author TEXT, duration_s INTEGER, comments INTEGER, published INTEGER, " +
                        "UNIQUE (feed_id, guid))",
            )
            db.execSQL("ALTER TABLE feeds ADD COLUMN icon TEXT")
            db.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (1, 'https://example.com/feed', 1000)")
            db.execSQL("INSERT INTO items (feed_id, guid, title, fetched_at, read, published) VALUES (1, 'g1', 'One', 2000, 1, 3000)")
            FeedDb.upgrade(db, 2)
            FeedDb.upgrade(db, 2)
            assertTrue("saved" in columns(db, "items"))
            db.rawQuery("SELECT title, read, published, saved FROM items WHERE guid = 'g1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("One", c.getString(0))
                assertEquals(1, c.getInt(1))
                assertEquals(3000L, c.getLong(2))
                assertEquals(0, c.getInt(3))
            }
            // Version 1 gets it too, in the same steps.
            val v1 = SQLiteDatabase.create(null)
            try {
                v1.execSQL("CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, added_at INTEGER NOT NULL)")
                v1.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL, guid TEXT NOT NULL, title TEXT NOT NULL, fetched_at INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0)")
                FeedDb.upgrade(v1, 1)
                assertTrue("saved" in columns(v1, "items"))
            } finally {
                v1.close()
            }
        } finally {
            db.close()
        }
    }

    /** From version 3 to 4: every feed and item stays as it was, and feeds get `removed`, off. */
    @Test
    fun version3KeepsEveryRowAndGetsRemovedOff() {
        val db = SQLiteDatabase.create(null)
        try {
            // The tables of version 3, as onCreate made them.
            db.execSQL(
                "CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, title TEXT, added_at INTEGER NOT NULL, " +
                        "last_fetch INTEGER, last_status TEXT, etag TEXT, last_modified TEXT, notify INTEGER NOT NULL DEFAULT 0, " +
                        "interval_min INTEGER NOT NULL DEFAULT 60, enabled INTEGER NOT NULL DEFAULT 1, icon TEXT)",
            )
            db.execSQL(
                "CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE, " +
                        "guid TEXT NOT NULL, title TEXT NOT NULL, link TEXT, published_text TEXT, summary TEXT, fetched_at INTEGER NOT NULL, " +
                        "read INTEGER NOT NULL DEFAULT 0, image TEXT, author TEXT, duration_s INTEGER, comments INTEGER, published INTEGER, " +
                        "saved INTEGER NOT NULL DEFAULT 0, UNIQUE (feed_id, guid))",
            )
            db.execSQL(
                "INSERT INTO feeds (id, url, title, added_at, last_fetch, last_status, etag, notify, interval_min, enabled, icon) " +
                        "VALUES (1, 'https://example.com/feed', 'Example', 1000, 5000, 'ok', '\"v3\"', 1, 120, 0, 'https://example.com/i.png')",
            )
            db.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (2, 'https://example.com/other', 1100)")
            db.execSQL("INSERT INTO items (feed_id, guid, title, fetched_at, read, saved) VALUES (1, 'g1', 'One', 2000, 1, 1)")
            db.execSQL("INSERT INTO items (feed_id, guid, title, fetched_at, read, saved, image) VALUES (1, 'g2', 'Two', 2100, 0, 0, 'https://p.example/2.jpg')")
            db.execSQL("INSERT INTO items (feed_id, guid, title, fetched_at) VALUES (2, 'g1', 'Other', 2200)")
            FeedDb.upgrade(db, 3)
            FeedDb.upgrade(db, 3)
            assertTrue("removed" in columns(db, "feeds"))
            db.rawQuery(
                "SELECT id, url, title, added_at, last_fetch, last_status, etag, notify, interval_min, enabled, icon, removed FROM feeds ORDER BY id",
                null,
            ).use { c ->
                assertTrue(c.moveToNext())
                assertEquals(1L, c.getLong(0))
                assertEquals("https://example.com/feed", c.getString(1))
                assertEquals("Example", c.getString(2))
                assertEquals(1000L, c.getLong(3))
                assertEquals(5000L, c.getLong(4))
                assertEquals("ok", c.getString(5))
                assertEquals("\"v3\"", c.getString(6))
                assertEquals(1, c.getInt(7))
                assertEquals(120, c.getInt(8))
                assertEquals(0, c.getInt(9))
                assertEquals("https://example.com/i.png", c.getString(10))
                assertEquals(0, c.getInt(11))
                assertTrue(c.moveToNext())
                assertEquals(2L, c.getLong(0))
                assertEquals(0, c.getInt(11))
                assertTrue("two feeds", !c.moveToNext())
            }
            db.rawQuery("SELECT feed_id, guid, title, fetched_at, read, saved, image FROM items ORDER BY id", null).use { c ->
                val rows = buildList<List<Any?>> {
                    while (c.moveToNext()) add(listOf(c.getLong(0), c.getString(1), c.getString(2), c.getLong(3), c.getInt(4), c.getInt(5), c.getString(6)))
                }
                assertEquals(
                    listOf(
                        listOf(1L, "g1", "One", 2000L, 1, 1, null),
                        listOf(1L, "g2", "Two", 2100L, 0, 0, "https://p.example/2.jpg"),
                        listOf(2L, "g1", "Other", 2200L, 0, 0, null),
                    ),
                    rows,
                )
            }
        } finally {
            db.close()
        }
    }

    /** The ids of [db]'s feeds in the order they are listed ([FeedDb.ORDER]), each with its position. */
    private fun order(db: SQLiteDatabase): List<Pair<Long, Long?>> =
        db.rawQuery("SELECT id, position FROM feeds ORDER BY ${FeedDb.ORDER}", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0) to if (c.isNull(1)) null else c.getLong(1)) }
        }

    /** The tables of version 4, as onCreate made them. */
    private fun version4(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, title TEXT, added_at INTEGER NOT NULL, " +
                    "last_fetch INTEGER, last_status TEXT, etag TEXT, last_modified TEXT, notify INTEGER NOT NULL DEFAULT 0, " +
                    "interval_min INTEGER NOT NULL DEFAULT 60, enabled INTEGER NOT NULL DEFAULT 1, icon TEXT, " +
                    "removed INTEGER NOT NULL DEFAULT 0)",
        )
        db.execSQL(
            "CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE, " +
                    "guid TEXT NOT NULL, title TEXT NOT NULL, link TEXT, published_text TEXT, summary TEXT, fetched_at INTEGER NOT NULL, " +
                    "read INTEGER NOT NULL DEFAULT 0, image TEXT, author TEXT, duration_s INTEGER, comments INTEGER, published INTEGER, " +
                    "saved INTEGER NOT NULL DEFAULT 0, UNIQUE (feed_id, guid))",
        )
    }

    /**
     * From version 4 to 5: every feed stays as it was, and gets a position in the order of its id,
     * the order the feeds were listed in before: also when the rows were written in another order,
     * and for a feed removed with saved items. Run twice, the step changes nothing more.
     */
    @Test
    fun version4GetsPositionsInTheOrderOfTheIds() {
        val db = SQLiteDatabase.create(null)
        try {
            version4(db)
            db.execSQL("INSERT INTO feeds (id, url, title, added_at) VALUES (3, 'https://example.com/c', 'Charlie', 1300)")
            db.execSQL("INSERT INTO feeds (id, url, title, added_at, removed) VALUES (1, 'https://example.com/a', 'Alpha', 1100, 1)")
            db.execSQL("INSERT INTO feeds (id, url, title, added_at, enabled) VALUES (7, 'https://example.com/g', 'Golf', 1700, 0)")
            db.execSQL("INSERT INTO feeds (id, url, title, added_at) VALUES (2, 'https://example.com/b', 'Bravo', 1200)")
            FeedDb.upgrade(db, 4)
            FeedDb.upgrade(db, 4)
            assertTrue("position" in columns(db, "feeds"))
            assertEquals(listOf(1L to 0L, 2L to 1L, 3L to 2L, 7L to 3L), order(db))
            db.rawQuery("SELECT title, added_at, enabled, removed FROM feeds WHERE id = 7", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Golf", c.getString(0))
                assertEquals(1700L, c.getLong(1))
                assertEquals(0, c.getInt(2))
                assertEquals(0, c.getInt(3))
            }
        } finally {
            db.close()
        }
        // Version 1 gets them too, in the same steps.
        val v1 = SQLiteDatabase.create(null)
        try {
            v1.execSQL("CREATE TABLE feeds (id INTEGER PRIMARY KEY AUTOINCREMENT, url TEXT NOT NULL UNIQUE, added_at INTEGER NOT NULL)")
            v1.execSQL("CREATE TABLE items (id INTEGER PRIMARY KEY AUTOINCREMENT, feed_id INTEGER NOT NULL, guid TEXT NOT NULL, title TEXT NOT NULL, fetched_at INTEGER NOT NULL, read INTEGER NOT NULL DEFAULT 0)")
            v1.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (5, 'https://example.com/e', 1500)")
            v1.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (4, 'https://example.com/d', 1400)")
            FeedDb.upgrade(v1, 1)
            assertEquals(listOf(4L to 0L, 5L to 1L), order(v1))
        } finally {
            v1.close()
        }
    }

    /**
     * From version 5 to 6: every feed keeps its new items for the Feeds window (`history` on), and
     * every item stored before is listed as ever (`log_only` off). Run twice, the step changes nothing more.
     */
    @Test
    fun version5KeepsEveryFeedsHistoryOn() {
        val db = SQLiteDatabase.create(null)
        try {
            version4(db)
            db.execSQL("ALTER TABLE feeds ADD COLUMN position INTEGER")
            db.execSQL("INSERT INTO feeds (id, url, added_at, notify, position) VALUES (1, 'https://example.com/a', 1100, 1, 0)")
            db.execSQL("INSERT INTO items (feed_id, guid, title, fetched_at, read) VALUES (1, 'g1', 'One', 2000, 0)")
            FeedDb.upgrade(db, 5)
            FeedDb.upgrade(db, 5)
            assertTrue("history" in columns(db, "feeds"))
            assertTrue("log_only" in columns(db, "items"))
            db.rawQuery("SELECT notify, position, history FROM feeds WHERE id = 1", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(listOf(1, 0, 1), listOf(c.getInt(0), c.getInt(1), c.getInt(2)))
            }
            db.rawQuery("SELECT title, read, log_only FROM items WHERE guid = 'g1'", null).use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("One", c.getString(0))
                assertEquals(0, c.getInt(1))
                assertEquals(0, c.getInt(2))
            }
        } finally {
            db.close()
        }
    }

    /**
     * From version 6 to 7: every feed stays as it was, without tags. Run again, also after a downgrade
     * to 6 that kept the column, the step leaves the tags there are.
     */
    @Test
    fun version6GetsTagsAndKeepsThem() {
        val db = SQLiteDatabase.create(null)
        fun rows() = db.rawQuery("SELECT url, notify, position, history, tags FROM feeds ORDER BY id", null).use { c ->
            buildList { while (c.moveToNext()) add(listOf(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4))) }
        }
        try {
            version4(db)
            db.execSQL("ALTER TABLE feeds ADD COLUMN position INTEGER")
            db.execSQL("ALTER TABLE feeds ADD COLUMN history INTEGER NOT NULL DEFAULT 1")
            db.execSQL("ALTER TABLE items ADD COLUMN log_only INTEGER NOT NULL DEFAULT 0")
            db.execSQL("INSERT INTO feeds (id, url, added_at, notify, position, history) VALUES (1, 'https://example.com/a', 1100, 1, 0, 0)")
            FeedDb.upgrade(db, 6)
            FeedDb.upgrade(db, 6)
            assertEquals(listOf(listOf("https://example.com/a", "1", "0", "0", null)), rows())
            db.execSQL("UPDATE feeds SET tags = 'linux tech' WHERE id = 1")
            // As the older version adds a feed: it knows no tags.
            db.execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (2, 'https://example.com/b', 1200, 1)")
            FeedDb.upgrade(db, 6)
            assertEquals(
                listOf(
                    listOf("https://example.com/a", "1", "0", "0", "linux tech"),
                    listOf("https://example.com/b", "0", "1", "1", null),
                ),
                rows(),
            )
        } finally {
            db.close()
        }
    }

    /**
     * Back from an older Kolahal (a downgrade keeps the database, [FeedDb.onDowngrade]): the order
     * set before stays, and a feed that version added, with no position, goes last at the next update.
     */
    @Test
    fun aFeedAnOlderKolahalAddedGoesLast() {
        val db = SQLiteDatabase.create(null)
        try {
            version4(db)
            db.execSQL("ALTER TABLE feeds ADD COLUMN position INTEGER")
            // Arranged on the Feeds tab: 3 first, then 1, then 2.
            db.execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (1, 'https://example.com/a', 1100, 1)")
            db.execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (2, 'https://example.com/b', 1200, 2)")
            db.execSQL("INSERT INTO feeds (id, url, added_at, position) VALUES (3, 'https://example.com/c', 1300, 0)")
            // What the older Kolahal added: no position.
            db.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (5, 'https://example.com/e', 1500)")
            db.execSQL("INSERT INTO feeds (id, url, added_at) VALUES (4, 'https://example.com/d', 1400)")
            // Listed before the step runs, they come last already.
            assertEquals(listOf(3L, 1L, 2L, 4L, 5L), order(db).map { it.first })
            FeedDb.upgrade(db, 4)
            assertEquals(listOf(3L to 0L, 1L to 1L, 2L to 2L, 4L to 3L, 5L to 4L), order(db))
        } finally {
            db.close()
        }
    }

    /**
     * An item stored before (as an older Kolahal stored it) gets what it lacks at the next fetch,
     * keeps what it has, and takes the feed's comment count each time. A fetch that changes nothing writes nothing.
     */
    @Test
    fun aKnownItemGetsWhatItLacksAndItsCommentCount() {
        val repo = FeedRepository.get(context)
        val feed = repo.add("https://example.com/upgrade-fill-${System.nanoTime()}.xml")
            .also { repo.setEnabled(it.id, false) }
        try {
            repo.insertItems(feed.id, listOf(FeedRepository.NewItem("u1", "One", null, null, null)))
            with(repo.items(feed.id).single()) {
                assertNull(image)
                assertNull(published)
            }
            val before = repo.version.value
            val again = repo.insertItems(
                feed.id, listOf(
                    FeedRepository.NewItem(
                        "u1", "One", null, "Wed, 02 Dec 2026 15:56:39 GMT", null,
                        image = "https://p.example/1.jpg", author = "Jane Doe", durationS = 60,
                        comments = 3, published = 1796226999000L,
                    )
                )
            )
            assertTrue("nothing new", again.isEmpty())
            assertTrue("the Feeds screen reads it again", repo.version.value > before)
            with(repo.items(feed.id).single()) {
                assertEquals("https://p.example/1.jpg", image)
                assertEquals("Jane Doe", author)
                assertEquals(60L, durationS)
                assertEquals(3, comments)
                assertEquals(1796226999000L, published)
            }

            repo.insertItems(
                feed.id, listOf(
                    FeedRepository.NewItem(
                        "u1", "One", null, null, null,
                        image = "https://p.example/other.jpg", author = "Someone Else", comments = 5,
                    )
                )
            )
            with(repo.items(feed.id).single()) {
                assertEquals("https://p.example/1.jpg", image)
                assertEquals("Jane Doe", author)
                assertEquals(5, comments)
            }

            val unchanged = repo.version.value
            repo.insertItems(feed.id, listOf(FeedRepository.NewItem("u1", "One", null, null, null, comments = 5)))
            assertEquals(unchanged, repo.version.value)
        } finally {
            repo.remove(feed.id)
        }
    }

    /** A fetch stores the feed's icon; one that names none keeps it. */
    @Test
    fun aFeedKeepsItsIcon() {
        val repo = FeedRepository.get(context)
        val feed = repo.add("https://example.com/upgrade-icon-${System.nanoTime()}.xml")
            .also { repo.setEnabled(it.id, false) }
        try {
            assertNull(repo.byId(feed.id)!!.icon)
            repo.recordFetch(feed.id, "ok", icon = "https://example.com/favicon.ico")
            repo.recordFetch(feed.id, "not modified")
            assertEquals("https://example.com/favicon.ico", repo.byId(feed.id)!!.icon)
            assertEquals("https://example.com/favicon.ico", repo.all().single { it.id == feed.id }.icon)
        } finally {
            repo.remove(feed.id)
        }
    }
}
