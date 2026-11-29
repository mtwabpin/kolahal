package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.os.SystemClock
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

/**
 * The bars of a test's window, hidden and shown as home's window does it ([hideBars]): for the tests
 * that home stays put while they hide and show ([BarRoom]). Call [Watch] in the content.
 */
class WindowBars(private val compose: ComposeTestRule) {
    private var view: View? = null

    /** Gives this the view the content is drawn in. */
    @Composable
    fun Watch() {
        val v = LocalView.current
        SideEffect { view = v }
    }

    private val status = WindowInsetsCompat.Type.statusBars()
    private val nav = WindowInsetsCompat.Type.navigationBars()
    private val ime = WindowInsetsCompat.Type.ime()

    /** Whether the window's bars of [type] show; null before it is laid out. */
    private fun shows(type: Int): Boolean? = view?.let { ViewCompat.getRootWindowInsets(it)?.isVisible(type) }

    private fun window() = (checkNotNull(view) { "Watch() wasn't called" }.context as Activity).window

    /** Hides [bars] and shows the others, and waits until the window has them so and home had time to follow. */
    fun set(bars: HiddenBars) {
        compose.waitForIdle()
        compose.runOnUiThread { window().hideBars(bars) }
        compose.waitUntil(5_000) { shows(status) == !bars.status && shows(nav) == !bars.navigation }
        settle()
    }

    /** Puts the keyboard away: the test's home focuses the prompt, and the keyboard would move it. */
    fun keyboardDown() {
        compose.waitForIdle()
        compose.runOnUiThread { WindowCompat.getInsetsController(window(), checkNotNull(view)).hide(ime) }
        compose.waitUntil(5_000) { shows(ime) == false }
        settle()
    }

    /** Lets half a second of real time go by with frames running: the bars' animation ends in it. */
    private fun settle() {
        val until = SystemClock.uptimeMillis() + 500
        compose.waitUntil(5_500) { SystemClock.uptimeMillis() >= until }
        compose.waitForIdle()
    }
}
