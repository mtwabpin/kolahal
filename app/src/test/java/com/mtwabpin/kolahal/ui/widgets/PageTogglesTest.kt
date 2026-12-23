// LAST_UPDATED: [2026-12-23 Wed 14:55]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a card of switches on a plugin's page writes and says beside its rows. */
class PageTogglesTest {
    private fun toggle(value: String?) = WidgetSpec.Toggle("Heating", true, WidgetTap(args = "heat off"), value = value)

    /** The switch says on or off, so a value that only says that is left out. */
    @Test
    fun aValueIsTheSecondLineUnlessItSaysOnOrOff() {
        assertEquals("21°", toggleDetail(toggle("21°")))
        assertNull(toggleDetail(toggle(null)))
        assertNull(toggleDetail(toggle("On")))
        assertNull(toggleDetail(toggle("OFF")))
    }

    /** The rows say themselves: the card says only its name, its note and its footer. */
    @Test
    fun theCardSaysOnlyWhatItsRowsDoNot() {
        assertEquals("", pageTogglesWords(null, WidgetSpec.Toggles(WidgetBase(), listOf(toggle(null)))))
        assertEquals("Home", pageTogglesWords("Home", WidgetSpec.Toggles(WidgetBase(), listOf(toggle(null)))))
        assertEquals("Home: Hub", pageTogglesWords("Home", WidgetSpec.Toggles(WidgetBase(footer = "Hub"), listOf(toggle(null)))))
    }
}
