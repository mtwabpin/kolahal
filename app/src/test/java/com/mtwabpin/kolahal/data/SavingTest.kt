// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException

/** A save that fails is said, with the reason, and a file is written whole or not at all. */
class SavingTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun aSaveThatWorksSaysNothing() {
        val said = ArrayList<String>()
        assertEquals(7, Saving.orSay("Couldn't save the note", { said += it }) { 7 })
        assertEquals(emptyList<String>(), said)
    }

    @Test
    fun aFailedOneSaysWhatAndWhy() {
        val said = ArrayList<String>()
        assertNull(Saving.orSay<Int>("Couldn't save the note", { said += it }) { throw IllegalStateException("no such table: notes") })
        assertEquals(listOf("Couldn't save the note\nno such table: notes"), said)
    }

    /** As SQLite says it, as a file's write says it, and with another exception around it. */
    @Test
    fun aFullStorageIsSaidInPlainWords() {
        for (e in listOf(
            RuntimeException("database or disk is full (code 13 SQLITE_FULL)"),
            IOException("write failed: ENOSPC (No space left on device)"),
            RuntimeException("can't save", IOException("open failed: ENOSPC (No space left on device)")),
        )) assertEquals("Couldn't save the todo\nThe phone's storage is full", Saving.failed("Couldn't save the todo", e))
    }

    @Test
    fun aFailureWithNoMessageNamesItself() {
        assertEquals("Couldn't save the todo\nIOException", Saving.failed("Couldn't save the todo", IOException()))
    }

    @Test
    fun aCancellationIsNotAFailedSave() {
        assertThrows(CancellationException::class.java) {
            Saving.orSay<Int>("Couldn't save the note", { throw AssertionError(it) }) { throw CancellationException() }
        }
    }

    @Test
    fun aFileIsMadeWithItsFolderAndReplaced() {
        val file = File(folder.root, "a/b.txt")
        Saving.file(file, "one")
        Saving.file(file, "two")
        assertEquals("two", file.readText())
        assertEquals(listOf("b.txt"), file.parentFile!!.list()!!.toList())
    }

    @Test
    fun aFailedWriteKeepsTheFile() {
        val file = File(folder.root, "b.txt").apply { writeText("one") }
        // Nothing can be written beside it: a folder that isn't empty has the name.
        File(folder.root, "b.txt.part/x").mkdirs()
        assertThrows(IOException::class.java) { Saving.file(file, "two") }
        assertEquals("one", file.readText())
    }
}
