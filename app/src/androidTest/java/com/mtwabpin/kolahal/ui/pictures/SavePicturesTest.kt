// LAST_UPDATED: [2026-12-26 Sat 11:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.pictures

import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.pictures.Made
import com.mtwabpin.kolahal.script.PluginPictures
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException

/** Save in Make pictures ([replacePictures]): a set takes the place of the one before whole, or not at all. */
@RunWith(AndroidJUnit4::class)
class SavePicturesTest {
    private val folder = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "savepicturestest")
    private val write = { file: DocumentFile, webp: ByteArray -> File(file.uri.path!!).writeBytes(webp) }

    @Before
    fun oldSet() {
        folder.deleteRecursively()
        folder.mkdirs()
        for (name in listOf("page-1.webp", "page-2.webp", "sample.json")) File(folder, name).writeText("old")
    }

    @After
    fun removeIt() {
        folder.deleteRecursively()
    }

    private fun made(vararg files: String) = files.map { Made(PluginPictures.name(it)!!, "new".toByteArray()) }

    private fun there() = folder.listFiles()!!.associate { it.name to it.readText() }

    @Test
    fun aSetTakesThePlaceOfTheOneBefore() {
        // Of a save that was cut short.
        File(folder, "page-3.webp.part").writeText("half")
        replacePictures(DocumentFile.fromFile(folder), made("page-1.webp", "widget-1.webp"), write)
        assertEquals(mapOf("page-1.webp" to "new", "widget-1.webp" to "new", "sample.json" to "old"), there())
    }

    @Test
    fun aFailureLeavesTheOnesBefore() {
        val before = there()
        var written = 0
        assertThrows(IOException::class.java) {
            replacePictures(DocumentFile.fromFile(folder), made("page-1.webp", "widget-1.webp")) { file, webp ->
                if (++written == 2) throw IOException("full")
                write(file, webp)
            }
        }
        assertEquals(before, there())
    }
}
