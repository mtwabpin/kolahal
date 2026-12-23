// LAST_UPDATED: [2026-12-23 Wed 15:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which shader's card a tap opens over the whole screen, and where its scene is on the way ([FullScene]). */
class FullSceneTest {
    @Test
    fun aTapOpensOnlyASceneThatIsDrawn() {
        val full = FullScene()
        assertFalse(full.opens(own = null))
        full.show()
        assertFalse(full.open)
        full.drawn(true)
        assertTrue(full.opens(own = null))
        full.show()
        assertTrue(full.open)
    }

    @Test
    fun aCardsOwnTapStays() {
        val full = FullScene().apply { drawn(true) }
        assertFalse(full.opens(WidgetTap(args = "list")))
        assertFalse(full.opens(WidgetTap(url = "https://example.org")))
    }

    /** The next page's shader doesn't compile, or was turned off. */
    @Test
    fun aSceneThatGoesClosesIt() {
        val full = FullScene().apply { drawn(true) }
        full.show()
        full.closing = true
        full.drawn(false)
        assertFalse(full.open)
        assertFalse(full.closing)
    }

    /** The card is placed on the screen, and so is the window: beside another app it starts further right. */
    @Test
    fun itGrowsFromTheCardToTheWindow() {
        val card = Rect(516f, 300f, 984f, 700f)
        val origin = Offset(500f, 0f)
        val room = Size(500f, 1000f)
        assertEquals(Rect(16f, 300f, 484f, 700f), FullScene.between(card, origin, room, 0f))
        assertEquals(Rect(8f, 150f, 492f, 850f), FullScene.between(card, origin, room, 0.5f))
        assertEquals(Rect(0f, 0f, 500f, 1000f), FullScene.between(card, origin, room, 1f))
        assertEquals(Rect(0f, 0f, 500f, 1000f), FullScene.between(null, origin, room, 0f))
    }
}
