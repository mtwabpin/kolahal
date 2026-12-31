// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.InputStream

/** The reading of a plugin's data file item by item, for `db.load` ([DataItems]). */
class DataItemsTest {
    private fun rows(text: String, vararg fields: String, name: String = "a.json", maxItem: Int = DataItems.MAX_ITEM): List<List<Any?>> {
        val out = ArrayList<List<Any?>>()
        val count = DataItems(text.byteInputStream(), name.endsWith(".jsonl"), maxItem).each(fields.toList()) { out += it.toList() }
        assertEquals(count, out.size.toLong())
        return out
    }

    private fun why(text: String, name: String = "a.json"): String =
        runCatching { DataItems.read(name, text.byteInputStream(), listOf("a")) {} }.exceptionOrNull()?.message ?: throw AssertionError("this was read: $text")

    @Test
    fun aListsItemsComeOneByOne() {
        assertEquals(listOf(listOf<Any?>(1L, "x")), rows("""[{"a":1,"b":"x"}]""", "a", "b"))
        assertEquals(listOf(listOf<Any?>("x", 1L), listOf<Any?>("y", 2L)), rows(" [ {\"a\" : 1 , \"b\":\"x\"} ,\n{\"b\":\"y\",\"a\":2}\r\n]\n", "b", "a"))
        assertEquals(emptyList<List<Any?>>(), rows("[ ]", "a"))
        assertEquals("the mark some editors begin a file with", 1, rows("\uFEFF[{}]", "a").size)
    }

    @Test
    fun aLineIsAnItem() {
        assertEquals(listOf(listOf<Any?>(1L), listOf<Any?>(2L), listOf<Any?>(3L)), rows("{\"a\":1}\n\n  {\"a\":2} \r\n{\"a\":3}", "a", name = "a.jsonl"))
        assertEquals(emptyList<List<Any?>>(), rows("\n\n", "a", name = "a.jsonl"))
        assertEquals("a.jsonl can't be read\nLine 2: each line needs one whole value", why("{\"a\":1}\n{\"a\":1} {\"a\":2}", "a.jsonl"))
        assertEquals("a.jsonl can't be read\nLine 2: each line needs one whole value", why("{\"a\":1,\n\"b\":2}", "a.jsonl"))
        assertEquals("a.jsonl can't be read\nLine 1: item 1 isn't an object", why("[{\"a\":1}]", "a.jsonl"))
    }

    @Test
    fun aValueKeepsItsKind() {
        val text = """[{"a":"é \"q\" \\ \/ \n \u00e9 \ud83d\ude42","b":-1.5e2,"c":true,"d":false,"e":null,"f":9007199254740993,"g":99999999999999999999}]"""
        assertEquals(
            listOf<Any?>("é \"q\" \\ / \n é 🙂", -150.0, true, false, null, 9007199254740993L, 1e20, null),
            rows(text, "a", "b", "c", "d", "e", "f", "g", "missing").single(),
        )
    }

    /** What is in an item stays JSON: a text in it as it was written, and no spaces between the parts. */
    @Test
    fun aListOrAnObjectIsItsText() {
        val text = """[{"a":[ 1, {"b" : "x, \"y\" \u00e9"} , [ ] ],"c":{ },"d":{"e":[true,null]}}]"""
        assertEquals(listOf<Any?>("""[1,{"b":"x, \"y\" \u00e9"},[]]""", "{}", """{"e":[true,null]}"""), rows(text, "a", "c", "d").single())
    }

    @Test
    fun aFieldCanBeAskedForTwiceAndTheLastOfTwoCounts() =
        assertEquals(listOf<Any?>(2L, 2L), rows("""[{"a":1,"a":2}]""", "a", "a").single())

    @Test
    fun whatIsBrokenIsSaidWithItsLine() {
        for ((text, said) in listOf(
            "" to "Line 1: the file isn't a list",
            "{\"a\":1}" to "Line 1: the file isn't a list",
            "[1]" to "Line 1: item 1 isn't an object",
            "[{\"a\":1}\n{\"a\":2}]" to "Line 2: a comma or a ] is missing after item 1",
            "[{\"a\":1},]" to "Line 1: item 2 isn't an object",
            "[{\"a\":1}" to "Line 1: the file ends too early",
            "[{\"a\":1}] x" to "Line 1: there is text after the list",
            "[\n{\"a\":}]" to "Line 2: '}' can't be here",
            "[{\"a\":tru}]" to "Line 1: 'tru' isn't a value",
            "[{\"a\":01}]" to "Line 1: '01' isn't a value",
            "[{\"a\":NaN}]" to "Line 1: 'N' can't be here",
            "[{'a':1}]" to "Line 1: a text in double quotes is missing",
            "[{\"a\" 1}]" to "Line 1: a : is missing after a name",
            "[{\"a\":\"x\ny\"}]" to "Line 1: a text has a line break or a tab in it: write \\n or \\t",
            "[{\"a\":\"\\x\"}]" to "Line 1: a text has a \\x, which JSON doesn't have",
            "[{\"a\":\"\\u12g4\"}]" to "Line 1: a \\u needs four digits of 0 to 9 and a to f",
            "[{\"a\":1e999}]" to "Line 1: the number 1e999 is too large",
            "[{\"b\":[1 2]}]" to "Line 1: a comma or a ] is missing",
            "[{\"b\":" + "[".repeat(200) to "Line 1: over 100 lists and objects are in one another",
        )) assertEquals("a.json can't be read\n$said", why(text))
        val latin = byteArrayOf('['.code.toByte(), '{'.code.toByte(), '"'.code.toByte(), 0xE9.toByte(), '"'.code.toByte())
        val said = runCatching { DataItems.read("a.json", latin.inputStream(), listOf("a")) {} }.exceptionOrNull()?.message
        assertEquals("a.json can't be read\nLine 1: the file isn't UTF-8 text", said)
    }

    @Test
    fun anItemHasALimit() {
        assertEquals(1, rows("[{\"a\":\"${"x".repeat(1000)}\"}]", "a", maxItem = 2000).size)
        val e = runCatching { rows("[{\"a\":\"${"x".repeat(3000)}\"}]", "a", maxItem = 2000) }.exceptionOrNull()
        assertTrue("$e", e is DataItems.Bad)
        // Also when nobody asked for it.
        assertTrue(runCatching { rows("[{\"b\":\"${"x".repeat(3000)}\"}]", "a", maxItem = 2000) }.exceptionOrNull() is DataItems.Bad)
    }

    /** 60 MB, made while it is read: only one item is in memory at a time. */
    @Test
    fun aHugeFileTakesLittleMemory() {
        val item = "{\"id\":1234567,\"word\":\"ember\",\"meaning\":\"${"a glowing piece ".repeat(12)}\",\"tags\":[1,2,3]},\n".toByteArray()
        val items = 60L * 1024 * 1024 / item.size
        val huge = object : InputStream() {
            private var at = -1L
            private val end = items * item.size
            override fun read(): Int = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (at > end) return -1
                if (at < 0 || at == end) {
                    // The brackets of the list. The last item has a comma after it, so one more follows.
                    val text = if (at < 0) "[" else "{}]"
                    at++
                    text.toByteArray().copyInto(b, off)
                    return text.length
                }
                val from = (at % item.size).toInt()
                val n = minOf(len, item.size - from)
                item.copyInto(b, off, from, from + n)
                at += n
                return n
            }
        }
        val runtime = Runtime.getRuntime()
        System.gc()
        val before = runtime.totalMemory() - runtime.freeMemory()
        var most = 0L
        var seen = 0L
        val count = DataItems(huge, lines = false).each(listOf("id", "tags")) {
            if (++seen % 50_000 == 0L) {
                System.gc()
                most = maxOf(most, runtime.totalMemory() - runtime.freeMemory() - before)
            }
        }
        assertEquals(items + 1, count)
        assertTrue("it kept $most bytes", most < 8L * 1024 * 1024)
    }
}
