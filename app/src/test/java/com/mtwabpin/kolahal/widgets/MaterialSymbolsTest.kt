package com.mtwabpin.kolahal.widgets

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The debug build's Material Symbols names: read from the font's codepoints, only when it is there. */
class MaterialSymbolsTest {
    private val names = """
        rocket_launch eb9b
        favorite e87e
        home e9b2
        10k e951
        sunny e81a
        add_a_photo f0000

    """.trimIndent()

    private fun withFont() = MaterialSymbols.install { names }

    @After
    fun noFont() = MaterialSymbols.install { null }

    private fun parse(icon: String) =
        WidgetParser.parse(mapOf("value" to "1", "icon" to icon), WidgetKind.STAT, { it }, { it }).base.icon

    private fun refused(icon: String): String? = runCatching { parse(icon) }.exceptionOrNull()?.message

    @Test
    fun theCodepointsAreReadAsAMap() {
        val map = MaterialSymbols.parse("a_b e000\nbad\n\nc f0001\nd zz\n")
        assertEquals(mapOf("a_b" to 0xe000, "c" to 0xf0001), map)
        withFont()
        assertEquals("󰀀", MaterialSymbols.glyph("add_a_photo")!!.text)
    }

    /** `.fill` is the filled form: no name of Google's has a dot, so it can't be a name. */
    @Test
    fun theFillSuffixIsNoName() {
        val file = File("src/debug/assets/material-symbols/codepoints.txt")
        val all = MaterialSymbols.parse(file.readText())
        assertTrue(all.size > 4000)
        assertTrue(all.keys.all { Regex("[a-z0-9_]+").matches(it) })
        assertTrue(all.keys.none { it.endsWith(MaterialSymbols.FILL) })
        assertTrue(all.keys.all { it.length + MaterialSymbols.FILL.length <= MaterialSymbols.MAX_NAME })
        withFont()
        assertEquals(MaterialSymbols.Glyph(0xeb9b, false), MaterialSymbols.glyph("rocket_launch"))
        assertEquals(MaterialSymbols.Glyph(0xeb9b, true), MaterialSymbols.glyph("rocket_launch.fill"))
        assertNull(MaterialSymbols.glyph("rocket_launch.fil"))
        assertNull(MaterialSymbols.glyph("rocket_launch.fill.fill"))
    }

    /** A built-in name keeps its drawable: `home` isn't the font's, `home.fill` is. */
    @Test
    fun builtInNamesComeFirst() {
        withFont()
        assertTrue(WidgetIcons.isBuiltIn("home"))
        assertNull(MaterialSymbols.glyph("home"))
        assertEquals(MaterialSymbols.Glyph(0xe9b2, true), MaterialSymbols.glyph("home.fill"))
        assertEquals("home", parse("home"))
        assertTrue(MaterialSymbols.suggest("ho", 10).none { it == "home" })
    }

    /** Without the font (the release build) a font name is what it was: an error, or text cut to 4. */
    @Test
    fun withoutTheFontNothingChanges() {
        assertFalse(MaterialSymbols.present())
        assertFalse(WidgetIcons.isName("rocket_launch"))
        assertEquals("rock", parse("rocket_launch"))
        assertEquals("rock", parse("rocket_launch.fill"))
        assertTrue(refused("sunny") != null)
        assertEquals(emptyList<String>(), WidgetIcons.suggest("roc"))
        assertEquals(WidgetIcons.NAMES.sorted(), WidgetIcons.completions("rock"))
        assertEquals(16, WidgetIcons.maxName(16))
    }

    @Test
    fun withTheFontItsNamesAreIcons() {
        withFont()
        assertTrue(MaterialSymbols.present())
        assertEquals("rocket_launch", parse("rocket_launch"))
        assertEquals("rocket_launch.fill", parse("rocket_launch.fill"))
        assertEquals("sunny", parse("sunny"))
        assertEquals("10k", parse("10k"))
        // A misspelt name is still an error, with an underscore or a suffix too.
        for (typo in listOf("rockett", "rocket_lanch", "favorite.fil", "favourite.fill"))
            assertEquals(
                typo,
                "widget: icon \"$typo\" is no icon name: the scripting guide lists them, or give an emoji",
                refused(typo)
            )
        // Short text and emoji are text still.
        assertEquals("ok", parse("ok"))
        assertEquals("☀️", parse("☀️"))
    }

    /** The names offered while an icon is typed: the built-in ones first, then the font's by prefix, capped. */
    @Test
    fun theFontsNamesAreOfferedByPrefix() {
        assertEquals(WidgetIcons.NAMES.sorted(), WidgetIcons.suggest(""))
        assertEquals(emptyList<String>(), MaterialSymbols.suggest("roc", 10))
        withFont()
        assertEquals(WidgetIcons.NAMES.sorted(), WidgetIcons.suggest(""))
        assertEquals(listOf("rocket_launch"), WidgetIcons.suggest("roc"))
        assertEquals(listOf("rocket_launch.fill"), WidgetIcons.suggest("rocket_launch"))
        val su = WidgetIcons.suggest("su")
        assertTrue(su.toString(), su.indexOf("sun") in 0 until su.indexOf("sunny"))
        assertEquals(emptyList<String>(), WidgetIcons.suggest("home"))
        assertEquals(1, MaterialSymbols.suggest("r", 1).size)
        assertTrue(WidgetIcons.suggest("o").size <= WidgetIcons.NAMES.size)
        assertEquals(WidgetIcons.NAMES.sorted() + "rocket_launch", WidgetIcons.completions("rock"))
    }
}
