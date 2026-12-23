// LAST_UPDATED: [2026-12-23 Wed 21:13]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the plugins from the library that came with Kolahal until 1.15 are recorded as ([LibraryTakeover.origin]), and what the
 * next check for updates then does with each ([PluginUpdates.toUpdate]). The stores are BackupAndLibraryTest's, on a device.
 */
class LibraryTakeoverTest {
    private val oldest = "-- @version 1.0\nlog(1)"
    private val previous = "-- @version 1.1\nlog(2)"
    private val last = "-- @version 1.2\nlog(3)"
    private val mine = "$previous\nlog('mine')"

    /** Every version the library had of the plugin these tests are about. */
    private val past = setOf(oldest, previous, last).map(LibraryTakeover::fingerprint).toSet()

    private fun script(code: String, name: String = "weather") = Script(1, name, ScriptLang.LUA, code, 0, true, false, null, null)

    private fun installed(code: String, source: String = ScriptCatalog.SOURCE) =
        ScriptCatalog.Origin(sha256Hex(code.toByteArray()), code, source)

    /** kolahal-scripts' entry, with [code] as its newest version. */
    private fun entry(code: String) = ScriptCatalog.Entry(
        "weather",
        ScriptLang.LUA,
        "scripts/weather/weather.lua",
        title = "Weather",
        desc = "",
        author = "",
        version = "2.0",
        tags = emptyList(),
        uses = emptyList(),
        on = emptyList(),
        command = false,
        every = null,
        at = emptyList(),
        requires = null,
        sha256 = sha256Hex(code.toByteArray()),
    )

    /** Whether the check updates [s], recorded as [origin], when the list has [newest]. */
    private fun updates(s: Script, origin: ScriptCatalog.Origin?, newest: String) =
        PluginUpdates.toUpdate(listOf(s), { origin }, listOf(entry(newest)), "1.16.0").isNotEmpty()

    @Test
    fun anUneditedCopyIsRecordedInTheVersionItHas() {
        val s = script(last)
        val origin = LibraryTakeover.origin(s, library = last, shared = null, past = past)
        assertEquals(installed(last), origin)
        // It is kolahal-scripts' version now: nothing to update. A later one there comes with the next check.
        assertTrue(!updates(s, origin, newest = last))
        assertTrue(updates(s, origin, newest = "-- @version 1.3\nlog(4)"))
    }

    /** Kolahal skipped a few versions, so the copy is an older one than the library had last. */
    @Test
    fun anOldVersionOfTheLibraryIsUnedited() {
        val s = script(oldest)
        val origin = LibraryTakeover.origin(s, library = oldest, shared = null, past = past)
        assertEquals(installed(oldest), origin)
        assertTrue(updates(s, origin, newest = last))
    }

    /** A copy from before Kolahal recorded what it installed, or whose record is of another version, is known by its text. */
    @Test
    fun aVersionOfTheLibraryNeedsNoRecord() {
        assertEquals(installed(previous), LibraryTakeover.origin(script(previous), library = null, shared = null, past = past))
        assertEquals(installed(previous), LibraryTakeover.origin(script(previous), library = last, shared = null, past = past))
    }

    /** It stays as it is, and shows as edited: its record is the text it was installed as. */
    @Test
    fun anEditedCopyKeepsTheEdits() {
        val s = script(mine)
        val origin = LibraryTakeover.origin(s, library = previous, shared = null, past = past)
        assertEquals(installed(previous), origin)
        assertTrue(!updates(s, origin, newest = last))
        assertTrue(!updates(s, origin, newest = previous))
    }

    @Test
    fun aPluginOfYourOwnWithTheNameIsLeftAlone() {
        assertNull(LibraryTakeover.origin(script("log('my own weather')"), library = null, shared = null, past = past))
        // Nor one that has no library plugin's name, whatever is recorded.
        assertNull(LibraryTakeover.origin(script(last, "my-weather"), library = last, shared = null, past = null))
    }

    @Test
    fun aPluginFromAnotherSourceIsLeftAlone() {
        val theirs = installed("log('ann')", source = "ann/plugins")
        assertNull(LibraryTakeover.origin(script("log('ann')"), library = null, shared = theirs, past = past))
        // Even with a record of a library plugin that had the name before, and even with its very text.
        assertNull(LibraryTakeover.origin(script("log('ann')"), library = last, shared = theirs, past = past))
        assertNull(LibraryTakeover.origin(script(last), library = last, shared = installed(last, source = "ann/plugins"), past = past))
    }

    /** One installed from kolahal-scripts is recorded already. */
    @Test
    fun aSharedCopyKeepsItsRecord() {
        assertNull(LibraryTakeover.origin(script(last), library = null, shared = installed(last), past = past))
        assertNull(LibraryTakeover.origin(script(mine), library = null, shared = installed(previous), past = past))
    }

    /**
     * Stopped after the new records were stored and before the library's were deleted, it runs again: with the same records, for
     * an unedited copy and an edited one.
     */
    @Test
    fun aRunThatWasStoppedGivesTheSameRecords() {
        for ((code, recorded) in listOf(last to last, oldest to oldest, mine to previous)) {
            val first = LibraryTakeover.origin(script(code), library = recorded, shared = null, past = past)!!
            val again = LibraryTakeover.origin(script(code), library = recorded, shared = first, past = past) ?: first
            assertEquals(first, again)
        }
        // Updated in between: the record of the update stays.
        val newer = "-- @version 1.3\nlog(4)"
        assertNull(LibraryTakeover.origin(script(newer), library = last, shared = installed(newer), past = past))
    }

    /** Run again after it was done, as after a restore, it changes nothing: the library's records are gone. */
    @Test
    fun aSecondRunChangesNothing() {
        for ((code, recorded) in listOf(last to last, mine to previous)) {
            val first = LibraryTakeover.origin(script(code), library = recorded, shared = null, past = past)
            assertNull(LibraryTakeover.origin(script(code), library = null, shared = first, past = past))
        }
    }

    /** A record is read back as it was stored. */
    @Test
    fun aRecordIsReadAsItWasStored() {
        assertEquals(installed(mine), ScriptCatalog.originIn(installed(mine).text()))
        assertNull(ScriptCatalog.originIn(null))
        assertNull(ScriptCatalog.originIn("not json"))
    }

    // ---- the versions kept in assets ----

    private val kept = LibraryTakeover.parsePast(sourceFile("src/main/assets/library-1.15.txt").readLines())

    @Test
    fun theVersionsOfTheLibraryAreKept() {
        assertEquals(60, kept.size)
        for ((file, versions) in kept) {
            assertTrue(file, Regex("[a-z0-9-]+\\.(lua|js)").matches(file))
            assertTrue(file, versions.isNotEmpty() && versions.all { Regex("[0-9a-f]{16}").matches(it) })
        }
        // Versions from the past are there too, as this one that the device tests install.
        val ip = sourceFile("src/androidTest/assets/library-past/ip.lua").readText()
        assertTrue(LibraryTakeover.fingerprint(ip) in kept.getValue("ip.lua"))
    }
}
