// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import android.os.SystemClock
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.PluginPack
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderDate
import com.mtwabpin.kolahal.shader.ShaderFrame
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPacer
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderUniforms
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.rememberInkEdge
import com.mtwabpin.kolahal.ui.home.HomeClock
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.saidBySlider
import com.mtwabpin.kolahal.ui.saysValue
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.rowWords
import com.mtwabpin.kolahal.ui.tty.ArmWhileShown
import com.mtwabpin.kolahal.ui.tty.CHECK_MS
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.ProveWhenShown
import com.mtwabpin.kolahal.ui.tty.ShaderCache
import com.mtwabpin.kolahal.ui.tty.asksScreen
import com.mtwabpin.kolahal.ui.tty.nextFrame
import com.mtwabpin.kolahal.ui.tty.rememberShaderFps
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import com.mtwabpin.kolahal.ui.wallpaper.PictureWords
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import com.mtwabpin.kolahal.ui.wallpaper.givePage
import com.mtwabpin.kolahal.widgets.ShaderCard
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.LocalDateTime
import java.time.ZoneId

/** The tags of a shader card's scene once it is drawn, its play button and each of its sliders (with the parameter's name after it), for tests. */
internal const val SCENE_TAG = "shader-scene"
internal const val SCENE_PLAY_TAG = "shader-play"
internal const val SCENE_SLIDER_TAG = "shader-slider "

/**
 * What a person changed on a shader's card on a page: where its [sliders][values] are, by parameter, and whether it
 * [playing]. The card draws with it, and the sliders under the card set it ([SceneSliders]).
 */
internal class SceneControls(val spec: WidgetSpec.Shader, val values: SnapshotStateMap<String, Float>, playing: Boolean) {
    var playing by mutableStateOf(playing)

    /** The shader's header, once it is read: a slider without a value of its own starts at the parameter's. */
    var meta by mutableStateOf<ShaderMeta?>(null)

    /** The scene can't be drawn, so its sliders have nothing to change. */
    var gone by mutableStateOf(!Shaders.supported)

    /** When someone last did something with the scene: a minute later it stands still, as every shader does ([ShaderClock.moves]). */
    var touchedAt = SystemClock.uptimeMillis()
}

/** The controls of the shader's card around this, on a plugin's page. Null on the widgets page, where a scene is one still frame. */
internal val LocalSceneControls = compositionLocalOf<SceneControls?> { null }

/**
 * The controls of [spec]'s card on a page, kept while it shows the same, also when it scrolls away. Another scene from
 * the same shader starts with its own sliders, and with the shader's header, so they stand right from the first frame.
 */
@Composable
internal fun rememberSceneControls(spec: WidgetSpec.Shader): SceneControls {
    val saver = remember(spec) {
        listSaver<SceneControls, Any>(
            save = { c -> listOf<Any>(c.playing) + c.values.flatMap { listOf<Any>(it.key, it.value) } },
            restore = { all ->
                val values = mutableStateMapOf<String, Float>()
                all.drop(1).chunked(2).forEach { (name, value) -> values[name as String] = value as Float }
                SceneControls(spec, values, all[0] as Boolean)
            },
        )
    }
    val last = remember { arrayOfNulls<SceneControls>(1) }
    return rememberSaveable(spec, saver = saver) {
        SceneControls(spec, mutableStateMapOf(), spec.moves).also { new ->
            last[0]?.takeIf { it.spec.shader == spec.shader }?.let {
                new.meta = it.meta
                new.gone = it.gone
            }
        }
    }.also { last[0] = it }
}

/**
 * `shader`: a shader's scene over the whole card, with its value, label and caption over its lower part.
 * - On a plugin's page it moves while the page is in front, with a button to pause it and play it again. It stands
 *   still under the rules of every shader ([ShaderClock.moves]): in battery saver, with Remove animations, on a hot
 *   phone, where the card says so in the button's place; and after a minute without a touch, where the button is Play again.
 *   `screen.shader-still` is for home's shaders and doesn't hold it.
 * - On the widgets page it is one still frame, at the shader's `@still` moment. One that shows the date follows the minute.
 * - Where the scene can't be drawn (Android 12 and older, a shader that isn't there, doesn't compile or was turned off
 *   after a crash), the card has its texts alone. Kolahal's log says once what is wrong with a shader.
 * - The scene takes no touch, so a sideways swipe on it turns the page. On a page a tap opens it over the whole screen
 *   ([FullScene]), with this card's scene, clock and controls: the card then stands still under it. Only there a finger
 *   turns a shader that declares `turn` ([SceneTurn]).
 */
@Composable
internal fun ShaderCardBody(
    title: String?, spec: WidgetSpec.Shader, footer: WidgetWords.Footer?, box: WidgetSizes.Box, script: String?, colors: LookColors,
) {
    val controls = LocalSceneControls.current
    val full = LocalFullScene.current
    val name = title?.ifBlank { null }
    val texts = listOfNotNull(spec.value, spec.label, spec.caption, name).isNotEmpty()
    val large = box == WidgetSizes.Box.LARGE
    // Where the words are on the card, and the first of their small lines in them, in px: the fade reaches its strength there.
    val columnTop = remember { mutableFloatStateOf(0f) }
    val lineTop = remember { mutableFloatStateOf(0f) }
    val lined = (spec.label ?: name) != null
    Box(Modifier.fillMaxSize().then(if (full != null) Modifier.onGloballyPositioned(full::placed) else Modifier)) {
        val drawn = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) rememberScene(spec, controls) else null
        val scene = drawn?.scene
        val clock = remember(scene, drawn?.spec?.moves) { SceneClock(scene?.let { ShaderStill.moment(it.meta, 0) } ?: 0f) }
        if (drawn != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val draw = sceneDrawing(drawn, clock, colors.card)
            val move = @Composable {
                if (drawn.controls != null && drawn.spec.moves && drawn.scene.meta.animated) MoveScene(drawn.scene, drawn.controls, clock, cardSeen())
            }
            val stands = { drawn.controls?.playing != true || !drawn.spec.moves || !drawn.scene.meta.animated || clock.rests != null }
            val asks = if (stands()) 0 else ShaderClock.fps(drawn.scene.pace, null, rememberShaderFps()) ?: 0
            SceneSurface(drawn.scene, full, { draw(Offset.Zero) }, if (full?.open == true) 0 else asks) { full?.open == true || stands() }
            if (full?.open != true) move()
            else FullSceneView(
                full, spec, name, box, colors, controls, drawn.scene.meta.animated, clock.rests, asks,
                rememberSceneTurn(drawn.scene, drawn.scene.meta.turns), draw, move,
            )
            // The words read over any scene: it fades to the card's own color down to their first line, and stays so under them.
            if (texts) Box(
                Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val (from, to) = sceneFade(size.height, columnTop.floatValue + if (lined) lineTop.floatValue else 0f, SCRIM_RISE.toPx())
                        drawRect(Brush.verticalGradient(listOf(Color.Transparent, colors.card.copy(alpha = SCRIM_WORDS)), startY = from, endY = to))
                    }
            )
        }
        if (full != null) {
            val here = scene?.failed == false
            SideEffect { full.drawn(here) }
        }
        val moves = controls != null && spec.moves && scene?.meta?.animated == true
        val button = moves && clock.rests == null
        val side = if (large) 20.dp else 12.dp
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .onPlaced { columnTop.floatValue = it.positionInParent().y }
                .padding(start = side, end = if (button) 60.dp else side, bottom = if (large) 18.dp else 10.dp)
        ) {
            SceneWords(spec, name, box, colors) { lineTop.floatValue = it }
            if (moves) clock.rests?.let { SceneRests(it, colors) }
            if (large) {
                val note = spec.base.note?.let { FootLead(AnnotatedString(it), MaterialTheme.typography.labelMedium, roleColor(spec.base)) }
                if (script != null) FooterRow(note, script, footer, colors.muted, Modifier.padding(top = 4.dp), end = false)
                else {
                    if (note != null) Text(note.text, style = note.style, color = note.color, maxLines = 1, modifier = Modifier.padding(top = 4.dp))
                    if (footer != null) FooterLine(footer, Modifier.padding(top = 4.dp), colors.muted)
                }
            }
        }
        spec.base.badge?.takeIf { box != WidgetSizes.Box.SMALL }?.let {
            CardBadge(it, roleColor(spec.base), Modifier.align(Alignment.TopEnd).padding(side))
        }
        if (button && controls != null) PlayButton(controls, colors.muted, Modifier.align(Alignment.BottomEnd).padding(8.dp))
    }
}

/** Why a scene stands still on this phone now, [why] as [ShaderClock.rests] says it, under its words. */
@Composable
internal fun SceneRests(why: String, colors: LookColors) =
    Text("Paused $why", style = MaterialTheme.typography.bodySmall, color = colors.muted, modifier = Modifier.padding(top = 4.dp))

/**
 * How far down the fade under a scene's words starts at the latest ([sceneFade]), how much over them at least, and how
 * strong it is behind them: a title reads over a chessboard's white squares and in a light theme over its black pieces.
 */
internal const val SCRIM_FROM = 0.45f
private val SCRIM_RISE = 40.dp
internal const val SCRIM_WORDS = 0.8f

/** From where on the whole screen, as a share of its height, the fade under the words has its strength ([SCRIM_WORDS]). */
internal const val SCRIM_FULL_FROM = 0.8f

/** How strong the fade over the whole screen's Back button is. */
internal const val SCRIM_FOOT = 0.7f

/**
 * Where the fade under a scene's words starts and where it has its strength, in px from the top of a card [height] tall:
 * at the words' first line, [words], and from [rise] over it, or from [SCRIM_FROM] down the card where that is higher. Pure.
 */
internal fun sceneFade(height: Float, words: Float, rise: Float): Pair<Float, Float> {
    val to = words.coerceIn(1f, maxOf(height, 1f))
    return minOf(height * SCRIM_FROM, to - rise) to to
}

/** The words of [spec] without its scene, at the foot of the room: where a card draws no scene ([KindBody]). */
@Composable
internal fun ShaderTexts(spec: WidgetSpec.Shader, box: WidgetSizes.Box) =
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        Column { SceneWords(spec, LocalUntitled.current, box, lookColors(role = roleColor(spec.base))) }
    }

/**
 * The large value, the line under it (the card's [title] where [spec] has no label) and the caption. A symbol of a few
 * letters is much larger than a formula, which gets smaller until it fits on its line. A symbol in the terminal font
 * (`fmt.mono`) stands to its label as in `shader.picture`. Each line's first letter is on one edge. A small card has no caption.
 * On the widgets page the title alone stays on one line, and gets smaller for it, so it covers little of the scene.
 * [onLine] gets where the first line under the value starts, in px from the words' top: the scene is faded from there on.
 */
@Composable
internal fun ColumnScope.SceneWords(
    spec: WidgetSpec.Shader, title: String?, box: WidgetSizes.Box, colors: LookColors, onLine: (Float) -> Unit = {},
) {
    val type = MaterialTheme.typography
    val large = box == WidgetSizes.Box.LARGE
    val mono = spec.value?.let(::inMono) == true
    spec.value?.let { value ->
        val edge = rememberInkEdge()
        val symbol = StyledText.plain(value).length <= SYMBOL
        val most = if (symbol) (if (!large) 32.sp else if (mono) 66.sp else 56.sp) else (if (large) 26.sp else 18.sp)
        Text(
            cardText(value),
            style = type.displayMedium.copy(
                fontWeight = if (symbol && !mono) FontWeight.Light else FontWeight.Normal,
                lineHeight = 1.1.em,
                letterSpacing = if (!symbol) 0.em else if (mono) PictureWords.VALUE_SPACING.em else (-0.03).em,
            ),
            color = if (symbol) roleColor(spec.base) else colors.content,
            autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = most, stepSize = 1.sp),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = edge.read,
            // It takes what the other lines leave, and gets smaller where that is little: a large font on a low card.
            modifier = Modifier.weight(1f, fill = false).then(edge.modifier),
        )
    }
    (spec.label ?: title)?.let {
        val edge = rememberInkEdge()
        val single = large && spec.label == null && !LocalOnPage.current
        Text(
            cardText(it),
            autoSize = if (single) TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 20.sp, stepSize = 1.sp) else null,
            softWrap = !single,
            style = if (large) type.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium) else type.titleSmall,
            color = colors.content,
            maxLines = if (large && !single) 2 else 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = edge.read,
            modifier = Modifier.onPlaced { at -> onLine(at.positionInParent().y) }.padding(top = if (!large || spec.value == null) 0.dp else if (mono) 12.dp else 6.dp).then(edge.modifier),
        )
    }
    spec.caption?.takeIf { box != WidgetSizes.Box.SMALL }?.let {
        val edge = rememberInkEdge()
        Text(
            cardText(it), style = type.bodyMedium, color = colors.muted, maxLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis,
            onTextLayout = edge.read, modifier = edge.modifier,
        )
    }
}

/** Whether all of [text] is in the terminal font (`fmt.mono`). */
private fun inMono(text: String): Boolean =
    StyledText.has(text) && StyledText.lines(text).flatMap { it.spans }.all { StyledText.Style.MONO in it.styles }

/** The most letters of a value drawn as a symbol: Fe, H₂O. */
private const val SYMBOL = 4

/** Pause while the scene moves, and Play: the icon alone in the caption's [color], as a filled button draws the eye from the scene. */
@Composable
internal fun PlayButton(controls: SceneControls, color: Color, modifier: Modifier) {
    val word = if (controls.playing) "Pause" else "Play"
    // [modifier] goes to a box of its own: a tooltip gives its modifier to its content, so an align would do nothing.
    Box(modifier) {
        Labeled(word) {
            IconButton(
                onClick = {
                    controls.touchedAt = SystemClock.uptimeMillis()
                    controls.playing = !controls.playing
                },
                shapes = IconButtonDefaults.shapes(),
                colors = IconButtonDefaults.iconButtonColors(contentColor = color),
                modifier = Modifier.size(48.dp).testTag(SCENE_PLAY_TAG),
            ) {
                Icon(painterResource(if (controls.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_fill), word, Modifier.size(24.dp))
            }
        }
    }
}

/**
 * The sliders under a shader's card on a page, in one container: each with its label and its value, and its color. A
 * drag changes the scene at once, with no run of the plugin. Nothing while the scene can't be drawn. The container
 * takes the corners of `widgets.corners`, as the card over it does.
 */
@Composable
internal fun SceneSliders(controls: SceneControls) {
    val sliders = controls.spec.sliders
    if (sliders.isEmpty() || controls.gone) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape((rememberCardCorners()?.dp ?: 20).dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
            for (s in sliders) {
                val value = controls.values[s.param] ?: ShaderCard.start(s, controls.meta, controls.spec.params)
                val words = ShaderCard.text(s, value)
                val color = colorOf(s.color ?: StyledText.ColorRole.ACCENT)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(s.label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).saidBySlider())
                    Text(
                        words,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                        color = rowWords().grey,
                        modifier = Modifier.saidBySlider(),
                    )
                }
                Slider(
                    value = value,
                    onValueChange = {
                        controls.touchedAt = SystemClock.uptimeMillis()
                        controls.values[s.param] = ShaderCard.snap(s, it)
                    },
                    valueRange = s.min..s.max,
                    steps = ShaderCard.stops(s),
                    colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(SCENE_SLIDER_TAG + s.param)
                        .saysValue(s.label, words),
                )
            }
        }
    }
}

/** A scene's own clock: its time from [start] on, and why it rests on this phone now ([ShaderClock.rests]), null where it moves. */
private class SceneClock(start: Float) {
    private val elapsed = ShaderClock.Elapsed(start)
    var seconds by mutableFloatStateOf(start)
        private set
    var rests by mutableStateOf<String?>(null)

    /** Moves it on by [ns]. */
    fun step(ns: Long) {
        elapsed.add(ns)
        seconds = elapsed.seconds
    }
}

/** What a card draws: a [scene], for what [spec] gives it and [controls] set. */
private class DrawnScene(val scene: Scene, val spec: WidgetSpec.Shader, val controls: SceneControls?)

/** What was read last: the [scene] of the shader called [shader], null when it can't be drawn. */
private class ReadScene(val shader: String, val scene: Scene?)

/**
 * The shaders cards drew last, by [compiledKey]. Cards can share one: they are drawn on the main thread, one after the
 * other, and each draw sets every uniform ([ShaderUniforms.set]).
 */
private val compiledShaders = ShaderCache<Compiled>(max = 4)

/** The shader [name] of [plugin]'s in [compiledShaders], with the plugin's files as they were at the version [pack] ([PluginPack.versions]). */
private fun compiledKey(plugin: String, name: String, pack: Int?): String = "$plugin/$name@${pack ?: 0}"

/**
 * The scene of [spec] for the card of the plugin around it ([LocalPictureScript]), read and compiled off the main thread.
 * Null until then, and when it can't be drawn. New values for the same shader go to the scene that is there, at once.
 * With another shader the scene before stays, with its own values, until the new one can be drawn.
 * One that a card drew lately ([compiledShaders]) is there in the first frame.
 *
 * A scene is marked in [ShaderSafety] before it compiles and while it is drawn, as the shaders behind widgets pages are:
 * one that Kolahal crashed with isn't drawn on a card again until its code changes or a shader is turned on.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberScene(spec: WidgetSpec.Shader, controls: SceneControls?): DrawnScene? {
    val context = LocalContext.current.applicationContext
    val plugin = LocalPictureScript.current.orEmpty()
    val safety = remember(context) { ShaderSafety.get(context) }
    // Read again when a shader's file changes, or one is turned off or on again.
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by safety.version.collectAsStateWithLifecycle()
    // And when the plugin's own files change: an update, an Undo, a rename.
    val packs by PluginPack.versions.collectAsStateWithLifecycle()
    val pack = packs[plugin]
    // It was drawn without a crash, so its mark needn't be on the disk first: [ArmWhileShown] writes it, as when home comes back.
    val known = remember(plugin, spec.shader, files, trips, pack) {
        compiledShaders.get(compiledKey(plugin, spec.shader, pack), files, trips)?.takeIf { it.drawn }?.let(::Scene)
    }
    val read by produceState<ReadScene?>(null, plugin, spec, files, trips, pack) {
        val before = value?.takeIf { it.shader == spec.shader }?.scene ?: known ?: value?.scene
        var scene: Scene? = null
        try {
            // It finishes even when the card goes meanwhile, so its mark in the store is known.
            withContext(NonCancellable + Dispatchers.IO) { scene = Scene.load(context, plugin, spec, safety, before, files, trips, pack) }
            value = ReadScene(spec.shader, scene)
            awaitCancellation()
        } finally {
            scene?.let { safety.cancel(it.id, ShaderSafety.Mark.PAGE) }
        }
    }
    val drawn = remember { arrayOfNulls<DrawnScene>(1) }
    val here = read?.takeIf { it.shader == spec.shader } ?: known?.let { ReadScene(spec.shader, it) }
    here?.let { now ->
        drawn[0] = now.scene?.let { DrawnScene(it, spec, controls) }
        if (controls != null) SideEffect {
            controls.meta = now.scene?.meta
            controls.gone = now.scene == null
        }
    }
    return drawn[0]
}

/**
 * What draws [drawn] on the card and on the whole screen alike, at the moment of [clock], turned as far as it is told
 * ([SceneTurn.at]; not at all on the card). [card] is the color it draws on, the card's own.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun sceneDrawing(drawn: DrawnScene, clock: SceneClock, card: Color): DrawScope.(turn: Offset) -> Unit {
    val scene = drawn.scene
    val spec = drawn.spec
    val controls = drawn.controls
    val context = LocalContext.current.applicationContext
    val grid = rememberTtyGrid()
    val palette = Term.palette
    val uniforms = remember(scene, spec.data, grid, palette, card) {
        scene.uniforms(
            grid.metrics.cellW.toFloat(), grid.metrics.cellH.toFloat(),
            WallpaperWriter.colors(palette) + ("bg" to card.toArgb()), card.luminance() < 0.5f, spec.data,
        )
    }
    val params by remember(scene, spec, controls) {
        derivedStateOf {
            val set = spec.sliders.takeIf { controls != null }.orEmpty().associate { s ->
                s.param to (controls?.values?.get(s.param) ?: ShaderCard.start(s, scene.meta, spec.params))
            }
            ShaderCard.params(scene.meta, spec.params, set)
        }
    }
    val plugin = LocalPictureScript.current
    // The widgets page's still frame shows the minute, and is drawn again as it changes.
    val dated = controls == null && uniforms.usesDate
    if (dated) HomeClock.Hold()
    return { turn ->
        val seconds = clock.seconds
        val minute = if (dated) LocalDateTime.ofInstant(HomeClock.now.toInstant(), ZoneId.systemDefault()) else null
        val values = params
        drawIntoCanvas { canvas ->
            scene.draw(canvas.nativeCanvas, size.width, size.height, seconds, turn, uniforms, card.toArgb(), values, minute)?.let { why ->
                if (plugin != null) Shaders.reportCard(context, plugin, spec.shader, scene.id, why)
            }
        }
    }
}

/**
 * [scene] on its card, drawn by [draw]. Its marks in [ShaderSafety] stay while it is open over the whole screen
 * ([full]), and count for it there. The card then keeps one frame, drawn again as the scene comes back to it.
 *
 * While it moves it asks the screen for [asks] frames a second ([asksScreen]).
 *
 * While the scene stands [still], its layer keeps its pixels, so a scroll, a swipe or a moving background behind the
 * card doesn't run the shader again. A moving scene has a new picture in each frame, and keeping it would only cost a copy.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun SceneSurface(scene: Scene, full: FullScene?, draw: DrawScope.() -> Unit, asks: Int, still: () -> Boolean) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val safety = remember(context) { ShaderSafety.get(context) }
    ArmWhileShown(scene.id, safety, lifecycle, ShaderSafety.Mark.PAGE)
    ProveWhenShown(scene.id, safety, lifecycle, ShaderSafety.Mark.PAGE, cardSeen())
    Box(
        Modifier
            .fillMaxSize()
            .testTag(SCENE_TAG)
            .asksScreen(asks)
            .graphicsLayer { compositingStrategy = if (still()) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
            .drawBehind {
                if (full?.open == true && !full.closing) Snapshot.withoutReadObservation { draw() }
                else draw()
            }
    )
}

/**
 * Moves the [clock] while [controls] say it plays, the page is in front and the phone lets a shader move, as often as the
 * scene's header asks under the user's maximum ([ShaderClock.fps], [ShaderPacer]). The phone is asked every [CHECK_MS].
 * After a minute with nothing touched the scene pauses by itself, and Play starts it again.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun MoveScene(scene: Scene, controls: SceneControls, clock: SceneClock, seen: Boolean) {
    val context = LocalContext.current
    val sources = LocalShaderSources.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val playing = controls.playing
    val most = rememberShaderFps()
    LaunchedEffect(scene, controls, seen, focused, playing, most) {
        if (!seen || !focused) return@LaunchedEffect
        val pace = scene.pace
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            controls.touchedAt = SystemClock.uptimeMillis()
            val pacer = ShaderPacer()
            var checkedAt: Long? = null
            var fps = ShaderClock.FPS
            while (true) {
                val now = pacer.nextFrame(fps)
                if (checkedAt.let { it == null || now - it >= CHECK_MS * 1_000_000L }) {
                    val phone = sources.phone(context)
                    clock.rests = ShaderClock.rests(phone)
                    fps = ShaderClock.fps(pace, null, most, phone.warm) ?: ShaderClock.FPS
                    checkedAt = now
                    if (playing && clock.rests == null && !ShaderClock.moves(phone, SystemClock.uptimeMillis() - controls.touchedAt)) {
                        controls.playing = false
                    }
                }
                if (playing && clock.rests == null) {
                    clock.step(pacer.drawn(now, fps))
                } else {
                    // Still: only the phone's state is asked, so the button comes and goes with it.
                    pacer.restart()
                    delay(CHECK_MS)
                    checkedAt = null
                }
            }
        }
    }
}

/** A plugin's shader compiled for cards: its header, and its name in [ShaderSafety]. */
private class Compiled(val id: String, val meta: ShaderMeta, val runtime: RuntimeShader) {
    /** A card has drawn it. Main thread. */
    var drawn = false
}

/** What one card draws of a [compiled] shader. Drawn on the main thread. */
private class Scene @RequiresApi(Build.VERSION_CODES.TIRAMISU) constructor(private val compiled: Compiled) {
    val id get() = compiled.id
    val meta get() = compiled.meta

    /** The frames of its header alone: no touch reaches it. */
    val pace = ShaderClock.Pace(fps = ShaderClock.Pace.of(compiled.meta).fps)
    private val runtime = compiled.runtime
    private val paint = Paint().apply { shader = runtime }
    private val frame = ShaderFrame()

    /** Android refused to draw it. */
    var failed by mutableStateOf(false)
        private set

    /** No text is on the surface it reads, as in the live wallpaper, so it draws there what `shader.picture` draws. */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun uniforms(cellW: Float, cellH: Float, colors: Map<String, Int>, dark: Boolean, data: Map<String, List<Float>>): ShaderUniforms {
        failed = false
        return ShaderUniforms(meta, runtime, cellW, cellH, colors, dark, wallpaper = true, data = data)
    }

    /**
     * Draws it, turned by [turn] ([SceneTurn.at]), [page] being the color under it. Its date is the start of [minute], or
     * this moment with none. Returns why Android refuses it, once: it isn't drawn again then, until it gets other [uniforms].
     */
    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    fun draw(canvas: Canvas, width: Float, height: Float, seconds: Float, turn: Offset, uniforms: ShaderUniforms, page: Int, params: List<Float>, minute: LocalDateTime?): String? {
        // A shader needs the GPU: a picture taken of the card without it has the words alone.
        if (failed || width < 1f || height < 1f || !canvas.isHardwareAccelerated) return null
        return try {
            frame.width = width
            frame.height = height
            frame.seconds = seconds
            frame.turnX = turn.x
            frame.turnY = turn.y
            frame.date = minute?.let(ShaderDate::minuteOf)
            givePage(runtime, page)
            uniforms.set(frame) { params.getOrElse(it) { 0f } }
            canvas.drawRect(0f, 0f, width, height, paint)
            compiled.drawn = true
            null
        } catch (e: RuntimeException) {
            failed = true
            e.message ?: "Android can't draw it"
        }
    }

    companion object {
        /**
         * The scene of [spec] on a card of [plugin]'s, or null when it can't be drawn. The log says what is wrong with
         * it. Reads a file, and compiles it unless [before] is the scene of the same code, or [compiledShaders] has it at
         * the versions [files], [trips] and [pack].
         */
        @RequiresApi(Build.VERSION_CODES.TIRAMISU)
        fun load(
            context: Context, plugin: String, spec: WidgetSpec.Shader, safety: ShaderSafety, before: Scene?, files: Int, trips: Int, pack: Int?,
        ): Scene? {
            // One drawn when Kolahal last crashed or hung is turned off first.
            Shaders.recover(context)
            fun report(id: String, problem: String) {
                if (plugin.isNotEmpty()) Shaders.reportCard(context, plugin, spec.shader, id, problem)
            }
            val name = Shaders.cardName(plugin, spec.shader)
            val code = PluginPack.shader(context, plugin, spec.shader)
            if (code == null) {
                if (!ShaderCatalog.valid(spec.shader)) report(name, "there is no shader of that name")
                else if (plugin.isNotEmpty()) Shaders.reportMissing(context, plugin, spec.shader)
                return null
            }
            val id = ShaderSafety.id(name, code)
            if (safety.keptFromPages(id)) return null
            val key = compiledKey(plugin, spec.shader, pack)
            val known = before?.compiled?.takeIf { it.id == id } ?: compiledShaders.get(key, files, trips)?.takeIf { it.id == id }
            if (known != null) {
                safety.begin(id, ShaderSafety.Mark.PAGE)
                compiledShaders.put(key, files, trips, known)
                return before?.takeIf { it.compiled === known } ?: Scene(known)
            }
            ShaderMeta.problems(code).firstOrNull()?.let {
                report(id, it)
                return null
            }
            safety.begin(id, ShaderSafety.Mark.PAGE)
            return try {
                Scene(Compiled(id, ShaderMeta.parse(code), RuntimeShader(code)).also { compiledShaders.put(key, files, trips, it) })
            } catch (e: RuntimeException) {
                safety.cancel(id, ShaderSafety.Mark.PAGE)
                report(id, ShaderMeta.compileError(e.message.orEmpty()).toString())
                null
            }
        }
    }
}
