// LAST_UPDATED: [2026-12-11 Fri 15:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import com.mtwabpin.kolahal.usage.AndroidBuckets.App
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The Usage list's app rows are kept by package, so a tap on another bar moves them rather than drawing new ones. */
class UsageRowKeysTest {
    private fun app(pkg: String, inFront: Long, lastUsed: Long) = App(pkg, pkg, inFront, lastUsed, null, null, null, null)

    @Test
    fun theSameAppHasOneKeyInEveryBucket() {
        // Today and yesterday: other numbers, another place in the list.
        assertEquals(appKey(app("com.example.maps", 60_000, 1_000)), appKey(app("com.example.maps", 7_200_000, 99_000)))
    }

    @Test
    fun appsHaveTheirOwnKeys() {
        assertNotEquals(appKey(app("com.example.maps", 60_000, 1_000)), appKey(app("com.example.mail", 60_000, 1_000)))
    }

    @Test
    fun aKeyIsNoOtherItemOfTheList() {
        // The list's other items have fixed keys; a package can't be one of them.
        for (fixed in listOf("line", "what", "access", "loading", "empty", "chart", "picked", "no-apps", "all", "events-note", "timeline-header", "timeline")) {
            assertNotEquals(fixed, appKey(app(fixed, 1, 1)))
        }
    }
}
