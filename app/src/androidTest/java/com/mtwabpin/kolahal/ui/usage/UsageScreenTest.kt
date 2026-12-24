// LAST_UPDATED: [2026-12-25 Fri 00:39]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.gone
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.AndroidBuckets.AppStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.EventStat
import com.mtwabpin.kolahal.usage.AppSessions
import com.mtwabpin.kolahal.usage.AppSessions.Companion.Event
import com.mtwabpin.kolahal.usage.BucketSource
import com.mtwabpin.kolahal.usage.DataUsage
import com.mtwabpin.kolahal.usage.StorageUsage
import com.mtwabpin.kolahal.usage.UsageLevels.Level
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Usage (`gui usage`): Android's buckets drawn from a test's own rows and events ([Fake]), never the
 * emulator's real usage: the chart and a tap on a bar, the picked bucket's apps with their opens where
 * the event log covers it, an app's page and Back, the timeline, the interval picker, and the lines and
 * button without usage access.
 */
@RunWith(AndroidJUnit4::class)
class UsageScreenTest {
    @get:Rule
    val compose = createComposeRule()

    @Volatile
    private var closed = false

    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val now = System.currentTimeMillis()

    /**
     * The open day bucket's start: yesterday's midnight in UTC, so all of its 20 hours are in the past
     * whatever the time the test runs. The bucket before it starts a day earlier, and one more before.
     */
    private val open = now - now % day - day
    private val before = open - day
    private val oldest = open - 2 * day

    /** The rows, events, data and storage a test gives the screen. [eventsFrom]: where its event log starts. */
    private class Fake(
        @Volatile var rows: Map<Level, AndroidBuckets.Read>,
        val names: Map<String, String>,
        val log: List<Event>,
        val eventsFrom: Long?,
    ) : BucketSource {
        @Volatile
        var access = true

        override fun granted() = access
        override fun read(level: Level) = rows[level] ?: AndroidBuckets.Read(emptyList(), emptyList())
        override fun name(pkg: String) = names[pkg]
        override fun oldestEvent() = eventsFrom
        override fun events(from: Long, until: Long) = log.filter { it.time in from until until }
        override fun data(pkg: String, from: Long, until: Long) = DataUsage.Used(mobile = 2_000_000, wifi = 1_500_000)
        override fun storage(pkg: String) = StorageUsage.AppSize(pkg, app = 40_000_000, data = 120_000_000, cache = 8_000_000)
        override fun inactive(pkg: String) = false
    }

    private fun stat(pkg: String, start: Long, end: Long, inFront: Long, lastUsed: Long) =
        AppStat(pkg, start, end, inFront, lastUsed = lastUsed, visible = inFront + min, lastVisible = lastUsed, service = 0, lastService = 0)

    private fun front(pkg: String, t: Long) = Event(AppSessions.RESUMED, pkg, t)
    private fun away(pkg: String, t: Long) = Event(AppSessions.PAUSED, pkg, t)
    private fun off(t: Long) = Event(AppSessions.SCREEN_OFF, "android", t)

    /**
     * Ten apps in the open bucket with its screen time, unlocks and screen-off time; one app in the
     * bucket before, and one in the oldest. The event log starts at the bucket before: Test App 1 is
     * opened 3 times in the open bucket, Yesterday App twice the day before; the oldest bucket isn't
     * covered. One app a week.
     */
    private fun fake(): Fake {
        val apps = (1..10).map { i ->
            stat("com.example.app$i", open, open + 20 * hour, (11 - i) * 10 * min, lastUsed = open + i * min)
        }
        val yesterday = stat("com.example.yesterday", before, open, 2 * hour, lastUsed = open - hour)
        val old = stat("com.example.old", oldest, before, hour, lastUsed = before - hour)
        val events = listOf(
            EventStat(AndroidBuckets.SCREEN_INTERACTIVE, open, 20, 6 * hour + 12 * min),
            EventStat(AndroidBuckets.KEYGUARD_HIDDEN, open, 58, 0),
            EventStat(AndroidBuckets.SCREEN_NON_INTERACTIVE, open, 20, 13 * hour),
            EventStat(AndroidBuckets.SCREEN_INTERACTIVE, before, 10, 3 * hour),
        )
        val week = AppStat("com.example.week", open - 3 * day, open + 20 * hour, 9 * hour, lastUsed = open, visible = 9 * hour, lastVisible = open, service = 0, lastService = 0)
        val a = "com.example.app1"
        val b = "com.example.app2"
        val log = listOf(
            front("com.example.yesterday", before + 2 * hour), away("com.example.yesterday", before + 2 * hour + 10 * min), off(before + 2 * hour + 10 * min),
            front("com.example.yesterday", before + 4 * hour), away("com.example.yesterday", before + 4 * hour + 30 * min), off(before + 4 * hour + 30 * min),
            front(a, open + hour), away(a, open + hour + 10 * min),
            front(b, open + hour + 10 * min), away(b, open + hour + 20 * min),
            front(a, open + hour + 20 * min), away(a, open + hour + 30 * min), off(open + hour + 30 * min),
            front(a, open + 5 * hour), away(a, open + 5 * hour + 20 * min), off(open + 5 * hour + 20 * min),
        )
        return Fake(
            mapOf(
                Level.DAYS to AndroidBuckets.Read(apps + yesterday + old, events),
                Level.WEEKS to AndroidBuckets.Read(listOf(week), emptyList()),
            ),
            (1..10).associate { "com.example.app$it" to "Test App $it" } +
                    mapOf("com.example.yesterday" to "Yesterday App", "com.example.old" to "Old App", "com.example.week" to "Week App"),
            log,
            eventsFrom = before,
        )
    }

    private fun show(source: Fake) {
        compose.setContent { UsageScreen(onClose = { closed = true }, source) }
    }

    private fun has(tag: String) = compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isNotEmpty()

    private fun scrollToTag(tag: String, list: String = "usage-list") =
        compose.onNodeWithTag(list).performScrollToNode(hasTestTag(tag))

    private val aBar = SemanticsMatcher("a bar of the chart") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("usage-bar-") == true
    }

    private val header get() = compose.onNodeWithTag("usage-bucket-header")

    /** Scrolls the list to the node tagged [tag] and taps it. */
    private fun tap(tag: String, list: String = "usage-list") {
        scrollToTag(tag, list)
        compose.onNodeWithTag(tag).performClick()
    }

    /** Scrolls to the row tagged [tag], then waits until it says [text]. */
    private fun rowSays(tag: String, text: String) {
        scrollToTag(tag)
        compose.waitFor("$tag says “$text”") {
            compose.onAllNodes(hasTestTag(tag) and hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** A bar a bucket; the newest is picked and open; a tap on another picks it, and the header and apps follow. */
    @Test
    fun theChartHasABarABucketAndATapPicksOne() {
        show(fake())
        compose.waitForText(USAGE_LINE)
        compose.waitFor("the chart") { has("usage-bar-$open") }
        assertEquals(3, compose.onAllNodes(aBar).fetchSemanticsNodes().size)
        compose.onNodeWithTag("usage-interval DAYS").assertIsOn()
        compose.onNodeWithTag("usage-bar-$open").assertIsSelected()
            .assert(hasContentDescription("6 hours 12 minutes, open", substring = true))
        header.assert(hasText("Bucket", substring = true) and hasText("UTC · open", substring = true))
        compose.onNodeWithTag("usage-screen-time").assert(hasText("6h 12m"))
        compose.onNodeWithText("58 unlocks").assertExists()
        compose.onNodeWithText("20 screen-ons").assertExists()
        compose.onNodeWithText("13h screen off").assertExists()
        // The bucket before: over, so no "open", and its own app.
        tap("usage-bar-$before")
        compose.waitFor("the bucket before is picked") { compose.gone("UTC · open", substring = true) }
        compose.onNodeWithTag("usage-bar-$before").assertIsSelected()
        header.assert(hasText("UTC", substring = true) and !hasText("open", substring = true))
        compose.onNodeWithTag("usage-screen-time").assert(hasText("3h"))
        compose.waitForText("Yesterday App")
        assertTrue("Test App 1 is shown", compose.gone("Test App 1", substring = true))
    }

    /** The open bucket's eight apps most in front, then All 10 apps, which shows the rest in place. */
    @Test
    fun allAppsShowsTheRestInPlace() {
        show(fake())
        compose.waitForText("Test App 1")
        scrollToTag("usage-all")
        compose.onNodeWithText("All 10 apps").assertExists()
        assertTrue("Test App 9 is shown", compose.gone("Test App 9", substring = true))
        tap("usage-all")
        scrollToTag("usage-app-com.example.app10")
        compose.waitForText("Test App 10")
        assertTrue("All 10 apps is still shown", compose.gone("All 10 apps", substring = true))
    }

    /** Where the event log covers the bucket, an app says how often it was opened; in the bucket before the log, when it was last used. */
    @Test
    fun opensShowOnlyWhereTheEventLogCovers() {
        show(fake())
        compose.waitForText("Test App 1")
        rowSays("usage-app-com.example.app1", "opened 3 times")
        rowSays("usage-app-com.example.app2", "opened 1 time")
        // Covered but never opened: when it was last used.
        rowSays("usage-app-com.example.app3", "last used")
        tap("usage-bar-$before")
        compose.waitForText("Yesterday App")
        rowSays("usage-app-com.example.yesterday", "opened 2 times")
        // The oldest bucket starts before the event log: no opens, and a line that says where the log starts.
        tap("usage-bar-$oldest")
        compose.waitForText("Old App")
        rowSays("usage-app-com.example.old", "last used")
        compose.onNodeWithTag("usage-app-com.example.old").assert(!hasText("opened", substring = true))
        compose.onNodeWithTag("usage-list")
            .performScrollToNode(hasText("Opens and the timeline come from Android's event log, which starts", substring = true))
    }

    /** An app's page whose app isn't in the newest bucket when the window comes back closes: it doesn't open again with a bucket that has the app. */
    @Test
    fun anAppsPageGoneWithItsBucketStaysClosed() {
        val source = fake()
        val restoration = StateRestorationTester(compose)
        restoration.setContent { UsageScreen(onClose = { closed = true }, source) }
        compose.waitForText("Test App 1")
        tap("usage-app-com.example.app1")
        compose.waitFor("the app's page") { has("usage-app-page") }
        source.rows = mapOf(
            Level.DAYS to AndroidBuckets.Read(
                listOf(
                    stat("com.example.app2", open, open + hour, 10 * min, lastUsed = open + min),
                    stat("com.example.app1", before, open, hour, lastUsed = open - hour),
                ),
                emptyList(),
            ),
        )
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForText("Test App 2")
        tap("usage-bar-$before")
        compose.waitForText("Test App 1")
        compose.waitForIdle()
        assertTrue("the app's page opened by itself", !has("usage-app-page") && has("usage-list"))
    }

    /** An app's page: Android's fields with its opens, its chart, data, storage and whether it is inactive; Back returns to the bucket it came from. */
    @Test
    fun anAppsPageAndBack() {
        show(fake())
        compose.waitForText("Test App 1")
        // From the bucket before, so Back shows it is kept.
        tap("usage-bar-$before")
        compose.waitForText("Yesterday App")
        rowSays("usage-app-com.example.yesterday", "opened 2 times")
        tap("usage-app-com.example.yesterday")
        compose.waitFor("the app's page") { has("usage-app-page") }
        compose.onNodeWithTag("usage-app-bucket").assert(hasText("Bucket", substring = true) and !hasText("open", substring = true))
        compose.onNodeWithText("Last service").assertExists()
        compose.onNodeWithText("2 times").assertExists()
        compose.onNodeWithText("Longest session").assertExists()
        scrollToTag("usage-app-bar-$before", list = "usage-app-page")
        compose.onNodeWithTag("usage-app-bar-$before").assert(hasContentDescription("2 hours", substring = true))
        compose.waitFor("the data and storage") {
            runCatching { scrollToTag("usage-data-wifi", list = "usage-app-page") }.isSuccess
        }
        compose.onNodeWithText("1.5 MB").assertExists()
        compose.onNodeWithText("2 MB").assertExists()
        scrollToTag("usage-inactive", list = "usage-app-page")
        compose.onNodeWithText("40 MB").assertExists()
        compose.onNodeWithText("120 MB").assertExists()
        compose.onNodeWithText("8 MB").assertExists()
        compose.onNodeWithText("No").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitFor("the list is back") { !has("usage-app-page") && has("usage-list") }
        compose.onNodeWithTag("usage-interval DAYS").assertIsOn()
        scrollToTag("usage-bar-$before")
        compose.onNodeWithTag("usage-bar-$before").assertIsSelected()
        header.assert(!hasText("open", substring = true))
        // Back on the list closes the window.
        assertFalse(closed)
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitFor("the window closes") { closed }
    }

    /** A Day bucket the event log covers has a timeline with its apps' key; one it doesn't cover has none. */
    @Test
    fun theTimelineShowsForACoveredDay() {
        show(fake())
        compose.waitForText("Test App 1")
        // The timeline comes once the events are read: the apps' opens say they are.
        rowSays("usage-app-com.example.app1", "opened 3 times")
        scrollToTag("usage-timeline")
        compose.onNodeWithTag("usage-timeline").assert(hasAnyDescendant(hasText("Test App 1")) and hasAnyDescendant(hasText("Test App 2")))
        tap("usage-bar-$oldest")
        compose.waitForText("Old App")
        compose.waitFor("no timeline") { !has("usage-timeline") }
        assertTrue("the timeline's header is shown", compose.gone("Timeline", substring = true))
    }

    /** In a right-to-left language the strip still runs from the left, and its hours stand under it the same way. */
    @Test
    fun theTimelinesHoursRunWithTheStripFromRightToLeft() {
        val source = fake()
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                UsageScreen(onClose = { closed = true }, source)
            }
        }
        compose.waitForText("Test App 1")
        rowSays("usage-app-com.example.app1", "opened 3 times")
        scrollToTag("usage-timeline")
        // With the 24-hour setting, or without.
        fun left(hour: String, orHour: String) = compose.onNode(
            (hasText(hour) or hasText(orHour)) and hasAnyAncestor(hasTestTag("usage-timeline"))
        ).getUnclippedBoundsInRoot().left
        assertTrue("06 is left of 12", left("06", "6 AM") < left("12", "12 PM"))
        assertTrue("12 is left of 18", left("12", "12 PM") < left("18", "6 PM"))
    }

    /** Week shows Android's weeks in place of its days; Day brings them back. The choice is in the bar at the bottom, under the list. */
    @Test
    fun switchingIntervals() {
        show(fake())
        compose.waitForText("Test App 1")
        val choice = compose.onNode(hasTestTag("usage-interval WEEKS") and hasAnyAncestor(hasTestTag("page-bar")))
        choice.assertExists()
        val list = compose.onNodeWithTag("usage-list").fetchSemanticsNode().boundsInRoot
        val at = choice.fetchSemanticsNode().boundsInRoot
        assertTrue("the choice is at ${at.top} of ${list.bottom}", at.top > list.bottom * 2 / 3)
        compose.onNodeWithTag("usage-interval WEEKS").performClick()
        compose.waitForText("Week App")
        compose.waitFor("the days are gone") { compose.gone("Test App 1", substring = true) }
        compose.onNodeWithTag("usage-interval WEEKS").assertIsOn()
        assertEquals(1, compose.onAllNodes(aBar).fetchSemanticsNodes().size)
        // An interval Android has nothing for says so.
        compose.onNodeWithTag("usage-interval MONTHS").performClick()
        compose.waitForText("No usage data")
        compose.onNodeWithTag("usage-interval DAYS").performClick()
        compose.waitForText("Test App 1")
        compose.waitFor("the weeks are gone") { compose.gone("Week App", substring = true) }
    }

    /** Without usage access: what the screen shows with it, the line and the button that asks for it, and no chart. */
    @Test
    fun withoutAccessItAsksForIt() {
        val source = fake().apply { access = false }
        show(source)
        compose.waitForText("Needs usage access")
        compose.onNodeWithTag("usage-no-access-line").assert(hasText(USAGE_ACCESS_LINE))
        compose.onNodeWithText("Allow usage access").assertExists()
        assertTrue("Test App 1 is shown", compose.gone("Test App 1", substring = true))
        assertEquals(0, compose.onAllNodes(aBar).fetchSemanticsNodes().size)
        compose.onNodeWithTag("usage-interval DAYS").assertDoesNotExist()
    }
}
