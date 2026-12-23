// LAST_UPDATED: [2026-12-23 Wed 19:23]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The card a crash report names ([DrawnCard]). */
class DrawnCardTest {
    @After
    fun tearDown() {
        DrawnCard.now = null
    }

    @Test
    fun aCardThatIsDrawnLeavesNothingAndOneThatThrowsLeavesItsName() {
        assertEquals(7, DrawnCard.during("the widget a") { 7.also { assertEquals("the widget a", DrawnCard.now) } })
        assertNull(DrawnCard.now)
        runCatching { DrawnCard.during("the widget b") { error("a height below 0") } }
        assertEquals("the widget b", DrawnCard.now)
    }

    /** An app's widget may be of the private space, which hides its apps: the report doesn't name it. */
    @Test
    fun onlyAWidgetKolahalDrawsIsNamed() {
        fun placed(provider: String) = PlacedWidget(null, provider, 0L, 200, 0)
        assertEquals("the widget weather", DrawnCard.nameOf(placed(WidgetSource.script("weather"))))
        assertEquals("the widget Todos", DrawnCard.nameOf(placed(WidgetSource.builtin(WidgetSource.TODOS))))
        assertEquals("another app's widget", DrawnCard.nameOf(placed("org.example.bank/.Balance")))
    }
}
