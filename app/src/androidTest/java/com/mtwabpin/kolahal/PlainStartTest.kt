// LAST_UPDATED: [2026-12-23 Wed 19:23]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.content.Context
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.core.content.edit
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogMarks
import com.mtwabpin.kolahal.data.LogRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Home after crashes in a row ([PlainStart]). The crashes are written as the crash handler stores them, and
 * [PlainStart.decide] is what the start of the process calls: a test can't crash its own process.
 */
@RunWith(AndroidJUnit4::class)
class PlainStartTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    // The crash preferences, put back after.
    @get:Rule
    val crashReports = CrashReportsAside()

    @get:Rule
    val lines = LogLinesSince()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val prefs = context.getSharedPreferences("crash", Context.MODE_PRIVATE)
    private var filter: String? = null

    @Before
    fun setUp() {
        filter = logs.filter
        prefs.edit(commit = true) { clear() }
    }

    @After
    fun tearDown() {
        PlainStart.on = false
        logs.filter = filter
    }

    private fun crashedTwice() {
        val now = System.currentTimeMillis()
        prefs.edit(commit = true) { putString("start.crashes", StartGuard.text(listOf(now - 5_000, now))) }
    }

    /** The lines so far and the filter go out of view, the log says so, and `restart` brings both back at the next start. */
    @Test
    fun theLogIsSetAsideAndComesBack() {
        val old = logs.add(LogKind.OUTPUT, "plain old")
        logs.marks.set(LogMarks.HIDDEN_UP_TO to old - 1)
        val line = logs.add(LogKind.OUTPUT, "plain line")
        logs.filter = "errors"

        crashedTwice()
        PlainStart.decide(context)
        assertTrue(PlainStart.on)
        assertTrue(logs.isHidden(line))
        assertNull(logs.filter)
        PlainStart.say(context)
        val said = logs.recent(20).single { it.id > line && it.text.startsWith("Kolahal kept stopping") }
        assertFalse(logs.isHidden(said.id))
        assertEquals("restart", said.ctx.values[LogContext.RUN])

        // Another plain start in a row still knows what was hidden before the first.
        PlainStart.decide(context)
        assertTrue(PlainStart.on && logs.isHidden(said.id))

        PlainStart.leave(context)
        // Still hidden: home is on screen until the process ends.
        assertTrue(logs.isHidden(line))
        PlainStart.decide(context)
        assertFalse(PlainStart.on)
        assertFalse(logs.isHidden(line))
        assertEquals(old - 1, logs.marks.long(LogMarks.HIDDEN_UP_TO))
        assertEquals("errors", logs.filter)
    }

    /** One crash is a crash: the next start is as always, and nothing is hidden. */
    @Test
    fun oneCrashChangesNothing() {
        val line = logs.add(LogKind.OUTPUT, "plain line")
        prefs.edit(commit = true) { putString("start.crashes", "${System.currentTimeMillis()}") }
        PlainStart.decide(context)
        assertFalse(PlainStart.on)
        assertFalse(logs.isHidden(line))
        PlainStart.say(context)
        assertTrue(logs.recent(20).none { it.id > line && it.text.startsWith("Kolahal kept stopping") })
    }

    /**
     * With widgets pages on, a plain start shows the log and its prompt alone. In a normal start home is a pager with
     * the widgets pages in it, all of them drawn soon after the start.
     */
    @Test
    fun homeIsTheLogAlone() {
        notFirstStart(context)
        Config.get(context).set(Keys.WIDGETS_SHOW, true)
        PlainStart.on = true
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor("the prompt") { shown("prompt") }
            assertFalse(shown("home-pager"))
        }
        PlainStart.on = false
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.waitFor("home with its pages") { shown("home-pager") }
        }
    }

    private fun shown(tag: String): Boolean = compose.onAllNodesWithTag(tag, useUnmergedTree = true)
        .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
}
