// LAST_UPDATED: [2026-12-25 Fri 00:41]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A script's store has limits: [KvStore.MAX_KEYS] keys and [KvStore.MAX_SCOPE] bytes. Its size is
 * counted once and then kept up to date by each write, so these hold as a loop of store.set goes on.
 */
@RunWith(AndroidJUnit4::class)
class KvStoreLimitsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scope = "script:kvlimits-${System.nanoTime()}"
    private val kv = KvStore(context, scope)

    @After
    fun tearDown() {
        kv.deleteStartingWith("")
    }

    @Test
    fun aFullStoreTakesNoNewKeyUntilOneGoes() {
        for (i in 0 until KvStore.MAX_KEYS) kv.set("k$i", "v")
        val full = assertThrows(IllegalArgumentException::class.java) { kv.set("one-more", "v") }
        assertEquals("store full (over ${KvStore.MAX_KEYS} keys)", full.message)
        // A key it has can still change.
        kv.set("k1", "changed")
        assertEquals("changed", kv.get("k1"))
        // One gone makes room at once.
        kv.set("k2", null)
        kv.set("one-more", "v")
        assertEquals("v", kv.get("one-more"))
        assertEquals(KvStore.MAX_KEYS, kv.all().size)
    }

    /** The store of lines typed at the prompt has a plugin's limits: `lua` with a loop of store.set can't fill the phone either. */
    @Test
    fun thePromptsStoreHasTheLimitsToo() {
        val prompt = KvStore(context, Stores.PROMPT)
        val before = prompt.takeAll()
        try {
            for (i in 0 until KvStore.MAX_KEYS) prompt.set("k$i", "v")
            assertThrows(IllegalArgumentException::class.java) { prompt.set("one-more", "v") }
        } finally {
            prompt.replaceAll(before)
        }
    }

    /** It had no limit until 1.17.1. With more than that in it, a line that counts something there goes on counting. */
    @Test
    fun aPromptsStorePastItsLimitsStillChanges() {
        val prompt = KvStore(context, Stores.PROMPT)
        val before = prompt.takeAll()
        try {
            prompt.replaceAll((0..KvStore.MAX_KEYS + 10).associate { "k$it" to "9" })
            prompt.set("k1", "10")
            assertEquals("10", prompt.get("k1"))
            assertThrows(IllegalArgumentException::class.java) { prompt.set("one-more", "v") }
        } finally {
            prompt.replaceAll(before)
        }
    }

    /** The size the database counts is what the plugin's sheet shows, the same as counting every value read. */
    @Test
    fun itsSizeIsCountedAsItsValuesAre() {
        assertEquals(0 to 0L, kv.size())
        kv.set("a", "x")
        kv.set("é", "日本")
        kv.set("long", "y".repeat(5_000))
        val read = com.mtwabpin.kolahal.script.PluginData.size(kv.all())
        assertEquals(read.keys to read.bytes, kv.size())
        assertEquals(3 to (2L + 8L + 5_004L), kv.size())
    }

    @Test
    fun theBytesCountAsValuesChange() {
        val big = "x".repeat(KvStore.MAX_VALUE - 16)
        val fits = (KvStore.MAX_SCOPE / KvStore.MAX_VALUE).toInt()
        for (i in 0 until fits) kv.set("b$i", big)
        assertThrows(IllegalArgumentException::class.java) { kv.set("b-more", big) }
        // A value made smaller frees its bytes.
        kv.set("b0", "small")
        kv.set("b-more", big)
        assertEquals(big.length, kv.get("b-more")?.length)
    }
}
