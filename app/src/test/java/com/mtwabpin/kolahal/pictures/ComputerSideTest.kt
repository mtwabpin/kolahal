// LAST_UPDATED: [2026-12-26 Sat 11:44]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.pictures.PicturesProvider.Path
import com.mtwabpin.kolahal.pictures.PicturesStatus.State
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.terminal.pictures.SampleRun
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** What a computer reaches over adb for a plugin's pictures ([PicturesProvider], [PicturesStatus]): the agreement with tools/pictures.mjs in kolahal-scripts. */
class ComputerSideTest {
    private fun path(vararg segments: String) = Path.of(segments.toList())?.let { it.kind to it.name }

    @Test
    fun onlyThreeAddressesAreThere() {
        assertEquals(Path.Kind.IN to "spent", path("in", "spent.zip"))
        assertEquals(Path.Kind.STATUS to "spent", path("status", "spent"))
        assertEquals(Path.Kind.OUT to "spent", path("out", "spent.zip"))
        for (other in listOf(listOf("in", "spent"), listOf("in", "../spent.zip"), listOf("out", "..zip"), listOf("in", ".zip"), listOf("spent.zip"), listOf("in", "a", "b.zip"), listOf("files", "spent"), emptyList()))
            assertNull(other.toString(), path(*other.toTypedArray()))
    }

    @Test
    fun theStatusIsAsAgreed() {
        assertEquals(mapOf("state" to "none"), Json.decode(PicturesStatus(State.NONE).json()))
        val done = PicturesStatus(State.DONE, "Its page didn't open.", listOf("widget-1.webp"))
        assertEquals(mapOf("state" to "done", "said" to "Its page didn't open.", "pictures" to listOf("widget-1.webp")), Json.decode(done.json()))
        assertEquals(done, PicturesStatus.parse(done.json()))
        assertEquals(PicturesStatus(State.ASKING), PicturesStatus.parse(PicturesStatus(State.ASKING).json()))
        assertNull(PicturesStatus.parse("{"))
        assertNull(PicturesStatus.parse(null))
        assertEquals(listOf("none", "asking", "working", "done", "failed", "cancelled"), State.entries.map { it.id })
    }

    /** The note a sample run leaves for the next start, if its process dies. */
    @Test
    fun theNoteOfASampleRunIsReadBack() {
        val left = Left("spent", Left.hashOf(CODE), 12, setOf("", "a1"), 400)
        assertEquals(left, Left.decode(left.encode()))
        val early = left.copy(id = null, placed = emptySet())
        assertEquals(early, Left.decode(early.encode()))
        assertNull(Left.decode("{"))
    }

    /** Only the run's own plugin is taken away: by its id, and by its code when the process died before the id was noted. */
    @Test
    fun aSampleRunKnowsItsOwnPlugin() {
        val left = Left("spent", Left.hashOf(CODE), 12, emptySet(), 0)
        assertTrue(left.isIts(12, CODE))
        // Edited while it was there.
        assertTrue(left.isIts(12, "log('mine')"))
        assertFalse(left.isIts(13, CODE))
        val early = left.copy(id = null)
        assertTrue(early.isIts(13, CODE))
        assertFalse(early.isIts(13, "log('mine')"))
    }

    /** A second request hears the refusal for a moment, and then the first run's status is read again. */
    @Test
    fun aRefusalIsHeardForAMoment() {
        var now = 1_000L
        val refusals = Refusals { now }
        assertFalse(refusals.isRefused("spent"))
        refusals.refuse("spent")
        assertTrue(refusals.isRefused("spent"))
        assertFalse(refusals.isRefused("tally"))
        now += Refusals.SHOWN_MS
        assertFalse(refusals.isRefused("spent"))
        refusals.refuse("spent")
        refusals.end("spent")
        assertFalse(refusals.isRefused("spent"))
        assertEquals("Pictures of spent are being made already", MadePictures.busy("spent"))
    }

    @Test
    fun theZipIsKeptForTenMinutes() {
        val written = 5_000_000L
        assertFalse(MadePictures.isOld(written, written))
        assertFalse(MadePictures.isOld(written, written + 10 * 60_000 - 1))
        assertTrue(MadePictures.isOld(written, written + 10 * 60_000))
        // Written just after the time was read: the zip that a computer sends while Kolahal starts.
        assertFalse(MadePictures.isOld(written, written - 1))
        // From before the clock went back.
        assertTrue(MadePictures.isOld(written, written - 10 * 60_000))
    }

    /** The question says that what the plugin reads can be in the pictures, when it can read any of yours. */
    @Test
    fun whatReadsThePhoneIsSaid() {
        for (item in listOf("todos", "calendar", "notifications", "usage", "notes", "reminders", "feeds", "apps", "backup")) assertTrue(item, SampleRun.readsPhone(listOf("internet", item)))
        assertFalse(SampleRun.readsPhone(emptyList()))
        // The last three are private, but a sample run doesn't get them.
        assertFalse(SampleRun.readsPhone(listOf("internet", "schedule", "clipboard", "files", "termux")))
    }

    private companion object {
        const val CODE = "-- @command\nlog('hello')"
    }

    /** No app can reach the window or the provider: only adb's shell has the permission. */
    @Test
    fun bothAreBehindDump() {
        val android = "http://schemas.android.com/apk/res/android"
        val manifest = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }.newDocumentBuilder().parse(sourceFile("src/main/AndroidManifest.xml"))
        fun named(tag: String, name: String): Element = manifest.getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }
            .single { it.getAttributeNS(android, "name") == name }
        for (one in listOf(named("activity", ".ui.pictures.PluginPicturesActivity"), named("provider", ".pictures.PicturesProvider"))) {
            assertEquals("true", one.getAttributeNS(android, "exported"))
            assertEquals("android.permission.DUMP", one.getAttributeNS(android, "permission"))
            assertEquals(0, one.getElementsByTagName("intent-filter").length)
        }
        val drawer = named("service", ".ui.pictures.PictureDrawService")
        assertEquals("false" to ":pictures", drawer.getAttributeNS(android, "exported") to drawer.getAttributeNS(android, "process"))
        assertTrue(named("provider", ".pictures.PicturesProvider").getAttributeNS(android, "authorities") == "\${applicationId}.pictures")
    }
}
