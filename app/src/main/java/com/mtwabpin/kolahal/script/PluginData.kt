// LAST_UPDATED: [2026-12-20 Sun 10:19]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.takeWhole

/**
 * What a plugin keeps: its store ([com.mtwabpin.kolahal.data.Stores.SCRIPT_PREFIX], "script:<id>"),
 * as a plugin's sheet, its Stored data page and `plugin data` show it. That is every key it set with
 * `store.set`, and what Kolahal keeps there for it: the items `rss.fresh` has seen (`rss.seen:…`)
 * and the responses `http.cached` keeps (`http.cache:…`).
 *
 * Clearing it leaves everything else: its code, options, secrets, access, on or off, timers and
 * times, its widget's last card and its status line. A run makes those last two again.
 */
object PluginData {
    /** How much a plugin keeps: [keys], and [bytes] of keys and values as stored (UTF-8), as its limits count them. */
    data class Size(val keys: Int, val bytes: Long)

    /** The size of [data], counted as the store counts toward its limits ([KvStore.MAX_SCOPE]). */
    fun size(data: Map<String, String>): Size =
        Size(data.size, data.entries.sumOf { (k, v) -> (k.toByteArray().size + v.toByteArray().size).toLong() })

    /** "1 key", "12 keys". */
    fun keys(n: Int): String = if (n == 1) "1 key" else "$n keys"

    /** The sheet's summary: "12 keys · 3 kB", or "None" for an empty store. */
    fun summary(size: Size): String =
        if (size.keys == 0) NONE else "${keys(size.keys)} · ${bytes(size.bytes)}"

    /** [n] bytes as Android writes a size, in units of 1000: "980 B", "3 kB", "4.5 MB". */
    fun bytes(n: Long): String {
        var v = n.coerceAtLeast(0L).toDouble()
        var unit = 0
        while (v >= 999.5 && unit < UNITS.lastIndex) {
            v /= 1000
            unit++
        }
        val text = if (unit == 0 || v >= 9.95) Math.round(v).toString()
        else String.format(java.util.Locale.ROOT, "%.1f", v).removeSuffix(".0")
        return "$text ${UNITS[unit]}"
    }

    private val UNITS = listOf("B", "kB", "MB", "GB")

    /** What Clear data's dialog says: what goes, and what stays. */
    fun clearText(title: String, keys: Int): String =
        "Clears what $title keeps, ${keys(keys)}. Its code and settings stay."

    /**
     * [value] on one line for the log's table: each run of line breaks and tabs is one space, and a
     * value longer than [max] characters is cut, with "…".
     */
    fun oneLine(value: String, max: Int = LINE_MAX): String {
        val flat = value.replace(BREAKS, " ")
        return if (flat.length <= max) flat else flat.takeWhole(max - 1) + "…"
    }

    /** What `plugin data` was asked for, from the words after `data`. */
    sealed interface Ask {
        /** `plugin data <name>`: list what it keeps. */
        data class Show(val name: String) : Ask

        /** `plugin data <name> clear`. */
        data class Clear(val name: String) : Ask

        /** No name, or a word that isn't `clear`: the usage. */
        data object Usage : Ask
    }

    /** Reads `plugin data <name> [clear]` from [words], the words after `data`. The name may end in .lua or .js. */
    fun parse(words: List<String>): Ask {
        val name = words.firstOrNull()?.takeIf { it.isNotBlank() } ?: return Ask.Usage
        return when {
            words.size == 1 -> Ask.Show(name)
            words.size == 2 && words[1].lowercase() == "clear" -> Ask.Clear(name)
            else -> Ask.Usage
        }
    }

    private fun store(context: Context, script: Script) = KvStore(context, ScriptRepository.scopeOf(script.id))

    /** What [script] keeps, sorted by key. Off the main thread: it reads the database. */
    fun read(context: Context, script: Script): Map<String, String> = store(context, script).all()

    /** Clears what [script] keeps, and returns what it held, for [restore]. Off the main thread. */
    fun clear(context: Context, script: Script): Map<String, String> = store(context, script).takeAll()

    /** Puts back exactly [kept], what [clear] returned: keys set since go. Off the main thread. */
    fun restore(context: Context, script: Script, kept: Map<String, String>) = store(context, script).replaceAll(kept)

    /** The summary of a store that holds nothing. */
    const val NONE = "None"

    /** The most characters of a value on one line of the log's table. */
    const val LINE_MAX = 60

    private val BREAKS = Regex("[\\r\\n\\t]+")
}
