// LAST_UPDATED: [2026-12-23 Wed 23:27]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** How a lead and the rows under it share Split's large list ([splitLeadDp]). */
class SplitLeadTest {
    /** One reminder under the next one: its tile was 86 dp under a lead of 64. */
    @Test
    fun oneRowIsNotStretched() {
        assertEquals(90f, splitLeadDp(150f, 1, 44f, 64f), 0.01f)
        assertEquals(66f, splitLeadDp(154f, 2, 44f, 64f), 0.01f)
    }

    @Test
    fun aRowIsNeverUnderItsLeastHeight() {
        assertEquals(68f, splitLeadDp(204f, 3, 44f, 64f), 0.01f)
        assertEquals(64f, splitLeadDp(196f, 3, 44f, 64f), 0.01f)
    }

    /** The lead keeps its least height, and alone it has the whole card. */
    @Test
    fun theLeadKeepsItsLeast() {
        assertEquals(64f, splitLeadDp(108f, 1, 44f, 64f), 0.01f)
        assertEquals(150f, splitLeadDp(150f, 0, 44f, 64f), 0.01f)
    }
}
