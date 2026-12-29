// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.TapRuns
import com.mtwabpin.kolahal.terminal.WidgetCardActions
import com.mtwabpin.kolahal.terminal.WidgetFeed
import com.mtwabpin.kolahal.terminal.WidgetScript
import com.mtwabpin.kolahal.ui.home.LogImages
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.downloadedPicture
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetJson
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.MaterialSymbols
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetStates
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs

/**
 * The card of a script's widget, drawn from what is kept for it: each kind's texts, what it says
 * with nothing to draw, its footer, its one description for a screen reader, and its taps.
 */
@RunWith(AndroidJUnit4::class)
class ScriptWidgetCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val names = mutableListOf<String>()

    /** The pictures a test put where [LogImages] keeps its downloads ([downloaded]). */
    private val pictures = mutableListOf<File>()

    @After
    fun tearDown() {
        names.forEach { WidgetStates.forget(context, it) }
        pictures.forEach { it.delete() }
        if (pictures.isNotEmpty()) LogImages.trim()
    }

    /**
     * A link no test used before, whose picture is already downloaded: a [width] by [height] picture
     * in [color], or with [broken] a file that is no picture. Nothing asks the web: [LogImages] finds
     * the file where it keeps its downloads ([downloadedPicture]).
     */
    private fun downloaded(color: Int, broken: Boolean = false, width: Int = 120, height: Int = 90): String {
        val url = "https://example.com/row-picture-${System.nanoTime()}.png"
        val file = downloadedPicture(url)
        pictures += file
        file.outputStream().use { out ->
            if (broken) out.write("<html>not a picture</html>".toByteArray())
            else Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
                .compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return url
    }

    /** A name no script has. What a test keeps for its widget is forgotten after it. */
    private fun name(suffix: String): String = "wcard-$suffix".also {
        names += it
        WidgetStates.forget(context, it)
    }

    /** A name with [spec] kept as its widget's content, set just now. */
    private fun kept(suffix: String, spec: WidgetSpec): String =
        name(suffix).also { store(it, spec) }

    /** Stores [spec] as [name]'s widget and tells its card, as a run does when it ends. */
    private fun store(name: String, spec: WidgetSpec) {
        WidgetStates.putEncoded(context, name, WidgetJson.encode(spec))
        WidgetStates.ended(context, name)
    }

    /** [name]'s content as set [minutes] ago. */
    private fun setAgo(name: String, minutes: Long) {
        val at = System.currentTimeMillis() - minutes * 60_000 - 30_000
        KvStore(context, Stores.WIDGET_META).set(name, WidgetStates.encodeMeta(at, 0, null))
    }

    /**
     * The cards of these scripts' widgets, one under the other, each [width] wide and [height] tall.
     * - Without [actions] they are as the Widgets screen draws them.
     * - With [inView], the widgets page is the page in view.
     * - Without a [feed], each shown script is there, on, with a widget and no title ([scriptsOf]).
     */
    private fun show(
        vararg names: String,
        width: Dp = 320.dp,
        height: Dp = 200.dp,
        actions: WidgetCardActions? = null,
        inView: Boolean = false,
        feed: WidgetFeed? = null
    ) =
        showSources(
            *names.map(WidgetSource::script).toTypedArray(),
            width = width,
            height = height,
            actions = actions,
            inView = inView,
            feed = feed
        )

    private fun showSources(
        vararg sources: String,
        width: Dp = 320.dp,
        height: Dp = 200.dp,
        actions: WidgetCardActions? = null,
        inView: Boolean = false,
        feed: WidgetFeed? = null
    ) {
        val known = feed ?: scriptsOf(*sources)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides inView) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        sources.forEachIndexed { i, source ->
                            Box(Modifier.width(width)) {
                                SourceWidget(
                                    PlacedWidget(
                                        null,
                                        source,
                                        0L,
                                        height.value.toInt(),
                                        i
                                    ), height, actions, known
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private fun inCard(name: String) = hasAnyAncestor(hasTestTag("widget:$name"))

    private val hasWords = SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)
    private val hasDescription =
        SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription)

    /** Every text [name]'s card draws, each as its own. */
    private fun texts(name: String): List<String> =
        compose.onAllNodes(inCard(name) and hasWords, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { node -> node.config[SemanticsProperties.Text].map { it.text } }

    /** Waits until [name]'s card draws each of [expected] as a text of its own. The state is read off the main thread. */
    private fun draws(name: String, vararg expected: String) {
        compose.waitFor("$name's card doesn't draw ${expected.toList()}, it draws ${texts(name)}") {
            texts(
                name
            ).containsAll(expected.toList())
        }
    }

    /**
     * Waits until [name]'s card says [expected] to a screen reader. That is the only description in
     * the card, and the card with all its texts is one item.
     */
    private fun says(name: String, expected: String) {
        fun said() = compose.onAllNodes(inCard(name) and hasDescription, useUnmergedTree = true)
            .fetchSemanticsNodes()
            .flatMap { it.config[SemanticsProperties.ContentDescription] }
        compose.waitFor("$name's card doesn't say “$expected”, it says ${said()}") {
            said() == listOf(
                expected
            )
        }
        compose.onAllNodes(inCard(name) and (hasWords or hasDescription)).assertCountEquals(1)
        compose.onNode(inCard(name) and hasDescription).assertContentDescriptionEquals(expected)
    }

    /** A failure's time of day, as the card writes it: in the clock setting's form. */
    private fun hhmm(millis: Long) =
        com.mtwabpin.kolahal.data.TimeFormats.clockFormat(Config.get(context)[Keys.CLOCK_24H])
            .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

    /** `stat`: the big value with its unit, the change, the label and the smaller values. */
    @Test
    fun aStatDrawsItsValueAndTheRest() {
        val name = kept(
            "stat",
            WidgetSpec.Stat(
                WidgetBase(title = "Weather", icon = "☀"),
                "24",
                label = "Sunny",
                unit = "°C",
                delta = "2",
                trend = "up",
                more = listOf(WidgetSpec.Small("68%", "humidity"), WidgetSpec.Small("12", "km/h")),
                progress = 0.4f,
            ),
        )
        show(name)
        // The arrow before the change is drawn, not written: the description says "up 2".
        draws(name, "24", "°C", "2", "Sunny", "68%", "Humidity", "12", "km/h")
        says(name, "Weather: 24°C, Sunny, up 2, 68% humidity, 12 km/h, 40%")
        // Current content has no footer.
        assertTrue(
            texts(name).toString(),
            texts(name).none { it.endsWith("ago") || it.startsWith("Failed") })
        // As the Widgets screen draws it, it takes no taps.
        compose.onAllNodes(inCard(name) and hasClickAction()).assertCountEquals(0)
    }

    /**
     * A large card has the script's note at its foot, and a screen reader hears it after the title.
     * The label says what the number is, and the card's name is small over the value, once ([NameOverLabel]):
     * the card has no title line of its own.
     */
    @Test
    fun aNoteIsAtTheFootOfALargeCard() {
        val name = kept(
            "note",
            WidgetSpec.Stat(
                WidgetBase(title = "Exercise", note = "Done today"),
                "5",
                label = "days in a row"
            )
        )
        show(name)
        draws(name, "Exercise", "Done today", "5", "Days in a row")
        assertEquals(texts(name).toString(), 1, texts(name).count { it == "Exercise" })
        says(name, "Exercise, Done today: 5, Days in a row")
    }

    /** A card of one cell has room for the value and its label only. A screen reader still hears everything. */
    @Test
    fun aSmallCardLeavesPartsOutAndStillSaysThem() {
        val name = kept(
            "small",
            WidgetSpec.Stat(
                WidgetBase(title = "Weather", icon = "☀"),
                "24",
                label = "Sunny",
                unit = "°C",
                delta = "2",
                trend = "up",
                more = listOf(WidgetSpec.Small("68%", "humidity"))
            ),
        )
        setAgo(name, 125)
        show(name, width = 96.dp, height = 96.dp)
        draws(name, "24°C", "Sunny")
        assertEquals(listOf("24°C", "Sunny"), texts(name))
        says(name, "Weather: 24°C, Sunny, up 2, 68% humidity. Updated 2 hours ago")
    }

    /** `text`: its lines and its caption, under the title. Without a title the card has the script's name. */
    @Test
    fun aTextDrawsItsLinesAndCaption() {
        val quote = kept(
            "text",
            WidgetSpec.Text(
                WidgetBase(title = "Quote"),
                "Simple is better than complex.",
                "Tim Peters"
            )
        )
        val plain = kept("text-plain", WidgetSpec.Text(WidgetBase(), "No title here"))
        show(quote, plain)
        draws(quote, "Quote", "Simple is better than complex.", "Tim Peters")
        says(quote, "Quote: Simple is better than complex., Tim Peters")
        draws(plain, plain, "No title here")
        says(plain, "$plain: No title here")
    }

    /** `list`: each row's title, second line, icon and end text; as many rows as fit, then how many more; and its own words when empty. */
    @Test
    fun aListDrawsTheRowsThatFit() {
        val todo = kept(
            "list",
            WidgetSpec.Rows(
                WidgetBase(title = "Todo"),
                listOf(
                    WidgetSpec.Row("Buy milk", detail = "today", trailing = "2", icon = "🛒"),
                    WidgetSpec.Row("Call mum", color = StyledText.ColorRole.BAD)
                )
            ),
        )
        val long = kept(
            "list-long",
            WidgetSpec.Rows(
                WidgetBase(title = "Stories"),
                (1..12).map { WidgetSpec.Row("Story $it") })
        )
        val empty = kept(
            "list-empty",
            WidgetSpec.Rows(WidgetBase(title = "Inbox"), emptyList(), empty = "All read")
        )
        val bare = kept("list-bare", WidgetSpec.Rows(WidgetBase(title = "Inbox"), emptyList()))
        show(todo, long, empty, bare)
        draws(todo, "Todo", "🛒", "Buy milk", "today", "2", "Call mum")
        says(todo, "Todo: Buy milk, today, 2, Call mum")

        draws(long, "Stories", "Story 1")
        val rows = texts(long).filter { it.startsWith("Story ") }
        assertTrue("$rows", rows.size in 1..11)
        assertEquals((1..rows.size).map { "Story $it" }, rows)
        assertEquals(listOf("+${12 - rows.size} more"), texts(long).filter { it.endsWith(" more") })
        // A screen reader hears the rows that didn't fit too.
        says(long, "Stories: " + (1..12).joinToString(", ") { "Story $it" })

        draws(empty, "Inbox", "All read")
        says(empty, "Inbox: All read")
        draws(bare, "Inbox", "Nothing to show")
        says(bare, "Inbox: Nothing to show")
    }

    /**
     * A row's long end text ends in "…" and leaves the title its room: a short title keeps all its
     * letters, and beside a long one the end text has at most half the row.
     */
    @Test
    fun aLongEndTextLeavesTheTitleItsRoom() {
        val end = "v0.5.17-release-candidate-with-a-long-name"
        val title = "A repository with quite a long name"
        val short = kept(
            "list-end",
            WidgetSpec.Rows(WidgetBase(title = "Releases"), listOf(WidgetSpec.Row("Kolahal", trailing = end)))
        )
        val long = kept(
            "list-end-long",
            WidgetSpec.Rows(WidgetBase(title = "Releases"), listOf(WidgetSpec.Row(title, trailing = end)))
        )
        show(short, long, width = 170.dp, height = 170.dp)
        draws(short, "Kolahal", end)
        draws(long, title, end)
        fun node(name: String, text: String) =
            compose.onNode(inCard(name) and hasText(text), useUnmergedTree = true).fetchSemanticsNode()
        fun cut(name: String, text: String): Boolean {
            val results = mutableListOf<TextLayoutResult>()
            node(name, text).config[SemanticsActions.GetTextLayoutResult].action?.invoke(results)
            return results.single().let { it.hasVisualOverflow || it.isLineEllipsized(0) }
        }
        assertFalse("the short title is cut", cut(short, "Kolahal"))
        assertTrue("the long end text is not cut", cut(short, end))
        val card = with(compose.density) { 170.dp.toPx() }
        assertTrue("the long title has no room", node(long, title).size.width > card / 4)
        assertTrue("the end text takes more than half the row", node(long, end).size.width <= card / 2)
    }

    /**
     * At 1.5 times the font size a row's second line isn't cut in any look: the rows grow to hold both
     * lines, and fewer fit. Android scales large text by less than the factor, so the lines' heights are asked of it.
     */
    @Test
    fun largeTextGrowsAListsRows() {
        val todo = WidgetSpec.Rows(
            WidgetBase(title = "Todo"),
            (1..8).map { WidgetSpec.Row("Item $it", detail = "Today", tap = WidgetTap(args = "$it")) }
        )
        // Shape with its name hidden too: its rows start lower than the others'.
        val cards = listOf(WidgetLook.PLAIN, WidgetLook.SPLIT, WidgetLook.SHAPE).map { Triple(kept("list-large-${it.id}", todo), it, emptySet<String>()) } +
                Triple(kept("list-large-unnamed", todo), WidgetLook.SHAPE, setOf(WidgetParts.NAME))
        val known = scriptsOf(*cards.map { WidgetSource.script(it.first) }.toTypedArray())
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.5f)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        cards.forEach { (name, look, hidden) ->
                            Box(Modifier.width(320.dp)) {
                                SourceWidget(
                                    PlacedWidget(null, WidgetSource.script(name), 0L, 200, 0, look = look, hidden = hidden),
                                    200.dp, null, known
                                )
                            }
                        }
                    }
                }
            }
        }
        // A second line is 12 sp text in a line of 16 sp, which keeps that proportion at any font size:
        // less a pixel for rounding. In a row of 44 dp it had 18 dp.
        val line = with(Density(compose.density.density, fontScale = 1.5f)) { 12.sp.toPx() } * 16f / 12f - 1f
        assertTrue("the second line is no taller than its old room", line > with(compose.density) { 18.dp.toPx() })
        for ((name, _, _) in cards) {
            fun heights() = compose.onAllNodes(inCard(name) and hasText("Today"), useUnmergedTree = true)
                .fetchSemanticsNodes().map { it.size.height }
            compose.waitFor("$name: no row with a second line is drawn") { heights().isNotEmpty() }
            compose.waitForIdle()
            assertTrue("$name: a second line is cut at 1.5 times the font size: ${heights()} px, a line is $line", heights().all { it >= line })
        }
    }

    /** `progress`: a ring with its text in it, bars with their names, or its own text over one bar. */
    @Test
    fun aProgressDrawsHowFar() {
        val ring = kept(
            "ring",
            WidgetSpec.Progress(WidgetBase(title = "Battery"), 0.68f, label = "charging")
        )
        val bars = kept(
            "bars",
            WidgetSpec.Progress(
                WidgetBase(title = "Disk"), 0f,
                items = listOf(
                    WidgetSpec.Bar("photos", 30f, 100f, null, null),
                    WidgetSpec.Bar("music", 5f, 10f, "5 GB", StyledText.ColorRole.WARN)
                ),
            ),
        )
        val bar = kept(
            "bar",
            WidgetSpec.Progress(
                WidgetBase(),
                3f,
                5f,
                text = "3 of 5",
                label = "chapters",
                style = "bar"
            )
        )
        show(ring, bars, bar)
        draws(ring, "68%", "Charging")
        says(ring, "Battery: 68%, Charging")
        draws(bars, "Disk", "Photos", "30%", "Music", "5 GB")
        says(bars, "Disk: Photos 30%, Music 5 GB")
        draws(bar, "3 of 5", "Chapters")
        says(bar, "$bar: 3 of 5, Chapters")
    }

    /** `chart`: its headline and the labels of its first and last point. The plot is said in words. */
    @Test
    fun aChartDrawsItsHeadlineAndLabels() {
        val steps = kept(
            "chart",
            WidgetSpec.Chart(
                WidgetBase(title = "Steps"),
                listOf(1f, 3f, 2f, 5f),
                value = "5,204",
                label = "today",
                labels = listOf("Mon", "Thu")
            ),
        )
        val told = kept(
            "chart-told",
            WidgetSpec.Chart(
                WidgetBase(title = "Rain"),
                listOf(0f, 2.5f),
                style = "bars",
                value = "2.5 mm",
                summary = "More rain than yesterday"
            ),
        )
        show(steps, told)
        draws(steps, "5,204", "Today", "Mon", "Thu")
        says(steps, "Steps: 5,204, Today, 4 values, from 1 to 5, the latest 5")
        draws(told, "Rain", "2.5 mm")
        says(told, "Rain: 2.5 mm, More rain than yesterday")
    }

    /** How many pixels of [name]'s dots ([Dots]) are in the theme's accent: the card's color. */
    private fun inAccent(name: String): Int {
        val accent = colorOf(StyledText.ColorRole.ACCENT)
        val pixels =
            compose.onNode(inCard(name) and hasTestTag("widget-dots"), useUnmergedTree = true)
                .captureToImage().toPixelMap()
        var count = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
            val p = pixels[x, y]
            if (abs(p.red - accent.red) < 0.08f && abs(p.green - accent.green) < 0.08f && abs(p.blue - accent.blue) < 0.08f) count++
        }
        return count
    }

    /**
     * `chart` with `style = "dots"`: a dot for each day in the card's color, and the days in words
     * for a screen reader. Once today is done, today's ring becomes a filled cookie: more of the
     * dots are in the card's color.
     */
    @Test
    fun aChartOfDotsDrawsADotForEachDay() {
        // Five weeks of a habit with every fifth day missed, and today still open.
        val days = List(34) { if (it % 5 == 2) 0f else 1f } + 0f
        val open = WidgetSpec.Chart(
            WidgetBase(title = "Exercise"),
            days,
            style = "dots",
            value = "4",
            label = "days in a row"
        )
        val habit = kept("dots", open)
        show(habit)
        draws(habit, "4", "Days in a row")
        says(habit, "Exercise: 4, Days in a row, Done on 27 of the last 35 days")
        val before = inAccent(habit)
        assertTrue("no dots in the card's color", before > 0)

        // Only today's point changes. A note ("Done today") would take a line at the card's foot,
        // and the dots would lose a week's row, so the count could fall whatever today's dot does.
        store(habit, open.copy(points = days.dropLast(1) + 1f, value = "5"))
        says(habit, "Exercise: 5, Days in a row, Done on 28 of the last 35 days")
        val after = inAccent(habit)
        assertTrue("today's dot didn't fill: $before pixels, then $after", after > before)
    }

    /** How many pixels of [name]'s dots are near [color]. */
    private fun dotsIn(name: String, color: androidx.compose.ui.graphics.Color): Int {
        val pixels = compose.onNode(inCard(name) and hasTestTag("widget-dots"), useUnmergedTree = true)
            .captureToImage().toPixelMap()
        var count = 0
        for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
            val p = pixels[x, y]
            if (abs(p.red - color.red) < 0.05f && abs(p.green - color.green) < 0.05f && abs(p.blue - color.blue) < 0.05f) count++
        }
        return count
    }

    /**
     * A chart's `zones`: each dot is in its value's zone's role, as the theme in use colors it. In
     * Rosé Pine and in its light version the dots take that theme's bad and good, and no dot is in
     * the card's own color.
     */
    @Test
    fun zonesColorEachDotInTheThemesRoles() {
        val name = kept(
            "dots-zones",
            WidgetSpec.Chart(
                WidgetBase(title = "Mood"),
                List(14) { if (it % 2 == 0) 1f else 5f },
                style = "dots",
                min = 1f,
                max = 5f,
                zones = listOf(
                    WidgetSpec.GaugeZone(1f, StyledText.ColorRole.BAD),
                    WidgetSpec.GaugeZone(5f, StyledText.ColorRole.GOOD),
                ),
            ),
        )
        val term = com.mtwabpin.kolahal.ui.theme.Term
        val palettes = com.mtwabpin.kolahal.ui.theme.Palettes
        val main = InstrumentationRegistry.getInstrumentation()
        val before = term.palette
        try {
            main.runOnMainSync { term.palette = palettes.rosePine }
            show(name)
            // The same card drawn again in the other theme: the colors are read when it is drawn.
            for (palette in listOf(palettes.rosePine, palettes.rosePineLight)) {
                main.runOnMainSync { term.palette = palette }
                compose.waitForIdle()
                assertTrue("no dot in bad, ${palette.error}", dotsIn(name, palette.error) > 0)
                assertTrue("no dot in good, ${palette.good}", dotsIn(name, palette.good) > 0)
                assertEquals("a dot in the card's own color", 0, dotsIn(name, palette.prompt))
            }
        } finally {
            main.runOnMainSync { term.palette = before }
        }
    }

    /** Right to left, the dots are the same drawing turned round: the week starts at the right. */
    @Test
    fun rightToLeftTheWeekStartsAtTheRight() {
        // Today still open, so every mark is round: the drawing turned round is the same.
        val name = kept(
            "dots-rtl",
            WidgetSpec.Chart(
                WidgetBase(title = "Exercise"),
                List(34) { if (it % 4 == 1) 0f else 1f } + 0f,
                style = "dots",
                value = "2"))
        val source = WidgetSource.script(name)
        val known = scriptsOf(source)
        compose.setContent {
            KolahalTheme {
                Column {
                    for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
                        CompositionLocalProvider(LocalLayoutDirection provides direction) {
                            Box(Modifier.width(320.dp)) {
                                SourceWidget(
                                    PlacedWidget(
                                        null,
                                        source,
                                        0L,
                                        200,
                                        direction.ordinal
                                    ), 200.dp, null, known
                                )
                            }
                        }
                    }
                }
            }
        }
        compose.waitFor("two cards of dots") {
            compose.onAllNodes(
                hasTestTag("widget-dots"),
                useUnmergedTree = true
            ).fetchSemanticsNodes().size == 2
        }
        val (ltr, rtl) = compose.onAllNodes(hasTestTag("widget-dots"), useUnmergedTree = true)
            .let { listOf(it[0], it[1]) }.map { it.captureToImage().toPixelMap() }
        assertEquals(ltr.width, rtl.width)
        var differ = 0
        for (x in 0 until ltr.width) for (y in 0 until ltr.height) {
            val a = ltr[x, y]
            val b = rtl[ltr.width - 1 - x, y]
            if (abs(a.red - b.red) + abs(a.green - b.green) + abs(a.blue - b.blue) > 0.3f) differ++
        }
        assertTrue(
            "$differ of ${ltr.width * ltr.height} pixels differ from the drawing turned round",
            differ < ltr.width * ltr.height / 200
        )
    }

    /** At twice the font size a 2×1 card still has room for its dots: the value goes beside them, not over them. */
    @Test
    fun largeTextLeavesRoomForTheDots() {
        val name = kept(
            "dots-large",
            WidgetSpec.Chart(
                WidgetBase(title = "Exercise"),
                List(35) { if (it % 3 == 0) 0f else 1f },
                style = "dots",
                value = "23",
                label = "days in a row"
            )
        )
        val source = WidgetSource.script(name)
        val known = scriptsOf(source)
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        LocalDensity.current.density,
                        fontScale = 2f
                    )
                ) {
                    Box(Modifier.width(190.dp)) {
                        SourceWidget(
                            PlacedWidget(
                                null,
                                source,
                                0L,
                                92,
                                0
                            ), 92.dp, null, known
                        )
                    }
                }
            }
        }
        val least = with(compose.density) { 12.dp.toPx() }
        // Seven days of at least 12 dp each, and as tall as one: the words give way, not the dots.
        compose.waitFor("no room for the dots at twice the font size") {
            compose.onAllNodes(hasTestTag("widget-dots"), useUnmergedTree = true)
                .fetchSemanticsNodes().singleOrNull()
                ?.let { it.size.height >= least && it.size.width >= 7 * least } == true
        }
    }

    /** Each look draws the dots where its chart goes: in a large card, and in a 2×1 one. */
    @Test
    fun everyLookDrawsTheDots() {
        val name = kept(
            "dots-looks",
            WidgetSpec.Chart(
                WidgetBase(title = "Exercise"),
                List(35) { if (it % 3 == 0) 0f else 1f },
                style = "dots",
                value = "23",
                label = "days in a row"
            )
        )
        val source = WidgetSource.script(name)
        val known = scriptsOf(source)
        val sizes = listOf(360.dp to 190.dp, 190.dp to 92.dp)
        compose.setContent {
            KolahalTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WidgetLook.entries.forEachIndexed { i, look ->
                        sizes.forEachIndexed { j, (width, height) ->
                            Box(Modifier.width(width)) {
                                SourceWidget(
                                    PlacedWidget(
                                        null,
                                        source,
                                        0L,
                                        height.value.toInt(),
                                        i * sizes.size + j,
                                        look = look
                                    ), height, null, known
                                )
                            }
                        }
                    }
                }
            }
        }
        val cards = WidgetLook.entries.size * sizes.size
        compose.waitFor("not every look drew the dots") {
            compose.onAllNodes(hasTestTag("widget-dots"), useUnmergedTree = true)
                .fetchSemanticsNodes().size == cards
        }
    }

    /** A month of spending: a chart with no marks and no goal. */
    private val spending = WidgetSpec.Chart(
        WidgetBase(title = "Spending"),
        listOf(0f, 40f, 95f, 120f, 610f, 640f, 690f, 720f, 760f, 830f, 870f, 905f, 960f, 1010f, 1060f, 1100f, 1150f, 1240f),
        value = "1,240",
        label = "Spent in November",
    )
    private val goal = WidgetSpec.ChartGoal(1500f, "Budget")
    private val marks = listOf(WidgetSpec.ChartMark(5, "Rent"), WidgetSpec.ChartMark(15, "Trip"))

    /** Cards of these names, each [look] and [size] (width to height), one under the other; a row of them where [row] says. */
    private fun showCards(
        vararg cards: Triple<String, WidgetLook, Pair<Dp, Dp>>,
        row: Set<Int> = emptySet(),
        inView: Boolean = false
    ) {
        val known = scriptsOf(*cards.map { WidgetSource.script(it.first) }.toTypedArray())
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides inView) {
                Column {
                    var i = 0
                    while (i < cards.size) {
                        val group = if (i in row) listOf(i, i + 1) else listOf(i)
                        androidx.compose.foundation.layout.Row {
                            for (j in group) {
                                val (name, look, size) = cards[j]
                                Box(Modifier.width(size.first)) {
                                    SourceWidget(
                                        PlacedWidget(null, WidgetSource.script(name), 0L, size.second.value.toInt(), j, look = look),
                                        size.second, null, known
                                    )
                                }
                            }
                        }
                        i += group.size
                    }
                }
                }
            }
        }
        for ((name) in cards) compose.waitFor("$name's card isn't drawn") {
            compose.onAllNodes(hasTestTag("widget:$name")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** How many pixels differ between the cards of [a] and [b], which are the same size. */
    private fun pixelsApart(a: String, b: String): Int {
        val (pa, pb) = listOf(a, b).map { compose.onNode(hasTestTag("widget:$it")).captureToImage().toPixelMap() }
        assertEquals("$a and $b differ in size", pa.width to pa.height, pb.width to pb.height)
        var count = 0
        for (x in 0 until pa.width) for (y in 0 until pa.height) {
            val p = pa[x, y]
            val q = pb[x, y]
            if (abs(p.red - q.red) + abs(p.green - q.green) + abs(p.blue - q.blue) > 0.1f) count++
        }
        return count
    }

    private fun drawsMore(a: String, b: String) {
        val apart = pixelsApart(a, b)
        assertTrue("$a draws nothing more than $b: $apart pixels apart", apart > 40)
    }

    private fun drawsTheSame(a: String, b: String) {
        val apart = pixelsApart(a, b)
        assertTrue("$a doesn't draw as $b: $apart pixels apart", apart == 0)
    }

    private val large = 360.dp to 190.dp
    private val wide = 360.dp to 92.dp
    private val small = 92.dp to 92.dp

    /**
     * A large card draws a chart's marks and goal with their labels: more than the chart without
     * them, and more than the same marks and goal without labels. A screen reader hears both.
     */
    @Test
    fun aLargeChartDrawsItsMarksAndGoalWithLabels() {
        val full = kept("marks-large", spending.copy(marks = marks, goal = goal))
        val plain = kept("marks-large-plain", spending)
        val bare = kept("marks-large-bare", spending.copy(marks = marks.map { it.copy(label = null) }, goal = goal.copy(label = null)))
        showCards(
            Triple(full, WidgetLook.PLAIN, large),
            Triple(plain, WidgetLook.PLAIN, large),
            Triple(bare, WidgetLook.PLAIN, large),
        )
        drawsMore(full, plain)
        drawsMore(bare, plain)
        drawsMore(full, bare)
        says(full, "Spending: 1,240, Spent in November, 18 values, from 0 to 1240, the latest 1240, Budget 1500; marked: Rent, point 5; Trip, point 15")
    }

    /**
     * A wide card has the rings and the goal's line without labels; a 1×1 card and a chart of dots
     * have neither. Each looks as the same chart without them where they are left out.
     */
    @Test
    fun wideDrawsRingsAndTheLineSmallAndDotsNeither() {
        val full = spending.copy(marks = marks, goal = goal)
        val bare = full.copy(marks = marks.map { it.copy(label = null) }, goal = goal.copy(label = null))
        val wideFull = kept("marks-wide", full)
        val widePlain = kept("marks-wide-plain", spending)
        val wideBare = kept("marks-wide-bare", bare)
        val smallFull = kept("marks-small", full)
        val smallPlain = kept("marks-small-plain", spending)
        val days = List(35) { if (it % 3 == 0) 0f else 1f }
        val dotsFull = kept("marks-dots", full.copy(style = "dots", points = days))
        val dotsPlain = kept("marks-dots-plain", spending.copy(style = "dots", points = days))
        showCards(
            Triple(wideFull, WidgetLook.PLAIN, wide),
            Triple(widePlain, WidgetLook.PLAIN, wide),
            Triple(wideBare, WidgetLook.PLAIN, wide),
            Triple(smallFull, WidgetLook.PLAIN, small),
            Triple(smallPlain, WidgetLook.PLAIN, small),
            Triple(dotsFull, WidgetLook.PLAIN, wide),
            Triple(dotsPlain, WidgetLook.PLAIN, wide),
            row = setOf(3),
        )
        drawsMore(wideFull, widePlain)
        // No labels at this size: the labels make no difference.
        drawsTheSame(wideFull, wideBare)
        drawsTheSame(smallFull, smallPlain)
        drawsTheSame(dotsFull, dotsPlain)
    }

    /** Bold's and Shape's pills have the goal's line across them, and no marks. */
    @Test
    fun boldAndShapeDrawTheGoalWithoutMarks() {
        val bars = spending.copy(style = "bars", points = listOf(42f, 18f, 65f, 30f, 80f, 44f, 31f), marks = listOf(WidgetSpec.ChartMark(3, "Rent")))
        val cards = listOf(WidgetLook.BOLD, WidgetLook.SHAPE).flatMap { look ->
            val id = look.name.lowercase()
            listOf(
                Triple(kept("goal-$id", bars.copy(goal = WidgetSpec.ChartGoal(60f, "Budget"))), look, wide),
                Triple(kept("goal-$id-plain", bars.copy(marks = emptyList())), look, wide),
                Triple(kept("goal-$id-only", bars.copy(marks = emptyList(), goal = WidgetSpec.ChartGoal(60f, "Budget"))), look, wide),
            )
        }
        showCards(*cards.toTypedArray())
        for ((full, plain, only) in cards.chunked(3)) {
            drawsMore(full.first, plain.first)
            drawsTheSame(full.first, only.first)
        }
    }

    /** Headlines with a picture on each row, as the mockup has them. */
    private fun headlines(vararg images: String?, avatars: Boolean = false) = WidgetSpec.Rows(
        WidgetBase(title = "Headlines"),
        listOf(
            WidgetSpec.Row("Rail line extension opens in spring", detail = "City desk · 4 min read", trailing = "09:40"),
            WidgetSpec.Row("Harbour market moves indoors", detail = "Local · 3 min read", trailing = "08:15"),
            WidgetSpec.Row("Library adds late hours", detail = "Education · 2 min read", trailing = "07:50"),
        ).mapIndexed { i, r -> r.copy(image = images.getOrNull(i)) },
        avatars = avatars,
    )

    /** A 4×2 card tall enough for the three headlines. */
    private val tall = 360.dp to 240.dp

    /** How many of [tag] [name]'s card draws: its rows' pictures, or what stands in for them. */
    private fun counted(name: String, tag: String) =
        compose.onAllNodes(inCard(name) and hasTestTag(tag), useUnmergedTree = true).fetchSemanticsNodes().size

    private fun drawsPictures(name: String, pictures: Int, standIns: Int = 0) =
        compose.waitFor("$name's card doesn't draw $pictures pictures and $standIns stand-ins: " +
                "${counted(name, RowPictures.TAG)} and ${counted(name, RowPictures.STAND_IN_TAG)}") {
            counted(name, RowPictures.TAG) == pictures && counted(name, RowPictures.STAND_IN_TAG) == standIns
        }

    /**
     * A 4×2 Plain list draws its rows' pictures, fetched while the page is in view; its words and
     * what a screen reader hears are the same as without them. A picture that can't be decoded has
     * the title's letter on the card color's container in its place, never a hole.
     */
    @Test
    fun aListDrawsItsRowsPictures() {
        val red = android.graphics.Color.rgb(200, 40, 40)
        val full = kept("pictures", headlines(downloaded(red), downloaded(red), downloaded(red)))
        val broken = kept("pictures-broken", headlines(downloaded(red), downloaded(red), downloaded(0, broken = true)))
        val none = kept("pictures-none", headlines())
        showCards(
            Triple(full, WidgetLook.PLAIN, tall),
            Triple(broken, WidgetLook.PLAIN, tall),
            Triple(none, WidgetLook.PLAIN, tall),
            inView = true,
        )
        drawsPictures(full, 3)
        drawsPictures(broken, 2, standIns = 1)
        drawsPictures(none, 0)
        compose.waitForIdle()
        // The broken one stays a letter on its container: still more than a row without a picture.
        drawsPictures(broken, 2, standIns = 1)
        drawsMore(full, none)
        drawsMore(broken, none)
        drawsMore(full, broken)
        // The picture is no item: the card says what it said without them.
        val words = "Headlines: Rail line extension opens in spring, City desk · 4 min read, 09:40, " +
                "Harbour market moves indoors, Local · 3 min read, 08:15, Library adds late hours, Education · 2 min read, 07:50"
        says(full, words)
        says(none, words)
    }

    /** With `avatars`, the same pictures are round: the corners differ, and nothing else does. */
    @Test
    fun avatarsAreRound() {
        val blue = android.graphics.Color.rgb(30, 60, 200)
        val images = arrayOf(downloaded(blue), downloaded(blue), downloaded(blue))
        val square = kept("avatars-square", headlines(*images))
        val round = kept("avatars-round", headlines(*images, avatars = true))
        showCards(Triple(square, WidgetLook.PLAIN, tall), Triple(round, WidgetLook.PLAIN, tall), inView = true)
        drawsPictures(square, 3)
        drawsPictures(round, 3)
        compose.waitForIdle()
        drawsMore(round, square)
    }

    /**
     * A row's app has that app's icon in the picture's place, as Usage draws an app; an app that
     * isn't installed has a picture's stand-in. The icon is no item: the card says the rows' words.
     */
    @Test
    fun aRowsAppDrawsItsIcon() {
        val apps = kept(
            "apps", WidgetSpec.Rows(
                WidgetBase(title = "Apps"),
                listOf(
                    WidgetSpec.Row("Kolahal", trailing = "1h 12m", app = context.packageName),
                    WidgetSpec.Row("Gone", trailing = "48m", app = "org.example.notinstalled"),
                    WidgetSpec.Row("Plain", trailing = "14m"),
                ),
            )
        )
        showCards(Triple(apps, WidgetLook.PLAIN, tall), inView = true)
        compose.waitFor(
            "apps' card doesn't draw one app icon and one stand-in: " +
                    "${counted(apps, RowPictures.APP_TAG)} and ${counted(apps, RowPictures.STAND_IN_TAG)}"
        ) { counted(apps, RowPictures.APP_TAG) == 1 && counted(apps, RowPictures.STAND_IN_TAG) == 1 }
        says(apps, "Apps: Kolahal, 1h 12m, Gone, 48m, Plain, 14m")
    }

    /** Out of view, nothing is fetched: a picture not yet in memory has its stand-in. */
    @Test
    fun outOfViewNothingIsFetched() {
        val name = kept("pictures-away", headlines(downloaded(android.graphics.Color.GREEN)))
        showCards(Triple(name, WidgetLook.PLAIN, large))
        drawsPictures(name, 0, standIns = 1)
    }

    /**
     * Every look draws pictures in a large card: Plain, Tonal, Split and Shape on each row that
     * fits, Bold on its first row only.
     */
    @Test
    fun everyLookDrawsPicturesInALargeCard() {
        val green = android.graphics.Color.rgb(40, 160, 80)
        val images = arrayOf(downloaded(green), downloaded(green), downloaded(green))
        val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.SPLIT, WidgetLook.SHAPE, WidgetLook.BOLD)
        val cards = looks.map { look -> Triple(kept("pictures-${look.id}", headlines(*images)), look, large) }
        showCards(*cards.toTypedArray(), inView = true)
        for ((name, look) in cards) {
            if (look == WidgetLook.BOLD) drawsPictures(name, 1)
            else compose.waitFor("$name draws no pictures") { counted(name, RowPictures.TAG) >= 2 }
        }
    }

    /**
     * A 1×1 or a wide list in [look] has no pictures: it draws as the same list without them. And a
     * large list without pictures draws as before: `avatars` alone changes nothing.
     */
    private fun noPicturesInSmallOrWide(look: WidgetLook) {
        val gold = android.graphics.Color.rgb(220, 170, 30)
        val images = arrayOf(downloaded(gold), downloaded(gold), downloaded(gold))
        val id = look.id
        val pairs = listOf(
            Triple(kept("nopics-$id-small", headlines(*images, avatars = true)), kept("nopics-$id-small-plain", headlines()), small),
            Triple(kept("nopics-$id-wide", headlines(*images, avatars = true)), kept("nopics-$id-wide-plain", headlines()), wide),
            Triple(kept("nopics-$id-avatars", headlines(avatars = true)), kept("nopics-$id-large", headlines()), large),
        )
        showCards(
            *pairs.flatMap { (with, without, size) -> listOf(Triple(with, look, size), Triple(without, look, size)) }.toTypedArray(),
            row = setOf(0),
            inView = true,
        )
        compose.waitForIdle()
        for ((with, without) in pairs) {
            assertEquals(with, 0, counted(with, RowPictures.TAG) + counted(with, RowPictures.STAND_IN_TAG))
            drawsTheSame(with, without)
        }
    }

    @Test
    fun noPicturesInSmallOrWidePlain() = noPicturesInSmallOrWide(WidgetLook.PLAIN)

    @Test
    fun noPicturesInSmallOrWideTonal() = noPicturesInSmallOrWide(WidgetLook.TONAL)

    @Test
    fun noPicturesInSmallOrWideBold() = noPicturesInSmallOrWide(WidgetLook.BOLD)

    @Test
    fun noPicturesInSmallOrWideSplit() = noPicturesInSmallOrWide(WidgetLook.SPLIT)

    @Test
    fun noPicturesInSmallOrWideShape() = noPicturesInSmallOrWide(WidgetLook.SHAPE)

    /** A week of steps: a chart of one series. */
    private val steps = WidgetSpec.Chart(
        WidgetBase(title = "Steps"),
        listOf(6100f, 7400f, 5200f, 9100f, 8800f, 4300f, 8210f),
        value = "8,210",
        label = "Steps today",
        labels = listOf("Mon", "Sun"),
    )
    private val lastWeek = listOf(5800f, 6900f, 7000f, 6400f, 9600f, 5100f, 7700f)

    /** This week against the last: [steps] with two series, the first its own points. */
    private val twoWeeks = steps.copy(
        series = listOf(
            WidgetSpec.ChartSeries(steps.points, "This week"),
            WidgetSpec.ChartSeries(lastWeek, "Last week", StyledText.ColorRole.INFO),
        )
    )
    private val square = 170.dp to 170.dp
    private val twoWeeksSaid =
        "Steps: 8,210, Steps today, This week: 7 values, from 4300 to 9100, the latest 8210; Last week: 7 values, from 5100 to 9600, the latest 7700"

    /**
     * A large Plain card (4×2) draws both series, more than the first alone, with the legend at the
     * end of the label's line; a 2×2 has the legend in the label's place. A screen reader hears the
     * label and each series.
     */
    @Test
    fun aLargeChartDrawsEachSeriesWithALegend() {
        val both = kept("series-large", twoWeeks)
        val one = kept("series-large-one", steps)
        val bars = kept("series-square", twoWeeks.copy(style = "bars"))
        showCards(
            Triple(both, WidgetLook.PLAIN, large),
            Triple(one, WidgetLook.PLAIN, large),
            Triple(bars, WidgetLook.PLAIN, square),
        )
        drawsMore(both, one)
        draws(both, "8,210", "Steps today", "This week", "Last week")
        assertFalse("${texts(one)}", texts(one).any { it == "This week" || it == "Last week" })
        says(both, twoWeeksSaid)
        // On a 2×2 the legend takes the label's line, and the label is still said.
        draws(bars, "8,210", "This week", "Last week")
        assertFalse("${texts(bars)}", "Steps today" in texts(bars))
        says(bars, twoWeeksSaid)
    }

    /**
     * Each card a chart of two series and the same chart of its first alone, in [looks] (look, size,
     * a name), a pair a row where [row] says: each pair must look the same, with no legend.
     */
    private fun drawsTheFirstOnly(vararg looks: Triple<WidgetLook, Pair<Dp, Dp>, String>, row: Set<Int> = emptySet()) {
        val cards = looks.toList().flatMap { (look, size, id) ->
            listOf(
                Triple(kept("series-$id", twoWeeks), look, size),
                Triple(kept("series-$id-one", steps), look, size),
            )
        }
        showCards(*cards.toTypedArray(), row = row)
        for ((both, one) in cards.chunked(2)) {
            drawsTheSame(both.first, one.first)
            assertFalse("${texts(both.first)}", texts(both.first).any { it == "This week" || it == "Last week" })
        }
    }

    /** A 1×1 card, and Bold and Shape, draw the first series only, without a legend: as the chart of its points alone. */
    @Test
    fun smallBoldAndShapeDrawTheFirstSeriesOnly() = drawsTheFirstOnly(
        Triple(WidgetLook.PLAIN, small, "plain-small"),
        Triple(WidgetLook.BOLD, small, "bold-small"),
        Triple(WidgetLook.BOLD, wide, "bold-wide"),
        Triple(WidgetLook.SHAPE, wide, "shape-wide"),
        row = setOf(0, 2),
    )

    /** A large Bold card draws the first series only too: its pills hold one number a point. */
    @Test
    fun largeBoldDrawsTheFirstSeriesOnly() = drawsTheFirstOnly(Triple(WidgetLook.BOLD, large, "bold-large"))

    /** A wide card (4×1) draws both lines, more than the first alone, and has no room for a legend. */
    @Test
    fun aWideChartDrawsBothLinesWithoutALegend() {
        val both = kept("series-wide", twoWeeks)
        val one = kept("series-wide-one", steps)
        showCards(Triple(both, WidgetLook.PLAIN, wide), Triple(one, WidgetLook.PLAIN, wide))
        drawsMore(both, one)
        draws(both, "8,210", "Steps today")
        assertFalse("${texts(both)}", texts(both).any { it == "This week" || it == "Last week" })
    }

    /**
     * A chart without series is today's chart: its first series draws exactly as before. A second
     * series with no points draws nothing, so on a wide card (no legend) the chart is the chart of
     * the first alone, in Plain, Tonal and Split.
     */
    @Test
    fun withoutSeriesTheChartIsAsBefore() {
        val empty = steps.copy(
            series = listOf(WidgetSpec.ChartSeries(steps.points, "This week"), WidgetSpec.ChartSeries(emptyList(), "Last week"))
        )
        val cards = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.SPLIT).flatMap { look ->
            val id = look.name.lowercase()
            listOf(
                Triple(kept("series-empty-$id", empty), look, wide),
                Triple(kept("series-none-$id", steps), look, wide),
            )
        }
        showCards(*cards.toTypedArray())
        for ((withEmpty, none) in cards.chunked(2)) drawsTheSame(withEmpty.first, none.first)
        // Stored and read back, a chart without series has none.
        assertEquals(steps, WidgetJson.decode(WidgetJson.encode(steps)))
    }

    /** `countdown`: the days to the moment, its own words on the day, and the days since. */
    @Test
    fun aCountdownCountsTheDays() {
        val now = System.currentTimeMillis() / 1000
        val day = 86_400L
        val trip = kept(
            "countdown",
            WidgetSpec.Countdown(
                WidgetBase(title = "Trip"),
                to = now + 3 * day + 3_600,
                label = "to Goa",
                style = "days"
            )
        )
        val reached = kept(
            "countdown-reached",
            WidgetSpec.Countdown(WidgetBase(title = "Launch"), to = now - 1, reached = "Lift-off")
        )
        val past = kept(
            "countdown-past",
            WidgetSpec.Countdown(
                WidgetBase(title = "Since"),
                to = now - 5 * day - 3_600,
                label = "the move"
            )
        )
        show(trip, reached, past)
        // The number and its unit are two texts: the number big, the unit small.
        draws(trip, "3", "days", "To Goa")
        says(trip, "Trip: 3 days, To Goa")
        draws(reached, "Launch", "Lift-off")
        says(reached, "Launch: Lift-off")
        draws(past, "5", "days ago", "The move")
        says(past, "Since: 5 days ago, The move")
    }

    /** A widget that was cleared, or whose run showed nothing, says so. One that no run has filled yet says nothing: it loads. */
    @Test
    fun withNothingKeptItSaysSo() {
        val cleared = kept("cleared", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        WidgetStates.clear(context, cleared)
        WidgetStates.announce(context, cleared)
        val ran = name("ran")
        WidgetStates.ran(context, ran, null)
        WidgetStates.announce(context, ran)
        val new = name("new")
        show(cleared, ran, new)
        // Without content the card has the script's name: the title was part of what it showed.
        draws(cleared, cleared, "Nothing to show")
        says(cleared, "$cleared: Nothing to show")
        draws(ran, ran, "Nothing to show")
        says(ran, "$ran: Nothing to show")
        says(new, "$new: loading")
        // The card's name alone while it loads.
        assertEquals(listOf(new), texts(new))
    }

    /** Content that can't be read, and a built-in widget this version doesn't know, say "Widget unavailable". */
    @Test
    fun whatCantBeReadIsUnavailable() {
        // Set just now, as `widget.show` leaves it, and then not what Kolahal reads: another kind, another format.
        val broken = kept("broken", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        KvStore(context, Stores.WIDGET).set(broken, "{\"v\":1,\"kind\":\"gauge\",\"value\":\"24\"}")
        val newer = kept("newer", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        KvStore(context, Stores.WIDGET).set(newer, "{\"v\":2,\"kind\":\"stat\",\"value\":\"24\"}")
        showSources(
            WidgetSource.script(broken),
            WidgetSource.script(newer),
            WidgetSource.BUILTIN + "wcard-nosuch"
        )
        for (name in listOf(broken, newer)) {
            draws(name, name, "Widget unavailable")
            says(name, "$name: ${WidgetWords.UNAVAILABLE}")
        }
        for (what in listOf("wcard-nosuch")) {
            val card =
                hasContentDescription("$what: ${WidgetWords.UNAVAILABLE}") and hasAnyAncestor(
                    hasTestTag("widget-card")
                )
            compose.onNode(card).assert(hasText(what) and hasText("Widget unavailable"))
        }
    }

    /** Content older than an hour, or than its own `staleAfter`, has its age as the footer. */
    @Test
    fun oldContentSaysItsAge() {
        val old = kept("old", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        setAgo(old, 125)
        val quick =
            kept("quick", WidgetSpec.Stat(WidgetBase(title = "Score", staleAfter = 60), "136/8"))
        setAgo(quick, 5)
        val current = kept("current", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        setAgo(current, 40)
        show(old, quick, current)
        draws(old, "Weather", "24", "Updated 2 h ago")
        says(old, "Weather: 24. Updated 2 hours ago")
        draws(quick, "Score", "136/8", "Updated 5 min ago")
        says(quick, "Score: 136/8. Updated 5 minutes ago")
        draws(current, "Weather", "24")
        says(current, "Weather: 24")
        // The value, and the title as its label, as it has none: no age.
        assertEquals(listOf("24", "Weather"), texts(current))
    }

    /** After a run that failed, the footer says when. What the widget showed stays; with nothing kept, the card has the error's first line. */
    @Test
    fun aFailedRunSaysWhen() {
        val failed = kept("failed", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        WidgetStates.ran(context, failed, "wcard-failed: no network")
        WidgetStates.announce(context, failed)
        val empty = name("failed-empty")
        WidgetStates.ran(context, empty, "\n  wcard-failed-empty: no network  \nstack traceback: …")
        WidgetStates.announce(context, empty)
        show(failed, empty)
        val at = hhmm(WidgetStates.read(context, failed).triedAt)
        draws(failed, "Weather", "24", "Failed $at")
        says(failed, "Weather: 24. Failed at $at")
        val emptyAt = hhmm(WidgetStates.read(context, empty).triedAt)
        draws(empty, empty, "wcard-failed-empty: no network", "Failed $emptyAt")
        says(empty, "$empty: wcard-failed-empty: no network. Failed at $emptyAt")
    }

    /** What a card asks for, in the order asked. */
    private class Asked : WidgetCardActions {
        val all = CopyOnWriteArrayList<String>()
        override fun refresh(widget: String) {
            all += "refresh $widget"
        }

        override fun tap(widget: String, tap: WidgetTap) {
            all += "tap $widget ${tap.args ?: tap.url}"
        }

        override fun longPress() {
            all += "arrange"
        }

        override fun openBattery() {
            all += "battery"
        }

        override fun openScripts() {
            all += "scripts"
        }
    }

    /** On the widgets page a tap on the card is its `tap`, a row's tap is the row's own, and a long-press on either arranges. */
    @Test
    fun tapsGoToTheCardsActions() {
        val asked = Asked()
        val news = kept(
            "taps",
            WidgetSpec.Rows(
                WidgetBase(title = "News", tap = WidgetTap(args = "more", label = "more news")),
                listOf(
                    WidgetSpec.Row(
                        "First",
                        tap = WidgetTap(url = "https://example.com/1", label = "open")
                    ), WidgetSpec.Row("Second")
                ),
            ),
        )
        val plain = kept("taps-plain", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        show(news, plain, actions = asked)
        draws(news, "First", "Second")
        draws(plain, "24")

        val row = inCard(news) and hasText("First") and hasClickLabel("open")
        val card = inCard(news) and hasClickLabel("more news")
        // The row is an item of its own inside the card.
        compose.onNode(card)
            .assert(hasText("Second") and hasContentDescription("News: First, Second"))
        compose.onNode(row).performClick()
        // Near its top edge the card has no row.
        compose.onNode(card).performTouchInput { click(Offset(centerX, 6.dp.toPx())) }
        compose.onNode(row).performTouchInput { longClick() }
        compose.onNode(card).performTouchInput { longClick(Offset(centerX, 6.dp.toPx())) }
        // Without a tap of its own, a tap on the card refreshes it.
        compose.onNode(inCard(plain) and hasClickLabel("refresh")).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "tap $news https://example.com/1",
                    "tap $news more",
                    "arrange",
                    "arrange",
                    "tap $plain null"
                ), asked.all.toList()
            )
        }
    }

    /**
     * Bold's list at 2×1: a tap on the title is the card's, not the first row's. The row is short
     * there, and Compose widens a tap target under 48 dp; it reached over the title, so a tap on
     * "Todos" ticked the first todo.
     */
    @Test
    fun aTapOnBoldsTitleIsNotTheFirstRows() {
        val asked = Asked()
        val todos = kept(
            "bold-title",
            WidgetSpec.Rows(
                WidgetBase(title = "Todos"),
                listOf(
                    WidgetSpec.Row("Buy milk", tap = WidgetTap(args = "tick 1"), done = false),
                    WidgetSpec.Row("Call Lisbon", tap = WidgetTap(args = "tick 2"), done = false),
                ),
            ),
        )
        val known = scriptsOf(WidgetSource.script(todos))
        compose.setContent {
            KolahalTheme {
                // 2×1 on a phone: two cells wide, one tall.
                Box(Modifier.width(260.dp)) {
                    SourceWidget(
                        PlacedWidget(null, WidgetSource.script(todos), 0L, 100, 0, look = WidgetLook.BOLD),
                        100.dp, asked, known
                    )
                }
            }
        }
        draws(todos, "Todos", "Buy milk")
        compose.onAllNodes(inCard(todos) and hasText("Todos"), useUnmergedTree = true)[0]
            .performTouchInput { click(center) }
        compose.runOnIdle {
            assertFalse("a tap on the title ticked the first todo: ${asked.all}", "tap $todos tick 1" in asked.all)
        }
        compose.onAllNodes(inCard(todos) and hasText("Buy milk"), useUnmergedTree = true)[0]
            .performTouchInput { click(center) }
        compose.runOnIdle { assertTrue("the row's own tap is lost: ${asked.all}", "tap $todos tick 1" in asked.all) }
    }

    /**
     * Last updated on: a versus card at 4×1 says when its content was set in each of its looks, inside
     * the card, with the score and both names still there, and a screen reader hears it last. A
     * current card with it off has no line. At 1×1 the line is left out, and still said.
     */
    @Test
    fun lastUpdatedShowsOnAVersusCardAt4x1() {
        val match = WidgetSpec.Versus(
            WidgetBase(title = "League"),
            listOf(WidgetSpec.Side("Harbor", value = 58f, text = "58%"), WidgetSpec.Side("Ridge", value = 42f, text = "42%")),
            score = "2–1",
            line = "54' Goal",
            badge = "67'",
        )
        val looks = WidgetLook.offeredFor(WidgetKind.VERSUS)
        val cards = looks.map { look -> kept("upd-${look.id}", match).also { setAgo(it, 3) } to look }
        val off = kept("upd-off", match).also { setAgo(it, 3) }
        val tiny = kept("upd-tiny", WidgetSpec.Stat(WidgetBase(title = "Air"), "42")).also { setAgo(it, 3) }
        fun placed(name: String, look: WidgetLook, on: Boolean, height: Int) = PlacedWidget(
            null, WidgetSource.script(name), 0L, height, 0, look = look,
            shown = if (on) setOf(WidgetParts.UPDATED) else emptySet()
        )
        val known = scriptsOf(*(cards.map { it.first } + off + tiny).map(WidgetSource::script).toTypedArray())
        compose.setContent {
            KolahalTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    cards.forEach { (name, look) ->
                        Box(Modifier.width(380.dp)) { SourceWidget(placed(name, look, on = true, 94), 94.dp, null, known) }
                    }
                    Box(Modifier.width(380.dp)) { SourceWidget(placed(off, WidgetLook.PLAIN, on = false, 94), 94.dp, null, known) }
                    Box(Modifier.width(94.dp)) { SourceWidget(placed(tiny, WidgetLook.PLAIN, on = true, 94), 94.dp, null, known) }
                }
            }
        }
        for ((name, look) in cards) {
            draws(name, "2", "1", "Harbor", "Ridge", "Updated 3 min ago")
            val card = compose.onNode(hasTestTag("widget:$name")).fetchSemanticsNode().boundsInRoot
            val line = compose.onNode(inCard(name) and hasTestTag(FOOTER_TAG), useUnmergedTree = true)
                .fetchSemanticsNode().boundsInRoot
            assertTrue("${look.id}: the line is outside the card", card.contains(line.topLeft) && card.contains(line.bottomRight))
            for (word in listOf("2", "1", "Harbor", "Ridge")) {
                val b = compose.onNode(inCard(name) and hasText(word), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                assertTrue("${look.id}: $word is cut", card.contains(b.topLeft) && b.bottom <= card.bottom)
                assertFalse("${look.id}: the line is over $word", b.overlaps(line))
            }
            compose.onNode(inCard(name) and hasDescription)
                .assert(SemanticsMatcher("ends with the age") {
                    it.config.getOrNull(SemanticsProperties.ContentDescription)?.singleOrNull()?.endsWith(". Updated 3 minutes ago") == true
                })
        }
        draws(off, "2", "1", "Harbor")
        assertFalse(texts(off).any { it.startsWith("Updated") })
        draws(tiny, "42")
        assertFalse(texts(tiny).any { it.startsWith("Updated") })
        says(tiny, "Air: 42. Updated 3 minutes ago")
    }

    /**
     * Every build has the Material Symbols font: a script's `icon` may
     * name any of its icons, outline or `.fill`, drawn as a built-in icon is. A built-in name keeps
     * its drawable, and a misspelt name is still an error.
     */
    @Test
    fun materialSymbolsAreDrawn() {
        assertTrue("the font's names are read", MaterialSymbols.isName("rocket_launch"))
        fun parsed(icon: String) = runCatching {
            WidgetParser.parse(mapOf("value" to "1", "icon" to icon), WidgetKind.STAT, { it }, { it }).base.icon
        }
        assertEquals("rocket_launch", parsed("rocket_launch").getOrThrow())
        assertEquals("rocket_launch.fill", parsed("rocket_launch.fill").getOrThrow())
        for (typo in listOf("rockett", "rocket_lanch", "rocket_launch.fil"))
            assertTrue(typo, parsed(typo).exceptionOrNull()?.message.orEmpty().contains("is no icon name"))

        val icons = listOf("rocket_launch", "rocket_launch.fill", "home")
        val cards = icons.map { kept("symbol-${it.replace('.', '-')}", WidgetSpec.Stat(WidgetBase(title = "Launch", icon = it), "3")) }
        val known = scriptsOf(*cards.map(WidgetSource::script).toTypedArray())
        compose.setContent {
            KolahalTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    cards.forEach { name ->
                        Box(Modifier.width(320.dp)) {
                            SourceWidget(
                                PlacedWidget(null, WidgetSource.script(name), 0L, 200, 0, look = WidgetLook.BOLD),
                                200.dp, null, known
                            )
                        }
                    }
                }
            }
        }
        /** How many pixels of [icon]'s glyph in [name]'s card differ from its corner: the glyph's ink. */
        fun ink(name: String, icon: String): Int {
            val pixels = compose.onNode(inCard(name) and hasTestTag("$SYMBOL_TAG $icon"), useUnmergedTree = true)
                .captureToImage().toPixelMap()
            val bg = pixels[0, 0]
            var count = 0
            for (x in 0 until pixels.width) for (y in 0 until pixels.height) {
                val p = pixels[x, y]
                if (abs(p.red - bg.red) + abs(p.green - bg.green) + abs(p.blue - bg.blue) > 0.3f) count++
            }
            return count
        }
        val (outline, filled, home) = cards
        draws(outline, "3")
        // Bold's badge draws the icon: the font's in place of a drawable.
        for ((name, icon) in listOf(outline to "rocket_launch", filled to "rocket_launch.fill"))
            compose.waitFor("$name's card has no glyph of $icon") {
                compose.onAllNodes(inCard(name) and hasTestTag("$SYMBOL_TAG $icon"), useUnmergedTree = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
        // The font is read off the main thread: the glyph shows once it is.
        com.mtwabpin.kolahal.waitUntil("the outline rocket isn't drawn") { runCatching { ink(outline, "rocket_launch") > 20 }.getOrDefault(false) }
        com.mtwabpin.kolahal.waitUntil("the filled rocket isn't drawn") { runCatching { ink(filled, "rocket_launch.fill") > 20 }.getOrDefault(false) }
        assertTrue(
            "the filled rocket has more ink than the outline",
            ink(filled, "rocket_launch.fill") > ink(outline, "rocket_launch")
        )
        // The glyph's box is the built-in icon's: square, the size WidgetIconText is given.
        val size = compose.onNode(inCard(outline) and hasTestTag("$SYMBOL_TAG rocket_launch"), useUnmergedTree = true)
            .fetchSemanticsNode().size
        assertEquals(size.width, size.height)
        // A built-in name is the drawable, not the font's.
        draws(home, "3")
        compose.onAllNodes(inCard(home) and hasTestTag("$SYMBOL_TAG home"), useUnmergedTree = true).assertCountEquals(0)
    }

    /** While the widgets page is in view, a card whose content is old asks for one run. Current content asks for none. */
    @Test
    fun inViewOldContentAsksForOneRun() {
        val asked = Asked()
        val old = kept("due", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        setAgo(old, 125)
        val current = kept("not-due", WidgetSpec.Stat(WidgetBase(title = "Weather"), "25"))
        show(old, current, actions = asked, inView = true)
        draws(old, "24", "Updated 2 h ago")
        draws(current, "25")
        compose.waitFor("the old card asked for no run") { asked.all.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("refresh $old"), asked.all.toList())
        assertFalse(asked.all.any { it.endsWith(current) })
    }

    /**
     * `refresh` runs only for a card on screen. The page scrolls: a card below the fold waits, and
     * runs as soon as it is scrolled into view, since its time has passed.
     */
    @Test
    fun aCardBelowTheFoldWaitsForItsRefresh() {
        val asked = Asked()
        val top = kept("top", WidgetSpec.Stat(WidgetBase(refresh = 10), "1"))
        val below = kept("below", WidgetSpec.Stat(WidgetBase(refresh = 10), "2"))
        // Set a minute ago: not old, but its refresh time has passed.
        setAgo(top, 1)
        setAgo(below, 1)
        val feed = scriptsOf(WidgetSource.script(top), WidgetSource.script(below))
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
                    Column(Modifier
                        .verticalScroll(rememberScrollState())
                        .testTag("page")) {
                        listOf(top, below).forEachIndexed { i, name ->
                            OnScreenCard {
                                Box(Modifier.width(320.dp)) {
                                    SourceWidget(
                                        PlacedWidget(
                                            null,
                                            WidgetSource.script(name),
                                            0L,
                                            200,
                                            i
                                        ), 200.dp, asked, feed
                                    )
                                }
                            }
                            // Far more than a screen between them.
                            if (i == 0) Spacer(Modifier.height(4000.dp))
                        }
                    }
                }
            }
        }
        compose.waitFor("the card on screen asked for no run") { asked.all.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("refresh $top"), asked.all.toList())
        compose.onNode(hasTestTag("widget:$below")).performScrollTo()
        compose.waitFor("the card scrolled into view asked for no run") { "refresh $below" in asked.all }
    }

    /**
     * The page scrolls: a card below the fold asks for no run, also when its content is old or it
     * was never filled. Scrolled into view, it asks at once.
     */
    @Test
    fun aCardBelowTheFoldWaitsToBeFilled() {
        val asked = Asked()
        val top = kept("fold-top", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        val old = kept("fold-old", WidgetSpec.Stat(WidgetBase(title = "Weather"), "25"))
        setAgo(top, 125)
        setAgo(old, 125)
        // Nothing kept: never filled.
        val new = name("fold-new")
        val cards = listOf(top, old, new)
        val feed = scriptsOf(*cards.map(WidgetSource::script).toTypedArray())
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        cards.forEachIndexed { i, name ->
                            // Far more than a screen above each card but the first.
                            if (i > 0) Spacer(Modifier.height(4000.dp))
                            OnScreenCard {
                                Box(Modifier.width(320.dp)) {
                                    SourceWidget(
                                        PlacedWidget(
                                            null,
                                            WidgetSource.script(name),
                                            0L,
                                            200,
                                            i
                                        ), 200.dp, asked, feed
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.waitFor("the card on screen asked for no run") { asked.all.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("refresh $top"), asked.all.toList())
        compose.onNode(hasTestTag("widget:$old")).performScrollTo()
        compose.waitFor("the old card scrolled into view asked for no run") { "refresh $old" in asked.all }
        compose.waitForIdle()
        assertFalse(asked.all.toString(), "refresh $new" in asked.all)
        compose.onNode(hasTestTag("widget:$new")).performScrollTo()
        compose.waitFor("the empty card scrolled into view asked for no run") { "refresh $new" in asked.all }
    }

    /**
     * A switch that is off for the script stopped the last run. A tap that would run the script
     * again opens the Scripts screen, where the switch is. A link of the card's own still opens.
     */
    @Test
    fun aRunStoppedByASwitchLeadsToScripts() {
        val asked = Asked()
        val off = "internet is off for this plugin\nTap to allow it"
        val plain = kept("switch", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        val linked = kept(
            "switch-link",
            WidgetSpec.Stat(
                WidgetBase(
                    title = "Stars",
                    tap = WidgetTap(url = "https://example.com", label = "open the project")
                ),
                "9"
            )
        )
        val empty = name("switch-empty")
        for (n in listOf(plain, linked, empty)) {
            WidgetStates.ran(context, n, "$n: $off", switchOff = true)
            WidgetStates.announce(context, n)
        }
        // Another failure keeps the tap that refreshes.
        val failed = kept("switch-other", WidgetSpec.Stat(WidgetBase(title = "Weather"), "25"))
        WidgetStates.ran(context, failed, "$failed: no network")
        WidgetStates.announce(context, failed)
        show(plain, linked, empty, failed, actions = asked)
        draws(plain, "24")
        draws(linked, "9")
        draws(failed, "25")
        // The card still says what is off.
        draws(empty, "$empty: internet is off for this plugin")
        compose.onNode(inCard(plain) and hasClickLabel("open plugins")).performClick()
        compose.onNode(inCard(empty) and hasClickLabel("open plugins")).performClick()
        compose.onNode(inCard(linked) and hasClickLabel("open the project")).performClick()
        compose.onNode(inCard(failed) and hasClickLabel("refresh")).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf("scripts", "scripts", "tap $linked https://example.com", "tap $failed null"),
                asked.all.toList()
            )
        }
    }

    /**
     * A script can have several widgets on the page. Each card is one widget: it draws what is kept
     * under its own key (`name`, `name#2`), and asks for its own runs and taps by that key. Only
     * this gives a further widget its runs.
     */
    @Test
    fun eachWidgetOfAScriptHasItsOwnCard() {
        val asked = Asked()
        val first = kept("two", WidgetSpec.Stat(WidgetBase(), "London", label = "first"))

        // A further widget's key has its id after the script's name.
        fun further(id: String) =
            WidgetRef(first, id).key.also { names += it; WidgetStates.forget(context, it) }

        val second = further("2")
        val third = further("3")
        assertEquals("$first#2", second)
        store(
            second,
            WidgetSpec.Stat(
                WidgetBase(tap = WidgetTap(args = "go", label = "go on")),
                "Tokyo",
                label = "second"
            )
        )
        // The third has nothing kept: its card is the one that asks for a run.
        showSources(
            "script:$first",
            "script:$second",
            "script:$third",
            actions = asked,
            inView = true
        )

        draws(first, "London", "First")
        draws(second, "Tokyo", "Second")
        // With no title of its own, a card has its script's name. A further widget's has its id too.
        compose.waitFor("$first's card says ${said(first)}") { said(first).startsWith("$first: ") }
        compose.waitFor("$second's card says ${said(second, "go on")}") {
            said(
                second,
                "go on"
            ).startsWith("$first 2: ")
        }
        compose.onNode(hasTestTag("widget:$third")).assertExists()
        // The first widget's card does not draw the second one's content, and the other way round.
        assertFalse(texts(first).toString(), texts(first).contains("Tokyo"))
        assertFalse(texts(second).toString(), texts(second).contains("London"))

        compose.waitFor("the empty card asked for no run") { asked.all.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("refresh $third"), asked.all.toList())
        // A tap is for the card's own widget: the second's own action, and a refresh of the first.
        compose.onNode(inCard(second) and hasClickLabel("go on")).performClick()
        compose.onNode(inCard(first) and hasClickLabel("refresh")).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "refresh $third",
                    "tap $second go",
                    "tap $first null"
                ), asked.all.toList()
            )
        }
    }

    /** What the view model knows of these scripts, as the cards get it. */
    private fun feed(vararg scripts: WidgetScript) =
        WidgetFeed(MutableStateFlow(scripts.associateBy { it.name }))

    /** A feed where the script of each of [sources] is there, on, with a widget and no title. Built-in sources have none. */
    private fun scriptsOf(vararg sources: String) = feed(
        *sources.mapNotNull { WidgetSource.scriptRef(it)?.script }.distinct()
            .map {
                WidgetScript(
                    it,
                    null,
                    enabled = true,
                    widget = ScriptMeta.Widget(WidgetKind.STAT, WidgetSize.S2X1)
                )
            }.toTypedArray(),
    )

    /**
     * A card that knows its script from the view model says when the script can't fill it: it is
     * gone, it is off, or its code has no `@widget` line any more. Such a card asks for no run, also
     * in view. A tap on it opens the Scripts screen, or the Widgets screen when the script is gone.
     */
    @Test
    fun aCardSaysWhenItsScriptCantFillIt() {
        val asked = Asked()
        val stat = ScriptMeta.Widget(WidgetKind.STAT, WidgetSize.S2X1)
        val gone = name("gone")
        val off = name("off")
        val bare = name("bare")
        val there = kept("there", WidgetSpec.Stat(WidgetBase(title = "Weather"), "24"))
        setAgo(there, 125)
        val known = feed(
            WidgetScript(off, "Off one", enabled = false, widget = stat),
            WidgetScript(bare, null, enabled = true, widget = null),
            WidgetScript(there, "There", enabled = true, widget = stat),
        )
        show(gone, off, bare, there, actions = asked, inView = true, feed = known)
        draws(gone, gone, "Plugin removed")
        // Without content the card has the script's title.
        draws(off, "Off one", "Plugin is off")
        draws(bare, bare, "Plugin has no widget now")
        val scripts = hasClickLabel("open plugins")
        val arrange = hasClickLabel("arrange widgets")
        compose.onNode(inCard(gone) and arrange)
            .assert(hasContentDescription("$gone: Plugin removed"))
        compose.onNode(inCard(off) and scripts)
            .assert(hasContentDescription("Off one: Plugin is off"))
        compose.onNode(inCard(bare) and scripts)
            .assert(hasContentDescription("$bare: Plugin has no widget now"))

        // Only the card whose script can run asks, for its old content.
        draws(there, "Weather", "24", "Updated 2 h ago")
        compose.waitFor("the card with a script asked for no run") { asked.all.isNotEmpty() }
        compose.waitForIdle()
        assertEquals(listOf("refresh $there"), asked.all.toList())

        // Off: the Scripts screen switches it on. Gone: the Widgets screen removes the widget.
        compose.onNode(inCard(off) and scripts).performClick()
        compose.onNode(inCard(gone) and arrange).performClick()
        compose.runOnIdle {
            assertEquals(
                listOf("refresh $there", "scripts", "arrange"),
                asked.all.toList()
            )
        }
    }

    /** The card's own node on the widgets page: the one that takes the card's tap, with [label] for a screen reader. */
    private fun cardOf(name: String, label: String = "refresh") =
        inCard(name) and hasClickLabel(label)

    private fun isCheckbox(ticked: Boolean) =
        SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox) and
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    if (ticked) ToggleableState.On else ToggleableState.Off
                )

    /**
     * A row with `done` has a checkbox, ticked or not, as the description says. A tap on the row is
     * the row's tap. Kolahal doesn't tick the box itself: the script shows the new state. Only the
     * Todos card draws dots in the boxes' place (OwnWidgetsTest).
     */
    @Test
    fun aRowWithDoneHasACheckbox() {
        val asked = Asked()
        fun todos(milk: Boolean) = WidgetSpec.Rows(
            WidgetBase(title = "Todo"),
            listOf(
                WidgetSpec.Row(
                    "Buy milk",
                    done = milk,
                    tap = WidgetTap(args = "done 1", label = "mark as done")
                ),
                WidgetSpec.Row("Call mum", done = true, tap = WidgetTap(args = "undo 2")),
                WidgetSpec.Row("No box", tap = WidgetTap(args = "open 3")),
            ),
        )

        val todo = kept("done", todos(milk = false))
        // Tall enough for three rows: a row with a tap is 48 dp.
        show(todo, height = 280.dp, actions = asked)
        draws(todo, "Todo", "Buy milk", "Call mum", "No box")
        val milk = inCard(todo) and hasText("Buy milk")
        compose.onNode(milk and isCheckbox(ticked = false)).assertExists()
        compose.onNode(inCard(todo) and hasText("Call mum") and isCheckbox(ticked = true))
            .assertExists()
        // A row without `done` is no checkbox.
        compose.onAllNodes(inCard(todo) and SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState))
            .assertCountEquals(2)
        // A plugin's list keeps its checkboxes: only the Todos card has dots in their place (OwnWidgetsTest).
        compose.onAllNodes(inCard(todo) and hasTestTag(ROW_DOT_TAG), useUnmergedTree = true).assertCountEquals(0)
        // The card says each box's state.
        compose.onNode(cardOf(todo))
            .assertContentDescriptionEquals("Todo: Buy milk, not done, Call mum, done, No box")

        compose.onNode(milk and hasClickLabel("mark as done")).performClick()
        compose.runOnIdle { assertEquals(listOf("tap $todo done 1"), asked.all.toList()) }
        // The box is as the description says, until the script shows a new one.
        compose.onNode(milk and isCheckbox(ticked = false)).assertExists()
        store(todo, todos(milk = true))
        compose.waitFor("the row isn't ticked after the script showed it done") {
            compose.onAllNodes(milk and isCheckbox(ticked = true)).fetchSemanticsNodes()
                .isNotEmpty()
        }
    }

    /** Three buttons: one whose tap has its own words for a screen reader, one in a color, and one that opens a link. */
    private val timerButtons = WidgetSpec.Buttons(
        WidgetBase(title = "Timer"),
        listOf(
            WidgetSpec.Button("Start", WidgetTap(args = "start", label = "start the timer")),
            WidgetSpec.Button("Stop", WidgetTap(args = "stop 1"), color = StyledText.ColorRole.BAD),
            WidgetSpec.Button("Help", WidgetTap(url = "https://example.com/help")),
        ),
    )

    /**
     * `buttons`: each button with its label. A tap on a button is the button's own action. For a
     * screen reader each button is an item of its own, and the card names them.
     */
    @Test
    fun buttonsAreDrawnAndTapped() {
        val asked = Asked()
        val timer = kept("buttons", timerButtons)
        show(timer, actions = asked)
        draws(timer, "Start", "Stop", "Help")
        compose.onNode(cardOf(timer)).assertContentDescriptionEquals("Timer: Start, Stop, Help")
        compose.onNode(inCard(timer) and hasText("Start") and hasClickLabel("start the timer"))
            .performClick()
        compose.onNode(inCard(timer) and hasText("Stop") and hasClickAction()).performClick()
        compose.onNode(inCard(timer) and hasText("Help") and hasClickAction()).performClick()
        // A long-press on a button arranges, as one on the card does, and is no tap on the button.
        compose.onNode(inCard(timer) and hasText("Stop") and hasClickAction())
            .performTouchInput { longClick() }
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "tap $timer start",
                    "tap $timer stop 1",
                    "tap $timer https://example.com/help",
                    "arrange"
                ), asked.all.toList()
            )
        }
    }

    /** As the Widgets screen draws a `buttons` card, the buttons are there and take no taps. */
    @Test
    fun buttonsTakeNoTapsWhileArranging() {
        val timer = kept("buttons-still", timerButtons)
        show(timer)
        draws(timer, "Start", "Stop", "Help")
        compose.onAllNodes(inCard(timer) and hasClickAction() and isEnabled()).assertCountEquals(0)
    }

    /**
     * A button whose run takes a while says "working" and shows the sign until the run ends, in each
     * look, with an icon and without. The other button doesn't, nothing in the card moves, and a tap
     * on the working button still counts.
     */
    @Test
    fun aButtonShowsItsRunUntilItEnds() {
        val asked = Asked()
        val runs = TapRuns()
        val actions = object : WidgetCardActions by asked {
            override val going get() = runs.going
        }
        val start = WidgetTap(args = "start")
        val stop = WidgetTap(args = "stop")
        val spec = WidgetSpec.Buttons(
            WidgetBase(title = "Timer"),
            listOf(WidgetSpec.Button("Start", start, icon = "play"), WidgetSpec.Button("Stop", stop)),
        )
        val looks = listOf(WidgetLook.PLAIN, WidgetLook.TONAL, WidgetLook.SPLIT, WidgetLook.SHAPE)
        val cards = looks.associateWith { kept("working-${it.id}", spec) }
        val known = scriptsOf(*cards.values.map(WidgetSource::script).toTypedArray())
        compose.setContent {
            KolahalTheme {
                Column {
                    cards.forEach { (look, name) ->
                        Box(Modifier.width(320.dp)) {
                            SourceWidget(PlacedWidget(null, WidgetSource.script(name), 0L, 120, 0, look = look), 120.dp, actions, known)
                        }
                    }
                }
            }
        }
        val working = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "working")
        for ((look, name) in cards) {
            draws(name, "Start", "Stop")
            fun button(label: String) = inCard(name) and hasText(label) and hasClickAction()
            fun places() = listOf("Start", "Stop").map {
                compose.onNode(inCard(name) and hasText(it), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            }

            val before = places()
            for ((label, tap) in listOf("Start" to start, "Stop" to stop)) {
                val other = if (label == "Start") "Stop" else "Start"
                val item = TapRuns.Item(name, tap)
                runs.started(item)
                compose.waitForNode(button(label) and working)
                compose.onNode(button(other)).assert(!working)
                assertTrue("$look: no sign on $label", "…" in texts(name))
                assertEquals("$look: something moved for $label", before, places())
                val taps = asked.all.size
                compose.onNode(button(label)).performClick()
                compose.runOnIdle { assertEquals("$look: the tap on $label didn't count", taps + 1, asked.all.size) }
                runs.ended(item)
                compose.waitFor("$look: $label works on after its run") {
                    compose.onAllNodes(button(label) and !working).fetchSemanticsNodes().isNotEmpty()
                }
                assertFalse("$look: the sign stays on $label", "…" in texts(name))
            }
        }
    }

    /**
     * A run shows its steps on the card before it ends. The button that was tapped keeps the sign, also
     * once the run gave it another action, and a label without an icon isn't covered by it. The run's end
     * takes both away. A run that fails leaves the content from before it.
     */
    @Test
    fun aButtonShowsTheStepsOfItsRun() {
        val runs = TapRuns()
        val actions = object : WidgetCardActions by Asked() {
            override val going get() = runs.going
        }
        val connect = WidgetTap(args = "connect")
        fun vpn(label: String, args: String, icon: String?) = WidgetSpec.Buttons(
            WidgetBase(title = "VPN"),
            listOf(WidgetSpec.Button(label, WidgetTap(args = args), icon = icon), WidgetSpec.Button("Help", WidgetTap(args = "help")))
        )
        val working = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "working")
        val cards = mapOf("step-icon" to "lock", "step-plain" to null)
            .mapKeys { (suffix, icon) -> kept(suffix, vpn("Disconnected", "connect", icon)) }
        show(*cards.keys.toTypedArray(), height = 120.dp, actions = actions)
        for ((name, icon) in cards) {
            fun button(label: String) = inCard(name) and hasText(label) and hasClickAction()
            draws(name, "Disconnected", "Help")
            val item = TapRuns.Item(name, connect)
            runs.started(item)
            compose.waitForNode(button("Disconnected") and working)

            // The step's button has another action. It is still the one that works.
            WidgetStates.step(context, name, WidgetJson.encode(vpn("Connecting", "cancel", icon)), System.currentTimeMillis())
            compose.waitForNode(button("Connecting") and working)
            compose.onNode(button("Help")).assert(!working)
            fun place(text: String) =
                compose.onNode(inCard(name) and hasText(text), useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
            assertFalse("$name: the sign covers the label", place("…").overlaps(place("Connecting")))

            // The end, with the last word.
            WidgetStates.putEncoded(context, name, WidgetJson.encode(vpn("Connected", "disconnect", icon)))
            WidgetStates.ended(context, name)
            runs.ended(item)
            compose.waitForNode(button("Connected") and !working)

            // A run that fails after a step: the content from before it, and when it failed.
            WidgetStates.step(context, name, WidgetJson.encode(vpn("Closing", "cancel", icon)), System.currentTimeMillis())
            draws(name, "Closing")
            WidgetStates.ran(context, name, "$name: no answer")
            WidgetStates.ended(context, name)
            draws(name, "Connected")
            compose.onAllNodes(button("Closing")).assertCountEquals(0)
        }
    }

    /**
     * What a run shows on the way asks for no run, whatever `staleAfter` and `refresh` it has, and
     * leaves "Failed 10:42" until the run ends.
     */
    @Test
    fun aStepAsksForNoRunAndKeepsTheFailure() {
        val asked = Asked()
        val name = kept("step-quiet", WidgetSpec.Stat(WidgetBase(title = "VPN"), "Off"))
        val failed = System.currentTimeMillis() - 5 * 60_000
        KvStore(context, Stores.WIDGET_META).set(name, WidgetStates.encodeMeta(failed, failed, "$name: no answer"))
        WidgetStates.announce(context, name)
        show(name, actions = asked, inView = true)
        draws(name, "Off", "Failed ${hhmm(failed)}")
        val step = WidgetSpec.Stat(WidgetBase(title = "VPN", refresh = 10, staleAfter = 10), "Connecting")
        WidgetStates.step(context, name, WidgetJson.encode(step), System.currentTimeMillis())
        draws(name, "Connecting", "Failed ${hhmm(failed)}")
        compose.waitForIdle()
        assertEquals(emptyList<String>(), asked.all.toList())
    }

    /**
     * `toggles`: each switch with its label and the state the script reported. A tap hands the
     * switch's action on, and the switch says "working" until the script's run ends: the card's
     * stamp moves then, also when the run reports the same state as before. Kolahal never guesses
     * the new state.
     */
    @Test
    fun aSwitchWaitsForItsScript() {
        val asked = Asked()
        fun switches(dnd: Boolean, work: Boolean) = WidgetSpec.Toggles(
            WidgetBase(title = "Quick"),
            listOf(
                WidgetSpec.Toggle("Do Not Disturb", on = dnd, tap = WidgetTap(args = "dnd")),
                WidgetSpec.Toggle(
                    "Work",
                    on = work,
                    tap = WidgetTap(args = "work", label = "pause work")
                ),
                WidgetSpec.Toggle("Torch", on = false, tap = WidgetTap(args = "torch")),
            ),
        )

        val quick = kept("toggles", switches(dnd = false, work = true))
        show(quick, actions = asked)
        draws(quick, "Do Not Disturb", "Work", "Torch")
        fun switch(label: String) =
            inCard(quick) and hasText(label) and SemanticsMatcher.expectValue(
                SemanticsProperties.Role,
                Role.Switch
            )

        fun isOn(on: Boolean) = SemanticsMatcher.expectValue(
            SemanticsProperties.ToggleableState,
            if (on) ToggleableState.On else ToggleableState.Off
        )

        val working = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "working")
        fun waitsNoMore(label: String, on: Boolean) =
            compose.waitFor("$label isn't ${if (on) "on" else "off"} and done waiting") {
                compose.onAllNodes(switch(label) and isOn(on) and !working).fetchSemanticsNodes()
                    .isNotEmpty()
            }

        val dnd = switch("Do Not Disturb")
        val work = switch("Work")
        compose.onNode(dnd).assert(isOn(false) and !working)
        compose.onNode(work).assert(isOn(true) and !working and hasClickLabel("pause work"))
        // Each switch is an item of its own, and the card names them with their state.
        assertEquals("Quick: Do Not Disturb off, Work on, Torch off", said(quick))

        compose.onNode(dnd).performClick()
        compose.runOnIdle { assertEquals(listOf("tap $quick dnd"), asked.all.toList()) }
        // It waits, in the state it had. The other switch doesn't wait.
        compose.onNode(dnd).assert(working and isOn(false))
        compose.onNode(work).assert(!working)
        // A second tap while it waits starts nothing.
        compose.onNode(dnd).performClick()
        compose.runOnIdle { assertEquals(1, asked.all.size) }

        // What the run shows on the way is drawn, and the switch goes on waiting for its end.
        WidgetStates.step(context, quick, WidgetJson.encode(switches(dnd = true, work = true)), System.currentTimeMillis())
        compose.waitForNode(dnd and isOn(true))
        compose.onNode(dnd).assert(working)

        // The run ends with the state as it was: the change didn't work. The same description is
        // kept, only its time moves, and that is enough for the switch.
        store(quick, switches(dnd = false, work = true))
        waitsNoMore("Do Not Disturb", on = false)

        // The other switch, and a run that reports a new state.
        compose.onNode(work).performClick()
        compose.onNode(work).assert(working and isOn(true))
        store(quick, switches(dnd = false, work = false))
        waitsNoMore("Work", on = false)
        assertEquals("Quick: Do Not Disturb off, Work off, Torch off", said(quick))

        // A run whose end is noted for the card ends the wait too, also when it failed and showed
        // nothing new: the stamp is the later of the content's time and that run's. The card says
        // that it failed. (A tap's own run is noted so, and a run the widgets page asked for.)
        val torch = switch("Torch")
        compose.onNode(torch).performClick()
        compose.onNode(torch).assert(working and isOn(false))
        WidgetStates.ran(context, quick, "wcard-toggles: no torch")
        WidgetStates.announce(context, quick)
        waitsNoMore("Torch", on = false)
        draws(quick, "Failed ${hhmm(WidgetStates.read(context, quick).triedAt)}")
        compose.runOnIdle {
            assertEquals(
                listOf(
                    "tap $quick dnd",
                    "tap $quick work",
                    "tap $quick torch"
                ), asked.all.toList()
            )
        }
    }

    /** A second switch, tapped while the first one's run goes on, waits for its own run: the end of the first one isn't its. */
    @Test
    fun aSwitchWaitsForItsOwnRun() {
        val runs = TapRuns()
        val actions = object : WidgetCardActions by Asked() {
            override val going get() = runs.going
            override fun tap(widget: String, tap: WidgetTap) = runs.started(TapRuns.Item(widget, tap))
        }
        val tapA = WidgetTap(args = "a")
        val tapB = WidgetTap(args = "b")
        fun switches(a: Boolean, b: Boolean) = WidgetSpec.Toggles(
            WidgetBase(title = "Rooms"),
            listOf(WidgetSpec.Toggle("Hall", on = a, tap = tapA), WidgetSpec.Toggle("Attic", on = b, tap = tapB)),
        )

        val name = kept("toggles-two", switches(a = false, b = false))
        show(name, actions = actions)
        draws(name, "Hall", "Attic")
        val working = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "working")
        fun switch(label: String, on: Boolean) = inCard(name) and hasText(label) and
            SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, if (on) ToggleableState.On else ToggleableState.Off)

        compose.onNode(switch("Hall", on = false)).performClick()
        compose.onNode(switch("Attic", on = false)).performClick()
        compose.waitForNode(switch("Attic", on = false) and working)

        store(name, switches(a = true, b = false))
        runs.ended(TapRuns.Item(name, tapA))
        compose.waitForNode(switch("Hall", on = true))
        compose.waitForIdle()
        compose.onNode(switch("Attic", on = false)).assert(working)

        store(name, switches(a = true, b = true))
        runs.ended(TapRuns.Item(name, tapB))
        compose.waitForNode(switch("Attic", on = true) and !working)
    }

    /** What the card's own node says to a screen reader, once it says anything. */
    private fun said(name: String, label: String = "refresh"): String {
        fun now() = compose.onAllNodes(cardOf(name, label)).fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        compose.waitFor("$name's card says nothing") { now().isNotEmpty() }
        return now().single()
    }

    /** A time of day as Kolahal writes it: in 24-hour or 12-hour form, as its own setting says. */
    private val clock = DateTimeFormatter.ofPattern(
        TimeFormats.clock(Config.get(context)[Keys.CLOCK_24H]),
        Locale.getDefault()
    )

    /**
     * `clock`: each place with its name and its time there. Kolahal writes the time: no run of the
     * script is needed for it. A place without a label has the last part of its zone's name.
     */
    @Test
    fun aClockShowsTheTimeInEachPlace() {
        val asked = Asked()
        val world = kept(
            "clock",
            WidgetSpec.Clock(
                WidgetBase(title = "World"),
                listOf(
                    WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                    WidgetSpec.Zone("America/New_York"),
                    WidgetSpec.Zone("UTC")
                )
            ),
        )

        // The time in a zone, at this minute, the one before and the one after: the minute may turn
        // between the card's drawing and the check, either way round.
        fun times(zone: String) = listOf(-60L, 0L, 60L).map {
            Instant.now().plusSeconds(it).atZone(ZoneId.of(zone)).format(clock)
        }
        // Tall enough for a row for each place.
        show(world, height = 240.dp, actions = asked)
        draws(world, "Tokyo", "New York", "UTC")
        for (zone in listOf("Asia/Tokyo", "America/New_York", "UTC")) {
            assertTrue(
                "${texts(world)} has none of ${times(zone)}",
                texts(world).any { it in times(zone) })
        }
        // A screen reader hears each place with its time, in one item with the card.
        val heard = said(world)
        assertTrue(
            heard,
            heard.startsWith("World: ") && times("Asia/Tokyo").any { "Tokyo $it" in heard } && times(
                "UTC"
            ).any { "UTC $it" in heard })
        // The content has no tap of its own: a tap on the card refreshes it.
        compose.onNode(cardOf(world)).performClick()
        compose.runOnIdle { assertEquals(listOf("tap $world null"), asked.all.toList()) }
    }

    /**
     * A 4×2 clock: under each place its difference from the phone's time, and a strip of the day
     * for each place. A tap on a strip moves every place's time to that hour, and the line under the
     * strips then has the hour and a "Now" button that brings back now. A second tap on the line does that too.
     * None of these taps is the card's own. A screen reader hears each difference in whole words.
     */
    @Test
    fun aWideClockShowsDifferencesAndDayStrips() {
        val asked = Asked()
        val here = ZoneId.systemDefault()
        val zones = listOf(
            WidgetSpec.Zone(here.id, "Home"),
            WidgetSpec.Zone("Asia/Kathmandu"),
            WidgetSpec.Zone("America/New_York")
        )
        val world = kept("clock-strips", WidgetSpec.Clock(WidgetBase(title = "World"), zones))
        // A 4×2 card: two rows on a page 380 dp wide.
        show(world, width = 380.dp, height = 192.dp, actions = asked, inView = true)
        draws(world, "Home", "Kathmandu", "New York", "Here")
        // Each place's words, in the forms the card picks from: it writes the longest that fits whole.
        // The minute may turn between the drawing and the check, either way round.
        fun places(at: Long) = WidgetWords.zoneTimes(zones, at, here, clock)
        fun around(): List<List<WidgetWords.ZoneTime>> =
            listOf(-60_000L, 0L, 60_000L).map { places(System.currentTimeMillis() + it) }
        for (i in 1..2) {
            val forms = around().flatMap { WidgetWords.placeLines(it[i]) }
            assertTrue("${texts(world)} has none of $forms", texts(world).any { it in forms })
        }
        val heard = said(world)
        for (i in 1..2) {
            val words = around().map { WidgetWords.differenceSaid(it[i].ahead, it[i].here) }
            assertTrue("“$heard” has none of $words", words.any { ", $it" in heard })
        }
        assertTrue(heard, around().any { "Home ${it[0].time}, here" in heard })

        // A tap on the strips at an hour far from now: every place's time is at that hour of today here.
        val rtl =
            compose.activity.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val hour = ((java.time.LocalTime.now(here).hour + 12) % 24).coerceIn(1, 23)
        val strips =
            compose.onNode(inCard(world) and hasTestTag("clock-strips"), useUnmergedTree = true)

        fun tapHour() = strips.performTouchInput {
            click(
                Offset(
                    width * (if (rtl) 24 - hour else hour) / 24f,
                    height / 2f
                )
            )
        }

        fun timesAt(at: Long) = places(at).map { it.time }
        tapHour()
        val picked = WidgetWords.hourMoment(LocalDate.now(here), hour, here)
        draws(
            world,
            *timesAt(picked).toTypedArray(),
            "At ${Instant.ofEpochMilli(picked).atZone(here).format(clock)}",
            "Now"
        )
        // "Now" under the strips brings back now, and the button goes.
        fun backToNow() {
            compose.waitFor("$world's card still has its “Now” button") {
                compose.onAllNodes(
                    inCard(
                        world
                    ) and hasText("Now")
                ).fetchSemanticsNodes().isEmpty()
            }
            compose.waitFor("${texts(world)} isn't now") {
                around().any {
                    texts(world).containsAll(
                        it.map { p -> p.time })
                }
            }
        }
        compose.onNode(inCard(world) and hasText("Now") and hasClickAction()).performClick()
        backToNow()
        // A tap on the line where it stands brings back now too.
        tapHour()
        draws(world, *timesAt(picked).toTypedArray(), "Now")
        tapHour()
        backToNow()
        // The strips and the button took their taps: none of them ran the script.
        compose.runOnIdle {
            assertEquals(
                emptyList<String>(),
                asked.all.filter { it.startsWith("tap") })
        }
    }

    /**
     * A 4×2 clock on a page of a pager, in a page that scrolls: a sideways drag that starts on the
     * strips moves the line with the finger, hour by hour, and the page doesn't turn. A drag up the
     * strips scrolls the page, a long-press on them is the card's, and a sideways swipe beside the
     * strips still turns the page.
     */
    @Test
    fun aSidewaysDragOnTheStripsMovesTheLineNotThePage() {
        val asked = Asked()
        val here = ZoneId.systemDefault()
        val zones = listOf(
            WidgetSpec.Zone(here.id, "Home"),
            WidgetSpec.Zone("Asia/Kathmandu"),
            WidgetSpec.Zone("America/New_York")
        )
        val world = kept("clock-drag", WidgetSpec.Clock(WidgetBase(title = "World"), zones))
        val feed = scriptsOf(WidgetSource.script(world))
        val scroll = ScrollState(0)
        lateinit var pager: PagerState
        compose.setContent {
            KolahalTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
                    pager = rememberPagerState { 2 }
                    HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
                        if (page == 0) Column(
                            Modifier
                                .fillMaxSize()
                                .verticalScroll(scroll)
                        ) {
                            Box(Modifier.width(380.dp)) {
                                SourceWidget(
                                    PlacedWidget(null, WidgetSource.script(world), 0L, 192, 0),
                                    192.dp, asked, feed
                                )
                            }
                            Spacer(Modifier.height(3000.dp))
                        } else Box(Modifier.fillMaxSize())
                    }
                }
            }
        }
        draws(world, "Home", "Kathmandu", "New York")
        val rtl =
            compose.activity.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL
        val strips =
            compose.onNode(inCard(world) and hasTestTag("clock-strips"), useUnmergedTree = true)
        val today = LocalDate.now(here)
        fun at(hour: Int) =
            "At ${Instant.ofEpochMilli(WidgetWords.hourMoment(today, hour, here)).atZone(here).format(clock)}"

        fun times(hour: Int) =
            WidgetWords.zoneTimes(zones, WidgetWords.hourMoment(today, hour, here), here, clock)
                .map { it.time }

        // How the drag feels: the touch slop, and how far an hour is on the strip.
        strips.performTouchInput {
            android.util.Log.i(
                "ClockStrips",
                "slop ${viewConfiguration.touchSlop / density} dp, an hour ${width / 24f / density} dp of $width px"
            )
        }

        // A slow drag from 06:00 to 10:00 and on to 18:00, the finger held between: the line, the
        // hour and every place's time follow the finger.
        fun xAt(hour: Float, width: Int) = width * (if (rtl) 24 - hour else hour) / 24f
        strips.performTouchInput {
            down(Offset(xAt(6f, width), height / 2f))
            for (i in 1..40) moveTo(Offset(xAt(6f + 4f * i / 40, width), height / 2f))
        }
        draws(world, at(10), *times(10).toTypedArray())
        strips.performTouchInput {
            for (i in 1..80) moveTo(Offset(xAt(10f + 8f * i / 80, width), height / 2f))
            up()
        }
        // Lifting the finger keeps the hour, as a tap does, and the page didn't turn.
        draws(world, at(18), "Now", *times(18).toTypedArray())
        compose.runOnIdle {
            assertEquals(0, pager.currentPage)
            assertEquals(0f, pager.currentPageOffsetFraction)
            assertEquals(0, scroll.value)
        }
        // Right to left along the strips, the hours go back.
        strips.performTouchInput {
            swipe(
                Offset(xAt(18f, width), height / 2f),
                Offset(xAt(3f, width), height / 2f),
                600
            )
        }
        draws(world, at(3), *times(3).toTypedArray())

        // A drag up the strips scrolls the page, and picks nothing.
        strips.performTouchInput {
            swipe(Offset(centerX, height - 2f), Offset(centerX + 4f, 2f), 400)
        }
        compose.runOnIdle {
            assertTrue("the page didn't scroll", scroll.value > 0)
            assertEquals(0, pager.currentPage)
        }
        draws(world, at(3))
        compose.runOnIdle { scroll.dispatchRawDelta(-scroll.value.toFloat()) }

        // A long-press on the strips is the card's.
        strips.performTouchInput { longClick(Offset(xAt(12f, width), height / 2f)) }
        compose.runOnIdle { assertEquals(listOf("arrange"), asked.all.filter { it == "arrange" }) }
        draws(world, at(3))

        // A sideways swipe beside the strips, over the places' names, turns the page.
        compose.onNode(hasTestTag("widget:$world")).performTouchInput {
            val from = if (rtl) width * 0.6f else width * 0.4f
            val to = if (rtl) width * 0.98f else width * 0.02f
            swipe(Offset(from, centerY), Offset(to, centerY), 200)
        }
        compose.waitFor("a swipe beside the strips didn't turn the page") {
            pager.currentPage == 1
        }
        compose.runOnIdle {
            assertTrue(asked.all.toString(), asked.all.none { it.startsWith("tap") })
        }
    }

    /**
     * `agenda`: the events under "Today" and "Tomorrow", each with its time. Kolahal leaves out an
     * event that has ended and one past the description's `days`, with no run of the script. A tap
     * on an event is the event's own.
     */
    @Test
    fun anAgendaShowsItsEventsByDay() {
        val asked = Asked()
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        fun at(day: Long, hour: Int, minute: Int = 0) =
            today.plusDays(day).atTime(hour, minute).atZone(zone).toEpochSecond()

        val plans = kept(
            "agenda",
            WidgetSpec.Agenda(
                WidgetBase(title = "Plans"),
                listOf(
                    WidgetSpec.Event(
                        "Standup",
                        starts = at(1, 9, 30),
                        ends = at(1, 10),
                        tap = WidgetTap(args = "open 7", label = "open event")
                    ),
                    WidgetSpec.Event("Holiday", starts = at(0, 0), ends = at(1, 0), allDay = true),
                    WidgetSpec.Event("Ended", starts = at(-1, 10), ends = at(-1, 11)),
                    WidgetSpec.Event("Too far", starts = at(2, 12)),
                ),
                days = 2,
            ),
        )
        val quiet = kept(
            "agenda-empty",
            WidgetSpec.Agenda(
                WidgetBase(title = "Plans"),
                listOf(WidgetSpec.Event("Ended", starts = at(-1, 10), ends = at(-1, 11))),
                empty = "Nothing planned"
            )
        )
        // Tall enough for two days, each with its heading and an event.
        show(plans, quiet, height = 280.dp, actions = asked)
        val standup = today.plusDays(1).atTime(9, 30).format(clock)
        // The day headings are in capitals.
        draws(plans, "TODAY", "all day", "Holiday", "TOMORROW", standup, "Standup")
        assertEquals(emptyList<String>(), texts(plans).filter { it == "Ended" || it == "Too far" })
        assertEquals("Plans: Today, all day Holiday, Tomorrow, $standup Standup", said(plans))
        compose.onNode(inCard(plans) and hasText("Standup") and hasClickLabel("open event"))
            .performClick()
        compose.runOnIdle { assertEquals(listOf("tap $plans open 7"), asked.all.toList()) }
        // With every event over, it says its own words for that.
        draws(quiet, "Nothing planned")
        assertEquals("Plans: Nothing planned", said(quiet))
    }

    /**
     * `media`: the kind only Kolahal fills, so nothing is kept for it and the card is drawn here as
     * the Now playing widget draws it. The track and the artist with the app; three buttons hand
     * `prev`, `toggle` and `next` to the card's `onTap`; a tap beside them is the card's own.
     */
    @Test
    fun aMediaCardHasTheTrackAndThreeButtons() {
        val taps = CopyOnWriteArrayList<String>()
        val track = WidgetSpec.Media(
            WidgetBase(title = "Now playing"),
            title = "Blue in Green",
            artist = "Miles Davis",
            app = "Player",
            playing = true,
            position = 61_000,
            positionAt = System.currentTimeMillis(),
            speed = 0f,
            duration = 337_000,
        )
        compose.setContent {
            KolahalTheme {
                Box(Modifier.width(320.dp)) {
                    WidgetCard(
                        title = "Now playing",
                        height = 260.dp,
                        spec = track,
                        note = null,
                        description = "Now playing: Blue in Green",
                        modifier = Modifier.testTag("widget:media"),
                        onClick = { taps += "card" },
                        onClickLabel = "open Player",
                        onLongClick = { taps += "arrange" },
                        onTap = { taps += it.args.orEmpty() },
                    )
                }
            }
        }
        draws("media", "Blue in Green", "Miles Davis · Player", "1:01", "5:37")
        // It plays, so the middle button pauses.
        for (button in listOf(
            "Previous",
            "Pause",
            "Next"
        )) compose.onNode(inCard("media") and hasContentDescription(button) and hasClickAction())
            .performClick()
        compose.onAllNodes(inCard("media") and hasContentDescription("Play")).assertCountEquals(0)
        compose.onNode(cardOf("media", "open Player"))
            .performTouchInput { click(Offset(centerX, 6.dp.toPx())) }
        compose.runOnIdle { assertEquals(listOf("prev", "toggle", "next", "card"), taps.toList()) }
    }
}
