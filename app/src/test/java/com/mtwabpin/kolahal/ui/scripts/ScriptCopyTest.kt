// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScriptCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A copy from Get plugins as the Plugins tab and a plugin's sheet see it ([ScriptCopy.of]): the two share one set of dialogs
 * ([CopyDialogs]), so they must agree on which copies get them.
 */
class ScriptCopyTest {
    private val entry = ScriptCatalog.Entry(
        "countdown", ScriptLang.LUA, "countdown.lua", "Countdown", "Counts down", "", "1.0", emptyList(), emptyList(), emptyList(),
        true, null, emptyList(), null, "sha",
    )

    private fun copy(edited: Boolean = false, newer: Boolean = false, listed: Boolean = true) =
        ScriptCopy.of(SharedCopy(ScriptCatalog.Copy(edited = edited, newer = newer), entry.takeIf { listed }))

    /** A newer version comes before edits, and only an edited copy asks before Update or Reset. */
    @Test
    fun aCopysStateAndEdits() {
        fun state(c: ScriptCopy) = c.state to c.edited
        assertEquals(CopyState.UP_TO_DATE to false, state(copy()))
        assertEquals(CopyState.NEW_VERSION to false, state(copy(newer = true)))
        assertEquals(CopyState.EDITED to true, state(copy(edited = true)))
        assertEquals(CopyState.NEW_VERSION to true, state(copy(edited = true, newer = true)))
    }

    /** Update or Reset brings the version in the list. */
    @Test
    fun aCopyRestoresFromTheList() {
        val s = Script(7, "countdown", ScriptLang.LUA, "-- mine", 0, true, false, null, null)
        val restore = copy(edited = true).restore(s)!!
        assertSame(s, restore.script)
        assertSame(entry, restore.shared)
    }

    /** A copy that left the kept list, or was taken over before a list was read, can be compared with what was installed. */
    @Test
    fun aCopyThatIsNotInTheListCanOnlyBeCompared() {
        val edited = copy(edited = true, listed = false)
        assertTrue(edited.differs)
        assertFalse(edited.canRestore)
        assertNull(edited.restore(Script(7, "countdown", ScriptLang.LUA, "-- mine", 0, true, false, null, null)))
        // Up to date: there is nothing to compare or restore, in the list or not.
        for (listed in listOf(true, false)) {
            assertFalse(copy(listed = listed).differs)
            assertFalse(copy(listed = listed).canRestore)
        }
    }
}
