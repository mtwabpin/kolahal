package com.mtwabpin.kolahal.ui.usage

import android.app.Application
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.usage.AndroidBuckets
import com.mtwabpin.kolahal.usage.AndroidBuckets.AppStat
import com.mtwabpin.kolahal.usage.AndroidBuckets.EventStat
import com.mtwabpin.kolahal.usage.BucketSource
import com.mtwabpin.kolahal.usage.UsageLevels.Level
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Usage (`gui usage`): Android's buckets drawn from a test's own rows ([Fake]), never the emulator's
 * real usage: the interval picker, a bucket's header in UTC with "open", the Phone row, All N apps
 * and Back, and the line and button without usage access.
 */
@RunWith(AndroidJUnit4::class)
class UsageScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private lateinit var vm: TerminalViewModel

    private val min = 60_000L
    private val hour = 60 * min
    private val day = 24 * hour
    private val now = System.currentTimeMillis()

    /** Today's start in UTC, where a day bucket of the test starts. */
    private val today = now - now % day

    /** The rows a test gives the screen, by interval, and the names of their packages. */
    private class Fake(val rows: Map<Level, AndroidBuckets.Read>, val names: Map<String, String>) : BucketSource {
        @Volatile
        var access = true

        override fun granted() = access
        override fun read(level: Level) = rows[level] ?: AndroidBuckets.Read(emptyList(), emptyList())
        override fun name(pkg: String) = names[pkg]
    }

    /** Seven apps today (an open bucket) with its screen time and unlocks, one yesterday; one app a week. */
    private fun fake(): Fake {
        val apps = (1..7).map { i ->
            AppStat("com.example.app$i", today, now, (8 - i) * 10 * min, lastUsed = today + i * min, visible = (8 - i) * 11 * min, lastVisible = today + i * min, service = 0, lastService = 0)
        }
        val yesterday = AppStat("com.example.yesterday", today - day, today, 2 * hour, lastUsed = today - hour, visible = 2 * hour, lastVisible = today - hour, service = 0, lastService = 0)
        val events = listOf(
            EventStat(AndroidBuckets.SCREEN_INTERACTIVE, today, 20, 6 * hour + 12 * min),
            EventStat(AndroidBuckets.KEYGUARD_HIDDEN, today, 58, 0),
        )
        val week = AppStat("com.example.week", today - 3 * day, now, 9 * hour, lastUsed = now - min, visible = 9 * hour, lastVisible = now - min, service = 0, lastService = 0)
        return Fake(
            mapOf(
                Level.DAYS to AndroidBuckets.Read(apps + yesterday, events),
                Level.WEEKS to AndroidBuckets.Read(listOf(week), emptyList()),
            ),
            (1..7).associate { "com.example.app$it" to "Test App $it" } +
                    mapOf("com.example.yesterday" to "Yesterday App", "com.example.week" to "Week App"),
        )
    }

    private fun show(source: Fake) {
        vm = vms.terminal(app)
        instrumentation.runOnMainSync { vm.openScreen(Screen.USAGE) }
        compose.setContent { UsageScreen(vm, source) }
    }

    private fun gone(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()

    private fun scrollTo(text: String) =
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText(text, substring = true))

    /** Day first: the newest bucket open, its header in UTC, the Phone row, and the five apps most in front. */
    @Test
    fun theDayBucketsShowNewestFirst() {
        show(fake())
        compose.waitForText(USAGE_LINE)
        compose.waitForText("UTC · open", substring = true)
        compose.onNodeWithTag("usage-bucket-$today").assert(hasText("Bucket", substring = true) and hasText("UTC · open", substring = true))
        compose.onNodeWithTag("usage-interval DAYS").assertIsOn()
        compose.onNodeWithText("Phone").assertExists()
        compose.onNodeWithText("Screen on 6h 12m · 58 unlocks").assertExists()
        for (i in 1..5) compose.onNodeWithText("Test App $i").assertExists()
        assertGone("Test App 6")
        // Yesterday's bucket is over: its header ends in UTC, without "open", and it has no Phone row.
        scrollTo("Yesterday App")
        compose.waitForText("Yesterday App")
        compose.onNodeWithTag("usage-bucket-${today - day}")
            .assert(hasText("UTC", substring = true) and !hasText("open", substring = true))
        // Its last row can sit just under the screen's edge: a lazy list composes only what shows.
        scrollTo("1 app")
        compose.onNodeWithText("1 app").assertExists()
    }

    /** Week shows Android's weeks in place of its days; Day brings them back. */
    @Test
    fun switchingIntervals() {
        show(fake())
        compose.waitForText("Test App 1")
        compose.onNodeWithTag("usage-interval WEEKS").performClick()
        compose.waitForText("Week App")
        compose.waitFor("the days are gone") { gone("Test App 1") }
        compose.onNodeWithTag("usage-interval WEEKS").assertIsOn()
        // An interval Android has nothing for says so.
        compose.onNodeWithTag("usage-interval MONTHS").performClick()
        compose.waitForText("No usage data")
        compose.onNodeWithTag("usage-interval DAYS").performClick()
        compose.waitForText("Test App 1")
        compose.waitFor("the weeks are gone") { gone("Week App") }
    }

    /** All 7 apps opens the bucket's page with every app and every field; Back returns to the list. */
    @Test
    fun allAppsOpensTheBucketAndBackReturns() {
        show(fake())
        compose.waitForText("Test App 1")
        scrollTo("All 7 apps")
        compose.onNodeWithText("All 7 apps").performClick()
        compose.waitFor("the bucket's page") {
            compose.onAllNodes(hasTestTag("usage-detail")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForText("Last service")
        compose.onNodeWithTag("usage-detail").performScrollToNode(hasTestTag("usage-detail-com.example.app7"))
        compose.waitForText("Test App 7")
        compose.onNodeWithContentDescription("Back").performClick()
        compose.waitForText(USAGE_LINE)
        compose.waitFor("the list is back") {
            compose.onAllNodes(hasTestTag("usage-detail")).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText("Phone").assertExists()
    }

    /** Without usage access: the line and the button that asks for it, and no buckets. */
    @Test
    fun withoutAccessItAsksForIt() {
        val source = fake().apply { access = false }
        show(source)
        compose.waitForText("Needs usage access")
        compose.onNodeWithText("Allow usage access").assertExists()
        assertGone("Test App 1")
        assertGone("Phone")
        compose.onNodeWithTag("usage-interval DAYS").assertDoesNotExist()
    }

    private fun assertGone(text: String) = assertTrue("“$text” is shown", gone(text))
}
