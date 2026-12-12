// LAST_UPDATED: [2026-12-12 Sat 16:47]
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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The rows of a list on a plugin's page ([RowList], [pageListDp]), measured as drawn on a page 379 dp
 * wide (a 411 dp phone's): one-line rows are one height in every list, whether they have a tap and a
 * trailing value or neither. All names and results are made up.
 */
@RunWith(AndroidJUnit4::class)
class PageListRowsTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private var shown by mutableStateOf<WidgetSpec.Rows?>(null)
    private var composed = false

    /** [spec]'s card on a page ([LocalOnPage]), as tall as the page makes it; a later call draws another in its place. */
    private fun show(spec: WidgetSpec.Rows) {
        if (composed) {
            compose.runOnIdle { shown = spec }
            compose.waitForIdle()
            return
        }
        shown = spec
        composed = true
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalOnPage provides true) {
                        shown?.let { card ->
                            Box(Modifier.width(WIDTH_DP.dp)) {
                                WidgetCard(
                                    title = card.base.title ?: "card",
                                    height = pageListDp(card, WIDTH_DP).dp,
                                    spec = card,
                                    note = null,
                                    description = "card",
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private val hasWords = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)

    /** The center line of the text [text], in pixels from the top. */
    private fun centerY(text: String): Float =
        compose.onNode(hasWords and hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.center.y

    /** From one row's title to the next's, in dp: a row's height and the gap under it. */
    private fun pitch(first: String, second: String): Float = (centerY(second) - centerY(first)) / compose.density.density

    /**
     * Live chess's two lists: its boards, which open a game and have a result at their end, and its
     * next round's pairings, which have neither. Their rows are one height, a tap row's.
     */
    @Test
    fun oneLineRowsAreOneHeightTapOrNone() {
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Other boards"),
                items = listOf(
                    WidgetSpec.Row("Giri – Keymer", trailing = "½–½", tap = WidgetTap(args = "game 2")),
                    WidgetSpec.Row("Niemann – Le", trailing = "0–1", tap = WidgetTap(args = "game 5")),
                ),
            )
        )
        val boards = pitch("Giri – Keymer", "Niemann – Le")
        show(
            WidgetSpec.Rows(
                WidgetBase(title = "Pairings"),
                items = listOf(WidgetSpec.Row("Keymer – Giri"), WidgetSpec.Row("Le – Niemann")),
            )
        )
        val pairings = pitch("Keymer – Giri", "Le – Niemann")
        assertEquals("a pairing's row ($pairings dp) and a board's ($boards dp)", boards, pairings, 0.5f)
        assertTrue("a pairing's row is $pairings dp with its gap", pairings >= TAP_ROW_DP + ROW_GAP_DP - 0.5f)
    }

    private companion object {
        const val WIDTH_DP = 379
    }
}
