// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

/** The size of a picture that shows whole as its whole widget, with its card hidden ([wholeSize]). */
class WholePictureTest {
    @Test
    fun aPictureIsAsLargeAsFits() {
        val place = IntSize(960, 600)
        assertEquals(IntSize(960, 320), wholeSize(IntSize(300, 100), place))
        assertEquals(IntSize(200, 600), wholeSize(IntSize(100, 300), place))
        assertEquals(place, wholeSize(IntSize(1920, 1200), place))
    }

    /** A line of a picture is still drawn, and one with no size takes the place. */
    @Test
    fun aPictureIsNeverNothing() {
        assertEquals(IntSize(960, 1), wholeSize(IntSize(5000, 1), IntSize(960, 600)))
        assertEquals(IntSize(960, 600), wholeSize(IntSize(0, 0), IntSize(960, 600)))
    }
}
