// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** A counter card's numbers ([CounterNumbers]) and the time a countdown that counts up shows ([CountUp]). */
class CounterAndCountUpTest {
    private fun n(text: String) = BigDecimal(text)

    /** Decimals are exact, needless zeros go, and a number too large for a card is none. */
    @Test
    fun numbersAreExactInDecimals() {
        assertEquals(n("0.3"), CounterNumbers.exact(0.1 + 0.2))
        assertEquals(n("5"), CounterNumbers.exact(5.0))
        assertEquals(n("100"), CounterNumbers.exact(100.0))
        assertEquals(n("0"), CounterNumbers.exact(0.0))
        assertNull(CounterNumbers.exact(null))
        assertNull(CounterNumbers.exact(1e13))
        assertNull(CounterNumbers.exact(Double.NaN))
    }

    /** A tap stops at the limit, and a number already past it stays where it is. */
    @Test
    fun aTapStopsAtTheLimits() {
        fun next(from: String, by: String) = CounterNumbers.next(n(from), n(by), min = n("0"), max = n("10"))
        assertEquals(n("6"), next("5", "1"))
        assertEquals(n("10"), next("8", "5"))
        assertEquals(n("0"), next("3", "-5"))
        assertEquals(n("12"), next("12", "1"))
        assertEquals(n("11"), next("12", "-1"))
        assertEquals(n("-1"), CounterNumbers.next(n("0"), n("-1"), min = null, max = null))
    }

    /** The script gets the words of the tap and the number, without needless zeros. */
    @Test
    fun theNumberFollowsTheWords() {
        assertEquals("set 6", CounterNumbers.args("set", n("6.0")))
        assertEquals("set 2.5", CounterNumbers.args("set", n("2.5")))
        assertEquals("set 100", CounterNumbers.args("set", n("100")))
    }

    /** The clock's hours go on past a day; any other style is whole days. Before the moment it is 0. */
    @Test
    fun theTimeSinceAMoment() {
        fun clock(passed: Long) = CountUp.count(1_000, 1_000 + passed, "clock")
        assertEquals(WidgetWords.Count("1:24:07", null, ticks = true), clock(5_047))
        assertEquals("75:00:01", clock(270_001).text)
        assertEquals("0:00:00", clock(-5).text)
        assertEquals(WidgetWords.Count("12", "days", ticks = false), CountUp.count(0, 12 * 86_400L + 5, "days"))
        assertEquals("1 day", CountUp.count(0, 86_400, null).text)
        assertEquals("0 days", CountUp.count(0, 86_399, null).text)
    }
}
