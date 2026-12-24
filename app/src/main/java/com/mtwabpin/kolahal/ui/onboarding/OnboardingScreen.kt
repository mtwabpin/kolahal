// LAST_UPDATED: [2026-12-24 Thu 20:27]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.core.content.edit
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.WorldClock
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.SwitchRow
import com.mtwabpin.kolahal.ui.WrapRow
import com.mtwabpin.kolahal.ui.bottomBarRoom
import com.mtwabpin.kolahal.ui.crossFade
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.narrowOut
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.scripts.STARTER_SETS
import com.mtwabpin.kolahal.ui.settings.StatusDot
import com.mtwabpin.kolahal.ui.settings.ThemeSwatches
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widenIn
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import com.mtwabpin.kolahal.ui.wordsAtStart
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.launch
import kotlin.math.abs

/** The tour's pages, in order. */
internal enum class TourPage { WELCOME, TYPING, QUICK, LOG, LOOK, KEYBOARD, SELECTOR, ACCESS, DONE }

/** The setup checks that the tour offers ([com.mtwabpin.kolahal.terminal.SetupCheck.fix]). Most people want these. */
internal val TOUR_CHECKS =
    listOf("home", "allow send-notifications", "allow read-notifications", "allow lock", "allow contacts")

/**
 * The tour (on first start, from `tour`, or from Settings → About → Tour).
 * - It explains how Kolahal works, one page at a time.
 * - On the way, it offers the first few settings and permissions, each with one tap.
 * - A page with settings shows a small home screen above them that follows each choice
 *   (TourPreviews.kt).
 * - Everything it sets is also in Settings. The other permissions are in the setup checklist.
 * - Its buttons are at the bottom, within reach of a thumb ([TourBar]): Back and Skip at the start
 *   (Skip alone on the first page, none on the last), Next at the end.
 */
@Composable
fun OnboardingScreen(vm: TerminalViewModel) {
    val pages = TourPage.entries
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    fun go(page: Int) = scope.launch { pager.animateScrollToPage(page) }
    PageBack(own = pager.currentPage > 0) { if (pager.currentPage > 0) go(pager.currentPage - 1) else vm.closeScreen() }

    // The app selector's page turns the selector on as the page starts to slide in, by Next or by a
    // swipe, the first time only (TourSelector).
    val context = LocalContext.current
    val target = pages[pager.targetPage]
    LaunchedEffect(target) {
        if (target != TourPage.SELECTOR) return@LaunchedEffect
        val prefs = Stores.LAUNCHER.open(context)
        if (TourSelector.turnsOn(prefs.getBoolean(TourSelector.SHOWN, false), vm.config[Keys.SELECTOR_RAIL])) {
            vm.setConfig(Keys.SELECTOR_RAIL, "on")
        }
        prefs.edit { putBoolean(TourSelector.SHOWN, true) }
    }

    GuiTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            // Room over the pages, with nothing in it.
            topBar = { Spacer(Modifier.fillMaxWidth().height(80.dp)) },
            bottomBar = {
                TourBar(
                    Modifier
                        .fillMaxWidth()
                        .bottomBarRoom(TOUR_MARGIN),
                    start = {
                        // Back, then Skip beside it; on the first page Skip has Back's place. No Skip on the last.
                        // Each fades and opens or closes its room as the page changes.
                        val enter = widenIn()
                        val exit = narrowOut()
                        Row(Modifier.wordsAtStart(), verticalAlignment = Alignment.CenterVertically) {
                            AnimatedVisibility(pager.currentPage > 0, enter = enter, exit = exit) {
                                TextButton(
                                    shapes = ButtonDefaults.shapes(),
                                    onClick = { go(pager.currentPage - 1) },
                                    modifier = Modifier.testTag("tour-back")
                                ) { Text("Back") }
                            }
                            AnimatedVisibility(!last, enter = enter, exit = exit) {
                                TextButton(
                                    shapes = ButtonDefaults.shapes(),
                                    onClick = vm::closeScreen,
                                    modifier = Modifier.testTag("tour-skip")
                                ) { Text("Skip") }
                            }
                        }
                    },
                    dots = { PageDots(pager.currentPage, pages.size) { pager.currentPage + pager.currentPageOffsetFraction } },
                    end = {
                        Button(
                            shapes = ButtonDefaults.shapes(),
                            onClick = { if (last) vm.closeScreen() else go(pager.currentPage + 1) },
                            modifier = Modifier.testTag("tour-next"),
                        ) {
                            // Next becomes Start on the last page: the words cross-fade and the button takes their width.
                            AnimatedContent(
                                if (last) "Start" else "Next",
                                transitionSpec = crossFade(resize = true),
                                label = "next",
                            ) { Text(it) }
                        }
                    },
                )
            },
        ) { padding ->
            // Pages change with Next and Back, and follow a sideways swipe. A preview's own gestures
            // come first: a swipe on a log line or along the app selector's strip is used up there, and
            // a row that scrolls sideways keeps what it has left over at its end ([keepsSideways]).
            // A swipe anywhere else turns the page.
            HorizontalPager(
                state = pager,
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .testTag("tour"),
            ) { page ->
                when (pages[page]) {
                    TourPage.WELCOME -> Welcome()
                    TourPage.TYPING -> Typing(vm)
                    TourPage.QUICK -> Quick(vm)
                    TourPage.LOG -> TheLog(vm)
                    TourPage.LOOK -> Look(vm)
                    TourPage.KEYBOARD -> Keyboard(vm)
                    TourPage.SELECTOR -> Selector(vm)
                    TourPage.ACCESS -> Access(vm)
                    TourPage.DONE -> Done(vm)
                }
            }
        }
    }
}

/** The sides of the tour's pages, and of the bar under them. */
private val TOUR_MARGIN = 24.dp

/**
 * The tour's bottom bar: [start] (Back and Skip) at the start, [end] (Next) at the end, and [dots]
 * in the middle of the screen, so they stay put from page to page. When Back and Skip are too wide
 * for that (a narrow screen, large text), the dots move along to just after them.
 */
@Composable
private fun TourBar(
    modifier: Modifier,
    start: @Composable () -> Unit,
    dots: @Composable () -> Unit,
    end: @Composable () -> Unit,
) {
    Layout(contents = listOf(start, dots, end), modifier = modifier) { (s, d, e), constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val width = constraints.maxWidth
        val next = e.first().measure(loose)
        val page = d.first().measure(loose)
        val left = s.first().measure(loose.copy(maxWidth = (width - next.width - page.width).coerceAtLeast(0)))
        val height = maxOf(left.height, page.height, next.height).coerceAtLeast(constraints.minHeight)
        layout(width, height) {
            val room = width - next.width - left.width - page.width
            val x = if (room < 0) left.width
            else ((width - page.width) / 2).coerceIn(left.width, left.width + room)
            left.placeRelative(0, (height - left.height) / 2)
            page.placeRelative(x, (height - page.height) / 2)
            next.placeRelative(width - next.width, (height - next.height) / 2)
        }
    }
}

/**
 * The page dots. The lit one follows the finger: [position] is where the pager is, between two pages
 * while it moves, and each dot grows and lights by how near it is, so nothing jumps halfway through a swipe.
 */
@Composable
private fun PageDots(current: Int, count: Int, position: () -> Float) {
    val lit = MaterialTheme.colorScheme.primary
    val unlit = MaterialTheme.colorScheme.outlineVariant
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics { contentDescription = "Page ${current + 1} of $count" },
    ) {
        repeat(count) { i ->
            Box(
                Modifier
                    .size(10.dp)
                    .drawBehind {
                        val on = (1f - abs(i - position())).coerceIn(0f, 1f)
                        drawCircle(lerp(unlit, lit, on), radius = lerp(4.dp, 5.dp, on).toPx())
                    }
            )
        }
    }
}

/**
 * One tour page: its [title], then its [preview], which stays in view, then the rest, which scrolls.
 * So a choice and the preview it changes are always on screen together.
 */
@Composable
private fun Page(
    title: String,
    preview: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = TOUR_MARGIN)
    ) {
        Text(
            title,
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier
                .padding(top = 8.dp, bottom = 12.dp)
                .semantics { if (title.isNotEmpty()) heading() }
        )
        if (preview != null) Column(verticalArrangement = Arrangement.spacedBy(6.dp)) { preview() }
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = if (preview != null) 8.dp else 0.dp, bottom = 16.dp),
            content = content,
        )
    }
}

@Composable
private fun Body(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** A setting's name and what it does, above its choices. */
@Composable
private fun Setting(title: String, detail: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            Text(
                detail,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        content()
    }
}

/** Shows `help` and other code in body text in the terminal's font and the accent color. */
private fun withCode(text: String) = buildAnnotatedString {
    text.split('`').forEachIndexed { i, part ->
        if (i % 2 == 1) withStyle(
            SpanStyle(
                fontFamily = FontFamily.Monospace,
                color = Term.prompt
            )
        ) { append(part) } else append(part)
    }
}

@Composable
private fun BodyCode(text: String) = Text(
    withCode(text),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

/** The choices of [key], shown by their labels. One tap sets the setting. */
@Composable
private fun Choices(vm: TerminalViewModel, key: ConfigKey<*>, choices: List<Pair<String, String>>) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    val value = remember(version, key) { vm.config.display(key) }
    val selected = choices.firstOrNull { it.second == value }?.first ?: ""
    ConnectedChoices(choices.map { it.first }, selected) { label ->
        vm.setConfig(
            key,
            choices.first { it.first == label }.second
        )
    }
}

/**
 * A switch for the on/off setting [key]: [title], and [help] under it. It follows the setting, and a tap changes it.
 * The row has no space at its sides, so it takes the page's own color: its words line up with the
 * other settings' titles, with no box drawn around them.
 */
@Composable
private fun ConfigSwitch(
    vm: TerminalViewModel,
    key: ConfigKey<Boolean>,
    title: String,
    help: String
) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    SwitchRow(title, help, remember(version, key) { vm.config[key] }, color = Color.Transparent) {
        vm.setConfig(
            key,
            if (it) "on" else "off"
        )
    }
}

@Composable
private fun Welcome() = Page("") {
    Text(
        "Kolahal",
        style = MaterialTheme.typography.displaySmall,
        modifier = Modifier
            .padding(top = 8.dp)
            .semantics { heading() }
    )
    Text("A home screen you type into.", style = MaterialTheme.typography.titleLarge)
    Body("Open apps, run commands and see what's happening on your phone, all from one line at the bottom of the screen. This tour takes a minute, and sets up a few things on the way: each page shows what a choice does as you make it.")
    val shape = RoundedCornerShape(16.dp)
    Column(
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Term.bg, shape)
            .border(1.dp, Term.dim.copy(alpha = 0.3f), shape)
            .padding(14.dp),
    ) {
        @Composable
        fun line(text: String, command: Boolean = false) = Text(
            buildAnnotatedString {
                if (command) withStyle(SpanStyle(color = Term.prompt)) { append("$ ") }
                append(text)
            },
            style = Term.text.copy(
                color = Term.fg,
                fontWeight = if (command) FontWeight.Bold else null
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
            softWrap = false,
        )
        line("date tokyo london", command = true)
        ClockSample()
        Spacer(Modifier.height(6.dp))
        line("todo add call the bank", command = true)
        line(" 1. [ ] call the bank")
        line("1 open")
    }
}

/** The places of the first page's sample, as `date tokyo london` finds them. By their ids: finding them by name sorts every zone first. */
private val SAMPLE_PLACES = listOf(WorldClock.Place("Tokyo", "Asia/Tokyo"), WorldClock.Place("London", "Europe/London"))

/** What `date tokyo london` answers at [now] in the zone [here], worked out as the command does ([WorldClock.line]). */
internal fun clockSample(now: Instant, here: ZoneId, clock24: Boolean, locale: Locale = Locale.getDefault()): List<WorldClock.Line> =
    SAMPLE_PLACES.map { WorldClock.line(it, now, here, clock24, locale) }

/**
 * The answer in the first page's sample ([clockSample]), by the phone's own clock, zone and 12 or 24 hours: each place, and
 * its time in a column after the names. A time with its day, when it is another day there, wraps in the column.
 */
@Composable
private fun ClockSample() {
    val now = rememberNow()
    val clock24 = rememberClock24()
    val lines = remember(now, clock24) { clockSample(now.first.toInstant(), ZoneId.systemDefault(), clock24) }
    val style = Term.text.copy(color = Term.fg)
    val measurer = rememberTextMeasurer()
    val names = with(LocalDensity.current) { lines.maxOf { measurer.measure(it.place, style, maxLines = 1).size.width }.toDp() }
    for (line in lines) Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Text(line.place, style = style, maxLines = 1, softWrap = false, modifier = Modifier.width(names))
        Text(line.detail, style = style, modifier = Modifier.weight(1f).testTag("tour-clock ${line.place}"))
    }
}

@Composable
private fun Typing(vm: TerminalViewModel) = Page("Type to open", preview = { TypingPreview(vm) }) {
    Setting(
        "Open without Enter",
        "Once only one match is left. Calls and other sensitive commands always require Enter."
    ) {
        Choices(vm, Keys.LAUNCH_INSTANT, listOf("Off" to "off", "Apps" to "apps", "All" to "all"))
    }
    Setting(
        "Suggestions",
        "A list above the prompt, the best one nearest your thumb, or a strip of chips."
    ) {
        Choices(vm, Keys.SUGGESTIONS_STYLE, listOf("List" to "list", "Chips" to "chips"))
    }
    BodyCode("Commands work as apps do: `help` lists them all, and `settings` opens Settings.")
}

@Composable
private fun Quick(vm: TerminalViewModel) = Page("Tap $ for quick actions", preview = { QuickPreview(vm) }) {
    BodyCode("The `$` at the start of the prompt opens quick actions: Settings, notifications, alarms, battery, network and more, the ones you use most nearest your thumb.")
}

@Composable
private fun TheLog(vm: TerminalViewModel) =
    Page("Everything goes in the log", preview = { LogTryPreview() }) {
        val version by vm.config.version.collectAsStateWithLifecycle()
        // The header is off at first. The swipe down names the header only once it is on (Make it yours,
        // or Settings → Header); the prompt has the swipe either way.
        val header = remember(version) { vm.config[Keys.HEADER_SHOW] }
        Body("Commands and their output, your notifications and your plugins' output: all in one log, the newest at the bottom.")
        val gestures = buildList {
            add(Triple(R.drawable.ic_search, "Type /word", "Searches the whole log"))
            add(Triple(R.drawable.ic_tune, "Pinch", "Makes the text bigger or smaller"))
            if (BuildConfig.LOCK_SERVICE) add(
                Triple(
                    R.drawable.ic_lock,
                    "Double-tap empty space",
                    "Locks the screen, once you allow it on the Permissions page"
                )
            )
            add(
                Triple(
                    R.drawable.ic_arrow_down,
                    if (header) "Swipe down on the header or the prompt" else "Swipe down on the prompt",
                    "Pulls down the notifications"
                )
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
            gestures.forEachIndexed { i, (icon, title, detail) ->
                SegmentedListItem(
                    shapes = segShapes(i, gestures.size),
                    colors = segColors(),
                    leadingContent = {
                        Icon(
                            painterResource(icon),
                            null,
                            Modifier.onFirstLine(),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    },
                    supportingContent = { Text(detail) },
                ) { Text(title) }
            }
        }
        BodyCode("The gestures can run any command: Settings → Gestures.")
    }

@Composable
private fun Look(vm: TerminalViewModel) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    Page("Make it yours", preview = { LookPreview(vm) }) {
        Setting("Theme", "Each has a dark and a light version, chosen by the phone's dark mode.") {
            val dark =
                isSystemInDarkTheme() || remember(version) { vm.config[Keys.THEME_ALWAYS_DARK] }
            // The row of themes scrolls sideways; at its end, the swipe stays with it.
            Box(Modifier.keepsSideways()) {
                ThemeSwatches(remember(version) { vm.config.display(Keys.THEME) }, dark) {
                    vm.setConfig(
                        Keys.THEME,
                        it
                    )
                }
            }
        }
        Setting("Text size", "Pinch the log to change it later.") {
            Choices(vm, Keys.FONT_SIZE, listOf("12", "14", "16", "18").map { it to it })
        }
        Setting("Clock", "In the header and the log.") {
            Choices(vm, Keys.CLOCK_24H, listOf("12-hour" to "off", "24-hour" to "on"))
        }
        ConfigSwitch(
            vm,
            Keys.HEADER_SHOW,
            "Header",
            "The time, the date, the battery and what else you choose, in a line at the top of home"
        )
    }
}

@Composable
private fun Keyboard(vm: TerminalViewModel) {
    Page("Above the keyboard", preview = { KeyboardPreview(vm) }) {
        ConfigSwitch(
            vm,
            Keys.KEYBAR_SHOW,
            "Key bar",
            "History, arrows and a few symbols under the prompt, for keys the keyboard lacks"
        )
        ConfigSwitch(
            vm,
            Keys.SUGGEST_IDLE,
            "Most-used apps",
            "Your most-used apps above an empty prompt, a tap away"
        )
    }
}

@Composable
private fun Selector(vm: TerminalViewModel) {
    val version by vm.config.version.collectAsStateWithLifecycle()
    Page("The app selector", preview = { SelectorPreview(vm) }) {
        Setting(
            "App selector",
            "Every app along the screen's edge, to scroll through with your thumb."
        ) {
            val on = remember(version) { vm.config[Keys.SELECTOR_RAIL] }
            val side = remember(version) { vm.config[Keys.SELECTOR_SIDE] }
            val selected = if (!on) "Off" else if (side == "left") "Left edge" else "Right edge"
            ConnectedChoices(listOf("Off", "Right edge", "Left edge"), selected) { pick ->
                when (pick) {
                    "Off" -> vm.setConfig(Keys.SELECTOR_RAIL, "off")
                    else -> {
                        vm.setConfig(
                            Keys.SELECTOR_SIDE,
                            if (pick == "Left edge") "left" else "right"
                        )
                        vm.setConfig(Keys.SELECTOR_RAIL, "on")
                    }
                }
            }
        }
    }
}

@Composable
private fun Access(vm: TerminalViewModel) = Page("Permissions") {
    val all by vm.setupChecks.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshSetup() }
    val checks = TOUR_CHECKS.mapNotNull { fix -> all.firstOrNull { it.fix == fix } }
    BodyCode("Kolahal requests only what you turn on. These are the ones most people want; the rest are in Settings → Setup checklist, or type `setup`.")
    Column(verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        checks.forEachIndexed { i, c ->
            SegmentedListItem(
                onClick = { if (!c.ok) vm.fixSetup(c) },
                shapes = segShapes(i, checks.size),
                colors = segColors(),
                leadingContent = { StatusDot(c.ok, informational = false) },
                supportingContent = {
                    Column {
                        Text(c.detail)
                        // An example of what this permission adds, as the user would see it.
                        PermissionExample(c.fix.orEmpty())
                    }
                },
                trailingContent = if (!c.ok) {
                    {
                        FilledTonalButton(
                            shapes = ButtonDefaults.shapes(),
                            onClick = { vm.fixSetup(c) }) { Text(if (c.fix == "home") "Set" else "Allow") }
                    }
                } else null,
            ) { Text(c.title) }
        }
    }
}

@Composable
private fun Done(vm: TerminalViewModel) = Page("You're all set") {
    BodyCode("`help` lists every command, `tour` reopens this, and Settings has everything you set here and more.")
    // Nothing is installed yet, as on a new phone: the quickest start.
    val sets by produceIo(false, what = "Looking for starter sets") { vm.setActions.leadsToSets() }
    if (sets) {
        Text(STARTER_SETS, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        BodyCode("Each is a shader and a few plugins that go together, installed in one tap.")
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = { vm.openScreen(Screen.GET_SCRIPTS) },
            modifier = Modifier.testTag("tour-sets"),
        ) { Text("See starter sets") }
    }
    Text("Plugins", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    BodyCode("Plugins add commands, widgets and timers, written in Lua or JavaScript. `plugins` shows yours, and Get plugins there has ready-made ones to read and install.")
    Text("Try one on the home screen:", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
    WrapRow {
        listOf("fetch", "cal", "date tokyo", "help", "plugins").forEach { cmd ->
            FilledTonalButton(
                shapes = ButtonDefaults.shapes(),
                onClick = {
                    // Go home, then run the command as if the user typed it there (`plugins` opens the Plugins screen).
                    vm.openScreen(Screen.TERMINAL)
                    vm.runCommand(cmd)
                },
                modifier = Modifier.testTag("tour-try $cmd"),
            ) { Text(cmd, fontFamily = FontFamily.Monospace) }
        }
    }
}
