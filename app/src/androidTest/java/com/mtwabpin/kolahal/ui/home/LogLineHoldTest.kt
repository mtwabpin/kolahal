// LAST_UPDATED: [2026-12-19 Sat 19:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.terminal.Gutter
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A long-press anywhere on a script's line opens its menu: on its title, on a link in it (hn's
 * comments link), next to a link, on its detail line, on a button under it, in its padding. A tap
 * on a link still opens the link, and a tap elsewhere is the line's.
 */
@RunWith(AndroidJUnit4::class)
class LogLineHoldTest {
    @get:Rule
    val compose = createComposeRule()
    private val tapped = CopyOnWriteArrayList<LogEntry>()
    private val held = CopyOnWriteArrayList<LogEntry>()
    private val opened = CopyOnWriteArrayList<String>()
    private val actions = CopyOnWriteArrayList<Int>()

    private val st = StyledText
    private val muted = StyledText.ColorRole.MUTED
    private val story = "https://example.org/story"
    private val discussion = "https://news.ycombinator.com/item?id=42"

    /** A line as hn logs it: the title, its points muted, its comments as a link; tap opens the story; a gap above it. */
    private fun hnLine(id: Long, body: String? = null, buttons: String? = null) = LogEntry(
        id, 0L, LogKind.SCRIPT, "hn",
        "Show HN: A launcher that is a terminal and a touch screen at the same time" +
                st.color(muted, " · 312 points") + st.color(muted, " · ") + st.link(discussion, "87 comments"),
        LogContext(
            buildMap {
                put(LogContext.TITLE, "1")
                put(LogContext.SCRIPT, "hn")
                put(LogContext.URL, story)
                put(LogContext.GAP, "1")
                body?.let { put(LogContext.BODY, it) }
                buttons?.let { put(LogContext.ACTIONS, it) }
            }
        ),
    )

    private fun show(vararg entries: LogEntry) = compose.setContent {
        KolahalTheme {
            CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                override fun openUri(uri: String) {
                    opened += uri
                }
            }) {
                Column(Modifier.width(360.dp)) {
                    // A line above, so the gap of an item of a list shows.
                    entries.forEachIndexed { i, e -> Line(LogRow.Entry(e, false, Gutter.SCRIPT, itemGap = i > 0)) }
                }
            }
        }
    }

    @Composable
    private fun Line(row: LogRow.Entry) = LogLine(
        row,
        TimeMode.OFF,
        SimpleDateFormat("HH:mm", Locale.US),
        false,
        topGap = 0.dp,
        itemGap = if (row.itemGap) 6.dp else 0.dp,
        indents = LineIndents(16.sp, 16.sp, 16.sp),
        highlighted = false,
        apps = { emptyList() },
        onTap = { tapped += it },
        onLongPress = { held += it },
        onAppTap = {},
        onAppLongPress = {},
        onAction = { _, i -> actions += i },
    )

    private fun line(e: LogEntry) = compose.onNodeWithTag("line-${e.id}")

    private fun textOf(e: LogEntry): SemanticsNodeInteraction = compose.onNode(
        hasText("Show HN", substring = true) and hasAnyAncestor(hasTestTag("line-${e.id}")),
        useUnmergedTree = true,
    )

    private fun layoutOf(node: SemanticsNodeInteraction): TextLayoutResult {
        val layouts = mutableListOf<TextLayoutResult>()
        node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
        return layouts.single()
    }

    /** Where [words] of the line's text are, in the line's own coordinates, in pixels: the box of their middle character. */
    private fun at(e: LogEntry, words: String): Rect {
        val node = textOf(e)
        val layout = layoutOf(node)
        val start = layout.layoutInput.text.text.indexOf(words)
        assertTrue("\"$words\" is in the line", start >= 0)
        val box = layout.getBoundingBox(start + words.length / 2)
        val density = compose.density.density
        val text = node.getUnclippedBoundsInRoot()
        val whole = line(e).getUnclippedBoundsInRoot()
        val dx = (text.left - whole.left).value * density
        val dy = (text.top - whole.top).value * density
        return box.translate(dx, dy)
    }

    /** The parts where a long-press didn't open the line's menu, or did something else too. */
    private val missed = mutableListOf<String>()

    /** A long-press at [where] (the line's own pixels) opens the line's menu, and does nothing else. */
    private fun holdOpensTheMenu(e: LogEntry, what: String, where: Offset) {
        held.clear(); tapped.clear(); opened.clear(); actions.clear()
        line(e).performTouchInput { longClick(where) }
        compose.waitForIdle()
        val wrong = listOfNotNull(
            "no menu".takeIf { held.toList() != listOf(e) },
            "opened $opened".takeIf { opened.isNotEmpty() },
            "tapped the line".takeIf { tapped.isNotEmpty() },
            "pressed button $actions".takeIf { actions.isNotEmpty() },
        )
        if (wrong.isNotEmpty()) missed += "$what: ${wrong.joinToString()}"
    }

    /** Every part held opened the menu; when some didn't, the failure names them all. */
    private fun allOpenedTheMenu() =
        assertTrue("a long-press failed on\n" + missed.joinToString("\n"), missed.isEmpty())

    @Test
    fun aLongPressOnEveryPartOfAnHnLineOpensItsMenu() {
        val above = hnLine(1)
        val e = hnLine(2)
        show(above, e)
        val link = at(e, "87 comments")
        val title = at(e, "launcher")
        val points = at(e, "312 points")
        // The title wraps: the comments are on a lower row than its start.
        assertTrue("the title wraps", link.top > title.bottom)
        holdOpensTheMenu(e, "the title", title.center)
        holdOpensTheMenu(e, "the points", points.center)
        holdOpensTheMenu(e, "the comments link", link.center)
        holdOpensTheMenu(e, "the link's first letter", Offset(link.left + 2f, link.center.y))
        // Within a finger's reach of the link, above and below it, but not on it.
        val row = link.height
        holdOpensTheMenu(e, "the row above the link", Offset(link.center.x, link.top - row / 2))
        holdOpensTheMenu(e, "just under the link", Offset(link.center.x, link.bottom + 2f))
        val bottom = line(e).getUnclippedBoundsInRoot().let { (it.bottom - it.top).value * compose.density.density }
        holdOpensTheMenu(e, "the line's padding under the link", Offset(link.center.x, bottom - 1f))
        // The gap above an item of a list is part of the line.
        holdOpensTheMenu(e, "the gap above the line", Offset(title.center.x, 2f))
        holdOpensTheMenu(e, "the far end of the line", Offset(compose.density.density * 350, title.center.y))
        allOpenedTheMenu()
    }

    @Test
    fun aLongPressOnTheDetailAndTheButtonsOpensTheMenu() {
        val body = "via example.org · " + st.link("https://example.org/more", "read more")
        val e = hnLine(3, body = body, buttons = """[["Save","save"],["Hide","hide"]]""")
        show(e)
        holdOpensTheMenu(e, "the detail line", at(e, "via example").center)
        holdOpensTheMenu(e, "the detail's link", at(e, "read more").center)
        val pill = compose.onNode(
            hasTestTag("line-action-0") and hasAnyAncestor(hasTestTag("line-${e.id}")),
            useUnmergedTree = true,
        )
        val p = pill.getUnclippedBoundsInRoot()
        val whole = line(e).getUnclippedBoundsInRoot()
        val d = compose.density.density
        holdOpensTheMenu(
            e, "a button",
            Offset(((p.left + p.right) / 2 - whole.left).value * d, ((p.top + p.bottom) / 2 - whole.top).value * d),
        )
        allOpenedTheMenu()
    }

    /** The top of a tall picture (a long comic) opens the picture on a tap; a long-press is the line's, once. */
    @Test
    fun aLongPressOnATallPictureOpensTheMenuOnce() {
        val url = "https://example.org/hold-${System.nanoTime()}.png"
        val file = downloadedPicture(url)
        try {
            file.outputStream().use {
                Bitmap.createBitmap(300, 1500, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            val e = LogEntry(5, 0L, LogKind.OUTPUT, null, "A long comic", LogContext(mapOf(LogContext.IMAGE to url)))
            show(e)
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasTestTag(TOP_OF_PICTURE_TAG), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
            }
            val top = compose.onNode(hasTestTag(TOP_OF_PICTURE_TAG), useUnmergedTree = true).getUnclippedBoundsInRoot()
            val whole = line(e).getUnclippedBoundsInRoot()
            val d = compose.density.density
            holdOpensTheMenu(
                e, "the top of a tall picture",
                Offset(((top.left + top.right) / 2 - whole.left).value * d, ((top.top + top.bottom) / 2 - whole.top).value * d),
            )
            allOpenedTheMenu()
        } finally {
            file.delete()
        }
    }

    /** A tap on the comments opens them, a tap on the title is the line's (it opens the story). */
    @Test
    fun tapsStayAsTheyWere() {
        val e = hnLine(4, buttons = """[["Save","save"]]""")
        show(e)
        line(e).performTouchInput { click(at(e, "87 comments").center) }
        compose.waitForIdle()
        assertEquals(listOf(discussion), opened.toList())
        assertTrue("the line's tap didn't run: $tapped", tapped.isEmpty())
        opened.clear()
        line(e).performTouchInput { click(at(e, "launcher").center) }
        compose.waitForIdle()
        assertEquals(listOf(e), tapped.toList())
        assertTrue("no link opened: $opened", opened.isEmpty())
        tapped.clear()
        compose.onNode(
            hasTestTag("line-action-0") and hasAnyAncestor(hasTestTag("line-${e.id}")),
            useUnmergedTree = true,
        ).performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(listOf(0), actions.toList())
        assertTrue("the line's tap didn't run: $tapped", tapped.isEmpty())
        assertTrue("no long-press: $held", held.isEmpty())
    }
}
