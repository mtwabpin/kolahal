// LAST_UPDATED: [2026-12-23 Wed 09:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.script.ScriptCatalog.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The row labels and the chips of Get more scripts ([shortStateLabel], [SharedFilter] and the functions beside it). */
class SharedFilterTest {
    private val notInstalled = SharedState(State.NOT_INSTALLED)
    private val installed = SharedState(State.INSTALLED)
    private val update = SharedState(State.UPDATE_AVAILABLE)
    private val edited = SharedState(State.MODIFIED)
    private val fromOther = SharedState(State.NAME_TAKEN, takenBy = "gsowner/gsscripts")
    private val taken = SharedState(State.NAME_TAKEN)
    private val newer = SharedState(State.NEEDS_NEWER)

    /** Each state has a short label at the end of the row; one not installed has none. */
    @Test
    fun eachStateHasAShortLabel() {
        assertEquals(null, shortStateLabel(null, null))
        assertEquals(null, shortStateLabel(notInstalled, null))
        assertEquals("Installed", shortStateLabel(installed, null))
        assertEquals("Update", shortStateLabel(update, null))
        assertEquals("Edited", shortStateLabel(edited, null))
        assertEquals("Name taken", shortStateLabel(fromOther, null))
        assertEquals("Name taken", shortStateLabel(taken, null))
        assertEquals("Needs 99.0", shortStateLabel(newer, "99.0"))
    }

    /** The full sentence, for the screen reader and the shaders' rows, stays as it was. */
    @Test
    fun theFullLabelStays() {
        assertEquals("Update to 1.3", stateLabel(update, "1.3", null))
        assertEquals("Installed, edited", stateLabel(edited, "1.0", null))
        assertEquals("Installed from gsowner/gsscripts", stateLabel(fromOther, "1.0", null))
        assertEquals("Name taken", stateLabel(taken, "1.0", null))
        assertEquals("Needs Kolahal 99.0", stateLabel(newer, "1.0", "99.0"))
    }

    /** Installed keeps every script with a copy, its name installed from another source too; a name taken otherwise isn't one. */
    @Test
    fun installedKeepsEveryCopy() {
        assertTrue(SharedFilter.INSTALLED.keeps(installed))
        assertTrue(SharedFilter.INSTALLED.keeps(update))
        assertTrue(SharedFilter.INSTALLED.keeps(edited))
        assertTrue(SharedFilter.INSTALLED.keeps(fromOther))
        assertFalse(SharedFilter.INSTALLED.keeps(taken))
        assertFalse(SharedFilter.INSTALLED.keeps(notInstalled))
        assertFalse(SharedFilter.INSTALLED.keeps(newer))
        assertFalse(SharedFilter.INSTALLED.keeps(null))
    }

    /** Updates keeps only those with an update; All keeps everything, a state not read yet too. */
    @Test
    fun updatesAndAll() {
        assertTrue(SharedFilter.UPDATES.keeps(update))
        listOf(installed, edited, fromOther, taken, notInstalled, newer, null)
            .forEach { assertFalse("$it", SharedFilter.UPDATES.keeps(it)) }
        listOf(installed, update, edited, fromOther, taken, notInstalled, newer, null)
            .forEach { assertTrue("$it", SharedFilter.ALL.keeps(it)) }
    }

    @Test
    fun theChipsCount() {
        val counts = sharedCounts(listOf(notInstalled, installed, update, edited, fromOther, taken, newer, null))
        assertEquals(
            mapOf(SharedFilter.ALL to 8, SharedFilter.INSTALLED to 4, SharedFilter.UPDATES to 1, SharedFilter.NOT_INSTALLED to 3),
            counts
        )
        assertEquals("All · 8", chipLabel(SharedFilter.ALL, 8))
        assertEquals("Installed · 4", chipLabel(SharedFilter.INSTALLED, 4))
        assertEquals("Updates · 1", chipLabel(SharedFilter.UPDATES, 1))
    }

    /** Not installed keeps what Installed doesn't, once its state is read. */
    @Test
    fun notInstalledKeepsTheRest() {
        listOf(notInstalled, taken, newer).forEach { assertTrue("$it", SharedFilter.NOT_INSTALLED.keeps(it)) }
        listOf(installed, update, edited, fromOther, null).forEach { assertFalse("$it", SharedFilter.NOT_INSTALLED.keeps(it)) }
    }

    /** All always shows; the others only with a count above 0, or while chosen; Not installed not while nothing is installed. */
    @Test
    fun aChipWithNothingIsHidden() {
        val none = sharedCounts(listOf(notInstalled, taken))
        assertEquals(listOf(SharedFilter.ALL), sharedChips(none, SharedFilter.ALL))
        val some = sharedCounts(listOf(installed, notInstalled))
        assertEquals(listOf(SharedFilter.ALL, SharedFilter.INSTALLED, SharedFilter.NOT_INSTALLED), sharedChips(some, SharedFilter.ALL))
        assertEquals(SharedFilter.entries.toList(), sharedChips(some, SharedFilter.UPDATES))
        assertEquals(
            listOf(SharedFilter.ALL, SharedFilter.INSTALLED, SharedFilter.UPDATES),
            sharedChips(sharedCounts(listOf(update)), SharedFilter.ALL)
        )
        assertEquals(listOf(SharedFilter.ALL, SharedFilter.NOT_INSTALLED), sharedChips(none, SharedFilter.NOT_INSTALLED))
    }

    /** A chosen chip that keeps nothing gives way to All, unless held (a search typed, the sheet open). */
    @Test
    fun aChipThatKeepsNothingFallsBackToAll() {
        val counts = sharedCounts(listOf(installed))
        assertEquals(SharedFilter.INSTALLED, sharedFilter(SharedFilter.INSTALLED, counts, hold = false))
        assertEquals(SharedFilter.ALL, sharedFilter(SharedFilter.UPDATES, counts, hold = false))
        assertEquals(SharedFilter.UPDATES, sharedFilter(SharedFilter.UPDATES, counts, hold = true))
        assertEquals(SharedFilter.ALL, sharedFilter(SharedFilter.ALL, sharedCounts(emptyList()), hold = false))
    }

    /** No match says which chip, with the search, in the NoMatchNote pattern. */
    @Test
    fun noMatchNamesTheChip() {
        assertEquals("No plugins shared yet", sharedNoMatch("", SharedFilter.ALL))
        assertEquals("No plugin matches “zzqx”", sharedNoMatch(" zzqx ", SharedFilter.ALL))
        assertEquals("No installed plugin matches “sea”", sharedNoMatch("sea", SharedFilter.INSTALLED))
        assertEquals("No plugin with an update matches “sea”", sharedNoMatch("sea", SharedFilter.UPDATES))
        assertEquals("No installed plugins", sharedNoMatch("", SharedFilter.INSTALLED))
        assertEquals("No updates", sharedNoMatch("", SharedFilter.UPDATES))
        assertEquals("All plugins are installed", sharedNoMatch("", SharedFilter.NOT_INSTALLED))
        assertEquals("No plugin to install matches “sea”", sharedNoMatch("sea", SharedFilter.NOT_INSTALLED))
        assertEquals("No shaders shared yet", sharedNoMatch("", SharedFilter.ALL, "shader"))
        assertEquals("No installed shader matches “sea”", sharedNoMatch("sea", SharedFilter.INSTALLED, "shader"))
    }
}
