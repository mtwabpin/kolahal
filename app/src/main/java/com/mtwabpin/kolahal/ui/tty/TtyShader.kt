// REVIEWED: no
package com.mtwabpin.kolahal.ui.tty

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlendMode
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.os.SystemClock
import android.view.RoundedCorner
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.preferredFrameRate
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.shader.SceneKey
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderDate
import com.mtwabpin.kolahal.shader.ShaderFrame
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderPacer
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderPhone
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderScene
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderUniforms
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.status.DeviceStatus
import com.mtwabpin.kolahal.status.Status
import com.mtwabpin.kolahal.terminal.Ink
import com.mtwabpin.kolahal.ui.home.LocalTerminalShown
import com.mtwabpin.kolahal.ui.home.rememberScreenReader
import com.mtwabpin.kolahal.widgets.StatScenes
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** The shaders drawn now, by name. A test asks for it; a surface can't be asked what its layer does. */
internal object ActiveShaders {
    private val _names = MutableStateFlow<List<String>>(emptyList())
    val names: StateFlow<List<String>> = _names.asStateFlow()

    fun add(name: String) = _names.update { it + name }
    fun remove(name: String) = _names.update { it - name }

    private val _moving = MutableStateFlow<List<String>>(emptyList())

    /** The shaders whose clock moves now, by name, once for each surface: they are drawn frame after frame ([AnimateShader]). */
    val moving: StateFlow<List<String>> = _moving.asStateFlow()

    fun moving(name: String, on: Boolean) = _moving.update { if (on) it + name else it - name }

    /** The moment that the last effect of a shader kept still was made for ([KeptStill]), for tests. Main thread. */
    internal var keptAt = 0f

    /** How many effects read a still shader's scene from its picture so far ([KeepScene]). Main thread. */
    var fromPicture = 0
        private set

    fun readFromPicture() {
        fromPicture++
    }
}

/**
 * Whether a touch reaches the shaders drawn here (`screen.shader-touch`), read again when a setting changes. Off,
 * home's shader and a screen's are drawn as before the first touch, and a touch starts no frames for them.
 */
@Composable
private fun rememberShaderTouch(): Boolean {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { Config.get(context) }
    val version by config.version.collectAsStateWithLifecycle()
    return remember(config, version) { config[Keys.SHADER_TOUCH] }
}

/** The user's Maximum frame rate (`screen.shader-fps`, [ShaderClock.most]), read again when a setting changes. */
@Composable
internal fun rememberShaderFps(): Int {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { Config.get(context) }
    val version by config.version.collectAsStateWithLifecycle()
    return remember(config, version) { ShaderClock.most(config[Keys.SHADER_FPS]) }
}

/**
 * Waits for the frame that a shader drawn [fps] times a second is drawn at, and returns its time in ns ([ShaderPacer]).
 * [sleep] waits as long as it is given, in ms, or less for something that [ShaderPacer.hurry] was called for.
 * [screen] waits for the screen's next frame.
 */
internal suspend fun ShaderPacer.nextFrame(
    fps: Int, screen: suspend () -> Long = { withFrameNanos { it } }, sleep: suspend (Long) -> Unit = { delay(it) },
): Long {
    val ms = sleepMs(System.nanoTime(), fps)
    if (ms > 0L) sleep(ms)
    while (true) {
        val frame = screen()
        if (due(frame, fps)) return frame
    }
}

/**
 * Asks the screen for a rate that [fps] frames a second fit evenly while the layers in this are drawn ([ShaderClock.asks]):
 * Android 15 and newer. Nothing for a rate that every screen shows. What scrolls or moves over the shader still gets the
 * screen's highest rate, as Compose asks for that itself. Put it right before the layer that the shader is on.
 */
internal fun Modifier.asksScreen(fps: Int): Modifier {
    val asks = ShaderClock.asks(fps)
    return if (asks > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) preferredFrameRate(asks) else this
}

/**
 * The moment of its clock that a shader with [meta] is kept still at (`screen.shader-still`, [ShaderStill]), read again
 * when the setting changes. Null while it isn't kept still.
 */
@Composable
private fun rememberKeptStill(meta: ShaderMeta): KeptStill? {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { Config.get(context) }
    val version by config.version.collectAsStateWithLifecycle()
    val on = remember(config, version) { config[Keys.SHADER_STILL] }
    // Followed also while home is stopped ([KeptStill]).
    val count = ShaderStill.count.collectAsState()
    val keeps = ShaderStill.keeps(on, meta)
    return remember(meta, keeps, count) { if (keeps) KeptStill(meta, count) else null }
}

/**
 * The [moment] of its clock that a shader is kept still at. Read as the effect is made, not in composition: another one
 * makes the effect again at once, also while home is stopped, which draws nothing then. So home's first frame on return has
 * it; what is composed on return comes a frame later.
 */
private class KeptStill(private val meta: ShaderMeta, private val count: State<Int>) {
    val moment: Float get() = ShaderStill.moment(meta, count.value)
}

/** What a shader's drawing asks of the phone: its [phone] state for [ShaderClock], and where its [gravity] comes from. A test has its own. */
internal class ShaderSources(
    val phone: (Context) -> ShaderClock.Phone = ShaderPhone::of,
    val gravity: (Context) -> GravitySource = ::PhoneGravity,
)

internal val LocalShaderSources = staticCompositionLocalOf { ShaderSources() }

/**
 * `screen.shader` over a TTY surface (home on the grid, a full-screen screen): a [RenderEffect] on its
 * layer, so the shader works on what is drawn and the grid knows nothing of it. Nothing when [on] is
 * false, or when no shader can be drawn: no shader is set, it doesn't compile, it was turned off
 * (Kolahal crashed while it was on), a screen reader is on, or Android is older than 13.
 *
 * Put it first in the surface's modifier chain, before its background, so the shader covers it too.
 * [cols] and [left] are the grid's columns and where they start, in px, when the caller knows them
 * (otherwise what fits, in the middle).
 *
 * - The shader gets only the uniforms it declares ([ShaderMeta.KNOWN]).
 * - A still shader is drawn only when what it shows or a touch changes; one that is `@animated` as often as its `@fps`
 *   and `@settles` say, under the user's maximum ([ShaderClock.fps], [rememberShaderFps]), at the screen's own frames
 *   ([ShaderPacer]), while home is in front ([ShaderClock.moves]).
 * - A still shader that declares `date` is also drawn once a minute, while home is in front ([FollowDate]).
 * - One that declares `tilt` follows the phone's lean, under the same conditions as one that moves
 *   ([FollowTilt]). Nothing listens to the motion sensor for any other.
 * - One with parameters is also drawn when one changes, by hand or with the value it follows ([rememberLiveParams]).
 * - One that declares `battery` or `charging` is also drawn when they change ([FollowBattery]).
 * - One that declares `corner` gets the window's rounded corners when the surface is the whole window
 *   ([WindowCorner]); it is drawn no more often for it. One that declares `cutout` gets the camera's
 *   cutout at the top of the window the same way.
 * - A still shader, or one kept still, with its scene in a function of its own ([ShaderScene]) has it worked out once,
 *   kept as a picture and read from there until something the scene shows changes ([KeepScene]). Only here: a preview, a card and a widgets
 *   page's background are hardly drawn again for what is over them.
 * - [ShaderSafety] turns one off that Kolahal crashed with. A slow one is the user's to turn off.
 * - Two fingers held still for a second turn the shader off, whatever it does to the screen.
 * - With `screen.shader-touch` off ([rememberShaderTouch]) the shader gets no touch: it is drawn as before the first
 *   one ([ShaderFrame.untouched]), a touch doesn't draw it again or hurry its frames, and one whose only clock is the
 *   touch never moves ([ShaderClock.Pace.stands]). A touch still says that someone is looking ([ShaderClock.moves]),
 *   and the hold with two fingers still works. A change takes effect at once.
 * - With `screen.shader-still` on ([rememberKeptStill]) a moving shader is drawn as one frame, as a still one: again only
 *   when something it shows changes, and with another moment of its clock when [ShaderStill.count] goes up. It gets
 *   neither touch nor lean, and a parameter takes the value it follows at once.
 * - A shader loaded before is kept ([ShaderCache]): composed again, the surface doesn't read and compile
 *   it again, and has it in its first frame once it has been proven in this process.
 *
 * [home]: the surface is home's own. While a full-screen screen is over it ([ShaderPlay.covered]), its
 * shader stands still and isn't drawn again with the lean or the minute: the screen draws its own. Its
 * hold on the lean stays ([FollowTilt]), so the listener that it shares with the screen goes on when
 * the screen closes. The screen's host passes false.
 *
 * [over]: home's app selector, drawn over the shader's picture while one that isn't for text is drawn
 * ([OverShader]). [moves]: what moves by itself on home, kept from drawing the shader again ([MovesOverShader]).
 */
@Composable
internal fun rememberTtyShader(
    name: String,
    grid: TtyGrid,
    cols: Int = 0,
    left: Int = 0,
    on: Boolean = true,
    home: Boolean = true,
    over: OverShader? = null,
    moves: MovesOverShader? = null,
): Modifier {
    if (!on || name == ShaderCatalog.OFF) return Modifier
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return Modifier
    return shaderLayer(name, grid, cols, left, home, over, moves)
}

/** The shaders loaded last, for [rememberTtyShader]. */
private val loadedShaders = ShaderCache<LoadedShader>()

/** The shader proven last in this process ([ShaderSafety.proven]): its mark needs no write. Main thread. */
private var lastProven: String? = null

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun shaderLayer(
    name: String, grid: TtyGrid, cols: Int, left: Int, home: Boolean, over: OverShader?, moves: MovesOverShader?,
): Modifier {
    // A person listening to the screen isn't looking at it: nothing is drawn over it, and nothing costs power.
    if (rememberScreenReader()) return Modifier
    val context = LocalContext.current.applicationContext
    val safety = remember { ShaderSafety.get(context) }
    // Read again when a file changes, or a shader is turned off or on again.
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by safety.version.collectAsStateWithLifecycle()
    // One loaded before and proven since is drawn at once: [ArmWhileShown] finds nothing to write.
    val known = loadedShaders.get(name, files, trips)?.takeIf { it.id == lastProven }
    val loaded by produceState(known, name, files, trips) {
        val at = files to trips
        var ready: LoadedShader? = null
        try {
            // It finishes even when the shader changes meanwhile, so its mark in the store is known ([ShaderSafety.begin]).
            withContext(NonCancellable + Dispatchers.IO) {
                // One loaded before is marked as a load marks it, without being read and compiled again.
                ready = (known ?: loadedShaders.get(name, at.first, at.second))?.also { safety.begin(it.id) }
                    ?: LoadedShader.load(context, name, drawn = value)?.also { loadedShaders.put(name, at.first, at.second, it) }
            }
            value = ready
            awaitCancellation()
        } finally {
            // Never drawn: its mark goes. A surface that draws it keeps it until it stops ([ArmWhileShown]).
            ready?.let { safety.cancel(it.id) }
        }
    }
    val shader = loaded ?: return Modifier

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val touch = remember(shader) { ShaderTouch() }
    val clock = remember(shader) { ShaderTime() }
    val still = rememberKeptStill(shader.meta)
    val kept = still != null
    val touchOn = rememberShaderTouch() && !kept
    // Turned off, the last touch goes: turned on again, the shader starts as if never touched.
    LaunchedEffect(touch, touchOn) { if (!touchOn) touch.forget() }
    // Under a full-screen screen home isn't seen: its shader stands still there, and the screen draws its own.
    val hidden = home && ShaderPlay.covered.collectAsStateWithLifecycle().value > 0
    ActiveMark(shader.name)
    ArmWhileShown(shader.id, safety, lifecycle)
    ProveWhenShown(shader.id, safety, lifecycle)
    val most = rememberShaderFps()
    if (shader.meta.animated && !kept) AnimateShader(shader, clock, touch, most, hidden, touchOn)
    val day = remember(shader) { ShaderDay() }
    if ((!shader.meta.animated || kept) && shader.meta.uses(ShaderDate.NAME)) FollowDate(shader, day, hidden)
    if (shader.meta.tilt && !kept) FollowTilt(shader, touch, most)
    val battery = rememberShaderBattery(shader)
    val params = rememberLiveParams(shader, lines = true, glides = !kept)
    val corner = rememberWindowCorner()

    val inputs = remember(shader, grid, cols, left) {
        ShaderInputs(shader, grid, cols, left, params, shader.meta.once) { Shaders.report(context, shader.name, shader.id, it) }
    }
    BindPhoto(shader, inputs)
    if (shader.scene != null && (!shader.meta.animated || kept)) KeepScene(inputs, hidden)
    if (over != null) DrawOverShader(over, shader.meta)
    if (moves != null) {
        val fps = shader.fpsAt(most)
        val rate: (() -> Int)? = when {
            kept -> ({ 0 })
            shader.meta.animated -> ({ if (clock.moving) fps else 0 })
            else -> null
        }
        TellMovesOverShader(moves, shader.meta, key = listOf(clock, kept, fps), rate)
    }
    return (over?.surface ?: Modifier)
        .asksScreen(if (kept) 0 else shader.fpsAt(most))
        .shaderEffect(inputs, clock, touch, battery, corner, day, hidden, touchOn, still)
        .pointerInput(shader, touchOn) {
            watchTouches(
                // Off, a touch only says that someone is looking: the shader gets neither where nor when.
                onTouch = { if (touchOn) touch.at(it, clock.seconds) else touch.seen() },
                onPress = { if (touchOn) touch.pressed = it },
                onHold = { Shaders.offByHand(context) },
            )
        }
}

/** The effect of [inputs] over what this modifier is on. [hidden], [touchOn] and [still]: as [ShaderInputs.effect]. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun Modifier.shaderEffect(
    inputs: ShaderInputs, clock: ShaderTime, touch: ShaderTouch, battery: ShaderBattery, corner: WindowCorner,
    day: ShaderDay? = null, hidden: Boolean = false, touchOn: Boolean = true, still: KeptStill? = null,
): Modifier =
    graphicsLayer {
        renderEffect = if (size.width > 0f && size.height > 0f) {
            inputs.effect(size.width, size.height, clock, touch, battery, corner, day, hidden, touchOn, still?.moment)
        } else null
        clip = true
    }

/**
 * A shader's [code] over a small sample in the Shaders tab, drawn as [rememberTtyShader] draws it. Null until
 * it is compiled, and when it can't be drawn (it doesn't compile, a screen reader is on, or Android is
 * older than 13).
 *
 * It is only looked at, so it is kept out of what judges the shader on home: no mark in
 * [ShaderSafety], no line in the log and no touches. Home isn't drawn while it is.
 * It leans with the phone, as on home, until it goes or a minute has passed. With [moves] off it stands still.
 *
 * [minute]: a count that changes each minute (a card's clock tick). A still shader that declares `date` is
 * drawn again when it changes, so a scene follows the hour as on home ([FollowDate]) without a frame of its own.
 *
 * [touches]: a touch reaches it as on home, under `screen.shader-touch` ([rememberShaderTouch]), and keeps a
 * moving one moving. The hold with two fingers does nothing here: the shader isn't on.
 */
@Composable
internal fun rememberShaderPreview(
    name: String, code: String, grid: TtyGrid, cols: Int = 0, left: Int = 0, moves: Boolean = true, over: OverShader? = null,
    minute: Long? = null, touches: Boolean = false,
): Modifier? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return previewLayer(name, code, grid, cols, left, moves, over, minute, touches)
}

/**
 * The header of shader [name] ([ShaderMeta]), read from its file. Null for none ([ShaderCatalog.OFF]),
 * until it is read, and when its file can't be read. Read again when a shader file changes.
 */
@Composable
internal fun rememberShaderMeta(name: String?): ShaderMeta? {
    val context = LocalContext.current.applicationContext
    val files by Shaders.version.collectAsStateWithLifecycle()
    val meta by produceState<ShaderMeta?>(null, name, files) {
        value = if (name == null || name == ShaderCatalog.OFF) null
        else withContext(Dispatchers.IO) { Shaders.source(context, name)?.let(ShaderMeta::parse) }
    }
    return meta
}

/**
 * Home as a preview shows it with the shader [name] over it, turned on or not: nothing until it is read and compiled, and
 * while another is read, the one before. Drawn as home draws it: `screen.shader-touch` and `screen.shader-still` count, and
 * a still scene is worked out once. No touch of its own reaches home there: a page that has home as its picture passes them on
 * ([LocalShownShader]). [over]: as on home ([rememberTtyShader]).
 */
@Composable
internal fun rememberPeekShader(name: String, grid: TtyGrid, cols: Int = 0, left: Int = 0, over: OverShader? = null): Modifier {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return Modifier
    val context = LocalContext.current.applicationContext
    // Read again when its file changes, as after an edit in the editor's window.
    val files by Shaders.version.collectAsStateWithLifecycle()
    // The code with its name: the one before stays until this one is read, under its own name.
    val read by produceState<Pair<String, String>?>(null, name, files) {
        value = withContext(Dispatchers.IO) { Shaders.source(context, name) }?.let { name to it }
    }
    val (of, code) = read ?: return Modifier
    return previewParts(of, code, grid, cols, left, moves = true, over, minute = null, touches = true, lines = true, keeps = true, keepsScene = true)
        ?.also { ShownHere(it) }?.look ?: Modifier
}

/**
 * The shader of [code] as the live wallpaper draws it ([com.mtwabpin.kolahal.ui.wallpaper.ShaderWallpaper]), for a surface of
 * the theme's color with nothing on it: it knows that it is a wallpaper, its cell is the wallpaper's ([cell], in px), and it
 * doesn't fade toward the newest lines. Otherwise as [rememberPeekShader]. Null until it is compiled.
 */
@Composable
internal fun rememberWallpaperLook(name: String, code: String, grid: TtyGrid, cell: Pair<Float, Float>): Modifier? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return previewParts(
        name, code, grid, 0, 0, moves = true, null, minute = null, touches = true, lines = false, keeps = true, keepsScene = true, wallpaper = cell,
    )?.also { ShownHere(it) }?.look
}

/**
 * What a page whose picture is a shader knows of it: which one is drawn now, and where its touches go. The picture tells it
 * ([rememberPeekShader], [rememberWallpaperLook]).
 */
@Stable
internal class ShownShader {
    /** The shader drawn now; null until one is compiled, and where none can be. */
    var name by mutableStateOf<String?>(null)

    /** For the part of the page that takes the touches over the picture: the shader follows them there, and takes none. */
    var touches by mutableStateOf<Modifier>(Modifier)
}

/** The [ShownShader] of the page around, or null where nobody asks. */
internal val LocalShownShader = staticCompositionLocalOf<ShownShader?> { null }

/** Tells the page around ([LocalShownShader]) that [layers] is drawn, while it is. */
@Composable
private fun ShownHere(layers: ShaderLayers) {
    val shown = LocalShownShader.current ?: return
    SideEffect {
        shown.name = layers.name
        shown.touches = layers.touches
    }
    DisposableEffect(shown) {
        onDispose {
            shown.name = null
            shown.touches = Modifier
        }
    }
}

/**
 * The shader [name] drawn apart from where its touches are followed: [look] goes on the surface it draws over, [touches] on
 * one that every touch it should follow crosses. [touches] takes none of them.
 */
internal class ShaderLayers(val name: String, val look: Modifier, val touches: Modifier)

/**
 * [rememberShaderPreview] in two parts ([ShaderLayers]), for a shader drawn behind what takes the touches: a widgets
 * page's background ([com.mtwabpin.kolahal.ui.widgets.rememberPageShader]). Touches reach it as on home, under
 * `screen.shader-touch`. With [moves] off it stands still. [minute]: as [rememberShaderPreview]'s.
 * With [keeps], `screen.shader-still` keeps it still as it keeps home's.
 *
 * With a [mark], it is marked in [ShaderSafety] as the shader on home is, under that mark: before it compiles, and
 * while it is drawn, until it has been [seen] in front long enough. One that was drawn when Kolahal crashed or hung
 * is turned off at the next start. The caller doesn't draw one that was turned off.
 */
@Composable
internal fun rememberShaderLayers(
    name: String, code: String, grid: TtyGrid, moves: Boolean, minute: Long?, mark: ShaderSafety.Mark? = null,
    seen: Boolean = true, keeps: Boolean = false,
): ShaderLayers? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return previewParts(name, code, grid, 0, 0, moves, null, minute, touches = true, lines = false, mark = mark, seen = seen, keeps = keeps)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun previewLayer(
    name: String, code: String, grid: TtyGrid, cols: Int, left: Int, moves: Boolean, over: OverShader?, minute: Long? = null,
    touches: Boolean = false,
): Modifier? = previewParts(name, code, grid, cols, left, moves, over, minute, touches, lines = true)?.let { it.look.then(it.touches) }

/**
 * [previewLayer], its look and the watch on its touches apart ([ShaderLayers]). Without [touches], the watch is none.
 * [lines]: as [rememberLiveParams]'s, true for a preview of home. [mark], [seen] and [keeps]: as [rememberShaderLayers]'s; without a
 * mark, nothing is marked. [keepsScene]: a still scene is worked out once, and follows the day, as on home ([KeepScene], [FollowDate]). [wallpaper]: it is drawn as the
 * live wallpaper, whose cell this is; null over a page with text.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun previewParts(
    name: String, code: String, grid: TtyGrid, cols: Int, left: Int, moves: Boolean, over: OverShader?, minute: Long?,
    touches: Boolean, lines: Boolean, mark: ShaderSafety.Mark? = null, seen: Boolean = true, keeps: Boolean = false,
    keepsScene: Boolean = false, wallpaper: Pair<Float, Float>? = null,
): ShaderLayers? {
    if (rememberScreenReader()) return null
    val context = LocalContext.current.applicationContext
    val safety = if (mark != null) remember(context) { ShaderSafety.get(context) } else null
    val loaded by produceState<LoadedShader?>(null, name, code) {
        if (safety == null || mark == null) {
            value = withContext(Dispatchers.IO) { LoadedShader.compile(name, code) }
            return@produceState
        }
        var ready: LoadedShader? = null
        try {
            // It finishes even when the shader changes meanwhile, so its mark in the store is known ([ShaderSafety.begin]).
            withContext(NonCancellable + Dispatchers.IO) {
                // With its photo, as [LoadedShader.load] reads it.
                ready = LoadedShader.compile(name, code, safety, mark)?.also { ShaderImages.read(context, name, it.meta) }
            }
            value = ready
            awaitCancellation()
        } finally {
            // Never drawn: its mark goes. A surface that draws it keeps it until it stops ([ArmWhileShown]).
            ready?.let { safety.cancel(it.id, mark) }
        }
    }
    val shader = loaded ?: return null
    if (safety != null && mark != null) {
        // Marked while it is drawn, seen or not: a page beside the one in front is drawn too. Proven only once seen.
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        ArmWhileShown(shader.id, safety, lifecycle, mark)
        ProveWhenShown(shader.id, safety, lifecycle, mark, seen)
    }
    val touch = remember(shader) { ShaderTouch() }
    // Without touches it is drawn as it always was here; with them, as home draws it.
    val still = if (keeps) rememberKeptStill(shader.meta) else null
    val kept = still != null
    val touchOn = if (touches) rememberShaderTouch() && !kept else true
    // Turned off, the last touch goes, as on home.
    if (touches) LaunchedEffect(touch, touchOn) { if (!touchOn) touch.forget() }
    // A one-off shader shows what it is at a moment in the middle, until it moves: again and again here.
    val clock = remember(shader) { ShaderTime((shader.meta.once ?: 0f) * 0.4f) }
    val most = rememberShaderFps()
    if (shader.meta.animated && moves && !kept) AnimateShader(shader, clock, touch, most, touchOn = touchOn)
    if (shader.meta.tilt && moves && !kept) FollowTilt(shader, touch, most)
    val battery = rememberShaderBattery(shader)
    val params = rememberLiveParams(shader, lines, glides = !kept)
    // The sample in a shader's details is smaller than the window: its corner is 0. Settings' preview of home is the whole window.
    val corner = rememberWindowCorner()
    val inputs = remember(shader, grid, cols, left, wallpaper) { ShaderInputs(shader, grid, cols, left, params, shader.meta.once, wallpaper) { } }
    BindPhoto(shader, inputs)
    if (keepsScene && shader.scene != null && (!shader.meta.animated || kept)) KeepScene(inputs, hidden = false)
    // A still that follows the day reads the minute as it draws ([ShaderInputs.effect]): a new minute draws it again.
    val day = remember(shader) { ShaderDay() }
    if (minute != null) SideEffect { day.minute = minute.toInt() }
    val byDay = keepsScene && (!shader.meta.animated || kept) && shader.meta.uses(ShaderDate.NAME)
    if (byDay) FollowDate(shader, day, hidden = false)
    if (over != null) DrawOverShader(over, shader.meta)
    val look = (over?.surface ?: Modifier).asksScreen(if (kept || !moves) 0 else shader.fpsAt(most))
        .shaderEffect(inputs, clock, touch, battery, corner, day.takeIf { minute != null || byDay }, touchOn = touchOn, still = still)
    if (!touches) return ShaderLayers(shader.name, look, Modifier)
    return ShaderLayers(shader.name, look, Modifier.pointerInput(shader, touchOn) {
        watchTouches(
            // Off, a touch only says that someone is looking: the shader gets neither where nor when.
            onTouch = { if (touchOn) touch.at(it, clock.seconds) else touch.seen() },
            onPress = { if (touchOn) touch.pressed = it },
            onHold = { },
        )
    })
}

/** The shaders compiled for cards ([rememberShaderStill]), kept apart so a card never pushes home's out of [loadedShaders]. */
private val stillShaders = ShaderCache<LoadedShader>(max = 4)

/**
 * A still of the installed shader [name], as a card's ground on home's widgets pages
 * ([com.mtwabpin.kolahal.ui.widgets.CardScene]): drawn as [rememberTtyShader] draws it, with its clock at 0.
 * Null until it is compiled, and when it can't be drawn: it isn't installed ([Shaders.miss]), or not as kolahal-scripts
 * shares it, it is no scene ([StatScenes.isScene]), it was turned off ([ShaderSafety.isTripped]), a screen reader is
 * on, or Android is older than 13.
 *
 * Only those installed from kolahal-scripts that nobody edited ([ShaderStore.cardCode]): they are tested before they are
 * shared. A card's shader is drawn beside home's and the pages', and has no mark of its own in
 * [ShaderSafety], so a user's own shader on a card could be neither marked nor turned off after a crash.
 * - It is compiled once for every card: home's own is used when it is the same code, else one kept for cards
 *   ([stillShaders]). Nothing is marked. The log says once that a shader is no scene, and one that isn't installed is
 *   noted as asked for by [plugin], the plugin whose card names it ([Shaders.miss]).
 * - No touches, and no lean or clock of its own. [minute]: a count that changes each minute (the cards' clock
 *   tick); a scene that declares `date` is drawn again when it changes, so it follows the hour as on home.
 */
@Composable
internal fun rememberShaderStill(name: String, grid: TtyGrid, minute: Long, plugin: String? = null): Modifier? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
    return stillLayer(name, grid, minute, plugin)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun stillLayer(name: String, grid: TtyGrid, minute: Long, plugin: String?): Modifier? {
    if (rememberScreenReader()) return null
    val context = LocalContext.current.applicationContext
    val safety = remember { ShaderSafety.get(context) }
    // Read again when a file changes, or a shader is turned off or on again.
    val files by Shaders.version.collectAsStateWithLifecycle()
    val trips by safety.version.collectAsStateWithLifecycle()
    val loaded by produceState<LoadedShader?>(null, name, files, trips) {
        value = withContext(Dispatchers.IO) { LoadedShader.still(context, name, files, trips, plugin) }
    }
    val shader = loaded ?: return null
    val touch = remember(shader) { ShaderTouch() }
    val clock = remember(shader) { ShaderTime() }
    val battery = rememberShaderBattery(shader)
    val params = rememberLiveParams(shader, lines = false)
    val corner = rememberWindowCorner()
    // No photo on a card: one whose photo is optional draws as it does without one, in the theme's colors (a clear
    // child, 0, 0), even when home has one; one that needs a photo is no scene ([StatScenes.isScene]).
    val inputs = remember(shader, grid) { ShaderInputs(shader, grid, 0, 0, params, shader.meta.once) { }.apply { photo = null } }
    // A still that follows the day reads the minute as it draws ([ShaderInputs.effect]): a new minute draws it again.
    val day = remember(shader) { ShaderDay() }
    SideEffect { day.minute = minute.toInt() }
    return Modifier.shaderEffect(inputs, clock, touch, battery, corner, day)
}

/**
 * The one-off shader that plays ([ShaderPlay]), over the surface and the shader it has: put it before
 * that one. Nothing while none plays, when [on] is false, with a screen reader on, in battery saver, with
 * animations off, when the phone is hot or nearly out of battery, and on an Android older than 13.
 *
 * What it draws, its clock and its end are kept by the play ([ShaderPlay.Playing]): one that takes another's place
 * ([ShaderPlay.play]'s `replace`) is a new play, which starts from 0. Another shader's is no longer drawn; the same
 * shader's code, compiled for the play before, draws the new one until its own is ready.
 *
 * It is marked in [ShaderSafety] while it plays, as the shader on home is: one that was playing when Kolahal
 * crashed or hung is turned off, and doesn't play again at the next word or request until its code changes
 * or a shader is turned on ([ShaderSafety.turnedOn]).
 */
@Composable
internal fun rememberPlayedShader(cols: Int = 0, left: Int = 0, on: Boolean = true): Modifier {
    if (!on || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return Modifier
    val playing by ShaderPlay.current.collectAsStateWithLifecycle()
    return playing?.let { playedLayer(it, rememberTtyGrid(), cols, left) } ?: Modifier
}

/** [rememberPlayedShader] for home, where a full-screen screen over it plays it instead. */
@Composable
internal fun rememberPlayedOnHome(cols: Int = 0, left: Int = 0, on: Boolean = true): Modifier {
    val covered by ShaderPlay.covered.collectAsStateWithLifecycle()
    return rememberPlayedShader(cols, left, on && covered == 0)
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun playedLayer(playing: ShaderPlay.Playing, grid: TtyGrid, cols: Int, left: Int): Modifier {
    if (rememberScreenReader()) {
        LaunchedEffect(playing) { ShaderPlay.done(playing) }
        return Modifier
    }
    val context = LocalContext.current.applicationContext
    val safety = remember { ShaderSafety.get(context) }
    val loaded by produceState<LoadedShader?>(null, playing) {
        var ready: LoadedShader? = null
        try {
            // It finishes even when it is done meanwhile, so its mark in the store is known ([ShaderSafety.begin]).
            withContext(NonCancellable + Dispatchers.IO) { ready = LoadedShader.play(context, playing.name) }
            if (ready == null) ShaderPlay.done(playing) else value = ready
            awaitCancellation()
        } finally {
            // Never drawn: its mark goes. While it is drawn, [ArmWhileShown] keeps it.
            ready?.let { safety.cancel(it.id) }
        }
    }
    val shader = loaded?.takeIf { it.name == playing.name } ?: return Modifier
    val seconds = playing.seconds ?: shader.meta.once ?: return Modifier
    val touch = remember(playing) { ShaderTouch() }
    // It goes on from where it was, when it was drawn elsewhere before (home, the Shaders screen).
    val clock = remember(playing) { ShaderTime(playing.elapsed) }
    val sources = LocalShaderSources.current
    val shown = LocalTerminalShown.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // A setting that changes meanwhile doesn't start it again.
    val fps by rememberUpdatedState(shader.fpsAt(rememberShaderFps()))
    ActiveMark(shader.name)
    ArmWhileShown(shader.id, safety, lifecycle)
    LaunchedEffect(playing, shader, shown, focused) {
        if (!shown || !focused) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val late = System.currentTimeMillis() - playing.at > ShaderPlay.WAIT_MS
            if (!late && ShaderClock.moves(sources.phone(context), 0L)) {
                val pacer = ShaderPacer()
                while (clock.seconds < seconds) {
                    val rate = fps
                    // After a pause it goes on where it was. It is over soon, so a warm phone doesn't slow it down.
                    clock.step(pacer.drawn(pacer.nextFrame(rate), rate).coerceAtMost(ShaderPlay.STEP_NS))
                    playing.elapsed = clock.seconds
                }
            }
            ShaderPlay.done(playing)
        }
    }
    val battery = rememberShaderBattery(shader)
    val params = rememberLiveParams(shader, lines = true)
    val corner = rememberWindowCorner()
    // Made again for each play, so an error while it draws ends this play, not one it took the place of.
    val inputs = remember(shader, grid, cols, left, seconds, playing) {
        ShaderInputs(shader, grid, cols, left, params, seconds) { ShaderPlay.done(playing) }
    }
    BindPhoto(shader, inputs)
    return Modifier.asksScreen(fps).shaderEffect(inputs, clock, touch, battery, corner)
}

/**
 * Gives [inputs] the photo picked for [shader] ([ShaderImages]), read off the main thread, and again when one is
 * picked or removed: the shader is drawn again with it. Until it is read, and with none, it draws as without one.
 * Nothing for a shader that takes no photo.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun BindPhoto(shader: LoadedShader, inputs: ShaderInputs) {
    if (!inputs.usesPhoto) return
    val context = LocalContext.current.applicationContext
    val photos by ShaderImages.version.collectAsStateWithLifecycle()
    LaunchedEffect(inputs, photos) {
        inputs.photo = withContext(Dispatchers.IO) { ShaderImages.read(context, shader.name, shader.meta) }
    }
}

/**
 * Keeps the picture of the scene that [inputs] draws ([ShaderInputs.keepScene]) while home can be seen. The picture is
 * let go when home stops: it is as large as the screen, and costs one draw to make again. On a surface that is [hidden]
 * under a full-screen screen no new one is made, and the one it has stays, so nothing is drawn again as the screen
 * opens or closes.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun KeepScene(inputs: ShaderInputs, hidden: Boolean) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // No longer kept still, a moving shader doesn't need it.
    DisposableEffect(inputs) { onDispose { inputs.dropScene() } }
    LaunchedEffect(inputs, hidden) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            try {
                if (hidden) awaitCancellation() else inputs.keepScene()
            } finally {
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) inputs.dropScene()
            }
        }
    }
}

/** Says in [ActiveShaders] that [name] is drawn. */
@Composable
private fun ActiveMark(name: String) {
    DisposableEffect(name) {
        ActiveShaders.add(name)
        onDispose { ActiveShaders.remove(name) }
    }
}

/**
 * While the shader [id] is on screen, it is marked in the store under [mark], until it has run well for a while
 * ([ShaderSafety.arm]).
 */
@Composable
internal fun ArmWhileShown(
    id: String, safety: ShaderSafety, lifecycle: Lifecycle, mark: ShaderSafety.Mark = ShaderSafety.Mark.HOME,
) {
    DisposableEffect(id, lifecycle, mark) {
        var armed = false
        fun arm(on: Boolean) {
            if (armed == on) return
            armed = on
            if (on) safety.arm(id, mark) else safety.disarm(id, mark)
        }
        // The observer hears what it missed at once, so a screen that is already up is armed here.
        val watch = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> arm(true)
                Lifecycle.Event.ON_STOP -> arm(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(watch)
        onDispose {
            lifecycle.removeObserver(watch)
            arm(false)
        }
    }
}

/**
 * Says that the shader [id] is proven under [mark] once it has been in front for [PROVEN_MS] while [seen]: a later
 * crash isn't blamed on it. How fast it is is not judged: one that is slow is for the user to turn off.
 */
@Composable
internal fun ProveWhenShown(
    id: String, safety: ShaderSafety, lifecycle: Lifecycle, mark: ShaderSafety.Mark = ShaderSafety.Mark.HOME,
    seen: Boolean = true,
) {
    LaunchedEffect(id, lifecycle, mark, seen) {
        if (!seen) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(PROVEN_MS)
            safety.proven(id, mark)
            // Home's own: [shaderLayer] draws it at once when it is composed again.
            if (mark == ShaderSafety.Mark.HOME) lastProven = id
        }
    }
}

/**
 * Moves the shader's [clock] while home is in front, when the phone's state allows it ([ShaderClock.moves]).
 * Not while the surface is [hidden] under a full-screen screen. As often as its header asks, [most] times a second at most
 * ([ShaderClock.fps]): a touch on one that reads it brings the next frame at once, and one whose only clock is the touch waits for one.
 * With [touchOn] off no touch hurries it, and one whose only clock is the touch never moves: nothing runs for it.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun AnimateShader(
    shader: LoadedShader, clock: ShaderTime, touch: ShaderTouch, most: Int, hidden: Boolean = false, touchOn: Boolean = true,
) {
    val context = LocalContext.current
    val sources = LocalShaderSources.current
    val shown = LocalTerminalShown.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(shader, shown, focused, hidden, touchOn, most) {
        if (!shown || !focused || hidden) return@LaunchedEffect
        val pace = ShaderClock.Pace.of(shader.meta, touchOn)
        if (pace.stands) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val pacer = ShaderPacer()
            var fps: Int? = null
            var checkedAt: Long? = null
            var allowed = false
            var warm = false
            try {
                while (true) {
                    val rate = fps
                    val now = if (rate == null) withFrameNanos { it } else pacer.nextFrame(rate) { ms ->
                        // It sleeps until just before the frame it wants, or until a touch that wants one sooner.
                        if (!ShaderClock.touchHurries(pace, rate, most, warm)) delay(ms)
                        else if (untilTouch(touch, ms)) pacer.hurry()
                    }
                    if (checkedAt.let { it == null || now - it >= CHECK_MS * 1_000_000L }) {
                        val phone = sources.phone(context)
                        allowed = ShaderClock.moves(phone, SystemClock.uptimeMillis() - touch.uptime)
                        warm = phone.warm
                        checkedAt = now
                    }
                    val next = if (allowed) ShaderClock.fps(pace, touch.sinceMs(), most, warm) else null
                    fps = next
                    moving(shader, clock, next != null)
                    if (next != null) {
                        clock.step(pacer.drawn(now, next))
                    } else {
                        // Still. With its touch settled, or none yet, nothing changes until the next one. Otherwise it costs
                        // nothing either: a touch, or the phone charging, starts it again.
                        if (allowed) untilTouch(touch, null) else delay(IDLE_CHECK_MS)
                        pacer.restart()
                        checkedAt = null
                    }
                }
            } finally {
                moving(shader, clock, false)
            }
        }
    }
}

/** Says whether [shader]'s [clock] moves now, there and in [ActiveShaders.moving]. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun moving(shader: LoadedShader, clock: ShaderTime, on: Boolean) {
    if (clock.moving == on) return
    clock.moving = on
    ActiveShaders.moving(shader.name, on)
}

/** Waits for the next touch on the surface, or [ms] at most (null: as long as it takes). True when one came. */
private suspend fun untilTouch(touch: ShaderTouch, ms: Long?): Boolean {
    val at = touch.uptime
    val next = suspend { snapshotFlow { touch.uptime }.first { it != at } }
    return (if (ms == null) next() else withTimeoutOrNull(ms) { next() }) != null
}

/** How many frames a second it is drawn at most, under the user's maximum [most]: 0 when it doesn't move by itself. */
private fun LoadedShader.fpsAt(most: Int): Int =
    if (!meta.animated && meta.once == null) 0 else ShaderClock.fps(ShaderClock.Pace.of(meta), 0L, most) ?: 0

/**
 * Draws a still shader, or one kept still, that declares `date` again at each full minute, while home is in front:
 * a sky follows the day without a frame loop. No timer runs behind another screen or app, or while the
 * surface is [hidden] under a full-screen screen.
 */
@Composable
private fun FollowDate(shader: LoadedShader, day: ShaderDay, hidden: Boolean) {
    val shown = LocalTerminalShown.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(shader, shown, focused, hidden) {
        if (!shown || !focused || hidden) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                // Coming back to home counts too: the minute may have passed meanwhile.
                day.minute++
                delay(ShaderDate.untilNextMinute(System.currentTimeMillis()))
            }
        }
    }
}

/**
 * Keeps the phone's lean live ([LiveTilt]) for a shader that declares `tilt`, while home is in front and
 * the phone's state allows a moving shader ([ShaderClock.moves]), as often as the shader needs it ([ShaderClock.tiltFps],
 * for [most]). Otherwise it lets go: the lean goes back to 0, and nothing runs until a touch, or until the battery's level or the charger changes.
 * Home under a full-screen screen keeps its hold, and the screen's surface holds it too: one listener.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun FollowTilt(shader: LoadedShader, touch: ShaderTouch, most: Int) {
    val context = LocalContext.current
    val sources = LocalShaderSources.current
    val shown = LocalTerminalShown.current
    val focused = LocalWindowInfo.current.isWindowFocused
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val fps by rememberUpdatedState(ShaderClock.tiltFps(ShaderClock.Pace.of(shader.meta), shader.meta.animated, most))
    LaunchedEffect(shader, shown, focused) {
        if (!shown || !focused) return@LaunchedEffect
        val status = DeviceStatus.get(context).status
        fun power(s: Status) = s.charging to s.batteryPct
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                while (true) {
                    val touched = touch.uptime
                    val powered = power(status.value)
                    if (ShaderClock.moves(sources.phone(context), SystemClock.uptimeMillis() - touched)) {
                        LiveTilt.hold(context, touch, fps, sources.gravity)
                        delay(CHECK_MS)
                    } else {
                        LiveTilt.release(touch)
                        // A drag on a phone that stays in battery saver asks once a second, not at each move.
                        delay(IDLE_CHECK_MS)
                        merge(
                            snapshotFlow { touch.uptime != touched },
                            status.map { power(it) != powered },
                        ).first { it }
                    }
                }
            } finally {
                LiveTilt.release(touch)
            }
        }
    }
}

/** The battery for [shader], which follows it when it declares it ([FollowBattery]). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberShaderBattery(shader: LoadedShader): ShaderBattery {
    val context = LocalContext.current
    val battery = remember(shader) { ShaderBattery(DeviceStatus.get(context).status.value) }
    val uses = shader.meta.uses(ShaderMeta.BATTERY) || shader.meta.uses(ShaderMeta.CHARGING)
    if (uses) FollowBattery(shader, battery)
    return battery
}

/** Keeps [battery] at the status the header shows, so it has no receiver of its own. Only a value that changes draws the shader again. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun FollowBattery(shader: LoadedShader, battery: ShaderBattery) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(shader) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            DeviceStatus.get(context).status.collect { battery.set(it) }
        }
    }
}

/** A shader's parameters as they are drawn, in its header's order. Read as it draws, so a change draws it again. */
private class LiveParams(start: List<Float>) {
    private val states = start.map { mutableFloatStateOf(it) }

    operator fun get(i: Int): Float = states[i].floatValue

    operator fun set(i: Int, value: Float) {
        states[i].floatValue = value
    }

    fun all(): List<Float> = states.map { it.floatValue }
}

/**
 * [shader]'s parameters: what people set ([ShaderParams]), at once, as a slider is dragged; and for one that
 * follows a value ([ShaderValues]), that value, to which it glides in [GLIDE_MS] when it changes. One of
 * several words changes at once, and so does each without [glides].
 *
 * [lines]: whether the newest lines are on this surface, or it is a preview of one that has them. How much the shader gives way to
 * them is the setting for all shaders there ([ShaderParams.fade]), which changes at once too. Elsewhere, behind a widgets page or on a
 * card, the setting changes nothing and draws nothing again.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberLiveParams(shader: LoadedShader, lines: Boolean, glides: Boolean = true): LiveParams {
    val context = LocalContext.current.applicationContext
    val params = shader.meta.params
    val status = remember(context) { DeviceStatus.get(context).status }
    val live = remember(shader) {
        val phone = valuesPhone(status.value)
        LiveParams(params.map { ShaderParams.now(shader.name, it, phone, lines) })
    }
    if (params.isEmpty()) return live
    val fade = if (lines) ShaderParams.fade else flowOf(null)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // Kept still, it takes a new value also while home is stopped, for the first frame on return, as its moment ([KeptStill]).
    if (!glides) LaunchedEffect(shader, live) {
        combine(ShaderValues.given, status, fade) { _, now, _ -> valuesPhone(now) }.collect { phone ->
            params.forEachIndexed { i, param -> live[i] = ShaderParams.now(shader.name, param, phone, lines) }
        }
    }
    LaunchedEffect(shader, live, glides) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val aims = live.all().toFloatArray()
            val running = arrayOfNulls<Job>(params.size)
            // The time of day moves each minute.
            val minutes = flow {
                while (true) {
                    emit(Unit)
                    delay(ShaderDate.untilNextMinute(System.currentTimeMillis()))
                }
            }
            val settings = combine(ShaderParams.values, ShaderParams.follows, ShaderParams.formulas, fade) { _, _, _, _ -> }
            combine(settings, ShaderValues.given, status, minutes) { _, _, now, _ -> valuesPhone(now) }
                .collect { phone ->
                    params.forEachIndexed { i, param ->
                        val followed = ShaderParams.followed(shader.name, param, phone, lines)
                        val aim = followed ?: ShaderParams.of(shader.name, param, lines)
                        if (aim == aims[i]) return@forEachIndexed
                        aims[i] = aim
                        running[i]?.cancel()
                        // A step too small to see, such as a minute of the day, isn't worth frames.
                        val far = abs(aim - live[i]) > (param.max - param.min) * 0.02f
                        if (!glides || followed == null || param.choices.isNotEmpty() || !far) live[i] = aim
                        else running[i] = launch { animate(live[i], aim, animationSpec = tween(GLIDE_MS)) { x, _ -> live[i] = x } }
                    }
                }
        }
    }
    return live
}

/** How long a parameter takes to the value it follows. */
private const val GLIDE_MS = 2_000

/** The phone for [ShaderValues], at [status] and now. */
private fun valuesPhone(status: Status): ShaderValues.Phone =
    ShaderValues.Phone((status.batteryPct ?: 100) / 100f, status.charging, LocalTime.now())

/** The window's corner and camera cutout for a shader on this surface ([WindowCorner]). */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberWindowCorner(): WindowCorner {
    val view = LocalView.current
    return remember(view) { WindowCorner(view) }
}

/**
 * The radius of the window's rounded corners, in px, for the `corner` uniform: the largest of the four that
 * Android reports for the window ([android.view.WindowInsets.getRoundedCorner], Android 12 and newer, so always
 * here), when the surface is as large as the window. A smaller surface, as the sample in a shader's details, gets 0.
 *
 * It also has the camera's cutout at the top of the window, for the `cutout` uniform ([cutout]).
 *
 * Both are read once the window has its insets, and again when its size is another: a rotation moves the camera to a side,
 * and a fold takes home's window to a display with other corners.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class WindowCorner(private val view: View) {
    private var radius: Float? = null
    private var top: Rect? = null

    /** The window's size that [radius] and [top] were read at. */
    private var readW = -1
    private var readH = -1

    /** Forgets what was read when [root]'s size is another. */
    private fun sized(root: View) {
        if (readW == root.width && readH == root.height) return
        readW = root.width
        readH = root.height
        radius = null
        top = null
    }

    /** The radius for a surface [w] × [h] px. Not a state: reading it draws nothing again. */
    fun of(w: Float, h: Float): Float {
        val root = view.rootView
        if (root.width <= 0 || w < root.width - 1f || h < root.height - 1f) return 0f
        sized(root)
        radius?.let { return it }
        val insets = view.rootWindowInsets ?: return 0f
        return CORNERS.maxOf { insets.getRoundedCorner(it)?.radius ?: 0 }.toFloat().also { radius = it }
    }

    /**
     * The camera's cutout at the top of the window for a surface [w] × [h] px, into [out]: left, top, right,
     * bottom, in px ([android.view.DisplayCutout.getBoundingRectTop]). All 0 when there is none, as in landscape
     * where the camera is at a side, and when the surface is smaller than the window. Not a state either.
     */
    fun cutout(w: Float, h: Float, out: FloatArray) {
        out.fill(0f)
        val root = view.rootView
        if (root.width <= 0 || w < root.width - 1f || h < root.height - 1f) return
        sized(root)
        val r = top ?: (view.rootWindowInsets ?: return).let { it.displayCutout?.boundingRectTop ?: Rect() }.also { top = it }
        if (r.isEmpty) return
        out[0] = r.left.toFloat()
        out[1] = r.top.toFloat()
        out[2] = r.right.toFloat()
        out[3] = r.bottom.toFloat()
    }

    private companion object {
        val CORNERS = intArrayOf(
            RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
            RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT,
        )
    }
}

/** The shader's own clock, in seconds: it moves only while the shader is animated and home is in front. */
private class ShaderTime(start: Float = 0f) {
    private val elapsed = ShaderClock.Elapsed(start)

    var seconds by mutableFloatStateOf(start)
        private set

    /** Moves it on by [ns]. */
    fun step(ns: Long) {
        elapsed.add(ns)
        seconds = elapsed.seconds
    }

    /** It moves now, so the shader is drawn again and again as it is. */
    var moving by mutableStateOf(false)
}

/** Counts the minutes a still shader with `date` was drawn for: a change draws it again. */
private class ShaderDay {
    var minute by mutableIntStateOf(0)
}

/** The battery as a shader reads it. It starts at [status]. */
private class ShaderBattery(status: Status) {
    /** How full it is, 0 to 1. Full while it isn't known. */
    var level by mutableFloatStateOf(1f)
        private set

    /** 1 while the phone is plugged in, else 0. */
    var charging by mutableFloatStateOf(0f)
        private set

    init {
        set(status)
    }

    fun set(status: Status) {
        level = (status.batteryPct ?: 100).coerceIn(0, 100) / 100f
        charging = if (status.charging) 1f else 0f
    }
}

/** The last touch on the surface, in px, and when it came on the shader's clock. */
private class ShaderTouch {
    var x by mutableFloatStateOf(-1f)
        private set
    var y by mutableFloatStateOf(-1f)
        private set

    /** [ShaderTime.seconds] at the touch; below 0 when there was none. */
    var atSeconds by mutableFloatStateOf(-1f)
        private set

    /** When the last touch came, by the phone's uptime. Turning a shader on counts as a touch. */
    var uptime by mutableLongStateOf(SystemClock.uptimeMillis())
        private set

    /** A finger is down on the surface. */
    var pressed by mutableStateOf(false)

    /** How long since the last touch, in ms; null before the first. Turning the shader on isn't one. */
    fun sinceMs(): Long? = if (atSeconds < 0f) null else SystemClock.uptimeMillis() - uptime

    fun at(position: Offset, seconds: Float) {
        x = position.x
        y = position.y
        atSeconds = seconds
        uptime = SystemClock.uptimeMillis()
    }

    /** A touch that doesn't reach the shader (`screen.shader-touch` off): only when it came, so a moving shader goes on. */
    fun seen() {
        uptime = SystemClock.uptimeMillis()
    }

    /** As if there was no touch: no place and no finger down. When the last touch came stays. */
    fun forget() {
        x = -1f
        y = -1f
        atSeconds = -1f
        pressed = false
    }
}

/** A shader ready to draw: compiled, with the uniforms it declares. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LoadedShader(
    val id: String, val name: String, val meta: ShaderMeta, val runtime: RuntimeShader,
    /** Its scene apart from the rest, for one that has it in a function of its own. Read from its picture only while it stands still. Only [load] looks for it. */
    val scene: ShaderScene? = null,
) {
    /**
     * The two programs of [scene], compiled when they are first asked for: not on the main thread. Null without a
     * scene, and when one doesn't compile: then the shader is drawn whole.
     */
    val programs: ScenePrograms? by lazy {
        try {
            scene?.let { ScenePrograms(RuntimeShader(it.scene), RuntimeShader(it.over)) }
        } catch (_: RuntimeException) {
            null
        }
    }

    companion object {
        /**
         * The shader [name], or null when it can't be drawn. Why goes in the log, once. [drawn]: the one the surface has
         * now, which goes on, clock and all, when its code is the same: another shader's file changed. Not on the main thread.
         */
        fun load(context: Context, name: String, drawn: LoadedShader? = null): LoadedShader? {
            Shaders.recover(context)
            val source = Shaders.source(context, name) ?: return null
            val id = ShaderSafety.id(name, source)
            val safety = ShaderSafety.get(context)
            if (safety.isTripped(id)) return null
            ShaderMeta.problems(source).firstOrNull()?.let {
                Shaders.report(context, name, id, it)
                return null
            }
            // Marked before it compiles: a crash in the compiler turns it off at the next start, too.
            safety.begin(id)
            if (drawn?.id == id) return drawn
            val runtime = try {
                RuntimeShader(source)
            } catch (e: RuntimeException) {
                safety.cancel(id)
                Shaders.report(context, name, id, ShaderMeta.compileError(e.message.orEmpty()).toString())
                return null
            }
            val meta = ShaderMeta.parse(source)
            // Before the first frame, or it would show the shader without its photo ([ShaderInputs.photo]).
            ShaderImages.read(context, name, meta)
            return LoadedShader(id, name, meta, runtime, ShaderScene.of(source))
        }

        /**
         * The one-off shader [name] to play ([ShaderPlay]), marked as [load] marks one, and nothing logged. Null
         * when it isn't one, can't be drawn, or was turned off ([ShaderSafety.isTripped]). Not on the main thread.
         */
        fun play(context: Context, name: String): LoadedShader? {
            Shaders.recover(context)
            val source = Shaders.source(context, name) ?: return null
            val id = ShaderSafety.id(name, source)
            val safety = ShaderSafety.get(context)
            if (safety.isTripped(id) || ShaderMeta.problems(source).isNotEmpty()) return null
            val meta = ShaderMeta.parse(source)
            if (meta.once == null) return null
            // Marked before it compiles: a crash in the compiler turns it off at the next start, too.
            safety.begin(id)
            val runtime = try {
                RuntimeShader(source)
            } catch (_: RuntimeException) {
                safety.cancel(id)
                return null
            }
            return LoadedShader(id, name, meta, runtime)
        }

        /** The shader [name] with [code], for a preview: nothing is marked or logged. Null when it can't be drawn. Not on the main thread. */
        fun compile(name: String, code: String): LoadedShader? {
            if (ShaderMeta.problems(code).isNotEmpty()) return null
            val runtime = try {
                RuntimeShader(code)
            } catch (_: RuntimeException) {
                return null
            }
            return LoadedShader(ShaderSafety.id(name, code), name, ShaderMeta.parse(code), runtime)
        }

        /**
         * As [compile], marked in [safety] under [mark] before it compiles, as [load] marks home's: a crash in the
         * compiler turns it off at the next start, too. Nothing is logged. Not on the main thread.
         */
        fun compile(name: String, code: String, safety: ShaderSafety, mark: ShaderSafety.Mark): LoadedShader? {
            if (ShaderMeta.problems(code).isNotEmpty()) return null
            val id = ShaderSafety.id(name, code)
            safety.begin(id, mark)
            return compile(name, code) ?: run {
                safety.cancel(id, mark)
                null
            }
        }

        /**
         * The shader [name] for a card ([rememberShaderStill]), at the
         * versions [files] and [trips]: home's when it is loaded with the same code, else one compiled once and
         * kept ([stillShaders]). Nothing is marked. Null when it isn't installed as kolahal-scripts shares it (one
         * that isn't here at all is noted as asked for by [plugin], the one whose card names it: [Shaders.miss]), is no
         * scene (that goes in the log, once), can't be drawn or was turned off. Not on the main thread.
         */
        fun still(context: Context, name: String, files: Int, trips: Int, plugin: String? = null): LoadedShader? {
            val code = ShaderStore(context).cardCode(name) ?: run {
                if (plugin != null && !Shaders.exists(name)) Shaders.miss(name, plugin)
                return null
            }
            val id = ShaderSafety.id(name, code)
            if (ShaderSafety.get(context).isTripped(id)) return null
            val kept = loadedShaders.get(name, files, trips)?.takeIf { it.id == id }
                ?: stillShaders.get(name, files, trips)
            StatScenes.problem(name, kept?.meta ?: ShaderMeta.parse(code))?.let {
                Shaders.reportScene(context, name, it)
                return null
            }
            if (kept != null) return kept
            return compile(name, code)?.also { stillShaders.put(name, files, trips, it) }
        }
    }
}

/** A [ShaderScene] compiled: [scene] draws the picture, [over] is the shader that reads it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ScenePrograms(val scene: RuntimeShader, val over: RuntimeShader)

/** A scene's picture, drawn with [key]: [picture] is it as a shader, and [uniforms] sets those of [over], which reads it. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class KeptScene(val key: SceneKey, val picture: BitmapShader, val over: RuntimeShader, val uniforms: ShaderUniforms)

/**
 * Sets the uniforms of a [LoadedShader] ([ShaderUniforms]) and makes its effect. One that Android refuses in
 * spite of [ShaderMeta.problems] goes to [onError] (a line in the log), and no effect is drawn: home never
 * stops for a shader.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class ShaderInputs(
    private val shader: LoadedShader,
    private val grid: TtyGrid,
    cols: Int,
    left: Int,
    private val params: LiveParams,
    /** How long a one-off shader runs, in seconds. Where it isn't played ([playedLayer]) it starts again after a second. */
    private val once: Float?,
    /** The live wallpaper's cell, in px, where the shader is drawn as the wallpaper draws it; null over a page with text. */
    private val wallpaper: Pair<Float, Float>? = null,
    private val onError: (String) -> Unit,
) {
    private val runtime = shader.runtime
    private val animated = shader.meta.animated
    private val uniforms = uniformsOf(runtime)
    private val frame = ShaderFrame().also {
        it.cols = cols
        it.left = left
    }
    private var failed = false

    /** What the scene's picture has to be drawn with now; null before the first effect and for a shader without a scene of its own. */
    private val wanted = MutableStateFlow<SceneKey?>(null)

    /** The scene's picture, the last one made. Read as the effect is made, so a new one draws the surface with it. */
    private var kept by mutableStateOf<KeptScene?>(null)

    /** Whether the shader takes a photo ([ShaderMeta.image]) and declares its uniform: [BindPhoto] reads it then. */
    val usesPhoto: Boolean get() = uniforms.usesPhoto

    /**
     * The shader's photo; null for none. Read as the effect is made, so a new one draws it again ([BindPhoto]). It starts
     * as the one read last ([ShaderImages.peek]), which loading the shader reads, so the first frame shows it.
     */
    var photo by mutableStateOf<Bitmap?>(ShaderImages.peek(shader.name, shader.meta))

    /**
     * The effect for a surface [w] × [h] px. Null when a uniform can't be set. Only a shader that declares the
     * clock or the touch reads them, so a frame or a touch that can't change a still shader doesn't draw it again.
     * A [hidden] surface (home under a full-screen screen) takes the lean as it is, and isn't drawn again when it changes.
     * With [touchOn] off (`screen.shader-touch`) the touch isn't read at all: the shader gets what it has before the first
     * one ([ShaderFrame.untouched]), and a touch doesn't draw it again.
     * [still]: the moment of its clock that it is kept still at (`screen.shader-still`), without the lean; null when it isn't.
     */
    fun effect(
        w: Float, h: Float, clock: ShaderTime, touch: ShaderTouch, battery: ShaderBattery, corner: WindowCorner,
        day: ShaderDay? = null, hidden: Boolean = false, touchOn: Boolean = true, still: Float? = null,
    ): androidx.compose.ui.graphics.RenderEffect? {
        if (failed) return null
        val seconds = if (uniforms.usesClock) still ?: clock.seconds else 0f
        val touched = touchOn && uniforms.usesTouch && touch.atSeconds >= 0f
        return try {
            frame.width = w
            frame.height = h
            frame.seconds = seconds
            // Now, to the second only for one that isn't kept still. Null: the scene's picture ([overScene]) or the uniforms take the time.
            frame.date = if (still != null && uniforms.usesDate) ShaderDate.minuteOf(LocalDateTime.now()) else null
            frame.untouched()
            if (touched) frame.touched(touch.x, touch.y, touch.atSeconds, animated)
            if (touchOn && uniforms.usesPressed) frame.pressed = touch.pressed
            if (uniforms.usesBattery) frame.battery = battery.level
            if (uniforms.usesCharging) frame.charging = battery.charging
            if (uniforms.usesCorner) frame.corner = corner.of(w, h)
            if (uniforms.usesCutout) corner.cutout(w, h, frame.cutout)
            frame.tiltX = 0f
            frame.tiltY = 0f
            if (uniforms.usesTilt && still == null) {
                // A shader that moves is drawn anyway, and takes the lean as it is. One that stands still
                // is drawn again when the lean changes.
                if (!hidden && (!uniforms.usesClock || !clock.moving)) LiveTilt.follow()
                frame.tiltX = LiveTilt.x
                frame.tiltY = LiveTilt.y
            }
            // Read, so the minute's change draws a still shader again.
            if (uniforms.usesDate) day?.minute
            if (still != null) ActiveShaders.keptAt = still
            if (!animated || still != null) overScene()?.let { return it.asComposeRenderEffect() }
            uniforms.photo(photo)
            uniforms.set(frame) { params[it] }
            RenderEffect.createRuntimeShaderEffect(runtime, ShaderMeta.INPUT).asComposeRenderEffect()
        } catch (e: RuntimeException) {
            failed = true
            onError(e.message ?: "it can't be drawn")
            null
        }
    }

    /**
     * The effect of the program that reads the scene's picture, for [frame]. Null while there is no picture of what the
     * scene shows now: the whole shader is drawn then, which looks the same, and [keepScene] learns what to draw.
     */
    private fun overScene(): RenderEffect? {
        if (shader.scene == null) return null
        // One time for the key and for what is drawn.
        if (uniforms.usesDate && frame.date == null) frame.date = ShaderDate.of(LocalDateTime.now())
        val key = SceneKey.of(frame, params.all(), photo)
        wanted.value = key
        val scene = kept?.takeIf { it.key == key } ?: return null
        return try {
            scene.uniforms.photo(photo)
            scene.uniforms.set(frame) { params[it] }
            scene.over.setInputShader(ShaderScene.PICTURE, scene.picture)
            RenderEffect.createRuntimeShaderEffect(scene.over, ShaderMeta.INPUT).also { ActiveShaders.readFromPicture() }
        } catch (_: RuntimeException) {
            null
        } finally {
            // The effect has the picture now. The program is kept longer than the surface, and would keep it too.
            runCatching { scene.over.setInputShader(ShaderScene.PICTURE, ShaderUniforms.clear()) }
        }
    }

    /**
     * Draws the scene's picture, and again each time what it shows changes, until it is cancelled. Only once that has
     * stood for [SCENE_MS]: while a slider is dragged or a parameter glides, the whole shader is drawn, as each frame
     * needs another scene anyway. On the main thread.
     */
    suspend fun keepScene() {
        wanted.collectLatest { key ->
            if (key == null || kept?.key == key) return@collectLatest
            delay(SCENE_MS)
            drawScene(key)?.let { kept = it }
        }
    }

    /** Lets the scene's picture go. */
    fun dropScene() {
        kept = null
    }

    /**
     * The scene drawn with [key] into a picture in the GPU's memory, or null when it can't be. What to draw is written
     * down here, where the uniforms of a program shared with other surfaces can be set; compiling, and waiting for the
     * GPU, are off the main thread.
     */
    private suspend fun drawScene(key: SceneKey): KeptScene? {
        val programs = withContext(Dispatchers.Default) { shader.programs } ?: return null
        // [frame] is what the surface was drawn with last: the key's, unless that has changed meanwhile.
        if (wanted.value != key) return null
        val w = key.width.toInt()
        val h = key.height.toInt()
        val drawing = try {
            uniformsOf(programs.scene).apply {
                photo(key.photo as Bitmap?)
                set(frame) { key.params[it] }
            }
            val paint = Paint()
            paint.shader = programs.scene
            // As the scene gives it: nothing under it, and no other grain than its own.
            paint.blendMode = BlendMode.SRC
            paint.isDither = false
            Picture().apply {
                beginRecording(w, h).drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
                endRecording()
            }
        } catch (_: RuntimeException) {
            return null
        }
        val bitmap = withContext(Dispatchers.Default) {
            try {
                Bitmap.createBitmap(drawing, w, h, Bitmap.Config.HARDWARE)
            } catch (_: RuntimeException) {
                null
            } catch (_: OutOfMemoryError) {
                null
            }
        } ?: return null
        val picture = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        // A pixel of the surface is a pixel of the picture.
        picture.filterMode = BitmapShader.FILTER_MODE_NEAREST
        return KeptScene(key, picture, programs.over, uniformsOf(programs.over))
    }

    /** The uniforms of [program], this shader or a part of it, on this surface. */
    private fun uniformsOf(program: RuntimeShader) = ShaderUniforms(
        shader.meta, program, wallpaper?.first ?: grid.metrics.cellW.toFloat(), wallpaper?.second ?: grid.metrics.cellH.toFloat(),
        colors = COLORS.associate { (name, ink) -> name to grid.palette.color(ink) },
        dark = TtyPalette.luminance(grid.palette.color(Ink.BG)) < TtyPalette.luminance(grid.palette.color(Ink.FG)),
        once = once,
        wallpaper = wallpaper != null,
    )

    private companion object {
        val COLORS = listOf(
            "bg" to Ink.BG, "surface" to Ink.SURFACE, "fg" to Ink.FG, "dim" to Ink.DIM, "accent" to Ink.PROMPT,
            "error" to Ink.ERROR, "warn" to Ink.WARN, "good" to Ink.GOOD, "info" to Ink.INFO, "link" to Ink.LINK,
        )
    }
}

/** How long what a scene shows must have stood before its picture is made ([ShaderInputs.keepScene]). */
private const val SCENE_MS = 300L

/** How long a shader must be in front, without a crash, to be proven. */
private const val PROVEN_MS = 10_000L

/** How long two fingers are held for the shader to go off. */
private const val HOLD_MS = 1_000L

/** How often the phone's state is checked while an animated shader moves. */
internal const val CHECK_MS = 2_000L

/** How often it is checked while it stands still. */
internal const val IDLE_CHECK_MS = 1_000L

/**
 * Follows touches without taking any: the last position ([onTouch]), whether a finger is down
 * ([onPress], after its position), and two fingers held still for [HOLD_MS] ([onHold]).
 *
 * A gesture that Android cancels comes as an event with no finger down, so it ends the press as well.
 */
internal suspend fun PointerInputScope.watchTouches(
    onTouch: (Offset) -> Unit,
    onPress: (Boolean) -> Unit,
    onHold: () -> Unit,
) = try {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            down.firstOrNull()?.let { onTouch(it.position) }
            onPress(down.isNotEmpty())
            if (event.type == PointerEventType.Press && down.size >= 2) {
                if (held(down.associate { it.id to it.position })) onHold()
                // Waiting for them took events, perhaps the one that lifted the last finger.
                onPress(currentEvent.changes.any { it.pressed })
            }
        }
    }
} finally {
    // Nobody follows the finger any more.
    onPress(false)
}

/** Waits until the two fingers ([from], where they went down) have been still for [HOLD_MS]: false when one lifts or moves. */
private suspend fun AwaitPointerEventScope.held(from: Map<PointerId, Offset>): Boolean {
    val slop = viewConfiguration.touchSlop * 2
    val moved = withTimeoutOrNull(HOLD_MS) {
        var still = true
        while (still) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            val down = event.changes.filter { it.pressed }
            still = down.size >= 2 && down.all { c ->
                from[c.id]?.let { (c.position - it).getDistance() <= slop } ?: true
            }
        }
        false
    }
    return moved == null
}
