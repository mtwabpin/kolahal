// LAST_UPDATED: [2026-12-25 Fri 03:49]
// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.script.Json
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** What one of a currency is in the others, by their codes, as fetched [at] a time (milliseconds). */
class ExchangeRates(val at: Long, private val rates: Map<*, *>) {
    /** What one of the currency is in [code], or null when it isn't among them. */
    fun rate(code: String): Double? = (rates[code] as? Number)?.toDouble()

    /** As the phone keeps them ([read]). */
    fun text(): String = Json.stringify(mapOf("at" to at, "rates" to rates))

    /** The day they are from, seen from [today]: `Rates from yesterday`, `Rates from Tue 22 Dec`, with the year when it is another. */
    fun from(today: LocalDate, zone: ZoneId, locale: Locale = Locale.getDefault()): String {
        val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
        val name = if (day == today || day == today.minusDays(1)) TimeFormats.dayLabel(day, today, locale)
        else day.format(TimeFormats.dayFormat(day.year, today.year, locale))
        return "Rates from $name"
    }

    companion object {
        /** How long kept rates are used without asking for new ones. */
        const val FRESH_MS = 6 * 3_600_000L

        /** The rates kept as [text], or null when there are none in it. */
        fun read(text: String?): ExchangeRates? {
            val kept = text?.let { runCatching { Json.parse(it) as? Map<*, *> }.getOrNull() } ?: return null
            return ExchangeRates((kept["at"] as? Number)?.toLong() ?: return null, kept["rates"] as? Map<*, *> ?: return null)
        }

        /**
         * The rates to convert with at [now]: the [kept] ones while they are fresh, else what [fetch] brings. When that
         * fails, as without internet, the kept ones after all, however old: the answer says their day ([from]).
         * With none kept, it throws what [fetch] did.
         */
        fun latest(kept: ExchangeRates?, now: Long, fetch: () -> ExchangeRates): ExchangeRates = when {
            kept == null -> fetch()
            kept.isFresh(now) -> kept
            else -> runCatching(fetch).getOrDefault(kept)
        }
    }

    fun isFresh(now: Long): Boolean = KvStore.isFresh(at, now, FRESH_MS)
}
