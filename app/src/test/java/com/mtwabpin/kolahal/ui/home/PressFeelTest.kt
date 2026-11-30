package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A held row shrinks only a little, and a swiped line ticks exactly where letting go starts to act. */
class PressFeelTest {
    @Test
    fun aHeldRowShrinksToItsScaleAndNoFurther() {
        assertEquals(1f, PressFeel.scale(0f), 0f)
        assertEquals(0.99f, PressFeel.scale(0.5f), 1e-6f)
        assertEquals(PressFeel.SCALE, PressFeel.scale(1f), 1e-6f)
        // A spring past its end doesn't shrink it more, or grow it past its size coming back.
        assertEquals(PressFeel.SCALE, PressFeel.scale(1.2f), 1e-6f)
        assertEquals(1f, PressFeel.scale(-0.1f), 0f)
    }

    /** The same rule as letting go: past a third of the width acts, a third exactly doesn't. */
    @Test
    fun aLineActsPastAThirdEitherWay() {
        assertFalse(PressFeel.acts(0f, 300))
        assertFalse(PressFeel.acts(100f, 300))
        assertTrue(PressFeel.acts(101f, 300))
        assertTrue(PressFeel.acts(-101f, 300))
        assertFalse("not laid out yet", PressFeel.acts(50f, 0))
    }
}
