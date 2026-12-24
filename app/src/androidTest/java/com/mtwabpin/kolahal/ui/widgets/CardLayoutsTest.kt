// LAST_UPDATED: [2026-12-24 Thu 14:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import com.mtwabpin.kolahal.withLab
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZoneId

/** Lab's Card layouts ([Lab.Feature.CARD_LAYOUTS]): without them a card is drawn as it was, and one on the screen follows the switch. */
@RunWith(AndroidJUnit4::class)
class CardLayoutsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** [spec]'s card in [look], [width] by [height]. */
    private fun show(spec: WidgetSpec, look: WidgetLook, width: Dp, height: Dp) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetLook provides look) {
                    Box(Modifier.width(width)) {
                        WidgetCard(
                            title = "card",
                            height = height,
                            spec = spec,
                            note = null,
                            description = WidgetWords.description(spec.base.title, spec, 0L, ZoneId.systemDefault()),
                        )
                    }
                }
            }
        }
    }

    /** Every text the card draws, each as its own. */
    private fun texts(): List<String> = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    private fun drawsMore() = texts().any { it.startsWith("+") && it.endsWith(" more") }

    /** Five events on a low card: how many are left out is said with the switch on alone. */
    @Test
    fun aLowAgendaSaysMoreWithTheSwitchOnly() {
        val day = 86_400L
        val from = System.currentTimeMillis() / 1000 + day
        val events = (0 until 5).map { WidgetSpec.Event("Event $it", from + it * day / 24, allDay = true) }
        show(WidgetSpec.Agenda(WidgetBase(title = "Calendar"), events), WidgetLook.BOLD, 360.dp, 88.dp)
        compose.waitFor("the card has no event, it draws ${texts()}") { texts().any { "Event 0" in it } }
        assertFalse("${texts()}", drawsMore())
        withLab(Lab.Feature.CARD_LAYOUTS) { compose.waitFor("no \"+3 more\" in ${texts()}") { drawsMore() } }
        compose.waitFor("\"+3 more\" is still there with the switch off: ${texts()}") { !drawsMore() }
    }

    /**
     * Two switches in the Shape look at 2x1, their labels under them: the state is a word under the label with the switch
     * on alone. The word is only drawn, as a screen reader hears the state from the switch itself, so what shows here is
     * the label, higher by half the word's line.
     */
    @Test
    fun aNarrowShapeSwitchSaysItsStateWithTheSwitchOnly() {
        val items = listOf(true, false).map { WidgetSpec.Toggle(if (it) "Lamp" else "Fan", it, WidgetTap(args = if (it) "lamp" else "fan"), icon = "home") }
        show(WidgetSpec.Toggles(WidgetBase(title = "Home"), items), WidgetLook.SHAPE, 180.dp, 100.dp)
        compose.waitFor("the card has no switch, it draws ${texts()}") { "Lamp" in texts() }
        fun label() = compose.onNodeWithText("Lamp", useUnmergedTree = true).getUnclippedBoundsInRoot().top
        val plain = label()
        withLab(Lab.Feature.CARD_LAYOUTS) { compose.waitFor("no room for the state: the label is at ${label()}, it was at $plain") { label() < plain - 4.dp } }
        compose.waitFor("the state is still there with the switch off: the label is at ${label()}, not $plain") { label() == plain }
    }
}
