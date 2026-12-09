// LAST_UPDATED: [2026-12-09 Wed 18:00]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.script.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Days ([AgendaDays]): how many days the Agenda card shows, 1, 3, 7 or 14 (14 by default), kept
 * with the card ([PlacedWidget.days]) in the saved list and in backups. A saved
 * `widgets.agenda-days`, from before, goes onto the Agenda cards that have none of their own.
 */
class AgendaDaysTest {
    private fun agenda(days: Int? = null, column: Int = 0) =
        PlacedWidget(null, WidgetSource.builtin(WidgetSource.AGENDA), 0L, 176, 0, span = 12, column = column, topDp = 0, days = days)

    private fun battery() =
        PlacedWidget(null, WidgetSource.builtin(WidgetSource.BATTERY), 0L, 88, 1, span = 6, column = 0, topDp = 200)

    /** The choices are 1, 3, 7 and 14; a card shows 14 until one is chosen. */
    @Test
    fun theChoicesAre1To14With14ByDefault() {
        assertEquals(listOf(1, 3, 7, 14), AgendaDays.CHOICES)
        assertEquals(14, AgendaDays.DEFAULT)
        assertNull(agenda().days)
        assertEquals(14, AgendaDays.of(agenda()))
        assertEquals(7, AgendaDays.of(agenda(days = 7)))
        // 14 and a number that is no choice are kept as the default.
        assertNull(AgendaDays.kept(14))
        assertNull(AgendaDays.kept(5))
        assertEquals(3, AgendaDays.kept(3))
    }

    /** Only the built-in Agenda card has the choice. */
    @Test
    fun onlyTheAgendaOffersIt() {
        assertTrue(AgendaDays.offered(WidgetSource.AGENDA))
        listOf(WidgetSource.BATTERY, WidgetSource.MEDIA, WidgetSource.TODOS, null)
            .forEach { assertFalse("$it", AgendaDays.offered(it)) }
    }

    /** The setting that held them for every Agenda card is gone. */
    @Test
    fun theOldSettingIsGone() {
        assertNull(Keys.byName(AgendaDays.OLD_KEY))
        assertFalse(Keys.ALL.any { it.key == AgendaDays.OLD_KEY })
    }

    /** They are the line's seventeenth field, written only when not 14; each round-trips, and each Agenda card has its own. */
    @Test
    fun theSavedListKeepsThem() {
        val all = listOf(agenda(days = 7), agenda(days = 1, column = 0).copy(topDp = 400), agenda().copy(topDp = 800))
        val text = WidgetCodec.encode(all)
        assertEquals(
            listOf(
                "-|builtin:agenda|0|176|0|panel|12|plain|0|0|||||||7",
                "-|builtin:agenda|0|176|0|panel|12|plain|0|400|||||||1",
                "-|builtin:agenda|0|176|0|panel|12|plain|0|800",
            ),
            text.lines()
        )
        assertEquals(all, WidgetCodec.decode(text))
        assertFalse(WidgetCodec.start(text).changed)
        AgendaDays.CHOICES.forEach {
            assertEquals("$it", AgendaDays.kept(it), WidgetCodec.decode(WidgetCodec.encode(listOf(agenda(days = it)))).single().days)
        }
    }

    /** A field this version can't read, and an app's widget, have none. */
    @Test
    fun oddAndAppLines() {
        assertNull(WidgetCodec.decode("-|builtin:agenda|0|176|0|panel|12|plain|0|0|||||||5").single().days)
        assertNull(WidgetCodec.decode("-|builtin:agenda|0|176|0|panel|12|plain|0|0|||||||week").single().days)
        assertNull(WidgetCodec.decode("5|com.a/.W|0|88|0|panel|6|plain|0|0|||||||7").single().days)
    }

    /** A backup carries them only when not 14, as `days`, and reads them back, also through JSON. */
    @Test
    fun backupsCarryThem() {
        val all = listOf(agenda(days = 3), agenda().copy(topDp = 400))
        val exported = WidgetCodec.export(all)
        assertEquals(listOf(3, null), exported.map { it[AgendaDays.BACKUP] })
        assertFalse(exported[1].containsKey(AgendaDays.BACKUP))
        assertEquals(all, WidgetCodec.fromExport(exported))
        @Suppress("UNCHECKED_CAST")
        val read = Json.parse(Json.stringify(exported)) as List<Map<String, Any?>>
        assertEquals(all, WidgetCodec.fromExport(read))
        // As text or a whole double; an odd value is the default.
        assertEquals(
            listOf(7, 7, null, null),
            WidgetCodec.fromExport(
                listOf("7", 7.0, 7.5, "week").map { mapOf("provider" to "builtin:agenda", AgendaDays.BACKUP to it) }
            ).map { it.days }
        )
    }

    /** Reset takes them away with the rest; Undo after it puts them back. */
    @Test
    fun undoAfterResetBringsThemBack() {
        val was = agenda(days = 1)
        assertEquals(1, agenda().withOptionsOf(was).days)
    }

    /** A saved `widgets.agenda-days` means its days; `auto`, from before, is 14; anything else is nothing. */
    @Test
    fun theOldValueIsRead() {
        assertEquals(1, AgendaDays.old("1"))
        assertEquals(7, AgendaDays.old(" 7 "))
        assertEquals(14, AgendaDays.old("14"))
        assertEquals(14, AgendaDays.old("auto"))
        assertEquals(14, AgendaDays.old("AUTO"))
        assertNull(AgendaDays.old("5"))
        assertNull(AgendaDays.old("week"))
        assertNull(AgendaDays.old(null))
    }

    /** The old value goes onto each Agenda card without days of its own; a card's own days and other cards stay. */
    @Test
    fun theOldValueCarriesOntoTheAgenda() {
        val all = listOf(agenda(), battery())
        assertEquals(listOf(agenda(days = 3), battery()), AgendaDays.carried(all, "3"))
        // A card that has its own keeps them.
        assertEquals(listOf(agenda(days = 1)), AgendaDays.carried(listOf(agenda(days = 1)), "7"))
        // 14, auto, nothing or an odd value change nothing.
        listOf("14", "auto", null, "week").forEach { assertEquals("$it", all, AgendaDays.carried(all, it)) }
        // Without an Agenda card there is nothing to carry it onto.
        assertEquals(listOf(battery()), AgendaDays.carried(listOf(battery()), "7"))
    }

    /** `widgets.agenda-days` is no setting: [Keys.migrate] keeps it as it is, for the widgets to carry over. */
    @Test
    fun migrateLeavesTheOldValueForTheWidgets() {
        assertEquals(mapOf(AgendaDays.OLD_KEY to "auto"), Keys.migrate(mapOf(AgendaDays.OLD_KEY to "auto")))
    }
}
