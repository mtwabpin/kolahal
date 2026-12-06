// LAST_UPDATED: [2026-12-02 Wed 01:59]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.usage.AndroidBuckets.AppStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.EventStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.KEYGUARD_HIDDEN
import com.mtwabpin.kolahal.usage.AndroidBuckets.NONE
import com.mtwabpin.kolahal.usage.AndroidBuckets.Read
import com.mtwabpin.kolahal.usage.AndroidBuckets.SCREEN_INTERACTIVE
import com.mtwabpin.kolahal.usage.AndroidBuckets.SCREEN_NON_INTERACTIVE
import com.mtwabpin.kolahal.usage.UsageLevels.Level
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
        assertEquals("visible — · last used —", w.summary(b, a))
        // Android 9 has no visible time, and no opens counted: still a dash.
        assertEquals("visible — · opened 2 times", w.summary(b, a, opens = 2))
        assertEquals(
            listOf(
                "In front" to "10m", "Visible" to NONE, "Service" to NONE,
                "Last used" to NONE, "Last visible" to NONE, "Last service" to NONE,
            ),
            w.fields(b, a),
        )
    }

    /** The line under an app: its visible time, then how often it was opened where the event log counts it, else when it was last used, in UTC. */
    @Test
    fun theSummaryLine() {
        val b = buckets(
            listOf(
                stat("chat", dec2, now, 78 * min, lastUsed = at("2026-12-02T09:12:00Z"), visible = 82 * min, service = 3 * min),
                stat("web", dec2, now, 47 * min, lastUsed = at("2026-12-02T08:40:00Z"), visible = 49 * min),
            )
        ).single()
        val w = words()
        assertEquals("visible 1h 22m · last used 09:12 UTC", w.summary(b, b.apps[0]))
        assertEquals("visible 49m · last used 08:40 UTC", w.summary(b, b.apps[1]))
        assertEquals("visible 1h 22m · opened 12 times", w.summary(b, b.apps[0], opens = 12))
        assertEquals("visible 49m · opened 1 time", w.summary(b, b.apps[1], opens = 1))
        // Covered by the event log, but never opened in the bucket: when it was last used.
        assertEquals("visible 49m · last used 08:40 UTC", w.summary(b, b.apps[1], opens = 0))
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

    /** The list shows the eight apps most in front, biggest first; a tie goes to the more visible. */
    @Test
    fun theTopEightMostInFront() {
        val b = buckets(
            listOf(
                stat("g", dec1, dec2, 1 * min),
                stat("b", dec1, dec2, 60 * min),
                stat("e", dec1, dec2, 10 * min, visible = 10 * min),
                stat("a", dec1, dec2, 90 * min),
                stat("f", dec1, dec2, 10 * min, visible = 30 * min),
                stat("c", dec1, dec2, 50 * min),
                stat("d", dec1, dec2, 0, visible = 5 * min),
                stat("h", dec1, dec2, 40 * min),
                stat("i", dec1, dec2, 30 * min),
                stat("j", dec1, dec2, 20 * min),
            )
        ).single()
        assertEquals(listOf("a", "b", "c", "h", "i", "j", "f", "e", "g", "d"), b.apps.map { it.pkg })
        assertEquals(listOf("a", "b", "c", "h", "i", "j", "f", "e"), b.top.map { it.pkg })
        assertEquals("All 10 apps", words().all(b))
    }

    /** The phone's numbers come from the EventStats with the bucket's own start; without any, there are none. */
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
                EventStat(SCREEN_NON_INTERACTIVE, dec1, 30, 17 * hour + 48 * min),
                // Other kinds, and a bucket the usage rows don't have, are left out.
                EventStat(17, dec1, 59, 18 * hour),
                EventStat(KEYGUARD_HIDDEN, nov30 - 24 * hour, 40, 0),
            ),
        )
        val (open, day, before) = list
        assertEquals(listOf("58 unlocks", "30 screen-ons", "17h 48m screen off"), words().facts(day))
        assertEquals(6 * hour + 12 * min, day.screenOn)
        assertEquals(58, day.unlocks)
        assertEquals(30, day.screenOns)
        assertEquals(17 * hour + 48 * min, day.screenOff)
        assertFalse(day.fromApps)
        assertEquals("Screen on", words().screenLabel(day))
        assertEquals(listOf("1 unlock"), words().facts(open))
        assertNull(open.screenOn)
        assertNull(open.screenOns)
        assertTrue(words().facts(before).isEmpty())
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

    /** A bar a bucket, the oldest first, each as high as its screen-on time against the tallest; the newest is open. */
    @Test
    fun barsAreOldestFirstWithTheOpenOneMarked() {
        val list = buckets(
            listOf(
                stat("a", dec2, now, hour),
                stat("a", nov30, dec1, hour),
                stat("a", dec1, dec2, hour),
            ),
            listOf(
                EventStat(SCREEN_INTERACTIVE, nov30, 10, 2 * hour),
                EventStat(SCREEN_INTERACTIVE, dec1, 20, 4 * hour),
                EventStat(SCREEN_INTERACTIVE, dec2, 5, 1 * hour),
            ),
        )
        val bars = AndroidBuckets.bars(list)
        assertEquals(listOf(nov30, dec1, dec2), bars.map { it.start })
        assertEquals(listOf(2 * hour, 4 * hour, hour), bars.map { it.value })
        assertEquals(listOf(0.5f, 1f, 0.25f), bars.map { it.height })
        assertEquals(listOf(false, false, true), bars.map { it.open })
        assertEquals(listOf(false, false, false), bars.map { it.fromApps })
        assertEquals("Screen on, per bucket", words().caption(list))
    }

    /** Without Android's screen-on time for a bucket, its bar is its apps' time in front, and the words say so. */
    @Test
    fun aBucketWithoutScreenEventsUsesItsAppsTime() {
        val list = buckets(
            listOf(
                stat("a", dec2, now, hour),
                stat("b", dec2, now, 30 * min),
                stat("a", dec1, dec2, hour),
            ),
            listOf(EventStat(SCREEN_INTERACTIVE, dec1, 20, 3 * hour)),
        )
        val (open, day) = list
        assertTrue(open.fromApps)
        assertEquals(90 * min, open.screenTime)
        assertEquals("Apps in front", words().screenLabel(open))
        val bars = AndroidBuckets.bars(list)
        assertEquals(listOf(3 * hour, 90 * min), bars.map { it.value })
        assertEquals(listOf(false, true), bars.map { it.fromApps })
        assertEquals(3 * hour, day.screenTime)
        assertEquals("Screen on, per bucket; apps' time in front where Android gives no screen-on time", words().caption(list))
        assertEquals("Apps' time in front, per bucket: Android gives no screen-on time", words().caption(listOf(open)))
    }

    /** With no time anywhere, every bar is flat; no buckets, no bars. */
    @Test
    fun barsWithNoTime() {
        val list = buckets(listOf(stat("a", dec1, dec2, 0, lastUsed = dec1), stat("a", dec2, now, 0, lastUsed = dec2)))
        assertEquals(listOf(0f, 0f), AndroidBuckets.bars(list).map { it.height })
        assertTrue(AndroidBuckets.bars(emptyList()).isEmpty())
    }

    /** An app's chart: its time in front in each bucket, 0 where it has none. */
    @Test
    fun anAppsBars() {
        val list = buckets(
            listOf(
                stat("a", nov30, dec1, 2 * hour),
                stat("b", dec1, dec2, hour),
                stat("a", dec2, now, hour),
            ),
            listOf(EventStat(SCREEN_INTERACTIVE, dec2, 5, 5 * hour)),
        )
        val bars = AndroidBuckets.appBars(list, "a")
        assertEquals(listOf(2 * hour, 0L, hour), bars.map { it.value })
        assertEquals(listOf(1f, 0f, 0.5f), bars.map { it.height })
        assertEquals(listOf(false, false, true), bars.map { it.open })
        assertEquals(listOf(false, false, false), bars.map { it.fromApps })
    }

    /** The guide line stands at a round time under the tallest bar's top. */
    @Test
    fun theGuideLine() {
        assertEquals(4 * hour, AndroidBuckets.guide(5 * hour))
        assertEquals(8 * hour, AndroidBuckets.guide(10 * hour))
        assertEquals(20 * hour, AndroidBuckets.guide(30 * hour))
        assertEquals(30 * min, AndroidBuckets.guide(40 * min))
        assertNull(AndroidBuckets.guide(40_000))
        assertNull(AndroidBuckets.guide(0))
    }

    /** An app's share bar is its part of the bucket's time in front; a bucket with none gives every app none. */
    @Test
    fun shareBars() {
        val b = buckets(
            listOf(
                stat("a", dec1, dec2, 60 * min),
                stat("b", dec1, dec2, 20 * min),
                stat("c", dec1, dec2, 20 * min),
            )
        ).single()
        assertEquals(listOf(0.6f, 0.2f, 0.2f), b.apps.map { AndroidBuckets.share(it, b) })
        val none = buckets(listOf(stat("a", dec1, dec2, 0, lastUsed = dec1))).single()
        assertEquals(0f, AndroidBuckets.share(none.apps.single(), none), 0f)
    }

    /** Under a bar, the day of the month for a day, the day and month otherwise, the year when it isn't this one; a screen reader hears it all. */
    @Test
    fun barLabelsAndWhatAScreenReaderHears() {
        val w = words()
        assertEquals("1", w.barLabel(dec1, Level.DAYS))
        assertEquals("30 Nov", w.barLabel(nov30, Level.WEEKS))
        assertEquals("12 Dec\n2025", w.barLabel(at("2025-12-12T00:00:00Z"), Level.YEARS))
        val bar = AndroidBuckets.Bar(dec1, 6 * hour + 12 * min, 1f, open = true, fromApps = false)
        assertEquals("1 Dec, 6 hours 12 minutes, open", w.barSpoken(bar))
        assertEquals("30 Nov, 1 hour 1 minute", w.barSpoken(bar.copy(start = nov30, value = 61 * min, open = false)))
        assertEquals("12 Dec 2025, no time", w.barSpoken(bar.copy(start = at("2025-12-12T00:00:00Z"), value = 0, open = false)))
        assertEquals("under a minute", w.spoken(30_000))
        assertEquals("2 hours", w.spoken(2 * hour))
    }

    /** An app's page: Android's fields, then its opens and longest session where the event log covers the bucket. */
    @Test
    fun theFieldsWithTheEventLog() {
        val b = buckets(listOf(stat("a", dec1, dec2, hour), stat("b", dec1, dec2, min))).single()
        val use = BucketEvents.Use(
            dec1,
            listOf(
                AppSessions.Companion.Session("a", dec1 + hour, dec1 + hour + 20 * min, opened = true),
                AppSessions.Companion.Session("a", dec1 + 2 * hour, dec1 + 2 * hour + 5 * min, opened = true),
            ),
        )
        val w = words()
        val a = w.fields(b, b.apps[0], use)
        assertEquals("Opened" to "2 times", a[6])
        assertEquals("Longest session" to "20m", a[7])
        val other = w.fields(b, b.apps[1], use)
        assertEquals("Opened" to "0 times", other[6])
        assertEquals("Longest session" to NONE, other[7])
        // Not covered: Android's fields only.
        assertEquals(6, w.fields(b, b.apps[0]).size)
    }

    /** Sizes as Android writes them; mobile data says why it is missing, Android 9 by name. */
    @Test
    fun sizesAndMissingData() {
        val w = words()
        assertEquals("980 B", w.bytes(980))
        assertEquals("4.5 MB", w.bytes(4_500_000))
        assertEquals("12 MB", w.bytes(12_345_678))
        assertEquals("1.2 GB", w.bytes(1_234_000_000))
        assertEquals(NONE, w.bytes(null))
        assertEquals("2 MB", w.mobile(2_000_000, 34))
        assertEquals("Not available on Android 9", w.mobile(null, 28))
        assertEquals("Not available", w.mobile(null, 34))
        assertEquals("Not available", w.wifi(null))
        assertEquals("0 B", w.wifi(0))
    }

    /** The timeline's hours in the 24-hour setting's form; where the event log starts, in UTC. */
    @Test
    fun hoursAndTheEventLogNote() {
        assertEquals(listOf("00", "06", "12", "18"), listOf(0, 6, 12, 18).map { words().hour(it) })
        assertEquals(listOf("12 AM", "6 AM", "12 PM", "6 PM"), listOf(0, 6, 12, 18).map { words(clock24 = false).hour(it) })
        assertEquals(
            "Opens and the timeline come from Android's event log, which starts 1 Dec 09:12 UTC.",
            words().eventsNote(at("2026-12-01T09:12:00Z")),
        )
        assertEquals("Opens and the timeline come from Android's event log, which has nothing yet.", words().eventsNote(null))
    }
}
