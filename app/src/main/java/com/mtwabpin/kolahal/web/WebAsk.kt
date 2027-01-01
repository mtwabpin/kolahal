// REVIEWED: no
package com.mtwabpin.kolahal.web

import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.RunDb

/**
 * What a page asks of home: of its plugin's data, or to speak. Each gets one [WebAnswer]: from home ([WebData]), or for a query
 * from the page's own process ([WebQueries]). Pure, with [WebLimits], so JVM tests cover it.
 */
internal sealed interface WebAsk {
    /** `kolahal.get(key)`. */
    data class Get(val key: String) : WebAsk

    /** `kolahal.set(key, value)`. Null takes the key away. */
    data class Save(val key: String, val value: String?) : WebAsk

    /** `kolahal.query(sql, values)`. [RunDb.values] checks what the values are. */
    data class Query(val sql: String, val values: List<Any?>) : WebAsk

    /** `kolahal.speak(text, language)`. Null: in the language of the user's own voice. */
    data class Speak(val text: String, val language: String?) : WebAsk

    companion object {
        /** The longest one read: the largest value and key of a store, each character as an escape of six, and the words around them. */
        const val MAX_LENGTH = (KvStore.MAX_VALUE + KvStore.MAX_KEY) * 6 + 100

        /** [said] as one of these: its name, then what it takes. Null for anything else. */
        fun read(said: List<Any?>): WebAsk? {
            val first = said.getOrNull(1) as? String ?: return null
            val second = said.getOrNull(2)
            return when (said[0]) {
                "get" -> if (said.size == 2) Get(first) else null
                "set" -> if (said.size == 3 && (second == null || second is String)) Save(first, second as String?) else null
                "speak" -> if (said.size == 3 && (second == null || second is String)) Speak(first, second as String?) else null
                "query" -> if (said.size == 3 && second is List<*>) Query(first, second) else null
                else -> null
            }
        }
    }
}

/** What a page gets for a [WebAsk]: with [ok] the value, else why not, in words for its author. [json] is JSON either way. */
internal data class WebAnswer(val ok: Boolean, val json: String) {
    companion object {
        /** The most characters that the names of the columns take in the rows of one answer, where each row repeats them. */
        private const val MAX_NAMES = 2_000_000

        fun given(text: String?) = WebAnswer(true, Json.stringify(text))

        /** Whether a text was spoken to its end. */
        fun spoken(whole: Boolean) = WebAnswer(true, "$whole")

        fun refused(why: String) = WebAnswer(false, Json.stringify(why))

        /** [rows] as objects. Their values are within the limits of [RunDb] already. */
        fun rows(rows: List<Map<String, Any?>>): WebAnswer {
            val names = rows.firstOrNull()?.keys.orEmpty().sumOf { it.length.toLong() }
            if (names * rows.size > MAX_NAMES) throw IllegalStateException("The names of the columns take over 2 MB\nAdd LIMIT, or give them shorter names with AS")
            RunDb.exact(rows)
            return WebAnswer(true, Json.stringify(rows))
        }
    }
}

/**
 * How much the page of one card may ask for. It needs no touch for it, so without these a page could keep the phone busy, or
 * write to its storage without end. Each gives null, or why not, in words for the page's author. The times are in
 * milliseconds of one clock. [ask] and [save] may be called on two threads, as they share nothing.
 */
internal class WebLimits {
    private val calls = Window(SECOND_MS)
    private val sizes = Window(MINUTE_MS)
    private val saves = Window(MINUTE_MS)

    /** Any ask, of [size] bytes as it came. */
    fun ask(now: Long, size: Int): String? = when {
        calls.add(now, 1) > MAX_SECOND -> "Over $MAX_SECOND calls in a second\nkolahal.query can read many rows in one"
        sizes.add(now, size.toLong()) > MAX_BYTES -> "Over ${MAX_BYTES / (1024 * 1024)} MB in a minute\nSave less often, or less at once"
        else -> null
    }

    /** One that saves. */
    fun save(now: Long): String? =
        if (saves.add(now, 1) > MAX_SAVES) "Over $MAX_SAVES saves in a minute\nSave less often, or several things in one value" else null

    /** What was added up since the first of the last [ms]. */
    private class Window(private val ms: Long) {
        private var start: Long? = null
        private var sum = 0L

        fun add(now: Long, more: Long): Long {
            if (start.let { it == null || now - it >= ms }) {
                start = now
                sum = 0
            }
            sum += more
            return sum
        }
    }

    companion object {
        private const val SECOND_MS = 1_000L
        private const val MINUTE_MS = 60_000L

        /** How many may wait for their answer at once. */
        const val MAX_WAITING = 100
        const val MAX_SECOND = 100
        const val MAX_SAVES = 120
        const val MAX_BYTES = 8L * 1024 * 1024
    }
}
