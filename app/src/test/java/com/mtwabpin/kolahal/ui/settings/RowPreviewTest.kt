// LAST_UPDATED: [2026-11-30 Mon 17:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.HeaderFigures
import com.mtwabpin.kolahal.terminal.HeaderPart
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.terminal.MemoryFigure
import com.mtwabpin.kolahal.terminal.MonitorFigures
import com.mtwabpin.kolahal.terminal.SpeedFigure
import com.mtwabpin.kolahal.withDefaultZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** What a part's row in Arrange the header shows of the part, and says of it ([RowPreview]). */
class RowPreviewTest {
    /** Friday 21 November 2025, 14:02 UTC. */
    private val at = 1_763_733_720_000L

    private fun inputs(status: Status = Status(network = "wifi"), todos: Int = 0) = RowPreviewInputs(
        clock24 = true,
        unlockLimit = 0,
        tty = false,
        now = at,
        zone = 0,
        status = status,
        unlocks = 3,
        profiles = emptyList(),
        todoCount = todos,
    )

    private fun parts(kind: String, inputs: RowPreviewInputs = inputs(), figures: MonitorFigures = MonitorFigures.NONE) =
        withDefaultZone("UTC") { RowPreview.parts(kind, inputs, figures, Locale.UK) }

    /** A part shows as the header would show it, whichever side it is on, or none. */
    @Test
    fun aPartShowsAsTheHeaderShowsIt() {
        assertEquals(listOf("14:02"), parts("time").map { it.text })
        assertEquals(listOf("Fri 21 Nov"), parts("date").map { it.text })
        assertEquals(listOf("3"), parts("todo", inputs(todos = 3)).map { it.text })
    }

    /** A part with nothing to show now has no preview: no alarm set, no todos open, no work profile. */
    @Test
    fun nothingToShowShowsNothing() {
        assertEquals(emptyList<HeaderPart>(), parts("alarm"))
        assertEquals(emptyList<HeaderPart>(), parts("todo"))
        assertEquals(emptyList<HeaderPart>(), parts("profiles"))
        assertEquals(emptyList<HeaderPart>(), parts("battery"))
    }

    /** A monitor part shows its figure, and muted dashes until it is read. */
    @Test
    fun monitorPartsShowTheirFigure() {
        val memory = MemoryFigure(total = 100, available = 38, low = false)
        assertEquals(listOf("62%"), parts("memory", figures = MonitorFigures(memory = memory)).map { it.text })
        assertEquals(listOf(HeaderFigures.NONE), parts("memory").map { it.text })
    }

    /** A screen reader hears a part's own words, or its text; long ones, the speed and the settings button not at all. */
    @Test
    fun whatAScreenReaderHears() {
        assertEquals("14:02", RowPreview.words(parts("time")))
        assertEquals("network wifi", RowPreview.words(parts("network")))
        val memory = MemoryFigure(total = 100, available = 38, low = false)
        assertEquals("memory 62% in use", RowPreview.words(parts("memory", figures = MonitorFigures(memory = memory))))
        assertNull(RowPreview.words(parts("speed", figures = MonitorFigures(speed = SpeedFigure(1_200_000, 40_000)))))
        assertNull(RowPreview.words(parts("settings")))
        assertNull(RowPreview.words(emptyList()))
        val long = HeaderPart(HeaderPart.Kind.SCRAMBLE, "x".repeat(RowPreview.MAX_WORDS + 1), Ink.FG, "t", "t")
        assertNull(RowPreview.words(listOf(long)))
    }

    /** In the tty style, a part is the grid's text: a muted label, then the figure bold in its ink. */
    @Test
    fun ttyTextIsTheGridsText() {
        val memory = MemoryFigure(total = 100, available = 38, low = false)
        val part = parts("memory", figures = MonitorFigures(memory = memory)).single()
        val colors = mapOf(Ink.DIM to Color.Gray, Ink.FG to Color.White)
        val text = RowPreview.ttyText(part) { colors[it] ?: Color.Red }
        assertEquals("mem 62%", text.text)
        val figure = text.spanStyles.single { text.text.substring(it.start, it.end) == "62%" }.item
        assertEquals(Color.White, figure.color)
        assertEquals(FontWeight.Bold, figure.fontWeight)
        val label = text.spanStyles.single { text.text.substring(it.start, it.end) == "mem " }.item
        assertEquals(Color.Gray, label.color)
        assertTrue(label.fontWeight == null)
    }
}
