// LAST_UPDATED: [2026-12-09 Wed 00:51]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.view.WindowCompat
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.ui.DialogBars
import com.mtwabpin.kolahal.ui.Labeled
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.tty.rememberShaderPreview
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid

/**
 * A few sample log lines in the theme's colors, with the shader of [code] over them
 * ([rememberShaderPreview]). Nothing shows where the shader can't be drawn. A moving shader moves only
 * while this is shown, and stands still as on home (battery saver, Remove animations, after a minute).
 */
@Composable
internal fun ShaderPreview(name: String, code: String, modifier: Modifier = Modifier, moves: Boolean = true, size: Modifier = Modifier.aspectRatio(0.92f)) {
    val look = rememberShaderPreview(name, code, rememberTtyGrid(), moves = moves) ?: Modifier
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

/**
 * The shader of [code] over the whole window, over the theme's empty page, as home shows it with nothing on
 * it. A dialog of its own, over the sheet, from edge to edge: the shader draws behind the status and
 * navigation bars, which stay as home has them. It moves as the preview does ([rememberShaderPreview]), and a
 * touch reaches it as on home. A one-off shows itself as in the preview. Exit full screen, small at the bottom
 * end, and Back close it ([onClose]).
 */
@Composable
internal fun ShaderFullScreen(name: String, code: String, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBars()
        // The bars' icons as home has them: dark on a light theme.
        val view = LocalView.current
        DisposableEffect(view) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                val light = Term.bg.luminance() > 0.5f
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
            onDispose { }
        }
        Box(
            Modifier
                .fillMaxSize()
                .testTag(FULL_SCREEN_TAG)
        ) {
            val look = rememberShaderPreview(name, code, rememberTtyGrid(), touches = true) ?: Modifier
            Box(
                Modifier
                    .fillMaxSize()
                    // The window's ground, as under home.
                    .background(Term.bg)
                    .then(look)
                    .page(marked = look != Modifier)
                    // A picture: a screen reader has nothing to read here.
                    .clearAndSetSemantics { }
            )
            val corner = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(16.dp)
            Labeled("Exit full screen", corner) {
                FilledTonalIconButton(
                    onClick = onClose,
                    shapes = IconButtonDefaults.shapes(),
                    // Quiet, so the shader shows around it.
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.testTag(FULL_SCREEN_EXIT_TAG),
                ) { Icon(painterResource(R.drawable.ic_fullscreen_exit), "Exit full screen") }
            }
        }
    }
}

/** The test tags of [ShaderFullScreen] and of its Exit full screen. */
internal const val FULL_SCREEN_TAG = "shader-full"
internal const val FULL_SCREEN_EXIT_TAG = "shader-full-exit"

/**
 * The whole screen with the shader of [code] over it, small: [width] wide, in the window's proportions
 * stood upright, as in a list of templates. Inside, the density is smaller ([ScreenThumb]): the sample is
 * laid out as on the window, and drawn at the box's own pixels, so the shader sees a whole screen whose
 * characters are as small as the rest, and the text is only texture. It stands still: a one-off shows
 * itself part way through ([rememberShaderPreview]). Nothing shows where the shader can't be drawn.
 */
@Composable
internal fun SmallShaderPreview(name: String, code: String, modifier: Modifier = Modifier, width: Dp = 60.dp) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val thumb = ScreenThumb.of(window.width, window.height, density.density, width.value)
    Box(modifier.width(width)) {
        CompositionLocalProvider(LocalDensity provides Density(density.density * thumb.scale, density.fontScale)) {
            ShaderPreview(name, code, moves = false, size = Modifier.aspectRatio(thumb.aspect))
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
