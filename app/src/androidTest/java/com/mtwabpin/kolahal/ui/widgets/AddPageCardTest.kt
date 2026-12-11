// LAST_UPDATED: [2026-12-11 Fri 23:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The Add page card in Arrange widgets reads how far it is in the frame's place while it is laid out:
 * only the card reads the value, and the + and the words follow it.
 */
@RunWith(AndroidJUnit4::class)
class AddPageCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val centered = mutableFloatStateOf(0f)

    // A card 300 dp wide after the frame, with 60 dp of it peeking.
    private fun show() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Box(Modifier.size(300.dp, 400.dp)) {
                        AddPageCard(centered = { centered.floatValue }, peek = 60.dp, onAdd = {}, side = 1)
                    }
                }
            }
        }
    }

    /** The words' middle and top, in dp: the words sit centered under the +, so their middle is the +'s. */
    private fun words(at: Float): Pair<Float, Float> {
        centered.floatValue = at
        compose.waitForIdle()
        val bounds = compose.onNodeWithText("Add page", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        return with(compose.density) { ((bounds.left + bounds.right) / 2).toDp().value to bounds.top.toDp().value }
    }

    @Test
    fun theCardFollowsHowFarItIsIn() {
        show()
        // At the side: the + in the middle of the 60 dp that peek, at the card's start.
        val (side, _) = words(0f)
        assertEquals("the + at the side", 30f, side, 1.5f)
        // Halfway: the column is 30 dp wide, half way from the start to the middle.
        val (half, halfTop) = words(0.5f)
        assertEquals("the + halfway", 82.5f, half, 1.5f)
        // In the frame's place: the + in the middle, and the words have come in under it, so it rose.
        val (middle, top) = words(1f)
        assertEquals("the + in the middle", 150f, middle, 1.5f)
        assertTrue("the words came in: $top, from $halfTop", top < halfTop - 4f)
    }
}
