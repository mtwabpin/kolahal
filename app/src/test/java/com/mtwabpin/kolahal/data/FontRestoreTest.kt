// LAST_UPDATED: [2026-12-22 Tue 13:50]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The font a backup brings takes the place of the imported one only once it is saved whole. */
class FontRestoreTest {
    private val dir: File = Files.createTempDirectory("fonts").toFile()
    private val old = "old font".toByteArray()
    private val new = "new font".toByteArray()

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun names() = dir.list().orEmpty().sorted()

    /** One font at a time: the other kind's file goes, and so does the unfinished one. */
    @Test
    fun theFontBeforeIsReplaced() {
        File(dir, "custom.ttf").writeBytes(old)
        FontFiles.restore(dir, "custom.otf", new)
        assertEquals(listOf("custom.otf"), names())
        assertArrayEquals(new, File(dir, "custom.otf").readBytes())
        FontFiles.restore(dir, "custom.otf", old)
        assertEquals(listOf("custom.otf"), names())
        assertArrayEquals(old, File(dir, "custom.otf").readBytes())
    }

    /** The folder the fonts are in is made when there is none. */
    @Test
    fun theFirstFontIsSaved() {
        val none = File(dir, "none")
        FontFiles.restore(none, "custom.ttf", new)
        assertArrayEquals(new, File(none, "custom.ttf").readBytes())
    }

    /** A write that fails keeps the font there was. A folder in the unfinished file's place stands for the full disk. */
    @Test
    fun aFailedWriteKeepsTheFontBefore() {
        File(dir, "custom.ttf").writeBytes(old)
        File(dir, "restore.tmp/in-the-way").mkdirs()
        assertTrue(runCatching { FontFiles.restore(dir, "custom.ttf", new) }.isFailure)
        assertArrayEquals(old, File(dir, "custom.ttf").readBytes())
    }

    /** So does one that can't be moved into place. */
    @Test
    fun aFailedMoveKeepsTheFontBefore() {
        File(dir, "custom.ttf").writeBytes(old)
        File(dir, "custom.otf/in-the-way").mkdirs()
        assertTrue(runCatching { FontFiles.restore(dir, "custom.otf", new) }.isFailure)
        assertArrayEquals(old, File(dir, "custom.ttf").readBytes())
    }
}
