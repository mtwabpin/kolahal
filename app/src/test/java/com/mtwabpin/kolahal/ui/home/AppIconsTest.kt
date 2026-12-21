// LAST_UPDATED: [2026-12-21 Mon 13:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertTrue
import org.junit.Test

/** The room of the app icon cache ([AppIcons.CACHE_BYTES]). */
class AppIconsTest {
    private fun bytes(dp: Int, density: Float): Int {
        val px = Math.round(dp * density)
        return px * px * 4
    }

    /** 150 apps on a 3x phone fit at both sizes in use at once: the Apps page's grid (48 dp) and the selector (32 dp). */
    @Test
    fun everyAppFitsOnThePageAndInTheSelector() {
        val needed = 150 * (bytes(48, 3f) + bytes(32, 3f))
        assertTrue("$needed bytes in a cache of ${AppIcons.CACHE_BYTES}", needed <= AppIcons.CACHE_BYTES)
    }
}
