// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.data.Changes.Area
import com.mtwabpin.kolahal.data.Changes.Change
import com.mtwabpin.kolahal.data.Changes.Item
import org.junit.Assert.assertEquals
import org.junit.Test

/** What `undo` finds changed ([Changes]). */
class ChangesTest {
    private val theme = Item(Area.SETTING, "theme")
    private val font = Item(Area.SETTING, "font")
    private val alias = Item(Area.ALIAS, "theme")

    @Test
    fun whatDiffersIsAChange() {
        val before = mapOf(theme to "nord", font to "hack")
        assertEquals(emptyList<Change>(), Changes.between(before, before))
        assertEquals(listOf(Change(theme, "nord", "green")), Changes.between(before, before + (theme to "green")))
        // Back to the default, and an alias of the same name.
        assertEquals(
            setOf(Change(theme, "nord", null), Change(alias, null, "-open maps")),
            Changes.between(before, mapOf(font to "hack", alias to "-open maps")).toSet(),
        )
        assertEquals(Change(theme, "green", "nord"), Change(theme, "nord", "green").reversed())
    }

    /** One tap that sets several, or one of them twice, is one change from the first value to the last. */
    @Test
    fun changesOfOneTapAreOne() {
        val first = listOf(Change(theme, "nord", "green"))
        assertEquals(listOf(Change(theme, "nord", null)), Changes.joined(first, listOf(Change(theme, "green", null))))
        assertEquals(first + Change(font, null, "hack"), Changes.joined(first, listOf(Change(font, null, "hack"))))
        // Ended as it began.
        assertEquals(emptyList<Change>(), Changes.joined(first, listOf(Change(theme, "green", "nord"))))
    }
}
