// LAST_UPDATED: [2026-12-24 Thu 16:14]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.shader.ShaderImages
import com.mtwabpin.kolahal.terminal.ShaderActions
import com.mtwabpin.kolahal.terminal.ShaderRow
import com.mtwabpin.kolahal.ui.settings.PEEK_FADE_MS
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.page
import com.mtwabpin.kolahal.ui.tty.LocalShownShader
import com.mtwabpin.kolahal.ui.tty.ShownShader
import com.mtwabpin.kolahal.ui.tty.rememberPeekShader
import com.mtwabpin.kolahal.ui.tty.rememberTtyGrid
import com.mtwabpin.kolahal.ui.tty.rememberWallpaperLook
import com.mtwabpin.kolahal.ui.wallpaper.PictureBars
import com.mtwabpin.kolahal.ui.wallpaper.PictureLook
import com.mtwabpin.kolahal.ui.wallpaper.PictureMath
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperState
import com.mtwabpin.kolahal.ui.wallpaper.WallpaperWriter
import java.time.LocalDateTime
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The longest the picture stays covered for a shader that isn't drawn yet: one that never will be shows home without it. */
private const val COVERED_MS = 600L

/**
 * The picture of a shader's sheet: [home] with [shader] over it (null: without one), or with [wallpaper] the shader alone, as
 * the live wallpaper draws it. One picture is drawn at a time.
 * - The theme's color covers it until [shader] is compiled, so home doesn't show without it for a moment, and lifts then. With
 *   [covers] off it never does.
 * - A swipe to the next shader covers it halfway and uncovers it after ([turn]: how far the swipe is, -0.5 to 0.5).
 * - [whole]: the size of the phone's screen, where the picture is a small one of it, in a window of another shape. Null: the
 *   picture is the window.
 * - [over] is on top, given what the shader follows touches with.
 */
@Composable
internal fun ShaderPicture(
    shader: ShaderRow?,
    wallpaper: Boolean,
    covers: Boolean,
    turn: () -> Float,
    whole: IntSize?,
    home: @Composable (ShaderRow?) -> Unit,
    modifier: Modifier = Modifier,
    over: @Composable (touches: Modifier) -> Unit,
) {
    val drawn = remember { ShownShader() }
    var late by remember(shader?.name, wallpaper) { mutableStateOf(false) }
    LaunchedEffect(shader?.name, wallpaper) {
        delay(COVERED_MS)
        late = true
    }
    val waits = covers && !late && shader != null && drawn.name != shader.name
    val cover = remember { Animatable(if (waits) 1f else 0f) }
    LaunchedEffect(waits) { if (waits) cover.snapTo(1f) else cover.animateTo(0f, tween(PEEK_FADE_MS)) }
    val waiting by rememberUpdatedState(waits)
    Box(modifier) {
        CompositionLocalProvider(LocalShownShader provides drawn) {
            Box(Modifier.fillMaxSize().then(if (whole == null) Modifier else Modifier.smallOf(whole))) {
                if (wallpaper && shader != null) WallpaperPicture(shader) else home(shader)
            }
        }
        // Read while drawing: neither a swipe nor the fade composes anything.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                val covered = maxOf(if (waiting) 1f else cover.value, (abs(turn()) * 2f).coerceAtMost(1f))
                if (covered > 0f) drawRect(Term.bg.copy(alpha = covered))
            },
        )
        // On a small picture a touch is somewhere else than on the screen it shows.
        over(if (whole == null) drawn.touches else Modifier)
    }
}

/** Lays out what it is on at the [screen]'s size, and draws it as small as the room there is. */
private fun Modifier.smallOf(screen: IntSize): Modifier = layout { measurable, constraints ->
    val drawn = measurable.measure(Constraints.fixed(screen.width, screen.height))
    val scale = constraints.maxWidth.toFloat() / screen.width
    layout(constraints.maxWidth, constraints.maxHeight) {
        drawn.placeWithLayer(0, 0) {
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = scale
            scaleY = scale
            compositingStrategy = CompositingStrategy.Offscreen
        }
    }
}

/** The text cell of the live wallpaper, in pixels ([WallpaperState.cell]). */
@Composable
private fun wallpaperCell(): Pair<Float, Float> = with(LocalDensity.current) { WallpaperState.cell(Term.fontSize.sp.toPx(), Term.lineHeight.sp.toPx()) }

/** The shader of [row] alone on the theme's color, as the live wallpaper draws it, without Android's clock and icons over it. */
@Composable
private fun WallpaperPicture(row: ShaderRow) {
    val look = rememberWallpaperLook(row.name, row.code, rememberTtyGrid(), wallpaperCell())
    Box(
        Modifier
            .fillMaxSize()
            .background(Term.bg.copy(alpha = 1f))
            .then(look ?: Modifier)
            .page(marked = look != null)
            .clearAndSetSemantics { testTag = "wallpaper-picture" },
    )
}

/**
 * Keeps the icons of Android's bars readable over the shader of [row] as the wallpaper ([PictureBars]): by how light its first
 * moment is there, with the values it has now. Over home they are home's.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
internal fun WallpaperBars(row: ShaderRow, actions: ShaderActions, screen: IntSize, aspect: Float) {
    val context = LocalContext.current.applicationContext
    val all by actions.values.collectAsStateWithLifecycle()
    val follows by actions.follows.collectAsStateWithLifecycle()
    val formulas by actions.formulas.collectAsStateWithLifecycle()
    val given by actions.given.collectAsStateWithLifecycle()
    val photos by ShaderImages.version.collectAsStateWithLifecycle()
    val photo by produceState<android.graphics.Bitmap?>(null, row.name, row.meta, photos) {
        value = withContext(Dispatchers.IO) { ShaderImages.read(context, row.name, row.meta) }
    }
    val cell = wallpaperCell()
    val palette = Term.palette
    val dark = Term.bg.luminance() <= 0.5f
    val phone = remember(row.name, given) { actions.phone() }
    val now = remember(row.name) { LocalDateTime.now() }
    val look = rememberUpdatedState(
        PictureLook(
            remember(palette) { WallpaperWriter.colors(palette) }, dark,
            PictureMath.values(row.meta.params, all[row.name].orEmpty(), follows[row.name].orEmpty(), formulas[row.name].orEmpty(), phone, given),
            PictureMath.startTime(row.meta), PictureMath.date(now.toLocalDate(), now.hour * 60 + now.minute), 0f,
            screen.width, cell.first, cell.second, phone.battery, phone.charging, photo, screenH = screen.height,
        ),
    )
    PictureBars(row.code, look, aspect)
}

/** Home of sample lines with [shader] over it, where there is no home to show: a page without the view model, as in tests. */
@Composable
internal fun SampleHome(shader: ShaderRow?) {
    val look = shader?.let { rememberPeekShader(it.name, rememberTtyGrid()) } ?: Modifier
    Box(
        Modifier
            .fillMaxSize()
            .then(look)
            .page(marked = look != Modifier)
            .clearAndSetSemantics { testTag = "shader-preview" },
        contentAlignment = androidx.compose.ui.Alignment.BottomStart,
    ) {
        Column(Modifier.padding(16.dp), Arrangement.Bottom) { SampleLines(null) }
    }
}
