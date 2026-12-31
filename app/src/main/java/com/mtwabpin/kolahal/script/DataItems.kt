// REVIEWED: no
package com.mtwabpin.kolahal.script

import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Reads the items of a plugin's data file one after the other, for `db.load` ([RunDb.load]): those of a JSON list, or with
 * [lines] one JSON value on each line (`.jsonl`). Only the item at hand is in memory, so a file of any size works in a run.
 *
 * It reads strict JSON. [Json] can't be used: it needs the whole text at once, and Android's reader takes more than JSON.
 * Plain Kotlin without Android, so unit tests read every kind of file ([DataItemsTest]).
 */
internal class DataItems(input: InputStream, private val lines: Boolean, private val maxItem: Int = MAX_ITEM) {
    /** Why the file can't be read, with the line: "line 12: …". */
    class Bad(message: String) : IllegalArgumentException(message)

    private val reader = InputStreamReader(
        input,
        Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT),
    )
    private val buffer = CharArray(BUFFER)
    private var at = 0
    private var size = 0
    private var line = 1

    /** How many characters of the item at hand were read. */
    private var used = 0

    /**
     * Gives [take] the values of [fields] for each item, in the order of [fields], and returns how many items there were.
     * A value is a text, a Long, a Double, a Boolean or null. A list or an object is its JSON text, without the spaces
     * between its parts. A field that the item doesn't have is null.
     */
    fun each(fields: List<String>, take: (List<Any?>) -> Unit): Long {
        val places = HashMap<String, MutableList<Int>>()
        fields.forEachIndexed { i, name -> places.getOrPut(name) { ArrayList() } += i }
        var count = 0L
        fun item() {
            used = 0
            val row = arrayOfNulls<Any?>(fields.size)
            fill(places, row, count + 1)
            take(row.asList())
            count++
        }
        if (peek() == BOM) at++
        if (lines) while (true) {
            space()
            if (peek() < 0) return count
            val from = line
            item()
            while (peek() == ' '.code || peek() == '\t'.code || peek() == '\r'.code) at++
            if (line != from || peek() >= 0 && peek() != '\n'.code) bad("each line needs one whole value")
        }
        space()
        if (peek() != '['.code) bad("the file isn't a list")
        at++
        space()
        if (peek() == ']'.code) at++
        else while (true) {
            space()
            item()
            space()
            when (next()) {
                ',' -> Unit
                ']' -> break
                else -> bad("a comma or a ] is missing after item $count")
            }
        }
        space()
        if (peek() >= 0) bad("there is text after the list")
        return count
    }

    /** Reads one object, and puts the fields that [places] names in [row]. */
    private fun fill(places: Map<String, List<Int>>, row: Array<Any?>, number: Long) {
        if (peek() != '{'.code) bad("item $number isn't an object")
        next()
        space()
        if (peek() == '}'.code) {
            next()
            return
        }
        while (true) {
            space()
            val to = places[text()]
            colon()
            if (to == null) value(1, null)
            else {
                val value = field()
                to.forEach { row[it] = value }
            }
            space()
            when (next()) {
                ',' -> Unit
                '}' -> return
                else -> bad("a comma or a } is missing")
            }
        }
    }

    /** The value of a field that is asked for. */
    private fun field(): Any? = when (val c = peek()) {
        '"'.code -> text()
        '{'.code, '['.code -> StringBuilder().also { value(1, it) }.toString()
        else -> when (val word = word(c)) {
            "true" -> true
            "false" -> false
            "null" -> null
            // A whole number too large for SQLite is stored as one with a fraction, as SQLite does itself.
            else -> word.toLongOrNull() ?: word.toDouble().also { if (it.isInfinite()) bad("the number $word is too large") }
        }
    }

    /** Reads any value, [depth] lists and objects deep, and writes it to [out] as it is, without spaces. */
    private fun value(depth: Int, out: StringBuilder?) {
        if (depth > MAX_DEPTH) bad("over $MAX_DEPTH lists and objects are in one another")
        space()
        when (val c = peek()) {
            '"'.code -> quoted(out, null)
            '{'.code -> parts('}', out) {
                quoted(out, null)
                colon()
                out?.append(':')
                value(depth + 1, out)
            }
            '['.code -> parts(']', out) { value(depth + 1, out) }
            else -> word(c).let { out?.append(it) }
        }
    }

    /** From the bracket that opens a list or an object to its [end], with [part] for each thing in it. */
    private fun parts(end: Char, out: StringBuilder?, part: () -> Unit) {
        next().let { out?.append(it) }
        space()
        if (peek() == end.code) {
            next()
            out?.append(end)
            return
        }
        while (true) {
            space()
            part()
            space()
            val c = next()
            if (c != ',' && c != end) bad("a comma or a $end is missing")
            out?.append(c)
            if (c == end) return
        }
    }

    private fun colon() {
        space()
        if (next() != ':') bad("a : is missing after a name")
        space()
    }

    /** A text, with its escapes read. */
    private fun text(): String = StringBuilder().also { quoted(null, it) }.toString()

    /** Reads a text. [raw] gets it as it is in the file, its quotes too, and [plain] what it says. */
    private fun quoted(raw: StringBuilder?, plain: StringBuilder?) {
        if (peek() != '"'.code) bad("a text in double quotes is missing")
        raw?.append(next()) ?: next()
        while (true) {
            val c = next()
            if (c < ' ') bad("a text has a line break or a tab in it: write \\n or \\t")
            raw?.append(c)
            if (c == '"') return
            if (c != '\\') {
                plain?.append(c)
                continue
            }
            val e = next()
            raw?.append(e)
            val said = when (e) {
                '"', '\\', '/' -> e
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    var code = 0
                    repeat(4) {
                        val d = next()
                        raw?.append(d)
                        val digit = Character.digit(d, 16)
                        if (digit < 0 || d.code > 0x7f) bad("a \\u needs four digits of 0 to 9 and a to f")
                        code = code * 16 + digit
                    }
                    code.toChar()
                }
                else -> bad("a text has a \\$e, which JSON doesn't have")
            }
            plain?.append(said)
        }
    }

    /** A number, or true, false or null, which begins with [first]. */
    private fun word(first: Int): String {
        if (first < 0) bad(ENDS)
        val word = StringBuilder()
        while (peek().let { it >= 0 && (it.toChar() in 'a'..'z' || it.toChar() in '0'..'9' || it.toChar() in "+-.E") }) {
            if (word.length >= MAX_WORD) bad("a number is too long")
            word.append(next())
        }
        val text = word.toString()
        if (text != "true" && text != "false" && text != "null" && !NUMBER.matches(text)) {
            bad(if (text.isEmpty()) "'${first.toChar()}' can't be here" else "'$text' isn't a value")
        }
        return text
    }

    private fun space() {
        while (true) {
            val c = peek()
            if (c != ' '.code && c != '\n'.code && c != '\r'.code && c != '\t'.code) return
            if (c == '\n'.code) line++
            at++
        }
    }

    /** The next character without taking it, or -1 at the end. */
    private fun peek(): Int {
        if (at == size) {
            at = 0
            size = try {
                reader.read(buffer).coerceAtLeast(0)
            } catch (_: CharacterCodingException) {
                bad("the file isn't UTF-8 text")
            }
            if (size == 0) return -1
        }
        return buffer[at].code
    }

    private fun next(): Char {
        val c = peek()
        if (c < 0) bad(ENDS)
        if (++used > maxItem) bad("an item is over ${maxItem / (1024 * 1024)} MB")
        at++
        return c.toChar()
    }

    private fun bad(why: String): Nothing = throw Bad("line $line: $why")

    companion object {
        /** The most characters of one item: a run has 64 MB for all it does. */
        const val MAX_ITEM = 4 * 1024 * 1024
        private const val MAX_DEPTH = 100
        private const val MAX_WORD = 400
        private const val BUFFER = 16 * 1024
        private const val BOM = 0xFEFF
        private const val ENDS = "the file ends too early"
        private val NUMBER = Regex("""-?(?:0|[1-9]\d*)(?:\.\d+)?(?:[eE][+-]?\d+)?""")

        /** Reads the items of [input], the data file [name], and closes it. What is wrong with it is said with its name. */
        @Throws(IOException::class)
        fun read(name: String, input: InputStream, fields: List<String>, take: (List<Any?>) -> Unit): Long = input.use {
            try {
                DataItems(it, lines = name.endsWith(".jsonl")).each(fields, take)
            } catch (e: Bad) {
                throw IllegalArgumentException("$name can't be read\n${e.message?.replaceFirstChar { c -> c.uppercase() }}")
            }
        }
    }
}
