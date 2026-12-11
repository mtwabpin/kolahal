// LAST_UPDATED: [2026-12-11 Fri 19:11]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.terminal.WidgetScriptReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Widgets screen names a widget Kolahal draws itself by its script ([sourceTitle]). */
class WidgetTitlesTest {
    private fun script(name: String, code: String, enabled: Boolean = true) = Script(
        1,
        name,
        ScriptLang.LUA,
        code,
        0,
        enabled = enabled,
        notify = false,
        lastRun = null,
        lastStatus = null
    )

    /** The scripts as the view model reads them from their code, by name. */
    private val scripts = WidgetScriptReader().read(
        listOf(
            script(
                "weather",
                "-- @title Weather in Paris\n-- @widget stat"
            ), script("hn", "-- @widget list")
        )
    )

    @Test
    fun aScriptsWidgetHasTheScriptsTitle() {
        assertEquals("Weather in Paris", sourceTitle("script:weather", scripts))
        // No @title: the script's name.
        assertEquals("hn", sourceTitle("script:hn", scripts))
        // The script is gone: the name the widget was placed with.
        assertEquals("old", sourceTitle("script:old", scripts))
        assertEquals("old", sourceTitle("script:old", emptyMap()))
    }

    /** A script can have several widgets. A further one has its id after the title, so they can be told apart. */
    @Test
    fun aFurtherWidgetHasItsIdAfterTheTitle() {
        assertEquals("Weather in Paris 2", sourceTitle("script:weather#2", scripts))
        assertEquals("hn 3", sourceTitle("script:hn#3", scripts))
        assertEquals("old 2", sourceTitle("script:old#2", emptyMap()))
        // An id that can't be one names no script's widget: the text as it is stored.
        assertEquals("weather#Two", sourceTitle("script:weather#Two", scripts))
    }

    /** The settings page says whose options it shows: the script's own, or one further widget's. */
    @Test
    fun theSettingsPageSaysWhoseOptionsItShows() {
        val first = com.mtwabpin.kolahal.widgets.WidgetRef("weather")
        val second = com.mtwabpin.kolahal.widgets.WidgetRef("weather", "2")
        assertEquals(
            WidgetOptionWords.SCRIPT,
            WidgetOptionWords.note(first, found = true, options = 2)
        )
        assertEquals(
            WidgetOptionWords.WIDGET,
            WidgetOptionWords.note(second, found = true, options = 2)
        )
        assertEquals(
            WidgetOptionWords.NONE,
            WidgetOptionWords.note(second, found = true, options = 0)
        )
        assertEquals(
            WidgetOptionWords.GONE,
            WidgetOptionWords.note(first, found = false, options = 0)
        )
    }

    /**
     * Reset on a further widget gives it the script's own value, so its dialog names that one, not
     * the declared default: the script is set to Tokyo, London is only declared.
     */
    @Test
    fun aFurtherWidgetFallsBackToTheScriptsValue() {
        val city = com.mtwabpin.kolahal.script.ScriptMeta
            .options("-- @option city London The city to show").single()
        val first = com.mtwabpin.kolahal.widgets.WidgetRef("weather")
        val second = com.mtwabpin.kolahal.widgets.WidgetRef("weather", "2")
        val set = mapOf("city" to "Tokyo")
        assertEquals("Default" to "London", WidgetOptionWords.fallback(first, city, set))
        assertEquals(WidgetOptionWords.SCRIPTS_VALUE to "Tokyo", WidgetOptionWords.fallback(second, city, set))
        // Before the script's values are read, the default stands in.
        assertEquals(WidgetOptionWords.SCRIPTS_VALUE to "London", WidgetOptionWords.fallback(second, city, emptyMap()))
    }

    /**
     * What a picker row says of what is placed. A built-in widget is placed once. A script's
     * widget can be placed again, up to six times.
     */
    @Test
    fun aPickerRowSaysWhatIsAdded() {
        assertNull(pickerAdded(0))
        assertEquals("Added", pickerAdded(1))
        val most = com.mtwabpin.kolahal.widgets.WidgetRef.MAX_PER_SCRIPT
        assertNull(pickerAdded(0, most))
        assertEquals("Added · tap to add another", pickerAdded(1, most))
        assertEquals("Added · tap to add another", pickerAdded(5, most))
        assertEquals("Added · 6 of 6", pickerAdded(6, most))
    }

    /** A row that can add no more is off: a built-in widget once placed, a script's at six. */
    @Test
    fun aPickerRowIsFullAtItsMost() {
        assertFalse(pickerFull(0))
        assertTrue(pickerFull(1))
        val most = com.mtwabpin.kolahal.widgets.WidgetRef.MAX_PER_SCRIPT
        assertFalse(pickerFull(1, most))
        assertFalse(pickerFull(5, most))
        assertTrue(pickerFull(6, most))
    }

    @Test
    fun aBuiltInWidgetHasANameToo() {
        assertEquals("Battery and network", sourceTitle("builtin:battery", scripts))
        assertEquals("Todos", sourceTitle("builtin:todos", scripts))
        // A script named like a built-in widget does not name it. One this version does not know has the name in its source.
        assertEquals("hn", sourceTitle("builtin:hn", scripts))
    }

    /**
     * The picker's Kolahal section: a row for each script with a `@widget` line.
     * The rows are made from the scripts as the view model reads them ([WidgetScriptReader]), off the main thread.
     */
    @Test
    fun thePickerListsTheScriptsThatHaveAWidget() {
        val rows = pickerScriptRows(
            WidgetScriptReader().read(
                listOf(
                    script("zeta", "-- @title Air\n-- @widget progress 1x1\nwidget.show{}"),
                    script("plain", "log('hi')"),
                    script(
                        "weather",
                        "-- @title Weather\n-- @widget stat\nstatus('23°')\nwidget.show{}"
                    ),
                    script("cricket", "status('NZ 136/8')"),
                    script("odd", "-- @widget hologram"),
                )
            ).values
        )
        // A row knows its script by name. The picker looks the script up when the row is tapped.
        assertEquals(listOf("zeta", "weather"), rows.map { it.script })
        // By title.
        assertEquals(listOf("script:zeta", "script:weather"), rows.map { it.source })
        assertEquals(listOf("Air", "Weather"), rows.map { it.title })
        assertEquals(listOf("Progress", "Stat"), rows.map { it.what })
        assertEquals(listOf("1x1", "2x1"), rows.map { it.size.id })
        // The search finds a row by its title, its script's name or its kind.
        assertEquals(
            listOf("script:zeta"),
            rows.filter { it.search.contains("zeta") }.map { it.source })
        assertEquals(
            listOf("script:weather"),
            rows.filter { it.search.contains("stat ") || it.search.endsWith("stat") }
                .map { it.source })
        assertEquals(emptyList<String>(), pickerScriptRows(emptyList()).map { it.source })
    }

    /** A switched-off script offers no widget to add: its card would never fill. */
    @Test
    fun thePickerLeavesOutSwitchedOffScripts() {
        val rows = pickerScriptRows(
            WidgetScriptReader().read(
                listOf(
                    script("air", "-- @title Air\n-- @widget progress 1x1\nwidget.show{}"),
                    script("off", "-- @title Off\n-- @widget stat\nwidget.show{}", enabled = false),
                )
            ).values
        )
        assertEquals(listOf("air"), rows.map { it.script })
    }

    /** A plugin whose widget you switched off on its sheet offers none either ([com.mtwabpin.kolahal.script.PluginParts]). */
    @Test
    fun thePickerLeavesOutWidgetsSwitchedOff() {
        val off = script("hidden", "-- @title Hidden\n-- @widget stat\nwidget.show{}")
            .copy(access = mapOf(com.mtwabpin.kolahal.script.PluginParts.WIDGET to false))
        val rows = pickerScriptRows(
            WidgetScriptReader().read(
                listOf(script("air", "-- @title Air\n-- @widget progress 1x1\nwidget.show{}"), off)
            ).values
        )
        assertEquals(listOf("air"), rows.map { it.script })
    }

    /**
     * A status line is no widget: it shows at the top of home. So a script that sets one has no row
     * for it, and one with only a status line has no row at all. Status cards are gone since 0.5.9.
     */
    @Test
    fun thePickerOffersNoStatusCard() {
        val rows = pickerScriptRows(
            WidgetScriptReader().read(
                listOf(
                    script("cricket", "status('NZ 136/8', { progress = 0.6, refresh = 30 })"),
                    script(
                        "weather",
                        "-- @title Weather\n-- @widget stat\nstatus('23°')\nwidget.show{}"
                    ),
                )
            ).values
        )
        assertEquals(listOf("script:weather"), rows.map { it.source })
        assertEquals(
            emptyList<String>(),
            rows.filter { it.search.contains("status") }.map { it.source })
    }

    /** An app's widget gets its label from its app, not from here. */
    @Test
    fun anAppsWidgetHasNoTitleHere() {
        assertNull(sourceTitle("com.example.clock/.ClockWidget", scripts))
        assertNull(sourceTitle("script:", scripts))
        assertNull(sourceTitle("weather", scripts))
        // A Status card, from before 0.5.9, is no widget Kolahal draws.
        assertNull(sourceTitle("status:weather", scripts))
    }

    /** The Agenda's days on its settings page: each choice, large, with a line under it and words for TalkBack. */
    @Test
    fun theAgendasDaysSayWhatTheyShow() {
        val choices = com.mtwabpin.kolahal.widgets.AgendaDays.CHOICES.map(Int::toString)
        assertEquals(listOf("1", "3", "7", "14"), choices.map(WidgetSettingsWords::daysMark))
        assertEquals(listOf("Today", "3 days", "A week", "Two weeks"), choices.map(WidgetSettingsWords::daysLine))
        assertEquals(
            listOf("1 day: today", "3 days", "7 days: a week", "14 days: two weeks"),
            choices.map(WidgetSettingsWords::daysSaid)
        )
    }

    /** A size on a card's page: its name as the screens write it, and a screen reader hears "2 by 1". */
    @Test
    fun theSizesSayTheirCellsAndRows() {
        val sizes = com.mtwabpin.kolahal.widgets.WidgetSize.entries
        assertEquals(listOf("1×1", "2×1", "2×2", "4×1", "4×2", "4×4"), sizes.map { it.label })
        assertEquals(
            listOf("1 by 1", "2 by 1", "2 by 2", "4 by 1", "4 by 2", "4 by 4"),
            sizes.map(WidgetSettingsWords::sizeSaid)
        )
    }
}
