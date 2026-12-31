// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.os.SystemClock
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.roundToIntRect
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mtwabpin.kolahal.ui.BackButton
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.HiddenBars
import com.mtwabpin.kolahal.ui.activityBars
import com.mtwabpin.kolahal.ui.barIcons
import com.mtwabpin.kolahal.ui.hideBars
import com.mtwabpin.kolahal.ui.tabSwipes
import com.mtwabpin.kolahal.ui.tty.asksScreen
import com.mtwabpin.kolahal.widgets.CardCorners
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The tags of a scene open over the whole screen and of its words, for tests. */
internal const val FULL_SCENE_TAG = "shader-scene-full"
internal const val FULL_SCENE_WORDS_TAG = "shader-scene-full-words"

/**
 * Whether the scene of a shader's card on a plugin's page is open over the whole screen ([FullSceneView]). A tap on
 * the card opens it, for every plugin: only where the scene is drawn, and only on a card without a tap of its own.
 */
internal class FullScene {
    var open by mutableStateOf(false)
        private set

    /** It is on its way back to the card. */
    var closing by mutableStateOf(false)

    private var here by mutableStateOf(false)

    /** Where the card is on the screen. */
    var card by mutableStateOf<Rect?>(null)
        private set

    /** The card's words for a screen reader. */
    var said = ""

    /** Whether a tap on the card opens it, [own] being the card's own tap. */
    fun opens(own: WidgetTap?): Boolean = own == null && here

    /** The card draws the scene, or can't: then nothing is open. */
    fun drawn(yes: Boolean) {
        here = yes
        if (!yes) shut()
    }

    fun show() {
        if (!here) return
        closing = false
        open = true
    }

    fun shut() {
        open = false
        closing = false
    }

    fun placed(at: LayoutCoordinates) {
        card = Rect(at.positionOnScreen(), at.size.toSize())
    }

    companion object {
        /** What a screen reader hears a tap on the card do. */
        const val OPEN = "Open full screen"

        /**
         * Where the scene is while it grows: over [card] at 0, all of a window [room] large at 1. [card] is on the
         * screen, as the window's [origin] is.
         */
        fun between(card: Rect?, origin: Offset, room: Size, grown: Float): Rect {
            val whole = Rect(Offset.Zero, room)
            return lerp(card?.translate(-origin) ?: whole, whole, grown.coerceIn(0f, 1f))
        }
    }
}

/** The state of the shader's card around this on a plugin's page. Null on the widgets page, where a tap is the widget's. */
internal val LocalFullScene = compositionLocalOf<FullScene?> { null }

/** The state of a shader's card, kept while pages turn under it. [said]: the card's words for a screen reader. */
@Composable
internal fun rememberFullScene(said: String): FullScene = remember { FullScene() }.also { it.said = said }

/**
 * What a scene over the whole screen takes from its page: [turn], what a sideways swipe does; the names of the
 * [previous] page and the [next], for a screen reader; whether a run is on ([busy]); and the page's [notices].
 */
internal data class FullScenePage(
    val turn: State<((Boolean) -> Unit)?>,
    val previous: String?,
    val next: String?,
    val busy: Boolean,
    val notices: SnackbarHostState,
)

internal val LocalFullScenePage = compositionLocalOf<FullScenePage?> { null }

/**
 * The scene of a shader's card over the whole screen, under Android's bars, in a window of its own. The card calls it
 * while [full] is open, and gives it its own [draw] and [move], so the time, the sliders and pause go on both ways. [asks]:
 * how many frames a second it asks the screen for ([asksScreen]). [turning]: how far a finger turned it, null for a shader
 * that can't be turned.
 * - It grows from the card and goes back to it, drawn at each size. On the way back its time stands still, so the
 *   card shows the same frame as the window goes.
 * - Over its foot are the card's words and Play or Pause, and Back is at its top. A tap hides them and Android's bars,
 *   and another brings them back, as in a photo viewer. They also come back when the scene pauses by itself.
 * - A sideways swipe turns the page. The card under it changes as always, and this with it.
 * - A scene that can be turned ([SceneTurn]) has the drags instead, in every direction, and a double tap takes it back to the
 *   start. Where the page has a previous or a next, the foot of the screen ([SCRIM_FULL_FROM]), where the words are, stays the
 *   page's: a swipe there turns the page, with the words hidden too. On its way back to the card the scene goes back to the
 *   start, which is how the card shows it.
 * - Back closes it, and the scene follows the gesture a little.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun FullSceneView(
    full: FullScene, spec: WidgetSpec.Shader, name: String?, box: WidgetSizes.Box, colors: LookColors, controls: SceneControls?,
    animated: Boolean, rests: String?, asks: Int, turning: SceneTurn?,
    draw: DrawScope.(turn: Offset) -> Unit, move: @Composable () -> Unit,
) {
    // The card stays while a rotation puts it out of sight.
    val pins = LocalPinnableContainer.current
    DisposableEffect(pins) {
        val pin = pins?.pin()
        onDispose { pin?.release() }
    }
    val scope = rememberCoroutineScope()
    // An effects spring: it doesn't overshoot, so the scene never leaves a gap at the screen's edge.
    val motion = MaterialTheme.motionScheme.slowEffectsSpec<Float>()
    val fade = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val grown = remember { Animatable(0f) }
    val close = {
        if (!full.closing) {
            full.closing = true
            turning?.hold()
            scope.launch {
                grown.animateTo(0f, motion)
                full.shut()
            }
        }
    }
    var wanted by remember { mutableStateOf(true) }
    val shown = wanted || full.closing
    val large = box == WidgetSizes.Box.LARGE
    val corner = CardCorners.dp(LocalCardCorners.current, small = box == WidgetSizes.Box.SMALL)
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(
            dismissOnClickOutside = false, usePlatformDefaultWidth = false, decorFitsSystemWindows = false, scrimAlpha = 0f,
        ),
    ) {
        DialogBars()
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        val kept = activityBars()
        val light = colors.card.luminance() > 0.5f
        DisposableEffect(window, kept, shown, light) {
            window?.setWindowAnimations(0)
            window?.barIcons(dark = light)
            window?.hideBars(if (shown) kept else HiddenBars.BOTH)
            onDispose { }
        }
        LaunchedEffect(Unit) {
            // The window shows over the card first, with the same picture.
            repeat(2) { withFrameNanos { } }
            grown.animateTo(1f, motion)
        }
        PredictiveBackHandler(enabled = !full.closing) { gesture ->
            try {
                gesture.collect { grown.snapTo(1f - BACK_SHRINKS * it.progress) }
                close()
            } catch (e: CancellationException) {
                scope.launch { grown.animateTo(1f, motion) }
                throw e
            }
        }
        if (!full.closing) move()
        val moves = animated && spec.moves && controls != null
        val stands = moves && (rests != null || controls?.playing == false)
        LaunchedEffect(stands) { if (stands) wanted = true }

        val page = LocalFullScenePage.current
        val turn by rememberUpdatedState { next: Boolean -> page?.turn?.value?.invoke(next) ?: Unit }
        val side = LocalLayoutDirection.current
        val rtl = side == LayoutDirection.Rtl
        // The bars' room is kept while they are hidden, so the words fade where they are.
        val none = WindowInsets(0, 0, 0, 0)
        val safe = (if (kept.status) none else WindowInsets.statusBarsIgnoringVisibility)
            .union(if (kept.navigation) none else WindowInsets.navigationBarsIgnoringVisibility)
            .union(WindowInsets.displayCutout)
        // Where this window is on the screen, null until it is laid out, and how large it is.
        var origin by remember { mutableStateOf<Offset?>(null) }
        var room by remember { mutableStateOf(Size.Zero) }
        fun place() = FullScene.between(full.card, origin ?: Offset.Zero, room, grown.value)
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        val glides = glideScene(turning)
        // Someone is looking: a moving scene goes on.
        val touched by rememberUpdatedState { controls?.touchedAt = SystemClock.uptimeMillis() }
        val takes by rememberUpdatedState { at: Offset, size: IntSize ->
            !full.closing && (page?.turn?.value == null || at.y < size.height * SCRIM_FULL_FROM)
        }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned {
                    origin = it.positionOnScreen()
                    room = it.size.toSize()
                }
                .graphicsLayer { alpha = if (origin == null) 0f else 1f }
                .tabSwipes(rtl) { turn }
                // A drag up or down is no tap.
                .draggable(rememberDraggableState { }, Orientation.Vertical)
                // After the two in the chain, so it sees each move before them.
                .then(if (turning != null) Modifier.turnsScene(turning, { at, size -> takes(at, size) }) { touched() } else Modifier)
        ) {
            Box(
                Modifier
                    .layout { scene, limits ->
                        val at = FullScene
                            .between(full.card, origin ?: Offset.Zero, Size(limits.maxWidth.toFloat(), limits.maxHeight.toFloat()), grown.value)
                            .roundToIntRect()
                        val placed = scene.measure(Constraints.fixed(at.width.coerceAtLeast(0), at.height.coerceAtLeast(0)))
                        layout(limits.maxWidth, limits.maxHeight) { placed.place(at.left, at.top) }
                    }
                    .asksScreen(maxOf(asks, glides))
                    .graphicsLayer {
                        clip = grown.value < 1f
                        shape = RoundedCornerShape((corner * (1f - grown.value)).coerceAtLeast(0f).dp)
                    }
                    .background(colors.card)
                    .drawBehind { draw(turning?.let { it.at * grown.value } ?: Offset.Zero) }
                    .then(if (turning != null) Modifier.turnsSceneByKeys(turning) { touched() } else Modifier)
                    .focusRequester(focus)
                    .combinedClickable(
                        interactionSource = null,
                        indication = null,
                        onClickLabel = if (shown) "Hide controls" else "Show controls",
                        // Only where it does something: with it, a tap waits to see whether another follows.
                        onDoubleClick = turning?.let {
                            {
                                touched()
                                it.goBack()
                            }
                        },
                    ) {
                        touched()
                        wanted = !wanted
                    }
                    .semantics {
                        contentDescription = full.said
                        // A turned page says its new words.
                        liveRegion = LiveRegionMode.Polite
                        customActions = listOfNotNull(
                            page?.previous?.let { PageSlot.Turn.PREVIOUS to it },
                            page?.next?.let { PageSlot.Turn.NEXT to it },
                        ).map { (way, label) ->
                            CustomAccessibilityAction(PageButtonRow.said(way, label)) {
                                turn(way == PageSlot.Turn.NEXT)
                                true
                            }
                        }
                    }
                    .testTag(FULL_SCENE_TAG)
            ) {
                AnimatedVisibility(
                    shown && listOfNotNull(spec.value, spec.label, spec.caption, name).isNotEmpty(),
                    enter = fadeIn(fade), exit = fadeOut(fade),
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(SCRIM_FROM to Color.Transparent, SCRIM_FULL_FROM to colors.card.copy(alpha = SCRIM_WORDS)))
                    )
                }
            }
            AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter).graphicsLayer { alpha = grown.value }, fadeIn(fade), fadeOut(fade)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        // Back and the status bar's icons read over any scene, as the words do.
                        .background(Brush.verticalGradient(0f to colors.card.copy(alpha = SCRIM_FOOT), 1f to Color.Transparent))
                        .windowInsetsPadding(safe.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                        .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 24.dp)
                ) { BackButton(close) }
            }
            val button = moves && rests == null
            // The words and the button leave from their places on the card. A smaller card's words have another size, and fade.
            val leaves = if (large && spec.base.note == null && spec.base.footer == null) 1f else 0f
            AnimatedVisibility(
                shown,
                Modifier
                    .align(Alignment.BottomStart)
                    .graphicsLayer {
                        val at = place()
                        val left = 1f - grown.value
                        alpha = maxOf(leaves, grown.value)
                        translationX = if (rtl) at.right - room.width + safe.getRight(this, side) * left
                        else at.left - safe.getLeft(this, side) * left
                        translationY = at.bottom - room.height + safe.getBottom(this) * left
                    },
                fadeIn(fade), fadeOut(fade),
            ) {
                Column(
                    Modifier
                        .windowInsetsPadding(safe)
                        // Clear of Back in a low window, and of the button.
                        .padding(start = 20.dp, end = if (button) 60.dp else 20.dp, top = 64.dp, bottom = 18.dp)
                ) {
                    // The scene says them.
                    Column(Modifier.weight(1f, fill = false).clearAndSetSemantics { testTag = FULL_SCENE_WORDS_TAG }) {
                        SceneWords(spec, name, WidgetSizes.Box.LARGE, colors)
                    }
                    if (moves && rests != null) SceneRests(rests, colors)
                }
            }
            AnimatedVisibility(
                shown && button,
                Modifier
                    .align(Alignment.BottomEnd)
                    .graphicsLayer {
                        val at = place()
                        val left = 1f - grown.value
                        translationX = if (rtl) at.left - safe.getLeft(this, side) * left
                        else at.right - room.width + safe.getRight(this, side) * left
                        translationY = at.bottom - room.height + safe.getBottom(this) * left
                    },
                fadeIn(fade), fadeOut(fade),
            ) {
                // The box has the padding: a tooltip's modifier goes to what is in it.
                if (controls != null) Box(Modifier.windowInsetsPadding(safe).padding(8.dp)) { PlayButton(controls, colors.muted, Modifier) }
            }
            // The page's own signs of a run that lasts and of one that ended without a page.
            AnimatedVisibility(page?.busy == true, Modifier.align(Alignment.TopCenter), fadeIn(fade), fadeOut(fade)) {
                LinearWavyProgressIndicator(Modifier.fillMaxWidth().windowInsetsPadding(safe).padding(top = 64.dp))
            }
            if (page != null) SnackbarHost(page.notices, Modifier.align(Alignment.BottomCenter).windowInsetsPadding(safe))
        }
    }
}

/** How much of the way back to the card a back gesture takes the scene before the finger lifts. */
private const val BACK_SHRINKS = 0.15f
