// LAST_UPDATED: [2026-12-24 Thu 15:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetButton
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A deck as a 4×1 card draws it: what a tap turns to, its button, and a run that brings fewer cards. */
@RunWith(AndroidJUnit4::class)
class DeckCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val milk = WidgetSpec.DeckCard("Buy milk", text = "Due today", button = done(1))
    private val bank = WidgetSpec.DeckCard("Call the bank", text = "To-do", back = "Ask for a new card", button = done(2))
    private val gym = WidgetSpec.DeckCard("Gym", text = "Today 18:30")

    private var deck: WidgetSpec.Deck by mutableStateOf(deckOf(milk, bank, gym))

    /** What the card asked the script to run with. */
    private val runs = mutableListOf<String?>()

    /** Taps on the card itself. */
    private var cardTaps = 0

    private fun done(id: Int): WidgetButton = WidgetButton("check", WidgetTap(args = "done $id", label = "Mark as done"))

    private fun deckOf(vararg cards: WidgetSpec.DeckCard): WidgetSpec.Deck = WidgetSpec.Deck(WidgetBase(title = "Your day"), cards.toList())

    private fun show() = compose.setContent {
        KolahalTheme {
            GuiTheme {
                Box(Modifier.width(403.dp)) {
                    WidgetCard(
                        title = "Your day",
                        height = 94.dp,
                        spec = deck,
                        note = null,
                        description = "card",
                        onClick = { cardTaps++ },
                        onTap = { runs += it.args },
                    )
                }
            }
        }
    }

    private fun front(said: String) = compose.onNode(hasContentDescription(said))

    /** The card that shows, as a screen reader hears it, and what it hears a tap do. */
    private fun shows(said: String, tap: String) {
        val label = front(said).fetchSemanticsNode().config[SemanticsActions.OnClick].label
        assertEquals(said, tap, label)
    }

    /** A tap goes to the next card, or to the back first where there is one, and round to the first again, with no run. */
    @Test
    fun aTapTurnsToTheBackAndThenTheNext() {
        show()
        shows("Buy milk, Due today, 1 of 3", DECK_NEXT)
        front("Buy milk, Due today, 1 of 3").performClick()
        shows("Call the bank, To-do, 2 of 3", DECK_TURN)
        front("Call the bank, To-do, 2 of 3").performClick()
        shows("Ask for a new card, Call the bank, 2 of 3", DECK_NEXT)
        front("Ask for a new card, Call the bank, 2 of 3").performClick()
        shows("Gym, Today 18:30, 3 of 3", DECK_NEXT)
        // This one has no button.
        compose.onAllNodes(hasContentDescription("Mark as done")).assertCountEquals(0)
        front("Gym, Today 18:30, 3 of 3").performClick()
        shows("Buy milk, Due today, 1 of 3", DECK_NEXT)
        compose.runOnIdle {
            assertEquals(emptyList<String?>(), runs)
            assertEquals(0, cardTaps)
        }
    }

    /** The button acts on the card that shows, its back too, and doesn't turn it. */
    @Test
    fun theButtonActsOnTheCardThatShows() {
        show()
        front("Mark as done").performClick()
        shows("Buy milk, Due today, 1 of 3", DECK_NEXT)
        front("Buy milk, Due today, 1 of 3").performClick()
        front("Call the bank, To-do, 2 of 3").performClick()
        front("Mark as done").performClick()
        shows("Ask for a new card, Call the bank, 2 of 3", DECK_NEXT)
        compose.runOnIdle { assertEquals(listOf<String?>("done 1", "done 2"), runs) }
    }

    /** A run that puts another card where one is turned shows that card's front, not its answer. A new text under the same card leaves it turned. */
    @Test
    fun anotherCardWhereOneIsTurnedShowsItsFront() {
        val door = WidgetSpec.DeckCard("a porta", back = "the door")
        val key = WidgetSpec.DeckCard("a chave", back = "the key")
        deck = deckOf(door, milk)
        show()
        front("a porta, 1 of 2").performClick()
        shows("the door, a porta, 1 of 2", DECK_NEXT)
        compose.runOnIdle { deck = deckOf(door.copy(button = done(3)), milk, gym) }
        shows("the door, a porta, 1 of 3", DECK_NEXT)
        compose.runOnIdle { deck = deckOf(key, milk) }
        shows("a chave, 1 of 2", DECK_TURN)
        // The first card is back, at its front, and a tap turns it as before.
        compose.runOnIdle { deck = deckOf(door, milk) }
        shows("a porta, 1 of 2", DECK_TURN)
        front("a porta, 1 of 2").performClick()
        shows("the door, a porta, 1 of 2", DECK_NEXT)
    }

    /** A run that brings fewer cards leaves the deck at its last one, and a tap goes on from there. */
    @Test
    fun fewerCardsAfterARun() {
        show()
        front("Buy milk, Due today, 1 of 3").performClick()
        front("Call the bank, To-do, 2 of 3").performClick()
        front("Ask for a new card, Call the bank, 2 of 3").performClick()
        shows("Gym, Today 18:30, 3 of 3", DECK_NEXT)
        compose.runOnIdle { deck = deckOf(gym, milk) }
        shows("Buy milk, Due today, 2 of 2", DECK_NEXT)
        front("Buy milk, Due today, 2 of 2").performClick()
        shows("Gym, Today 18:30, 1 of 2", DECK_NEXT)
        // One card alone has nothing to turn to: a tap is the card's.
        compose.runOnIdle { deck = deckOf(gym) }
        front("Gym, Today 18:30").performClick()
        compose.runOnIdle { assertEquals(1, cardTaps) }
    }
}
