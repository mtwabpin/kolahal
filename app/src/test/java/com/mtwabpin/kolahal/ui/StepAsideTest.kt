// LAST_UPDATED: [2026-12-24 Thu 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.runtime.MonotonicFrameClock
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which parts of a panel show while one of its sliders is dragged ([StepAside]). */
class StepAsideTest {
    /** A frame each 16 ms, at once. */
    private val clock = object : MonotonicFrameClock {
        private var now = 0L
        override suspend fun <R> withFrameNanos(onFrame: (Long) -> R): R {
            now += 16_000_000
            return onFrame(now)
        }
    }

    private fun faded(aside: StepAside) = runBlocking { withContext(clock) { aside.fade() } }

    @Test
    fun onlyTheSliderUnderTheFingerStays() {
        val aside = StepAside()
        aside.hold("hour")
        faded(aside)
        assertEquals(listOf(1f, 0f, 0f), listOf("hour", "frame", null).map(aside::shown))
        // A second finger on another slider changes nothing.
        aside.hold("frame")
        aside.release("frame")
        assertEquals("hour", aside.held)
        aside.release("hour")
        assertEquals("on its own ground until the rest is back", "hour", aside.alone)
        faded(aside)
        assertNull(aside.alone)
        assertEquals(listOf(1f, 1f, 1f), listOf("hour", "frame", null).map(aside::shown))
    }

    /** With a screen reader on nothing goes, and turned on in the middle of a drag it brings the rest back. */
    @Test
    fun offNothingStepsAside() {
        val aside = StepAside()
        aside.hold("hour")
        aside.enabled = false
        assertNull(aside.held)
        aside.hold("hour")
        assertNull(aside.held)
        faded(aside)
        assertEquals(1f, aside.shown(null))
    }
}
