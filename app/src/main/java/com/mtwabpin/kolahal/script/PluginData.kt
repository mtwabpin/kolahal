// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeWhole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * What a plugin keeps: its store ([com.mtwabpin.kolahal.data.Stores.SCRIPT_PREFIX], "script:<id>"),
 * as a plugin's sheet, its Stored data page and `plugin data` show it. That is every key it set with
 * `store.set`, and what Kolahal keeps there for it: the items `rss.fresh` has seen (`rss.seen:…`)
 * and the responses `http.cached` keeps (`http.cache:…`). With it goes its database, the tables it made with
 * `db.exec` ([PluginDb]), as one item with a size, and its data files with the database its setup made of them
 * ([PluginDataFiles]), as another: without them it has to be set up again.
 *
 * Clearing it leaves everything else: its code, options, secrets, access, on or off, timers and
 * times, its widget's last card and its status line. A run makes those last two again.
 */
object PluginData {
    /**
     * How much a plugin keeps: [keys], and [bytes] of keys and values as stored (UTF-8), as its limits count them.
     * [database]: what its database takes on the phone, 0 without one. [files]: the same for the data files it downloaded, and
     * [made] for the database that its setup made of them.
     */
    data class Size(val keys: Int, val bytes: Long, val database: Long = 0, val files: Long = 0, val made: Long = 0) {
        val isNone get() = keys == 0 && database == 0L && data == 0L

        /** What its setup needs and made. */
        val data: Long get() = files + made

        /** All of it, in bytes. */
        val all: Long get() = bytes + database + data
    }

    /** The size of [data], counted as the store counts toward its limits ([KvStore.MAX_SCOPE]). */
    fun size(data: Map<String, String>): Size =
        Size(data.size, data.entries.sumOf { (k, v) -> (k.toByteArray().size + v.toByteArray().size).toLong() })

    /** "1 key", "12 keys". */
    fun keys(n: Int): String = if (n == 1) "1 key" else "$n keys"

    /** What `plugin data` says: "12 keys · 3 kB", "12 keys · 3 kB · database 1.2 MB", "Database 1.2 MB", or "None". */
    fun summary(size: Size): String {
        val store = if (size.keys == 0) null else "${keys(size.keys)} · ${bytes(size.bytes)}"
        val database = if (size.database == 0L) null else "database ${bytes(size.database)}"
        val files = if (size.data == 0L) null else "data files ${bytes(size.data)}"
        return listOfNotNull(store, database, files).joinToString(" · ").replaceFirstChar { it.uppercase() }.ifEmpty { NONE }
    }

    /** What is cleared or put back: "12 keys", "12 keys and its database", "12 keys, its database and its data files". */
    fun what(keys: Int, database: Boolean, files: Boolean = false): String {
        val parts = listOfNotNull(
            keys(keys).takeIf { keys > 0 || !database && !files }, "its database".takeIf { database }, "its data files".takeIf { files },
        )
        return (listOf(parts.dropLast(1).joinToString(", ")).filter { it.isNotEmpty() } + parts.last()).joinToString(" and ")
    }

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
    fun clearText(title: String, keys: Int, database: Boolean = false, files: Boolean = false): String =
        "Clears what $title keeps, ${what(keys, database, files)}. Its code and settings stay." +
            if (files) " It has to be set up again." else ""

    /**
     * [value] on one line for the log's table: each run of line breaks and tabs is one space, and a
     * value longer than [max] characters is cut, with "…". A plugin wrote it, so the log's style marks
     * are taken out ([StyledText.strip]): a value can't make a link or a tag in Kolahal's table.
     */
    fun oneLine(value: String, max: Int = LINE_MAX): String {
        val flat = StyledText.strip(value).replace(BREAKS, " ")
        return if (flat.length <= max) flat else flat.takeWhole(max - 1) + "…"
    }

    /**
     * [value] as indented JSON, two spaces a level, when it is a JSON object or array (`{"a":1}`);
     * null when it isn't. Keys keep their order, numbers stay as written, and strings are escaped only
     * where JSON needs it, so a URL keeps its plain `/`.
     */
    fun beautified(value: String): String? = JsonIndenter(value).container()

    /**
     * For a value stored twice-encoded, a JSON string that holds JSON (`"{\"a\":1}"`): the JSON in it,
     * indented as [beautified] does. Null when [value] isn't a JSON string, or its text isn't a JSON
     * object or array.
     */
    fun parsedAndBeautified(value: String): String? = JsonIndenter(value).string()?.let { beautified(it) }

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

    /**
     * How much [script] keeps, as [size] counts it, counted by the database ([KvStore.size]) without
     * reading what it keeps, and the size of its own database. Off the main thread.
     */
    fun size(context: Context, script: Script): Size =
        store(context, script).size().let { (keys, bytes) -> 
            val data = PluginDataFiles.bytes(context, script.id)
            Size(keys, bytes, PluginDb.bytes(context, script.id), data.files, data.made)
        }

    /** What [script] keeps, sorted by key. Off the main thread: it reads the database. */
    fun read(context: Context, script: Script): Map<String, String> = store(context, script).all()

    /** What [clear] took away: the keys and their values, and the database and the data files, moved aside. */
    class Kept internal constructor(
        internal val store: Map<String, String>,
        internal val database: PluginDb.Aside?,
        internal val files: PluginDataFiles.Aside? = null,
    ) {
        val isEmpty get() = store.isEmpty() && database == null && files == null

        /** As [PluginData.what]. */
        val what: String get() = what(store.size, database != null, files != null && files.bytes > 0)
    }

    /**
     * Clears what [script] keeps, and returns what it held, for [restore]. Off the main thread. Throws, with nothing
     * cleared, when a run of the plugin keeps the database for longer than this waits. [deleted]: the plugin goes with it.
     */
    fun clear(context: Context, script: Script, deleted: Boolean = false): Kept {
        // A setup first: it may have the database open for minutes.
        if (PluginSetup.needed(script.parsed)) runCatching { PluginSetups.cancel(context, script.id).result.get() }
        // Then the database: it is the one that can be in use.
        val database = try {
            PluginDb.clear(context, script.id)
        } catch (e: java.io.IOException) {
            if (!deleted) PluginSetups.sync(context, script)
            throw e
        }
        val files = PluginDataFiles.clear(context, script.id, keepWanted = !deleted)
        // Before the store is emptied too: what a page saves from here on is refused, and doesn't come after it.
        if (!deleted) changed(script)
        return Kept(store(context, script).takeAll(), database, files).also { if (!deleted) changed(script) }
    }

    /** Puts back exactly [kept], what [clear] returned: what the plugin kept since goes. Off the main thread. Throws as [clear] does. */
    fun restore(context: Context, script: Script, kept: Kept) {
        if (kept.database == null) PluginDb.delete(context, script.id)
        else if (!PluginDb.restore(context, script.id, kept.database)) throw java.io.IOException("The database of ${script.name} is no longer kept")
        if (kept.files != null) {
            PluginSetups.cancel(context, script.id)
            if (!PluginDataFiles.restore(context, script.id, kept.files)) throw java.io.IOException("The data files of ${script.name} are no longer kept")
        }
        store(context, script).replaceAll(kept.store)
        changed(script)
    }

    private val _replaced = MutableStateFlow(emptyMap<String, Int>())

    /**
     * How often what each plugin keeps was cleared or put back in this process, by its name: a web card's page made before
     * shows what is gone, and would save it again. All of it happens in the main process, where the cards are. With a plugin
     * that is deleted nothing is counted: a page still open then keeps what it shows ([PluginPack.versions]).
     */
    val replaced: StateFlow<Map<String, Int>> = _replaced.asStateFlow()

    fun replaced(plugin: String): Int = _replaced.value[plugin] ?: 0

    /** What [script] keeps isn't what it was: cleared, put back or restored. */
    fun changed(script: Script) = _replaced.update { it + (script.name to (it[script.name] ?: 0) + 1) }

    /** The summary of a store that holds nothing. */
    const val NONE = "None"

    /** The most characters of a value on one line of the log's table. */
    const val LINE_MAX = 60

    private val BREAKS = Regex("[\\r\\n\\t]+")
}

/**
 * Reads strict JSON from [text] and writes it out indented, for [PluginData.beautified]. It reads by
 * itself, not with [Json]: org.json on the JVM doesn't keep the order of an object's keys, and
 * Android's accepts more than JSON (comments, single quotes, bare words).
 */
private class JsonIndenter(private val text: String) {
    private var i = 0
    private val out = StringBuilder()

    /** The whole text as indented JSON, when it is one object or array with nothing after it. */
    fun container(): String? = try {
        space()
        val first = text.getOrNull(i)
        if (first == '{' || first == '[') {
            value(0)
            space()
            if (i == text.length) out.toString() else null
        } else null
    } catch (_: NotJson) {
        null
    }

    /** The whole text as one JSON string, its escapes decoded; null when it is anything else. */
    fun string(): String? = try {
        space()
        val s = quoted()
        space()
        if (i == text.length) s else null
    } catch (_: NotJson) {
        null
    }

    private fun value(depth: Int) {
        if (depth > MAX_DEPTH) throw NotJson
        space()
        when (text.getOrNull(i)) {
            '{' -> items(depth, '}') {
                space()
                write(quoted())
                space()
                if (text.getOrNull(i) != ':') throw NotJson
                i++
                out.append(": ")
                value(depth + 1)
            }

            '[' -> items(depth, ']') { value(depth + 1) }
            '"' -> write(quoted())
            't' -> word("true")
            'f' -> word("false")
            'n' -> word("null")
            else -> number()
        }
    }

    /** An object's members or an array's items, one to a line, a level in; an empty one is `{}` or `[]`. */
    private fun items(depth: Int, close: Char, item: () -> Unit) {
        out.append(text[i++])
        space()
        if (text.getOrNull(i) == close) {
            i++
            out.append(close)
            return
        }
        while (true) {
            line(depth + 1)
            item()
            space()
            when (text.getOrNull(i)) {
                ',' -> {
                    i++
                    out.append(',')
                }

                close -> {
                    i++
                    line(depth)
                    out.append(close)
                    return
                }

                else -> throw NotJson
            }
        }
    }

    private fun line(depth: Int) {
        out.append('\n')
        repeat(depth) { out.append("  ") }
    }

    /** JSON's whitespace: space, tab, line feed and carriage return. */
    private fun space() {
        while (i < text.length && text[i].let { it == ' ' || it == '\t' || it == '\n' || it == '\r' }) i++
    }

    private fun word(w: String) {
        if (!text.startsWith(w, i)) throw NotJson
        i += w.length
        out.append(w)
    }

    /** A number, written as it is: `-0.5e3` stays `-0.5e3`, and a long one keeps every digit. */
    private fun number() {
        val start = i
        if (text.getOrNull(i) == '-') i++
        val lead = text.getOrNull(i) ?: throw NotJson
        when (lead) {
            '0' -> i++
            in '1'..'9' -> digits()
            else -> throw NotJson
        }
        if (text.getOrNull(i) == '.') {
            i++
            digits()
        }
        if (text.getOrNull(i) == 'e' || text.getOrNull(i) == 'E') {
            i++
            if (text.getOrNull(i) == '+' || text.getOrNull(i) == '-') i++
            digits()
        }
        out.append(text, start, i)
    }

    /** One digit or more. */
    private fun digits() {
        val start = i
        while (i < text.length && text[i] in '0'..'9') i++
        if (i == start) throw NotJson
    }

    /** The JSON string at [i], its escapes decoded. */
    private fun quoted(): String {
        if (text.getOrNull(i) != '"') throw NotJson
        i++
        val s = StringBuilder()
        while (true) {
            if (i >= text.length) throw NotJson
            val c = text[i++]
            when {
                c == '"' -> return s.toString()
                c < ' ' -> throw NotJson
                c != '\\' -> s.append(c)
                else -> when (text.getOrNull(i++)) {
                    '"' -> s.append('"')
                    '\\' -> s.append('\\')
                    '/' -> s.append('/')
                    'b' -> s.append('\b')
                    'f' -> s.append('\u000c')
                    'n' -> s.append('\n')
                    'r' -> s.append('\r')
                    't' -> s.append('\t')
                    'u' -> {
                        if (i + 4 > text.length) throw NotJson
                        val hex = text.substring(i, i + 4)
                        if (!hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) throw NotJson
                        s.append(hex.toInt(16).toChar())
                        i += 4
                    }

                    else -> throw NotJson
                }
            }
        }
    }

    /** [s] as a JSON string: only a quote, a backslash and control characters are escaped. */
    private fun write(s: String) {
        out.append('"')
        for (c in s) when (c) {
            '"' -> out.append("\\\"")
            '\\' -> out.append("\\\\")
            '\n' -> out.append("\\n")
            '\r' -> out.append("\\r")
            '\t' -> out.append("\\t")
            '\b' -> out.append("\\b")
            '\u000c' -> out.append("\\f")
            else -> if (c < ' ') out.append(String.format(java.util.Locale.ROOT, "\\u%04x", c.code)) else out.append(c)
        }
        out.append('"')
    }

    private companion object {
        /** The deepest nesting read: deeper text isn't JSON here, so the reader's stack can't run out. */
        const val MAX_DEPTH = 200
    }
}

/** Thrown where [JsonIndenter]'s text stops being JSON, and caught where it started reading. */
private object NotJson : RuntimeException() {
    override fun fillInStackTrace(): Throwable = this
}
