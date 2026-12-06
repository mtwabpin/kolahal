// LAST_UPDATED: [2026-12-01 Tue 01:53]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

/** The built-in widgets' previews in Add widget: sample data for each, and a card that fits its box ([BuiltinSamples]). */
class BuiltinPreviewsTest {
    private val zone = ZoneId.of("Europe/Paris")

    /** 1 December 2026, 21:30 in Paris: late, so the sample's events may fall on the next day. */
    private val now = 1_796_157_000_000L

    /** Every built-in row of the picker has something to show: no card in the list stays empty or says "none". */
    @Test
    fun everyBuiltinRowHasSampleData() {
        val feed = BuiltinSamples.feed(now, zone)
        pickerBuiltinRows.forEach { row ->
            val filled = when (row.id) {
                WidgetSource.BATTERY -> BuiltinSamples.battery.batteryPct != null
                WidgetSource.TODOS -> !feed.todos.value.isNullOrEmpty()
                WidgetSource.NOTES -> !feed.notes.value.isNullOrEmpty()
                WidgetSource.REMINDERS -> feed.reminders.value.orEmpty().any { it.at > now }
                WidgetSource.SHORTCUTS -> !feed.shortcuts.value.isNullOrEmpty()
                WidgetSource.MEDIA -> feed.mediaAllowed.value && OwnCards.shows(feed.playing.value)
                WidgetSource.AGENDA -> feed.agenda.value.allowed &&
                    Agenda.shown(feed.agenda.value.events, zone, now, 7).isNotEmpty()
                else -> false
            }
            assertTrue("no sample for ${row.id}", filled)
        }
    }

    /** The events and reminders are still to come, so the card shows them; the song's bar stands still. */
    @Test
    fun theSampleIsComingAndStill() {
        val feed = BuiltinSamples.feed(now, zone)
        assertTrue(feed.agenda.value.events.all { it.begin > now && it.end > it.begin })
        assertTrue(feed.reminders.value!!.all { it.at > now })
        val song = feed.playing.value!!
        assertEquals(song.positionNow(now), song.positionNow(now + 60_000))
        assertFalse(BuiltinSamples.battery.charging)
    }

    @Test
    fun aCardIsAsLargeAsWhenPlaced() {
        // A 395 dp page: a cell is 92 dp wide, and a row as tall.
        assertEquals(193 to 92, BuiltinSamples.cardDp(WidgetSize.S2X1, 395))
        assertEquals(395 to 192, BuiltinSamples.cardDp(WidgetSize.S4X2, 395))
    }

    @Test
    fun aCardIsMadeSmallerToFitButNeverLarger() {
        assertEquals(1f, BuiltinSamples.scale(193f, 92f, 300f, 104f))
        assertEquals(0.5f, BuiltinSamples.scale(400f, 100f, 200f, 104f))
        assertEquals(104f / 192f, BuiltinSamples.scale(395f, 192f, 300f, 104f))
        // Each size fits a 104 dp box inside a narrow card, without being cut.
        WidgetSize.entries.forEach { size ->
            val (w, h) = BuiltinSamples.cardDp(size, 395)
            val s = BuiltinSamples.scale(w.toFloat(), h.toFloat(), 280f, 104f)
            assertTrue("$size too wide", w * s <= 280f + 0.01f)
            assertTrue("$size too tall", h * s <= 104f + 0.01f)
        }
    }

    /** Agenda needs the calendar and Now playing notification access; the others need nothing. */
    @Test
    fun eachBuiltinNeedsWhatItsCardReads() {
        assertEquals(BuiltinNeed.CALENDAR, BuiltinNeeds.of(WidgetSource.AGENDA))
        assertEquals(BuiltinNeed.NOTIFICATION_ACCESS, BuiltinNeeds.of(WidgetSource.MEDIA))
        listOf(
            WidgetSource.BATTERY, WidgetSource.SHORTCUTS, WidgetSource.TODOS,
            WidgetSource.REMINDERS, WidgetSource.NOTES,
        ).forEach { assertEquals(it, null, BuiltinNeeds.of(it)) }
    }

    /** A widget shows a preview only with the permission it needs; one that needs none always does. */
    @Test
    fun aPreviewWaitsForItsPermission() {
        val ids = pickerBuiltinRows.map { it.id }
        val none = ids.filter { BuiltinNeeds.previewed(it, emptySet()) }
        assertFalse(WidgetSource.AGENDA in none)
        assertFalse(WidgetSource.MEDIA in none)
        assertTrue(WidgetSource.BATTERY in none)
        assertTrue(BuiltinNeeds.previewed(WidgetSource.AGENDA, setOf(BuiltinNeed.CALENDAR)))
        assertFalse(BuiltinNeeds.previewed(WidgetSource.MEDIA, setOf(BuiltinNeed.CALENDAR)))
        assertTrue(ids.all { BuiltinNeeds.previewed(it, BuiltinNeed.entries.toSet()) })
    }
}
