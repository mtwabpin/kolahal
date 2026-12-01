package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.usage.AndroidBuckets.AppStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.EventStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.KEYGUARD_HIDDEN
import com.mtwabpin.kolahal.usage.AndroidBuckets.NONE
import com.mtwabpin.kolahal.usage.AndroidBuckets.Read
import com.mtwabpin.kolahal.usage.AndroidBuckets.SCREEN_INTERACTIVE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.util.Locale

/** The Usage screen's buckets (`gui usage`): Android's rows grouped, summed and written in UTC, as Android has them. */
class AndroidBucketsTest {
    private val min = 60_000L
    private val hour = 60 * min

    private fun at(utc: String) = Instant.parse(utc).toEpochMilli()

    private val nov30 = at("2026-11-30T00:00:00Z")
    private val dec1 = at("2026-12-01T00:00:00Z")
    private val dec2 = at("2026-12-02T00:00:00Z")
    private val now = at("2026-12-02T09:14:00Z")

    private fun words(clock24: Boolean = true) = AndroidBuckets.Words(clock24, now, Locale.ENGLISH)

    /** A row of Android 10 or later: every field there. */
    private fun stat(
        pkg: String, start: Long, end: Long, inFront: Long, lastUsed: Long = 0,
        visible: Long = 0, lastVisible: Long = 0, service: Long = 0, lastService: Long = 0,
    ) = AppStat(pkg, start, end, inFront, lastUsed, visible, lastVisible, service, lastService)

    private fun buckets(apps: List<AppStat>, events: List<EventStat> = emptyList(), name: (String) -> String? = { null }) =
        AndroidBuckets.buckets(Read(apps, events), name)

    /** A bucket's header is its start and end in UTC, from Android's stamps, in the 24-hour setting's form. */
    @Test
    fun theHeaderSaysTheBucketInUtc() {
        val b = buckets(
            listOf(
                stat("a", dec1, dec2, hour),
                stat("a", dec2, now, hour),
            )
        ).last()
        assertEquals("Bucket 1 Dec 00:00 – 2 Dec 00:00 UTC", words().header(b))
        assertEquals("Bucket 1 Dec 12:00 AM – 2 Dec 12:00 AM UTC", words(clock24 = false).header(b))
    }

    /** The newest bucket is still open: it ends at Android's last save, and says so. The others don't. */
    @Test
    fun theNewestBucketIsOpen() {
        val list = buckets(
            listOf(
                stat("a", nov30, dec1, hour),
                stat("a", dec2, now, hour),
                stat("a", dec1, dec2, hour),
            )
        )
        assertEquals(listOf(dec2, dec1, nov30), list.map { it.start })
        assertEquals(listOf(true, false, false), list.map { it.open })
        assertEquals("Bucket 2 Dec 00:00 – 2 Dec 09:14 UTC · open", words().header(list.first()))
        assertFalse(words().header(list[1]).contains("open"))
    }

    /** A bucket outside this year has the year on both ends; a bucket ends at its rows' latest stamp. */
    @Test
    fun anotherYearIsWritten() {
        val start = at("2025-12-12T00:00:00Z")
        val b = buckets(
            listOf(
                stat("a", start, now - hour, hour),
                stat("b", start, now, hour),
            )
        ).single()
        assertEquals(now, b.end)
        assertEquals("Bucket 12 Dec 2025 00:00 – 2 Dec 2026 09:14 UTC · open", words().header(b))
    }

    /** One package twice in a bucket is one app: times added, the "last" times the latest, as UsageStats.add does. */
    @Test
    fun duplicateRowsAreSummed() {
        val b = buckets(
            listOf(
                stat("a", dec1, dec2 - hour, 20 * min, lastUsed = dec1 + hour, visible = 25 * min, lastVisible = dec1 + hour, service = 0, lastService = 0),
                stat("a", dec1, dec2, 40 * min, lastUsed = dec1 + 2 * hour, visible = 45 * min, lastVisible = dec1 + 2 * hour, service = 3 * min, lastService = dec1 + 3 * hour),
            )
        ).single()
        assertEquals(dec2, b.end)
        val a = b.apps.single()
        assertEquals(60 * min, a.inFront)
        assertEquals(dec1 + 2 * hour, a.lastUsed)
        assertEquals(70 * min, a.visible)
        assertEquals(dec1 + 2 * hour, a.lastVisible)
        assertEquals(3 * min, a.service)
        assertEquals(dec1 + 3 * hour, a.lastService)
    }

    /** An app with every field zero isn't shown; one with only a last-used time is, as Android has it. */
    @Test
    fun allZeroAppsAreHidden() {
        val b = buckets(
            listOf(
                stat("used", dec1, dec2, hour),
                stat("nothing", dec1, dec2, 0),
                stat("seen", dec1, dec2, 0, lastUsed = dec1 - hour),
                stat("service", dec1, dec2, 0, service = 5 * min),
            )
        ).single()
        assertEquals(setOf("used", "seen", "service"), b.apps.map { it.pkg }.toSet())
        assertEquals("All 3 apps", words().all(b))
    }

    /** Android 9 has no visible or service fields, and 0 is an unknown "last" time: both are a dash. */
    @Test
    fun missingAndUnknownFieldsAreADash() {
        val b = buckets(listOf(AppStat("old", dec1, dec2, 10 * min, lastUsed = 0))).single()
        val a = b.apps.single()
        assertNull(a.visible)
        val w = words()
        assertEquals(NONE, w.span(a.visible))
        assertEquals(NONE, w.at(b, a.lastUsed))
        assertEquals("visible — · service — · last used —", w.summary(b, a))
        assertEquals(
            listOf(
                "In front" to "10m", "Visible" to NONE, "Service" to NONE,
                "Last used" to NONE, "Last visible" to NONE, "Last service" to NONE,
            ),
            w.fields(b, a),
        )
    }

    /** The line under an app: its visible time, its service time when it has some, and when it was last used, in UTC. */
    @Test
    fun theSummaryLine() {
        val b = buckets(
            listOf(
                stat("chat", dec2, now, 78 * min, lastUsed = at("2026-12-02T09:12:00Z"), visible = 82 * min, service = 3 * min),
                stat("web", dec2, now, 47 * min, lastUsed = at("2026-12-02T08:40:00Z"), visible = 49 * min),
            )
        ).single()
        val w = words()
        assertEquals("visible 1h 22m · service 3m · last used 09:12 UTC", w.summary(b, b.apps[0]))
        assertEquals("visible 49m · last used 08:40 UTC", w.summary(b, b.apps[1]))
        assertEquals("1h 18m", w.span(b.apps[0].inFront))
        assertEquals("40s", w.span(40_000))
        assertEquals("<1s", w.span(400))
        assertEquals("0m", w.span(0))
    }

    /** A time in a one-day bucket is the time; on another day, or in a longer bucket, the day too. */
    @Test
    fun timesHaveTheDayWhereTheBucketNeedsIt() {
        val w = words()
        val day = buckets(listOf(stat("a", dec1, dec2, hour))).single()
        assertEquals("09:12", w.at(day, at("2026-12-01T09:12:00Z")))
        // Last used before the bucket began: Android carries it over.
        assertEquals("30 Nov 23:51", w.at(day, at("2026-11-30T23:51:00Z")))
        val week = buckets(listOf(stat("a", nov30 - 3 * 24 * hour, dec2, hour))).single()
        assertEquals("1 Dec 09:12", w.at(week, at("2026-12-01T09:12:00Z")))
        // A day bucket cut at another hour spans two dates.
        val cut = buckets(listOf(stat("a", dec1 + 4 * hour, dec2 + 4 * hour, hour))).single()
        assertEquals("1 Dec 09:12", w.at(cut, at("2026-12-01T09:12:00Z")))
        assertEquals("1 Dec 9:12 AM", words(clock24 = false).at(cut, at("2026-12-01T09:12:00Z")))
    }

    /** The list shows the five apps most in front, biggest first; a tie goes to the more visible. */
    @Test
    fun theTopFiveMostInFront() {
        val b = buckets(
            listOf(
                stat("g", dec1, dec2, 1 * min),
                stat("b", dec1, dec2, 60 * min),
                stat("e", dec1, dec2, 10 * min, visible = 10 * min),
                stat("a", dec1, dec2, 90 * min),
                stat("f", dec1, dec2, 10 * min, visible = 30 * min),
                stat("c", dec1, dec2, 50 * min),
                stat("d", dec1, dec2, 0, visible = 5 * min),
            )
        ).single()
        assertEquals(listOf("a", "b", "c", "f", "e", "g", "d"), b.apps.map { it.pkg })
        assertEquals(listOf("a", "b", "c", "f", "e"), b.top.map { it.pkg })
        assertEquals("All 7 apps", words().all(b))
    }

    /** The phone's row comes from the EventStats with the bucket's own start; without any, there is none. */
    @Test
    fun eventStatsMatchByStart() {
        val list = buckets(
            listOf(
                stat("a", dec2, now, hour),
                stat("a", dec1, dec2, hour),
                stat("a", nov30, dec1, hour),
            ),
            listOf(
                EventStat(SCREEN_INTERACTIVE, dec1, 30, 6 * hour + 12 * min),
                EventStat(KEYGUARD_HIDDEN, dec1, 58, 0),
                EventStat(KEYGUARD_HIDDEN, dec2, 1, 0),
                // Other kinds, and a bucket the usage rows don't have, are left out.
                EventStat(16, dec1, 30, 18 * hour),
                EventStat(KEYGUARD_HIDDEN, nov30 - 24 * hour, 40, 0),
            ),
        )
        val (open, day, before) = list
        assertEquals("Screen on 6h 12m · 58 unlocks", words().phone(day))
        assertEquals(6 * hour + 12 * min, day.screenOn)
        assertEquals(58, day.unlocks)
        assertEquals("1 unlock", words().phone(open))
        assertNull(open.screenOn)
        assertNull(words().phone(before))
    }

    /** An app is named as Android names it, each package asked once; without a name, its package. */
    @Test
    fun appsAreNamedAsAndroidNamesThem() {
        val asked = mutableListOf<String>()
        val list = buckets(
            listOf(
                stat("com.chat", dec1, dec2, hour),
                stat("com.chat", dec2, now, hour),
                stat("com.dialer", dec2, now, min),
            ),
        ) { pkg ->
            asked += pkg
            if (pkg == "com.chat") "Pebble Chat" else null
        }
        assertEquals(listOf("Pebble Chat", "com.dialer"), list.first().apps.map { it.name })
        assertEquals(listOf("Pebble Chat"), list.last().apps.map { it.name })
        assertEquals(listOf("com.chat", "com.dialer"), asked.sorted())
    }

    /** No rows, no buckets; a bucket whose apps are all zero stays, with none to show. */
    @Test
    fun emptyReadsAndEmptyBuckets() {
        assertTrue(buckets(emptyList()).isEmpty())
        val b = buckets(listOf(stat("a", dec1, dec2, 0))).single()
        assertTrue(b.apps.isEmpty())
        assertEquals("1 app", words().all(b.copy(apps = listOf(AndroidBuckets.App("a", "A", 1, 0, null, null, null, null)))))
    }
}
