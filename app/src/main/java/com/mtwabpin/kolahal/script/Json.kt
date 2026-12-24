// LAST_UPDATED: [2026-12-25 Fri 01:34]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

/** Converts between JSON text and plain Kotlin values (Map / List / String / Number / Boolean / null). */
object Json {
    fun parse(text: String): Any? = fromOrg(JSONTokener(text).nextValue())

    /**
     * [parse] for scripts (`json.decode`). It accepts only JSON.
     * Android's reader also accepts a bare word or trailing text. That would turn an HTML error page
     * into a string instead of an error.
     */
    fun decode(text: String): Any? {
        val tokener = JSONTokener(text)
        val value = tokener.nextValue()
        // The message says what kind of text it got, but does not quote it. The text may hold something a site sent back, even a key.
        if (value is String && !text.trimStart().startsWith('"')) {
            throw org.json.JSONException(
                if (text.trimStart()
                        .startsWith('<')
                ) "Not JSON: an HTML or XML page" else "Not JSON: ${text.trim().length} characters of text"
            )
        }
        if (tokener.nextClean() != 0.toChar()) throw org.json.JSONException("Unexpected text after the JSON value")
        return fromOrg(value)
    }

    fun stringify(value: Any?): String = when (val v = toOrg(value)) {
        is JSONObject, is JSONArray -> v.toString()
        is String -> JSONObject.quote(v)
        null, JSONObject.NULL -> "null"
        else -> v.toString()
    }

    private fun fromOrg(v: Any?): Any? = when (v) {
        is JSONObject -> v.keys().asSequence().associateWith { fromOrg(v.opt(it)) }
        is JSONArray -> (0 until v.length()).map { fromOrg(v.opt(it)) }
        JSONObject.NULL -> null
        else -> v
    }

    private fun toOrg(v: Any?): Any? = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> JSONObject().also { o ->
            v.forEach { (k, value) ->
                o.put(
                    k.toString(),
                    toOrg(value)
                )
            }
        }

        is Collection<*> -> JSONArray().also { a -> v.forEach { a.put(toOrg(it)) } }
        is Array<*> -> JSONArray().also { a -> v.forEach { a.put(toOrg(it)) } }
        // NaN and infinity are not valid JSON. They become null, as JSON.stringify writes them.
        is Double -> if (v.isNaN() || v.isInfinite()) JSONObject.NULL else whole(v) ?: v
        is Float -> toOrg(v.toDouble())
        is Number, is Boolean, is String -> v
        else -> v.toString()
    }

    /**
     * [v] as a whole number, or null when it has a fraction or is too big to be exact. What a script
     * works out is often a double: Lua's `6 / 2` arrives as `3.0`.
     */
    private fun whole(v: Double): Long? =
        if (v % 1.0 == 0.0 && v in -9.0e15..9.0e15) v.toLong() else null

    /** A number as a script shows it: a whole one without its ".0". */
    fun numberText(v: Double): String = whole(v)?.toString() ?: v.toString()

    /**
     * [v] as a list, or null when it isn't one. An empty Lua table counts as an empty list: it
     * arrives as an empty map, because it has no keys to tell.
     */
    fun listOrNull(v: Any?): List<*>? = when (v) {
        is List<*> -> v
        is Map<*, *> -> if (v.isEmpty()) emptyList<Any?>() else null
        else -> null
    }

    /**
     * [v] as one row of cells, its first [most], or null when it isn't one. As [listOrNull], but a row
     * may have gaps: Lua's `{ "a", nil, "c" }` arrives as a map with the keys 1 and 3, as the nil is
     * not in the table at all. JavaScript's null is in its list. Each gap is a null here.
     */
    fun rowOrNull(v: Any?, most: Int): List<*>? {
        listOrNull(v)?.let { return it.take(most) }
        val map = v as? Map<*, *> ?: return null
        var last = 0L
        for (key in map.keys) {
            val at = key.toString().toLongOrNull() ?: return null
            if (at < 1) return null
            last = maxOf(last, at)
        }
        return (1..minOf(last, most.toLong()).toInt()).map { map[it.toString()] }
    }

    /**
     * Lua tables arrive as maps with numeric keys. This turns sequence-like ones (keys 1..n) into lists.
     */
    fun normalizeLua(v: Any?): Any? = when (v) {
        is Map<*, *> -> {
            val n = v.size
            val isSequence = n > 0 && v.keys.all { k ->
                k is Number && k.toDouble() % 1.0 == 0.0 && k.toLong() in 1..n.toLong()
            }
            if (isSequence) {
                val byIndex = HashMap<Int, Any?>(n * 2)
                v.forEach { (k, value) -> byIndex[(k as Number).toInt()] = value }
                (1..n).map { i -> normalizeLua(byIndex[i]) }
            } else {
                v.entries.associate { (k, value) ->
                    val key =
                        if (k is Double && k % 1.0 == 0.0) k.toLong().toString() else k.toString()
                    key to normalizeLua(value)
                }
            }
        }

        is Double -> whole(v) ?: v
        else -> v
    }

    /** Flattens any context object into string values for [com.mtwabpin.kolahal.data.LogContext]. */
    fun toStringMap(v: Any?): Map<String, String> = when (v) {
        is Map<*, *> -> v.entries.mapNotNull { (k, value) ->
            if (k == null || value == null) null
            else k.toString() to when (value) {
                is String -> value
                is Map<*, *>, is Collection<*> -> stringify(value)
                is Double -> if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
                else -> value.toString()
            }
        }.toMap()

        else -> emptyMap()
    }
}
