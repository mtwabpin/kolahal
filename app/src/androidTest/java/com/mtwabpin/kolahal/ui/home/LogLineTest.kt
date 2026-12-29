// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.os.Process
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getAlignmentLinePosition
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.Profile
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.notifications.NotifIcons
import com.mtwabpin.kolahal.terminal.Gutter
import com.mtwabpin.kolahal.terminal.LineSwipe
import com.mtwabpin.kolahal.terminal.LineSwipes
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Term
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.CopyOnWriteArrayList

private val AT = LocalDate.of(2026, 3, 2).atTime(9, 41).toInstant(ZoneOffset.UTC).toEpochMilli()
private const val TIME = "09:41"
private val TIMES =
    SimpleDateFormat("HH:mm", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
private val INDENTS = LineIndents(16.sp, 16.sp, 16.sp)

/** The defaults as they trade with the log first: left copies, right deletes. */
private val TRADED = LineSwipes(LineSwipe.COPY, LineSwipe.DELETE)

/** One log line: its time, its swipes and taps, an apps line's chips, a picture, a notification's icon, its bar; and the divider above new lines. */
@RunWith(AndroidJUnit4::class)
class LogLineTest {
    @get:Rule
    val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val tapped = CopyOnWriteArrayList<LogEntry>()
    private val longPressed = CopyOnWriteArrayList<LogEntry>()
    private val copied = CopyOnWriteArrayList<LogEntry>()
    private val deleted = CopyOnWriteArrayList<LogEntry>()

    /** Every swipe that did something, with what it did. */
    private val swiped = CopyOnWriteArrayList<Pair<LogEntry, LineSwipe>>()
    private val appTaps = CopyOnWriteArrayList<AppEntry>()
    private val appLongPresses = CopyOnWriteArrayList<AppEntry>()
    private val files = ArrayList<File>()
    private var ids = 0L

    @After
    fun tearDown() = files.forEach { it.delete() }

    private fun entry(
        text: String,
        kind: LogKind = LogKind.OUTPUT,
        source: String? = null,
        ctx: Map<String, String> = emptyMap()
    ) =
        LogEntry(++ids, AT, kind, source, text, LogContext(ctx))

    private fun row(
        e: LogEntry,
        dimmed: Boolean = false,
        gutter: Gutter = Gutter.COMMAND,
        showTime: Boolean = true,
        showSource: Boolean = true
    ) =
        LogRow.Entry(e, dimmed, gutter, showSource = showSource, showTime = showTime)

    @Composable
    private fun Line(
        row: LogRow.Entry,
        timeMode: TimeMode = TimeMode.OFF,
        dim: Boolean = false,
        gutter: Boolean = true,
        apps: List<AppEntry> = emptyList(),
        itemGap: Dp = 0.dp,
        swipes: LineSwipes = LineSwipes.DEFAULT,
    ) =
        LogLine(
            row,
            timeMode,
            TIMES,
            dim,
            topGap = 0.dp,
            itemGap = itemGap,
            gutter = gutter,
            indents = INDENTS,
            highlighted = false,
            apps = { apps },
            onTap = { tapped += it },
            onLongPress = { longPressed += it },
            onAppTap = { appTaps += it },
            onAppLongPress = { appLongPresses += it },
            swipes = swipes,
            onSwipe = { e, does ->
                swiped += e to does
                if (does == LineSwipe.COPY) copied += e
                if (does == LineSwipe.DELETE) deleted += e
            },
        )

    private fun show(content: @Composable () -> Unit) =
        compose.setContent { KolahalTheme { Column(Modifier.width(360.dp)) { content() } } }

    private fun line(e: LogEntry) = compose.onNodeWithTag("line-${e.id}")

    private fun texts(e: LogEntry) =
        line(e).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }

    private fun bounds(e: LogEntry) = line(e).getUnclippedBoundsInRoot()

    /** Nothing copied or deleted for a second. */
    private fun staysPut() = holdsFor(every = 100) {
        assertTrue("copied $copied", copied.isEmpty())
        assertTrue("deleted $deleted", deleted.isEmpty())
        assertTrue("swiped $swiped", swiped.isEmpty())
    }

    /** Above the first line that came while home was left: how many came. */
    @Test
    fun theNewLinesDividerSaysHowMany() {
        show { UnreadDivider(LogRow.Unread(3)) }
        compose.onNodeWithText("── 3 new since you left ──").assertExists()
    }

    /** log.time: on every line, on commands, on a group's first line, or on none. */
    @Test
    fun theTimeShowsOnTheLinesItsModeSays() {
        val command = entry("date", LogKind.COMMAND)
        val grouped = entry("same minute")
        val first = entry("a new group")
        var mode by mutableStateOf(TimeMode.ALL)
        show {
            listOf(row(command), row(grouped, showTime = false), row(first)).forEach {
                Line(
                    it,
                    timeMode = mode
                )
            }
        }
        fun timed() = listOf(command, grouped, first).filter { TIME in texts(it) }
        assertEquals(listOf(command, grouped, first), timed())
        compose.runOnIdle { mode = TimeMode.COMMANDS }
        assertEquals(listOf(command), timed())
        compose.runOnIdle { mode = TimeMode.GROUPS }
        assertEquals(listOf(command, first), timed())
        compose.runOnIdle { mode = TimeMode.OFF }
        assertEquals(emptyList<LogEntry>(), timed())
    }

    private fun part(e: LogEntry, text: String, substring: Boolean = false) =
        compose.onNode(
            hasText(text, substring) and hasAnyAncestor(hasTestTag("line-${e.id}")),
            useUnmergedTree = true
        )

    /** Where [line] of a part of a log line is, from the top. */
    private fun SemanticsNodeInteraction.baseline(line: AlignmentLine) =
        getUnclippedBoundsInRoot().top + getAlignmentLinePosition(line)

    /** The time sits on the first line's baseline, not halfway down a line that wraps. */
    @Test
    fun theTimeSitsOnTheFirstLine() {
        val long = entry("zq " + "a line long enough to wrap ".repeat(5))
        show { Line(row(long), TimeMode.ALL) }
        val text = part(long, "zq ", substring = true)
        assertTrue(
            "one line only",
            text.baseline(LastBaseline) - text.baseline(FirstBaseline) > 30.dp
        )
        assertEquals(
            text.baseline(FirstBaseline).value,
            part(long, TIME).baseline(FirstBaseline).value,
            0.5f
        )
    }

    /** The time makes no line taller, at the usual line height or one shorter than the text; a taller line keeps its text and time halfway down. */
    @Test
    fun theTimeAddsNoHeight() {
        val timed = entry("zq timed", LogKind.COMMAND)
        val plain = entry("zq plain", LogKind.COMMAND)
        show { Line(row(timed), TimeMode.ALL); Line(row(plain), TimeMode.OFF) }
        fun height(e: LogEntry) = bounds(e).let { it.bottom - it.top }
        try {
            for (lineHeight in listOf(Keys.LOG_LINE_HEIGHT.default, 10)) {
                compose.runOnIdle { Term.lineHeight = lineHeight }
                assertEquals("at $lineHeight", height(plain).value, height(timed).value, 0.5f)
            }
            compose.runOnIdle {
                Term.lineHeight = Keys.LOG_LINE_HEIGHT.default; Term.tallerTaps = true
            }
            val line = bounds(timed)
            val text = part(timed, "zq timed", substring = true).getUnclippedBoundsInRoot()
            assertEquals(
                ((line.top + line.bottom) / 2).value,
                ((text.top + text.bottom) / 2).value,
                1f
            )
            assertEquals(
                part(timed, "zq timed", substring = true).baseline(FirstBaseline).value,
                part(timed, TIME).baseline(FirstBaseline).value,
                0.5f
            )
        } finally {
            Term.lineHeight = Keys.LOG_LINE_HEIGHT.default
            Term.tallerTaps = Keys.LOG_TALLER_TAPS.default
        }
    }

    /** Swiped right across, a line is copied, and goes back in place. */
    @Test
    fun aSwipeRightCopies() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { copied.isNotEmpty() }
        assertEquals(listOf(e), copied.toList())
        assertTrue(deleted.isEmpty())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
    }

    /** A line of thousands of rows is taller than Compose lets a part of a fixed height be: a swipe copies it all the same. */
    @Test
    fun aSwipeOnAVeryTallLineCopies() {
        val e = entry(List(8_000) { "1" }.joinToString("\n"))
        try {
            Term.foldLines = 0
            show { Column(Modifier.verticalScroll(rememberScrollState())) { Line(row(e)) } }
            line(e).performTouchInput { swipe(Offset(left + 10f, 50f), Offset(right - 10f, 50f)) }
            compose.waitUntil(30_000) { copied.isNotEmpty() }
            assertEquals(listOf(e), copied.toList())
            compose.waitUntil(30_000) { bounds(e).left == 0.dp }
        } finally {
            Term.foldLines = Keys.LOG_FOLD.default
        }
    }

    /** Swiped left past a third, a line is deleted, and slides out of sight. */
    @Test
    fun aSwipeLeftDeletes() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        line(e).performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        compose.waitUntil(5_000) { deleted.isNotEmpty() }
        assertEquals(listOf(e), deleted.toList())
        assertTrue(copied.isEmpty())
        compose.waitUntil(5_000) { bounds(e).right <= 1.dp }
        // This log keeps the line, as one that couldn't be deleted: it slides back.
        compose.waitUntil(10_000) { bounds(e).left == 0.dp }
    }

    /**
     * With the log first and the pages right of it (the defaults traded), the swipes trade places: a swipe left, toward
     * the page, copies; a swipe right deletes, and the line slides out to the right.
     */
    @Test
    fun withThePageOnTheRightTheSwipesTradePlaces() {
        val e = entry("swipe me")
        show { Line(row(e), swipes = TRADED) }
        line(e).performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        compose.waitUntil(5_000) { copied.isNotEmpty() }
        assertEquals(listOf(e), copied.toList())
        assertTrue(deleted.isEmpty())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { deleted.isNotEmpty() }
        assertEquals(listOf(e), deleted.toList())
        assertEquals(1, copied.size)
        compose.waitUntil(5_000) { bounds(e).left >= 359.dp }
    }

    /** Swapped, the drag's label says so: Copy on a drag left, Delete on a drag right. */
    @Test
    fun aSwappedDragSaysWhatItWillDo() {
        val e = entry("drag me")
        show { Line(row(e), swipes = TRADED) }
        line(e).performTouchInput { down(center); moveBy(Offset(-width * 0.4f, 0f)) }
        compose.onNodeWithText("Copy ⧉").assertExists()
        line(e).performTouchInput { moveBy(Offset(width * 0.8f, 0f)) }
        compose.onNodeWithText("✕ Delete").assertExists()
        compose.onAllNodesWithText("Copy ⧉").assertCountEquals(0)
        line(e).performTouchInput { moveBy(Offset(-width * 0.4f, 0f)); up() }
        compose.waitUntil(5_000) {
            bounds(e).left == 0.dp && compose.onAllNodesWithText("✕ Delete").fetchSemanticsNodes()
                .isEmpty()
        }
        staysPut()
    }

    /**
     * Set to star and fresh, the two swipes say so while the line moves (Unstar on a starred line), do that,
     * and the line springs back.
     */
    @Test
    fun starAndFreshSwipesDoWhatTheySay() {
        val e = entry("a line to keep")
        val starred = entry("a starred line").copy(starred = true)
        show {
            Column {
                Line(row(e), swipes = LineSwipes(LineSwipe.FRESH, LineSwipe.STAR))
                Line(row(starred), swipes = LineSwipes(LineSwipe.FRESH, LineSwipe.STAR))
            }
        }
        line(e).performTouchInput { down(center); moveBy(Offset(width * 0.4f, 0f)) }
        compose.onNodeWithText("★ Star").assertExists()
        line(e).performTouchInput { moveBy(Offset(-width * 0.8f, 0f)) }
        compose.onNodeWithText("Fresh ▴").assertExists()
        compose.onAllNodesWithText("★ Star").assertCountEquals(0)
        line(e).performTouchInput { up() }
        compose.waitUntil(5_000) { swiped.isNotEmpty() }
        assertEquals(listOf(e to LineSwipe.FRESH), swiped.toList())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { swiped.size == 2 }
        assertEquals(e to LineSwipe.STAR, swiped.last())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
        assertTrue(copied.isEmpty() && deleted.isEmpty())
        line(starred).performTouchInput { down(center); moveBy(Offset(width * 0.4f, 0f)) }
        compose.onNodeWithText("☆ Unstar").assertExists()
        line(starred).performTouchInput { moveBy(Offset(-width * 0.4f, 0f)); up() }
    }

    /** A side set to none: the line doesn't move that way and nothing shows; the other side still works. */
    @Test
    fun aSideSetToNoneLeavesTheLineStill() {
        val e = entry("only right")
        show { Line(row(e), swipes = LineSwipes(LineSwipe.NONE, LineSwipe.COPY)) }
        line(e).performTouchInput { down(center); moveBy(Offset(-width * 0.4f, 0f)) }
        compose.waitForIdle()
        assertEquals(0.dp, bounds(e).left)
        compose.onAllNodesWithText("Delete ✕").assertCountEquals(0)
        line(e).performTouchInput { moveBy(Offset(-width * 0.3f, 0f)); up() }
        staysPut()
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { copied.isNotEmpty() }
    }

    /** With both sides none, a line takes no sideways drag: it stays where it is. */
    @Test
    fun bothSidesNoneTakeNoDrag() {
        val e = entry("still")
        show { Line(row(e), swipes = LineSwipes(LineSwipe.NONE, LineSwipe.NONE)) }
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        line(e).performTouchInput { swipeLeft(startX = right - 10f, endX = left + 10f) }
        compose.waitForIdle()
        assertEquals(0.dp, bounds(e).left)
        staysPut()
    }

    /**
     * Run on a line without a command: the line takes no drag (it goes to the pager under it), so it doesn't move,
     * shows nothing and does nothing. A command's line runs.
     */
    @Test
    fun runOnlyRunsALineWithACommand() {
        val output = entry("plain output")
        val command = entry("battery", LogKind.COMMAND)
        show {
            Column {
                Line(row(output), swipes = LineSwipes(LineSwipe.RUN, LineSwipe.RUN))
                Line(row(command), swipes = LineSwipes(LineSwipe.RUN, LineSwipe.RUN))
            }
        }
        line(output).performTouchInput { down(center); moveBy(Offset(width * 0.4f, 0f)) }
        compose.waitForIdle()
        assertEquals(0.dp, bounds(output).left)
        compose.onAllNodesWithText("▸ Run").assertCountEquals(0)
        line(output).performTouchInput { moveBy(Offset(width * 0.2f, 0f)); up() }
        staysPut()
        assertEquals(0.dp, bounds(output).left)
        line(command).performTouchInput { down(center); moveBy(Offset(width * 0.4f, 0f)) }
        compose.onNodeWithText("▸ Run").assertExists()
        line(command).performTouchInput { moveBy(Offset(width * 0.2f, 0f)); up() }
        compose.waitUntil(5_000) { swiped.isNotEmpty() }
        assertEquals(listOf(command to LineSwipe.RUN), swiped.toList())
    }

    /**
     * In a right-to-left layout the line follows the finger: dragged right, it moves right and uncovers the right
     * side's label on the left, where it moved from. Past a third it acts; a delete slides out to the right.
     */
    @Test
    fun aRightToLeftLineFollowsTheFinger() {
        val e = entry("mirrored")
        show {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Line(row(e), swipes = LineSwipes(LineSwipe.COPY, LineSwipe.DELETE))
            }
        }
        line(e).performTouchInput { down(center); moveBy(Offset(width * 0.3f, 0f)) }
        compose.waitUntil(5_000) { bounds(e).left > 0.dp }
        compose.onNodeWithText("✕ Delete").assertExists()
        line(e).performTouchInput { moveBy(Offset(width * 0.2f, 0f)); up() }
        compose.waitUntil(5_000) { deleted.isNotEmpty() }
        compose.waitUntil(5_000) { bounds(e).left >= 300.dp }
    }

    /** A screen reader offers what the two swipes do on the line, by name, and does it. */
    @Test
    fun aScreenReaderHasTheSwipes() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        val actions = line(e).fetchSemanticsNode().config[SemanticsActions.CustomActions]
        assertEquals(LineSwipes.DEFAULT.both.map { it.spoken(e) }, actions.map { it.label })
        compose.runOnIdle { actions.first().action() }
        compose.runOnIdle { assertEquals(listOf(e to LineSwipes.DEFAULT.both.first()), swiped.toList()) }
    }

    /** A dimmed line swipes as a bright one does: the press it watches gives way to the swipe. */
    @Test
    fun aDimmedLineSwipesToo() {
        val e = entry("an old line")
        show { Line(row(e, dimmed = true), dim = true) }
        line(e).performTouchInput { swipeRight(startX = left + 10f, endX = right - 10f) }
        compose.waitUntil(5_000) { copied.isNotEmpty() }
        assertEquals(listOf(e), copied.toList())
        assertTrue(tapped.isEmpty())
    }

    /** A swipe toward delete short of a third moves the line, does nothing, and the line goes back. */
    @Test
    fun aShortSwipeDoesNotDelete() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        line(e).performTouchInput { down(center); moveBy(Offset(-width / 5f, 0f)) }
        compose.waitUntil(5_000) { bounds(e).left < 0.dp }
        line(e).performTouchInput { up() }
        staysPut()
        assertTrue("tapped $tapped", tapped.isEmpty())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
    }

    /** A copy is easy to take back: the same short swipe, a fifth of the width, copies. */
    @Test
    fun aShortSwipeCopies() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        line(e).performTouchInput { down(center); moveBy(Offset(width / 5f, 0f)) }
        compose.waitUntil(5_000) { bounds(e).left > 0.dp }
        line(e).performTouchInput { up() }
        compose.waitUntil(5_000) { copied.isNotEmpty() }
        assertEquals(listOf(e), copied.toList())
        assertTrue(deleted.isEmpty())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
    }

    /** A swipe toward copy that moves the line less than the short way does nothing. */
    @Test
    fun aVeryShortSwipeDoesNothing() {
        val e = entry("swipe me")
        show { Line(row(e)) }
        line(e).performTouchInput { down(center); moveBy(Offset(viewConfiguration.touchSlop + 16.dp.toPx(), 0f)) }
        compose.waitUntil(5_000) { bounds(e).left > 0.dp }
        line(e).performTouchInput { up() }
        staysPut()
        assertTrue("tapped $tapped", tapped.isEmpty())
        compose.waitUntil(5_000) { bounds(e).left == 0.dp }
    }

    /** While a line is dragged, what letting go would do shows where it moved from; brought back, it does nothing. */
    @Test
    fun aDragSaysWhatItWillDo() {
        val e = entry("drag me")
        show { Line(row(e)) }
        line(e).performTouchInput { down(center); moveBy(Offset(width * 0.4f, 0f)) }
        compose.onNodeWithText("⧉ Copy").assertExists()
        compose.onAllNodesWithText("Delete ✕").assertCountEquals(0)
        line(e).performTouchInput { moveBy(Offset(-width * 0.8f, 0f)) }
        compose.onNodeWithText("Delete ✕").assertExists()
        compose.onAllNodesWithText("⧉ Copy").assertCountEquals(0)
        line(e).performTouchInput { moveBy(Offset(width * 0.4f, 0f)); up() }
        compose.waitUntil(5_000) {
            bounds(e).left == 0.dp && compose.onAllNodesWithText("Delete ✕").fetchSemanticsNodes()
                .isEmpty()
        }
        staysPut()
    }

    /**
     * A table in a script line's body shows under the text above it, with the text after it below,
     * in either look (log.tables). A screen reader reads it once, each cell after its column's name.
     * A wide one scrolls sideways: a swipe on it moves the table and leaves the line where it is.
     */
    @Test
    fun aTableShowsUnderItsLineAndScrolls() {
        val wide = List(6) { "a long column header $it" }
        val table = com.mtwabpin.kolahal.data.StyledText.table(
            listOf(
                listOf("Coin", "Price") + wide,
                listOf("BTC", "64,210")
            ), header = true, align = "lr"
        )
        val e = entry(
            "Prices",
            LogKind.SCRIPT,
            source = "crypto",
            ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to "above\n$table\nbelow")
        )
        compose.runOnIdle { Term.boxedTables = true }
        show { Line(row(e)) }
        for (boxed in listOf(true, false)) {
            compose.runOnIdle { Term.boxedTables = boxed }
            compose.onNodeWithTag("log-table", useUnmergedTree = true)
                .assert(hasContentDescription("Coin BTC, Price 64,210", substring = true))
            // What a screen reader gets (the merged tree): the cells only in the table's description.
            compose.onAllNodes(hasText("64,210", substring = true)).assertCountEquals(0)
            compose.onNode(hasText("below"), useUnmergedTree = true).assertExists()
            assertTrue(texts(e).joinToString().contains("above"))
        }
        compose.onNodeWithTag("log-table", useUnmergedTree = true).performTouchInput { swipeLeft() }
        staysPut()
        compose.runOnIdle { Term.boxedTables = true }
    }

    /** In a right-to-left layout a wide table still starts at its first column, and a chart's labels stay under their columns. */
    @Test
    fun tablesAndChartsReadLeftToRightInARightToLeftLayout() {
        val cells = List(8) { com.mtwabpin.kolahal.data.StyledText.Cell(listOf(com.mtwabpin.kolahal.data.StyledText.Span("column number $it", emptySet())), right = false) }
        val labels = listOf("first", "last").map { listOf(com.mtwabpin.kolahal.data.StyledText.Span(it, emptySet())) }
        val style = androidx.compose.ui.text.TextStyle(fontSize = 14.sp)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Column(Modifier.width(360.dp)) {
                        LogTable(listOf(com.mtwabpin.kolahal.data.StyledText.Row(false, cells)), style)
                        ColumnChart(com.mtwabpin.kolahal.data.StyledText.Columns(List(12) { 0.5f }, labels, emptyList(), true), style)
                    }
                }
            }
        }
        compose.onNodeWithText("column number 0", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("column number 7", useUnmergedTree = true).assertIsNotDisplayed()
        val first = compose.onNodeWithText("first", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        val last = compose.onNodeWithText("last", useUnmergedTree = true).getUnclippedBoundsInRoot().left
        assertTrue("first at $first, last at $last", first < last)
    }

    /** Rows without cells have nothing to show, and don't stop the log from drawing: neither the table alone, nor a line that holds a bare row mark. */
    @Test
    fun aTableWithoutCellsDraws() {
        val mark = String(Character.toChars(com.mtwabpin.kolahal.data.StyledText.BASE + 0x12))
        val e = entry(
            "Title",
            LogKind.SCRIPT,
            source = "x",
            ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to "${mark}hello")
        )
        show {
            LogTable(listOf(com.mtwabpin.kolahal.data.StyledText.Row(false, emptyList())), androidx.compose.ui.text.TextStyle(fontSize = 14.sp))
            Line(row(e))
        }
        compose.onNodeWithTag("log-table", useUnmergedTree = true).assertExists()
        compose.onNode(hasText("hello"), useUnmergedTree = true).assertExists()
    }

    /** A tap and a long-press reach the line, and a dimmed line's too, which watches its own presses. */
    @Test
    fun aTapAndALongPressReachTheLine() {
        val bright = entry("a bright line")
        val dimmed = entry("a dimmed line")
        show {
            Line(row(bright))
            Line(row(dimmed, dimmed = true), dim = true)
        }
        for (e in listOf(bright, dimmed)) {
            line(e).performClick()
            line(e).performTouchInput { longClick() }
        }
        compose.runOnIdle {
            assertEquals(listOf(bright, dimmed), tapped.toList())
            assertEquals(listOf(bright, dimmed), longPressed.toList())
        }
    }

    private fun app(
        label: String,
        kind: ProfileKind = ProfileKind.PERSONAL,
        quiet: Boolean = false
    ) =
        AppEntry(
            label,
            ComponentName("com.example.$label", "$label.Main"),
            Profile(Process.myUserHandle(), kind.ordinal.toLong(), kind, quiet)
        )

    private fun chip(label: String) = compose.onNode(hasText(label))

    /**
     * An apps line is a chip per app. With icons (`suggestions.icons`), the icon's badge marks
     * another profile's app and a screen reader hears its profile; without them, a letter marks it
     * and a paused one's. A tap opens one, a long-press asks for its actions.
     */
    @Test
    fun anAppsLineIsAChipPerApp() {
        val clock = app("Clock")
        // Settings is installed, so this icon loads; the others aren't, so theirs don't.
        val maps = app("Maps", ProfileKind.WORK).copy(component = ComponentName("com.android.settings", "com.android.settings.Settings"))
        val mail = app("Mail", ProfileKind.WORK, quiet = true)
        val e = entry("apps", ctx = mapOf(LogContext.APPS to "[]"))
        val icons = Term.appIcons
        try {
            compose.runOnIdle { Term.appIcons = true }
            show { Line(row(e), apps = listOf(clock, maps, mail)) }
            fun shown(label: String) =
                chip(label).fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
            // An icon that doesn't load has no badge, so the tag marks the profile, as in the app selector.
            compose.waitUntil(5_000) { shown("Mail") == listOf("W⏸", "Mail") }
            assertEquals(listOf("Clock"), shown("Clock"))
            assertEquals(listOf("Maps"), shown("Maps"))
            chip("Maps").assert(hasContentDescription("Maps, work"))
            chip("Mail").assert(hasContentDescription("Mail, work, paused"))

            compose.runOnIdle { Term.appIcons = false }
            compose.waitForIdle()
            assertEquals(listOf("Clock"), shown("Clock"))
            assertEquals(listOf("W", "Maps"), shown("Maps"))
            assertEquals(listOf("W⏸", "Mail"), shown("Mail"))

            chip("Clock").performClick()
            chip("Maps").performTouchInput { longClick() }
            compose.runOnIdle {
                assertEquals(listOf(clock), appTaps.toList())
                assertEquals(listOf(maps), appLongPresses.toList())
                assertTrue(tapped.isEmpty() && longPressed.isEmpty())
            }
        } finally {
            Term.appIcons = icons
        }
    }

    /**
     * A capped apps line shows its first apps and "+N more"; a tap on it opens the line in place,
     * with every app in its order and "▴ Show less", which folds it again.
     */
    @Test
    fun aCappedAppsLineOpensInPlace() {
        val list = listOf(app("Clock"), app("Mail"), app("Maps"), app("Notes"))
        val refs = list.joinToString(",", "[", "]") {
            "{\"pkg\":\"${it.pkg}\",\"cls\":\"${it.component.className}\",\"user\":${it.profile.serial}}"
        }
        val e = entry(
            "Clock, Mail, Maps, Notes",
            ctx = mapOf(LogContext.APPS to refs, LogContext.APPS_FIRST to "0,2"),
        )
        show { Line(row(e), apps = list) }
        val more = compose.onNodeWithTag("apps-more")
        chip("Clock").assertExists()
        chip("Maps").assertExists()
        chip("Mail").assertDoesNotExist()
        chip("Notes").assertDoesNotExist()
        more.assert(hasText("+2 more"))

        more.performClick()
        for (label in listOf("Clock", "Mail", "Maps", "Notes")) chip(label).assertExists()
        more.assert(hasText("▴ Show less"))

        more.performClick()
        chip("Mail").assertDoesNotExist()
        more.assert(hasText("+2 more"))
        // A chip still opens its app, and the line's own tap is not used.
        chip("Maps").performClick()
        compose.runOnIdle {
            assertEquals(listOf(list[2]), appTaps.toList())
            assertTrue(tapped.isEmpty())
        }
    }

    /** An apps line whose apps are all gone says so. */
    @Test
    fun anAppsLineWithItsAppsGoneSaysSo() {
        show { Line(row(entry("apps", ctx = mapOf(LogContext.APPS to "[]")))) }
        compose.onNodeWithText("(apps no longer installed)").assertExists()
    }

    /** An apps line of a locked private space's apps says it is locked, not that they are gone. */
    @Test
    fun anAppsLineOfALockedSpaceSaysSo() {
        val repo = com.mtwabpin.kolahal.apps.AppRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)
        val space = Profile(Process.myUserHandle(), 4243, ProfileKind.PRIVATE, quiet = true)
        try {
            repo.standInForTests(emptyList(), listOf(space))
            val refs = "[{\"pkg\":\"com.example.maps\",\"cls\":\"Maps.Main\",\"user\":4243}]"
            show { Line(row(entry("apps", ctx = mapOf(LogContext.APPS to refs)))) }
            compose.onNodeWithText(com.mtwabpin.kolahal.apps.PrivateSpace.GRID_LOCKED).assertExists()
        } finally {
            repo.standInForTests(null)
        }
    }

    /** Where [LogImages] keeps [url]'s download: put there, nothing is fetched. */
    private fun download(url: String): File = downloadedPicture(url).also { files += it }

    /** A picture shows under its line's text, with the time beside the text, not by the picture; a picture with no text has no empty line above it. */
    @Test
    fun aPictureShowsUnderItsText() {
        val url = "https://example.com/log-line-${System.nanoTime()}.png"
        download(url).outputStream().use {
            Bitmap.createBitmap(2000, 500, Bitmap.Config.ARGB_8888)
                .compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        val captioned = entry("zq caption", ctx = mapOf(LogContext.IMAGE to url))
        val bare = entry("", ctx = mapOf(LogContext.IMAGE to url))
        show {
            Line(row(captioned), TimeMode.ALL)
            Line(row(bare), TimeMode.ALL)
        }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Loading image…").fetchSemanticsNodes().isEmpty()
        }
        compose.onAllNodesWithText("Image unavailable").assertCountEquals(0)

        val caption =
            compose.onNodeWithText("zq caption", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val time = compose.onNode(
            hasText(TIME) and hasAnyAncestor(hasTestTag("line-${captioned.id}")),
            useUnmergedTree = true
        ).getUnclippedBoundsInRoot()
        assertTrue(
            "time at ${time.top}, text ${caption.top} to ${caption.bottom}",
            time.top < caption.bottom
        )
        val taller =
            bounds(captioned).let { it.bottom - it.top } - bounds(bare).let { it.bottom - it.top }
        assertEquals((caption.bottom - caption.top).value, taller.value, 1f)
    }

    /** A notification's first line ends in its app's saved icon instead of its name; with no icon saved, the name; after the first, neither. */
    @Test
    fun aNotificationLineEndsInItsAppsIcon() {
        val key = "ll-icon-${System.nanoTime()}"
        NotifIcons.save(context, key, Icon.createWithResource(context, R.drawable.ic_stat_terminal))
        files += File(File(context.filesDir, "notif-icons"), "$key.png")
        val iconed = entry("zq alarm", LogKind.SCRIPT, "Clock", mapOf(LogContext.ICON to key))
        val named = entry(
            "zq alarm two",
            LogKind.SCRIPT,
            "Clock",
            mapOf(LogContext.ICON to "ll-none-${System.nanoTime()}")
        )
        val later = entry("zq alarm three", LogKind.SCRIPT, "Clock", mapOf(LogContext.ICON to key))
        show {
            Line(row(iconed))
            Line(row(named))
            Line(row(later, showSource = false))
        }
        assertEquals(listOf("zq alarm Clock"), texts(iconed))
        assertEquals(listOf("zq alarm two · Clock"), texts(named))
        assertEquals(listOf("zq alarm three"), texts(later))
    }

    /** The bar at a line's left is its kind's color, command, script or error; with log.gutter off there is none. */
    @Test
    fun theBarIsTheColorOfItsKind() {
        val lines = Gutter.entries.map { it to entry("bar ${it.name.lowercase()}") }
        var gutter by mutableStateOf(true)
        compose.setContent {
            KolahalTheme {
                Column(
                    Modifier
                        .width(360.dp)
                        .background(Color.Black)
                ) { lines.forEach { (g, e) -> Line(row(e, gutter = g), gutter = gutter) } }
            }
        }
        // The top edge, clear of the letters.
        fun edge(e: LogEntry) = line(e).captureToImage().toPixelMap()[0, 1]
        val bars = lines.map { edge(it.second) }
        assertEquals(bars.toString(), 3, bars.toSet().size)
        assertTrue(bars.toString(), Color.Black !in bars)
        compose.runOnIdle { gutter = false }
        assertEquals(listOf(Color.Black, Color.Black, Color.Black), lines.map { edge(it.second) })
    }

    /** A command's line can be its big numbers alone: they draw as big numbers, with no line of text (or markers) above them. */
    @Test
    fun aCommandsBigNumbersShowWithoutText() {
        val big = entry(com.mtwabpin.kolahal.data.StyledText.stats(listOf("42" to "unlocks today")))
        val words =
            entry("Screen time\n" + com.mtwabpin.kolahal.data.StyledText.stats(listOf("3h 12m" to "today")))
        show { Line(row(big)); Line(row(words)) }
        val stats = compose.onAllNodes(
            androidx.compose.ui.test.hasTestTag("log-stats"),
            useUnmergedTree = true
        ).fetchSemanticsNodes()
        assertEquals(2, stats.size)
        assertEquals(
            listOf("42 Unlocks today"),
            stats[0].config[SemanticsProperties.ContentDescription]
        )
        // The words before the block are text; nothing of the block shows as text.
        assertTrue(
            compose.onAllNodes(hasText("42", substring = true)).fetchSemanticsNodes().isEmpty()
        )
        compose.onNode(hasText("Screen time")).assertExists()
    }

    /** An item of a list gets its gap inside the line: the line is that much taller, and its bar runs through the gap. */
    @Test
    fun anItemGapAddsSpaceThatTheBarRunsThrough() {
        val plain = entry("first item")
        val item = entry("second item", ctx = mapOf(LogContext.GAP to "1"))
        compose.setContent {
            KolahalTheme {
                Column(
                    Modifier
                        .width(360.dp)
                        .background(Color.Black)
                ) { Line(row(plain)); Line(row(item), itemGap = 12.dp) }
            }
        }
        fun height(e: LogEntry) = bounds(e).let { it.bottom - it.top }
        val extra = height(item) - height(plain)
        assertEquals(12f, extra.value, 0.5f)
        // The bar at the very top of the gap, where no text is.
        val top = line(item).captureToImage().toPixelMap()[0, 1]
        assertTrue(top.toString(), top != Color.Black)
    }

    /**
     * A very long line, folded, lays out only its start: all of 64 K characters would take one long
     * frame, for the few lines that show. The number of lines it hides is then an estimate. Opened, it is all there.
     */
    @Test
    fun aVeryLongFoldedLineLaysOutOnlyItsStart() {
        val text = (1..6000).joinToString(" ") { "word$it" } + " the-end"
        val long = entry(text)
        compose.runOnIdle { Term.foldLines = 8 }
        try {
            show { Line(row(long)) }
            fun theEnd() = compose.onAllNodes(
                hasText(
                    "the-end",
                    substring = true
                ) and hasAnyAncestor(hasTestTag("line-${long.id}")), useUnmergedTree = true
            )
            theEnd().assertCountEquals(0)
            val link = compose.onNode(
                hasTestTag("fold-link") and hasAnyAncestor(hasTestTag("line-${long.id}")),
                useUnmergedTree = true
            )
            val said =
                link.fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsProperties.Text].joinToString { it.text }
            val more = Regex("▾ (\\d+) more lines").find(said)?.groupValues?.get(1)?.toInt()
            assertTrue(said, more != null && more > 500)
            link.performClick()
            compose.waitForIdle()
            theEnd().assertCountEquals(1)
        } finally {
            compose.runOnIdle { Term.foldLines = Keys.LOG_FOLD.default }
        }
    }

    /**
     * A body taller than log.fold lines folds under "▾ N more lines"; a tap shows it all, and
     * "▴ Show less" folds it again. A line just over the limit doesn't fold, nor does a search result.
     */
    @Test
    fun aLongLineFolds() {
        val body = (1..30).joinToString("\n") { "line $it" }
        val long = entry(
            "Long",
            LogKind.SCRIPT,
            ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to body)
        )
        val near = entry(
            "Near",
            LogKind.SCRIPT,
            ctx = mapOf(
                LogContext.TITLE to "1",
                LogContext.BODY to (1..9).joinToString("\n") { "near $it" })
        )
        val found = entry(
            "Found",
            LogKind.SCRIPT,
            ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to body)
        )
        compose.runOnIdle { Term.foldLines = 8 }
        show {
            Line(row(long))
            Line(row(near))
            LogLine(
                row(found),
                TimeMode.OFF,
                TIMES,
                false,
                topGap = 0.dp,
                indents = INDENTS,
                highlighted = false,
                apps = { emptyList() },
                onTap = {},
                onLongPress = {},
                onAppTap = {},
                onAppLongPress = {},
                marks = listOf("line 30"),
            )
        }
        fun height(e: LogEntry) = bounds(e).let { it.bottom - it.top }
        val folded = height(long)
        // Title and 7 lines, then the link: well short of 31 lines.
        assertTrue("folded to $folded", folded < 260.dp)
        compose.onNode(
            hasText("▾ 23 more lines") and hasAnyAncestor(hasTestTag("line-${long.id}")),
            useUnmergedTree = true
        ).assertExists().performClick()
        compose.waitForIdle()
        assertTrue("opened to ${height(long)}", height(long) > folded + 300.dp)
        compose.onNode(
            hasText("▴ Show less") and hasAnyAncestor(hasTestTag("line-${long.id}")),
            useUnmergedTree = true
        ).performClick()
        compose.waitForIdle()
        assertEquals(folded.value, height(long).value, 1f)
        // 10 lines in all: two over the limit, so it shows whole.
        compose.onAllNodes(
            hasTestTag("fold-link") and hasAnyAncestor(hasTestTag("line-${near.id}")),
            useUnmergedTree = true
        ).assertCountEquals(0)
        compose.onAllNodes(
            hasTestTag("fold-link") and hasAnyAncestor(hasTestTag("line-${found.id}")),
            useUnmergedTree = true
        ).assertCountEquals(0)
        // log.fold 0: nothing folds.
        compose.runOnIdle { Term.foldLines = 0 }
        compose.onAllNodes(hasTestTag("fold-link"), useUnmergedTree = true).assertCountEquals(0)
        compose.runOnIdle { Term.foldLines = Keys.LOG_FOLD.default }
    }

    /** With Android's animations on, a folded line grows to its whole height when opened, and shrinks back when folded. */
    @Test
    fun aLongLineGrowsAsItOpensAndShrinksAsItFolds() = withAnimations {
        val long = entry(
            "Long",
            LogKind.SCRIPT,
            ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to (1..30).joinToString("\n") { "line $it" })
        )
        compose.runOnIdle { Term.foldLines = 8 }
        try {
            show { Line(row(long)) }
            fun height(e: LogEntry) = bounds(e).let { it.bottom - it.top }
            fun toggle(label: String) = compose.onNode(
                hasText(label) and hasAnyAncestor(hasTestTag("line-${long.id}")),
                useUnmergedTree = true
            ).performClick()
            compose.waitForIdle()
            val folded = height(long)
            compose.mainClock.autoAdvance = false
            toggle("▾ 23 more lines")
            repeat(4) { compose.mainClock.advanceTimeByFrame() }
            val opening = height(long)
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            val open = height(long)
            assertTrue("on its way open: $folded < $opening < $open", opening > folded + 1.dp && opening < open - 1.dp)
            compose.mainClock.autoAdvance = false
            toggle("▴ Show less")
            repeat(4) { compose.mainClock.advanceTimeByFrame() }
            val folding = height(long)
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertTrue("on its way folded: $folded < $folding < $open", folding > folded + 1.dp && folding < open - 1.dp)
            assertEquals(folded.value, height(long).value, 1f)
        } finally {
            compose.mainClock.autoAdvance = true
            compose.runOnIdle { Term.foldLines = Keys.LOG_FOLD.default }
        }
    }

    /** Bars in a body line up in columns; a screen reader hears each row's texts, or a lone bar as a percentage. */
    @Test
    fun barsShowUnderTheirLine() {
        val st = com.mtwabpin.kolahal.data.StyledText
        val ranges = st.ranges(
            listOf(
                com.mtwabpin.kolahal.data.StyledText.RangeRow("Sat", 23.0, 31.0),
                com.mtwabpin.kolahal.data.StyledText.RangeRow("Sun", 22.0, 30.0)
            ), unit = "°"
        )
        val e = entry(
            "Tokyo",
            LogKind.SCRIPT,
            ctx = mapOf(
                LogContext.TITLE to "1",
                LogContext.BODY to "above\n$ranges\n${st.bar(0.25)}\nbelow"
            )
        )
        show { Line(row(e)) }
        val bars = compose.onAllNodes(hasTestTag("log-bars"), useUnmergedTree = true)
        bars.assertCountEquals(1)
        bars[0].assert(hasContentDescription("Sat 23° 31°. Sun 22° 30°. 25 percent"))
        compose.onNode(hasText("below"), useUnmergedTree = true).assertExists()
    }

    /** With the largest text a person's letters are as large as before: their circle doesn't grow. */
    @Test
    fun aPersonsLettersStayInTheirCircle() {
        show {
            for (scale in listOf(1f, 2f)) androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(3f, scale),
            ) { Box(Modifier.testTag("person-$scale")) { Avatar("Mona Wolf", null, 36.dp) } }
        }
        val usual = compose.onNodeWithTag("person-1.0").captureToImage().toPixelMap()
        val large = compose.onNodeWithTag("person-2.0").captureToImage().toPixelMap()
        assertEquals(usual.width, large.width)
        fun apart(x: Int, y: Int): Boolean {
            val a = usual[x, y]
            val b = large[x, y]
            return maxOf(kotlin.math.abs(a.red - b.red), kotlin.math.abs(a.green - b.green), kotlin.math.abs(a.blue - b.blue)) > 0.1f
        }
        val all = usual.width * usual.height
        val other = (0 until usual.height).sumOf { y -> (0 until usual.width).count { x -> apart(x, y) } }
        assertTrue("$other of $all pixels differ", other < all / 50)
    }

    /** A label longer than the line is cut short: the bar's number after it is on the screen, not past its edge. */
    @Test
    fun aBarsLongLabelLeavesRoomForItsNumber() {
        val st = com.mtwabpin.kolahal.data.StyledText
        fun ranges(label: String) = st.ranges(listOf(com.mtwabpin.kolahal.data.StyledText.RangeRow(label, 22.0, 30.0)))
        fun line(label: String) =
            entry("zq", LogKind.SCRIPT, ctx = mapOf(LogContext.TITLE to "1", LogContext.BODY to ranges(label)))
        val long = line("A label that is far longer than a phone's screen is wide ".repeat(3))
        show { Line(row(line("Sun"))); Line(row(long)) }
        val bars = compose.onAllNodes(hasTestTag("log-bars"), useUnmergedTree = true)
        bars.assertCountEquals(2)
        // The number is the last thing on both, so the two pictures end alike.
        val usual = bars[0].captureToImage().toPixelMap()
        val cut = bars[1].captureToImage().toPixelMap()
        assertEquals(usual.width, cut.width)
        assertEquals(usual.height, cut.height)
        val wide = with(compose.density) { 14.dp.roundToPx() }
        val other = (usual.width - wide until usual.width).sumOf { x -> (0 until usual.height).count { y -> usual[x, y] != cut[x, y] } }
        assertTrue("$other pixels of the number differ", other < wide * usual.height / 50)
    }

    /** A built-in command's bar (unlocks) sits after the line's text, and lines up with the next line's. */
    @Test
    fun aCommandsBarFollowsItsText() {
        val a = entry("Today      12 unlocks", ctx = LogContext.ALIGNED + LogContext.bar(0.25))
        val b = entry("Yesterday  48 unlocks", ctx = LogContext.ALIGNED + LogContext.bar(1.0))
        show { Line(row(a)); Line(row(b)) }
        val text = part(a, "Today      12 unlocks").getUnclippedBoundsInRoot()
        assertTrue("the text keeps its width", text.right - text.left > 150.dp)
        assertEquals(bounds(a).bottom - bounds(a).top, bounds(b).bottom - bounds(b).top)
    }

    /** A tag shows its text; a link in the text opens through LocalUriHandler, not as a tap on the line. */
    @Test
    fun aLinkInTheTextOpensItself() {
        val st = com.mtwabpin.kolahal.data.StyledText
        val e = entry(
            "412 " + st.link(
                "https://example.org/s",
                "A story"
            ) + " " + st.tag(com.mtwabpin.kolahal.data.StyledText.ColorRole.BAD, "LIVE"),
            LogKind.SCRIPT,
            ctx = mapOf(LogContext.TITLE to "1")
        )
        val opened = CopyOnWriteArrayList<String>()
        show {
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.ui.platform.LocalUriHandler provides object :
                    androidx.compose.ui.platform.UriHandler {
                    override fun openUri(uri: String) {
                        opened += uri
                    }
                },
            ) { Line(row(e)) }
        }
        assertTrue(texts(e).joinToString(), texts(e).joinToString().contains("412 A story LIVE"))
        // "412 " is four characters of the terminal font; the link starts after them, past the gutter's 10 dp.
        line(e).performTouchInput { click(Offset(70.dp.toPx(), 10.dp.toPx())) }
        compose.waitForIdle()
        assertEquals(listOf("https://example.org/s"), opened.toList())
        assertTrue("the line's own tap didn't run: $tapped", tapped.isEmpty())
    }

    /** A script's buttons show as pills under its line; a tap reaches onAction, not the line; a tapped one shows alone, done. */
    @Test
    fun buttonsShowUnderTheLine() {
        val actions = """[["Snooze 30 min","snooze 30"],["Not today","off today"]]"""
        val e = entry(
            "Battery at 92%",
            LogKind.SCRIPT,
            source = "charge",
            ctx = mapOf(LogContext.SCRIPT to "charge", LogContext.ACTIONS to actions)
        )
        val done = entry(
            "Battery at 91%",
            LogKind.SCRIPT,
            source = "charge",
            ctx = mapOf(
                LogContext.SCRIPT to "charge",
                LogContext.ACTIONS to actions,
                LogContext.ACTION_DONE to "1"
            )
        )
        val pressed = CopyOnWriteArrayList<Pair<Long, Int>>()
        show {
            for (x in listOf(e, done)) LogLine(
                row(x),
                TimeMode.OFF,
                TIMES,
                false,
                topGap = 0.dp,
                indents = INDENTS,
                highlighted = false,
                apps = { emptyList() },
                onTap = { tapped += it },
                onLongPress = {},
                onAppTap = {},
                onAppLongPress = {},
                onAction = { l, i -> pressed += l.id to i },
            )
        }
        part(e, "Not today").performClick()
        compose.waitForIdle()
        assertEquals(listOf(e.id to 1), pressed.toList())
        assertTrue("the line's own tap didn't run: $tapped", tapped.isEmpty())
        part(done, "✓ Not today").assertExists()
        compose.onAllNodes(
            hasText("Snooze 30 min") and hasAnyAncestor(hasTestTag("line-${done.id}")),
            useUnmergedTree = true
        ).assertCountEquals(0)
    }

    /** The style a part's text is drawn in, as its layout has it. */
    private fun SemanticsNodeInteraction.textStyle(): androidx.compose.ui.text.TextStyle {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult].action?.invoke(results)
        return results.single().layoutInput.style
    }

    /**
     * A pill and a link button (`style = "link"`) share the row under a line. The link is drawn in
     * the line's own font, in the link color and not underlined, with no pill around it, and is 48 dp
     * tall to tap; a tap on it reaches onAction. Tapped, it shows alone as `✓` and its label, muted,
     * not underlined, and can't be tapped again.
     */
    @Test
    fun aLinkButtonShowsBesideAPill() {
        val actions = """[["Copy","copy 1"],["Next definition","--next 2 no cap",null,false,"link"]]"""
        val e = entry(
            "no cap",
            LogKind.SCRIPT,
            source = "urban",
            ctx = mapOf(LogContext.SCRIPT to "urban", LogContext.ACTIONS to actions)
        )
        val done = entry(
            "no cap",
            LogKind.SCRIPT,
            source = "urban",
            ctx = mapOf(
                LogContext.SCRIPT to "urban",
                LogContext.ACTIONS to actions,
                LogContext.ACTION_DONE to "1"
            )
        )
        val pressed = CopyOnWriteArrayList<Pair<Long, Int>>()
        show {
            for (x in listOf(e, done)) LogLine(
                row(x),
                TimeMode.OFF,
                TIMES,
                false,
                topGap = 0.dp,
                indents = INDENTS,
                highlighted = false,
                apps = { emptyList() },
                onTap = { tapped += it },
                onLongPress = {},
                onAppTap = {},
                onAppLongPress = {},
                onAction = { l, i -> pressed += l.id to i },
            )
        }
        fun action(x: LogEntry, i: Int) = compose.onNode(
            hasTestTag("line-action-$i") and hasAnyAncestor(hasTestTag("line-${x.id}")),
            useUnmergedTree = true
        )
        action(e, 0).assertExists()
        action(e, 1).assertExists()
        // The pill keeps the phone's font in the accent color; the link is the line's font, as a link.
        val pill = part(e, "Copy").textStyle()
        assertEquals(Term.prompt, pill.color)
        val link = part(e, "Next definition").textStyle()
        assertEquals(Term.link, link.color)
        assertTrue(link.textDecoration != androidx.compose.ui.text.style.TextDecoration.Underline)
        assertEquals(Term.text.fontFamily, link.fontFamily)
        assertEquals(Term.text.fontSize, link.fontSize)
        val linkBox = action(e, 1).getUnclippedBoundsInRoot()
        assertTrue("$linkBox", linkBox.bottom - linkBox.top >= 48.dp)
        // No pill behind the link: the room above its text is one color, unlike the top of the pill.
        val pixels = action(e, 1).captureToImage().toPixelMap()
        val pillPixels = action(e, 0).captureToImage().toPixelMap()
        assertEquals(pixels[pixels.width - 2, 1], pixels[1, 1])
        assertTrue("the pill has a background", pillPixels[pillPixels.width / 2, 2] != pixels[1, 1])

        action(e, 1).performClick()
        compose.waitForIdle()
        assertEquals(listOf(e.id to 1), pressed.toList())
        assertTrue("the line's own tap didn't run: $tapped", tapped.isEmpty())

        val tappedLink = part(done, "✓ Next definition")
        tappedLink.assertExists()
        val doneStyle = tappedLink.textStyle()
        assertEquals(Term.dim, doneStyle.color)
        assertTrue(doneStyle.textDecoration != androidx.compose.ui.text.style.TextDecoration.Underline)
        compose.onAllNodes(
            hasText("Copy") and hasAnyAncestor(hasTestTag("line-${done.id}")),
            useUnmergedTree = true
        ).assertCountEquals(0)
        action(done, 1).performClick()
        compose.waitForIdle()
        assertEquals(listOf(e.id to 1), pressed.toList())
    }

    /** A person's line starts with their picture: their name's first letters without a readable photo; a call's is bigger than a contact's. */
    @Test
    fun aPersonsLineHasTheirPicture() {
        val call = entry(
            "Call from Ravi Kumar ↙\n+91 98765 43210\n10:42 · 4m 12s",
            LogKind.INFO,
            source = "calls",
            ctx = mapOf(
                LogContext.PERSON to "Ravi Kumar",
                LogContext.PHOTO to "content://com.android.contacts/contacts/999999/photo"
            )
        )
        val contact = entry(
            "Asha",
            ctx = mapOf(LogContext.PERSON to "Asha", LogContext.DESC to "+91 90000 00000 · mobile")
        )
        val plain = entry("no person here")
        show { Line(row(call)); Line(row(contact)); Line(row(plain)) }
        fun avatar(e: LogEntry) = compose.onNode(
            hasTestTag("avatar") and hasAnyAncestor(hasTestTag("line-${e.id}")),
            useUnmergedTree = true
        )
        // The photo can't be read here, so the letters show.
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("RK"), useUnmergedTree = true).fetchSemanticsNodes()
                .isNotEmpty()
        }
        assertEquals(
            36f,
            avatar(call).getUnclippedBoundsInRoot().let { it.right - it.left }.value,
            0.5f
        )
        assertEquals(
            24f,
            avatar(contact).getUnclippedBoundsInRoot().let { it.right - it.left }.value,
            0.5f
        )
        compose.onAllNodes(
            hasTestTag("avatar") and hasAnyAncestor(hasTestTag("line-${plain.id}")),
            useUnmergedTree = true
        ).assertCountEquals(0)
        // A screen reader hears the line, not the picture.
        assertTrue(texts(call).joinToString().contains("Call from Ravi Kumar"))
    }

    /**
     * A row of `help`: only the name on the left, in a column that fits the longest name on one
     * line; what it does on the right, with its arguments in a muted line under it.
     */
    @Test
    fun aHelpRowHasANameColumnAndItsArgumentsUnder() {
        val ctx = { name: String, args: String? ->
            buildMap {
                put(LogContext.COMMAND, "$name ")
                put(LogContext.DESC, "Screen timeout")
                put(LogContext.NAME_COL, "screen-timeout")
                args?.let { put(LogContext.ARGS, it) }
            }
        }
        val long = entry(
            "screen-timeout",
            ctx = ctx("screen-timeout", "15s · 30s · 1m · 2m · 5m · 10m · 30m")
        )
        val short = entry("mp", ctx = ctx("mp", null))
        show { Line(row(long)); Line(row(short)) }
        fun node(e: LogEntry, text: String) = compose.onNode(
            hasText(text) and hasAnyAncestor(hasTestTag("line-${e.id}")),
            useUnmergedTree = true
        )

        val name = node(long, breaksAtSpaces("screen-timeout"))
        assertEquals(1, name.layout().lineCount)
        val args = node(long, breaksAtSpaces("15s · 30s · 1m · 2m · 5m · 10m · 30m"))
        val desc = node(long, "Screen timeout")
        // The description and the arguments start in the same column, right of the name, the arguments below.
        val d = desc.getUnclippedBoundsInRoot()
        val a = args.getUnclippedBoundsInRoot()
        assertTrue(
            "desc at ${d.left}, name ends at ${name.getUnclippedBoundsInRoot().right}",
            d.left >= name.getUnclippedBoundsInRoot().right
        )
        assertEquals(d.left.value, a.left.value, 0.5f)
        assertTrue(a.top >= d.bottom)
        // A short name gets the same column, so the descriptions line up.
        assertEquals(
            d.left.value,
            node(short, "Screen timeout").getUnclippedBoundsInRoot().left.value,
            0.5f
        )
        // The arguments are smaller than the description.
        assertTrue(args.layout().layoutInput.style.fontSize < desc.layout().layoutInput.style.fontSize)
        node(short, "mp").performClick()
        compose.waitForIdle()
        assertEquals(listOf(short.id), tapped.map { it.id })
    }

    private fun SemanticsNodeInteraction.layout(): androidx.compose.ui.text.TextLayoutResult {
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult]?.action?.invoke(
            results
        )
        return results.single()
    }
}
