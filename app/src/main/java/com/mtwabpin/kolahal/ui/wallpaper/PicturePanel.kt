// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.ConnectedChoices
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.STEP_ASIDE_SHAPE
import com.mtwabpin.kolahal.ui.StepAside
import com.mtwabpin.kolahal.ui.StepAsideWhileDragged
import com.mtwabpin.kolahal.ui.WindowActivity
import com.mtwabpin.kolahal.ui.WrapRow
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.keptStatusBars
import com.mtwabpin.kolahal.ui.largeText
import com.mtwabpin.kolahal.ui.saidBySlider
import com.mtwabpin.kolahal.ui.saysChoice
import com.mtwabpin.kolahal.ui.saysValue
import com.mtwabpin.kolahal.ui.stepAsideGround
import com.mtwabpin.kolahal.ui.stepsAside
import com.mtwabpin.kolahal.ui.theme.OnGround
import com.mtwabpin.kolahal.ui.wordsAtStart
import com.mtwabpin.kolahal.ui.widgets.fitLabel
import com.mtwabpin.kolahal.ui.widgets.sized
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** What the panel has now ([PicturePanel]). NONE: no panel, while the scene is read and compiled. */
internal enum class PanelState { NONE, CONTROLS, BUSY, BROKEN }

/** The widest the panel is at the foot of a large window, and its width at the end of one wider than tall. */
private val PANEL_WIDEST = 560.dp
private val PANEL_AT_END = 372.dp

/** The most of the window's height the panel takes at the foot, and with large text, whose two buttons alone are tall. */
private const val PANEL_PART = 0.46f
private const val PANEL_PART_LARGE = 0.56f

/** The room at the sides of what is on the panel, and the least room of a line over a slider, so a value never moves it. */
private val SIDE = 16.dp
private val LINE = 28.dp

/**
 * The room over the buttons at the foot of a panel over a picture, this one's and a shader's sheet's. With the 8 dp that a row and the
 * controls keep under them, the last row is 16 dp over the buttons, as far as they are from the panel's sides.
 */
internal val PANEL_FOOT_GAP = 8.dp

/** Where the controls may be: clear of Android's bars, the camera and the keyboard, and a little over navigation buttons. */
@Composable
internal fun controlInsets(): WindowInsets = keptStatusBars()
    .union(WindowInsets.displayCutout)
    .union(WindowInsets.navigationBars)
    .union(WindowInsets.tappableElement.only(WindowInsetsSides.Bottom).add(WindowInsets(bottom = 8.dp)))
    .union(WindowInsets.ime)

/**
 * What is over a picture that fills the window [width] × [height]: [top] at the top, and [panel] at its foot or its end
 * ([place]), with [messages] clear of it. [shown] false hides all but a message. All of it steps [aside] while a slider is
 * dragged. The panel leaves about half of the picture free: [part] is the most of the height it takes at the foot. What doesn't
 * fit in it scrolls.
 */
@Composable
internal fun PictureOver(
    place: PicturePlace, width: Dp, height: Dp, shown: Boolean, aside: StepAside,
    top: @Composable (Modifier) -> Unit, panel: @Composable (Modifier) -> Unit, messages: @Composable (Modifier) -> Unit,
    part: Float = if (largeText()) PANEL_PART_LARGE else PANEL_PART,
) = OnGround(MaterialTheme.colorScheme.surfaceContainer) {
    val ground = Modifier.stepAsideGround(aside, MaterialTheme.colorScheme.surfaceContainer, STEP_ASIDE_SHAPE)
    val room = Modifier.fillMaxSize().windowInsetsPadding(controlInsets()).padding(horizontal = 8.dp)
    PanelWords {
        if (place == PicturePlace.END) Row(room) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                top(Modifier.padding(vertical = 8.dp))
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) { messages(Modifier.stepsAside()) }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.fillMaxHeight().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                Shown(shown) { panel(Modifier.width(minOf(PANEL_AT_END, width / 2)).then(ground)) }
            }
        } else Column(room) {
            top(Modifier.padding(vertical = 4.dp))
            Column(Modifier.weight(1f).fillMaxWidth(), Arrangement.Bottom, Alignment.CenterHorizontally) {
                messages(Modifier.widthIn(max = PANEL_WIDEST).stepsAside())
                Shown(shown) { panel(Modifier.widthIn(max = PANEL_WIDEST).heightIn(max = height * part).then(ground)) }
            }
        }
    }
}

/** [content] with its words in the theme's color for text. Nothing around a picture page sets one, and without it they are black. */
@Composable
private fun PanelWords(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface, content)

/** [content], fading in and out. */
@Composable
private fun Shown(shown: Boolean, content: @Composable () -> Unit) =
    AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) { content() }

/**
 * The page in a window of another shape than the picture ([place]): the whole [picture], [aspect] as wide as it is tall,
 * with [top] over it, and the [panel] beside it or under it. The [buttons] are under both, as wide as the window.
 */
@Composable
internal fun PictureBeside(
    place: PicturePlace, aspect: Float, picture: @Composable (Modifier) -> Unit, top: @Composable (Modifier) -> Unit,
    panel: @Composable (Modifier) -> Unit, messages: @Composable (Modifier) -> Unit, buttons: @Composable () -> Unit,
) {
    PanelWords {
        Column(Modifier.fillMaxSize().windowInsetsPadding(controlInsets()).padding(top = 8.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val width = maxWidth
                val height = maxHeight
                val shown = @Composable { modifier: Modifier ->
                    Box(modifier, contentAlignment = Alignment.TopCenter) {
                        picture(Modifier.aspectRatio(aspect))
                        top(Modifier.padding(4.dp))
                    }
                }
                if (place == PicturePlace.BESIDE) Row(Modifier.fillMaxSize()) {
                    // Room for Back and Share over a narrow picture.
                    shown(Modifier.padding(start = 8.dp).width((height * aspect).coerceIn(PICTURE_LEAST, maxOf(PICTURE_LEAST, width * 0.45f))))
                    panel(Modifier.weight(1f))
                } else Column(Modifier.fillMaxSize()) {
                    shown(Modifier.padding(horizontal = 8.dp).fillMaxWidth().height(minOf(width / aspect, height * 0.5f)))
                    panel(Modifier.weight(1f))
                }
                messages(Modifier.align(Alignment.BottomCenter))
            }
            buttons()
        }
    }
}

/** The narrowest the picture's part is beside the controls: Back and Share are over it. */
private val PICTURE_LEAST = 112.dp

/**
 * Back with the scene's [title] (null: Back alone, over a small picture) and Share ([onShare], null while there is nothing to
 * share), each on a ground of its own, so they read over any picture. [place]: a small line under the title, where the scene is
 * in a list.
 */
@Composable
internal fun PictureTop(title: String?, shown: Boolean, onBack: () -> Unit, onShare: (() -> Unit)?, modifier: Modifier, place: String? = null) {
    AnimatedVisibility(shown, enter = fadeIn(), exit = fadeOut()) {
        // Each button steps aside by itself: between them a tap is the picture's.
        Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).wrapContentWidth(Alignment.Start).stepsAside()) {
                if (title == null) RoundButton(R.drawable.ic_arrow_back, "Back", onBack)
                else FilledTonalButton(
                    onClick = onBack,
                    shapes = ButtonDefaults.shapes(),
                    colors = ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface),
                    contentPadding = PaddingValues(start = 12.dp, end = 20.dp),
                    modifier = Modifier.heightIn(min = TOP_BUTTON).testTag("picture-back"),
                ) {
                    Icon(painterResource(R.drawable.ic_arrow_back), "Back")
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (place != null) Text(place, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
            if (onShare != null) {
                Spacer(Modifier.width(8.dp))
                Box(Modifier.stepsAside()) { RoundButton(R.drawable.ic_share, "Share", onShare) }
            }
        }
    }
}

private val TOP_BUTTON = 48.dp

@Composable
private fun RoundButton(icon: Int, label: String, onClick: () -> Unit) = Labeled(label) {
    FilledTonalIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors = IconButtonDefaults.filledTonalIconButtonColors(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.colorScheme.onSurface),
        modifier = Modifier.size(TOP_BUTTON).testTag("picture-${label.lowercase()}"),
    ) { Icon(painterResource(icon), label) }
}

/**
 * The panel, as [state] says: the [problem] there is, the [controls], which scroll, and the [buttons], which stay. While the
 * picture is drawn at full size it only says so, and for a shader that doesn't compile it has the error and Edit alone.
 */
@Composable
internal fun PicturePanel(
    state: PanelState, problem: PictureProblem?, scroll: ScrollState, onEdit: () -> Unit, modifier: Modifier,
    buttons: @Composable () -> Unit, controls: @Composable () -> Unit,
) {
    if (state == PanelState.NONE) return
    AnimatedContent(
        state,
        modifier.testTag("picture-panel"),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        contentAlignment = Alignment.BottomCenter,
        label = "picture panel",
    ) { now ->
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
            when (now) {
                PanelState.NONE -> Unit
                PanelState.BUSY -> Drawing()
                PanelState.BROKEN -> Column(Modifier.padding(horizontal = SIDE, vertical = 8.dp).weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    if (problem != null) ProblemText(problem)
                    TextButton(shapes = ButtonDefaults.shapes(), onClick = onEdit, modifier = Modifier.wordsAtStart()) { Text("Edit") }
                }
                PanelState.CONTROLS -> {
                    if (problem != null) Box(Modifier.stepsAside().padding(start = SIDE, end = SIDE, top = 8.dp, bottom = 4.dp)) { ProblemText(problem) }
                    // The room at both ends is the ground's of a slider that is alone, which goes a little over its row.
                    Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).testTag("picture-controls").padding(vertical = 4.dp)) { controls() }
                    buttons()
                }
            }
        }
    }
}

@Composable
private fun ProblemText(problem: PictureProblem) = Text(
    problem.text,
    style = MaterialTheme.typography.bodyMedium,
    color = MaterialTheme.colorScheme.error,
    modifier = Modifier.announced().testTag("picture-problem"),
)

@Composable
internal fun Drawing() = Column(Modifier.padding(horizontal = SIDE, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
    LinearWavyProgressIndicator(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Drawing the picture" },
    )
    Text("Drawing the picture. Back cancels it", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.announced())
}

/** The moment of the picture. [start]: where it is until one is picked. */
@Composable
internal fun FrameRow(choices: PictureChoices, start: Float) {
    val time = choices.time ?: start
    ValueSlider("Frame", "%.1f s".format(time), time, 0f..PictureMath.MAX_TIME, steps = 0, tag = "picture-frame") { choices.time = it }
}

/** The hour in the picture, five minutes a step. */
@Composable
internal fun HourRow(choices: PictureChoices) = ValueSlider(
    "Time of day", PictureMath.clock(choices.minute), choices.minute.toFloat(), 0f..(PictureMath.MINUTES - 5).toFloat(),
    steps = PictureMath.MINUTES / 5 - 2, tag = "picture-hour",
) { choices.minute = (Math.round(it / 5f) * 5).coerceIn(0, PictureMath.MINUTES - 5) }

/** The arrangement: the scene's own, or one that Shuffle picked, with Reset. The buttons go under the words where there is no room beside them. */
@Composable
internal fun SeedRow(choices: PictureChoices) {
    val words = @Composable { modifier: Modifier ->
        Text(
            if (choices.seed == 0) "The scene's own arrangement" else "Arrangement ${choices.seed}",
            style = MaterialTheme.typography.bodyLarge,
            modifier = modifier,
        )
    }
    val buttons = @Composable {
        if (choices.seed != 0) TextButton(
            onClick = { choices.seed = 0 }, shapes = ButtonDefaults.shapes(), modifier = Modifier.testTag("picture-seed-reset"),
        ) { Text("Reset") }
        FilledTonalButton(
            onClick = { choices.seed = Random.nextInt(1, PictureMath.MAX_SEED + 1) },
            shapes = ButtonDefaults.shapes(),
            modifier = Modifier.testTag("picture-shuffle"),
        ) {
            Icon(painterResource(R.drawable.ic_refresh), null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Shuffle")
        }
    }
    BoxWithConstraints(Modifier.stepsAside().fillMaxWidth().padding(horizontal = SIDE, vertical = 4.dp)) {
        if (largeText() || maxWidth < 280.dp) Column {
            words(Modifier)
            // Reset comes first, once there is one: its words start under the line's.
            WrapRow(if (choices.seed != 0) Modifier.wordsAtStart() else Modifier) { buttons() }
        } else Row(Modifier.heightIn(min = 48.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            words(Modifier.weight(1f))
            buttons()
        }
    }
}

private const val DARK = "dark"
private const val LIGHT = "light"

/** Dark or Light: the scene's look, not the page's. */
@Composable
internal fun LookRow(choices: PictureChoices) = Box(Modifier.stepsAside().padding(horizontal = SIDE, vertical = 4.dp)) {
    ConnectedChoices(
        listOf(DARK, LIGHT), if (choices.dark) DARK else LIGHT, tagPrefix = "picture-look ",
        label = { it.replaceFirstChar(Char::uppercase) }, description = { "${it.replaceFirstChar(Char::uppercase)} look" },
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) { choices.dark = it == DARK }
}

/** The [sizes] in one row, each its name over its pixels. Where they don't fit, all get smaller together. */
@Composable
internal fun SizeRow(sizes: List<PictureSize>, picked: PictureSize?, onPick: (String) -> Unit) {
    BoxWithConstraints(Modifier.stepsAside().fillMaxWidth().padding(horizontal = SIDE, vertical = 4.dp)) {
        val gap = ButtonGroupDefaults.ConnectedSpaceBetween
        val room = (maxWidth - gap * (sizes.size - 1)) / sizes.size - SIZE_PAD * 2
        val name = lineThatFits(sizes.map { it.label }, MaterialTheme.typography.labelLarge, room)
        val pixels = lineThatFits(sizes.map { it.pixels }, MaterialTheme.typography.bodySmall, room)
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            sizes.forEachIndexed { i, s ->
                ToggleButton(
                    checked = s.id == picked?.id,
                    onCheckedChange = { onPick(s.id) },
                    shapes = when (i) {
                        0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                        sizes.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                        else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
                    },
                    contentPadding = PaddingValues(horizontal = SIZE_PAD, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .saysChoice()
                        .testTag("picture-size ${s.id}"),
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(s.label, style = name, maxLines = 1)
                        Text(s.pixels, style = pixels, maxLines = 1)
                    }
                }
            }
        }
    }
}

private val SIZE_PAD = 8.dp

/** [style], smaller where the widest of [texts] doesn't fit on one line of [room], down to 8 sp as drawn at the usual font size. */
@Composable
private fun lineThatFits(texts: List<String>, style: TextStyle, room: Dp): TextStyle {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(texts, style, room, measurer, density) {
        val least = 8f / density.fontScale
        var size = style.fontSize.value
        fun fits() = texts.all { measurer.measure(it, style.sized(size), softWrap = false, maxLines = 1).size.width <= with(density) { room.toPx() } }
        while (size > least && !fits()) size -= 0.5f
        style.sized(size)
    }
}

/**
 * Set as wallpaper and Save to gallery, as wide and as tall as each other. At a large font size their words take two
 * lines, and a word too long for its line makes them smaller ([fitLabel]).
 */
@Composable
internal fun PictureButtons(onSet: () -> Unit, onSave: () -> Unit) {
    val height = ButtonDefaults.MediumContainerHeight
    val padding = ButtonDefaults.contentPaddingFor(height)
    val direction = LocalLayoutDirection.current
    val gap = 8.dp
    BoxWithConstraints(Modifier.stepsAside().fillMaxWidth().padding(start = SIDE, end = SIDE, top = PANEL_FOOT_GAP, bottom = 8.dp)) {
        val room = (maxWidth - gap) / 2 - padding.calculateLeftPadding(direction) - padding.calculateRightPadding(direction)
        val words = @Composable { text: String ->
            val fit = fitLabel(text, ButtonDefaults.textStyleFor(height), room.value)
            Text(text, style = fit.style, textAlign = TextAlign.Center, maxLines = fit.lines, overflow = TextOverflow.Ellipsis)
        }
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            FilledTonalButton(
                onClick = onSet,
                shapes = ButtonDefaults.shapesFor(height),
                contentPadding = padding,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(height).testTag("picture-set"),
            ) { words("Set as wallpaper") }
            Button(
                onClick = onSave,
                shapes = ButtonDefaults.shapesFor(height),
                contentPadding = padding,
                modifier = Modifier.weight(1f).fillMaxHeight().heightIn(height).testTag("picture-save"),
            ) { words("Save to gallery") }
        }
    }
}

/**
 * The scene drawn as [look] says, at this box's own size: a smaller copy of the picture. Nothing where Android refuses it.
 * It is a texture of its own, drawn again only when [look] changes: what moves over it costs nothing of the scene. While
 * [coarse] it has fewer pixels ([PictureMath.dragScale]).
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun PicturePreview(shader: PictureShader, look: State<PictureLook?>, coarse: () -> Boolean, modifier: Modifier) {
    val failed = remember(shader) { booleanArrayOf(false) }
    Spacer(
        modifier
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val scale = if (coarse()) PictureMath.dragScale(width, height) else 1f
                val drawn = measurable.measure(Constraints.fixed(ceil(width * scale).toInt(), ceil(height * scale).toInt()))
                layout(width, height) {
                    drawn.placeWithLayer(0, 0) {
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = width / drawn.width.coerceAtLeast(1).toFloat()
                        scaleY = height / drawn.height.coerceAtLeast(1).toFloat()
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
            }
            .drawBehind {
                val now = look.value
                if (failed[0] || now == null || size.width < 1f || size.height < 1f) return@drawBehind
                drawIntoCanvas { canvas ->
                    try {
                        shader.draw(canvas.nativeCanvas, size.width.toInt(), size.height.toInt(), now)
                    } catch (_: RuntimeException) {
                        failed[0] = true
                    }
                }
            },
    )
}

/**
 * Keeps the icons of Android's bars easy to read over the picture, which is under them: dark where it is light. The picture
 * is drawn once more, tiny, off the screen, when [look] has rested. Until then its look says it.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun PictureBars(code: String?, look: State<PictureLook?>, aspect: Float) {
    val window = LocalActivity.current as? WindowActivity ?: return
    LaunchedEffect(window, code, aspect) {
        val shader = code?.let { withContext(Dispatchers.Default) { PictureShader.compile(it) } }?.getOrNull() ?: return@LaunchedEffect
        val height = (TINY / aspect).roundToInt().coerceIn(TINY / 4, TINY * 4)
        // A bar is about a twentieth of the height; the navigation bar's handle is lower still.
        val rows = (height / 20).coerceAtLeast(1)
        snapshotFlow { look.value }.filterNotNull().collectLatest { l ->
            delay(LOOK_RESTS_MS)
            val ends = withContext(Dispatchers.Default) {
                val drawn = PictureRender.draw(shader, l, TINY, height) { !isActive } as? PictureResult.Drawn ?: return@withContext null
                fun light(from: Int): Boolean {
                    val pixels = IntArray(TINY * rows)
                    drawn.bitmap.getPixels(pixels, 0, TINY, 0, from, TINY, rows)
                    return PictureMath.light(pixels)
                }
                try {
                    light(0) to light(height - rows)
                } finally {
                    drawn.bitmap.recycle()
                }
            }
            if (ends != null) window.pictureUnderBars(ends.first, ends.second)
        }
    }
    val dark by remember(look) { derivedStateOf { look.value?.dark } }
    DisposableEffect(window, dark) {
        dark?.let { window.pictureUnderBars(!it, !it) }
        onDispose { }
    }
    DisposableEffect(window) { onDispose { window.pictureUnderBars(null, null) } }
}

/** The width of the picture that says how light it is, in pixels, and how long the picture has to rest first. */
private const val TINY = 48
private const val LOOK_RESTS_MS = 200L

/**
 * A control over a range ([range]): its [title] and [value] on a line, and a slider under it that a screen reader
 * adjusts, hearing the value. The rest steps aside while a finger drags it.
 */
@Composable
private fun ValueSlider(
    title: String,
    value: String,
    at: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    tag: String,
    onChange: (Float) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    StepAsideWhileDragged(tag, interactions)
    Column(Modifier.stepsAside(tag).padding(horizontal = SIDE, vertical = 4.dp)) {
        Row(Modifier.heightIn(min = LINE), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).saidBySlider())
            Text(value, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, modifier = Modifier.saidBySlider())
        }
        Slider(
            value = at.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
            interactionSource = interactions,
            // The marks of the 286 steps of a day would run together into a line through the bar.
            colors = SliderDefaults.colors(activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .saysValue(title, value),
        )
    }
}
