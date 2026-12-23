// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.view.accessibility.AccessibilityManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.terminal.ShaderRow
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.SheetPager
import com.mtwabpin.kolahal.ui.barIcons
import com.mtwabpin.kolahal.ui.clearOfSides
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.tty.rememberShaderPreview
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import kotlinx.coroutines.delay

/**
 * A few sample log lines in the theme's colors, with the shader of [code] over them
 * ([rememberShaderPreview]). Nothing shows where the shader can't be drawn. A moving shader moves only
 * while this is shown, and stands still as on home (battery saver, Remove animations, after a minute).
 * - [code]: null while it is read or downloaded: then the lines are alone.
 * - [lines]: other sample lines than the usual ones, as a starter set has. One that begins with `$ ` is a command.
 */
@Composable
internal fun ShaderPreview(
    name: String, code: String?, modifier: Modifier = Modifier, moves: Boolean = true, size: Modifier = Modifier.aspectRatio(0.92f),
    lines: List<String>? = null,
) {
    val look = code?.let { rememberShaderPreview(name, it, rememberTtyGrid(), moves = moves) } ?: Modifier
    Box(
        modifier
            .fillMaxWidth()
            .then(size)
            .clip(MaterialTheme.shapes.extraLarge)
            .then(look)
            // Marked while the shader reads it, so the sample's text keeps its colors ([ShaderMeta.PAGE_ALPHA]).
            .page(marked = look != Modifier)
            // A picture: a screen reader has nothing to read here.
            .clearAndSetSemantics { testTag = "shader-preview" },
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(Modifier.padding(16.dp)) {
            if (lines != null) for (line in lines) SampleLine(line, if (line.startsWith("$ ")) Term.prompt else Term.fg)
            else {
                SampleLine("$ weather", Term.prompt)
                SampleLine("  London  14°  light rain", Term.fg)
                SampleLine("  wttr.in/london", Term.link)
                SampleLine("$ ping example", Term.prompt)
                // An error line, as home prints one for a command that isn't there.
                SampleLine("  Command not found: ping example", Term.error)
                SampleLine("  14:02", Term.dim)
            }
        }
    }
}

/**
 * Shaders over the whole window, one at a time, over the theme's empty page, as home shows it with nothing on
 * it. A dialog of its own, over the sheet, from edge to edge: the shader draws behind the status and
 * navigation bars, which stay as home has them. It opens on [start], one of [rows], and a swipe left shows the
 * next of them and a swipe right the one before, as the sheet's pager does ([SheetPager]). Only the one in front
 * moves, as the preview does ([rememberShaderPreview]); during a swipe the one coming in is drawn still. A touch
 * reaches it as on home. A one-off shows itself as in the preview. Its name shows small at the bottom start after
 * it opens and after each swipe, then fades. Exit full screen, small at the bottom end, goes after a moment and
 * comes back with any touch; it and Back close it ([onClose], with the name of the one shown).
 */
@Composable
internal fun ShaderFullScreen(rows: List<ShaderRow>, start: String, onClose: (String) -> Unit) {
    // The pager's count, its keys and its pages all read this one state, as in [ShaderSheet]: the dialog is
    // composed apart from the sheet that passes [rows].
    val current by rememberUpdatedState(rows)
    val pager = rememberPagerState(initialPage = rows.indexOfFirst { it.name == start }.coerceAtLeast(0)) { current.size }
    val close = { onClose(current.getOrNull(pager.currentPage)?.name ?: start) }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        // The bars' icons as home has them: dark on a light theme.
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.barIcons(dark = Term.bg.luminance() > 0.5f)
            onDispose { }
        }
        // Exit full screen goes after a moment, so nothing covers the shader, and comes back with any touch. With a
        // screen reader on it stays: a touch there reads what is under the finger.
        var touches by remember { mutableIntStateOf(0) }
        var exitShown by remember { mutableStateOf(true) }
        val context = LocalContext.current
        val screenReader = remember { context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled == true }
        LaunchedEffect(touches) {
            exitShown = true
            if (screenReader) return@LaunchedEffect
            delay(EXIT_SHOWN_MS)
            exitShown = false
        }
        Box(
            Modifier
                .fillMaxSize()
                // The window's ground, as under home.
                .background(Term.bg)
                // Sees every touch first and takes none: the pager and the shader still get it.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        touches++
                    }
                }
                .testTag(FULL_SCREEN_TAG)
        ) {
            SheetPager(pager, key = { current[it].name }, modifier = Modifier.fillMaxSize()) { page ->
                val row = current.getOrNull(page)
                if (row != null) Box(
                    Modifier
                        .fillMaxSize()
                        .testTag("$FULL_SCREEN_TAG ${row.name}")
                ) {
                    val look = rememberShaderPreview(
                        row.name, row.code, rememberTtyGrid(), moves = page == pager.settledPage, touches = true,
                    ) ?: Modifier
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Term.bg)
                            .then(look)
                            .page(marked = look != Modifier)
                            // A picture: a screen reader has nothing to read here.
                            .clearAndSetSemantics { }
                    )
                }
            }
            // The shown one's name, for a moment after it opens and after each swipe.
            val shown = current.getOrNull(pager.settledPage)
            val name = remember { Animatable(1f) }
            LaunchedEffect(shown?.name) {
                name.snapTo(1f)
                delay(NAME_SHOWN_MS)
                name.animateTo(0f, tween(400))
            }
            if (shown != null) Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .clearOfSides()
                    // Clear of Exit full screen, at the height of its middle.
                    .padding(start = 24.dp, end = 80.dp, bottom = 16.dp)
                    .heightIn(min = 48.dp)
                    .graphicsLayer { alpha = name.value },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(shown.title, style = MaterialTheme.typography.labelLarge, color = Term.fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            // The corner is a box's own: the label's tooltip box doesn't pass an alignment on to its parent.
            // Gone, it can't be tapped: a touch in the corner then only brings it back.
            Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().clearOfSides().padding(16.dp)) {
                AnimatedVisibility(exitShown, enter = fadeIn(), exit = fadeOut(tween(400))) {
                    Labeled("Exit full screen") {
                        IconButton(
                            onClick = close,
                            shapes = IconButtonDefaults.shapes(),
                            modifier = Modifier.testTag(FULL_SCREEN_EXIT_TAG),
                        ) {
                            // No ground of its own, so only the shader shows around it.
                            Icon(painterResource(R.drawable.ic_fullscreen_exit), "Exit full screen", tint = Term.fg.copy(alpha = 0.7f))
                        }
                    }
                }
            }
        }
    }
}

/** How long [ShaderFullScreen] shows the shader's name before it fades. */
private const val NAME_SHOWN_MS = 1_500L

/** How long [ShaderFullScreen] shows Exit full screen after it opens and after the last touch. */
private const val EXIT_SHOWN_MS = 2_500L

/** The test tags of [ShaderFullScreen], of each of its pages (with the shader's name after a space), and of its Exit full screen. */
internal const val FULL_SCREEN_TAG = "shader-full"
internal const val FULL_SCREEN_EXIT_TAG = "shader-full-exit"

/**
 * The whole screen with the shader of [code] over it, small: [width] wide, in the window's proportions
 * stood upright, as in a list of templates. Inside, the density is smaller ([ScreenThumb]): the sample is
 * laid out as on the window, and drawn at the box's own pixels, so the shader sees a whole screen whose
 * characters are as small as the rest, and the text is only texture. It stands still: a one-off shows
 * itself part way through ([rememberShaderPreview]). Nothing shows where the shader can't be drawn.
 * [lines]: as [ShaderPreview]'s.
 */
@Composable
internal fun SmallShaderPreview(name: String, code: String?, modifier: Modifier = Modifier, width: Dp = 60.dp, lines: List<String>? = null) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val thumb = ScreenThumb.of(window.width, window.height, density.density, width.value)
    Box(modifier.width(width)) {
        CompositionLocalProvider(LocalDensity provides Density(density.density * thumb.scale, density.fontScale)) {
            ShaderPreview(name, code, moves = false, size = Modifier.aspectRatio(thumb.aspect), lines = lines)
        }
    }
}

/**
 * How a small box shows a whole screen ([SmallShaderPreview]): the box has the screen's [aspect] (width over
 * height), and the density inside it is the screen's times [scale], so the screen's width in dp fits the box.
 */
internal data class ScreenThumb(val aspect: Float, val scale: Float) {
    companion object {
        /** A phone's screen in dp, for a window whose size isn't known yet: 1080 × 2340 px at density 3. */
        const val PHONE_W_DP = 360f
        const val PHONE_H_DP = 780f

        /**
         * For a window [w] × [h] px at [density], and a box [widthDp] wide: the window stood upright (its
         * short side across), so a wide screen gives a box nearly square, never one wider than tall.
         */
        fun of(w: Int, h: Int, density: Float, widthDp: Float): ScreenThumb {
            if (w <= 0 || h <= 0 || density <= 0f) return ScreenThumb(PHONE_W_DP / PHONE_H_DP, widthDp / PHONE_W_DP)
            val across = minOf(w, h).toFloat()
            return ScreenThumb(across / maxOf(w, h), widthDp * density / across)
        }
    }
}

@Composable
private fun SampleLine(text: String, color: androidx.compose.ui.graphics.Color) = Text(
    text,
    style = Term.code,
    color = color,
    maxLines = 1,
    overflow = TextOverflow.Clip,
)
