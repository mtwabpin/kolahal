// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.MAX_LAYOUT_PX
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

    /** A text of 2,000 lines on a dense screen with a large font is taller than Compose can lay out: its card shows all the same. */
    @Test
    fun aCardTallerThanCanBeLaidOutShows() {
        val spec = WidgetSpec.Text(WidgetBase(), "a" + "\n".repeat(1_998) + "b")
        var px = 0f
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(4f, 2f), LocalOnPage provides true) {
                KolahalTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        val dp = pageTextDp(spec, 328)
                        px = dp * 4f
                        WidgetCard("", dp.dp, spec, note = null, description = "two letters", modifier = Modifier.testTag("card"))
                    }
                }
            }
        }
        assertTrue("the text is only $px px tall", px > 262_142)
        val card = compose.onNodeWithTag("card").fetchSemanticsNode().size.height
        assertTrue("the card is $card px tall", card in 200_000..MAX_LAYOUT_PX)
    }
}
