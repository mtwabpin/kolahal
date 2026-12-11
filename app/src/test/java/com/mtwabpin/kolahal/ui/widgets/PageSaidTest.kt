// LAST_UPDATED: [2026-12-12 Sat 02:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.PageCard
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a screen reader hears of a plugin page by itself ([PageSaid]). */
class PageSaidTest {
    private val cards = listOf(PageCard(WidgetSpec.Text(WidgetBase(), "x"), WidgetSize.S4X1))

    /** A tap's run that shows a page says its title, then its subtitle: "Mood, November 2026". */
    @Test
    fun aChangeSaysTheTitleAndSubtitle() {
        assertEquals("Mood, November 2026", PageSaid.changed(PluginPage("Mood", "November 2026", cards)))
        assertEquals("Mood", PageSaid.changed(PluginPage("Mood", null, cards)))
        assertEquals("Mood", PageSaid.changed(PluginPage("Mood", " ", cards)))
    }
}
