// LAST_UPDATED: [2026-12-23 Wed 19:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import com.mtwabpin.kolahal.data.Keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The GUI scheme's on-colors ([schemeFrom]): on a filled button, a FAB, a chip or a badge, the icon
 * and text are whichever of the palette's background and text has the more contrast with the fill.
 */
class OnColorsTest {
    /** Each fill of the scheme with the color drawn on it. */
    private fun pairs(s: ColorScheme) = listOf(
        "primary" to (s.primary to s.onPrimary),
        "primaryContainer" to (s.primaryContainer to s.onPrimaryContainer),
        "secondary" to (s.secondary to s.onSecondary),
        "secondaryContainer" to (s.secondaryContainer to s.onSecondaryContainer),
        "tertiary" to (s.tertiary to s.onTertiary),
        "tertiaryContainer" to (s.tertiaryContainer to s.onTertiaryContainer),
        "error" to (s.error to s.onError),
        "errorContainer" to (s.errorContainer to s.onErrorContainer),
    )

    @Test
    fun everyOnColorHasTheMoreContrastOfTheTwo() {
        for (name in Keys.BUILT_IN_THEMES) for (dark in listOf(true, false)) {
            val p = Palettes.named(name, dark)
            for ((role, colors) in pairs(schemeFrom(p))) {
                val (fill, on) = colors
                val what = "$name, ${if (dark) "dark" else "light"}, on $role"
                assertTrue("$what: neither the background nor the text", on == p.bg || on == p.fg)
                val best = maxOf(contrastRatio(p.bg, fill), contrastRatio(p.fg, fill))
                assertTrue("$what: ${contrastRatio(on, fill)} where ${best} can be had", contrastRatio(on, fill) >= best)
            }
        }
    }

    /**
     * A theme of one's own with a dark accent on a dark background (and a light one on a light
     * background): the icon on a filled button is in the text color, not the background's.
     */
    @Test
    fun anAccentLikeTheBackgroundGetsTheTextColor() {
        val dark = Palettes.named("rose-pine", dark = true).copy(prompt = Color(0xFF3A2A5A), error = Color(0xFF5A1A1A))
        val s = schemeFrom(dark)
        assertEquals(dark.fg, s.onPrimary)
        assertEquals(dark.fg, s.onError)
        assertEquals(dark.bg, s.onSecondary)
        val light = Palettes.named("rose-pine", dark = false).copy(prompt = Color(0xFFF0D8D0))
        assertEquals(light.fg, schemeFrom(light).onPrimary)
    }

    @Test
    fun readableOnPicksTheOneWithMoreContrast() {
        assertEquals(Color.Black, readableOn(Color.White, Color.Black, Color.White))
        assertEquals(Color.Black, readableOn(Color.White, Color.White, Color.Black))
        assertEquals(Color.White, readableOn(Color.Black, Color.Black, Color.White))
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.01f)
        assertEquals(1f, contrastRatio(Color.Gray, Color.Gray), 0.0001f)
    }

    /**
     * A sheet or a dialog that a page opens beside its GuiTheme has the terminal's scheme: its text reads on each of the
     * containers it may have (4.5 to 1, or near the theme's own contrast where that is less), in a light theme too, and none of them is Material's own dark color.
     */
    @Test
    fun theTerminalsSchemeComesFromThePaletteToo() {
        val material = androidx.compose.material3.darkColorScheme()
        for (name in Keys.BUILT_IN_THEMES) for (dark in listOf(true, false)) {
            val p = Palettes.named(name, dark)
            val s = termScheme(p)
            val what = "$name, ${if (dark) "dark" else "light"}"
            for ((role, container) in listOf("Low" to s.surfaceContainerLow, "High" to s.surfaceContainerHigh, "Highest" to s.surfaceContainerHighest)) {
                assertTrue("$what, $role: ${contrastRatio(s.onSurface, container)}", contrastRatio(s.onSurface, container) >= minOf(4.5f, 0.7f * contrastRatio(p.fg, p.bg)))
            }
            assertEquals(what, p.dim, s.onSurfaceVariant)
            assertTrue(what, s.surfaceContainerLow != material.surfaceContainerLow && s.secondaryContainer != material.secondaryContainer)
        }
    }
}
