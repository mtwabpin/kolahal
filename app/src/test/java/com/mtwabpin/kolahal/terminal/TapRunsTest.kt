// LAST_UPDATED: [2026-12-22 Tue 14:16]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.widgets.WidgetForm
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The runs that taps on widgets started: which go on, and which taps' buttons show them. */
class TapRunsTest {
    private var clock = 1_000L
    private val runs = TapRuns { clock }
    private val add = TapRuns.Item("counter", WidgetTap(args = "add"))
    private val undo = TapRuns.Item("counter", WidgetTap(args = "undo"))

    @Test
    fun aRunGoesOnFromItsTapToItsEnd() {
        runs.started(add)
        assertEquals(mapOf(add to TapRuns.Going(1_000, 1)), runs.going.value)
        runs.ended(add)
        assertEquals(emptyMap<TapRuns.Item, TapRuns.Going>(), runs.going.value)
    }

    /** A second run of a button that starts during the first keeps the button working until both have ended. */
    @Test
    fun twoRunsOfOneButtonEndWithTheLast() {
        runs.started(add)
        clock = 3_000
        runs.started(add)
        runs.ended(add)
        assertEquals(1_000L, runs.going.value[add]?.since)
        runs.ended(add)
        assertFalse(add in runs.going.value)
    }

    /** Several buttons work at once, and the same button on another widget is one of its own. */
    @Test
    fun eachButtonHasItsOwnRuns() {
        val second = add.copy(widget = "counter#2")
        runs.started(add)
        runs.started(undo)
        assertEquals(setOf(add, undo), runs.going.value.keys)
        assertFalse(second in runs.going.value)
        runs.ended(add)
        assertEquals(setOf(undo), runs.going.value.keys)
    }

    @Test
    fun anEndWithNoStartChangesNothing() {
        runs.started(undo)
        runs.ended(add)
        assertEquals(setOf(undo), runs.going.value.keys)
    }

    /** Only a tap that starts a run at once, and stays on the card, shows it on its button. */
    @Test
    fun linksFormsAndPagesShowNoRun() {
        assertTrue(TapRuns.shows(WidgetTap(args = "add")))
        assertTrue(TapRuns.shows(WidgetTap(args = "")))
        assertFalse(TapRuns.shows(WidgetTap()))
        assertFalse(TapRuns.shows(WidgetTap(url = "https://example.com")))
        assertFalse(TapRuns.shows(WidgetTap(args = "add", form = WidgetForm())))
        assertFalse(TapRuns.shows(WidgetTap(args = "add", toPage = true)))
        assertFalse(TapRuns.shows(WidgetTap(args = "add", toLog = true)))
    }
}
