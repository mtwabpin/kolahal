// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.app.Application
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pinch
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.sheetAction
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.terminal.lineTimeFormat
import com.mtwabpin.kolahal.ui.theme.BottomCorners
import com.mtwabpin.kolahal.ui.theme.HomePage
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.LocalBottomCorners
import com.mtwabpin.kolahal.ui.theme.LocalHomePage
import com.mtwabpin.kolahal.ui.theme.ScreenCorner
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.withLab
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import java.util.TimeZone

/** The home screen's layout rules, on a frame smaller than the phone. */
@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    /**
     * The v2 rule: its composition runs its coroutines on the main thread. The old rule's ran them
     * on whatever thread resumed them, so the log's reload, setting its rows on a worker thread,
     * could recompose there while the main thread drew, and closing the screen then crashed
     * (aQuickActionRuns, 28 November 2026).
     */
    @get:Rule
    val compose = createComposeRule()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = com.mtwabpin.kolahal.LogLinesSince()

    /** Home's focus, for taking it from the prompt. */
    private var focusManager: androidx.compose.ui.focus.FocusManager? = null

    private fun show(width: Dp, height: Dp): TerminalViewModel {
        // On the main thread, as the activity makes it.
        val vm = vms.terminal(app)
        compose.setContent {
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            // The frame is all the room there is: the keyboard (the emulator shows one for the
            // focused prompt) and the system bars are taken out of the window, not of the frame.
            KolahalTheme {
                Box(
                    Modifier
                        .size(width, height)
                        .testTag("frame")
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    TerminalScreen(vm)
                }
            }
        }
        return vm
    }

    private fun type(vm: TerminalViewModel, text: String) {
        compose.runOnIdle { vm.onInputChange(TextFieldValue(text, TextRange(text.length))) }
        compose.waitForIdle()
    }

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode().config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(
            results
        )
        return results.single()
    }

    /**
     * The suggestion list is capped at 40% of the window, which can be more than the room left
     * above the key bar and prompt: the list must give way, not push them out (21 October 2026).
     */
    @Test
    fun longSuggestionListKeepsKeyBarAndPromptInside() {
        config.set(Keys.SUGGESTIONS, "30")
        config.set(Keys.KEYBAR_SHOW, "on")
        config.set(Keys.KEYBAR_AUTO, "off")
        val vm = show(360.dp, 320.dp)
        type(vm, "s")
        compose.onNodeWithTag("suggestions").assertExists()
        val frame = compose.onNodeWithTag("frame").getUnclippedBoundsInRoot()
        // Pushed out, or squeezed to nothing at the bottom: both lose the prompt.
        val prompt =
            compose.onNodeWithTag("prompt", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue(
            "the prompt ends at ${prompt.bottom}, the frame at ${frame.bottom}",
            prompt.bottom <= frame.bottom
        )
        assertTrue(
            "the prompt is ${prompt.bottom - prompt.top} tall",
            prompt.bottom - prompt.top >= 16.dp
        )
        val rows = compose.onAllNodesWithTag("keybar", useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue(rows.isNotEmpty())
        for (row in rows) {
            val bottom = with(compose.density) { row.boundsInRoot.bottom.toDp() }
            assertTrue(
                "a key bar row ends at $bottom, the frame at ${frame.bottom}",
                bottom <= frame.bottom && row.size.height > 0
            )
        }
    }

    /**
     * The suggestions follow each key: read where they show, not by all of home, they still change as you type.
     * A row is found by its name alone: another row's description can name it (`gui` lists settings and todo).
     */
    @Test
    fun theSuggestionsFollowEachKey() {
        val vm = show(360.dp, 700.dp)
        fun suggested(text: String) = compose.onAllNodes(
            hasText(
                text,
                substring = false,
                ignoreCase = true
            ) and androidx.compose.ui.test.hasAnyAncestor(hasTestTag("suggestions")),
            useUnmergedTree = true,
        ).fetchSemanticsNodes().isNotEmpty()
        type(vm, "sett")
        compose.waitUntil(5_000) { suggested("settings") }
        type(vm, "tod")
        compose.waitUntil(5_000) { suggested("todo") }
        assertFalse("still suggests settings", suggested("settings"))
    }

    /**
     * A line that matches nothing offers to save it, in the GUI's rows and on the grid: the reminder's row says
     * when it goes off, and a tap on the note's row saves the line at once and empties the prompt. With `suggestions.save-line`.
     */
    @Test
    fun aLineThatMatchesNothingIsSavedByATap() {
        config.set(Keys.SUGGESTIONS_SAVE_LINE, "on")
        val notes = com.mtwabpin.kolahal.productivity.NoteStore.get(app)
        val word = "zqsave${System.nanoTime() % 100_000}"
        val typed = "$word tomorrow 10:30"
        fun row(text: String) = hasText(text, substring = true) and
                androidx.compose.ui.test.hasAnyAncestor(hasTestTag("suggestions"))
        fun shows(text: String) = compose.onAllNodes(row(text)).fetchSemanticsNodes().isNotEmpty()
        config.set(Keys.CLOCK_24H, "on")
        val vm = show(360.dp, 700.dp)
        try {
            for (part in listOf("gui", "tty")) {
                compose.runOnIdle { config.set(Keys.TTY_SUGGESTIONS, part) }
                type(vm, typed)
                compose.waitUntil(5_000) { shows("Save as a note") }
                assertTrue(part, shows("Remind me") && shows("$word, Tomorrow 10:30"))
                compose.onNode(row("Save as a note")).performClick()
                compose.waitUntil(5_000) { notes.all().any { it.text == typed } }
                compose.runOnIdle { assertEquals("", vm.input.text) }
                notes.all().filter { it.text == typed }.forEach { notes.remove(it.id) }
            }
        } finally {
            notes.all().filter { it.text == typed }.forEach { notes.remove(it.id) }
        }
    }

    /** A script with a status line, pinned or not, for as long as [block] runs. */
    private fun withStatusLine(name: String, text: String, pinned: Boolean, block: () -> Unit) {
        val scripts = com.mtwabpin.kolahal.data.ScriptRepository.get(app)
        val s = scripts.create(name, com.mtwabpin.kolahal.data.ScriptLang.LUA, "status('x')")
        try {
            if (pinned) scripts.setAccess(
                s.id,
                com.mtwabpin.kolahal.script.ScriptAccess.HEADER,
                true
            )
            com.mtwabpin.kolahal.data.KvStore(app, Stores.STATUS).set(name, text)
            block()
        } finally {
            scripts.delete(s.id)
            com.mtwabpin.kolahal.data.StatusLines.clear(app, name)
        }
    }

    /**
     * Home as Settings shows it, not typing whatever the emulator's keyboard does (up, it counts as
     * typing); text in the prompt still does.
     */
    private fun showResting(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp)) {
                    TerminalScreen(vm, preview = TerminalViewModel.Peek(null, typing = false))
                }
            }
        }
        return vm
    }

    /**
     * In a page's picture of home, nothing of home is drawn where the page has Back and a name over it, in either style: not
     * the header, a pinned line or the log's older lines. Without the page they are there.
     */
    @Test
    fun nothingIsDrawnUnderWhatAPageHasOverHome() =
        withStatusLine("covered-home", "NZ 136/8", pinned = true) {
            config.set(Keys.HEADER_SHOW, "on")
            val logs = LogRepository.get(app)
            repeat(60) { logs.add(LogKind.OUTPUT, "covered line $it") }
            val vm = vms.terminal(app)
            val top = CoveredTop()
            var covered by mutableStateOf<CoveredTop?>(null)
            compose.setContent {
                KolahalTheme {
                    Box(Modifier.size(360.dp, 700.dp).testTag("frame").then(top.onPicture).consumeWindowInsets(WindowInsets.safeDrawing)) {
                        CompositionLocalProvider(LocalCoveredTop provides covered) {
                            TerminalScreen(vm, preview = TerminalViewModel.Peek(null, typing = false))
                        }
                        // Where the page's Back and name are. It draws nothing itself.
                        Box(Modifier.padding(4.dp).size(200.dp, 60.dp).then(top.onCover))
                    }
                }
            }
            val bottom = with(compose.density) { 64.dp.roundToPx() }
            /** How many points differ from home's margin, from its top to the end of what is over it. */
            fun drawn(): Int {
                val image = compose.onNodeWithTag("frame").captureToImage().toPixelMap()
                val ground = image[1, bottom - 1]
                return (0 until bottom).sumOf { y -> (0 until image.width).count { x -> image[x, y] != ground } }
            }
            for (style in listOf("gui", "tty")) {
                config.set(Keys.HOME_STYLE, style)
                val there = if (style == "tty") hasTestTag("tty-home") else hasText("covered line 59", substring = true)
                compose.waitUntil(5_000) { compose.onAllNodes(there).fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                assertTrue("$style: home has nothing at its top", drawn() > 0)
                compose.runOnIdle { covered = top }
                compose.waitForIdle()
                assertEquals("$style: points drawn under the page's top", 0, drawn())
                compose.runOnIdle { covered = null }
                compose.waitForIdle()
            }
        }

    /** The header stays one line while typing; the pinned header steps aside for the suggestions. */
    @Test
    fun whileTypingThePinnedHeaderStepsAside() =
        withStatusLine("pinned-home", "NZ 136/8", pinned = true) {
            config.set(Keys.HEADER_SHOW, "on")
            val vm = showResting()
            compose.onNodeWithTag("header").assertExists()
            compose.onNodeWithText("NZ 136/8").assertExists()
            type(vm, "s")
            compose.onNodeWithTag("header").assertExists()
            compose.onNodeWithTag("pinned-header").assertDoesNotExist()
            type(vm, "")
            compose.onNodeWithText("NZ 136/8").assertExists()
        }

    /** header.show off (the default): no header, and it comes back when turned on. */
    @Test
    fun headerCanBeTurnedOff() {
        assertEquals(false, Keys.HEADER_SHOW.default)
        val vm = show(360.dp, 700.dp)
        compose.onNodeWithTag("header").assertDoesNotExist()
        type(vm, "s")
        compose.onNodeWithTag("header").assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.HEADER_SHOW, "on") }
        compose.onNodeWithTag("header").assertExists()
    }

    /**
     * header.pinned: on by default. Off, the pinned header is gone in both styles and the log has its room; the pins are kept,
     * so on again it shows them.
     */
    @Test
    fun thePinnedHeaderCanBeTurnedOff() = withStatusLine("pinned-home", "NZ 136/8", pinned = true) {
        assertEquals(true, Keys.HEADER_PINNED.default)
        showResting()
        fun there() = compose.onAllNodesWithTag("pinned-header", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()
        for (style in listOf("gui", "tty")) {
            compose.runOnIdle { config.set(Keys.HOME_STYLE, style) }
            compose.waitUntil(5_000) { there() }
            compose.waitForIdle()
            val room = bounds("pinned-header").let { it.bottom - it.top }
            val under = bounds("log").top
            compose.runOnIdle { config.set(Keys.HEADER_PINNED, "off") }
            compose.waitUntil(5_000) { !there() }
            compose.waitForIdle()
            assertEquals("$style: the log's top", (under - room).value, bounds("log").top.value, 1f)
            compose.runOnIdle { config.set(Keys.HEADER_PINNED, "on") }
            compose.waitUntil(5_000) { there() }
            compose.waitForIdle()
            assertEquals("$style: the log's top, on again", under.value, bounds("log").top.value, 1f)
        }
    }

    /** Only a script you pinned shows its line at the top, with the header on or off. */
    @Test
    fun onlyPinnedScriptsShowAtTheTop() = withStatusLine("pinned-home", "NZ 136/8", pinned = true) {
        withStatusLine("unpinned-home", "US AQI 131", pinned = false) {
            showResting()
            // The status may sit inside a tappable row that merges its text: look in the unmerged tree,
            // and wait for it, as the header lays out again when it hides.
            fun shown(text: String) =
                compose.onAllNodesWithText(text, useUnmergedTree = true).fetchSemanticsNodes()
                    .isNotEmpty()
            compose.waitUntil(5_000) { shown("NZ 136/8") }
            assertFalse(shown("US AQI 131"))
            compose.runOnIdle { config.set(Keys.HEADER_SHOW, "off") }
            compose.waitUntil(5_000) { shown("NZ 136/8") }
        }
    }

    /** The settings item, when you choose it, opens Settings. */
    @Test
    fun theSettingsItemOpensSettings() {
        config.set(Keys.HEADER_SHOW, "on")
        config.set(Keys.HEADER_RIGHT, "settings,battery")
        val vm = show(360.dp, 700.dp)
        compose.onNodeWithContentDescription("Settings").performClick()
        compose.waitUntil(5_000) { vm.screen.value == com.mtwabpin.kolahal.terminal.Screen.SETTINGS }
    }

    /** log.taller-taps: a line you can tap is taller than plain output, unless it's turned off. */
    @Test
    fun tappableLinesAreTallerUnlessTurnedOff() {
        val logs = LogRepository.get(app)
        val command = logs.add(com.mtwabpin.kolahal.data.LogKind.COMMAND, "lh echo")
        val output = logs.add(com.mtwabpin.kolahal.data.LogKind.OUTPUT, "lh plain")
        try {
            Term.lineHeight = 25
            Term.tallerTaps = true
            show(360.dp, 700.dp)
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("line-$output").fetchSemanticsNodes().isNotEmpty()
            }
            fun height(id: Long) = compose.onNodeWithTag("line-$id").getUnclippedBoundsInRoot()
                .let { it.bottom - it.top }
            // In sp: a larger system text size makes the lines taller with the text.
            val scale = app.resources.configuration.fontScale
            assertEquals(35f * scale, height(command).value, 1f)
            assertEquals(25f * scale, height(output).value, 1f)
            compose.runOnIdle { Term.tallerTaps = false }
            assertEquals(25f * scale, height(command).value, 1f)
            // Set shorter than a line of text with its padding: as short as the text allows, tappable or not.
            compose.runOnIdle { Term.lineHeight = 10 }
            assertTrue(height(output).value < 20f)
            assertEquals(height(output).value, height(command).value, 0.5f)
        } finally {
            Term.tallerTaps = Keys.LOG_TALLER_TAPS.default
            Term.lineHeight = Keys.LOG_LINE_HEIGHT.default
            logs.delete(command)
            logs.delete(output)
        }
    }

    /** Sets the phone's time zone; false if this device won't let a test do that. */
    private fun setZone(id: String): Boolean {
        shell("cmd alarm set-timezone $id")
        val until = SystemClock.uptimeMillis() + 5_000
        while (TimeZone.getDefault().id != id && SystemClock.uptimeMillis() < until) Thread.sleep(50)
        return TimeZone.getDefault().id == id
    }

    /** The phone changing time zone under a home that stays up: a line's time and day follow at once, as the header's do. */
    @Test
    fun theLogFollowsThePhonesTimeZone() {
        // It changes a real setting, so it never runs on a phone.
        assumeTrue("only on an emulator", Build.HARDWARE == "ranchu")
        val logs = LogRepository.get(app)
        val before = TimeZone.getDefault().id
        // More than a day apart: the hour and the date both differ.
        val east = "Pacific/Kiritimati"
        val west = "Pacific/Pago_Pago"
        // Only this line shows, and being days old it has a day divider.
        logs.hideScreen()
        val at = System.currentTimeMillis() - 3 * 86_400_000L
        logs.addAll(
            listOf(
                LogRepository.Pending(
                    LogKind.COMMAND,
                    "tz line",
                    null,
                    LogContext.EMPTY,
                    at
                )
            )
        )
        val line = logs.recent(limit = 10).single { it.text == "tz line" }.id
        try {
            assumeTrue("this device can't set its time zone from a test", setZone(east))
            val vm = show(360.dp, 700.dp)
            fun shows(zone: String) {
                val time = lineTimeFormat(config[Keys.CLOCK_24H]).apply {
                    timeZone = TimeZone.getTimeZone(zone)
                }.format(Date(at))
                val day = Instant.ofEpochMilli(at).atZone(ZoneId.of(zone)).toLocalDate()
                compose.waitUntil(5_000) {
                    compose.onAllNodes(hasTestTag("line-$line") and hasText(time))
                        .fetchSemanticsNodes().isNotEmpty() &&
                            vm.rows.value.any { it is LogRow.Day && it.day == day }
                }
            }
            shows(east)
            assertTrue(setZone(west))
            shows(west)
        } finally {
            shell("cmd alarm set-timezone $before")
            logs.unhide()
            logs.delete(line)
        }
    }

    /** Changed while another screen is up: the days are right on coming back, with no new line to bring that on. */
    @Test
    fun theDaysFollowAZoneThatChangedElsewhere() {
        assumeTrue("only on an emulator", Build.HARDWARE == "ranchu")
        val logs = LogRepository.get(app)
        val before = TimeZone.getDefault().id
        logs.hideScreen()
        val at = System.currentTimeMillis() - 3 * 86_400_000L
        logs.addAll(
            listOf(
                LogRepository.Pending(
                    LogKind.COMMAND,
                    "tz away",
                    null,
                    LogContext.EMPTY,
                    at
                )
            )
        )
        val line = logs.recent(limit = 10).single { it.text == "tz away" }.id
        try {
            assumeTrue(
                "this device can't set its time zone from a test",
                setZone("Pacific/Kiritimati")
            )
            val vm = vms.terminal(app)
            val onHome = androidx.compose.runtime.mutableStateOf(true)
            compose.setContent { KolahalTheme { if (onHome.value) TerminalScreen(vm) } }
            fun shows(zone: String) {
                val day = Instant.ofEpochMilli(at).atZone(ZoneId.of(zone)).toLocalDate()
                compose.waitUntil(5_000) { vm.rows.value.any { it is LogRow.Day && it.day == day } }
            }
            shows("Pacific/Kiritimati")
            compose.runOnUiThread { onHome.value = false }
            compose.waitForIdle()
            assertTrue(setZone("Pacific/Pago_Pago"))
            compose.runOnUiThread { onHome.value = true }
            shows("Pacific/Pago_Pago")
        } finally {
            shell("cmd alarm set-timezone $before")
            logs.unhide()
            logs.delete(line)
        }
    }

    /** The header's ⚙ shows no word; a screen reader still has one to say. */
    @Test
    fun headerSettingsHasANameForScreenReaders() {
        config.set(Keys.HEADER_SHOW, "on")
        config.set(Keys.HEADER_LEFT, "time,settings")
        show(360.dp, 700.dp)
        compose.onNodeWithContentDescription("Settings").assertExists()
    }

    @Test
    fun dollarOpensQuickActions() {
        show(360.dp, 700.dp)
        // A screen reader hears "Quick actions", not "dollar".
        compose.onNodeWithTag("prompt-quick").assertContentDescriptionEquals("Quick actions")
        compose.onNodeWithTag("prompt-quick").performClick()
        // The sheet opens once the keyboard is down ([HomeSheetKeyboardTest]).
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Unlocks this week").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Quick actions").assertIsDisplayed()
        compose.onNodeWithText("Unlocks this week").assertIsDisplayed()
        // The most used rows are at the bottom, nearest the thumb, and show at once: Settings last.
        compose.onNodeWithText("Notifications").assertIsDisplayed()
        compose.onNodeWithText("Settings").assertIsDisplayed()
        val notifications = compose.onNodeWithText("Notifications").getUnclippedBoundsInRoot()
        val settings = compose.onNodeWithText("Settings").getUnclippedBoundsInRoot()
        assertTrue("Settings at ${settings.top}, Notifications at ${notifications.top}", settings.top > notifications.top)
    }

    /**
     * An eager alias's name typed at the prompt, a key at a time, becomes what it stands for; one that
     * ends in RET runs it at once.
     */
    @Test
    fun anEagerAliasTypedAtThePromptExpandsOrRuns() {
        val logs = LogRepository.get(app)
        val prefs = AppPrefs.get(app)
        // Nothing runs on its own while the names are typed.
        config.set(Keys.LAUNCH_INSTANT, "off")
        prefs.setAlias("zqg", "echo eager ", eager = true)
        prefs.setAlias("zqr", "echo hi RET", eager = true)
        try {
            val vm = show(360.dp, 700.dp)
            val prompt = compose.onNodeWithTag("prompt")
            "zqg".forEach { prompt.performTextInput(it.toString()) }
            compose.runOnIdle {
                assertEquals("echo eager ", vm.input.text)
                assertEquals(TextRange(11), vm.input.selection)
            }

            compose.runOnIdle { vm.onInputChange(TextFieldValue("")) }
            "zqr".forEach { prompt.performTextInput(it.toString()) }
            compose.waitUntil(5_000) { logs.recent(50, afterId = lines.start).any { it.text == "hi" } }
            assertTrue(logs.recent(50, afterId = lines.start).any { it.kind == LogKind.COMMAND && it.text == "echo hi" })
            compose.runOnIdle { assertEquals("", vm.input.text) }
        } finally {
            prefs.setAlias("zqg", null)
            prefs.setAlias("zqr", null)
        }
    }

    /** A tap on a quick action runs it and closes the sheet: Unlocks this week runs `unlocks 7`. */
    @Test
    fun aQuickActionRuns() {
        val logs = LogRepository.get(app)
        show(360.dp, 700.dp)
        compose.onNodeWithTag("prompt-quick").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Unlocks this week").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Unlocks this week").performClick()
        compose.waitUntil(5_000) { logs.recent(50, afterId = lines.start).any { it.text == "unlocks 7" } }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes().isEmpty() }
    }

    /**
     * suggestions.wrap: a setting's description is cut to one line, or (on) shown whole over more
     * lines in its own column, its first line level with the setting's name.
     */
    @Test
    fun wrappedDescriptionsShowWhole() {
        val vm = show(360.dp, 700.dp)
        type(vm, "config set header.sh")
        val help =
            compose.onNodeWithText(Keys.HEADER_SHOW.help, substring = true, useUnmergedTree = true)
        assertEquals(1, help.layout().lineCount)

        compose.runOnIdle { config.set(Keys.SUGGESTIONS_WRAP, "on") }
        val wrapped = help.layout()
        assertTrue("${wrapped.lineCount} lines", wrapped.lineCount > 1)
        // The setting's name exactly: a line of the history that holds it (`config set header.show on`) may be suggested too.
        val name =
            compose.onNodeWithText(Keys.HEADER_SHOW.key, useUnmergedTree = true)
        val nameBounds = name.getUnclippedBoundsInRoot()
        val helpBounds = help.getUnclippedBoundsInRoot()
        assertTrue(
            "the description starts at ${helpBounds.left}, the name ends at ${nameBounds.right}",
            helpBounds.left >= nameBounds.right
        )
        with(compose.density) {
            val nameBaseline = nameBounds.top + name.layout().firstBaseline.toDp()
            val helpBaseline = helpBounds.top + wrapped.firstBaseline.toDp()
            assertEquals(nameBaseline.value, helpBaseline.value, 1f)
        }
    }

    /** keyboard.on-home: coming back to home (from an app, or unlocking) focuses the prompt, not only Home. */
    @Test
    fun keyboardOnHomeAlsoOnReturn() {
        val vm = show(360.dp, 700.dp)
        val asked = java.util.concurrent.atomic.AtomicInteger()
        val subscribed = java.util.concurrent.CountDownLatch(1)
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            vm.events.onSubscription { subscribed.countDown() }
                .collect { if (it == UiEvent.FocusPrompt) asked.incrementAndGet() }
        }
        try {
            subscribed.await()
            compose.runOnIdle { vm.onResume(); vm.onWindowFocused() }
            Thread.sleep(300)
            assertEquals("off: nothing asks for the keyboard", 0, asked.get())

            compose.runOnIdle {
                config.set(
                    Keys.FOCUS_ON_HOME,
                    "on"
                ); vm.onResume(); vm.onWindowFocused()
            }
            compose.waitUntil(5_000) { asked.get() == 1 }
            // Once per return: focus coming back otherwise (the shade closing) leaves the keyboard be.
            compose.runOnIdle { vm.onWindowFocused() }
            Thread.sleep(300)
            assertEquals(1, asked.get())
            compose.waitUntil(5_000) {
                runCatching {
                    compose.onNodeWithTag("prompt").assertIsFocused()
                }.isSuccess
            }
        } finally {
            job.cancel()
        }
    }

    /** `clear` (and Ctrl+L) offers Undo, which brings the lines back. */
    @Test
    fun aClearedScreenComesBackWithUndo() {
        val logs = LogRepository.get(app)
        val mark = "before the clear ${System.nanoTime()}"
        val id = logs.add(com.mtwabpin.kolahal.data.LogKind.OUTPUT, mark)
        val vm = show(360.dp, 700.dp)
        try {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(mark).fetchSemanticsNodes().isNotEmpty()
            }
            compose.runOnIdle { vm.clearScreen() }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Screen cleared").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(mark).fetchSemanticsNodes().isEmpty()
            }
            // The empty log's clock.
            compose.onNodeWithTag(EMPTY_CLOCK_TAG).assertExists()
            compose.onNodeWithText("Undo").performClick()
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText(mark).fetchSemanticsNodes().isNotEmpty()
            }
            // The notice fades out over the log.
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Screen cleared").fetchSemanticsNodes().isEmpty()
            }
        } finally {
            // Failed before the tap: the log stays cleared for every later test unless it's undone.
            compose.runOnIdle { vm.undo() }
            logs.delete(id)
        }
    }

    /**
     * A line copied by a swipe says "Copied" where Undo shows, with no Undo, for a moment. The row
     * is a polite live region, so TalkBack reads it.
     */
    @Test
    fun aSwipeCopySaysCopied() {
        val logs = LogRepository.get(app)
        val mark = "copy me ${System.nanoTime()}"
        val id = logs.add(LogKind.OUTPUT, mark)
        show(360.dp, 700.dp)
        try {
            compose.waitUntil(5_000) {
                compose.onAllNodesWithTag("line-$id").fetchSemanticsNodes().isNotEmpty()
            }
            // The widgets pages are left of the log by default: a swipe right copies.
            compose.onNodeWithTag("line-$id")
                .performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
            compose.waitUntil(5_000) {
                compose.onAllNodesWithText("Copied").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Undo").assertDoesNotExist()
            assertEquals(
                androidx.compose.ui.semantics.LiveRegionMode.Polite,
                compose.onNodeWithTag("undo-row")
                    .fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.LiveRegion],
            )
            compose.waitUntil(COPIED_MS + 3_000) {
                compose.onAllNodesWithText("Copied").fetchSemanticsNodes().isEmpty()
            }
        } finally {
            logs.delete(id)
        }
    }

    /**
     * The notice floats over the bottom of the log: no line moves when "Copied" or "Line deleted" comes and when
     * it goes, and the notice overlaps the log's box instead of taking room under it.
     */
    @Test
    fun theUndoOfferFloatsOverTheLog() {
        val logs = LogRepository.get(app)
        val token = "overlay ${System.nanoTime()}"
        val ids = (0 until 3).map { logs.add(LogKind.OUTPUT, "$token $it") }
        val vm = show(360.dp, 700.dp)
        try {
            assertNoticeFloats(compose, vm, ids)
        } finally {
            compose.runOnIdle { vm.undo() }
            ids.forEach { logs.delete(it) }
        }
    }

    /**
     * While the notice shows, the log scrolls on past its newest line, so the line under the notice comes up above
     * it; when the notice goes, the log is back at its bottom.
     */
    @Test
    fun theLineUnderTheNoticeScrollsUpAboveIt() {
        val logs = LogRepository.get(app)
        val token = "room ${System.nanoTime()}"
        val ids = (0 until 3).map { logs.add(LogKind.OUTPUT, "$token $it") }
        val vm = show(360.dp, 700.dp)
        try {
            assertRoomUnderNotice(compose, vm, ids)
        } finally {
            compose.runOnIdle { vm.undo() }
            ids.forEach { logs.delete(it) }
        }
    }

    /** Three lines of this test's on a log with the rest hidden, so "▴ N earlier lines" counts from [hidden]. */
    private class FreshLines(val ids: List<Long>, val hidden: Int)

    private fun freshLines(token: String): FreshLines {
        val logs = LogRepository.get(app)
        logs.hideScreen(logs.maxId())
        val hidden = logs.hiddenCount()
        return FreshLines((0 until 3).map { logs.add(LogKind.OUTPUT, "$token $it") }, hidden)
    }

    private fun shows(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** "▴ N earlier lines", tapped, brings the hidden lines back. */
    private fun showEarlier(n: Int, id: Long) {
        val row = "▴ $n earlier ${if (n == 1) "line" else "lines"} · tap to show"
        compose.waitUntil(5_000) { compose.onAllNodesWithText(row).fetchSemanticsNodes().isNotEmpty() }
        assertFalse(shows("line-$id"))
        compose.onNodeWithText(row).performClick()
        compose.waitUntil(5_000) { shows("line-$id") }
    }

    /** Fresh from here, in a line's menu: the lines above it are hidden, and "▴ N earlier lines" brings them back. */
    @Test
    fun freshFromHereHidesTheLinesAbove() {
        val lines = freshLines("fresh from here ${System.nanoTime()}")
        show(360.dp, 700.dp)
        compose.waitUntil(5_000) { shows("line-${lines.ids[2]}") }
        compose.onNodeWithTag("line-${lines.ids[1]}").performTouchInput { longClick() }
        // The sheet shows "Fresh" under its icon and says the full words.
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasContentDescription("Fresh from here")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.sheetAction("Fresh from here").performClick()
        showEarlier(lines.hidden + 1, lines.ids[0])
        assertTrue(shows("line-${lines.ids[1]}"))
    }

    /**
     * Set to star and fresh, the swipes do that on home: a star says "Starred" (a starred line looks the same),
     * a fresh hides the lines above. A side set to none leaves the line where it is.
     */
    @Test
    fun swipesSetToStarAndFreshDoThat() {
        config.set(Keys.LOG_SWIPE_RIGHT, "star")
        config.set(Keys.LOG_SWIPE_LEFT, "fresh")
        val logs = LogRepository.get(app)
        val lines = freshLines("star and fresh ${System.nanoTime()}")
        show(360.dp, 700.dp)
        compose.waitUntil(5_000) { shows("line-${lines.ids[2]}") }
        compose.onNodeWithTag("line-${lines.ids[2]}")
            .performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Starred").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(5_000) { logs.recent(10).any { it.id == lines.ids[2] && it.starred } }
        compose.onNodeWithTag("line-${lines.ids[2]}")
            .performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        showEarlier(lines.hidden + 2, lines.ids[0])
        // None: the line takes no drag that way, and nothing happens to it.
        compose.runOnIdle { config.set(Keys.LOG_SWIPE_LEFT, "none") }
        compose.onNodeWithTag("line-${lines.ids[1]}")
            .performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        compose.waitForIdle()
        assertTrue(shows("line-${lines.ids[0]}") && shows("line-${lines.ids[1]}"))
        compose.onNodeWithText("Undo").assertDoesNotExist()
        compose.onAllNodesWithText("earlier lines", substring = true).assertCountEquals(0)
    }

    /** gesture.swipe-up is none by default, which turns swiping up off; an action turns it on. */
    @Test
    fun swipeUpRunsOnlyWhenGivenAnAction() {
        val logs = LogRepository.get(app)
        val mark = "swiped up ${System.nanoTime()}"
        show(360.dp, 700.dp)
        fun swipe() = compose.onNodeWithTag("prompt-quick").performTouchInput {
            swipeUp(startY = height - 1f, endY = height - 1f - 120.dp.toPx(), durationMillis = 200)
        }

        fun ran() = logs.recent(50).any { it.text == mark }

        // Nothing at all runs, not only the action set later.
        val before = logs.maxId()
        swipe()
        compose.waitForIdle()
        Thread.sleep(500)
        assertFalse(
            "swiping up ran something while it was none",
            logs.recent(20)
                .any { it.id > before && (it.kind == com.mtwabpin.kolahal.data.LogKind.COMMAND || it.kind == com.mtwabpin.kolahal.data.LogKind.ERROR) },
        )

        compose.runOnIdle { config.set(Keys.GESTURE_SWIPE_UP, "echo $mark") }
        swipe()
        compose.waitUntil(5_000) { ran() }
    }

    /**
     * gesture.swipe-down runs on the prompt line too, as on the header: a swipe down runs it, a swipe
     * up does not, the typed text stays, and none turns it off.
     */
    @Test
    fun swipeDownOnThePromptRunsTheSwipeDownGesture() {
        val logs = LogRepository.get(app)
        val mark = "swiped down ${System.nanoTime()}"
        // A command, not the shade: the test can't see the shade, and must not leave it open.
        config.set(Keys.GESTURE_SWIPE_DOWN, "echo $mark")
        val vm = show(360.dp, 700.dp)
        fun count() = logs.recent(50).count { it.text == mark }
        fun swipe(down: Boolean) = compose.onNodeWithTag("prompt-quick").performTouchInput {
            if (down) swipeDown(startY = 1f, endY = 1f + 120.dp.toPx(), durationMillis = 200)
            else swipeUp(startY = height - 1f, endY = height - 1f - 120.dp.toPx(), durationMillis = 200)
        }

        // A swipe up is gesture.swipe-up's (none here), not this one's.
        swipe(down = false)
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(0, count())

        // With text typed, the swipe runs it, and the text stays.
        type(vm, "ab")
        swipe(down = true)
        compose.waitUntil(5_000) { count() == 1 }
        compose.runOnIdle { assertEquals("ab", vm.input.text) }

        // None: the line has no detector for it, and nothing runs.
        compose.runOnIdle { config.set(Keys.GESTURE_SWIPE_DOWN, "none") }
        compose.waitForIdle()
        swipe(down = true)
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count())
    }

    /**
     * gesture.swipe-down runs on the log too, while it can't scroll: on an empty log (after `fresh` here) a swipe
     * down runs it, set to none it runs nothing, and on a log long enough to scroll the swipe scrolls instead.
     */
    @Test
    fun swipeDownOnALogThatCantScrollRunsTheSwipeDownGesture() {
        val logs = LogRepository.get(app)
        val mark = "log swiped down ${System.nanoTime()}"
        // A command, not the shade: the test can't see the shade, and must not leave it open.
        config.set(Keys.GESTURE_SWIPE_DOWN, "echo $mark")
        // An empty log, as after fresh. The rule puts the hidden lines back after.
        logs.hideScreen()
        val vm = show(360.dp, 700.dp)
        compose.waitUntil(5_000) { vm.rowsLoaded.value && vm.rows.value.isEmpty() }
        compose.waitForIdle()
        // Wider than the 80 lines added below, so the first mark stays in view.
        fun count() = logs.recent(200).count { it.text == mark }
        fun swipe() = compose.onNodeWithTag("log").performTouchInput {
            swipeDown(startY = top + 8.dp.toPx(), endY = top + 128.dp.toPx(), durationMillis = 200)
        }

        swipe()
        compose.waitUntil(5_000) { count() == 1 }

        // None: nothing runs.
        compose.runOnIdle { config.set(Keys.GESTURE_SWIPE_DOWN, "none") }
        compose.waitForIdle()
        swipe()
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count())

        // A log that scrolls keeps the swipe.
        compose.runOnIdle { config.set(Keys.GESTURE_SWIPE_DOWN, "echo $mark") }
        val token = "long log ${System.nanoTime()}"
        repeat(80) { logs.add(LogKind.OUTPUT, "$token $it") }
        compose.waitUntil(5_000) { vm.rows.value.size >= 80 }
        compose.waitForIdle()
        swipe()
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count())
    }

    /**
     * gesture.prompt-double-tap is none by default, so a double tap on the prompt runs nothing. Set to
     * an action, two taps on the empty prompt run it once, and the first still focuses the prompt. One
     * tap doesn't run it, nor two with text typed: those are the field's, as before.
     */
    @Test
    fun aDoubleTapOnTheEmptyPromptRunsItsAction() {
        val logs = LogRepository.get(app)
        val mark = "prompt double-tapped ${System.nanoTime()}"
        val vm = show(360.dp, 700.dp)
        fun count() = logs.recent(50).count { it.text == mark }
        fun prompt() = compose.onNodeWithTag("prompt")
        fun settle() {
            compose.waitForIdle()
            Thread.sleep(500)
        }

        // None: nothing at all runs.
        val before = logs.maxId()
        prompt().performTouchInput { doubleClick() }
        settle()
        assertFalse(
            "a double tap on the prompt ran something while it was none",
            logs.recent(20).any { it.id > before && (it.kind == LogKind.COMMAND || it.kind == LogKind.ERROR) },
        )

        // An action: from a prompt without the focus, the first tap focuses it and the second runs it.
        compose.runOnIdle { config.set(Keys.GESTURE_PROMPT_DOUBLE_TAP, "echo $mark") }
        compose.waitForIdle()
        compose.runOnIdle { focusManager?.clearFocus() }
        prompt().assertIsNotFocused()
        prompt().performTouchInput { doubleClick() }
        compose.waitUntil(5_000) { count() == 1 }
        prompt().assertIsFocused()

        // One tap runs nothing.
        settle()
        prompt().performTouchInput { click() }
        settle()
        assertEquals(1, count())

        // The whole height of the line is the prompt: two taps just over the text, still on the line, run it too.
        settle()
        prompt().performTouchInput { doubleClick(Offset(centerX, -4.dp.toPx())) }
        compose.waitUntil(5_000) { count() == 2 }
        settle()

        // With text typed, a double tap is the field's alone: the action doesn't run, and the text stays.
        type(vm, "ab")
        prompt().performTouchInput { doubleClick() }
        settle()
        assertEquals(2, count())
        compose.runOnIdle { assertEquals("ab", vm.input.text) }
    }

    /**
     * gesture.prompt-long-press is none by default, and a long press on the prompt runs nothing: it opens the field's Paste
     * bar there. Set to an action, one on the empty prompt runs it once, while the finger is still down, and nothing else
     * comes of the touch: no Paste bar, no focus, no keyboard. A tap or a finger that moves doesn't run it, nor does a long
     * press on typed text, which selects a word as before.
     */
    private fun aLongPressOnTheEmptyPromptRunsItsAction(style: String) {
        val logs = LogRepository.get(app)
        val mark = "prompt long-pressed ${System.nanoTime()}"
        fun count() = logs.recent(50).count { it.text == mark }
        config.set(Keys.HOME_STYLE, style)
        val vm = vms.terminal(app)
        val keyboard = Keyboard()
        val toolbar = Toolbar()
        var focuses: androidx.compose.ui.focus.FocusManager? = null
        compose.setContent {
            focuses = androidx.compose.ui.platform.LocalFocusManager.current
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalSoftwareKeyboardController provides keyboard,
                androidx.compose.ui.platform.LocalTextToolbar provides toolbar,
            ) {
                KolahalTheme {
                    Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { TerminalScreen(vm) }
                }
            }
        }
        fun prompt() = compose.onNodeWithTag("prompt")
        fun settle() {
            compose.waitForIdle()
            Thread.sleep(300)
        }

        // None: nothing runs.
        val before = logs.maxId()
        prompt().performTouchInput { longClick() }
        settle()
        assertFalse(logs.recent(20).any { it.id > before && (it.kind == LogKind.COMMAND || it.kind == LogKind.ERROR) })

        compose.runOnIdle {
            config.set(Keys.GESTURE_PROMPT_LONG_PRESS, "echo $mark")
            toolbar.hide()
            focuses?.clearFocus()
        }
        compose.waitForIdle()
        prompt().assertIsNotFocused()
        val shown = toolbar.shows
        val asked = keyboard.shows
        // The finger stays down: the action has run already.
        prompt().performTouchInput { down(center); advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100) }
        compose.mainClock.advanceTimeBy(1_000)
        compose.waitUntil(5_000) { count() == 1 }
        prompt().performTouchInput { up() }
        settle()
        assertEquals("letting go ran it again", 1, count())
        prompt().assertIsNotFocused()
        assertEquals("the Paste bar came up too", shown, toolbar.shows)
        assertEquals("the keyboard came up too", asked, keyboard.shows)

        // A tap is the field's, and a finger that moves away before it is a long press runs nothing.
        prompt().performTouchInput { click() }
        settle()
        prompt().assertIsFocused()
        prompt().performTouchInput {
            down(center)
            moveBy(Offset(viewConfiguration.touchSlop * 2, 0f))
        }
        compose.mainClock.advanceTimeBy(1_000)
        prompt().performTouchInput { up() }
        settle()
        assertEquals(1, count())

        // Over typed text it is the field's long press: it selects the word and runs nothing.
        type(vm, "abcdef")
        prompt().performTouchInput { longClick(Offset(10f, centerY)) }
        settle()
        assertEquals(1, count())
        compose.runOnIdle {
            assertEquals("abcdef", vm.input.text)
            assertEquals("a long press on typed text selected nothing", 6, vm.input.selection.length)
        }
    }

    @Test
    fun aLongPressOnTheEmptyPromptRunsItsActionInTheGui() = aLongPressOnTheEmptyPromptRunsItsAction("gui")

    @Test
    fun aLongPressOnTheEmptyPromptRunsItsActionOnTheGrid() = aLongPressOnTheEmptyPromptRunsItsAction("tty")

    /** Android's Copy and Paste bar, and how often it was asked for. */
    private class Toolbar : androidx.compose.ui.platform.TextToolbar {
        var shows = 0
        override var status = androidx.compose.ui.platform.TextToolbarStatus.Hidden
            private set

        override fun showMenu(
            rect: androidx.compose.ui.geometry.Rect,
            onCopyRequested: (() -> Unit)?,
            onPasteRequested: (() -> Unit)?,
            onCutRequested: (() -> Unit)?,
            onSelectAllRequested: (() -> Unit)?,
        ) {
            shows++
            status = androidx.compose.ui.platform.TextToolbarStatus.Shown
        }

        override fun hide() {
            status = androidx.compose.ui.platform.TextToolbarStatus.Hidden
        }
    }

    /** What asks for the on-screen keyboard, and what puts it away. */
    private class Keyboard : androidx.compose.ui.platform.SoftwareKeyboardController {
        var shows = 0
        var hides = 0
        override fun show() { shows++ }
        override fun hide() { hides++ }
    }

    /**
     * The keyboard is up about 0.1 s after a tap, over the place of the finger, and the second tap went to its keys. So
     * with an action set it waits until no second tap can come. After a double tap it stays down.
     */
    private fun theKeyboardWaitsForASecondTap(style: String) {
        val logs = LogRepository.get(app)
        val mark = "prompt double-tapped ${System.nanoTime()}"
        fun count() = logs.recent(50).count { it.text == mark }
        config.set(Keys.HOME_STYLE, style)
        val vm = vms.terminal(app)
        val keyboard = Keyboard()
        var window: android.view.View? = null
        compose.setContent {
            window = androidx.compose.ui.platform.LocalView.current
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalSoftwareKeyboardController provides keyboard) {
                KolahalTheme {
                    Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { TerminalScreen(vm) }
                }
            }
        }
        val prompt = compose.onNodeWithTag("prompt")
        // It has the focus, as after Back: a tap then asks for the keyboard and nothing else.
        prompt.performTouchInput { click() }
        compose.waitForIdle()
        prompt.assertIsFocused()
        fun shows(taps: androidx.compose.ui.test.TouchInjectionScope.() -> Unit, after: Long): Int {
            // The phone's own keyboard may be up for the field: with it up, nothing waits.
            compose.keyboardDown(window)
            compose.mainClock.autoAdvance = false
            try {
                val before = keyboard.shows
                // Long after the last tap: soon after it, this one would be the second of two.
                prompt.performTouchInput { advanceEventTime(1_000); taps() }
                compose.mainClock.advanceTimeBy(after)
                return compose.runOnUiThread { keyboard.shows - before }
            } finally {
                compose.mainClock.autoAdvance = true
                compose.waitForIdle()
            }
        }
        // No action: at once, as ever.
        assertEquals(1, shows({ click() }, 32))

        compose.runOnIdle { config.set(Keys.GESTURE_PROMPT_DOUBLE_TAP, "echo $mark") }
        compose.waitForIdle()
        val shown = keyboard.shows
        assertEquals("the keyboard came up while a second tap could still come", 0, shows({ click() }, 200))
        compose.mainClock.advanceTimeBy(200)
        compose.waitForIdle()
        assertEquals("the keyboard didn't come up after one tap", 1, keyboard.shows - shown)
        assertEquals(0, count())

        // A double tap runs the action and leaves the keyboard down.
        assertEquals(0, shows({ doubleClick() }, 1_000))
        compose.waitUntil(5_000) { count() == 1 }

        // With text typed there is no double tap to wait for.
        compose.runOnIdle { vm.onInputChange(androidx.compose.ui.text.input.TextFieldValue("ab")) }
        compose.waitForIdle()
        assertEquals(1, shows({ click() }, 32))
    }

    @Test
    fun theKeyboardWaitsForASecondTapInTheGui() = theKeyboardWaitsForASecondTap("gui")

    @Test
    fun theKeyboardWaitsForASecondTapOnTheGrid() = theKeyboardWaitsForASecondTap("tty")

    /**
     * A double tap counts how far the finger moved, not where it is on the line. With the keyboard
     * down, the first tap brings it up and the line slides up under a finger that stays still: here
     * the line moves 40 dp up while the second tap is held, five times the touch slop, and the
     * action still runs.
     */
    @Test
    fun aDoubleTapRunsWhileTheLineMovesUnderTheFinger() {
        val logs = LogRepository.get(app)
        val mark = "prompt double-tapped ${System.nanoTime()}"
        config.set(Keys.GESTURE_PROMPT_DOUBLE_TAP, "echo $mark")
        val vm = vms.terminal(app)
        var lift by mutableIntStateOf(0)
        compose.setContent {
            // The test's own window moves up for a keyboard that is quick to come, and the test's finger with it. Home's
            // window stays, and a real finger does too.
            androidx.activity.compose.LocalActivity.current?.window
                ?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) {
                    Box(Modifier.fillMaxSize().offset { IntOffset(0, -lift) }) {
                        TerminalScreen(vm)
                    }
                }
            }
        }
        fun count() = logs.recent(50).count { it.text == mark }
        val prompt = compose.onNodeWithTag("prompt")

        // The first tap, and the second going down 100 ms after it.
        prompt.performTouchInput {
            click()
            advanceEventTime(100)
            down(center)
        }
        // The line moves up in one frame, while the finger stays down where it was; the clock is held
        // so the press stays shorter than a long press.
        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { lift = with(compose.density) { 40.dp.roundToPx() } }
            compose.mainClock.advanceTimeByFrame()
            prompt.performTouchInput { up() }
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitUntil(5_000) { count() == 1 }
    }

    /**
     * The `$` is not the prompt: two quick taps on it open quick actions and run no
     * gesture.prompt-double-tap, while two on the prompt beside it do.
     */
    @Test
    fun aDoubleTapOnTheDollarRunsNoGesture() {
        val logs = LogRepository.get(app)
        val mark = "prompt double-tapped ${System.nanoTime()}"
        config.set(Keys.GESTURE_PROMPT_DOUBLE_TAP, "echo $mark")
        show(360.dp, 700.dp)
        fun count() = logs.recent(50).count { it.text == mark }

        // The action is set: two taps on the prompt run it.
        compose.onNodeWithTag("prompt").performTouchInput { doubleClick() }
        compose.waitUntil(5_000) { count() == 1 }
        compose.waitForIdle()
        Thread.sleep(500)

        // Two on the `$` open quick actions and run nothing more.
        compose.onNodeWithTag("prompt-quick").performTouchInput { doubleClick() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Quick actions").fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        Thread.sleep(500)
        assertEquals(1, count())
    }

    /** Pinching the log sets the font size and keeps it (the toast saying so can't be seen from here). */
    @Test
    fun pinchingTheLogSetsAndSavesTheFontSize() {
        val before = Term.fontSize
        try {
            show(360.dp, 640.dp)
            compose.onNodeWithTag("log").performTouchInput {
                pinch(
                    center - Offset(40f, 0f),
                    center - Offset(160f, 0f),
                    center + Offset(40f, 0f),
                    center + Offset(160f, 0f),
                    400
                )
            }
            compose.waitForIdle()
            assertTrue(Term.fontSize > before)
            assertEquals(Term.fontSize, config[Keys.FONT_SIZE])
        } finally {
            Term.fontSize = before
        }
    }

    /**
     * Rounded screen corners at the bottom: where they cut the prompt's line, the `$` and the key bar
     * button move in past what they hide, and their targets still start and end where they did. A line
     * above the corners keeps its place.
     */
    @Test
    fun theBottomCornersMoveThePromptsEndsIn() {
        val vm = vms.terminal(app)
        var corners by mutableStateOf<BottomCorners?>(BottomCorners.NONE)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalBottomCorners provides corners) {
                    Box(Modifier.size(360.dp, 700.dp)) {
                        TerminalScreen(vm, preview = TerminalViewModel.Peek(null, typing = false))
                    }
                }
            }
        }
        fun bounds(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        fun icon() = compose.onNodeWithContentDescription("Key bar", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val field = bounds("prompt")
        val quick = bounds("prompt-quick")
        val toggle = bounds("keybar-toggle")
        val keys = icon()
        assertTrue("the text starts at ${field.left}", field.left < 150f)
        // The `$` takes taps from the screen's edge, as the key bar button does at the other end.
        assertEquals(0f, quick.left, 1f)
        // Corners of 100 px centered 150 px in from each side, near the window's top: every row lower
        // than 101 px is past their circles, so they hide 150 px at each end of the line.
        val widthPx = with(compose.density) { 360.dp.roundToPx() }
        compose.runOnIdle { corners = BottomCorners(ScreenCorner(100, 150, 1), ScreenCorner(100, widthPx - 150, 1)) }
        compose.waitForIdle()
        assertTrue("the text starts at ${bounds("prompt").left}", bounds("prompt").left > 150f)
        assertTrue("the key bar icon ends at ${icon().right}", icon().right < widthPx - 150f)
        assertEquals(quick.left, bounds("prompt-quick").left, 1f)
        assertEquals(toggle.right, bounds("keybar-toggle").right, 1f)
        // The same corners far under the line: it keeps its place.
        compose.runOnIdle {
            corners = BottomCorners(ScreenCorner(100, 150, 100_000), ScreenCorner(100, widthPx - 150, 100_000))
        }
        compose.waitForIdle()
        assertEquals(field.left, bounds("prompt").left, 1f)
        assertEquals(keys.right, icon().right, 1f)
    }

    /**
     * While home turns to or from the widgets page, the log's page slides. The corners belong to the
     * screen, so the prompt's ends keep where they stand on the page at rest and move with it
     * ([LocalHomePage]).
     */
    @Test
    fun thePromptsEndsMoveWithTheirPage() {
        val vm = vms.terminal(app)
        val widthPx = with(compose.density) { 360.dp.roundToPx() }
        // Corners that hide 150 px at each end of every row, as in the test above.
        val corners = BottomCorners(ScreenCorner(100, 150, 1), ScreenCorner(100, widthPx - 150, 1))
        val page = HomePage()
        var shift by mutableIntStateOf(0)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalBottomCorners provides corners, LocalHomePage provides page) {
                    Box(Modifier.size(360.dp, 700.dp)) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .offset { IntOffset(shift, 0) }
                                .onPlaced { page.coordinates = it },
                        ) {
                            TerminalScreen(vm, preview = TerminalViewModel.Peek(null, typing = false))
                        }
                    }
                }
            }
        }
        fun left(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot().left
        fun icon() = compose.onNodeWithContentDescription("Key bar", useUnmergedTree = true).getUnclippedBoundsInRoot().right
        val field = left("prompt")
        val keys = icon()
        assertTrue("the text starts at $field", with(compose.density) { field.toPx() } > 150f)
        // Halfway through a turn either way: the ends move with the page, by as much as it does.
        for (s in listOf(widthPx / 2, -widthPx / 2)) {
            compose.runOnIdle { shift = s }
            compose.waitForIdle()
            val by = with(compose.density) { s.toDp() }
            assertEquals((field + by).value, left("prompt").value, 1f)
            assertEquals((keys + by).value, icon().value, 1f)
        }
    }
}
