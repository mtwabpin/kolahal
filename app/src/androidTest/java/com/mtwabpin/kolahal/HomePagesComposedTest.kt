// LAST_UPDATED: [2026-12-11 Fri 13:43]
// REVIEWED: no
package com.mtwabpin.kolahal

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * Home's first frame has only the page it opens on ([rememberPagesComposed]); the other pages come a
 * frame at a time after it, nearest first, and a page once there stays.
 */
@RunWith(AndroidJUnit4::class)
class HomePagesComposedTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun theFirstFrameHasOnlyTheStartPage() {
        // The frame each page's content was first composed in, and the pages whose content went away.
        val frame = AtomicInteger(0)
        val firstIn = ConcurrentHashMap<Int, Int>()
        val gone = ConcurrentHashMap.newKeySet<Int>()
        var start by mutableIntStateOf(1)
        compose.mainClock.autoAdvance = false
        try {
            compose.setContent {
                val composed = rememberPagesComposed(count = 5, start = start)
                repeat(5) { page ->
                    if (composed(page)) key(page) {
                        DisposableEffect(Unit) {
                            firstIn.putIfAbsent(page, frame.get())
                            onDispose { gone += page }
                        }
                    }
                }
            }
            compose.waitForIdle()
            assertEquals("composed in the first frame", mapOf(1 to 0), firstIn.toMap())
            // Home moving to another page doesn't take the start page's content away.
            compose.runOnUiThread { start = 4 }
            while (firstIn.size < 5 && frame.get() < 30) {
                frame.incrementAndGet()
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        val at = firstIn.toMap()
        assertEquals("every page comes: $at", 5, at.size)
        assertTrue("the next ones come after the first frame, together: $at", at.getValue(0) > 0 && at[0] == at[2])
        assertTrue("one step further a frame at a time: $at", at.getValue(2) < at.getValue(3) && at.getValue(3) < at.getValue(4))
        assertTrue("content taken away: $gone", gone.isEmpty())
    }

    /**
     * Home drawn under Arrange widgets as it comes back: only the start page, until Arrange has gone;
     * then the others come as usual.
     */
    @Test
    fun whileHeldOnlyTheStartPageComes() {
        val shown = ConcurrentHashMap.newKeySet<Int>()
        var held by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        try {
            compose.setContent {
                val composed = rememberPagesComposed(count = 3, start = 0, held = { held })
                repeat(3) { page ->
                    if (composed(page)) key(page) {
                        DisposableEffect(Unit) {
                            shown += page
                            onDispose { }
                        }
                    }
                }
            }
            repeat(10) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
            assertEquals("held: $shown", setOf(0), shown.toSet())
            compose.runOnUiThread { held = false }
            repeat(10) {
                compose.mainClock.advanceTimeByFrame()
                compose.waitForIdle()
            }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        assertEquals(setOf(0, 1, 2), shown.toSet())
    }
}
