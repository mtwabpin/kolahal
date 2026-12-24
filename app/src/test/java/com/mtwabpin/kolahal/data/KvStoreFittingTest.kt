// LAST_UPDATED: [2026-12-25 Fri 00:33]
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
}
