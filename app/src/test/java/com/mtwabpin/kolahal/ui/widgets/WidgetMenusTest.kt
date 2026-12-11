// LAST_UPDATED: [2026-12-12 Sat 00:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A widget's long-press menu ([WidgetMenus]): an entry's words ("Rename…" when its form asks for
 * values), the sheet's actions with Arrange widgets last, and a screen reader's actions in the
 * sheet's order, with danger entries after the rest.
 */
class WidgetMenusTest {
    private val rename = WidgetTap(
        args = "rename 1",
        label = "Rename",
        form = WidgetForm(fields = listOf(FormField.Text("name"))),
    )
    private val remove = WidgetTap(args = "remove 1", label = "Remove", form = WidgetForm(), danger = true)
    private val done = WidgetTap(args = "done 1", label = "Done")
    private val menu = CardMenu("Watered the plants", "3 days ago", listOf(remove, rename, done))

    /** A form with fields adds "…"; a confirmation, a plain entry and a label with its own "…" don't. */
    @Test
    fun words() {
        assertEquals("Rename…", WidgetMenus.words(rename))
        assertEquals("Remove", WidgetMenus.words(remove))
        assertEquals("Done", WidgetMenus.words(done))
        assertEquals("Rename…", WidgetMenus.words(rename.copy(label = "Rename…")))
        assertEquals("Edit...", WidgetMenus.words(rename.copy(label = "Edit...")))
        assertEquals("rename 1…", WidgetMenus.words(rename.copy(label = null)))
    }

    /** The sheet has each entry, red for danger, then Arrange widgets, which isn't in the entries' group. */
    @Test
    fun arrangeWidgetsIsLast() {
        val ran = mutableListOf<WidgetTap>()
        var arranged = false
        val actions = WidgetMenus.actions(menu, { ran += it }, { arranged = true })
        assertEquals(listOf("Remove", "Rename…", "Done", "Arrange widgets"), actions.map { it.label })
        assertEquals(listOf(true, false, false, false), actions.map { it.destructive })
        assertNull(actions.last().place)
        assertTrue(actions.dropLast(1).all { it.place != null })
        actions[1].run()
        assertEquals(listOf(rename), ran)
        assertFalse(arranged)
        actions.last().run()
        assertTrue(arranged)
    }

    /** A screen reader has the entries, danger last, then Arrange widgets. */
    @Test
    fun spokenInTheSheetsOrder() {
        val spoken = WidgetMenus.spoken(menu)
        assertEquals(listOf("Rename…", "Done", "Remove", "Arrange widgets"), spoken.map { it.first })
        assertEquals(listOf(rename, done, remove, null), spoken.map { it.second })
    }

    /** On a plugin's page, which has no Arrange widgets, the sheet and a screen reader have the entries alone. */
    @Test
    fun aPagesMenuHasNoArrangeWidgets() {
        val ran = mutableListOf<WidgetTap>()
        val actions = WidgetMenus.actions(menu, { ran += it }, arrange = null)
        assertEquals(listOf("Remove", "Rename…", "Done"), actions.map { it.label })
        actions[2].run()
        assertEquals(listOf(done), ran)
        val spoken = WidgetMenus.spoken(menu, arrange = false)
        assertEquals(listOf("Rename…", "Done", "Remove"), spoken.map { it.first })
        assertEquals(listOf(rename, done, remove), spoken.map { it.second })
    }
}
