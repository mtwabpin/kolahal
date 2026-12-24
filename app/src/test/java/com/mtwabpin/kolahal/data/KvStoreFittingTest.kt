// LAST_UPDATED: [2026-12-25 Fri 00:41]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import org.junit.Assert.assertEquals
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
}
