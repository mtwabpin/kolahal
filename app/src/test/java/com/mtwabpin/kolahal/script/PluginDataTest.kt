// LAST_UPDATED: [2026-12-20 Sun 10:19]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.script.PluginData.Ask
import org.junit.Assert.assertEquals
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
}
