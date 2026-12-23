// LAST_UPDATED: [2026-12-23 Wed 18:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The icons that point the way the page reads turn round in a right-to-left language; the key bar's cursor key doesn't. */
class MirroredIconsTest {
    private fun mirrored(icon: String) =
        "android:autoMirrored=\"true\"" in sourceFile("src/main/res/drawable/$icon.xml").readText()

    @Test
    fun backAndTheChevronTurnRound() {
        assertEquals(listOf(true, true), listOf("ic_arrow_back", "ic_chevron_right").map(::mirrored))
    }

    /** ← moves the cursor left whatever the language, so it has a drawing of its own. */
    @Test
    fun theCursorKeysStayAsTheyAre() {
        val keyBar = sourceFile("src/main/java/com/mtwabpin/kolahal/ui/home/KeyBar.kt").readText()
        for ((key, icon) in listOf("LEFT" to "ic_cursor_left", "RIGHT" to "ic_arrow_forward")) {
            assertTrue("$key's icon isn't $icon", "KeyBarKey.$key -> R.drawable.$icon\n" in keyBar)
            assertEquals("$icon turns round", false, mirrored(icon))
        }
    }
}
