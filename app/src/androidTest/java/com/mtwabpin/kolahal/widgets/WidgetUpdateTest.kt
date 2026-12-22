// LAST_UPDATED: [2026-12-22 Tue 16:44]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptRun
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A plugin's widgets after the plugin is installed over an older copy: what they show came from the
 * old code, so they are marked outdated, and the page runs the new code the next time it shows them.
 * The update here is the step every install path takes ([com.mtwabpin.kolahal.data.ScriptRepository.saveCode]
 * with code from elsewhere): `plugin get`, Update in Get more plugins, the library's own updates.
 *
 * The plugin shows its version as the value, so what a widget shows says which code filled it.
 */
@RunWith(AndroidJUnit4::class)
class WidgetUpdateTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val t = TestScriptWidgets("wupd")
    private val scripts = t.scripts

    @After
    fun tearDown() = t.close()

    private fun code(version: String) =
        "-- @version $version\n-- @widget stat 2x1\nwidget.show{ value = '$version' }\n"

    /** The value the widget [ref] shows, or null. */
    private fun shown(ref: WidgetRef): String? = (t.stored(ref).spec as? WidgetSpec.Stat)?.value

    @Test
    fun anUpdateMarksEveryWidgetOutdatedUntilItsNextRun() {
        val s = t.place(t.create("-a", code("1.0")))
        val first = WidgetRef(s.name)
        val second = t.placeAnother(s)
        assertEquals("1.0", shown(first))
        assertEquals("1.0", shown(second))
        assertFalse(t.stored(first).outdated)
        assertFalse(t.stored(second).outdated)

        // Installed over it, as an update does.
        scripts.saveCode(s.id, code("1.1"))
        assertTrue(t.stored(first).outdated)
        assertTrue(t.stored(second).outdated)
        // The old content stays on the card until the run lands.
        assertEquals("1.0", shown(first))

        // The run the page asks for: the new code fills the widget, and the mark goes.
        t.refresh(s, first)
        assertEquals("1.1", shown(first))
        assertFalse(t.stored(first).outdated)
        assertTrue("the other widget still waits for its own run", t.stored(second).outdated)
        t.refresh(s, second)
        assertEquals("1.1", shown(second))
        assertFalse(t.stored(second).outdated)
    }

    /** A run that an update overtakes stores the old code's content: the widget stays outdated until the new code runs. */
    @Test
    fun aRunOfTheOldCodeLeavesTheWidgetOutdated() {
        val s = t.place(t.create("-c", code("1.0")))
        val old = HostApi(
            context, s.name, s.id, notifyEnabled = false,
            widget = ScriptMeta.widget(s.code), codeChangedAt = s.changedAt ?: 0L,
        )
        assertTrue(old.codeIsCurrent())
        // The clock moves on, so the update has a time of its own.
        Thread.sleep(5)
        scripts.saveCode(s.id, code("1.1"))
        assertFalse(old.codeIsCurrent())
        old.widgetShow(mapOf("value" to "1.0"))
        // A run on its timer, then one for the widget: neither end makes the old code's content current.
        ScriptRun.widgetEnd(context, old, noteEnd = false)
        assertEquals("1.0", shown(WidgetRef(s.name)))
        assertTrue("its content came from the old code", t.stored(s.name).outdated)
        ScriptRun.widgetEnd(context, old, noteEnd = true)
        assertTrue(t.stored(s.name).outdated)

        t.refresh(s, WidgetRef(s.name))
        assertEquals("1.1", shown(WidgetRef(s.name)))
        assertFalse(t.stored(s.name).outdated)
    }

    /** The same code installed again marks nothing; nor does a save in the editor. */
    @Test
    fun theSameCodeAgainMarksNothing() {
        val s = t.place(t.create("-b", code("1.0")))
        scripts.saveCode(s.id, code("1.0"))
        assertFalse(t.stored(s.name).outdated)
        scripts.saveCode(s.id, code("1.1"), byUser = true)
        assertFalse(t.stored(s.name).outdated)
    }
}
