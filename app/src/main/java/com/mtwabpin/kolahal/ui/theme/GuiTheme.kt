// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ListItemColors
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalCursorBlinkEnabled
import androidx.compose.ui.unit.dp

/**
 * The Material 3 Expressive theme for the GUI screens (settings, script manager) and the widget cards.
 * The colors come from the terminal palette, so these screens match the chosen theme.
 * - Inside another GuiTheme it adds nothing: the palette is the same. A screen of cards, or a
 *   card in a sheet, has one theme, not one for each card.
 * - The color scheme is made once for each palette ([schemeOf]), not once for each card.
 */
@Composable
fun GuiTheme(content: @Composable () -> Unit) {
    val palette = Term.palette
    if (LocalGuiPalette.current === palette) {
        content()
        return
    }
    val scheme = remember(palette) { schemeOf(palette) }
    MaterialExpressiveTheme(
        colorScheme = scheme,
        motionScheme = MotionScheme.expressive(),
    ) {
        // No blinking cursor, as in [KolahalTheme]: a page can be opened without that one around it.
        CompositionLocalProvider(LocalGuiPalette provides palette, LocalCursorBlinkEnabled provides false, content = content)
    }
}

/** The palette of the GuiTheme around, or null outside one. */
private val LocalGuiPalette = staticCompositionLocalOf<Palette?> { null }

/** The scheme made last, with its palette: the palette rarely changes, and every card asks. */
@Volatile
private var lastScheme: Pair<Palette, ColorScheme>? = null

internal fun schemeOf(palette: Palette): ColorScheme =
    lastScheme?.takeIf { it.first === palette }?.second ?: schemeFrom(palette).also {
        lastScheme = palette to it
    }

/**
 * Maps a terminal palette to a full Material color scheme (dark).
 * - Each on-color (the icon and text on a filled button, a FAB, a chip or a badge) is whichever of
 *   the palette's background and text has the more contrast with its color ([onColor]): the
 *   background on a light accent, the text on a dark one, as a light theme or a dark accent has.
 */
fun schemeFrom(p: Palette): ColorScheme {
    val primaryContainer = lerp(p.bg, p.prompt, 0.30f)
    val secondaryContainer = lerp(p.bg, p.info, 0.25f)
    val tertiaryContainer = lerp(p.bg, p.work, 0.25f)
    val errorContainer = lerp(p.bg, p.error, 0.25f)
    return darkColorScheme(
        primary = p.prompt,
        onPrimary = onColor(p.prompt, p),
        primaryContainer = primaryContainer,
        onPrimaryContainer = onColor(primaryContainer, p, container = true),
        secondary = p.info,
        onSecondary = onColor(p.info, p),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = onColor(secondaryContainer, p, container = true),
        tertiary = p.work,
        onTertiary = onColor(p.work, p),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = onColor(tertiaryContainer, p, container = true),
        error = p.error,
        onError = onColor(p.error, p),
        errorContainer = errorContainer,
        onErrorContainer = onColor(errorContainer, p, container = true),
        background = p.bg,
        onBackground = p.fg,
        surface = p.bg,
        onSurface = p.fg,
        surfaceVariant = lerp(p.bg, p.fg, 0.12f),
        onSurfaceVariant = p.dim,
        surfaceTint = p.prompt,
        inverseSurface = p.fg,
        inverseOnSurface = p.bg,
        inversePrimary = lerp(p.prompt, p.bg, 0.4f),
        outline = p.dim,
        outlineVariant = lerp(p.bg, p.dim, 0.45f),
        surfaceBright = lerp(p.bg, p.fg, 0.16f),
        surfaceDim = p.bg,
        surfaceContainerLowest = lerp(p.bg, Color.Black, 0.4f),
        surfaceContainerLow = lerp(p.bg, p.fg, 0.04f),
        surfaceContainer = lerp(p.bg, p.fg, 0.07f),
        surfaceContainerHigh = lerp(p.bg, p.fg, 0.10f),
        surfaceContainerHighest = lerp(p.bg, p.fg, 0.14f),
        scrim = Color.Black,
    )
}

/**
 * What goes on [color] in palette [p]: its background or its text, whichever has the more contrast
 * with it ([readableOn]). On a tie, the background on an accent and the text on a [container].
 */
internal fun onColor(color: Color, p: Palette, container: Boolean = false): Color =
    if (container) readableOn(color, p.fg, p.bg) else readableOn(color, p.bg, p.fg)

/**
 * Segmented list rows use a raised container color, so each group looks like a set of rounded cards. The words around a row's
 * title are in the grey that reads on it ([rowWords]).
 */
@Composable
fun segColors(): ListItemColors {
    val grey = rowWords().grey
    return ListItemDefaults.segmentedColors(
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        trailingContentColor = grey,
        overlineContentColor = grey,
        supportingContentColor = grey,
    )
}

/**
 * The word colors on a grouped row ([segColors]) and on a card in the rows' color: the theme's own where they read there
 * ([wordsOn]). A row's text that sets a grey, red or accent of its own takes it from here, as the scheme's are made for the page.
 */
@Composable
internal fun rowWords(): WordsOn {
    val scheme = MaterialTheme.colorScheme
    return lastRowWords?.takeIf { it.first === scheme }?.second
        ?: wordsOn(scheme, scheme.surfaceContainerHigh).also { lastRowWords = scheme to it }
}

/** The words made last, with their scheme: the scheme rarely changes, and every row asks. */
@Volatile
private var lastRowWords: Pair<ColorScheme, WordsOn>? = null

/**
 * [content] on [ground], a color other than the page's: a sheet, a dialog, a menu, a box. The theme's grey and red are the ones
 * that read there ([schemeOn]), in Material's own parts too. A color read from the scheme outside [content] is still the page's.
 */
@Composable
internal fun OnGround(ground: Color, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    // A theme sets its own text style; here the one around it stays.
    val style = LocalTextStyle.current
    MaterialExpressiveTheme(colorScheme = remember(scheme, ground) { schemeOn(scheme, ground) }) {
        CompositionLocalProvider(LocalTextStyle provides style, content = content)
    }
}

/**
 * Shapes for grouped rows (Android 16 style).
 * - The first and last rows of a group get large outer corners. Inner corners are small.
 * - The selected, focused and hovered states keep these shapes, because switch rows are
 *   "checked" list items.
 * - The pressed state rounds every corner (Material's press morph).
 */
@Composable
fun segShapes(index: Int, count: Int): androidx.compose.material3.ListItemShapes {
    val outer = 24.dp
    val inner = 6.dp
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(
        topStart = if (index == 0) outer else inner,
        topEnd = if (index == 0) outer else inner,
        bottomStart = if (index == count - 1) outer else inner,
        bottomEnd = if (index == count - 1) outer else inner,
    )
    return androidx.compose.material3.ListItemDefaults.shapes(
        shape = shape,
        selectedShape = shape,
        focusedShape = shape,
        hoveredShape = shape,
        pressedShape = androidx.compose.foundation.shape.RoundedCornerShape(outer),
    )
}
