// LAST_UPDATED: [2026-12-25 Fri 00:33]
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

    /** A backup too big to import names what to make smaller: the shader photos when they are more than half of it, else the log. */
    @Test
    fun tooBigNamesWhatTakesMostOfIt() {
        val mb = 1024L * 1024
        val photos = "Remove shader photos ('shader set <name> <image> none'), then export again"
        val log = "Lower log.keep-lines or run 'clear all', then export again"
        assertEquals(photos, Backup.tooBigHint(70 * mb, 40 * mb))
        assertEquals(log, Backup.tooBigHint(70 * mb, 35 * mb))
        assertEquals(log, Backup.tooBigHint(70 * mb, 0))
    }
}
