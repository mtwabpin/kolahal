// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.data.KeptDb
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.hasColumn
import com.mtwabpin.kolahal.data.number

/**
 * Feed subscriptions and their fetched items.
 * - A feed removed while it has items saved for later keeps its row, marked `removed`, with only
 *   those items: they keep their feed's name and icon, and the cascade can't delete them. Such a
 *   feed is no subscription: [FeedRepository] leaves it out of everything but the saved items, and
 *   deletes its row once its last item is unsaved. Subscribing to its address again brings it back.
 * - A feed with history off (`history` 0, [FeedRepository.setHistory]) still logs its new items, but
 *   stores them `log_only` and read, only so the next fetch knows them. The Feeds window, the unread
 *   counts, `feed read`/`feed all` and a plugin's `feeds.unread` leave them out. When it is
 *   turned off or on, the items the feed has become such ones too, all but the saved ones.
 * - Feeds are listed by their `position` ([ORDER]): the order you give them on the Feeds tab
 *   ([FeedRepository.move]). A new feed goes last.
 * - A feed's `tags` are one text with a space between (`linux tech`), or null for none, as a todo's
 *   are ([com.mtwabpin.kolahal.productivity.TodoTags]): they go with the row, in a backup too.
 * - This database is separate from `kolahal.db`, so the feed schema can change without touching
 *   the log and script database.
 * - WAL lets one writer work while others read. The fetch worker's thread writes while home reads,
 *   both in the main process.
 * - The `:script` process opens this database too, only to read: a script's `feeds.unread`
 *   ([com.mtwabpin.kolahal.script.HostData.feedsUnread]). Every write stays in the main process.
 *   [FeedRepository.add] must never run in `:script`: it reads settings that only the main
 *   process can see.
 * - A damaged one is kept, as kolahal.db is ([KeptDb]).
 */
class FeedDb internal constructor(context: Context, name: String) : KeptDb(context, name, VERSION) {

    // A test opens a database of its own by name, as [com.mtwabpin.kolahal.data.Db]'s do.
    private constructor(context: Context) : this(context, DamagedDb.FEEDS)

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
                removed INTEGER NOT NULL DEFAULT 0,
                position INTEGER,
                history INTEGER NOT NULL DEFAULT 1,
                tags TEXT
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
                log_only INTEGER NOT NULL DEFAULT 0,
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
     * with its saved items, and nothing is lost. Nor `position` (version 5): it lists the feeds by id,
     * and a feed it adds has no position. The next update runs [upgrade] again, which puts such feeds last.
     * Nor `history` and `log_only` (version 6): it keeps every feed's new items, and shows those a
     * feed with history off only logged, as read. Nor `tags` (version 7): it leaves them as they are,
     * and a feed it adds has none.
     */
    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    companion object : Singleton<FeedDb>(::FeedDb) {
        private const val VERSION = 7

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
            // Version 5: the feeds' order, as you arrange it on the Feeds tab. Before, they were listed by id.
            if (oldVersion < 5) {
                if (!hasColumn(db, "feeds", "position")) db.execSQL("ALTER TABLE feeds ADD COLUMN position INTEGER")
                placeUnplaced(db)
            }
            // Version 6: a feed's history switch, and the items fetched while it was off. Such an item
            // is only logged: it is kept so the next fetch knows it, but no list or count shows it.
            if (oldVersion < 6) {
                if (!hasColumn(db, "feeds", "history")) db.execSQL("ALTER TABLE feeds ADD COLUMN history INTEGER NOT NULL DEFAULT 1")
                if (!hasColumn(db, "items", "log_only")) db.execSQL("ALTER TABLE items ADD COLUMN log_only INTEGER NOT NULL DEFAULT 0")
            }
            // Version 7: a feed's tags. Feeds from before have none.
            if (oldVersion < 7 && !hasColumn(db, "feeds", "tags")) db.execSQL("ALTER TABLE feeds ADD COLUMN tags TEXT")
        }

        /**
         * Gives each feed that has no position one after the last feed's, in the order of their ids:
         * the feeds of a database from before version 5, those an older Kolahal added after a downgrade
         * ([onDowngrade]), and those of a backup from before version 5.
         */
        internal fun placeUnplaced(db: SQLiteDatabase) {
            val unplaced = db.rawQuery("SELECT id FROM feeds WHERE position IS NULL ORDER BY id", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }
            }
            if (unplaced.isEmpty()) return
            var next = db.number("SELECT COALESCE(MAX(position) + 1, 0) FROM feeds")
            val place = db.compileStatement("UPDATE feeds SET position = ? WHERE id = ?")
            try {
                for (id in unplaced) {
                    place.bindLong(1, next++)
                    place.bindLong(2, id)
                    place.executeUpdateDelete()
                }
            } finally {
                place.close()
            }
        }

        /**
         * The order the feeds are listed in, everywhere: by `position`, as arranged on the Feeds tab,
         * then by id. A feed without one ([placeUnplaced] not run yet) comes last.
         */
        const val ORDER = "position IS NULL, position, id"

        /** The columns version 2 adds to `items`. */
        private val ITEM_COLUMNS_2 = listOf(
            "image" to "TEXT",
            "author" to "TEXT",
            "duration_s" to "INTEGER",
            "comments" to "INTEGER",
            "published" to "INTEGER",
        )

        /** The most one item may hold in its texts (bytes), far more than a fetched one does. A feed's address may be as long. */
        private const val MAX_ROW = 64 * 1024

        /** The bytes of an item's texts together. */
        private val ITEM_BYTES = listOf("guid", "title", "link", "published_text", "summary", "image", "author")
            .joinToString(" + ") { "COALESCE(length(CAST($it AS BLOB)), 0)" }

        /**
         * Trims or drops rows too big to read back (the 2 MB cursor window), stored before a feed's texts had limits:
         * with one, no list of items and no backup could be read. An item keeps its place without its link and date, and
         * with the start of its title. One whose guid is the long part goes. Part of [com.mtwabpin.kolahal.data.KvStore.repairOversized].
         */
        internal fun repairOversized(db: SQLiteDatabase) {
            db.execSQL("UPDATE feeds SET title = substr(title, 1, 499) || '…' WHERE length(title) > 500")
            db.execSQL("DELETE FROM feeds WHERE length(CAST(url AS BLOB)) > $MAX_ROW")
            db.execSQL(
                "UPDATE items SET title = substr(title, 1, 500), link = NULL, published_text = NULL WHERE $ITEM_BYTES > $MAX_ROW"
            )
            db.execSQL("DELETE FROM items WHERE $ITEM_BYTES > $MAX_ROW")
        }

        /** Items kept per feed, saved ones not counted. The oldest read items are deleted first; saved ones never. */
        const val MAX_ITEMS_PER_FEED = 300
    }
}
