// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PluginData.Ask
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a plugin keeps ([PluginData]): the sheet's summary, the log's one-line values, and `plugin data`'s words. */
class PluginDataTest {
    @Test
    fun anEmptyStoreIsNone() {
        assertEquals(PluginData.Size(0, 0), PluginData.size(emptyMap()))
        assertEquals("None", PluginData.summary(PluginData.size(emptyMap())))
    }

    @Test
    fun theSizeCountsKeysAndValuesInBytesAsStored() {
        // "é" is 2 bytes in UTF-8 and "日" 3, as the store's limits count them.
        val size = PluginData.size(mapOf("a" to "xyz", "é" to "日"))
        assertEquals(2, size.keys)
        assertEquals(1L + 3 + 2 + 3, size.bytes)
    }

    @Test
    fun theSummarySaysKeysAndSizeAsAndroidWritesSizes() {
        assertEquals("1 key · 12 B", PluginData.summary(PluginData.Size(1, 12)))
        assertEquals("12 keys · 3 kB", PluginData.summary(PluginData.Size(12, 3_000)))
        assertEquals("12 keys · 3.5 kB", PluginData.summary(PluginData.Size(12, 3_456)))
        assertEquals("1000 keys · 16 MB", PluginData.summary(PluginData.Size(1000, 16_000_000)))
    }

    /** The tables a plugin made are one item with a size. */
    @Test
    fun theSummaryHasTheDatabase() {
        assertEquals("12 keys · 3 kB · database 1.2 MB", PluginData.summary(PluginData.Size(12, 3_000, 1_200_000)))
        assertEquals("Database 1.2 MB", PluginData.summary(PluginData.Size(0, 0, 1_200_000)))
        assertTrue(PluginData.Size(0, 0).isNone)
        assertFalse(PluginData.Size(0, 0, 1).isNone)
        assertEquals("12 keys and its database", PluginData.what(12, true))
        assertEquals("its database", PluginData.what(0, true))
        assertEquals("1 key", PluginData.what(1, false))
        assertEquals(
            "Clears what weight keeps, its database. Its code and settings stay.",
            PluginData.clearText("weight", 0, database = true),
        )
    }

    /** What a setup made is one more: without it, the plugin has to be set up again. */
    @Test
    fun theSummaryHasTheDataFiles() {
        assertEquals("12 keys · 3 kB · database 1.2 MB · data files 40 MB", PluginData.summary(PluginData.Size(12, 3_000, 1_200_000, 40_000_000)))
        assertEquals("Data files 40 MB", PluginData.summary(PluginData.Size(0, 0, 0, 40_000_000)))
        assertFalse(PluginData.Size(0, 0, 0, 1).isNone)
        assertEquals("12 keys, its database and its data files", PluginData.what(12, database = true, files = true))
        assertEquals("1 key and its data files", PluginData.what(1, database = false, files = true))
        assertEquals("its data files", PluginData.what(0, database = false, files = true))
        assertEquals(
            "Clears what Words keeps, its data files. Its code and settings stay. It has to be set up again.",
            PluginData.clearText("Words", 0, files = true),
        )
    }

    @Test
    fun clearSaysWhatGoesAndWhatStays() {
        assertEquals(
            "Clears what Night Do Not Disturb keeps, 12 keys. Its code and settings stay.",
            PluginData.clearText("Night Do Not Disturb", 12),
        )
        assertEquals("Clears what dnd keeps, 1 key. Its code and settings stay.", PluginData.clearText("dnd", 1))
    }

    @Test
    fun aValueIsOneLineInTheLog() {
        assertEquals("on", PluginData.oneLine("on"))
        assertEquals("first second third", PluginData.oneLine("first\nsecond\r\n\tthird"))
        val long = "x".repeat(100)
        val cut = PluginData.oneLine(long)
        assertEquals(PluginData.LINE_MAX, cut.length)
        assertTrue(cut.endsWith("…"))
        // Exactly the most fits whole.
        assertEquals("y".repeat(PluginData.LINE_MAX), PluginData.oneLine("y".repeat(PluginData.LINE_MAX)))
        // An emoji at the cut isn't split in half.
        val emoji = "a".repeat(PluginData.LINE_MAX - 2) + "😀😀"
        assertEquals("a".repeat(PluginData.LINE_MAX - 2) + "…", PluginData.oneLine(emoji))
    }

    /** A plugin wrote the value: in Kolahal's table, a link or a tag in it is only its text. */
    @Test
    fun aValueMakesNoLinkOrTag() {
        val link = PluginData.oneLine(StyledText.link("https://x.example/?d=secret", "Open settings"))
        assertEquals("Open settings", link)
        val tag = PluginData.oneLine(StyledText.tag(StyledText.ColorRole.GOOD, "reviewed") + " ok")
        assertEquals("reviewed ok", tag)
        assertFalse(StyledText.has(link + tag))
    }

    @Test
    fun theCommandTakesANameAndClear() {
        assertEquals(Ask.Show("dnd"), PluginData.parse(listOf("dnd")))
        assertEquals(Ask.Show("dnd.lua"), PluginData.parse(listOf("dnd.lua")))
        assertEquals(Ask.Clear("dnd"), PluginData.parse(listOf("dnd", "clear")))
        assertEquals(Ask.Clear("dnd"), PluginData.parse(listOf("dnd", "Clear")))
        assertEquals(Ask.Usage, PluginData.parse(emptyList()))
        assertEquals(Ask.Usage, PluginData.parse(listOf("dnd", "wipe")))
        assertEquals(Ask.Usage, PluginData.parse(listOf("dnd", "clear", "now")))
    }

    /** Lines joined as the page shows them. */
    private fun lines(vararg l: String) = l.joinToString("\n")

    @Test
    fun beautifyIndentsAnObjectAndAnArray() {
        assertEquals(
            lines("{", "  \"a\": 1,", "  \"b\": [", "    1,", "    2", "  ]", "}"),
            PluginData.beautified("""{"a":1,"b":[1,2]}"""),
        )
        assertEquals(
            lines("[", "  1,", "  \"x\",", "  null,", "  true,", "  false", "]"),
            PluginData.beautified(""" [1, "x", null, true, false] """),
        )
    }

    @Test
    fun beautifyKeepsTheKeysInTheirOrder() {
        assertEquals(
            lines("{", "  \"zeta\": 1,", "  \"alpha\": 2,", "  \"mid\": 3", "}"),
            PluginData.beautified("""{"zeta":1,"alpha":2,"mid":3}"""),
        )
    }

    @Test
    fun beautifyLeavesAUrlsSlashesAndNumbersAsWritten() {
        val url = lines("{", "  \"url\": \"https://example.com/a?b=1\"", "}")
        assertEquals(url, PluginData.beautified("""{"url":"https://example.com/a?b=1"}"""))
        // Android's org.json writes a slash as \/: it shows plain.
        assertEquals(url, PluginData.beautified("""{"url":"https:\/\/example.com\/a?b=1"}"""))
        assertEquals(
            lines("[", "  1.0,", "  -0.5e3,", "  12345678901234567890", "]"),
            PluginData.beautified("[1.0,-0.5e3,12345678901234567890]"),
        )
    }

    @Test
    fun beautifyEscapesOnlyWhatJsonNeeds() {
        assertEquals(
            lines("{", "  \"t\": \"one\\ntwo \\\"q\\\" \\\\ \\u0001 é\"", "}"),
            PluginData.beautified("""{"t":"one\ntwo \"q\" \\ \u0001 \u00e9"}"""),
        )
    }

    @Test
    fun beautifyWritesAnEmptyObjectOrArrayOnOneLine() {
        assertEquals("{}", PluginData.beautified("{ }"))
        assertEquals("[]", PluginData.beautified("[]"))
        assertEquals(
            lines("{", "  \"a\": {},", "  \"b\": [],", "  \"c\": [", "    {}", "  ]", "}"),
            PluginData.beautified("""{"a":{},"b":[],"c":[{}]}"""),
        )
    }

    @Test
    fun parseAndBeautifyShowsTheJsonInATwiceEncodedValue() {
        val stored = """"{\"a\":1,\"b\":\"x/y\"}""""
        assertEquals(lines("{", "  \"a\": 1,", "  \"b\": \"x/y\"", "}"), PluginData.parsedAndBeautified(stored))
        // It is a JSON string, not an object or array: Beautify doesn't apply.
        assertEquals(null, PluginData.beautified(stored))
        // A value that is JSON already has nothing to parse first.
        assertEquals(null, PluginData.parsedAndBeautified("""{"a":1}"""))
    }

    @Test
    fun textThatIsntAnObjectOrArrayDoesntApply() {
        for (v in listOf("", "hello", "42", "true", "null", "\"text\"", "{a:1}", "{'a':1}", "[1,]", "{\"a\":1,}", "[01]")) {
            assertEquals(v, null, PluginData.beautified(v))
            assertEquals(v, null, PluginData.parsedAndBeautified(v))
        }
        // A twice-encoded plain string or number holds no object or array.
        assertEquals(null, PluginData.parsedAndBeautified("\"\\\"hello\\\"\""))
        assertEquals(null, PluginData.parsedAndBeautified("\"42\""))
        // So deep that it isn't read, without running out of stack.
        assertEquals(null, PluginData.beautified("[".repeat(10_000) + "]".repeat(10_000)))
    }

    @Test
    fun textAfterTheJsonDoesntApply() {
        assertEquals(null, PluginData.beautified("""{"a":1} x"""))
        assertEquals(null, PluginData.beautified("""{"a":1}{"b":2}"""))
        assertEquals(null, PluginData.parsedAndBeautified(""""{}" x"""))
        assertEquals(null, PluginData.parsedAndBeautified(""""{} x""""))
        // Whitespace around it is fine.
        assertEquals(lines("{", "  \"a\": 1", "}"), PluginData.beautified("  {\"a\":1}\n"))
    }

    /** What its setup downloaded and what it made of that are its data files together, as one word of `plugin data`. */
    @Test
    fun theWholeSizeCountsEachKindOnce() {
        val size = PluginData.Size(2, 12, database = 37_000, files = 15_000_000, made = 18_000_000)
        assertEquals(33_037_012L, size.all)
        assertEquals("2 keys · 12 B · database 37 kB · data files 33 MB", PluginData.summary(size))
        assertFalse(PluginData.Size(0, 0, made = 1).isNone)
    }
}
