// LAST_UPDATED: [2026-12-24 Thu 17:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/** The chips over the prompt while the log is searched, in both home styles, and the days the results are under. */
@RunWith(AndroidJUnit4::class)
class LogSearchChipsTest {
    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lab = LabOn(Lab.Feature.LOG_SEARCH)

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val logs = LogRepository.get(app)
    private val token = "lsc${System.nanoTime()}"

    /** A line of [token] at noon, [days] days ago. Older ones are added first, as they came. */
    private fun add(text: String, days: Long, ctx: LogContext = LogContext.EMPTY): Long {
        val zone = ZoneId.systemDefault()
        val at = if (days == 0L) System.currentTimeMillis()
        else LocalDate.now(zone).minusDays(days).atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        val id = logs.maxId() + 1
        logs.restore(LogEntry(id, at, LogKind.OUTPUT, null, "$token $text", ctx))
        return id
    }

    private fun show(style: String): TerminalViewModel {
        Config.get(app).set(Keys.HOME_STYLE, style)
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
        compose.waitUntil(5_000) { vm.rowsLoaded.value }
        return vm
    }

    private fun type(vm: TerminalViewModel, text: String) =
        compose.runOnIdle { vm.onInputChange(TextFieldValue(text, TextRange(text.length))) }

    private fun exists(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    private fun chip(word: String) = compose.onNodeWithTag("search-chip-$word")

    /** What the search says of itself; nothing until it shows, a moment after the words were typed. */
    private fun summary() = compose.onAllNodesWithTag("log-search-summary").fetchSemanticsNodes()
        .firstOrNull()?.config?.get(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }

    private fun chipsAndTypedWordsAreOne(style: String) {
        val before = add("older", 2)
        val link = add("parcel", 1, LogContext.of(LogContext.URL to "https://example.com/$token"))
        val plain = add("bread", 1)
        val now = add("newer", 0)
        val vm = show(style)
        assertTrue("no chips without a search", !exists("search-chips"))

        type(vm, "/$token")
        compose.waitUntil(5_000) { exists("search-chips") && exists("line-$now") && exists("line-$before") }
        compose.onNodeWithTag("search-chips").assertHeightIsAtLeast(48.dp)
        chip("yesterday").assertIsNotSelected().assertTextEquals("Yesterday")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
        // Right above the prompt: nothing of the search is under them.
        val chips = compose.onNodeWithTag("search-chips").getUnclippedBoundsInRoot()
        assertTrue(chips.top >= compose.onNodeWithTag("log-search-summary").getUnclippedBoundsInRoot().bottom - 1.dp)

        // A tap adds the word; the day's lines are left.
        chip("yesterday").performClick()
        compose.waitUntil(5_000) { exists("line-$link") && exists("line-$plain") && !exists("line-$now") && !exists("line-$before") }
        assertEquals("/$token @yesterday ", vm.input.text)
        chip("yesterday").assertIsSelected()
        chip("today").assertIsNotSelected()

        // A second narrows further.
        chip("links").performClick()
        compose.waitUntil(5_000) { exists("line-$link") && !exists("line-$plain") }
        assertEquals("/$token @yesterday @links ", vm.input.text)

        // Another tap takes the word away.
        chip("yesterday").performClick()
        chip("links").performClick()
        compose.waitUntil(5_000) { exists("line-$now") && exists("line-$before") }
        assertEquals("/$token ", vm.input.text)

        // A typed word marks its chip, and an empty result says what was asked for.
        type(vm, "/$token late @today")
        chip("today").assertIsSelected()
        compose.waitUntil(5_000) { summary() == "Nothing for “$token late” today" }

        type(vm, "")
        compose.waitUntil(5_000) { !exists("search-chips") }
    }

    @Test
    fun chipsAndTypedWordsAreOneInTheGuiStyle() = chipsAndTypedWordsAreOne("gui")

    @Test
    fun chipsAndTypedWordsAreOneInTheTtyStyle() = chipsAndTypedWordsAreOne("tty")

    private fun withoutLabASearchHasNoChips(style: String) {
        Config.get(app).set(Keys.LAB_ON, "off")
        val now = add("newer", 0)
        val vm = show(style)
        type(vm, "/$token")
        // The line shows in the log too, before the search does: the summary says the search is there.
        compose.waitUntil(5_000) { exists("log-search-summary") && exists("line-$now") }
        assertTrue(!exists("search-chips"))
        type(vm, "/$token late")
        compose.waitUntil(5_000) { summary() == "No line has “$token late” · Esc or back to close" }
        assertTrue(vm.suggestions("/@yest").isEmpty())
    }

    /** With Lab off a search has its words and its sources alone, in both styles. */
    @Test
    fun withoutLabASearchHasNoChipsInTheGuiStyle() = withoutLabASearchHasNoChips("gui")

    @Test
    fun withoutLabASearchHasNoChipsInTheTtyStyle() = withoutLabASearchHasNoChips("tty")

    /** Lines of more than one day come under their days, today's too; today's alone need no heading. */
    @Test
    fun theResultsAreUnderTheirDays() {
        val before = add("older", 1)
        val now = add("newer", 0)
        val vm = show("gui")
        type(vm, "/$token")
        fun rows() = vm.search.value?.rows.orEmpty()
        val today = LocalDate.now()
        compose.waitUntil(5_000) { rows().size == 4 }
        assertEquals(
            listOf(today.minusDays(1), before, today, now),
            rows().map { if (it is LogRow.Day) it.day else (it as LogRow.Entry).entry.id },
        )
        val headings = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        assertEquals(2, compose.onAllNodes(headings).fetchSemanticsNodes().count { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith("──") }
        })
        type(vm, "/$token @today")
        compose.waitUntil(5_000) { rows().singleOrNull().let { it is LogRow.Entry && it.entry.id == now } }
    }
}
