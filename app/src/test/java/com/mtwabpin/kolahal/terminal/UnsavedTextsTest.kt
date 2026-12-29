// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.EditorTexts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The texts that an editor's save didn't write, kept for the next time ([UnsavedTexts]). */
class UnsavedTextsTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun theyComeBackAsTheyWere() {
        val file = folder.root.resolve("editor-unsaved/1.json")
        val texts = UnsavedTexts(file)
        assertNull(texts.read())
        val large = "return [[ü\u0000\"\\\n]]\r\n".repeat(20_000)
        texts.keep(FilesToSave(SaveRequest("log(2)", "log(1)"), mapOf("forecast" to SaveRequest(large, "return 1", overwrite = true))))
        val back = texts.read()!!
        assertEquals(SaveRequest("log(2)", "log(1)"), back.main)
        // An answer to an earlier question isn't one to the next.
        assertEquals(mapOf("forecast" to SaveRequest(large, "return 1")), back.others)
        texts.keep(FilesToSave(null, mapOf("lesson.html" to SaveRequest(large, "<p>1</p>"))))
        assertEquals(mapOf("lesson.html" to SaveRequest(large, "<p>1</p>")), texts.read()!!.others)
        texts.keep(FilesToSave(null, mapOf("a" to SaveRequest("", "x"))))
        assertNull(texts.read()!!.main)
        assertEquals(setOf("a"), texts.read()!!.others.keys)
        texts.keep(FilesToSave(null))
        assertFalse(file.exists())
        assertNull(texts.read())
    }

    /** A start deletes what is there of plugins that are gone, half-written files and drafts too, and nothing else. */
    @Test
    fun aStartDeletesThoseOfDeletedPlugins() {
        val unsaved = folder.newFolder("editor-unsaved")
        val drafts = folder.newFolder("editor-drafts")
        for (name in listOf("1.json", "2.json", "12.json", "2.json.part", "other.json")) unsaved.resolve(name).writeText("{}")
        for (name in listOf("1", "2")) drafts.resolve(name).apply { mkdir(); resolve("a").writeText("a") }
        EditorTexts.sweep(listOf(unsaved, drafts, folder.root.resolve("none"))) { it == 1L }
        assertEquals(setOf("1.json", "other.json"), unsaved.list()!!.toSet())
        assertEquals(listOf("1"), drafts.list()!!.toList())
        assertTrue(drafts.resolve("1/a").exists())
    }

    /** No space, or no folder: it says so by throwing, and a damaged file is none. */
    @Test
    fun whatCantBeKeptIsSaid() {
        val inAFile = UnsavedTexts(folder.newFile("editor-unsaved").resolve("1.json"))
        assertTrue(runCatching { inAFile.keep(FilesToSave(SaveRequest("a", "b"))) }.isFailure)
        assertNull(inAFile.read())
        assertNull(UnsavedTexts(folder.newFile("2.json").apply { writeText("{\"main\"") }).read())
    }
}
