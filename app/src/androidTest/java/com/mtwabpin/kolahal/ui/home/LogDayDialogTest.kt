// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Lab's Go to a day in the log: a tap on a day's line opens the calendar, and the log goes to the day picked, in both home styles. */
@RunWith(AndroidJUnit4::class)
class LogDayDialogTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val logs = LogRepository.get(app)
    private val config = Config.get(app)
    private val token = "ldd${System.nanoTime()}"

    /** Days still to come, in one month: the log's days only go forward, so days before its last line would show no line of their own. */
    private val first = LocalDate.now().plusMonths(1).withDayOfMonth(2)

    @Before
    fun setUp() {
        logs.filter = null
        config.set(Keys.LOG_TIPS, "off")
    }

    @After
    fun tearDown() {
        logs.filter = null
        com.mtwabpin.kolahal.contacts.ContactsRepository.get(app).setActive(false)
    }

    /** Home in [style] with forty lines on each of two days, and two on a third. */
    private fun home(style: String, on: Boolean): TerminalViewModel {
        config.set(Keys.HOME_STYLE, style)
        if (on) {
            config.set(Keys.LAB_ON, "on")
            config.set(Lab.Feature.LOG_DAYS.switch!!.key, "on")
        }
        for ((day, count) in listOf(first to 40, first.plusDays(1) to 40, first.plusDays(2) to 2)) {
            val from = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            logs.addAll(List(count) { LogRepository.Pending(LogKind.OUTPUT, "$token ${day.dayOfMonth}-$it", null, LogContext.EMPTY, from + it * 60_000) })
        }
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) { TerminalScreen(vm) }
            }
        }
        compose.waitUntil(10_000) { vm.rows.value.any { it is LogRow.Entry && it.entry.text == "$token 4-1" } }
        compose.waitUntil(5_000) { exists(dayLine(first.plusDays(2))) }
        return vm
    }

    /** A line that names a day and takes a tap. */
    private val takesTap = SemanticsMatcher("goes to another day") {
        it.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == DAY_TAP_LABEL
    }

    private fun exists(what: SemanticsMatcher) = compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty()
    private fun dayLine(day: LocalDate) = hasText(day.format(TimeFormats.dayFormat(Locale.getDefault())), substring = true)

    /** The calendar's cell for [day], which says the whole date. */
    private fun cell(day: LocalDate): SemanticsMatcher {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(Locale.getDefault(), "yMMMMEEEEd")
        return hasText(day.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault())), substring = true)
    }

    private fun theLogGoesToTheDay(style: String) {
        val vm = home(style, on = true)
        compose.onNode(dayLine(first.plusDays(2))).performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("log-day-ok").fetchSemanticsNodes().isNotEmpty() }
        assertTrue(vm.logDays.asked.value!!.first.keys.containsAll(listOf(first, first.plusDays(1), first.plusDays(2))))
        compose.onNode(cell(first.plusDays(1))).performClick()
        compose.onNodeWithTag("log-day-ok").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithTag("log-day-ok").fetchSemanticsNodes().isEmpty() }

        // Its line is at the top of the log, and the day's first lines under it.
        compose.waitUntil(5_000) { vm.jumpTo.value == null && exists(dayLine(first.plusDays(1))) }
        compose.waitForIdle()
        val log = compose.onNodeWithTag("log").fetchSemanticsNode().boundsInRoot
        val line = compose.onNode(dayLine(first.plusDays(1))).fetchSemanticsNode().boundsInRoot
        assertTrue("$line in $log", line.top - log.top < log.height / 4)
        assertTrue(exists(hasText("$token 3-0", substring = true)))
        assertEquals("not at the newest line", false, exists(hasText("$token 4-1", substring = true)))
    }

    @Test
    fun theLogGoesToTheDayInTheGuiStyle() = theLogGoesToTheDay("gui")

    @Test
    fun theLogGoesToTheDayInTheTtyStyle() = theLogGoesToTheDay("tty")

    @Test
    fun withTheSwitchOffTheLineTakesNoTap() {
        val vm = home("gui", on = false)
        compose.onNode(dayLine(first.plusDays(2))).assertHasNoClickAction()
        // With it on it takes one, but not over a filter's lines.
        compose.runOnIdle {
            config.set(Keys.LAB_ON, "on")
            config.set(Lab.Feature.LOG_DAYS.switch!!.key, "on")
        }
        compose.onNode(dayLine(first.plusDays(2)).and(takesTap)).assertExists()
        compose.runOnIdle { vm.filterLog(LogFilter.OfKind(LogFilter.Kind.STARRED)) }
        compose.waitUntil(5_000) { !exists(takesTap) }
        compose.runOnIdle { vm.filterLog(null) }
        compose.waitUntil(5_000) { exists(takesTap) }
    }
}
