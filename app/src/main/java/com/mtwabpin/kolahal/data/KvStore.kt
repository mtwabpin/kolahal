// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.ContentValues
import android.content.Context
import androidx.core.database.sqlite.transaction
import com.mtwabpin.kolahal.data.KvStore.Companion.SIZE_FOR_MS
import com.mtwabpin.kolahal.feeds.FeedDb

/** A small string key/value store. Each script gets its own scope (used by `store` and `rss.fresh`). */
class KvStore(context: Context, private val scope: String) {
    private val db = Db.get(context)

    /** Whether scripts fill it: then the whole store has a limit, not only each value. */
    private val counted = scope.startsWith(Stores.SCRIPT_PREFIX) || scope == Stores.PROMPT

    fun all(): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        db.readableDatabase.rawQuery(
            "SELECT k, v FROM kv WHERE scope = ? ORDER BY k",
            arrayOf(scope)
        ).use { c ->
            while (c.moveToNext()) c.getString(1)?.let { out[c.getString(0)] = it }
        }
        return out
    }

    fun get(key: String): String? = try {
        db.readableDatabase.rawQuery(
            "SELECT v FROM kv WHERE scope = ? AND k = ?", arrayOf(scope, key),
        ).use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (_: android.database.sqlite.SQLiteBlobTooBigException) {
        // Written before values were capped, and too big to read back. Drop it so the key works again.
        set(key, null)
        null
    }

    fun set(key: String, value: String?) {
        // Count bytes as stored: a million CJK characters take 3 MB, more than a cursor can read back.
        val bytes = value?.let(::storedSize) ?: 0
        require(bytes <= MAX_VALUE) { "value too large (over ${MAX_VALUE / 1024} KB)" }
        require(key.length <= MAX_KEY) { "key too long (over $MAX_KEY characters)" }
        // A script's whole store is limited too, keys included, so a loop of store.set can't fill the phone. The prompt's too.
        if (counted) return synchronized(sizes) {
            setCounted(
                key,
                value,
                bytes
            )
        }
        write(key, value)
    }

    /**
     * [set] in a script's store, within its limits. The store's size is counted once, then kept up to
     * date by each write here: a loop of store.set doesn't read the whole store (up to 16 MB) on each
     * call. The count is read again after [SIZE_FOR_MS], as the other process may have changed the store
     * (a backup restored, the script deleted, a web card's page saved something).
     */
    private fun setCounted(key: String, value: String?, bytes: Int) {
        val now = android.os.SystemClock.elapsedRealtime()
        val size = sizes[scope]?.takeIf { now - it.at < SIZE_FOR_MS } ?: countSize().also {
            sizes[scope] = it
        }
        val keyBytes = storedSize(key)
        val old = db.readableDatabase.rawQuery(
            "SELECT length(CAST(v AS BLOB)) + length(CAST(k AS BLOB)) FROM kv WHERE scope = ? AND k = ?",
            arrayOf(scope, key),
        ).use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        // The store without this key.
        val keys = size.keys - (if (old != null) 1 else 0)
        val total = size.bytes - (old ?: 0L)
        if (value != null) full(keys, total, old, (bytes + keyBytes).toLong())?.let { throw Full(it) }
        write(key, value)
        sizes[scope] = if (value == null) Size(keys, total, size.at) else Size(
            keys + 1,
            total + bytes + keyBytes,
            size.at
        )
    }

    /**
     * How many keys the store holds, and their bytes with their values as stored (UTF-8), as its limits
     * count them. Counted in the database, without reading the values.
     */
    fun size(): Pair<Int, Long> = countSize().let { it.keys to it.bytes }

    private fun countSize(): Size = db.readableDatabase.rawQuery(
        "SELECT COUNT(*), COALESCE(SUM(length(CAST(v AS BLOB)) + length(CAST(k AS BLOB))), 0) FROM kv WHERE scope = ?",
        arrayOf(scope),
    ).use { c ->
        c.moveToFirst()
        Size(c.getInt(0), c.getLong(1), android.os.SystemClock.elapsedRealtime())
    }

    private fun write(key: String, value: String?) {
        if (value == null) {
            db.writableDatabase.delete("kv", "scope = ? AND k = ?", arrayOf(scope, key))
        } else {
            db.writableDatabase.insertWithOnConflict("kv", null, ContentValues().apply {
                put("scope", scope)
                put("k", key)
                put("v", readable(value))
            }, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    /**
     * Sets several keys together: all of them, or none. A null value removes its key. Not for a
     * script's store, whose size [set] counts write by write.
     */
    fun setAll(values: Map<String, String?>) {
        require(!counted) { "a script's store is set one key at a time" }
        if (values.isEmpty()) return
        for ((key, value) in values) {
            require(
                (value?.let(::storedSize) ?: 0) <= MAX_VALUE
            ) { "value too large (over ${MAX_VALUE / 1024} KB)" }
            require(key.length <= MAX_KEY) { "key too long (over $MAX_KEY characters)" }
        }
        db.writableDatabase.transaction { values.forEach { (key, value) -> write(key, value) } }
    }

    /** Deletes every key that starts with [prefix], except [except]. */
    fun deleteStartingWith(prefix: String, except: String? = null) = synchronized(sizes) {
        // Under the lock [setCounted] holds, so a write that read the size before can't put it back after.
        sizes.remove(scope)
        db.writableDatabase.delete(
            "kv",
            "scope = ? AND substr(k, 1, ${prefix.length}) = ? AND k != ?",
            arrayOf(scope, prefix, except.orEmpty()),
        )
        Unit
    }

    /**
     * Empties the scope and returns what it held, read and deleted in one transaction, so a write in
     * between is either in what comes back or not lost to it. [replaceAll] puts it back.
     */
    fun takeAll(): Map<String, String> = synchronized(sizes) {
        // Under the lock [setCounted] holds: a write that read the size before can't count on it after.
        sizes.remove(scope)
        db.writableDatabase.transaction {
            all().also { delete("kv", "scope = ?", arrayOf(scope)) }
        }
    }

    /**
     * Makes the scope hold exactly [values]: what [takeAll] gave back, for an Undo, or a backup's. Keys written since
     * go, and every key of [values] has its value again. Unlike [setAll], it works in a script's
     * store too: it puts back what the store held, so it is within the store's limits. For a backup's, [fitting] sees to that.
     */
    fun replaceAll(values: Map<String, String>) = synchronized(sizes) {
        sizes.remove(scope)
        db.writableDatabase.transaction {
            delete("kv", "scope = ?", arrayOf(scope))
            values.forEach { (key, value) -> write(key, value) }
        }
    }

    /** A script store's number of keys and bytes, as counted at [at] and kept up to date since. */
    private class Size(val keys: Int, val bytes: Long, val at: Long)

    /** A script's store has no room for what was to be set. */
    class Full(message: String) : IllegalArgumentException(message)

    companion object {
        /** Script stores' sizes in this process, by scope ([setCounted]). */
        private val sizes = java.util.concurrent.ConcurrentHashMap<String, Size>()

        /** How long a counted size is trusted before the store is counted again. */
        private const val SIZE_FOR_MS = 10_000L

        /**
         * Whether an answer kept at [at] is younger than [maxAgeMs] at [now], and so used again. Both are on the
         * phone's clock. One from the future is not: the clock was ahead when it was kept, and has been set
         * back since. It would count as new until that time came.
         */
        fun isFresh(at: Long, now: Long, maxAgeMs: Long): Boolean = now - at in 0 until maxAgeMs

        /** The largest value a key may hold (bytes, as stored). It keeps every row readable through a cursor. */
        const val MAX_VALUE = 1024 * 1024

        /** The most one row may hold in all its columns (bytes), a little under the 2 MB window a query reads through. */
        const val MAX_ROW = 1_900_000

        /** The longest key (characters). Keys also count toward a script's store. */
        const val MAX_KEY = 512

        /**
         * How many bytes [text] takes in the database. That is its UTF-8, but for the halves of a pair (surrogates) that stand
         * alone: SQLite stores three bytes for each, where a file gets a question mark ([utf8Size]). One with U+FFFE at the start is
         * stored as other letters ([readable]), of three bytes each at most.
         */
        internal fun storedSize(text: String): Int {
            if (text.startsWith('\uFFFE')) return (3L * text.length).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            var lone = 0
            var i = 0
            while (i < text.length) {
                if (text[i].isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) i++
                else if (text[i].isSurrogate()) lone++
                i++
            }
            return (utf8Size(text) + 2L * lone).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        }

        /**
         * [text] as it can be stored and read back. SQLite takes U+FFFE at the start for the mark of the other byte order: it
         * would store other letters, up to three times as large. It is no letter, so U+FFFD, the sign for one that can't be shown, stands for it.
         */
        internal fun readable(text: String): String = if (text.startsWith('\uFFFE')) "\uFFFD" + text.substring(1) else text

        /** The number of keys, and of bytes (keys and values), that one script's store may hold. */
        const val MAX_KEYS = 1000
        const val MAX_SCOPE = 16L * 1024 * 1024

        /**
         * Why a script's store has no room for a key that takes [more] bytes with its value, or null when it has. [keys] and
         * [bytes] are what the other keys take, and [old] what this one takes now, null for a new key.
         *
         * A key that is there can always change without taking more, and never counts as one too many: the prompt's store had
         * no limit until 1.17.1 and may be past it, and what an alias counts there must go on counting.
         */
        internal fun full(keys: Int, bytes: Long, old: Long?, more: Long): String? = when {
            old == null && keys >= MAX_KEYS -> "store full (over $MAX_KEYS keys)"
            bytes + more > MAX_SCOPE && more > (old ?: 0L) -> "store full (over ${MAX_SCOPE / (1024 * 1024)} MB)"
            else -> null
        }

        /** Those of [values] that one script's store takes, in their order, by the limits that [set] keeps. */
        internal fun fitting(values: Map<String, String>): Map<String, String> {
            val out = LinkedHashMap<String, String>()
            var bytes = 0L
            for ((key, value) in values) {
                val size = storedSize(value)
                val more = size.toLong() + storedSize(key)
                if (size > MAX_VALUE || key.length > MAX_KEY || out.size >= MAX_KEYS || bytes + more > MAX_SCOPE) continue
                out[key] = value
                bytes += more
            }
            return out
        }

        /**
         * Trims or drops rows too big to read back (the 2 MB cursor window), left over from before
         * values were capped. Otherwise one such row breaks the log, a script key, or backup export.
         * A plugin's code that can't be read back goes whole: with it, no plugin could be listed, and none deleted.
         */
        fun repairOversized(context: Context) {
            sizes.clear()
            val w = Db.get(context).writableDatabase
            w.execSQL("DELETE FROM kv WHERE length(CAST(v AS BLOB)) > ?", arrayOf<Any>(MAX_VALUE))
            w.execSQL(
                "DELETE FROM kv WHERE scope LIKE ? AND length(k) > ?",
                arrayOf<Any>(Stores.SCRIPT_PREFIX + "%", MAX_KEY)
            )
            w.execSQL(
                "UPDATE scripts SET last_status = substr(last_status, 1, ?) WHERE length(last_status) > ?",
                arrayOf<Any>(ScriptRepository.STATUS_MAX, ScriptRepository.STATUS_MAX),
            )
            val lost = w.rawQuery("SELECT name FROM scripts WHERE length(CAST(code AS BLOB)) > $MAX_ROW ORDER BY name", null)
                .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
            if (lost.isNotEmpty()) {
                w.execSQL("DELETE FROM scripts WHERE length(CAST(code AS BLOB)) > $MAX_ROW")
                // Home reads the plugins again with the line.
                LogRepository.get(context).add(LogKind.ERROR, "Removed ${lost.joinToString()}\nToo large to be read, and no plugin was listed with it")
            }
            w.execSQL(
                "UPDATE logs SET text = substr(text, 1, ?) WHERE length(text) > ?",
                arrayOf<Any>(LogRepository.MAX_FIELD, LogRepository.MAX_FIELD)
            )
            w.execSQL(
                "UPDATE logs SET ctx = NULL WHERE length(ctx) > ?",
                arrayOf<Any>(LogRepository.MAX_FIELD)
            )
            FeedDb.repairOversized(FeedDb.get(context).writableDatabase)
        }
    }
}
