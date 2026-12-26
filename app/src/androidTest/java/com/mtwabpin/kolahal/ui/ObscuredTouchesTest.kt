// LAST_UPDATED: [2026-12-26 Sat 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** [IgnoreObscuredTouches]: a tap through another app's window over this one does nothing, and any other does. */
@RunWith(AndroidJUnit4::class)
class ObscuredTouchesTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aTapThroughAnotherWindowDoesNothing() {
        var taps = 0
        compose.setContent {
            IgnoreObscuredTouches()
            Box(Modifier.fillMaxSize().clickable { taps++ })
        }
        compose.waitForIdle()
        tap(MotionEvent.FLAG_WINDOW_IS_OBSCURED)
        compose.runOnIdle { assertEquals(0, taps) }
        tap(0)
        compose.runOnIdle { assertEquals(1, taps) }
    }

    /** A tap in the middle of the window, as Android hands it over, with [flags]. */
    private fun tap(flags: Int) = compose.runOnUiThread {
        val window = compose.activity.window.decorView
        val down = SystemClock.uptimeMillis()
        val finger = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val at = arrayOf(MotionEvent.PointerCoords().apply { x = window.width / 2f; y = window.height / 2f; pressure = 1f; size = 1f })
        for ((i, action) in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).withIndex()) {
            val event = MotionEvent.obtain(down, down + i * 50, action, 1, finger, at, 0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, flags)
            window.dispatchTouchEvent(event)
            event.recycle()
        }
    }
}
