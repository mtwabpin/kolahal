// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.SharedText
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderOverApps
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderPhone
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.ShaderRow
import com.mtwabpin.kolahal.terminal.commands.ShaderCommands
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.AccessNeeds
import com.mtwabpin.kolahal.ui.ConfirmDialog
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.ErrorTextButton
import com.mtwabpin.kolahal.ui.LocalStepAside
import com.mtwabpin.kolahal.ui.OnSettled
import com.mtwabpin.kolahal.ui.OpenIn
import com.mtwabpin.kolahal.ui.SHEET_FOOT_TAG
import com.mtwabpin.kolahal.ui.SectionTitle
import com.mtwabpin.kolahal.ui.SheetAction
import com.mtwabpin.kolahal.ui.SheetActions
import com.mtwabpin.kolahal.ui.SheetPager
import com.mtwabpin.kolahal.ui.SheetPlace
import com.mtwabpin.kolahal.ui.StepAside
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.crossFade
import com.mtwabpin.kolahal.ui.fieldColors
import com.mtwabpin.kolahal.ui.home.CoveredTop
import com.mtwabpin.kolahal.ui.home.LocalCoveredTop
import com.mtwabpin.kolahal.ui.home.rememberScreenReader
import com.mtwabpin.kolahal.ui.inViewAtOpen
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.noAutofill
import com.mtwabpin.kolahal.ui.openUsageAccess
import com.mtwabpin.kolahal.ui.placeOf
import com.mtwabpin.kolahal.ui.rememberMissing
import com.mtwabpin.kolahal.ui.rememberStepAside
import com.mtwabpin.kolahal.ui.scripts.Fact
import com.mtwabpin.kolahal.ui.shrinkToFit
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.tty.rememberShaderFps
import com.mtwabpin.kolahal.ui.stepsAside
import com.mtwabpin.kolahal.ui.wordsAtStart
import com.mtwabpin.kolahal.ui.wallpaper.PANEL_FOOT_GAP
import com.mtwabpin.kolahal.ui.wallpaper.PictureBeside
import com.mtwabpin.kolahal.ui.wallpaper.PictureMath
import com.mtwabpin.kolahal.ui.wallpaper.PictureOver
import com.mtwabpin.kolahal.ui.wallpaper.PicturePlace
import com.mtwabpin.kolahal.ui.wallpaper.PictureTop
import com.mtwabpin.kolahal.ui.widgets.fitLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Where the picture of a shader's sheet shows it: over home, or as the phone's wallpaper. */
internal enum class ShaderPlace(val label: String) { HOME("Home"), WALLPAPER("Wallpaper") }

/**
 * The sheet for one shader on the Shaders tab ([name] of [rows]): the shader over the whole window, as it will look, and a
 * panel over its foot. It is part of the page's window, over the list.
 * - The picture ([ShaderPicture]) is [home], with its own log and this shader, in use or not, or with Wallpaper picked the
 *   shader as the live wallpaper draws it. Looking changes no setting. A swipe left or right on it goes to the others, in the
 *   list's order; a tap hides the panel, and another or Back brings it back.
 * - The switch Home / Wallpaper, for one that can be a wallpaper ([WallpaperChoice]) and is drawn. It says what the first
 *   button at the foot does: Use (Turn off; Play for a one-off, which plays here over home: [ShaderPage.play]) or Set as wallpaper.
 *   Beside it is Edit (its code in the editor, [onEdit]).
 * - Over them what one changes: its photo (`@image`, [ShaderPhotoRow]), its parameters ([ShaderParamRows]), the words that play a
 *   one-off, and why it can't be used or drawn. While a finger drags a slider only that slider stays ([StepAside]).
 * - Pulled up, the panel has the rest ([ShaderRest]): Update, what it is and what it suits, Make a picture with Lab's pictures on
 *   ([onPicture] not null), Check, Share, Save to folder, Remove or Uninstall, Reset, and where it is from.
 * - In a window wider than tall the panel is at its end, and in one of another shape than the phone (split screen) the whole
 *   screen shows small beside or over the controls ([PictureMath.place]). There the panel has everything at once.
 * - With a screen reader on nothing hides by itself: a button on the panel hides it, and another brings it back.
 *
 * One that was turned off isn't drawn: it may have crashed Kolahal. The panel says why.
 * [inUse] is the shader that is set, and [problems] why one couldn't be used. [shown]: how much of the sheet shows, as it comes
 * and goes. [messages] are the page's.
 */
@Composable
internal fun ShaderSheet(
    rows: List<ShaderRow>,
    name: String,
    inUse: String,
    wallpaper: ShaderPage.Wallpaper?,
    problems: Map<String, String>,
    actions: ShaderActions,
    messages: SnackbarHostState,
    shown: () -> Float,
    home: @Composable (ShaderRow?) -> Unit,
    onShow: (String) -> Unit,
    onPlay: (String) -> Unit,
    onAskNotifications: () -> Unit,
    onEdit: (String) -> Unit,
    onDismiss: () -> Unit,
    onPicture: ((String) -> Unit)? = null,
) {
    // The pager's count, its keys and its pages all read this one state.
    val current by rememberUpdatedState(rows)
    val pager = rememberPagerState(initialPage = rows.indexOfFirst { it.name == name }.coerceAtLeast(0)) { current.size }
    OnSettled(pager) { page -> current.getOrNull(page)?.let { onShow(it.name) } }
    // Another one asked for while the sheet is open (`gui shaders <name>`).
    LaunchedEffect(name) {
        val page = current.indexOfFirst { it.name == name }
        if (page >= 0 && page != pager.currentPage && !pager.isScrollInProgress) pager.scrollToPage(page)
    }
    val row = current.getOrNull(pager.currentPage) ?: return
    val problem = problems[row.name]
    val drawable = canDraw(row, problem)
    val screenReader = rememberScreenReader()

    var picked by rememberSaveable { mutableStateOf(ShaderPlace.HOME) }
    val switches = drawable && WallpaperChoice.problem(row.name, row.meta) == null
    val on = if (switches) picked else ShaderPlace.HOME
    val gaveUp = wallpaper?.gaveUp(row.name) == true
    var hidden by rememberSaveable { mutableStateOf(false) }
    var pulledUp by rememberSaveable { mutableStateOf(false) }
    // The rows of parameters that are open, kept while the sheet is.
    val opened = rememberSaveable(saver = OPENED) { mutableStateMapOf() }

    // A one-off that plays has home to itself: the panel goes, and is back once it ends.
    val playing by ShaderPlay.current.collectAsStateWithLifecycle()
    val plays = playing != null && playing?.name == row.name
    var forPlay by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(plays) {
        if (plays && !hidden) {
            hidden = true
            forPlay = true
        } else if (!plays && forPlay) {
            hidden = false
            forPlay = false
        }
    }

    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val screen = remember(configuration) { context.getSystemService(WindowManager::class.java).screenSize(context) }
    val aspect = screen.width.toFloat() / screen.height
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shown() }
            .semantics { paneTitle = row.title }
            .testTag("shader-sheet"),
    ) {
        val place = PictureMath.place(maxWidth.value, maxHeight.value, aspect)
        // Beside a small picture nothing is covered, so nothing hides.
        val alone = hidden && place.fills
        val aside = rememberStepAside(MaterialTheme.colorScheme.surfaceContainer, enabled = place.fills && !screenReader)
        BackHandler {
            when {
                alone -> hidden = false
                pulledUp && place == PicturePlace.FOOT -> pulledUp = false
                else -> onDismiss()
            }
        }
        if (place.fills && on == ShaderPlace.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) WallpaperBars(row, actions, screen, aspect)

        // Back and the name are over home's first lines: home leaves their place free, and has it back while they are hidden.
        val covered = remember(place.fills, screen) { CoveredTop(screen.height.takeUnless { place.fills }) }
        val picture: @Composable (Modifier) -> Unit = { modifier ->
            ShaderPicture(
                // While one plays, home has the shader it has.
                shader = if (plays) current.firstOrNull { it.name == inUse && canDraw(it, problems[it.name]) } else row.takeIf { drawable },
                wallpaper = on == ShaderPlace.WALLPAPER,
                covers = !plays && !screenReader,
                turn = { pager.currentPageOffsetFraction },
                whole = screen.takeUnless { place.fills },
                home = { shader -> CompositionLocalProvider(LocalCoveredTop provides covered.takeUnless { alone }) { home(shader) } },
                modifier = modifier.then(covered.onPicture),
            ) { touches ->
                SheetPager(
                    pager,
                    key = { current[it].name },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("shader-pager")
                        .then(touches)
                        .then(
                            if (!place.fills || screenReader) Modifier
                            else Modifier
                                .pointerInput(aside) { detectTapGestures { if (aside.held == null) hidden = !hidden } }
                                .semantics { onClick(if (hidden) "Show the panel" else "Hide the panel") { hidden = !hidden; true } },
                        ),
                ) { page ->
                    // The pages are empty: the one picture is under them.
                    val title = current.getOrNull(page)?.title.orEmpty()
                    Spacer(Modifier.fillMaxSize().semantics { contentDescription = "$title on ${if (on == ShaderPlace.HOME) "home" else "the wallpaper"}" })
                }
            }
        }
        val top: @Composable (Modifier) -> Unit = { modifier ->
            if (alone && screenReader) FilledTonalButton(onClick = { hidden = false }, shapes = ButtonDefaults.shapes(), modifier = modifier) { Text("Show the panel") }
            PictureTop(
                row.title.takeIf { place.fills }, shown = !alone, onBack = onDismiss, onShare = null, modifier.then(covered.onCover),
                place = placeOf(pager.currentPage, current.size),
            )
        }
        val foot: @Composable () -> Unit = {
            // One the wallpaper gave up can be set again, whichever screens it is on.
            ShaderFoot(row, on, inUse, wallpaper?.of(row.name)?.takeUnless { gaveUp }, problem, screenReader, actions, onPlay, onEdit = { onDismiss(); onEdit(it) })
        }
        val pulls = place == PicturePlace.FOOT
        // Here, not on the panel: it comes back where it was after a tap hid it.
        val scroll = key(row.name) { rememberScrollState() }
        val panel: @Composable (Modifier) -> Unit = { modifier ->
            val scope = rememberCoroutineScope()
            key(row.name) {
                val pull = with(LocalDensity.current) { PULL.toPx() }
                val up: (Boolean) -> Unit = { open ->
                    pulledUp = open
                    if (!open) scope.launch { scroll.animateScrollTo(0) }
                }
                val pulling = remember(scroll, pull) { PanelPull(pull, { pulledUp }, up) }
                Column(modifier.testTag("shader-panel").padding(bottom = 8.dp)) {
                    when {
                        !place.fills -> Row(Modifier.padding(horizontal = SIDE), verticalAlignment = Alignment.CenterVertically) {
                            Text(row.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge)
                            SheetPlace(placeOf(pager.currentPage, current.size))
                        }
                        screenReader -> FlowRow(Modifier.padding(horizontal = SIDE).wordsAtStart()) {
                            if (pulls) TextButton(onClick = { up(!pulledUp) }, shapes = ButtonDefaults.shapes()) { Text(if (pulledUp) "Show less" else "Show more") }
                            TextButton(onClick = { hidden = true }, shapes = ButtonDefaults.shapes()) { Text("Hide the panel") }
                        }
                        pulls -> PanelHandle(pulledUp, pull, onPull = up, onHide = { hidden = true })
                        else -> Spacer(Modifier.height(12.dp))
                    }
                    if (switches) Part {
                        ConnectedChoices(
                            ShaderPlace.entries.map { it.name }, on.name, tagPrefix = "shader-place ",
                            label = { ShaderPlace.valueOf(it).label }, contentPadding = PaddingValues(horizontal = 8.dp),
                        ) { picked = ShaderPlace.valueOf(it) }
                    }
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .then(if (pulls) Modifier.nestedScroll(pulling) else Modifier)
                            .verticalScroll(scroll)
                            .testTag("shader-controls")
                            // The ground of a slider that is alone goes a little over its row.
                            .padding(vertical = 4.dp),
                    ) {
                        ShaderControls(row, problem, on, gaveUp, actions, opened, onAskNotifications)
                        if (pulls) OpenIn(pulledUp) { ShaderRest(row, drawable, actions, onDismiss, onPicture) }
                        else ShaderRest(row, drawable, actions, onDismiss, onPicture)
                    }
                    if (place.fills) foot()
                }
            }
        }
        val says: @Composable (Modifier) -> Unit = { modifier -> SnackbarHost(messages, modifier) }
        CompositionLocalProvider(LocalStepAside provides aside) {
            if (place.fills) {
                picture(Modifier.fillMaxSize())
                val most by animateFloatAsState(
                    if (pulledUp) PART_PULLED_UP else if (largeText()) PART_LARGE else PART, MaterialTheme.motionScheme.defaultEffectsSpec(), label = "panel",
                )
                PictureOver(place, maxWidth, maxHeight, shown = !alone, aside, top, panel, says, part = most)
            } else Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) {
                PictureBeside(place, aspect, picture = { picture(it.clip(MaterialTheme.shapes.extraLarge)) }, top, panel, says, buttons = foot)
            }
        }
    }
}

/** The most of the window's height the panel takes at the foot, with large text, and pulled up: then all there is under the top. */
private const val PART = 0.46f
private const val PART_LARGE = 0.56f
private const val PART_PULLED_UP = 0.94f

/** The room at the sides of what is on the panel. */
private val SIDE = 16.dp

/** How far a finger pulls the panel before it opens, closes or goes. */
private val PULL = 24.dp

/** Which rows of parameters are open, for the window's saved state. */
private val OPENED = listSaver<SnapshotStateMap<String, Boolean>, String>(
    save = { map -> map.filterValues { it }.keys.toList() },
    restore = { names -> mutableStateMapOf<String, Boolean>().apply { names.forEach { put(it, true) } } },
)

/** The phone's whole screen in pixels, also from a window that has a part of it. */
private fun WindowManager.screenSize(context: Context): IntSize {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) maximumWindowMetrics.bounds.let { return IntSize(it.width().coerceAtLeast(1), it.height().coerceAtLeast(1)) }
    // Before Android 11 no shader is drawn: the window's own display is near enough for where the panel goes.
    return context.resources.displayMetrics.let { IntSize(it.widthPixels.coerceAtLeast(1), it.heightPixels.coerceAtLeast(1)) }
}

/** A part of the panel without a slider: it steps aside while one is dragged. */
@Composable
private fun Part(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(modifier.stepsAside().fillMaxWidth().padding(horizontal = SIDE, vertical = 4.dp)) { content() }

/**
 * Pulls the panel up once what scrolls in it is at its end and the finger goes on, and lets it down the same way from the top.
 * It takes nothing of the scroll.
 */
private class PanelPull(private val far: Float, private val isUp: () -> Boolean, private val onPull: (Boolean) -> Unit) : NestedScrollConnection {
    private var past = 0f

    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput) return Offset.Zero
        past = if (consumed.y != 0f) 0f else past + available.y
        if (past < -far && !isUp()) onPull(true)
        else if (past > far && isUp()) onPull(false)
        else return Offset.Zero
        past = 0f
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        past = 0f
        return Velocity.Zero
    }
}

/**
 * The panel's handle: a tap or a pull up shows all of the panel, a tap or a pull down less, and a pull down from there hides it.
 * It is a touch target tall, and half of that is over the picture: the panel keeps the room.
 */
@Composable
private fun PanelHandle(up: Boolean, far: Float, onPull: (Boolean) -> Unit, onHide: () -> Unit) {
    var gone by remember { mutableFloatStateOf(0f) }
    Box(
        Modifier
            .stepsAside()
            .layout { measurable, constraints ->
                val drawn = measurable.measure(constraints)
                val over = HANDLE_OVER.roundToPx()
                layout(drawn.width, drawn.height - over) { drawn.place(0, -over) }
            }
            .fillMaxWidth()
            .height(48.dp)
            .draggable(
                rememberDraggableState { gone += it }, Orientation.Vertical,
                onDragStarted = { gone = 0f },
                onDragStopped = { if (gone < -far) onPull(true) else if (gone > far) { if (up) onPull(false) else onHide() } },
            )
            .clickable(interactionSource = null, indication = null, role = Role.Button, onClickLabel = if (up) "Show less" else "Show more") { onPull(!up) }
            .semantics { contentDescription = "Panel" }
            .testTag("shader-panel-handle"),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(Modifier.padding(bottom = 8.dp).size(32.dp, 4.dp).background(MaterialTheme.colorScheme.onSurfaceVariant, CircleShape))
    }
}

/** How much of the handle's touch target is over the picture. */
private val HANDLE_OVER = 28.dp

/**
 * The panel's two buttons, near the thumb. The first is what the switch says ([on]). For home: Use, or Turn off for the one in
 * use ([inUse]), or Play for a one-off, which plays over home here. Play is there too for a one-off that was turned off, which
 * plays and is on again ([ShaderPage.sheetPlays]). For the wallpaper: Set as wallpaper, and once it is that on every screen
 * ([where]) the words that say so. Then Edit. A button that could do nothing is left out: the panel says why.
 */
@Composable
private fun ShaderFoot(
    row: ShaderRow,
    on: ShaderPlace,
    inUse: String,
    where: WallpaperChoice.Where?,
    problem: String?,
    screenReader: Boolean,
    actions: ShaderActions,
    onPlay: (String) -> Unit,
    onEdit: (String) -> Unit,
) {
    val play = ShaderPage.play(row, problem, Shaders.supported, screenReader)
    val first = when {
        on == ShaderPlace.WALLPAPER -> if (where == WallpaperChoice.Where.BOTH) null else FootButton.WALLPAPER
        !Shaders.supported -> null
        row.meta.once != null -> FootButton.PLAY.takeIf { ShaderPage.sheetPlays(row, play, problem, Shaders.supported) }
        row.name == inUse && !row.turnedOff -> FootButton.TURN_OFF
        else -> FootButton.USE
    }
    val words = when {
        first != null -> null
        on == ShaderPlace.WALLPAPER -> ShaderPage.wallpaperButton(where)
        else -> ShaderPage.noPlayLine(row, play)
    }
    val size = ButtonDefaults.MediumContainerHeight
    val padding = ButtonDefaults.contentPaddingFor(size)
    val direction = LocalLayoutDirection.current
    val gap = 8.dp
    BoxWithConstraints(
        Modifier
            .stepsAside()
            .fillMaxWidth()
            .padding(start = SIDE, end = SIDE, top = PANEL_FOOT_GAP)
            .testTag(SHEET_FOOT_TAG),
    ) {
        val room = (maxWidth - gap) / 2 - padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction)
        val label = @Composable { text: String, icon: Int? ->
            if (icon != null) {
                Icon(painterResource(icon), null, Modifier.size(ButtonDefaults.iconSizeFor(size)))
                Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(size)))
            }
            val taken = if (icon == null) 0.dp else ButtonDefaults.iconSizeFor(size) + ButtonDefaults.iconSpacingFor(size)
            val fit = fitLabel(text, ButtonDefaults.textStyleFor(size), (room - taken).value)
            Text(text, style = fit.style, textAlign = TextAlign.Center, maxLines = fit.lines, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(gap), Alignment.CenterVertically) {
            val half = Modifier
                .weight(1f)
                .fillMaxHeight()
                .heightIn(size)
            // They cross-fade when one becomes another: a tap on Use or the switch, or a swipe to a one-off.
            if (first != null) AnimatedContent(first, transitionSpec = crossFade(resize = false), modifier = half, label = "foot") { button ->
                val full = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .heightIn(size)
                when (button) {
                    FootButton.TURN_OFF -> FilledTonalButton(
                        onClick = { actions.off() }, shapes = ButtonDefaults.shapesFor(size), contentPadding = padding, modifier = full,
                    ) { label("Turn off", null) }
                    FootButton.PLAY -> Button(
                        onClick = { onPlay(row.name) }, shapes = ButtonDefaults.shapesFor(size), contentPadding = padding, modifier = full,
                    ) { label("Play", R.drawable.ic_play_fill) }
                    FootButton.USE -> Button(
                        onClick = { actions.use(row.name) }, shapes = ButtonDefaults.shapesFor(size), contentPadding = padding, modifier = full,
                    ) { label("Use", null) }
                    FootButton.WALLPAPER -> Button(
                        onClick = { actions.setWallpaper(row.name) }, shapes = ButtonDefaults.shapesFor(size), contentPadding = padding,
                        modifier = full.testTag("set-wallpaper"),
                    ) { label(ShaderPage.wallpaperButton(where), null) }
                }
            } else if (words != null) Text(
                words,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = { onEdit(row.name) }, shapes = ButtonDefaults.shapesFor(size), contentPadding = padding, modifier = half,
            ) { label("Edit", R.drawable.ic_edit) }
        }
    }
}

/** The first button at a shader sheet's foot. */
private enum class FootButton { PLAY, TURN_OFF, USE, WALLPAPER }

/** Whether shader [row] can be drawn. [problem]: why it couldn't be used. */
private fun canDraw(row: ShaderRow, problem: String?) = Shaders.supported && !row.turnedOff && problem == null

/** What the panel has at rest: why the shader can't be used or drawn, or the wallpaper [gaveUp] on it, and what one changes of it. */
@Composable
private fun ShaderControls(
    row: ShaderRow, problem: String?, on: ShaderPlace, gaveUp: Boolean, actions: ShaderActions, opened: MutableMap<String, Boolean>,
    onAskNotifications: () -> Unit,
) {
    val context = LocalContext.current
    val settings by actions.settings.collectAsStateWithLifecycle()
    if (row.turnedOff) Part { SheetError(ShaderPage.turnedOff(row)) }
    problem?.let { Part { SheetError("Can't be used: $it") } }
    if (!Shaders.supported) Part { SheetError(Shaders.NEEDS) }
    if (on == ShaderPlace.WALLPAPER && gaveUp) Part { SheetError(ShaderPage.WALLPAPER_OFF) }
    if (on == ShaderPlace.HOME) remember(settings, row) { ShaderActions.wallpaperWarning(row.meta, row.name, actions.wallpaper()) }?.let { Part { SheetError(it) } }
    if (remember(settings) { actions.still() }) ShaderPage.needsTouch(row.meta)?.let {
        Part { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    // Its photo, chosen with Android's photo picker, over its parameters.
    row.meta.image?.let { image -> Part { ShaderPhotoRow(row.name, image, actions) } }
    if (row.meta.ownParams.isNotEmpty()) ShaderParamRows(row.name, row.meta.ownParams, actions, opened = opened, plain = true)
    // What its parameters follow of the phone's use needs usage access. Without it, they keep their own values.
    val follows by ShaderParams.follows.collectAsStateWithLifecycle()
    // A line closes once its access is given: each asked for so far stays, shown while it is missing.
    val missing = rememberMissing(AccessNeeds.ofParams(row.meta.params, follows[row.name].orEmpty()))
    val asked = remember(row.name) { LinkedHashSet<String>() }.apply { addAll(missing) }
    asked.forEach {
        key(it) { OpenIn(it in missing) { Part { AccessNeeded(it, { openUsageAccess(context) }) } } }
    }
    if (row.meta.once != null) Part { ShaderWordsField(row.name, actions, onAskNotifications) }
}

/** The rest of the panel, pulled up. [onDismiss] closes the sheet: what takes the shader away, or opens another page, does. */
@Composable
private fun ShaderRest(row: ShaderRow, drawable: Boolean, actions: ShaderActions, onDismiss: () -> Unit, onPicture: ((String) -> Unit)?) {
    var confirmReplace by remember(row.name) { mutableStateOf(false) }
    var confirmUninstall by remember(row.name) { mutableStateOf(false) }
    // Checked again only when asked: a changed file has no result yet.
    var check by remember(row.name, row.code) { mutableStateOf<Shaders.Check?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    Column(Modifier.stepsAside().padding(horizontal = SIDE)) {
        val getting by actions.getting.collectAsStateWithLifecycle()
        val updating = row.latest?.key in getting
        if (row.origin?.newer == true) FilledTonalButton(
            enabled = !updating,
            onClick = {
                if (row.origin.edited) confirmReplace = true
                else row.latest?.let { actions.install(it) }
            },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier
                .padding(top = 8.dp)
                .fillMaxWidth(),
        ) { Text(if (updating) "Updating" else ShaderPage.update(row)) }
        row.meta.description?.let { Text(it, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 12.dp)) }
        if (row.meta.suits.isNotEmpty()) SuitsRow(row.meta.suits, Modifier.padding(top = 16.dp))
        Spacer(Modifier.height(16.dp))
        if (onPicture != null && ShaderPage.makesPicture(row.meta, drawable, picturesOn = true)) {
            FilledTonalButton(
                onClick = { onDismiss(); onPicture(row.name) },
                shapes = ButtonDefaults.shapes(),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("make-picture"),
            ) {
                Icon(painterResource(R.drawable.ic_image), null, Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text("Make a picture")
            }
            Spacer(Modifier.height(8.dp))
        }
        SheetActions(
            buildList {
                add(SheetAction("Check", R.drawable.ic_rule) { scope.launch { check = actions.check(row.name) } })
                add(SheetAction("Share", R.drawable.ic_share) { scope.launch { share(context, row) } })
                add(SheetAction("Save", R.drawable.ic_save, "Save to folder") { actions.copyToFolder(row.name) })
                // Undo is on the list, which the shader is gone from.
                if (row.yours) add(SheetAction("Remove", R.drawable.ic_delete, error = true) { onDismiss(); actions.remove(row.name) })
                else add(SheetAction("Uninstall", R.drawable.ic_delete, error = true) {
                    if (row.own) confirmUninstall = true
                    else {
                        onDismiss()
                        actions.uninstall(listOf(row.name))
                    }
                })
            }
        )
        // An edited copy with nothing newer goes back to the shared version.
        if (row.origin?.edited == true && !row.origin.newer && row.latest != null) {
            ErrorTextButton(onClick = { confirmReplace = true }, modifier = Modifier.wordsAtStart()) { Text("Reset to shared version") }
        }
        check?.let { key(it) { CheckResult(it) } }

        Spacer(Modifier.height(16.dp))
        Text(
            ShaderPage.byLine(row),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Fact("From", from(row))
        row.meta.once?.let { Fact("Plays for", if (it % 1f == 0f) "${it.toInt()} s" else "$it s") } ?: Fact("Moves", if (row.meta.animated) "yes" else "no")
        if (row.meta.tilt) Fact("Uses tilt", "yes")
        row.meta.license?.let { Fact("License", it) }
        Spacer(Modifier.height(8.dp))
    }

    if (confirmUninstall) ConfirmDialog(
        "Uninstall ${row.title}?",
        "You edited it, and your changes are lost.",
        "Uninstall",
        onDismiss = { confirmUninstall = false },
    ) {
        confirmUninstall = false
        onDismiss()
        actions.remove(row.name)
    }
    val latest = row.latest
    if (confirmReplace && latest != null) ConfirmDialog(
        "Replace ${row.name}.${ShaderCatalog.EXT}?",
        "Your copy differs from the shared one. Its code is replaced and your changes are lost.",
        "Replace",
        onDismiss = { confirmReplace = false },
    ) {
        confirmReplace = false
        actions.install(latest, replace = true)
    }
}

private fun from(row: ShaderRow): String = row.origin?.source ?: "you"

@Composable
private fun SheetError(text: String) = Text(
    text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.error,
    modifier = Modifier.padding(top = 4.dp)
)

/** What Check found: the problem, or that it compiles and its uniforms; and the header's lines that can't be read. */
@Composable
private fun CheckResult(check: Shaders.Check) {
    Column(
        Modifier
            .padding(top = 12.dp)
            .announced()
            // It can be under the panel's edge.
            .inViewAtOpen(true)
            .testTag("shader-check")
    ) {
        val problem = check.problem
        if (problem != null) SheetError(problem.replaceFirstChar { it.uppercase() })
        else ShaderCommands.checkLines(check, rememberShaderFps()).forEach { line ->
            Text(
                line.replaceFirstChar { it.uppercase() },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Header lines that are left out: the shader works without them.
        check.warnings.forEach { SheetError(it) }
    }
}

/**
 * The words that play the one-off shader [name] when a notification has one ([ShaderWords]), kept as they are
 * typed. Without notification access, a line and a button that asks for it take the field's place ([AccessNeeded]);
 * the words stay kept, and the field shows them again once the access is there.
 */
@Composable
private fun ShaderWordsField(name: String, actions: ShaderActions, onAskNotifications: () -> Unit, modifier: Modifier = Modifier) {
    var text by remember(name) { mutableStateOf(ShaderWords.words.value[name].orEmpty()) }
    // Read again on the way back from Android's screen.
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val sees = remember(lifecycle) { actions.seesNotifications() }
    Column(modifier) {
        SectionTitle("Plays on a notification")
        Spacer(Modifier.height(8.dp))
        if (!sees) AccessNeeded(Accesses.READ_NOTIFICATIONS, { onAskNotifications() })
        else TextField(
            value = text,
            onValueChange = {
                text = it.takeWhole(ShaderWords.MAX_CHARS)
                actions.setWords(name, text)
            },
            label = { Text("Words, with commas between") },
            supportingText = { Text("Plays when a notification has one of them, such as a name") },
            singleLine = true,
            shape = TextFieldDefaults.roundedShape,
            colors = fieldColors(),
            modifier = Modifier.noAutofill()
                .fillMaxWidth()
                .testTag("shader-words"),
        )
    }
}

/** How well a shader works over a dark theme, a light one, a wallpaper and other apps: a card for each that is rated. */
@Composable
private fun SuitsRow(suits: Map<ShaderSurface, ShaderFit>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val words = rowWords()
    // A build without drawing over other apps (BuildConfig.SHADER_OVER_APPS) shows no rating for them, nor does a
    // low-memory phone, which can't give the access (ShaderOverApps.phoneGives).
    val context = LocalContext.current
    val overApps = remember(context) {
        BuildConfig.SHADER_OVER_APPS && ShaderOverApps.phoneGives(ShaderPhone.lowRam(context))
    }
    val all = ratedSurfaces(suits, overApps)
    // Rated only for other apps, where they aren't shown: no block at all.
    if (all.isEmpty()) return
    // Four don't fit side by side with their words on a phone: two rows of two then.
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
    for (rated in if (all.size > 3) all.chunked(2) else listOf(all)) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)) {
        rated.forEachIndexed { i, surface ->
            val fit = suits.getValue(surface)
            Surface(
                shape = RoundedCornerShape(
                    topStart = if (i == 0) 16.dp else 4.dp, bottomStart = if (i == 0) 16.dp else 4.dp,
                    topEnd = if (i == rated.lastIndex) 16.dp else 4.dp, bottomEnd = if (i == rated.lastIndex) 16.dp else 4.dp,
                ),
                color = colors.surfaceContainerHigh,
                modifier = Modifier
                    .weight(1f)
                    .testTag("suits ${surface.word}")
                    .clearAndSetSemantics { contentDescription = "${surface.label}: ${fit.label}" },
            ) {
                Column(Modifier.padding(vertical = 12.dp, horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        painterResource(
                            when (surface) {
                                ShaderSurface.DARK -> R.drawable.wi_moon
                                ShaderSurface.LIGHT -> R.drawable.wi_sun
                                ShaderSurface.WALLPAPER -> R.drawable.ic_wallpaper
                                ShaderSurface.APPS -> R.drawable.ic_apps
                            }
                        ),
                        null, Modifier.size(20.dp), tint = words.grey,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        surface.label, style = MaterialTheme.typography.labelMedium, color = words.grey, maxLines = 1,
                        autoSize = shrinkToFit(MaterialTheme.typography.labelMedium),
                    )
                    Text(
                        fit.label, style = MaterialTheme.typography.titleSmall,
                        color = when (fit) {
                            ShaderFit.GOOD -> words.accent
                            ShaderFit.FAIR -> colors.onSurface
                            ShaderFit.POOR -> words.error
                        },
                    )
                }
            }
        }
    }
    }
}

/** Offers the shader's code, as text, to another app ([SharedText]). Without one that takes it, nothing happens. */
private suspend fun share(context: Context, row: ShaderRow) {
    val name = "${row.name}.${ShaderCatalog.EXT}"
    runCatching { context.startActivity(withContext(Dispatchers.IO) { SharedText.intent(context, row.code, name, subject = name) }) }
}

/** The surfaces a shader is rated for that its details show, in order: other apps only where [overApps]. */
internal fun ratedSurfaces(suits: Map<ShaderSurface, ShaderFit>, overApps: Boolean): List<ShaderSurface> =
    ShaderSurface.entries.filter { it in suits && (it != ShaderSurface.APPS || overApps) }
