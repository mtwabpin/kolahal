// LAST_UPDATED: [2026-12-22 Tue 16:44]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What [WidgetStates] keeps beside a widget's content: its times, its last error, and whether a switch stopped that run. */
class WidgetStatesTest {
    /** A run's step is drawn in place of the stored content. The times and the error that ask for runs stay as they were. */
    @Test
    fun aStepIsDrawnOverWhatIsStored() {
        val before = WidgetSpec.Stat(WidgetBase(), "Disconnected")
        val now = WidgetSpec.Stat(WidgetBase(), "Connecting…")
        val stored = WidgetState(before, true, setAt = 5, triedAt = 7, error = "vpn: no network")
        assertEquals(stored, stored.drawn)

        val stepping = stored.copy(step = WidgetStep(now, hasContent = true, at = 90))
        assertEquals(5L, stepping.setAt)
        assertEquals(before, stepping.spec)
        assertEquals(stored.copy(spec = now, setAt = 90), stepping.drawn)
        // Cleared on the way: nothing to show, and the content's time stays, as after widget.clear.
        assertEquals(
            stored.copy(spec = null, hasContent = false),
            stored.copy(step = WidgetStep(null, hasContent = false, at = 90)).drawn
        )
    }

    /** A run that a switch stopped is noted with its error, so the card can lead to the Scripts screen. */
    @Test
    fun aSwitchThatStoppedTheRunIsKeptWithItsError() {
        val error = "weather: internet is off for this plugin\nTap to allow it"
        val text = WidgetStates.encodeMeta(5, 7, error, off = true)
        assertEquals(WidgetStates.Meta(5, 7, error, off = true), WidgetStates.parseMeta(text))
        // Any other failure, and a run that worked, say nothing of a switch.
        assertEquals(
            WidgetStates.Meta(5, 7, "weather: no network"),
            WidgetStates.parseMeta(WidgetStates.encodeMeta(5, 7, "weather: no network"))
        )
        assertFalse(WidgetStates.encodeMeta(5, 7, "weather: no network").contains("off"))
        // Without an error there is nothing for it to say.
        assertEquals(WidgetStates.Meta(5, 7), WidgetStates.parseMeta(WidgetStates.encodeMeta(5, 7, null, off = true)))
        assertEquals(WidgetStates.Meta(5, 7), WidgetStates.parseMeta("""{"set":5,"tried":7,"off":true}"""))
        // What an earlier version kept reads as before.
        assertEquals(
            WidgetStates.Meta(5, 7, "weather: no network"),
            WidgetStates.parseMeta("""{"set":5,"tried":7,"error":"weather: no network"}""")
        )
    }

    /** The mark of content from code that an update replaced is kept, and read back; texts from before it read as not marked. */
    @Test
    fun outdatedIsKeptInTheMeta() {
        val text = WidgetStates.encodeMeta(5, 7, null, outdated = true)
        assertEquals(WidgetStates.Meta(5, 7, outdated = true), WidgetStates.parseMeta(text))
        assertFalse(WidgetStates.encodeMeta(5, 7, null).contains("outdated"))
        assertFalse(WidgetStates.parseMeta("""{"set":5,"tried":7}""").outdated)
        // With an error and a switch that stopped the run, each is kept.
        assertEquals(
            WidgetStates.Meta(5, 7, "mood: no network", off = true, outdated = true),
            WidgetStates.parseMeta(WidgetStates.encodeMeta(5, 7, "mood: no network", off = true, outdated = true))
        )
    }

    /** Installed over an older version, a plugin's widgets are outdated; installed again at the same version, they are not. */
    @Test
    fun anUpdateOutdatesTheWidgetsAndTheSameCodeDoesNot() {
        val v1 = "-- @version 1.0\n-- @widget stat 2x1\nwidget.show{ value = 'ok' }\n"
        val v2 = "-- @version 1.1\n-- @widget stat 2x1\nwidget.show{ value = 'ok', menu = {} }\n"
        assertTrue(WidgetStates.outdatedBy(v1, v2))
        assertFalse("the same version installed again", WidgetStates.outdatedBy(v1, v1))
        // Code that drops its `@widget` line leaves nothing to mark: what its widgets kept goes instead.
        assertFalse(WidgetStates.outdatedBy(v1, "-- @version 1.2\nprint('no widget')\n"))
        // Code that gains the line: what a widget of its name kept came from code without it.
        assertTrue(WidgetStates.outdatedBy("print('no widget')\n", v2))
    }
}
