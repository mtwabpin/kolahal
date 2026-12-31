// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Words that have a line of their own on a card are drawn whole at Android's largest font size. */
@RunWith(AndroidJUnit4::class)
class CardFontScaleTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Card(val title: String, val spec: WidgetSpec, val look: WidgetLook, val width: Dp, val height: Dp)

    private fun show(font: Float, vararg cards: Card) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        for (card in cards) CompositionLocalProvider(LocalWidgetLook provides card.look) {
                            Box(Modifier.width(card.width)) {
                                WidgetCard(
                                    title = card.title,
                                    height = card.height,
                                    spec = card.spec,
                                    note = null,
                                    description = card.title,
                                    onTap = {},
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    /** The text [words] is on a card, and its line is not cut at the bottom. On a narrow card it may still end in "…". */
    private fun whole(words: String) {
        fun nodes() = compose.onAllNodes(hasText(words) and SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult), useUnmergedTree = true)
            .fetchSemanticsNodes()
        compose.waitFor("no card has \"$words\"") { nodes().isNotEmpty() }
        for (node in nodes()) {
            val laid = mutableListOf<TextLayoutResult>()
            node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(laid)
            assertTrue("\"$words\" has no layout", laid.isNotEmpty())
            val room = laid[0].size.height
            val line = laid[0].multiParagraph.height
            assertTrue("\"$words\" is cut: $room px for a line of $line", room >= line)
        }
    }

    private fun button(label: String) = WidgetSpec.Button(label, WidgetTap(args = label), icon = "home")

    /**
     * The label under a button and under a switch of the Shape look, the name of a choice and of Shape's list, who said a
     * quote on a wide Split card, and the label under a ring.
     */
    @Test
    fun theLargestTextIsNotCut() {
        show(
            2f,
            Card("Buttons", WidgetSpec.Buttons(WidgetBase(title = "Buttons"), listOf(button("Jog"), button("Yoga"))), WidgetLook.SHAPE, 320.dp, 200.dp),
            Card(
                "Switches",
                WidgetSpec.Toggles(WidgetBase(title = "Switches"), listOf("Lamp", "Plug").map { WidgetSpec.Toggle(it, true, WidgetTap(args = it), icon = "home") }),
                WidgetLook.SHAPE, 180.dp, 130.dp
            ),
            Card(
                "Heating",
                WidgetSpec.Choice(WidgetBase(title = "Heating"), listOf("Off", "Eco").map { WidgetSpec.Option(it, WidgetTap(args = it)) }, 1),
                WidgetLook.PLAIN, 320.dp, 200.dp
            ),
            Card("Groceries", WidgetSpec.Rows(WidgetBase(title = "Groceries"), listOf(WidgetSpec.Row("Milk"))), WidgetLook.SHAPE, 320.dp, 200.dp),
            Card("Quote", WidgetSpec.Text(WidgetBase(title = "Quote"), "Less is more", caption = "Peggy"), WidgetLook.SPLIT, 320.dp, 130.dp),
            Card("Disk", WidgetSpec.Progress(WidgetBase(title = "Disk"), 0.4f, label = "gigabytes"), WidgetLook.PLAIN, 200.dp, 200.dp),
        )
        listOf("Jog", "Yoga", "Lamp", "Plug", "Heating", "Groceries", "Peggy", "gigabytes").forEach(::whole)
    }

    /** Large text costs a tall, narrow card none of its buttons: where a label has no room it goes, and a screen reader still hears it. */
    @Test
    fun largeTextKeepsEveryButton() {
        val names = listOf("One", "Two", "Three", "Four", "Five")
        show(2f, Card("Buttons", WidgetSpec.Buttons(WidgetBase(title = "Buttons"), names.map(::button)), WidgetLook.SHAPE, 88.dp, 376.dp))
        for (name in names) compose.waitFor("no button is called $name") {
            compose.onAllNodes((hasText(name) or hasContentDescription(name)) and SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }
}
