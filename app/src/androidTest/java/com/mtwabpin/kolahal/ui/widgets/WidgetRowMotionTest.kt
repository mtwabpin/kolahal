// LAST_UPDATED: [2026-12-11 Fri 16:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId
import kotlin.math.abs

/** A list card's rows are kept by what they show: when one goes, the others slide to their new places. */
@RunWith(AndroidJUnit4::class)
class WidgetRowMotionTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private fun todos(vararg titles: String) =
        WidgetSpec.Rows(WidgetBase(title = "Todos"), titles.map { WidgetSpec.Row(it) })

    private var spec by mutableStateOf(todos("Buy milk", "Call the bank", "Renew the passport"))

    // Drawn with Android's animations on, so the rows take their first places with them on.
    private fun show() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetLook provides WidgetLook.PLAIN) {
                        Box(Modifier.width(395.dp)) {
                            WidgetCard(
                                title = "Todos",
                                height = 193.dp,
                                spec = spec,
                                note = null,
                                description = WidgetWords.description("Todos", spec, 0L, ZoneId.systemDefault())
                            )
                        }
                    }
                }
            }
        }
    }

    private fun top(text: String) = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.top

    @Test
    fun aRowTickedOffLetsTheOthersSlideUp() = withAnimations {
        show()
        compose.waitForIdle()
        val first = top("Buy milk")
        val second = top("Call the bank")
        assertTrue("the second row is under the first", second > first + 10f)
        compose.mainClock.autoAdvance = false
        spec = todos("Call the bank", "Renew the passport")
        compose.mainClock.advanceTimeByFrame()
        // The frame the first row goes, the next is still drawn where it was (its words a little lower,
        // as the two rows left share the card's height), on its way up.
        val during = top("Call the bank")
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = top("Call the bank")
        val step = second - first
        assertTrue("it ends in the first row's place: $after, from $first", abs(after - first) < step / 2)
        assertTrue("it starts where it was: $during, from $second to $after", during - after > step / 2)
    }
}
