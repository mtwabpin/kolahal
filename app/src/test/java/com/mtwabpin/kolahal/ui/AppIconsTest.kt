// LAST_UPDATED: [2026-12-23 Wed 21:57]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The icons of Kolahal's screens (`res/drawable/ic_*.xml`) are made by `tools/app-icons.sh` from the
 * Material Symbols fonts, as the plugins' are: each is a line of its table.
 */
class AppIconsTest {
    private class Row(val file: String, val glyph: String, val style: String)

    private val drawables = File("src/main/res/drawable")

    private val table = File("../tools/app-icons.sh").readText()
        .substringAfter("<<'TABLE'\n").substringBefore("\nTABLE\n").lines()
        .map { line -> line.trim().split(Regex("\\s+")).let { Row(it[0], it[1], it[2]) } }

    /** Kolahal's own drawings: no Material icon. */
    private val own = setOf("ic_launcher_background", "ic_launcher_foreground", "ic_launcher_monochrome", "ic_stat_terminal")

    private fun xml(file: String) = File(drawables, "$file.xml").readText()

    private fun drawing(file: String) = xml(file).substringAfter("android:pathData=\"").substringBefore('"')

    @Test
    fun everyIconIsInTheTable() {
        val files = drawables.list()!!.filter { it.startsWith("ic_") }.map { it.removeSuffix(".xml") }
        assertEquals("tools/app-icons.sh and res/drawable differ", (table.map { it.file } + own).sorted(), files.sorted())
    }

    /** An icon changed by hand, or a table changed without a run of the script, shows here. */
    @Test
    fun everyIconIsTheTablesGlyph() {
        for (row in table) {
            assertTrue(row.file, row.style == "outline" || row.style == "filled")
            val says = "Material Symbols Rounded \"${row.glyph}\"" + if (row.style == "filled") ", filled" else ""
            assertTrue("${row.file}: run tools/app-icons.sh", Regex(Regex.escape(says) + "(, cut to its width)? \\(").containsMatchIn(xml(row.file)))
            assertTrue("${row.file} is empty", drawing(row.file).startsWith("M"))
            assertEquals("${row.file}: a filled icon's name ends in _fill", row.style == "filled", row.file.endsWith("_fill"))
        }
    }

    /** On and off never look the same: some glyphs have no filled form of their own. */
    @Test
    fun onAndOffAreTwoDrawings() {
        val files = table.map { it.file }.toSet()
        val fills = files.filter { it.endsWith("_fill") }.map { it to it.removeSuffix("_fill") }.filter { it.second in files }
        assertTrue(fills.any { it.first == "ic_star_fill" } && fills.any { it.first == "ic_favorite_fill" })
        val others = listOf(
            "ic_play_fill" to "ic_pause_fill",
            "ic_visibility" to "ic_visibility_off",
            "ic_notifications" to "ic_notifications_off",
            "ic_lock" to "ic_lock_open",
            "ic_fullscreen" to "ic_fullscreen_exit",
        )
        for ((on, off) in fills + others) assertNotEquals("$on and $off", drawing(on), drawing(off))
    }
}
