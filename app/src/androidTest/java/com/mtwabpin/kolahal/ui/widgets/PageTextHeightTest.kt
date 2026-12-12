// LAST_UPDATED: [2026-12-12 Sat 09:26]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A text card on a plugin's page is as tall as its lines ([pageTextDp]), whatever its size. */
@RunWith(AndroidJUnit4::class)
class PageTextHeightTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** One line on a 4x1 card, 328 dp wide: the card is as low as the line and its edges, under the 4x1's 88 dp. */
    @Test
    fun aLineOfTextIsACardAsLowAsTheLine() {
        var dp = 0
        var line = 0
        compose.setContent {
            KolahalTheme {
                dp = pageTextDp(WidgetSpec.Text(WidgetBase(), "No place yet: tap Place"), 328)
                line = linesDp(MaterialTheme.typography.bodyLarge)
            }
        }
        compose.waitForIdle()
        val size = WidgetSizes.pageHeightDp(WidgetSize.S4X1)
        assertTrue("a line of text is a card $dp dp tall", dp < size)
        assertTrue("it holds its line: $dp dp for a line of $line", dp >= line + 28)
    }
}
