/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.feeds

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.mtwabpin.kolahal.data.Singleton

/**
 * Feed subscriptions and their fetched items.
 * - A feed removed while it has items saved for later keeps its row, marked `removed`, with only
 *   those items: they keep their feed's name and icon, and the cascade can't delete them. Such a
 *   feed is no subscription: [FeedRepository] leaves it out of everything but the saved items, and
 *   deletes its row once its last item is unsaved. Subscribing to its address again brings it back.
 * - This database is separate from `kolahal.db`, so the feed schema can change without touching
 *   the log and script database.
 * - WAL lets one writer work while others read. The fetch worker's thread writes while home reads,
 *   both in the main process.
 * - The `:script` process opens this database too, only to read: a script's `feeds.unread`
 *   ([com.mtwabpin.kolahal.script.HostData.feedsUnread]). Every write stays in the main process.
 *   [FeedRepository.add] must never run in `:script`: it reads settings that only the main
 *   process can see.
 */
class FeedDb private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, NAME, null, VERSION) {

    // WAL from the moment it opens, as [com.mtwabpin.kolahal.data.Db] does: both processes open it.
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS feeds (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                url TEXT NOT NULL UNIQUE,
                title TEXT,
                added_at INTEGER NOT NULL,
                last_fetch INTEGER,
                last_status TEXT,
                etag TEXT,
                last_modified TEXT,
                notify INTEGER NOT NULL DEFAULT 0,
                interval_min INTEGER NOT NULL DEFAULT 60,
                enabled INTEGER NOT NULL DEFAULT 1,
                icon TEXT,
                removed INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS items (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                feed_id INTEGER NOT NULL REFERENCES feeds(id) ON DELETE CASCADE,
                guid TEXT NOT NULL,
                title TEXT NOT NULL,
                link TEXT,
                published_text TEXT,
                summary TEXT,
                fetched_at INTEGER NOT NULL,
                read INTEGER NOT NULL DEFAULT 0,
                image TEXT,
                author TEXT,
                duration_s INTEGER,
                comments INTEGER,
                published INTEGER,
                saved INTEGER NOT NULL DEFAULT 0,
                UNIQUE (feed_id, guid)
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS items_feed_read ON items(feed_id, read)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) =
        upgrade(db, oldVersion)

    /**
     * A database from a newer Kolahal is kept as it is, as [com.mtwabpin.kolahal.data.Db] does. Android's
     * default would throw at every open. Its number goes down to this one's, so the next update runs [upgrade] again.
     * An older Kolahal doesn't know `removed` (version 4): it shows such a feed as a subscription again,
     * with its saved items, and nothing is lost.
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object : Singleton<FeedDb>(::FeedDb) {
        private const val NAME = "feeds.db"
        private const val VERSION = 4

        /**
         * Brings a database from [oldVersion] to [VERSION]. Tests run it on a database of their own.
         * Both processes may open the database right after an update, and a database kept through a
         * downgrade ([onDowngrade]) runs the steps again later. So each step is safe to run twice.
         */
        internal fun upgrade(db: SQLiteDatabase, oldVersion: Int) {
            // Version 2: an item's picture, author, duration, comment count and time, and a feed's icon.
            if (oldVersion < 2) {
                for ((column, type) in ITEM_COLUMNS_2) {
                    if (!hasColumn(db, "items", column)) db.execSQL("ALTER TABLE items ADD COLUMN $column $type")
                }
                if (!hasColumn(db, "feeds", "icon")) db.execSQL("ALTER TABLE feeds ADD COLUMN icon TEXT")
            }
            // Version 3: an item saved for later, kept past the item limit.
            if (oldVersion < 3 && !hasColumn(db, "items", "saved")) {
                db.execSQL("ALTER TABLE items ADD COLUMN saved INTEGER NOT NULL DEFAULT 0")
            }
            // Version 4: a feed removed while it has saved items stays, marked removed, to hold and name them.
            if (oldVersion < 4 && !hasColumn(db, "feeds", "removed")) {
                db.execSQL("ALTER TABLE feeds ADD COLUMN removed INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** The columns version 2 adds to `items`. */
        private val ITEM_COLUMNS_2 = listOf(
            "image" to "TEXT",
            "author" to "TEXT",
            "duration_s" to "INTEGER",
            "comments" to "INTEGER",
            "published" to "INTEGER",
        )

        private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean =
            db.rawQuery("PRAGMA table_info($table)", null).use { c ->
                generateSequence { if (c.moveToNext()) c.getString(c.getColumnIndexOrThrow("name")) else null }.any { it == column }
            }

        /** Items kept per feed, saved ones not counted. The oldest read items are deleted first; saved ones never. */
        const val MAX_ITEMS_PER_FEED = 300
    }
}
