// LAST_UPDATED: [2026-12-24 Thu 15:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Which of a chart's bars are drawn in full color: the last one, or with `highlight = false` none but the marked one. */
@RunWith(AndroidJUnit4::class)
class ChartHighlightTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var highlight by mutableStateOf(true)
    private var shown by mutableStateOf(ChartMarks.Shown.NONE)

    /** The bars, from 0, whose middle is in the chart's own color: red on black, a lighter bar being a darker red. */
    private fun full(): List<Int> {
        val pixels = compose.onNodeWithTag("plot").captureToImage().toPixelMap()
        return (0..3).filter { pixels[pixels.width * (2 * it + 1) / 8, pixels.height * 3 / 4].red > 0.9f }
    }

    @Test
    fun theLastBarStandsOutUnlessTheChartSaysNot() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Box(Modifier.size(200.dp, 100.dp).background(Color.Black).testTag("plot")) {
                        Plot(listOf(4f, 4f, 4f, 4f), bars = true, min = 0f, max = null, Color.Red, Modifier.fillMaxSize(), shown = shown, highlight = highlight)
                    }
                }
            }
        }
        assertEquals(listOf(3), full())
        compose.runOnIdle { highlight = false }
        assertEquals(listOf(0, 1, 2, 3), full())
        compose.runOnIdle { shown = ChartMarks.Shown(listOf(WidgetSpec.ChartMark(2))) }
        assertEquals(listOf(1), full())
        compose.runOnIdle { highlight = true }
        assertEquals(listOf(1, 3), full())
    }
}
