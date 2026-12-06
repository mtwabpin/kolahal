// LAST_UPDATED: [2026-12-02 Wed 01:59]
// REVIEWED: no
package com.mtwabpin.kolahal.usage

import com.mtwabpin.kolahal.usage.AndroidBuckets.Bucket
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Event
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Session
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The Usage screen's opens, coverage and timeline, from Android's event log, cut to Android's buckets ([BucketEvents]). */
class BucketEventsTest {
    private val min = 60_000L
    private val hour = 60 * min

    private fun at(utc: String) = Instant.parse(utc).toEpochMilli()

    private val dec1 = at("2026-12-01T00:00:00Z")
    private val dec2 = at("2026-12-02T00:00:00Z")

    private val chat = "com.example.chat"
    private val web = "com.example.web"

    private fun bucket(start: Long = dec1, end: Long = dec2) = Bucket(start, end, open = false, apps = emptyList(), screenOn = null, unlocks = null)

    private fun front(pkg: String, t: Long) = Event(AppSessions.RESUMED, pkg, t)
    private fun away(pkg: String, t: Long) = Event(AppSessions.PAUSED, pkg, t)
    private fun screenOff(t: Long) = Event(AppSessions.SCREEN_OFF, "android", t)

    /** Back to an app after another one is a new open; so is coming back after the screen was off. */
    @Test
    fun opensAcrossAnotherAppAndScreenOff() {
        val t = dec1 + 9 * hour
        val use = BucketEvents.use(
            listOf(
                front(chat, t),
                away(chat, t + 10 * min),
                front(web, t + 10 * min),
                away(web, t + 15 * min),
                // Back to the chat after the browser: opened again.
                front(chat, t + 15 * min),
                away(chat, t + 20 * min),
                screenOff(t + 20 * min),
                // The screen comes on again with the chat still on top: opened again.
                front(chat, t + 2 * hour),
                away(chat, t + 2 * hour + 30 * min),
                screenOff(t + 2 * hour + 30 * min),
            ),
            bucket(),
        )
        assertEquals(mapOf(chat to 3, web to 1), use.opens)
        assertEquals(mapOf(chat to 30 * min, web to 5 * min), use.longest)
        assertEquals(dec1, use.start)
    }

    /** Another screen of the same app at once is the same session, no new open. */
    @Test
    fun anotherScreenOfTheSameAppIsNoOpen() {
        val t = dec1 + hour
        val use = BucketEvents.use(
            listOf(
                Event(AppSessions.RESUMED, chat, t, "List"),
                Event(AppSessions.PAUSED, chat, t + 5 * min, "List"),
                Event(AppSessions.RESUMED, chat, t + 5 * min + 200, "Thread"),
                Event(AppSessions.PAUSED, chat, t + 9 * min, "Thread"),
                screenOff(t + 9 * min),
            ),
            bucket(),
        )
        assertEquals(mapOf(chat to 1), use.opens)
    }

    /** An app in front since before the bucket counts from the bucket's start, and wasn't opened in it; one past its end stops there. */
    @Test
    fun sessionsAreCutToTheBucket() {
        val use = BucketEvents.use(
            listOf(
                front(chat, dec1 - 30 * min),
                away(chat, dec1 + 10 * min),
                front(web, dec2 - 5 * min),
                away(web, dec2 + 20 * min),
            ),
            bucket(),
        )
        assertEquals(
            listOf(
                Session(chat, dec1, dec1 + 10 * min, opened = false),
                Session(web, dec2 - 5 * min, dec2, opened = true),
            ),
            use.sessions,
        )
        assertEquals(mapOf(web to 1), use.opens)
        assertEquals(dec1 - AppSessions.LOOK_BEFORE_MS, BucketEvents.readFrom(bucket()))
    }

    /** The event log covers a bucket only when its oldest event is at or before the bucket's start. */
    @Test
    fun eventCoverage() {
        val b = bucket()
        assertTrue(BucketEvents.covers(dec1 - 3 * 24 * hour, b))
        assertTrue(BucketEvents.covers(dec1, b))
        assertFalse(BucketEvents.covers(dec1 + min, b))
        assertFalse(BucketEvents.covers(null, b))
    }

    /** The timeline spans a day from the bucket's start; a session over either edge keeps only its part inside. */
    @Test
    fun theTimelineIsCutAtTheBucketsEdges() {
        val start = dec1 + 4 * hour
        val use = BucketEvents.Use(
            start,
            listOf(
                Session(chat, start - hour, start + 6 * hour, opened = true),
                Session(web, start + 18 * hour, start + 30 * hour, opened = true),
            ),
        )
        val t = BucketEvents.timeline(use, listOf(chat, web), start)
        assertEquals(start, t.from)
        assertEquals(start + BucketEvents.DAY_MS, t.until)
        assertEquals(listOf(chat, web), t.apps)
        assertFalse(t.other)
        assertEquals(
            listOf(
                BucketEvents.Segment(chat, 0f, 0.25f),
                BucketEvents.Segment(web, 0.75f, 1f),
            ),
            t.segments,
        )
        // The hour marks at 06, 12, 18 and 00 UTC, from a bucket that starts at 04:00 UTC.
        assertEquals(listOf(6, 12, 18, 0), t.ticks.map { it.hour })
        assertEquals(2f / 24, t.ticks.first().at, 1e-6f)
    }

    /** The five apps most in front keep their colour; every other app's sessions are "Other". Screen-off gaps have no segment. */
    @Test
    fun theTopFiveAndOther() {
        val apps = (1..7).map { "com.example.app$it" }
        val use = BucketEvents.Use(
            dec1,
            apps.mapIndexed { i, pkg -> Session(pkg, dec1 + i * hour, dec1 + i * hour + 30 * min, opened = true) },
        )
        // An app with no session isn't in the key.
        val t = BucketEvents.timeline(use, listOf("com.example.none") + apps, dec1)
        assertEquals(apps.take(5), t.apps)
        assertTrue(t.other)
        assertEquals(apps.take(5) + listOf(null, null), t.segments.map { it.pkg })
        assertEquals(7, t.segments.size)
        assertEquals(listOf(0, 6, 12, 18), t.ticks.map { it.hour })
        assertEquals(0f, t.ticks.first().at, 0f)
    }
}
