// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.script.PluginPictures
import com.mtwabpin.kolahal.script.PluginPictures.Kind
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.WidgetSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What is drawn for a plugin's pictures ([PicturePlan]): it goes to another process as text, and each picture gets its name. And how large each may be ([PictureFit]). */
class PicturePlanTest {
    private val page = PageParser.parse(mapOf("title" to "Mood", "cards" to listOf(mapOf("kind" to "stat", "value" to 6))), { it }, { it })
    private val lines = listOf(
        LogEntry(7, 1_000, LogKind.COMMAND, null, "mood list", LogContext.EMPTY),
        LogEntry(8, 2_000, LogKind.SCRIPT, "mood", "Good", LogContext.EMPTY),
    )

    @Test
    fun itIsTheSameOnTheOtherSide() {
        val card = page.cards.single().spec
        val plan = PicturePlan(
            "mood", "Mood", "mood",
            listOf(PicturePlan.Shot.Page("month", page), PicturePlan.Shot.Widget("Today", WidgetSize.S2X2, 5_000, card), PicturePlan.Shot.Command(lines)),
        )
        val back = PicturePlan.decode(plan.encode())!!
        assertEquals(listOf("mood", "Mood", "mood"), listOf(back.plugin, back.title, back.icon))
        assertEquals(listOf(Kind.PAGE, Kind.WIDGET, Kind.COMMAND), back.shots.map { it!!.kind })
        val (first, second, third) = back.shots
        assertEquals("month" to page, (first as PicturePlan.Shot.Page).let { it.args to it.page })
        assertEquals(listOf("Today", WidgetSize.S2X2, 5_000L, card), (second as PicturePlan.Shot.Widget).let { listOf(it.title, it.size, it.setAt, it.spec) })
        assertEquals(lines, (third as PicturePlan.Shot.Command).lines)
        assertNull(PicturePlan.decode("{"))
    }

    /** Each kind is numbered from 1, without gaps, also after one was taken out. */
    @Test
    fun theNamesAreNumberedByKind() {
        val names = PicturePlan.names(listOf(Kind.PAGE, Kind.PAGE, Kind.WIDGET, Kind.COMMAND))
        assertEquals(listOf("page-1.webp", "page-2.webp", "widget-1.webp", "command-1.webp"), names.map { it.file })
        assertEquals(names, names.map { PluginPictures.name(it.file) })
    }

    @Test
    fun allOfThemFitTogether() {
        assertNull(PictureFit.share(listOf(100, 200, 300), all = 600))
        // The small one keeps its size, and the other two share what is left.
        assertEquals(250L, PictureFit.share(listOf(100, 300, 400), all = 600))
        assertEquals(200L, PictureFit.share(listOf(300, 300, 300), all = 600))
    }
}
