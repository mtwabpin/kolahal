// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** A backup's size is counted, not copied to measure: it must come to what the file holds. */
class BackupSizeTest {
    @Test
    fun countedAsUtf8Encodes() {
        val samples = listOf(
            "",
            "plain",
            "café · naïve",
            "नमस्ते",
            "😀 emoji",
            "\uD83D lone high",
            "lone low \uDE00",
            "end high \uD83D"
        )
        for (s in samples) assertEquals(s, s.toByteArray().size.toLong(), utf8Size(s))
        val r = Random(3)
        val pool = "aé·न😀😀\u0000߿ࠀ￿"
        repeat(2_000) {
            val s = String(CharArray(r.nextInt(0, 40)) { pool[r.nextInt(pool.length)] })
            assertEquals(s.toByteArray().size.toLong(), utf8Size(s))
        }
    }

    /** Room for the rows twice: beside the database, then in it. A phone with less is told before anything is replaced. */
    @Test
    fun aRestoreNeedsRoomForItsRowsTwice() {
        val mb = 1024L * 1024
        assertEquals(21 * mb, Backup.roomFor(10 * mb))
    }

    private fun root(log: Int = 0, photos: Int = 0, items: Int = 0, stores: Map<String, Int> = emptyMap()) = mapOf(
        "shaderImages" to listOf(mapOf("shader" to "rings", "base64" to "x".repeat(photos))),
        "data" to mapOf(
            "tables" to mapOf(
                "logs" to listOf(mapOf("text" to "x".repeat(log))),
                "items" to listOf(mapOf("summary" to "x".repeat(items))),
            ),
            "scriptStores" to stores.mapValues { mapOf("cards" to "x".repeat(it.value)) },
        ),
    )

    /** A backup too large names what to make smaller: whatever takes the most of it, a plugin's store or files by the plugin's name. */
    @Test
    fun tooBigNamesWhatTakesMostOfIt() {
        val log = "Lower log.keep-lines or run 'clear all', then export again"
        assertEquals(log, BackupSize.hint(root(log = 5_000, photos = 4_000, items = 4_000, stores = mapOf("anki" to 4_000))))
        assertEquals("Remove shader photos ('shader set <name> <image> none'), then export again", BackupSize.hint(root(photos = 5_000, log = 4_000)))
        assertEquals(
            "Feeds take the most of it. Remove some you don't read ('feed rm <id>'), then export again",
            BackupSize.hint(root(items = 5_000, log = 4_000)),
        )
        val mb = 1024 * 1024
        assertEquals(
            "Plugin anki stores 3 MB of it. See 'plugin data anki', then export again",
            BackupSize.hint(root(log = mb, stores = mapOf("hn" to 2 * mb, "anki" to 3 * mb))),
        )
        fun plugin(name: String, web: Int) = mapOf("name" to name, "code" to "x", "web" to mapOf("a.html" to "x".repeat(web), "b.html" to "x".repeat(web)))
        assertEquals(
            "The files of plugin course are 4 MB of it. Delete it if you don't use it ('plugin rm course'), then export again",
            BackupSize.hint(root(log = mb, stores = mapOf("anki" to 3 * mb)) + ("scripts" to listOf(plugin("one", mb), mapOf("name" to "clock"), plugin("course", 2 * mb)))),
        )
        assertEquals(log, BackupSize.hint(null))
    }

    /** The count stands in for the text, which may be more than the memory holds: it is about as long. */
    @Test
    fun theCountIsAboutTheTextsLength() {
        assertEquals("""{"a":"नमस्ते","b":[1,true,null]}""".toByteArray().size.toDouble(), BackupSize.of(mapOf("a" to "नमस्ते", "b" to listOf(1, true, null))).toDouble(), 20.0)
        assertEquals(5_000_000.0, BackupSize.of(root(log = 5_000_000)).toDouble(), 500.0)
    }

    /** An item without its row would come back from its feed as new: only the summary goes, and only of one read and not saved. */
    @Test
    fun onlyReadItemsLoseTheirSummaries() {
        fun item(guid: String, read: Int, saved: Int) =
            linkedMapOf<String, Any?>("guid" to guid, "read" to read.toLong(), "saved" to saved.toLong(), "summary" to "words")
        val items = listOf(item("read", 1, 0), item("new", 0, 0), item("saved", 1, 1))
        FullBackup.dropReadSummaries(mapOf("data" to mapOf("tables" to mapOf("items" to items))))
        assertEquals(listOf("read", "new", "saved"), items.map { it["guid"] })
        assertEquals(listOf(null, "words", "words"), items.map { it["summary"] })
    }
}
