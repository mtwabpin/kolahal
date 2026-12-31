// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What a card says when its script can't fill it ([scriptNote]). Such a card asks for no runs. */
class ScriptNotesTest {
    private val stat = ScriptMeta.Widget(WidgetKind.STAT, WidgetSize.S2X1)
    private val weather = WidgetScript("weather", "Weather", enabled = true, widget = stat)

    @Test
    fun aScriptThatIsThereAndOnHasNoNote() {
        assertNull(scriptNote(read = true, script = weather))
    }

    @Test
    fun aScriptThatIsGoneSaysRemoved() {
        assertEquals(CardNote.REMOVED, scriptNote(read = true, script = null))
    }

    @Test
    fun aScriptThatIsOffSaysOff() {
        assertEquals(CardNote.OFF, scriptNote(read = true, script = weather.copy(enabled = false)))
        // Off is said first: switching it on comes before its `@widget` line matters.
        assertEquals(
            CardNote.OFF,
            scriptNote(read = true, script = weather.copy(enabled = false, widget = null))
        )
    }

    /** A widget switched off on its plugin's sheet stays placed and says so; the plugin being off is said first. */
    @Test
    fun aWidgetSwitchedOffSaysSo() {
        assertEquals(CardNote.WIDGET_OFF, scriptNote(read = true, script = weather.copy(widgetOn = false)))
        assertEquals(CardNote.NOT_SET_UP, scriptNote(read = true, script = weather.copy(notSetUp = true)))
        assertEquals(CardNote.OFF, scriptNote(read = true, script = weather.copy(enabled = false, notSetUp = true)))
        assertEquals(CardNote.OFF, scriptNote(read = true, script = weather.copy(enabled = false, widgetOn = false)))
        assertEquals(CardNote.NO_WIDGET, scriptNote(read = true, script = weather.copy(widget = null, widgetOn = false)))
    }

    /** A widget needs its script's `@widget` line. */
    @Test
    fun aScriptThatLostItsWidgetLineSaysSo() {
        assertEquals(
            CardNote.NO_WIDGET,
            scriptNote(read = true, script = weather.copy(widget = null))
        )
    }

    /** At the start the script list is empty for a moment. That must not read as "removed". */
    @Test
    fun nothingIsSaidBeforeTheScriptsAreRead() {
        assertNull(scriptNote(read = false, script = null))
        assertNull(scriptNote(read = false, script = weather.copy(enabled = false)))
        assertNull(scriptNote(read = false, script = weather.copy(widget = null)))
    }

    /**
     * A card whose first run hasn't come within the loading time says so, not "Nothing to show",
     * which is for a script that cleared its widget. Offline, a script that goes online waits for a
     * network, and the card says that.
     */
    @Test
    fun aLateFirstRunIsNotNothingToShow() {
        val fresh = WidgetState(spec = null, hasContent = false)
        assertEquals(CardNote.LOADING, contentNote(null, fresh, null, fresh = true, gaveUp = false, offline = true))
        assertEquals(CardNote.NOT_LOADED, contentNote(null, fresh, null, fresh = true, gaveUp = true, offline = false))
        assertEquals(CardNote.NO_NETWORK, contentNote(null, fresh, null, fresh = true, gaveUp = true, offline = true))
        // A run ended and showed nothing: the script's own empty card.
        val cleared = fresh.copy(triedAt = 1)
        assertEquals(CardNote.NOTHING, contentNote(null, cleared, null, fresh = false, gaveUp = true, offline = true))
        assertEquals(CardNote.FAILED, contentNote(null, cleared, "boom", fresh = false, gaveUp = true, offline = true))
        assertEquals(CardNote.OFF, contentNote(CardNote.OFF, fresh, null, fresh = true, gaveUp = true, offline = true))
    }

    /** The cards know which scripts go online: their runs wait for a network. */
    @Test
    fun theReaderKnowsAScriptThatGoesOnline() {
        fun script(name: String, code: String) = com.mtwabpin.kolahal.data.Script(
            1, name, com.mtwabpin.kolahal.data.ScriptLang.LUA, code, 0,
            enabled = true, notify = false, lastRun = null, lastStatus = null
        )
        val read = com.mtwabpin.kolahal.terminal.WidgetScriptReader().read(
            listOf(
                script("weather", "-- @widget stat\nlocal r = http.get(\"https://example.com\")"),
                script("battery", "-- @widget stat\nwidget.show{ value = 1 }"),
            )
        )
        assertEquals(true, read.getValue("weather").online)
        assertEquals(false, read.getValue("battery").online)
    }
}
