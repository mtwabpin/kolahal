// LAST_UPDATED: [2026-12-26 Sat 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.pictures

import com.mtwabpin.kolahal.pictures.PicturesProvider.Path
import com.mtwabpin.kolahal.pictures.PicturesStatus.State
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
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
        val left = Left("spent", 12, setOf("", "a1"), 400, mapOf(1L to true, 2L to false))
        assertEquals(left, Left.decode(left.encode()))
        val early = Left("spent", null, emptySet(), 0, emptyMap())
        assertEquals(early, Left.decode(early.encode()))
        assertNull(Left.decode("{"))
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
