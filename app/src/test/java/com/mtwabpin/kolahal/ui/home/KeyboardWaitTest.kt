// LAST_UPDATED: [2026-12-25 Fri 13:36]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.ui.platform.SoftwareKeyboardController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The keyboard that waits for the second tap of a double tap on the prompt ([KeyboardWait]). */
class KeyboardWaitTest {
    private val calls = ArrayList<String>()
    private val keyboard = object : SoftwareKeyboardController {
        override fun show() { calls += "show" }
        override fun hide() { calls += "hide" }
    }

    private fun test(body: suspend CoroutineScope.(KeyboardWait) -> Unit) = runBlocking { body(KeyboardWait(this) { keyboard }) }

    @Test
    fun withNothingToWaitForItIsTheKeyboard() = test { wait ->
        wait.show()
        wait.hide()
        assertEquals(listOf("show", "hide"), calls)
        assertTrue(wait.comesUp())
        // Nothing waits, so nothing ends.
        wait.end(show = true)
        assertEquals(2, calls.size)
    }

    @Test
    fun oneTapBringsItUpOnceNoSecondOneCanCome() = test { wait ->
        wait.firstTap(30)
        wait.show()
        wait.show()
        val starts = async { wait.comesUp() }
        yield()
        assertEquals(emptyList<String>(), calls)
        assertFalse(starts.isCompleted)
        assertTrue(starts.await())
        assertEquals(listOf("show"), calls)
        assertFalse(wait.isWaiting)
    }

    @Test
    fun aDoubleTapLeavesItDown() = test { wait ->
        wait.firstTap(10_000)
        wait.show()
        val starts = async { wait.comesUp() }
        yield()
        wait.pressed(10_000)
        wait.doubleTap()
        // The field gets the same touch a moment later, and asks again.
        wait.show()
        assertFalse(starts.await())
        assertEquals(emptyList<String>(), calls)
        // The next tap's keyboard comes up.
        wait.show()
        assertEquals(listOf("show"), calls)
        assertTrue(wait.comesUp())
    }

    /** The finger is down again when the time for a second tap is over: what it does decides, and a long press brings it up. */
    @Test
    fun aSecondPressIsWaitedFor() = test { wait ->
        wait.firstTap(20)
        wait.show()
        wait.pressed(120)
        delay(50)
        assertTrue(wait.isWaiting)
        assertEquals(emptyList<String>(), calls)
        assertTrue(wait.comesUp())
        assertEquals(listOf("show"), calls)
    }

    @Test
    fun hiddenDuringTheWaitItStaysDown() = test { wait ->
        wait.firstTap(10_000)
        wait.show()
        wait.hide()
        assertFalse(wait.isWaiting)
        assertEquals(listOf("hide"), calls)
        // Nobody asked for it: the wait brings up nothing.
        wait.firstTap(10)
        delay(40)
        assertEquals(listOf("hide"), calls)
    }
}
