// LAST_UPDATED: [2026-12-17 Thu 10:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A Plain text card's text gets smaller to fit before it is cut ([FittedLines]), as the other
 * looks' texts do: a quote of a hundred characters is whole on a 2x2 card, where it was cut after
 * four lines.
 */
@RunWith(AndroidJUnit4::class)
class LongTextCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aLongQuoteIsWholeOnALargeCard() {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalWidgetLook provides WidgetLook.PLAIN) {
                        // A 2x2 card on a phone 384 dp wide.
                        Box(Modifier.width(172.dp)) {
                            WidgetCard(
                                title = "Quote of the day",
                                height = 184.dp,
                                spec = WidgetSpec.Text(WidgetBase(title = "Quote of the day", icon = "quote"), QUOTE, caption = "Anonymous"),
                                note = null,
                                description = ""
                            )
                        }
                    }
                }
            }
        }
        val results = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText(QUOTE, useUnmergedTree = true).fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        val laid = results.single()
        assertFalse("the quote is cut", laid.isLineEllipsized(laid.lineCount - 1))
        assertFalse("the quote overflows", laid.hasVisualOverflow)
    }

    private companion object {
        const val QUOTE = "The best way to predict the future is to create it, and the way to create it is to start today."
    }
}
