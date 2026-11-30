package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

/** A swiped line lifts with the distance, and its action's shape grows, then turns past a third. */
class LineLiftTest {
    @Test
    fun aLineLiftsWithTheDistanceEitherWay() {
        assertEquals(0f, LineLift.lift(0f, 48f), 0f)
        assertEquals(0.5f, LineLift.lift(24f, 48f), 1e-6f)
        assertEquals(0.5f, LineLift.lift(-24f, 48f), 1e-6f)
        assertEquals(1f, LineLift.lift(300f, 48f), 0f)
        assertEquals(1f, LineLift.lift(-300f, 48f), 0f)
    }

    @Test
    fun theShapeStartsSmallAndIsFullAtAThird() {
        assertEquals(0.4f, LineLift.grown(0f, 120f), 1e-6f)
        assertEquals(0.7f, LineLift.grown(60f, 120f), 1e-6f)
        assertEquals(1f, LineLift.grown(-120f, 120f), 1e-6f)
        assertEquals(1f, LineLift.grown(500f, 120f), 0f)
    }

    @Test
    fun theShapeTurnsOnlyPastAThird() {
        assertEquals(0f, LineLift.turned(119f, 120f, 30f), 0f)
        assertEquals("at a third, letting go does nothing yet", 0f, LineLift.turned(120f, 120f, 30f), 0f)
        assertEquals(0.5f, LineLift.turned(135f, 120f, 30f), 1e-6f)
        assertEquals(0.5f, LineLift.turned(-135f, 120f, 30f), 1e-6f)
        assertEquals(1f, LineLift.turned(400f, 120f, 30f), 0f)
    }
}
