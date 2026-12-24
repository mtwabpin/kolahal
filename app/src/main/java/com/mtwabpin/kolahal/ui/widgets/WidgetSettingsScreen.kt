// LAST_UPDATED: [2026-12-25 Fri 00:28]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBarDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.StyledText.ColorRole
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.clearOfSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.PageBack
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.rowGap
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.saysSwitch
import com.mtwabpin.kolahal.ui.scripts.OptionDialog
import com.mtwabpin.kolahal.ui.scripts.OptionWords
import com.mtwabpin.kolahal.ui.settings.UndoMessage
import com.mtwabpin.kolahal.ui.settings.undoMessage
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.widgets.AgendaDays
import com.mtwabpin.kolahal.widgets.TodoCardTag
import com.mtwabpin.kolahal.widgets.CardScenes
import com.mtwabpin.kolahal.widgets.AlbumArt
import com.mtwabpin.kolahal.widgets.ArrangeUndo
import com.mtwabpin.kolahal.widgets.MediaArt
import com.mtwabpin.kolahal.widgets.PlacedWidget
import com.mtwabpin.kolahal.widgets.WidgetColors
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetLayout
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetParts
import com.mtwabpin.kolahal.widgets.WidgetRef
import com.mtwabpin.kolahal.widgets.WidgetShape
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSource
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetStates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** The words under This card on a script widget's settings page: whose options these are. Pure, for tests. */
internal object WidgetOptionWords {
    /** The first widget shows the script's own options. */
    const val SCRIPT =
        "These are the plugin's own options. Every run reads them, and so does each of its widgets that has no value of its own."

    /** A further widget follows the script until you set a value for it. */
    const val WIDGET =
        "This widget follows the plugin's options. A value you set here is for this widget only."
    const val NONE = "This plugin has no options. A plugin declares one with an @option line."
    const val GONE = "The plugin is gone, so there is nothing to set."

    /** What the page says for the widget [ref]. [found]: its script is there. [options]: how many options the script declares. */
    fun note(ref: WidgetRef, found: Boolean, options: Int): String = when {
        !found -> GONE
        options == 0 -> NONE
        ref.first -> SCRIPT
        else -> WIDGET
    }

    /** What an option's dialog names the value Reset gives a further widget. */
    const val SCRIPTS_VALUE = "Plugin's value"

    /**
     * The value Reset gives [option] on the widget [ref], and its name in the dialog. The first
     * widget's value is the script's, which falls back to the declared default. A further widget's
     * falls back to the script's own value ([scripts], the script's values), so the dialog says that
     * one: "Script's value: Tokyo", not the default London.
     */
    fun fallback(ref: WidgetRef, option: ScriptMeta.Option, scripts: Map<String, String>): Pair<String, String> =
        if (ref.first) "Default" to option.default
        else SCRIPTS_VALUE to (scripts[option.name] ?: option.default)
}

/** The words of the page that tests read. */
internal object WidgetSettingsWords {
    const val PREVIEW = "As on the widgets page"
    const val RESET = "Reset to default"

    /** What the snackbar says after Reset, with Undo: as Settings says it of a setting. */
    fun resetDone(title: String): String = "Reset “$title”"

    /**
     * The line under Reset: what it clears (with [days], on the Agenda card, its days too; with [tag],
     * on the Todos card, its tag), and, for a script with options, what it leaves.
     */
    fun resetLine(options: Boolean, days: Boolean = false, tag: Boolean = false): String =
        (when {
            days -> "Days, color, shape and what shows."
            tag -> "Tag, color, shape and what shows."
            else -> "Color, shape and what shows."
        }) +
            (if (options) " The plugin's options keep their values." else "")

    const val BATTERY = "Low and charging keep their own color: bad and good."

    /** The heading of the card's sizes ([SizeGroup]). */
    const val SIZE = "Size"

    /** What a screen reader hears for a size: "2 by 1". */
    fun sizeSaid(size: WidgetSize): String = "${size.cells} by ${size.rows}"

    /** The heading of the Agenda card's days ([DaysGroup]). */
    const val DAYS = "Days"

    /** The heading of the Todos card's tag ([TodoTagGroup]). */
    const val TAG = "Tag"

    /** The choice of every todo, the first under Tag. */
    const val ALL_TAGS = "All"

    /** A choice of days as its cell shows it, large: "7". */
    fun daysMark(choice: String): String = choice.replaceFirstChar(Char::titlecase)

    /** The line under it: what it shows. */
    fun daysLine(choice: String): String = when (choice) {
        "1" -> "Today"
        "7" -> "A week"
        "14" -> "Two weeks"
        else -> "$choice days"
    }

    /** What a screen reader hears for it: "7 days: a week". */
    fun daysSaid(choice: String): String =
        when (choice) {
            "1" -> "1 day: today"
            else -> "$choice days".let { days -> if (daysLine(choice) == days) days else "$days: ${daysLine(choice).lowercase()}" }
        }

    /**
     * The line under Scene: what the card has ([CardScenes.summary]), why it doesn't show in [look]
     * ([CardScenes.why]), and on Now playing ([art]) that the cover wins while there is one. With the shader not
     * [installed], that it isn't.
     */
    fun sceneLine(chosen: String?, script: String?, look: WidgetLook, art: Boolean, installed: Boolean = true): String =
        listOfNotNull(
            CardScenes.summary(chosen, script),
            "This shader isn't installed".takeIf { !installed && CardScenes.shown(chosen, script) != null },
            CardScenes.why(look),
            CardScenes.ART.takeIf { art && CardScenes.shown(chosen, script) != null },
        ).joinToString("\n")

    /** The line under the card's name: what it is, its size and its look. "Weather script · 2×2 · Shape". */
    fun subtitle(what: String, size: String, look: WidgetLook): String = "$what · $size · ${look.label}"
}

/** A card taller than this share of the page's room scrolls with the page; a lower one stays at the top. */
private const val PINNED_SHARE = 0.4f

/** How the card shows on its settings page ([CardPreview]). */
internal object PreviewFit {
    /** The space around the card and the line under it, in dp. */
    const val AROUND_DP = 56

    /** The least height the card is scaled down to, in dp: with less room, the card scrolls with the page. */
    const val LEAST_DP = 88f

    /**
     * How much the card, [width] by [height] dp, is drawn scaled down so all of it shows in a room [roomWidth]
     * by [roomHeight] dp: 1 when it fits at its real size, less when it doesn't. It keeps the card's shape.
     */
    fun scale(width: Float, height: Float, roomWidth: Float, roomHeight: Float): Float {
        if (width <= 0f || height <= 0f) return 1f
        return minOf(1f, roomWidth / width, roomHeight / height).coerceAtLeast(0f)
    }
}

/**
 * The settings page of one of Kolahal's own cards ([TerminalViewModel.widgetSettingsKey]), opened
 * from its Settings button in Arrange widgets, or as the picker places a further widget of a
 * script with options. Back returns to Arrange widgets, with the card still chosen.
 * - At the foot, in a bar that doesn't scroll, Size: the six preset sizes ([WidgetSize]), one tap each, with
 *   Undo ([SizeGroup]). A finger on it never covers the card, and a card made tall never pushes it away. The
 *   handles in Arrange widgets resize it to any other. In a short window ([SHORT_WINDOW], a phone on its side)
 *   Size is under the card and scrolls with it, and the top bar is folded: they would leave no room for the rest.
 * - At the top, the card itself, live and at its real size, as on the widgets page; a card larger than the
 *   page's room is drawn scaled down to fit it ([PreviewFit]). It changes as choices are made, and grows or
 *   shrinks to a new size with the page's motion. It stays there while the rest scrolls; a card too tall
 *   for that (a 4×4) scrolls away with the page, and the page goes back to its top when the size changes.
 * - This card: a script's options (a value saved runs the card again at once), or the Shortcuts
 *   card's commands.
 * - Days: on the Agenda card, how many days it shows ([DaysGroup]).
 * - Tag: on the Todos card, All or the tag whose todos it shows ([TodoTagGroup]).
 * - Color: the card's own first (a ring), then each of the theme's roles whose color is not the
 *   twin of one before it ([WidgetColors.offered]).
 * - Shape: in the Shape look, for a card with a choice of shape ([hasShapeChoice]), its own first,
 *   then the shapes it may take ([shapesFor]).
 * - What shows: a switch for each part the card has to hide or show ([WidgetParts.offered]). A
 *   script's card has Last updated, off until turned on; at a size or in a look with no room for
 *   it, a line under it says so ([UpdatedLine.why]).
 *   The Now playing card has one more: Album art, where the track's cover shows ([MediaArt]).
 *   Last, Scene: a still of an installed scene shader behind the card ([CardScenes], [SceneDialog]).
 * - Reset to default: color, shape and what shows, on the Agenda card its days and on the Todos
 *   card its tag. A script's options and the card's size keep their values.
 *   The snackbar offers Undo, as Settings does after a reset.
 * An app's widget has no page: its button opens the app's own setup.
 */
@Composable
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
fun WidgetSettingsScreen(vm: TerminalViewModel) {
    val context = LocalContext.current
    val widgets = remember { WidgetHost.get(context) }
    val key = remember { vm.widgetSettingsKey.value }
    val all by widgets.widgets.collectAsStateWithLifecycle()
    val w = all.firstOrNull { it.key == key }
    PageBack { vm.closeScreen() }
    // The card is gone, removed from another screen or by a command: there is nothing to set.
    if (w == null || w.source == null) {
        LaunchedEffect(Unit) { vm.closeScreen() }
        return
    }
    val scripts by vm.widgetScripts.collectAsStateWithLifecycle()
    val ref = WidgetSource.scriptRef(w.source)
    val builtin = WidgetSource.builtinId(w.source)
    val kind = builtin?.let(WidgetSource::builtinKind) ?: ref?.let { scripts?.get(it.script)?.widget?.kind }
    // What a script's card shows, read again each time its run stores something.
    val spec by produceState<WidgetSpec?>(ref?.let { WidgetStates.lastRead(it.key)?.spec }, ref) {
        if (ref == null) return@produceState
        WidgetStates.versionOf(ref.key).collectLatest {
            value = withContext(Dispatchers.IO) { WidgetStates.read(context, ref.key).spec }
        }
    }
    val look = w.look.drawnFor(kind, builtin)
    val title = sourceTitle(w.provider, scripts.orEmpty()) ?: w.provider
    val what = when {
        ref != null -> (scripts?.get(ref.script)?.title ?: ref.script) + " plugin"
        else -> "Built-in widget"
    }
    val size = widgets.sizeOf(w)?.label ?: WidgetLayout.sizeLine(w.span, w.heightDp)
    val hasOptions = ref != null && scripts?.get(ref.script)?.hasOptions == true
    var shortcutsEditor by remember { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    // "Reset …" with Undo, after Reset to default.
    val undo = undoMessage(rememberCoroutineScope(), snackbar)

    val density = LocalDensity.current
    val short = with(density) { LocalWindowInfo.current.containerSize.height.toDp() } < SHORT_WINDOW
    val fold = with(density) {
        (TopAppBarDefaults.MediumFlexibleAppBarWithSubtitleExpandedHeight - TopAppBarDefaults.MediumAppBarCollapsedHeight).toPx()
    }
    // Folded in a short window, and it doesn't open as the page scrolls: the card's room stays the same.
    val folded = key(short) { rememberTopAppBarState(initialHeightOffsetLimit = -fold, initialHeightOffset = if (short) -fold else 0f) }
    val sizes: @Composable (Modifier) -> Unit = { modifier ->
        Column(
            modifier
                .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
                .testTag("size-bar")
        ) { SizeGroup(widgets, w, snackbar) }
    }

    GuiTheme {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                MediumFlexibleTopAppBar(
                    title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    subtitle = { Text(WidgetSettingsWords.subtitle(what, size, look)) },
                    navigationIcon = { BackButton(vm::closeScreen) },
                    scrollBehavior = if (short) TopAppBarDefaults.exitUntilCollapsedScrollBehavior(folded) else null,
                    // One color, folded or open, as a CommandScreen's medium bar has.
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
            },
            // Size at the foot, out of the scroll and in a thumb's reach: a finger on it never covers the card, and a
            // card made tall (4×4) never pushes it away. Undo's message shows over it.
            bottomBar = {
                if (!short) Surface(color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    sizes(Modifier.windowInsetsPadding(BottomAppBarDefaults.windowInsets))
                }
            },
        ) { padding ->
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    // Between the bars: the list ends over the Size bar, never under it, so a row scrolled into view is one
                    // a tap reaches. The bar covers the navigation bar itself.
                    .padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding())
                    .clearOfSides()
            ) {
                // The room between the top bar and the Size bar, or the window's end without that bar.
                val room = maxHeight
                val pageDp = maxWidth.value.toInt() - 2 * WidgetLayout.GAP_DP
                // The card and the space around it and its line.
                val pinned = !short && (w.heightDp + PreviewFit.AROUND_DP).dp <= room * PINNED_SHARE
                // The room the card has: a card taller is drawn smaller, so all of it shows.
                val fitDp = maxOf(room.value - PreviewFit.AROUND_DP, PreviewFit.LEAST_DP)
                // Movable, so a card that grows past the share and leaves the pinned place keeps its motion.
                val movable = remember(vm) {
                    movableContentOf { card: PlacedWidget, dp: Int, fit: Float -> CardPreview(card, dp, fit, vm) }
                }
                val preview = @Composable { movable(w, pageDp, fitDp) }
                // Not kept from one opening to the next, as a saved scroll position would be: each card's page opens at its top.
                val scroll = remember { ScrollState(0) }
                // A new size shows the card: a card that goes into the scroll is at its top, and the page goes there.
                LaunchedEffect(w.span, w.heightDp) { if (!pinned) scroll.scrollTo(0) }
                Column(Modifier.fillMaxSize()) {
                    if (pinned) preview()
                    Column(
                        Modifier
                            .weight(1f)
                            .testTag("widget-settings-list")
                            .verticalScroll(scroll)
                            .padding(bottom = 16.dp)
                    ) {
                        if (!pinned) preview()
                        if (short) sizes(Modifier)
                        Column(Modifier.padding(horizontal = 16.dp)) {
                            ThisCard(vm, w, ref, title) { shortcutsEditor = true }
                            if (AgendaDays.offered(builtin)) DaysGroup(widgets, w)
                            if (TodoCardTag.offered(builtin)) TodoTagGroup(widgets, w)
                            ColorGroup(widgets, w, spec, battery = builtin == WidgetSource.BATTERY)
                            if (look == WidgetLook.SHAPE) {
                                shapeChoicesFor(w, kind, spec, pageDp)?.let { ShapeGroup(widgets, w, it) }
                            }
                            PartsGroup(
                                widgets,
                                w,
                                WidgetParts.offered(kind, spec, look, script = ref != null, agenda = builtin == WidgetSource.AGENDA && Lab.has(Lab.Feature.AGENDA)),
                                updatedWhy = UpdatedLine.why(
                                    spec,
                                    kind,
                                    look,
                                    WidgetLayout.widthDp(pageDp, w.span),
                                    w.heightDp,
                                    widgets.sizeOf(w)?.label.orEmpty()
                                ),
                                art = MediaArt.offered(builtin),
                                scene = SceneRow(look, script = (spec as? WidgetSpec.Stat)?.scene),
                            )
                            ResetOwn(widgets, w, hasOptions, title, undo)
                        }
                    }
                }
            }
        }
        if (shortcutsEditor) ShortcutsEditor(vm) { shortcutsEditor = false }
    }
}

/**
 * The card [w] at its real size on a page [pageDp] wide, live, on the page's ground, with a line
 * under it. A card taller than [fitDp] is drawn scaled down to that height ([PreviewFit]), laid out at its
 * real size, so it looks as on the page. It takes no taps; a screen reader hears it as the card says itself.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class) // motionScheme
@Composable
private fun CardPreview(w: PlacedWidget, pageDp: Int, fitDp: Float, vm: TerminalViewModel) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = WidgetLayout.GAP_DP.dp, vertical = 8.dp)
            .testTag("widget-preview"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // The card alone on the page, no stage around it: its corners are the ones widgets.corners gives every
        // card ([rememberCardCorners]), and a frame of other corners around it would say otherwise.
        Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            // A new size grows or shrinks the card with the theme's spatial motion; at once with animations off.
            val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
            val width by animateDpAsState(WidgetLayout.widthDp(pageDp, w.span).dp, spatial, label = "card width")
            val height by animateDpAsState(w.heightDp.dp, spatial, label = "card height")
            val fit = PreviewFit.scale(width.value, height.value, pageDp.toFloat(), fitDp)
            Box(Modifier.size(width * fit, height * fit).testTag("widget-preview-card")) {
                Box(
                    Modifier
                        .wrapContentSize(AbsoluteAlignment.TopLeft, unbounded = true)
                        .requiredSize(width, height)
                        .graphicsLayer {
                            scaleX = fit
                            scaleY = fit
                            transformOrigin = TransformOrigin(0f, 0f)
                        }
                ) {
                    // A shape or a color chosen below settles here as on the widgets page.
                    CompositionLocalProvider(LocalArranging provides true) {
                        SourceWidget(w, height, actions = null, feed = vm.widgetFeed)
                    }
                }
            }
        }
        Text(
            WidgetSettingsWords.PREVIEW,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/**
 * This card: what the card itself holds.
 * - A script's widget: what its options are ([WidgetOptionWords]) and a row for each, as the
 *   Scripts screen has them. A tap opens the option's dialog; a value saved runs the widget again.
 *   The first widget edits the script's own options; a further one has values of its own. Its
 *   dialogs are titled with [title], the widget's name.
 * - The Shortcuts card: its commands, in their editor ([onShortcuts]).
 * Nothing for the other built-in cards.
 */
@Composable
private fun ThisCard(
    vm: TerminalViewModel,
    w: PlacedWidget,
    ref: WidgetRef?,
    title: String,
    onShortcuts: () -> Unit
) {
    if (ref != null) ScriptOptions(vm, ref, title)
    else if (w.source == WidgetSource.builtin(WidgetSource.SHORTCUTS)) {
        GroupHeader("This card")
        SegmentedListItem(
            onClick = onShortcuts,
            colors = segColors(),
            shapes = segShapes(0, 1),
            supportingContent = { Text("The commands its buttons run") },
            modifier = Modifier.testTag("edit-shortcuts"),
        ) { Text("Edit shortcuts") }
    }
}

/** The options of the script widget [ref], named [title], as [ThisCard] says. */
@Composable
private fun ScriptOptions(vm: TerminalViewModel, ref: WidgetRef, title: String) {
    val scripts by vm.scriptList.collectAsStateWithLifecycle()
    val script = scripts.firstOrNull { it.name == ref.script }
    val options = remember(script?.code) { script?.let { ScriptMeta.options(it.code) }.orEmpty() }
    val version by vm.scriptActions.optionsVersion.collectAsStateWithLifecycle()
    val values by produceState(
        emptyMap<String, String>() to emptySet<String>(),
        script?.code,
        ref,
        version
    ) {
        value = script?.let { s ->
            withContext(Dispatchers.IO) { vm.scriptActions.optionValues(s, ref.id) }
        } ?: (emptyMap<String, String>() to emptySet())
    }
    // What Reset gives a further widget: the script's own values, which need not be the declared defaults.
    val scriptValues by produceState(emptyMap<String, String>(), script?.code, ref, version) {
        value = script?.takeIf { !ref.first }?.let { s ->
            withContext(Dispatchers.IO) { vm.scriptActions.optionValues(s).first }
        }.orEmpty()
    }
    // What was set and isn't used, as an update asks for a number, a day or a time where it took any text.
    val unused by produceState(emptyMap<String, String>(), script?.code, ref, version) {
        value = script?.let { s -> withContext(Dispatchers.IO) { vm.scriptActions.optionsUnused(s, ref.id) } }.orEmpty()
    }
    val apps by vm.apps.collectAsStateWithLifecycle()
    val clock24 = rememberClock24()
    var editing by remember(ref) { mutableStateOf<ScriptMeta.Option?>(null) }

    GroupHeader("This card")
    Text(
        WidgetOptionWords.note(ref, script != null, options.size),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 8.dp)
            .testTag("widget-options"),
    )
    options.forEachIndexed { i, o ->
        val own = o.name in values.second
        val detail = OptionWords.detail(o, unused[o.name])
        Box(Modifier.rowGap()) {
            SegmentedListItem(
                onClick = { editing = o },
                colors = segColors(),
                shapes = segShapes(i, options.size),
                supportingContent = if (detail.isNotEmpty()) {
                    { Text(detail) }
                } else null,
                trailingContent = {
                    // A value can be long (an address, a list): it gets one line, and the name keeps the rest.
                    Text(
                        OptionWords.shown(o, values.first[o.name] ?: o.default, LocalDate.now(), clock24) { pkg ->
                            apps.firstOrNull { it.pkg == pkg }?.label
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (own) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.onFirstLine().widthIn(max = 160.dp),
                    )
                },
                modifier = Modifier.testTag("option ${o.name}"),
            ) { Text(o.name, fontFamily = FontFamily.Monospace) }
        }
    }

    editing?.let { o ->
        // The dialog the script's own sheet uses, titled with the widget's name. For a further widget,
        // Reset takes its own value away, so it falls back to the script's value, and says that one.
        val fallback = WidgetOptionWords.fallback(ref, o, scriptValues)
        OptionDialog(
            title,
            o,
            values.first[o.name] ?: o.default,
            changed = o.name in values.second,
            onDismiss = { editing = null },
            fallback = fallback.second,
            fallbackName = fallback.first,
            apps = apps,
            unused = unused[o.name],
        ) { value ->
            editing = null
            vm.scriptActions.setWidgetOption(ref, o.name, value)
        }
    }
}

/** The ground of the grids of Color and Shape: a group as the Settings screen's rows are. */
@Composable
private fun gridGround(): Color = MaterialTheme.colorScheme.surfaceContainerHigh

/**
 * A grid of [count] cells, [most] to a row, on a group's ground, as one choice for a screen
 * reader ([selectableGroup]). [cell] draws cell [i]. With a larger font, fewer to a row
 * ([gridColumns]), so a cell's words keep their room.
 */
@Composable
private fun ChoiceGrid(count: Int, most: Int, tag: String, cell: @Composable (i: Int, modifier: Modifier) -> Unit) {
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(gridGround())
            .padding(8.dp)
    ) {
        val columns = gridColumns(maxWidth.value.toInt(), fontScale, most)
        Column(
            Modifier
                .fillMaxWidth()
                .selectableGroup()
                .testTag(tag),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            (0 until count).chunked(columns).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { i -> cell(i, Modifier.weight(1f)) }
                    // The last row keeps the others' cell widths.
                    repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

/**
 * One cell of a [ChoiceGrid]: [mark] over [name], chosen when [selected], at least 48 dp each way.
 * A screen reader hears [description] as one radio button.
 */
@Composable
private fun GridCell(
    name: String,
    description: String,
    selected: Boolean,
    tag: String,
    modifier: Modifier,
    onClick: () -> Unit,
    mark: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier
            .heightIn(min = 64.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cellMarks(scheme, selected).fill)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(vertical = 8.dp, horizontal = 2.dp)
            .testTag(tag),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        mark()
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            color = cellMarks(scheme, selected).ink,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/**
 * Color: "Default" first, a ring in the card's own color (its script's, else the accent), then a
 * dot for each role the theme draws apart from those before it ([WidgetColors.offered]). A tap gives
 * the card that color at once; "Default" gives it its own again. The battery keeps its warning
 * colors ([battery]).
 */
@Composable
private fun ColorGroup(widgets: WidgetHost, w: PlacedWidget, spec: WidgetSpec?, battery: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val own = spec?.base?.color ?: ColorRole.ACCENT
    val roles = WidgetColors.offered({ colorOf(it) }, w.color)
    GroupHeader("Color")
    ChoiceGrid(roles.size + 1, 5, "colors") { i, modifier ->
        val role = if (i == 0) null else roles[i - 1]
        val selected = w.color == role
        val ground = if (selected) scheme.primaryContainer else gridGround()
        GridCell(
            name = role?.let(WidgetColors::label) ?: "Default",
            description = role?.let(WidgetColors::label) ?: "Default: ${WidgetColors.label(own)}",
            selected = selected,
            tag = "color " + (role?.role ?: "own"),
            modifier = modifier,
            onClick = { widgets.setColor(w.key, role) },
        ) {
            ColorDot(
                colorOf(role ?: own),
                ground,
                28.dp,
                own = role == null,
                ring = if (selected) cellMarks(scheme, true).ink else null,
            )
        }
    }
    if (battery) Text(
        WidgetSettingsWords.BATTERY,
        style = MaterialTheme.typography.bodySmall,
        color = scheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
    )
}

/**
 * Shape: "Default" first, the card's own shape, then the others it may take ([ShapeChoices]). A tap
 * gives the card that shape at once, settling as on the widgets page.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShapeGroup(widgets: WidgetHost, w: PlacedWidget, choices: ShapeChoices) {
    val scheme = MaterialTheme.colorScheme
    val shapes = choices.shapes
    GroupHeader("Shape")
    ChoiceGrid(shapes.size, 6, "shapes") { i, modifier ->
        val shape: WidgetShape = shapes[i]
        val selected = if (i == 0) choices.shown == choices.own else choices.chosen == shape
        GridCell(
            name = if (i == 0) "Default" else shape.short,
            description = if (i == 0) "Default: ${shape.label}" else shape.label,
            selected = selected,
            tag = "shape " + (if (i == 0) "own" else shape.id),
            modifier = modifier,
            onClick = { widgets.setShape(w.key, choices.pick(shape)) },
        ) {
            val drawn = polygonOf(shape).toShape()
            Box(
                Modifier
                    .size(30.dp)
                    .background(cellMarks(scheme, selected).ink, drawn)
            )
        }
    }
}

/**
 * What the Scene row of a card needs to know: the [look] it is drawn in, and the scene its script
 * names ([script], a stat's `scene`), if any.
 */
private data class SceneRow(val look: WidgetLook, val script: String?)

/**
 * What shows: a switch for each part of [offered], on while the card shows it ([WidgetParts.shows]).
 * Last updated says under its words why the card leaves it out at its size or in its look
 * ([updatedWhy]). With [art] (the Now playing card, [MediaArt.offered]), Album art: where the track's
 * cover shows, None (the default), Play button or Background, one tap each ([ConnectedChoices]).
 * Last, Scene ([CardScenes]): what the card has, and why it doesn't show in a look that keeps its
 * own ground. A tap opens the choice ([SceneDialog]). With no shader installed, and no scene on the card, there is none to
 * choose: the row is left out, and with nothing else to show the whole group.
 */
@Composable
private fun PartsGroup(
    widgets: WidgetHost,
    w: PlacedWidget,
    offered: List<String>,
    updatedWhy: String?,
    art: Boolean,
    scene: SceneRow
) {
    val named = CardScenes.shown(w.scene, scene.script)
    val files by Shaders.version.collectAsStateWithLifecycle()
    val scenes = remember(w.scene, named, files) { w.scene != null || named != null || Shaders.names.isNotEmpty() }
    val rows = offered.size + (if (art) 1 else 0) + (if (scenes) 1 else 0)
    if (rows == 0) return
    var choosing by remember { mutableStateOf(false) }
    GroupHeader("What shows")
    offered.forEachIndexed { i, part ->
        val shown = WidgetParts.shows(w, part)
        // Last updated where the card has no room for it: why, on a line of its own.
        val why = updatedWhy?.takeIf { part == WidgetParts.UPDATED }
        Box(Modifier.rowGap()) {
            SegmentedListItem(
                checked = shown,
                onCheckedChange = { widgets.setShown(w.key, part, it) },
                colors = segColors(),
                shapes = segShapes(i, rows),
                supportingContent = { Text(if (why == null) WidgetParts.detail(part) else WidgetParts.detail(part) + "\n" + why) },
                trailingContent = { Switch(checked = shown, onCheckedChange = null) },
                modifier = Modifier.saysSwitch().testTag("part $part"),
            ) { Text(WidgetParts.label(part)) }
        }
    }
    if (art) Box(Modifier.rowGap()) {
        SegmentedListItem(
            colors = segColors(),
            shapes = segShapes(offered.size, rows),
            supportingContent = {
                Column {
                    Text(MediaArt.DETAIL)
                    Spacer(Modifier.height(10.dp))
                    ConnectedChoices(
                        AlbumArt.entries.map { it.id },
                        w.art.id,
                        tagPrefix = ALBUM_ART_TAG + " ",
                        label = { AlbumArt.named(it)?.label ?: it },
                    ) { picked -> AlbumArt.named(picked)?.let { widgets.setArt(w.key, it) } }
                }
            },
            modifier = Modifier.testTag(ALBUM_ART_TAG),
        ) { Text(MediaArt.LABEL) }
    }
    if (!scenes) return
    val installed = remember(named, files) { named == null || Shaders.exists(named) }
    Box(Modifier.rowGap()) {
        SegmentedListItem(
            onClick = { choosing = true },
            colors = segColors(),
            shapes = segShapes(rows - 1, rows),
            supportingContent = {
                Text(WidgetSettingsWords.sceneLine(w.scene, scene.script, scene.look, art = art && w.art == AlbumArt.BACKGROUND, installed = installed))
            },
            trailingContent = {
                if (named != null && installed) SceneStill(
                    named,
                    Modifier
                        .size(width = 48.dp, height = 32.dp)
                        .clip(RoundedCornerShape(8.dp))
                )
            },
            modifier = Modifier.testTag(SCENE_ROW_TAG),
        ) { Text(CardScenes.LABEL) }
    }
    if (choosing) SceneDialog(w.scene, scene.script, onDismiss = { choosing = false }) {
        choosing = false
        widgets.setScene(w.key, it)
    }
}

/** The tag of the Album art row ([PartsGroup]), for tests; each choice's button is tagged with it, a space and the choice's [AlbumArt.id]. */
internal const val ALBUM_ART_TAG = "album-art"

/** The tag of the Scene row ([PartsGroup]), for tests. */
internal const val SCENE_ROW_TAG = "scene"

/**
 * The choice of a card's scene ([CardScenes.choices]): the card's own first, then each scene with a
 * small still of it ([SceneStill]). A tap chooses at once and closes, as a choice in Settings does.
 * The list is one choice for a screen reader ([selectableGroup]).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SceneDialog(chosen: String?, script: String?, onDismiss: () -> Unit, onPick: (String?) -> Unit) {
    val context = LocalContext.current.applicationContext
    val files by Shaders.version.collectAsStateWithLifecycle()
    // Their files are read off the main thread.
    val scenes by produceIo<List<String>?>(null, files, what = "Reading the shaders") { ShaderStore(context).scenes() }
    val choices = remember(script, scenes) { scenes?.let { CardScenes.choices(script, it, chosen) } ?: CardScenes.choices(script, emptyList()) }
    val checked = CardScenes.checked(chosen, script)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { DialogBars(); Text(CardScenes.LABEL) },
        text = {
            LazyColumn(
                Modifier
                    .selectableGroup()
                    .testTag("scene-choices")
            ) {
                items(choices) { choice ->
                    val selected = choice == checked
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 56.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .selectable(selected = selected, role = Role.RadioButton, onClick = { onPick(choice) })
                            .testTag("scene " + (choice ?: "own")),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = selected, onClick = null)
                        Text(CardScenes.choiceLabel(choice, script), Modifier.weight(1f))
                        // The card's own is the script's scene, or none.
                        val still = if (choice == null) script else choice.takeIf { it != CardScenes.NONE }
                        if (still != null) SceneStill(
                            still,
                            Modifier
                                .size(width = 56.dp, height = 36.dp)
                                .clip(RoundedCornerShape(8.dp))
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(shapes = ButtonDefaults.shapes(), onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/**
 * Days, on the Agenda card's page: how many days the card [w] shows ([AgendaDays]), one tap each.
 * They are kept with the card ([PlacedWidget.days]), as its color and shape are.
 */
@Composable
private fun DaysGroup(widgets: WidgetHost, w: PlacedWidget) {
    val value = AgendaDays.of(w)
    val choices = AgendaDays.CHOICES
    GroupHeader(WidgetSettingsWords.DAYS)
    ChoiceGrid(choices.size, 5, "days") { i, modifier ->
        val days = choices[i]
        val choice = days.toString()
        val selected = value == days
        GridCell(
            name = WidgetSettingsWords.daysLine(choice),
            description = WidgetSettingsWords.daysSaid(choice),
            selected = selected,
            tag = "days " + WidgetSettingsWords.daysMark(choice),
            modifier = modifier,
            onClick = { widgets.setDays(w.key, days) },
        ) {
            Text(
                WidgetSettingsWords.daysMark(choice),
                style = MaterialTheme.typography.titleMedium,
                color = cellMarks(MaterialTheme.colorScheme, selected).ink,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/**
 * Tag, on the Todos card's page: All, or the tag whose todos the card [w] shows ([TodoCardTag]), one
 * tap each. The tags are those on a todo ([TodoTags.all]), read again as the todos change; one chosen
 * that no todo has any more stays in the list while it is chosen. It is kept with the card
 * ([PlacedWidget.tag]), as the Agenda card's days are.
 */
@Composable
private fun TodoTagGroup(widgets: WidgetHost, w: PlacedWidget) {
    val context = LocalContext.current
    val store = remember { TodoStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val known by produceIo(emptyList<String>(), changes, what = "Todo tags") { TodoTags.all(store.all()) }
    val choices = listOf<String?>(null) + (known + listOfNotNull(w.tag)).distinct().sorted()
    GroupHeader(WidgetSettingsWords.TAG)
    Column(
        Modifier
            .selectableGroup()
            .testTag("todo-tags")
    ) {
        choices.forEachIndexed { i, tag ->
            val selected = w.tag == tag
            Box(Modifier.rowGap()) {
                SegmentedListItem(
                    selected = selected,
                    onClick = { widgets.setTodoTag(w.key, tag) },
                    shapes = segShapes(i, choices.size),
                    colors = segColors(),
                    leadingContent = { RadioButton(selected = selected, onClick = null) },
                    modifier = Modifier.testTag("todo-tag " + (tag ?: "all")),
                ) { Text(tag ?: WidgetSettingsWords.ALL_TAGS) }
            }
        }
    }
}

/**
 * Size: the six preset sizes ([WidgetSize]), one tap each, each drawn as a small block of its
 * proportions over its name. The one the card [w] has is chosen; none is when its handles gave it
 * another size. A tap resizes it at once, widgets in the way moving down, and [snackbar] shows "Widget
 * resized" with Undo, which puts the page back as it was, as Arrange widgets does after a resize.
 * One message for a run of taps: while it shows, a further size changes the card and leaves the message
 * as it is (shown again at each tap, it flickered), and its Undo puts back the page as it was before the first.
 */
@Composable
private fun SizeGroup(widgets: WidgetHost, w: PlacedWidget, snackbar: SnackbarHostState) {
    val current = widgets.sizeOf(w)
    val scope = rememberCoroutineScope()
    // The page before the first tap of the run whose message shows; null while none does.
    var runBefore by remember { mutableStateOf<List<PlacedWidget>?>(null) }
    val sizes = WidgetSize.entries
    // A heading as a group's, with less room over it: the bar is the first thing there.
    Text(
        WidgetSettingsWords.SIZE,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .padding(start = 16.dp, top = 12.dp, bottom = 8.dp)
            .semantics { heading() },
    )
    ChoiceGrid(sizes.size, 6, "sizes") { i, modifier ->
        val size = sizes[i]
        val selected = current == size
        GridCell(
            name = size.label,
            description = WidgetSettingsWords.sizeSaid(size),
            selected = selected,
            tag = "size " + size.label,
            modifier = modifier,
            onClick = {
                if (!selected) {
                    val before = widgets.widgets.value
                    widgets.setSize(w.key, size)
                    if (widgets.widgets.value != before && runBefore == null) {
                        runBefore = before
                        scope.launch {
                            snackbar.currentSnackbarData?.dismiss()
                            val r = snackbar.showSnackbar(
                                ArrangeUndo.Change.RESIZE.done,
                                actionLabel = "Undo",
                                duration = SnackbarDuration.Long,
                            )
                            val back = runBefore
                            runBefore = null
                            if (r == SnackbarResult.ActionPerformed && back != null) widgets.putBack(back)
                        }
                    }
                }
            },
        ) {
            // A block as many cells wide and rows tall as the size: 4×4 is a square, 4×1 a strip.
            Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
                Box(
                    Modifier
                        .size(width = (size.cells * 7).dp, height = (size.rows * 7).dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(cellMarks(MaterialTheme.colorScheme, selected).ink)
                )
            }
        }
    }
}

/**
 * Reset to default: its color, its shape and what shows, album art (None), the scene, the days (14) and the tag (All) too. Only
 * when one of them is set. Then [undo] shows "Reset “[title]”" with Undo, which puts them back as
 * they were.
 */
@Composable
private fun ResetOwn(widgets: WidgetHost, w: PlacedWidget, hasOptions: Boolean, title: String, undo: UndoMessage) {
    Spacer(Modifier.height(24.dp))
    OutlinedButton(
        shapes = ButtonDefaults.shapes(),
        onClick = {
            val before = w
            widgets.resetOwn(w.key)
            undo(WidgetSettingsWords.resetDone(title)) { widgets.restoreOwn(before) }
        },
        enabled = w.color != null || w.shape != null || w.hidden.isNotEmpty() || w.art != AlbumArt.NONE || w.scene != null ||
                w.shown != WidgetParts.byDefault(w.source) || w.days != null || w.tag != null,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .testTag("reset-own"),
    ) { Text(WidgetSettingsWords.RESET) }
    Text(
        WidgetSettingsWords.resetLine(
            hasOptions,
            days = AgendaDays.offered(WidgetSource.builtinId(w.source)),
            tag = TodoCardTag.offered(WidgetSource.builtinId(w.source)),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}
