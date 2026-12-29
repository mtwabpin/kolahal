// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The cursor of a text field shows all the time: each blink would draw the page again, and a shader over it. */
class SteadyCursorTest {
    @get:Rule
    val compose = createComposeRule()

    private fun steady(theme: @Composable (@Composable () -> Unit) -> Unit) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            theme {
                Box(Modifier.size(120.dp, 48.dp).background(Color.Black)) {
                    BasicTextField("", {}, Modifier.testTag("field").size(120.dp, 48.dp), cursorBrush = SolidColor(Color.Red))
                }
            }
        }
        compose.onNodeWithTag("field").requestFocus()
        compose.mainClock.advanceTimeBy(100)
        // A blinking one is off for half of each second.
        repeat(12) { i ->
            val pixels = compose.onNodeWithTag("field").captureToImage().toPixelMap()
            assertTrue("no cursor after ${i * 130} ms", (0 until pixels.height).any { y -> (0 until 12).any { x -> pixels[x, y].red > 0.5f } })
            compose.mainClock.advanceTimeBy(130)
        }
    }

    @Test
    fun onHome() = steady { KolahalTheme(it) }

    @Test
    fun onAPage() = steady { GuiTheme(it) }
}
