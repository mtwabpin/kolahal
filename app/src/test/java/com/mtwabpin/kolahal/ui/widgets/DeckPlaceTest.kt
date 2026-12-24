// LAST_UPDATED: [2026-12-24 Thu 15:40]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where a deck is, and what a run that changes its cards does to it ([DeckPlace]). */
class DeckPlaceTest {
    private val gym = WidgetSpec.DeckCard("Gym")
    private val door = WidgetSpec.DeckCard("a porta", back = "the door")
    private val key = WidgetSpec.DeckCard("a chave", back = "the key")

    /** The places [taps] taps go through from the start. */
    private fun taps(items: List<WidgetSpec.DeckCard>, taps: Int): List<Pair<Int, Boolean>> =
        generateSequence(DeckPlace()) { it.next(items) }.drop(1).take(taps).map { it.card to (it.turned != null) }.toList()

    @Test
    fun aTapGoesToTheBackThenTheNextAndRound() {
        assertEquals(listOf(1 to false, 1 to true, 2 to false, 2 to true, 0 to false), taps(listOf(gym, door, key), 5))
        assertEquals(listOf(0 to true, 0 to false), taps(listOf(door), 2))
        assertEquals(listOf(0 to false), taps(listOf(gym), 1))
    }

    @Test
    fun anotherCardInATurnedPlaceIsAtItsFront() {
        val turned = DeckPlace().next(listOf(door, gym))
        assertEquals(turned, turned.on(listOf(door, key)))
        assertEquals(DeckPlace(0), turned.on(listOf(key, door)))
        assertEquals(DeckPlace(0), turned.on(listOf(gym, door)))
        // The same question with another answer is another card.
        assertEquals(DeckPlace(0), turned.on(listOf(door.copy(back = "the gate"))))
        // New words under the title are the same card's.
        assertEquals(turned, turned.on(listOf(door.copy(text = "2 min ago"))))
        // From there a tap turns the new card, not the one after it.
        assertEquals(DeckPlace(0, DeckPlace.face(key)), turned.next(listOf(key, door)))
    }

    @Test
    fun fewerCardsLeaveItAtTheLast() {
        assertEquals(DeckPlace(1), DeckPlace(4).on(listOf(gym, door)))
        assertEquals(DeckPlace(0), DeckPlace(1, DeckPlace.face(key)).on(listOf(door)))
    }
}
