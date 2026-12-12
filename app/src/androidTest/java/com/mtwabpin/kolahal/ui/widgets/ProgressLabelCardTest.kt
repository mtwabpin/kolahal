// LAST_UPDATED: [2026-12-12 Sat 09:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A wide progress bar's text and label ([BarLine]): beside each other where they fit, else the label under the text. */
@RunWith(AndroidJUnit4::class)
class ProgressLabelCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val data = WidgetSpec.Progress(WidgetBase(), value = 2.9f, max = 15f, text = "2.9 of 15 GB", label = "On pace for 12.5 GB", style = "bar")

    private var width by mutableStateOf(360.dp)

    @Before
    fun setUp() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    Box(Modifier.width(width)) {
                        WidgetCard(title = "Data", height = 88.dp, spec = data, note = null, description = "")
                    }
                }
            }
        }
    }

    private fun bounds(text: String): Rect = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot

    private fun layout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single()
    }

    /** On a 4x1 card the label is whole beside the text; on a narrower one it is whole under it. */
    @Test
    fun theLabelIsWholeBesideOrUnderTheText() {
        assertFalse("the label is cut beside the text", layout("On pace for 12.5 GB").isLineEllipsized(0))
        assertTrue("the label is beside the text", bounds("On pace for 12.5 GB").left > bounds("2.9 of 15 GB").right)
        width = 200.dp
        compose.waitForIdle()
        assertFalse("the label is cut under the text", layout("On pace for 12.5 GB").isLineEllipsized(0))
        assertTrue("the label is under the text", bounds("On pace for 12.5 GB").top >= bounds("2.9 of 15 GB").bottom - 1f)
    }
}
