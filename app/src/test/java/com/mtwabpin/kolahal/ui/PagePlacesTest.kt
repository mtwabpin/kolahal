// LAST_UPDATED: [2026-12-25 Fri 00:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScreenMove
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Test

/** Where the pages of the pages' window are drawn ([PagePlaces]). */
class PagePlacesTest {
    /** The tab a swipe goes to stays in the place of the one before, so the page goes on from under the finger. */
    @Test
    fun aSwipeKeepsThePlace() {
        val places = PagePlaces(Screen.SETTINGS)
        val place = places.at(Screen.SETTINGS, ScreenMove.OPEN)
        places.drawn(place)
        assertSame(place, places.at(Screen.SCRIPTS, ScreenMove.NEXT_TAB))
        assertEquals(Screen.SCRIPTS, place.screen)
        assertSame(place, places.at(Screen.SETTINGS, ScreenMove.TAB_BEFORE))
        assertEquals(Screen.SETTINGS, place.screen)
    }

    /** A tap on the bar, a page opened and Back each have a place of their own, for the way one gives way to the other. */
    @Test
    fun anotherMoveHasAPlaceOfItsOwn() {
        val places = PagePlaces(Screen.SETTINGS)
        val settings = places.at(Screen.SETTINGS, ScreenMove.OPEN)
        places.drawn(settings)
        val shaders = places.at(Screen.SHADERS, ScreenMove.TAB)
        assertNotSame(settings, shaders)
        assertEquals("the one going out stays as it is", Screen.SETTINGS, settings.screen)
        places.drawn(shaders)
        places.gone(settings)
        // The gear: Settings over the tab, then Back.
        val category = places.at(Screen.SETTINGS, ScreenMove.OPEN)
        assertNotSame(settings, category)
        places.drawn(category)
        places.gone(shaders)
        assertNotSame(shaders, places.at(Screen.SHADERS, ScreenMove.BACK))
    }

    /** Back to a page that is still going out: in its own place, so no screen is drawn twice. */
    @Test
    fun aPageStillGoingOutComesBackInItsPlace() {
        val places = PagePlaces(Screen.SETTINGS)
        val settings = places.at(Screen.SETTINGS, ScreenMove.OPEN)
        places.drawn(settings)
        val scripts = places.at(Screen.SCRIPTS, ScreenMove.TAB)
        places.drawn(scripts)
        assertSame(settings, places.at(Screen.SETTINGS, ScreenMove.TAB))
        // A swipe that comes while two are drawn finds the page that is there, too.
        assertSame(scripts, places.at(Screen.SCRIPTS, ScreenMove.NEXT_TAB))
        assertEquals(Screen.SETTINGS, settings.screen)
    }
}
