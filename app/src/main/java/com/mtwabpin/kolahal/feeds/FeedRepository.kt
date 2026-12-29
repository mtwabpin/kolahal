// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteStatement
import androidx.core.database.sqlite.transaction
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.number
import com.mtwabpin.kolahal.data.rows
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.script.FeedFields
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** A subscription row, including the HTTP validators used for conditional GETs. */
data class Feed(
    val id: Long,
    val url: String,
    val title: String?,
    val lastFetch: Long?,
    val etag: String?,
    val lastModified: String?,
    val notify: Boolean,
    val intervalMin: Int,
    val enabled: Boolean,
    /** The feed's icon, an https address the feed named ([com.mtwabpin.kolahal.script.FeedFields.icon]). */
    val icon: String? = null,
    /** Whether its new items are kept for the Feeds window ([FeedRepository.setHistory]); off, they are only logged. */
    val history: Boolean = true,
    /** Its tags, lower case and without `#` ([FeedRepository.changeTags]), in the order they were given. */
    val tags: List<String> = emptyList(),
) {
    /** Label for log lines and notifications. */
    val shortName: String get() = FeedUrl.shortName(title, url)
}

/** A feed with its item counts, for listings. */
data class FeedInfo(
    val id: Long,
    val url: String,
    val title: String?,
    val unread: Int,
    val total: Int,
    val lastFetch: Long?,
    val lastStatus: String?,
    val notify: Boolean,
    val intervalMin: Int,
    val enabled: Boolean,
    /** The feed's icon, as [Feed.icon]. */
    val icon: String? = null,
    /** Its items saved for later ([FeedItem.saved]). */
    val saved: Int = 0,
    /**
     * Removed while it had saved items ([FeedRepository.remove]): no subscription, kept only to hold
     * and name those. Only [FeedRepository.all] with `withRemoved` gives such a feed.
     */
    val removed: Boolean = false,
    /** As [Feed.history]. [unread] and [total] never count the items it only logged. */
    val history: Boolean = true,
    /** As [Feed.tags]. */
    val tags: List<String> = emptyList(),
)

/**
 * An item of a feed. [publishedText] is the date as the feed wrote it; [published] is that date in
 * milliseconds since 1970, null when it can't be read. [image] is an https picture the feed named,
 * [durationS] a podcast episode's length in seconds, [comments] its comment count where the feed gives one.
 */
data class FeedItem(
    val id: Long,
    val feedId: Long,
    val guid: String,
    val title: String,
    val link: String?,
    val publishedText: String?,
    val summary: String?,
    val fetchedAt: Long,
    val read: Boolean,
    val image: String? = null,
    val author: String? = null,
    val durationS: Long? = null,
    val comments: Int? = null,
    val published: Long? = null,
    /** Saved for later: kept past the feed's item limit, and listed under Saved on the feed page. */
    val saved: Boolean = false,
    /** Fetched while its feed had history off, or from before that was switched ([FeedRepository.setHistory]): never listed. */
    val logOnly: Boolean = false,
)

/** The words of a search for items ([FeedRepository.items]): [query] split at spaces, each as typed. */
internal fun feedSearchWords(query: String): List<String> = query.split(Regex("\\s+")).filter { it.isNotEmpty() }

/**
 * A LIKE pattern that finds [word] anywhere, as it is: `%`, `_` and the escape character `\` in it
 * are escaped, so each matches only itself (with `ESCAPE '\'`).
 */
internal fun likePattern(word: String): String =
    "%" + word.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"

/** Subscriptions and items. Every write increases [version], so screens can query again. */
class FeedRepository private constructor(private val context: Context) {
    private val db = FeedDb.get(context)

    private val _version = MutableStateFlow(0)

    /** Increases on every change made in this process. */
    val version: StateFlow<Int> = _version.asStateFlow()

    // The repository's own: it lives as long as the process, not as long as a screen.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /**
     * Makes [write] off the main thread, one at a time in the order asked, on the repository's own
     * scope: a change asked for as a screen goes away (its window stopped or closed) is still made.
     * The result says whether it worked; nothing needs to wait for it.
     */
    fun later(write: () -> Unit): Deferred<Unit> = writes.async { write() }

    /**
     * Subscribes to [url], after normalizing it, fetched every [intervalMin] minutes (at least
     * [FeedScheduler.MIN_INTERVAL_MIN], as [setInterval] keeps it). The new feed comes last in the
     * order ([move]). Adding an existing URL returns the existing feed, as it is, where it is.
     *
     * A feed removed while it had saved items ([remove]) comes back: the same feed, on, last, with
     * the settings of a new subscription, and its saved items its own again. Its title and icon stay
     * unless [title] is given, and it is fetched again in full.
     * @throws IllegalArgumentException when the address isn't an http(s) URL.
     */
    fun add(
        url: String,
        title: String? = null,
        intervalMin: Int = FeedScheduler.DEFAULT_INTERVAL_MIN,
    ): Feed {
        val normalized =
            FeedUrl.normalize(url) ?: throw IllegalArgumentException("Not an http(s) URL: ${FeedUrl.shown(url)}")
        byUrl(normalized)?.let { return it }
        val values = ContentValues().apply {
            put("url", normalized)
            // An OPML file may give any text, of any length.
            title?.let { FeedFields.title(StyledText.strip(it)) }?.takeIf { it.isNotEmpty() }?.let { put("title", it) }
            put("added_at", System.currentTimeMillis())
            put(
                "interval_min",
                intervalMin.coerceAtLeast(FeedScheduler.MIN_INTERVAL_MIN)
            )
            // A new subscription doesn't notify: the feed's own Notifications switch turns that on.
            put("notify", 0)
            // It keeps its new items for the Feeds window: its Add to Unread switch turns that off.
            put("history", 1)
        }
        val w = db.writableDatabase
        w.transaction {
            val back = w.update(
                "feeds",
                ContentValues(values).apply {
                    put("removed", 0)
                    put("enabled", 1)
                    putNull("tags")
                    FETCH_STATE.forEach { putNull(it) }
                },
                "url = ? AND removed = 1",
                arrayOf(normalized),
            )
            val added = back > 0 ||
                    w.insertWithOnConflict("feeds", null, values, SQLiteDatabase.CONFLICT_IGNORE) != -1L
            // Last in the order ([move]): a new feed, and one that comes back.
            if (added) w.execSQL(
                "UPDATE feeds SET position = (SELECT COALESCE(MAX(position) + 1, 0) FROM feeds) WHERE url = ?",
                arrayOf(normalized),
            )
        }
        changed()
        return byUrl(normalized) ?: error("Couldn't add the feed")
    }

    /**
     * Moves feed [id] to [url], after normalizing it. This is for a feed subscribed with a typo.
     * - Removed: what fetches learnt from the old address (its validators, the last fetch time and status).
     * - Kept: its items, title and settings.
     * @throws IllegalArgumentException when the address isn't an http(s) URL, another feed has it,
     * or there's no feed [id].
     */
    fun setUrl(id: Long, url: String): Feed {
        val normalized =
            FeedUrl.normalize(url) ?: throw IllegalArgumentException("Not an http(s) URL: ${FeedUrl.shown(url)}")
        val feed = byId(id) ?: throw IllegalArgumentException("No feed #$id")
        if (normalized == feed.url) return feed
        if (byUrl(normalized) != null) throw IllegalArgumentException("Already subscribed to ${FeedUrl.shown(normalized)}")
        val w = db.writableDatabase
        w.transaction {
            // A feed removed with saved items at that address gives them to this one, and goes.
            val gone = w.number("SELECT id FROM feeds WHERE url = ? AND removed = 1", normalized)
            if (gone != 0L) moveItems(w, from = gone, to = id)
            w.update(
                "feeds",
                ContentValues().apply {
                    put("url", normalized)
                    FETCH_STATE.forEach { putNull(it) }
                },
                "id = ?",
                arrayOf(id.toString()),
            )
        }
        changed()
        return byId(id) ?: error("Couldn't change the feed's address")
    }

    /** Gives feed [to] the items of feed [from], and deletes [from]. An item both have stays as [to] has it, saved when either was. */
    private fun moveItems(w: SQLiteDatabase, from: Long, to: Long) {
        val both = arrayOf(to.toString(), from.toString())
        w.execSQL("UPDATE OR IGNORE items SET feed_id = ? WHERE feed_id = ?", both)
        w.execSQL(
            "UPDATE items SET saved = 1 WHERE feed_id = ? AND guid IN (SELECT guid FROM items WHERE feed_id = ? AND saved = 1)",
            both,
        )
        w.delete("items", "feed_id = ?", arrayOf(from.toString()))
        w.delete("feeds", "id = ?", arrayOf(from.toString()))
    }

    /**
     * Unsubscribes from feed [id] and deletes its items, but not those saved for later. A feed with
     * saved items keeps its row, marked removed, with only them: it isn't fetched, listed, exported
     * or counted, and only the Saved list shows its items, by its name. Unsaving the last one
     * deletes it ([setSaved]); subscribing to its address again brings it back ([add]).
     * Returns how many saved items were kept.
     */
    fun remove(id: Long): Int {
        val w = db.writableDatabase
        var kept = 0
        w.transaction { kept = drop(w, id) }
        changed()
        return kept
    }

    /** What [remove] does to the tables, in the transaction of its caller. */
    private fun drop(w: SQLiteDatabase, id: Long): Int {
        val args = arrayOf(id.toString())
        // Delete items explicitly rather than by the cascade, in case foreign keys were off for this connection.
        w.delete("items", "feed_id = ? AND saved = 0", args)
        val kept = w.number("SELECT COUNT(*) FROM items WHERE feed_id = ?", id.toString()).toInt()
        if (kept == 0) w.delete("feeds", "id = ?", args)
        else w.update(
            "feeds",
            ContentValues().apply {
                put("removed", 1)
                FETCH_STATE.forEach { putNull(it) }
            },
            "id = ?",
            args,
        )
        return kept
    }

    /**
     * A subscription as it was before [take] removed it, for Undo ([restore]): its row and its items', every column. [kept]
     * is how many saved items stayed, as [remove] returns.
     */
    class Removed internal constructor(
        internal val id: Long,
        internal val feed: ContentValues,
        internal val items: List<ContentValues>,
        val kept: Int,
    )

    /** Removes subscription [id] as [remove] does, and hands it back for Undo ([restore]). Null when there is no such subscription. */
    fun take(id: Long): Removed? {
        val w = db.writableDatabase
        var gone: Removed? = null
        w.transaction {
            val feed = w.rows("feeds", "id = ? AND removed = 0", id.toString()).firstOrNull() ?: return@transaction
            val items = w.rows("items", "feed_id = ?", id.toString())
            gone = Removed(id, feed, items, kept = drop(w, id))
        }
        if (gone != null) changed()
        return gone
    }

    /**
     * Subscribes again to a feed that [take] removed, as it was: its id, its place, its settings and tags, its items, read or
     * not, those it only logged too. What its last fetch learnt comes back as well, so the next one finds no old post new.
     * Subscribed to again meanwhile, it still is one feed: this one, with the new posts the other fetched.
     */
    fun restore(gone: Removed) {
        val w = db.writableDatabase
        val id = gone.id.toString()
        w.transaction {
            val again = w.number("SELECT id FROM feeds WHERE url = ? AND id != ?", gone.feed.getAsString("url"), id)
            // Two feeds can't have one address: until its items have moved, the one added since has another.
            if (again != 0L) w.execSQL("UPDATE feeds SET url = ? WHERE id = ?", arrayOf("again:$again", again.toString()))
            // Its row is there while it has saved items.
            if (w.update("feeds", gone.feed, "id = ?", arrayOf(id)) == 0) w.insertOrThrow("feeds", null, gone.feed)
            for (item in gone.items) w.insertWithOnConflict("items", null, item, SQLiteDatabase.CONFLICT_REPLACE)
            if (again != 0L) moveItems(w, from = again, to = gone.id)
        }
        changed()
    }

    /** The subscription [id]; null for a removed feed ([remove]), as for one that doesn't exist. */
    fun byId(id: Long): Feed? = queryFeeds("id = ?", arrayOf(id.toString())).firstOrNull()

    /** The subscription at [url]; null for a removed feed ([remove]). */
    fun byUrl(url: String): Feed? = queryFeeds("url = ?", arrayOf(url)).firstOrNull()

    /** Returns every subscription (raw rows), in their order ([move]). Removed feeds ([remove]) are no subscriptions. */
    fun feeds(): List<Feed> = queryFeeds(null, null)

    /**
     * Returns subscriptions with unread and total counts, in their order ([move]). [withRemoved]: also
     * the feeds removed with saved items ([remove], [FeedInfo.removed]), for the Saved list to name them.
     */
    fun all(withRemoved: Boolean = false): List<FeedInfo> {
        val out = ArrayList<FeedInfo>()
        db.readableDatabase.rawQuery(
            """
            SELECT f.id, f.url, f.title, f.last_fetch, f.last_status, f.notify, f.interval_min, f.enabled,
                   COALESCE(SUM(CASE WHEN i.read = 0 THEN 1 ELSE 0 END), 0), COUNT(i.id), f.icon,
                   COALESCE(SUM(i.saved), 0), f.removed, f.history, f.tags
            FROM feeds f LEFT JOIN items i ON i.feed_id = f.id AND i.log_only = 0
            ${if (withRemoved) "" else "WHERE f.removed = 0"}
            GROUP BY f.id ORDER BY f.position IS NULL, f.position, f.id
            """.trimIndent(),
            null,
        ).use { c ->
            while (c.moveToNext()) {
                out += FeedInfo(
                    id = c.getLong(0),
                    url = c.getString(1),
                    title = c.getString(2),
                    lastFetch = c.lastFetch(),
                    lastStatus = c.getString(4),
                    notify = c.getInt(5) != 0,
                    intervalMin = c.getInt(6),
                    enabled = c.getInt(7) != 0,
                    unread = c.getInt(8),
                    total = c.getInt(9),
                    icon = c.getString(10),
                    saved = c.getInt(11),
                    removed = c.getInt(12) != 0,
                    history = c.getInt(13) != 0,
                    tags = TodoTags.read(c.getString(14)),
                )
            }
        }
        return out
    }

    fun setNotify(id: Long, notify: Boolean) =
        updateFeed(id) { put("notify", if (notify) 1 else 0) }

    /** Sets a feed's refresh interval. It is never below [FeedScheduler.MIN_INTERVAL_MIN]. */
    fun setInterval(id: Long, minutes: Int) =
        updateFeed(id) {
            put(
                "interval_min",
                minutes.coerceAtLeast(FeedScheduler.MIN_INTERVAL_MIN)
            )
        }

    fun setEnabled(id: Long, enabled: Boolean) =
        updateFeed(id) { put("enabled", if (enabled) 1 else 0) }

    /**
     * Whether feed [id] keeps its new items for the Feeds window ([history] on, as a new feed does),
     * or only logs them. Off, a fetch stores each new item read and `log_only` ([insertItems]), only
     * so the next fetch knows it: no list or count shows it, also after history is on again.
     * - Turned off or on, the items the feed has leave the Feeds window, unread ones too, all but the saved ones. Turned on,
     *   only what is fetched from then on is kept there.
     * - Their rows stay as `log_only`, so the next fetch doesn't take them for new.
     * - Set to what it is already, nothing changes.
     *
     * Returns how many items left the Feeds window.
     */
    fun setHistory(id: Long, history: Boolean): Int {
        val w = db.writableDatabase
        val on = if (history) 1 else 0
        var turned = false
        var left = 0
        w.transaction {
            turned = w.update(
                "feeds", ContentValues().apply { put("history", on) },
                "id = ? AND removed = 0 AND history <> ?", arrayOf(id.toString(), on.toString()),
            ) > 0
            if (turned) left = w.update(
                "items", ContentValues().apply { put("read", 1); put("log_only", 1) },
                "feed_id = ? AND saved = 0 AND log_only = 0", arrayOf(id.toString()),
            )
        }
        if (turned) changed()
        return left
    }

    /**
     * Gives subscription [id] the tags [add], after those it has, and takes [remove] away: each once,
     * at most [TodoTags.MAX], as a todo's. Only these change, so two changes asked for one after the
     * other both count. Returns the feed's tags then; null for no such subscription.
     */
    fun changeTags(id: Long, add: List<String> = emptyList(), remove: List<String> = emptyList()): List<String>? {
        val w = db.writableDatabase
        val args = arrayOf(id.toString())
        var tags: List<String>? = null
        var wrote = false
        w.transaction {
            val had = w.rawQuery("SELECT tags FROM feeds WHERE id = ? AND removed = 0", args).use { c ->
                if (c.moveToFirst()) TodoTags.read(c.getString(0)) else null
            } ?: return@transaction
            val now = TodoTags.read(TodoTags.write(TodoTags.merged(had - remove.toSet(), add)))
            tags = now
            if (now == had) return@transaction
            w.update("feeds", ContentValues().apply { put("tags", TodoTags.write(now)) }, "id = ?", args)
            wrote = true
        }
        if (wrote) changed()
        return tags
    }

    /**
     * Moves subscription [id] to [toIndex] in the order every list of feeds follows ([feeds], [all]):
     * 0 is the first. The others keep their order. An index past the end puts it last. Returns
     * whether the order changed: not for a removed feed ([remove]), or one already there.
     */
    fun move(id: Long, toIndex: Int): Boolean {
        val w = db.writableDatabase
        var moved = false
        w.transaction {
            val ids = w.rawQuery("SELECT id FROM feeds WHERE removed = 0 ORDER BY ${FeedDb.ORDER}", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0)) }.toMutableList()
            }
            val from = ids.indexOf(id)
            val to = toIndex.coerceIn(0, (ids.size - 1).coerceAtLeast(0))
            if (from < 0 || from == to) return@transaction
            ids.add(to, ids.removeAt(from))
            // Numbered again from 0, so the positions follow the order with no gaps or ties.
            val place = w.compileStatement("UPDATE feeds SET position = ? WHERE id = ?")
            ids.forEachIndexed { i, feed ->
                place.bindLong(1, i.toLong())
                place.bindLong(2, feed)
                place.executeUpdateDelete()
            }
            place.close()
            moved = true
        }
        if (moved) changed()
        return moved
    }

    /**
     * Returns items, newest first by their time ([ITEM_TIME]), across feeds. It can limit them to one
     * feed, to unread items, or both, and to the feeds that are on ([enabledOnly]). The items a feed
     * with history off only logged ([setHistory]) are never given.
     * - [savedOnly]: only the items saved for later, those of removed feeds ([remove]) too. Without
     *   it, a removed feed's items are left out.
     * - [keep]: with [unreadOnly] or [savedOnly], items that no longer match but are still given, so a
     *   list doesn't lose them under the thumb (the feed page keeps what changed on it until its
     *   filter changes).
     * - [words]: only the items whose title or summary has every one of them, in any order, ignoring
     *   case ([feedSearchWords]). The items [keep] holds must have them too.
     * - [tag]: only the items of the subscriptions that have it ([Feed.tags]), with [savedOnly] too.
     */
    fun items(
        feedId: Long? = null,
        unreadOnly: Boolean = false,
        limit: Int = 100,
        enabledOnly: Boolean = false,
        keep: Collection<Long> = emptyList(),
        savedOnly: Boolean = false,
        words: List<String> = emptyList(),
        tag: String? = null,
    ): List<FeedItem> {
        val (clause, args) = itemFilter(feedId, unreadOnly, enabledOnly, keep, savedOnly, words, tag)
        val out = ArrayList<FeedItem>()
        db.readableDatabase.rawQuery(
            "SELECT $ITEM_COLUMNS FROM items $clause ORDER BY $ITEM_TIME DESC, id DESC LIMIT ?",
            (args + limit.toString()).toTypedArray(),
        ).use { c -> while (c.moveToNext()) out += c.toItem() }
        return out
    }

    /** How many items [items] gives without its limit: the same filter. */
    fun countItems(
        feedId: Long? = null,
        unreadOnly: Boolean = false,
        enabledOnly: Boolean = false,
        keep: Collection<Long> = emptyList(),
        savedOnly: Boolean = false,
        words: List<String> = emptyList(),
        tag: String? = null,
    ): Int {
        val (clause, args) = itemFilter(feedId, unreadOnly, enabledOnly, keep, savedOnly, words, tag)
        return db.readableDatabase.number("SELECT COUNT(*) FROM items $clause", *args.toTypedArray()).toInt()
    }

    /** The WHERE clause of [items] and [countItems], and its arguments. */
    private fun itemFilter(
        feedId: Long?,
        unreadOnly: Boolean,
        enabledOnly: Boolean,
        keep: Collection<Long>,
        savedOnly: Boolean,
        words: List<String>,
        tag: String?,
    ): Pair<String, List<String>> {
        // Never the items a feed with history off only logged ([setHistory]).
        val where = arrayListOf("log_only = 0")
        val args = ArrayList<String>()
        if (feedId != null) {
            where += "feed_id = ?"; args += feedId.toString()
        }
        if (tag != null) {
            where += "feed_id IN ($TAGGED)"; args += tag
        }
        // Ids are numbers, written in the query: a long list would pass the limit on arguments.
        val kept = if (keep.isEmpty()) "" else " OR id IN (${keep.joinToString(",")})"
        if (unreadOnly) where += "(read = 0$kept)"
        if (savedOnly) where += "(saved = 1$kept)"
        if (enabledOnly) where += "feed_id IN (SELECT id FROM feeds WHERE enabled = 1 AND removed = 0)"
        else if (!savedOnly) where += "feed_id IN ($SUBSCRIBED)"
        for (w in words) {
            where += WORD_MATCH
            val pattern = likePattern(w)
            args += pattern
            args += pattern
        }
        val clause = "WHERE " + where.joinToString(" AND ")
        return clause to args
    }

    fun markRead(itemId: Long) {
        val n = db.writableDatabase.update(
            "items",
            ContentValues().apply { put("read", 1) },
            "id = ? AND read = 0",
            arrayOf(itemId.toString()),
        )
        if (n > 0) changed()
    }

    /** Marks one item unread again. Used for a second swipe in its feed's list, or a swipe on a read item. */
    fun markUnread(itemId: Long) {
        val n = db.writableDatabase.update(
            "items",
            ContentValues().apply { put("read", 0) },
            "id = ? AND read = 1",
            arrayOf(itemId.toString()),
        )
        if (n > 0) changed()
    }

    /** Marks exactly [itemIds] read, in one transaction. */
    fun markRead(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        val values = ContentValues().apply { put("read", 1) }
        val w = db.writableDatabase
        var n = 0
        w.transaction {
            for (id in itemIds.distinct()) n += w.update(
                "items",
                values,
                "id = ? AND read = 0",
                arrayOf(id.toString())
            )
        }
        if (n > 0) changed()
    }

    /**
     * Saves item [itemId] for later, or no longer ([saved] false). An item of a removed feed
     * ([remove]) that is no longer saved is deleted, as nothing else holds it, and the feed's row
     * with it once it holds no item.
     */
    fun setSaved(itemId: Long, saved: Boolean) {
        val w = db.writableDatabase
        val id = itemId.toString()
        var n = 0
        w.transaction {
            if (!saved) {
                n = w.delete("items", "id = ? AND saved = 1 AND feed_id NOT IN ($SUBSCRIBED)", arrayOf(id))
                if (n > 0) w.delete("feeds", "removed = 1 AND id NOT IN (SELECT feed_id FROM items)", null)
            }
            if (n == 0) n = w.update(
                "items",
                ContentValues().apply { put("saved", if (saved) 1 else 0) },
                "id = ? AND saved = ?",
                arrayOf(id, if (saved) "0" else "1"),
            )
        }
        if (n > 0) changed()
    }

    /** Counts unread items, of all feeds, of one feed or of those with [tag] (the same scope as [items] with unreadOnly). */
    fun unreadCount(feedId: Long?, tag: String? = null): Int = countItems(feedId, unreadOnly = true, tag = tag)

    /**
     * Marks the unread items of [feedId] read ([markFeedsRead]), and returns their ids, so
     * [markUnread] with them can undo it.
     */
    fun markFeedRead(feedId: Long): List<Long> = markFeedsRead(listOf(feedId))

    /**
     * Marks the unread items of every feed in [feedIds] read, in one transaction, and returns their
     * ids, so [markUnread] with them can undo it.
     */
    fun markFeedsRead(feedIds: Collection<Long>, savedOnly: Boolean = false): List<Long> {
        if (feedIds.isEmpty()) return emptyList()
        val w = db.writableDatabase
        val ids = ArrayList<Long>()
        val within = "feed_id IN (${feedIds.joinToString(",") { "?" }}) AND read = 0" + if (savedOnly) " AND saved = 1" else ""
        val args = feedIds.map { it.toString() }.toTypedArray()
        w.transaction {
            w.rawQuery("SELECT id FROM items WHERE $within", args).use { c ->
                while (c.moveToNext()) ids += c.getLong(0)
            }
            if (ids.isNotEmpty()) w.update("items", ContentValues().apply { put("read", 1) }, within, args)
        }
        if (ids.isNotEmpty()) changed()
        return ids
    }

    /** Marks exactly [itemIds] unread again, in one transaction: the Undo of [markFeedsRead]. */
    fun markUnread(itemIds: List<Long>) {
        if (itemIds.isEmpty()) return
        val values = ContentValues().apply { put("read", 0) }
        val w = db.writableDatabase
        var n = 0
        w.transaction {
            for (id in itemIds.distinct()) n += w.update(
                "items",
                values,
                "id = ? AND read = 1",
                arrayOf(id.toString())
            )
        }
        if (n > 0) changed()
    }

    /** Counts the stored items of [feedId], read or not. */
    fun itemCount(feedId: Long): Int = db.readableDatabase.number(
        "SELECT COUNT(*) FROM items WHERE feed_id = ?",
        feedId.toString()
    ).toInt()

    /**
     * True while no fetch of [feedId] has worked since it was subscribed to: what the next one brings is
     * the feed's backlog, not news.
     * - A failed fetch doesn't count, and one that found the feed empty does: its first post is news.
     * - A feed subscribed to again has the items saved from it before, and no others ([remove]).
     * - A feed whose address changed ([setUrl]) forgot its fetches, but not its items.
     */
    fun neverFetched(feedId: Long): Boolean = db.readableDatabase.number(
        "SELECT COUNT(*) FROM feeds WHERE id = ? AND (last_status IS NULL OR last_status LIKE 'error:%') " +
                "AND NOT EXISTS (SELECT 1 FROM items WHERE feed_id = feeds.id AND saved = 0)",
        feedId.toString()
    ) > 0

    // ---- used by FeedFetcher ----

    /**
     * Inserts parsed items, skips known guids, then prunes. It inserts the oldest first, so newer
     * items get higher ids. Returns the newly inserted items, newest first.
     *
     * A known item keeps what it has, and gets what it lacks: a picture, an author, a duration and
     * a time that an earlier fetch (or an older Kolahal) didn't store. Its comment count follows the feed.
     * A feed with history off ([setHistory]) stores its new items read and [FeedItem.logOnly]: they are
     * returned all the same, for the log.
     */
    internal fun insertItems(feedId: Long, items: List<NewItem>): List<FeedItem> {
        if (items.isEmpty()) return emptyList()
        val now = System.currentTimeMillis()
        val inserted = ArrayList<FeedItem>()
        var filled = 0
        val w = db.writableDatabase
        w.transaction {
            // A feed removed while it was fetched ([remove]) stores nothing, whether its row is still there or not.
            if (w.number("SELECT COUNT(*) FROM feeds WHERE id = ? AND removed = 0", feedId.toString()) == 0L) return@transaction
            // History off ([setHistory]): a new item is only logged, so it is stored read and log_only.
            val logOnly = w.number("SELECT COUNT(*) FROM feeds WHERE id = ? AND history = 0", feedId.toString()) > 0L
            val fill = w.compileStatement(FILL)
            for (item in items.asReversed()) {
                val rowId = w.insertWithOnConflict("items", null, ContentValues().apply {
                    put("feed_id", feedId)
                    put("guid", item.guid)
                    put("title", item.title)
                    put("link", item.link)
                    put("published_text", item.publishedText)
                    put("summary", item.summary)
                    put("fetched_at", now)
                    put("image", item.image)
                    put("author", item.author)
                    put("duration_s", item.durationS)
                    put("comments", item.comments)
                    put("published", item.published)
                    if (logOnly) {
                        put("read", 1)
                        put("log_only", 1)
                    }
                }, SQLiteDatabase.CONFLICT_IGNORE)
                if (rowId != -1L) {
                    inserted += FeedItem(
                        rowId,
                        feedId,
                        item.guid,
                        item.title,
                        item.link,
                        item.publishedText,
                        item.summary,
                        now,
                        logOnly,
                        image = item.image,
                        author = item.author,
                        durationS = item.durationS,
                        comments = item.comments,
                        published = item.published,
                        logOnly = logOnly,
                    )
                } else if (item.image != null || item.author != null || item.durationS != null ||
                    item.comments != null || item.published != null
                ) {
                    fill.clearBindings()
                    fill.bindText(1, item.image)
                    fill.bindText(2, item.author)
                    fill.bindNumber(3, item.durationS)
                    fill.bindNumber(4, item.published)
                    fill.bindNumber(5, item.comments?.toLong())
                    fill.bindLong(6, feedId)
                    fill.bindString(7, item.guid)
                    filled += fill.executeUpdateDelete()
                }
            }
            fill.close()
            if (inserted.isNotEmpty()) prune(w, feedId, items.map { it.guid })
        }
        if (inserted.isEmpty()) {
            // Only filled in: no item is new, but a list showing them reads them again.
            if (filled > 0) changed()
            return emptyList()
        }
        changed()
        // Only items that the prune kept count as new. A "N new" line must not count dropped items.
        val kept = w.rawQuery("SELECT id FROM items WHERE feed_id = ?", arrayOf(feedId.toString()))
            .use { c ->
                buildSet { while (c.moveToNext()) add(c.getLong(0)) }
            }
        return inserted.filter { it.id in kept }.asReversed()
    }

    internal data class NewItem(
        val guid: String,
        val title: String,
        val link: String?,
        val publishedText: String?,
        val summary: String?,
        val image: String? = null,
        val author: String? = null,
        val durationS: Long? = null,
        val comments: Int? = null,
        val published: Long? = null,
    )

    private fun SQLiteStatement.bindText(index: Int, value: String?) =
        if (value == null) bindNull(index) else bindString(index, value)

    private fun SQLiteStatement.bindNumber(index: Int, value: Long?) =
        if (value == null) bindNull(index) else bindLong(index, value)

    /**
     * Records a fetch attempt. Validators are replaced only when [etag] or [lastModified] is given,
     * and the icon only when [icon] is.
     */
    internal fun recordFetch(
        id: Long,
        status: String,
        etag: String? = null,
        lastModified: String? = null,
        title: String? = null,
        icon: String? = null,
    ) = updateFeed(id) {
        put("last_fetch", System.currentTimeMillis())
        put("last_status", status)
        etag?.let { put("etag", it) }
        lastModified?.let { put("last_modified", it) }
        title?.let { put("title", it) }
        icon?.let { put("icon", it) }
    }

    /**
     * Keeps [FeedDb.MAX_ITEMS_PER_FEED] items: unread before read, newer before older. Saved items
     * are never deleted, and don't count.
     * It never deletes an item that the feed still [listed] (at most
     * [com.mtwabpin.kolahal.script.RssParser.MAX_ITEMS]). If it did, the next fetch would find the
     * item missing and add it again as new, even though it was read.
     */
    private fun prune(w: SQLiteDatabase, feedId: Long, listed: List<String>) {
        w.execSQL(
            """
            DELETE FROM items WHERE feed_id = ? AND saved = 0 AND guid NOT IN (${listed.joinToString(",") { "?" }}) AND id NOT IN (
                SELECT id FROM items WHERE feed_id = ? AND saved = 0 ORDER BY read ASC, id DESC LIMIT ?
            )
            """.trimIndent(),
            (listOf<Any>(feedId) + listed + listOf(
                feedId,
                FeedDb.MAX_ITEMS_PER_FEED
            )).toTypedArray(),
        )
    }

    /** Changes subscription [id]; a removed feed ([remove]) is left as it is, a fetch's record too. */
    private fun updateFeed(id: Long, block: ContentValues.() -> Unit) {
        val n = db.writableDatabase.update(
            "feeds",
            ContentValues().apply(block),
            "id = ? AND removed = 0",
            arrayOf(id.toString())
        )
        if (n > 0) changed()
    }

    /** The subscriptions that match [where]: never a removed feed ([remove]). */
    private fun queryFeeds(where: String?, args: Array<String>?): List<Feed> {
        val out = ArrayList<Feed>()
        db.readableDatabase.query(
            "feeds",
            arrayOf(
                "id", "url", "title", "last_fetch",
                "etag", "last_modified", "notify", "interval_min", "enabled", "icon", "history", "tags",
            ),
            if (where == null) "removed = 0" else "($where) AND removed = 0", args, null, null, FeedDb.ORDER,
        ).use { c ->
            while (c.moveToNext()) {
                out += Feed(
                    id = c.getLong(0),
                    url = c.getString(1),
                    title = c.getString(2),
                    lastFetch = c.lastFetch(),
                    etag = c.getString(4),
                    lastModified = c.getString(5),
                    notify = c.getInt(6) != 0,
                    intervalMin = c.getInt(7),
                    enabled = c.getInt(8) != 0,
                    icon = c.getString(9),
                    history = c.getInt(10) != 0,
                    tags = TodoTags.read(c.getString(11)),
                )
            }
        }
        return out
    }

    private fun Cursor.toItem() = FeedItem(
        id = getLong(0),
        feedId = getLong(1),
        guid = getString(2),
        title = getString(3),
        link = getString(4),
        publishedText = getString(5),
        summary = getString(6),
        fetchedAt = getLong(7),
        read = getInt(8) != 0,
        image = getString(9),
        author = getString(10),
        durationS = if (isNull(11)) null else getLong(11),
        comments = if (isNull(12)) null else getInt(12),
        published = if (isNull(13)) null else getLong(13),
        saved = getInt(14) != 0,
    )

    private fun Cursor.lastFetch(): Long? = if (isNull(3)) null else getLong(3)

    private fun changed() = _version.update { it + 1 }

    companion object : Singleton<FeedRepository>(::FeedRepository) {
        /** The ids of the subscriptions: every feed but those removed with saved items ([remove]). */
        private const val SUBSCRIBED = "SELECT id FROM feeds WHERE removed = 0"

        /** The ids of the subscriptions that have one tag, the argument: a whole word of `tags`. */
        private const val TAGGED = "$SUBSCRIBED AND instr(' ' || tags || ' ', ' ' || ? || ' ') > 0"

        /** What a feed learnt from its fetches: cleared when its address changes, or it is removed or comes back. */
        private val FETCH_STATE = listOf("etag", "last_modified", "last_fetch", "last_status")

        /** One search word in an item's title or summary, as a [likePattern]. LIKE ignores case for A to Z only. */
        private const val WORD_MATCH = """(title LIKE ? ESCAPE '\' OR summary LIKE ? ESCAPE '\')"""

        private const val ITEM_COLUMNS =
            "id, feed_id, guid, title, link, published_text, summary, fetched_at, read, image, author, duration_s, comments, published, saved"

        /**
         * An item's time, for the order of [items]: when it was published, or else when Kolahal first
         * stored it (`fetched_at`, which later fetches never change).
         * - A date later than that first fetch (a feed's mistake, or a post dated ahead) counts as the
         *   first fetch, so the item can't stay at the top until its date comes.
         * - The items of one fetch that have no date share a time; the id then keeps the feed's order.
         */
        private const val ITEM_TIME = "COALESCE(MIN(published, fetched_at), fetched_at)"

        /**
         * What a fetch adds to an item already stored ([insertItems]): what it lacks, and the comment
         * count. A row that would not change is not written.
         */
        private val FILL = """
            UPDATE items SET image = COALESCE(image, ?1), author = COALESCE(author, ?2),
                duration_s = COALESCE(duration_s, ?3), published = COALESCE(published, ?4),
                comments = COALESCE(?5, comments)
            WHERE feed_id = ?6 AND guid = ?7 AND (
                (image IS NULL AND ?1 IS NOT NULL) OR (author IS NULL AND ?2 IS NOT NULL) OR
                (duration_s IS NULL AND ?3 IS NOT NULL) OR (published IS NULL AND ?4 IS NOT NULL) OR
                (?5 IS NOT NULL AND comments IS NOT ?5)
            )
        """.trimIndent()
    }
}
