// LAST_UPDATED: [2026-12-26 Sat 10:36]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.ui.scripts.pictureSaid
import com.mtwabpin.kolahal.ui.scripts.pictureTiles
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

/** The pictures of a shared plugin: what a list may say of them, their order in the row, and how they are kept ([CatalogPicture], [KeptPictures]). */
class CatalogPicturesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val sha = "a".repeat(64)

    private fun listed(
        name: Any? = "page-1.webp", path: Any? = "scripts/spent/pictures/$name", size: Any? = 100, sha: Any? = this.sha,
        width: Any? = 824, height: Any? = 1830,
    ) = mapOf("name" to name, "path" to path, "size" to size, "sha256" to sha, "width" to width, "height" to height)

    private fun read(vararg items: Any?) = CatalogPicture.read("spent", items.toList())

    private fun names(vararg files: String) = read(*files.map { listed(it) }.toTypedArray())

    @Test
    fun aListNamesThem() {
        assertEquals(emptyList<CatalogPicture>(), CatalogPicture.read("spent", null))
        assertEquals(
            listOf(CatalogPicture(PluginPictures.Name(PluginPictures.Kind.PAGE, 1), "scripts/spent/pictures/page-1.webp", 100, sha, 824, 1830)),
            read(listed()),
        )
    }

    /** Anything wrong takes all the pictures away. */
    @Test
    fun aWrongOneLeavesThemAllOut() {
        assertEquals(1, read(listed()).size)
        for (wrong in listOf(
            listed("cover.webp"), listed("page-1.png"), listed("page-4.webp"), listed("../page-1.webp"), listed(null),
            listed(path = "scripts/other/pictures/page-1.webp"), listed(path = "page-1.webp"), listed(path = null),
            listed(size = 0), listed(size = PluginPictures.MAX_BYTES + 1), listed(size = "100"), listed(size = null),
            listed(sha = "abc"), listed(sha = null),
            listed(width = 0), listed(width = 1081), listed(width = null), listed(height = 0), listed(height = 2401), listed(height = null),
            "page-1.webp", null,
        )) {
            assertEquals("$wrong", emptyList<CatalogPicture>(), read(wrong))
            assertEquals("$wrong", emptyList<CatalogPicture>(), read(listed("widget-1.webp"), wrong))
        }
        assertEquals(emptyList<CatalogPicture>(), CatalogPicture.read("spent", "page-1.webp"))
    }

    @Test
    fun theirNumbersHaveNoGaps() {
        assertEquals(emptyList<CatalogPicture>(), names("page-2.webp"))
        assertEquals(emptyList<CatalogPicture>(), names("page-1.webp", "page-3.webp"))
        assertEquals(emptyList<CatalogPicture>(), names("page-1.webp", "page-1.webp"))
        assertEquals(2, names("page-1.webp", "page-2.webp").size)
    }

    @Test
    fun togetherTheyHaveALimit() {
        val four = listOf("page-1.webp", "page-2.webp", "page-3.webp", "widget-1.webp").map { listed(it, size = PluginPictures.MAX_BYTES) }
        assertEquals(4, read(*four.toTypedArray()).size)
        assertEquals(0, read(*four.toTypedArray(), listed("command-1.webp", size = 1)).size)
    }

    /** Pages, widgets, then what the command prints, however the list has them. The widgets share a tile. */
    @Test
    fun theOrderIsAlwaysTheSame() {
        val mixed = names("command-2.webp", "widget-2.webp", "page-2.webp", "command-1.webp", "widget-1.webp", "page-1.webp")
        assertEquals(
            listOf("page-1.webp", "page-2.webp", "widget-1.webp", "widget-2.webp", "command-1.webp", "command-2.webp"),
            mixed.map { it.name.file },
        )
        assertEquals(
            listOf(listOf("page-1.webp"), listOf("page-2.webp"), listOf("widget-1.webp", "widget-2.webp"), listOf("command-1.webp"), listOf("command-2.webp")),
            pictureTiles(mixed).map { tile -> tile.map { it.name.file } },
        )
        assertEquals(listOf(listOf("command-1.webp")), pictureTiles(names("command-1.webp")).map { tile -> tile.map { it.name.file } })
        assertEquals("Page of Expenses, picture 1 of 6", pictureSaid(mixed[0], "Expenses", 0, 6))
        assertEquals("Widget of Expenses, picture 3 of 6", pictureSaid(mixed[2], "Expenses", 2, 6))
        assertEquals("Command of Expenses, picture 6 of 6", pictureSaid(mixed[5], "Expenses", 5, 6))
    }

    /** Another picture is no update: only the file and what it brings are. */
    @Test
    fun theyAreNoPartOfTheVersion() {
        fun entry(pictures: List<CatalogPicture>) = ScriptCatalog.Entry(
            "spent", ScriptLang.LUA, "scripts/spent/spent.lua", title = "Expenses", desc = "", author = "", version = "1.0",
            tags = emptyList(), uses = emptyList(), on = emptyList(), command = false, every = null, at = emptyList(),
            requires = null, sha256 = sha, pictures = pictures,
        )
        val with = entry(names("page-1.webp"))
        assertEquals(entry(emptyList()).stamp, with.stamp)
        assertEquals(emptyList<ScriptCatalog.PackFile>(), with.files)
    }

    private fun picture(bytes: ByteArray) =
        CatalogPicture(PluginPictures.Name(PluginPictures.Kind.PAGE, 1), "p", bytes.size.toLong(), sha256Hex(bytes), 1, 1)

    /** One is downloaded once, and again when its file was damaged. */
    @Test
    fun aKeptOneIsNotDownloadedAgain() {
        val kept = KeptPictures(folder.root)
        val bytes = byteArrayOf(1, 2, 3)
        val p = picture(bytes)
        var downloads = 0
        repeat(2) { assertArrayEquals(bytes, kept.bytes(p) { downloads++; bytes }) }
        assertEquals(1, downloads)
        File(folder.root, p.sha256).writeBytes(byteArrayOf(9))
        assertArrayEquals(bytes, kept.bytes(p) { downloads++; bytes })
        assertEquals(2, downloads)
        assertEquals(listOf(p.sha256), folder.root.list()?.toList())
    }

    @Test
    fun aFailedDownloadKeepsNothing() {
        val p = picture(byteArrayOf(1))
        assertThrows(IOException::class.java) { KeptPictures(folder.root).bytes(p) { throw IOException("no network") } }
        assertEquals(0, folder.root.list()?.size)
    }

    /** Over the limit, the least recently used goes first. */
    @Test
    fun theOldestGoFirst() {
        val kept = KeptPictures(folder.root, most = 250)
        val all = (1..3).map { n -> ByteArray(100) { n.toByte() } }
        fun file(n: Int) = File(folder.root, picture(all[n]).sha256)
        kept.bytes(picture(all[0])) { all[0] }
        kept.bytes(picture(all[1])) { all[1] }
        file(0).setLastModified(1_000_000)
        file(1).setLastModified(2_000_000)
        // Looked at again: now the second is the oldest.
        kept.bytes(picture(all[0])) { throw IOException("it is kept") }
        kept.bytes(picture(all[2])) { all[2] }
        assertTrue(file(0).exists())
        assertFalse(file(1).exists())
        assertTrue(file(2).exists())
    }
}
