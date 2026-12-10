// LAST_UPDATED: [2026-12-10 Thu 22:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When home asks to make Kolahal the home app ([showsHomeBand]). */
class ShowsHomeBandTest {
    @Test
    fun itAsksOnlyWhileKolahalIsNotHomeAndCanBe() {
        assertTrue(showsHomeBand(isHome = false, canBeHome = true))
        assertFalse(showsHomeBand(isHome = true, canBeHome = true))
    }

    /** A work profile, private space or clone can't make Kolahal its home app, so home never asks there. */
    @Test
    fun aProfileIsNeverAsked() {
        assertFalse(showsHomeBand(isHome = false, canBeHome = false))
        assertFalse(showsHomeBand(isHome = true, canBeHome = false))
    }
}
