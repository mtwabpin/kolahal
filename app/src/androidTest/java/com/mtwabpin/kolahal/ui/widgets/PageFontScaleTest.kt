// LAST_UPDATED: [2026-12-12 Sat 09:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A chart on a plugin's page at the largest font size: its card grows with its words ([pageChartDp]). */
@RunWith(AndroidJUnit4::class)
class PageFontScaleTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val chart = WidgetSpec.Chart(
        WidgetBase(),
        listOf(3f, 5f, 4f, 6f),
        style = "bars",
        label = "The last 30 days",
        labels = listOf("Mon", "Tue", "Wed", "Thu"),
    )

    private var scale by mutableFloatStateOf(1f)
    private var dp = 0

    /** The chart's height at font scale [at]. */
    private fun heightAt(at: Float): Int {
        scale = at
        compose.waitForIdle()
        return dp
    }

    @Before
    fun setUp() {
        compose.setContent {
            val base = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(base.density, scale)) {
                KolahalTheme { dp = pageChartDp(chart, WidgetSizes.pageHeightDp(WidgetSize.S4X2)) }
            }
        }
    }

    /** At the usual size a 4x2 chart is its size's height; at twice the font its words' lines add their growth. */
    @Test
    fun aChartGrowsWithTheFont() {
        val size = WidgetSizes.pageHeightDp(WidgetSize.S4X2)
        assertEquals(size, heightAt(1f))
        val large = heightAt(2f)
        assertTrue("a 4x2 chart at twice the font is $large dp", large > size + 24)
    }
}
