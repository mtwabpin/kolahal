// LAST_UPDATED: [2026-12-17 Thu 19:59]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.data.Keys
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

    /** With `home.ask-default` off, home never asks, though Kolahal isn't the home app. */
    @Test
    fun itNeverAsksWithTheSettingOff() {
        assertFalse(showsHomeBand(isHome = false, canBeHome = true, ask = false))
        assertTrue(Keys.HOME_ASK_DEFAULT.default)
        assertTrue(Keys.HOME_ASK_DEFAULT in Keys.ALL)
        assertTrue(Keys.HOME_ASK_DEFAULT in Keys.CONFIG_ONLY)
    }
}
