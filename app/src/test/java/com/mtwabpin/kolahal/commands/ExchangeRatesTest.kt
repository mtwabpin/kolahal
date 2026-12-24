// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

/** The rates `= 100 usd in eur` converts with: new ones, kept ones, and old ones without internet. */
class ExchangeRatesTest {
    private val zone = ZoneId.of("Asia/Kolkata")
    private val today = LocalDate.of(2026, 12, 25)

    private fun at(day: LocalDate, hour: Int = 12) =
        LocalDateTime.of(day, java.time.LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()

    private val now = at(today, 20)
    private fun of(at: Long) = ExchangeRates(at, mapOf("EUR" to 0.5))
    private val offline: () -> ExchangeRates = { throw IOException("offline") }

    @Test
    fun keptRatesAreUsedForSixHours() {
        val kept = of(now - ExchangeRates.FRESH_MS + 1)
        assertSame(kept, ExchangeRates.latest(kept, now, offline))
        val new = of(now)
        assertSame(new, ExchangeRates.latest(of(now - ExchangeRates.FRESH_MS), now) { new })
        assertSame(new, ExchangeRates.latest(null, now) { new })
        // Kept while the phone's clock was ahead.
        assertSame(new, ExchangeRates.latest(of(now + 60_000), now) { new })
    }

    /** Without internet, old rates are better than none. With none, the reason is said. */
    @Test
    fun oldRatesAreUsedWhenNoNewOnesCome() {
        val old = of(at(today.minusDays(30)))
        assertSame(old, ExchangeRates.latest(old, now, offline))
        assertEquals("offline", assertThrows(IOException::class.java) { ExchangeRates.latest(null, now, offline) }.message)
    }

    @Test
    fun theDayTheyAreFrom() {
        fun from(day: LocalDate) = of(at(day)).from(today, zone, Locale.ENGLISH)
        assertEquals("Rates from today", from(today))
        assertEquals("Rates from yesterday", from(today.minusDays(1)))
        assertEquals("Rates from Tue 22 Dec", from(LocalDate.of(2026, 12, 22)))
        assertEquals("Rates from Mon 22 Dec 2025", from(LocalDate.of(2025, 12, 22)))
    }

    @Test
    fun theyAreKeptAsText() {
        val back = ExchangeRates.read(ExchangeRates(now, mapOf("EUR" to 0.5, "INR" to 88)).text())!!
        assertEquals(now, back.at)
        assertEquals(0.5, back.rate("EUR")!!, 0.0)
        assertEquals(88.0, back.rate("INR")!!, 0.0)
        assertNull(back.rate("XYZ"))
        for (none in listOf(null, "", "[]", "{", """{"at":1}""", """{"rates":{}}""")) assertNull(none, ExchangeRates.read(none))
    }
}
