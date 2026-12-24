// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which commands `undo` says it can't take back ([LastChange.changesOther]): the rest is in the device test. */
class LastChangeTest {
    @Test
    fun aCommandThatChangesSomethingElseIsNamed() {
        assertEquals("todo", LastChange.changesOther("todo rm 3"))
        assertEquals("todo", LastChange.changesOther("Todo buy milk"))
        assertEquals("clear", LastChange.changesOther("clear"))
        assertEquals("note", LastChange.changesOther("note call Sam"))
    }

    @Test
    fun oneThatOnlyShowsIsNot() {
        for (line in listOf("todo", "todo all", "todo #home", "notes", "notifs", "notifs muted", "feed read", "help", "open maps", "undo")) {
            assertNull(line, LastChange.changesOther(line))
        }
    }

    /** Those have their own values to take back: when they changed nothing, there is nothing to say about them. */
    @Test
    fun oneItTakesBackIsNot() {
        for (line in listOf("config set theme nord", "theme nord", "hide maps", "rename maps = M", "alias m = maps", "unalias m")) {
            assertNull(line, LastChange.changesOther(line))
        }
    }
}
