// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which sections of a contents card are open as runs give it again ([ContentsFolds]), and its keys ([ContentsPlan]). */
class ContentsFoldsTest {
    private fun section(title: String, now: Boolean = false, open: Boolean = false) =
        WidgetSpec.Section(title, open = open, items = listOf(WidgetSpec.SectionItem("Intro", now = now), WidgetSpec.SectionItem("Intro")))

    private fun course(vararg sections: WidgetSpec.Section) = WidgetSpec.Contents(WidgetBase(), sections.toList())

    /** The titles of the sections of [spec] that are open, once it has been shown. */
    private fun ContentsFolds.show(spec: WidgetSpec.Contents): List<String> {
        val plan = ContentsPlan.of(spec)
        val open = plan.sections.map { isOpen(it.key, it.start) }
        settle(plan.sections)
        assertEquals("settling changes nothing that shows", open, plan.sections.map { isOpen(it.key, it.start) })
        return spec.sections.map { it.title }.filterIndexed { i, _ -> open[i] }
    }

    private fun keyOf(title: String) = "0:$title"

    @Test
    fun whatYouFoldedStaysWhenARunGivesThePageAgain() {
        val folds = ContentsFolds()
        assertEquals(listOf("One"), folds.show(course(section("One", now = true), section("Two"), section("Three"))))
        folds.set(keyOf("One"), false)
        folds.set(keyOf("Three"), true)
        assertEquals(listOf("Three"), folds.show(course(section("One", now = true), section("Two"), section("Three"))))
        // Also when it has another place in the list.
        assertEquals(listOf("Three"), folds.show(course(section("Three"), section("One", now = true), section("Two"))))
    }

    /** The section where the user is now opens, and the one before stays open. */
    @Test
    fun theSectionThatNowMovesToOpens() {
        val folds = ContentsFolds()
        folds.show(course(section("One", now = true), section("Two")))
        assertEquals(listOf("One", "Two"), folds.show(course(section("One"), section("Two", now = true))))
        // Unless it was folded by hand.
        folds.set(keyOf("Two"), false)
        assertEquals(listOf("One"), folds.show(course(section("One"), section("Two", now = true))))
    }

    @Test
    fun sectionsAndItemsWithTheSameTitleHaveKeysOfTheirOwn() {
        val plan = ContentsPlan.of(course(section("Part"), section("Part")))
        assertEquals(listOf("0:Part", "1:Part"), plan.sections.map { it.key })
        assertEquals(listOf("0:Intro", "1:Intro"), plan.sections[0].items)
    }

    /** What one card shows of it: its first open section, as a list. */
    @Test
    fun theFirstOpenSectionIsAList() {
        val tap = WidgetTap(args = "ions")
        val items = listOf(WidgetSpec.SectionItem("Atoms", done = 1f), WidgetSpec.SectionItem("Ions", "Charged", done = 0.4f, now = true, tap = tap))
        val rows = contentsRows(course(section("One"), WidgetSpec.Section("Two", items = items)))
        assertEquals("Two", rows.base.title)
        assertEquals("1 of 2", rows.base.badge)
        assertEquals(listOf(WidgetSpec.Row("Atoms", done = true), WidgetSpec.Row("Ions", "Charged", trailing = "40%", tap = tap, done = false)), rows.items)
        assertNull(contentsRows(course(section("One"))).items[0].done)
    }
}
