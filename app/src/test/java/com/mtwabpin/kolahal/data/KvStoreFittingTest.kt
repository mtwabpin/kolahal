// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What of a backup's store a plugin's store here takes: the same limits as when the plugin stores it ([KvStore.set]). */
class KvStoreFittingTest {
    @Test
    fun aStoreWithinTheLimitsComesWhole() {
        val stored = (1..KvStore.MAX_KEYS).associate { "k$it" to "v" }
        assertEquals(stored, KvStore.fitting(stored))
        assertEquals(emptyMap<String, String>(), KvStore.fitting(emptyMap()))
    }

    @Test
    fun whatIsTooLargeIsLeftOutAndTheRestComes() {
        val largest = "x".repeat(KvStore.MAX_VALUE)
        assertEquals(
            setOf("a", "largest", "z"),
            KvStore.fitting(linkedMapOf("a" to "1", "over" to largest + "x", "largest" to largest, "k".repeat(KvStore.MAX_KEY + 1) to "1", "z" to "1")).keys,
        )
        // Counted as stored: these characters take three bytes each.
        assertEquals(emptySet<String>(), KvStore.fitting(mapOf("a" to "न".repeat(KvStore.MAX_VALUE / 2))).keys)
        // No more keys than a store holds, and no more bytes, keys included.
        assertEquals(KvStore.MAX_KEYS, KvStore.fitting((0..KvStore.MAX_KEYS).associate { "k$it" to "v" }).size)
        assertEquals(15, KvStore.fitting((1..17).associate { "k$it" to largest }).size)
    }

    /** The prompt's store had no limit until 1.17.1. One that is past it takes no new key, but what is there can still change. */
    @Test
    fun aStorePastItsLimitKeepsWorking() {
        val keys = KvStore.MAX_KEYS
        val most = KvStore.MAX_SCOPE
        assertEquals(null, KvStore.full(keys - 1, 100, old = null, more = 10))
        assertEquals("store full (over 1000 keys)", KvStore.full(keys, 100, old = null, more = 10))
        assertEquals(null, KvStore.full(keys + 500, 100, old = 2, more = 10))
        assertEquals("store full (over 16 MB)", KvStore.full(3, most, old = null, more = 1))
        assertEquals("store full (over 16 MB)", KvStore.full(3, most, old = 5, more = 6))
        assertEquals(null, KvStore.full(3, most, old = 5, more = 5))
        assertEquals(null, KvStore.full(3, most - 10, old = 5, more = 10))
    }

    /** A kept answer is used until it is old. One kept while the clock was ahead is asked for again once the clock is right. */
    @Test
    fun aKeptAnswerFromTheFutureIsNotFresh() {
        val now = 1_800_000_000_000L
        val hour = 3_600_000L
        assertTrue(KvStore.isFresh(now, now, hour))
        assertTrue(KvStore.isFresh(now - hour + 1, now, hour))
        assertFalse(KvStore.isFresh(now - hour, now, hour))
        assertFalse(KvStore.isFresh(now + 1, now, hour))
        assertFalse(KvStore.isFresh(now + 365 * 24 * hour, now, hour))
        assertFalse(KvStore.isFresh(now, now, 0))
    }

    /** What a value takes in the database: a half of a pair alone is three bytes there. */
    @Test
    fun aValueIsCountedAsTheDatabaseStoresIt() {
        for (s in listOf("", "plain", "नमस्ते", "😀 emoji")) assertEquals(s, s.toByteArray().size, KvStore.storedSize(s))
        assertEquals(3, KvStore.storedSize("\uD83D"))
        assertEquals(8, KvStore.storedSize("a\uDE00\uD83Db"))
        assertEquals(emptySet<String>(), KvStore.fitting(mapOf("a" to "\uD83D".repeat(KvStore.MAX_VALUE / 2))).keys)
        assertEquals("other letters, three bytes each", 9, KvStore.storedSize("\uFFFEab"))
        assertTrue(FullBackup.oversized("notes", mapOf("text" to "\uFFFE" + "a".repeat(700_000))))
        assertEquals("\uFFFDab", KvStore.readable("\uFFFEab"))
        assertEquals("a\uFFFEb", KvStore.readable("a\uFFFEb"))
    }

    /** What a backup's row may be: no value, and no row, that couldn't be read back, and no number the database can't go on from. */
    @Test
    fun aRowOfAFileIsMeasuredWhole() {
        val most = "x".repeat(KvStore.MAX_VALUE)
        assertFalse(FullBackup.oversized("items", mapOf("title" to most, "link" to "a")))
        assertTrue(FullBackup.oversized("items", mapOf("title" to most + "x")))
        assertTrue("each fits, together they don't", FullBackup.oversized("items", mapOf("title" to most, "link" to most)))
        assertTrue(FullBackup.oversized("logs", mapOf("text" to "x".repeat(LogRepository.MAX_FIELD + 1))))
        for (id in listOf(null, 0L, 7L, 7.0, "7", 1_000_000_000L)) assertTrue("$id", FullBackup.numbered(mapOf("id" to id)))
        for (id in listOf(-1L, Long.MAX_VALUE, 9.3e18, "9223372036854775807", " 9223372036854775807", "9.0", "")) assertFalse("$id", FullBackup.numbered(mapOf("id" to id)))
    }
}
