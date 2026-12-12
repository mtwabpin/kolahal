// LAST_UPDATED: [2026-12-12 Sat 19:00]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import androidx.test.ext.junit.runners.AndroidJUnit4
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
