// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The ratings a shader's details show ([ratedSurfaces]). */
class RatedSurfacesTest {
    /** A one-off rated only for other apps shows nothing where that rating is hidden, so there is no empty block. */
    @Test
    fun onlyOtherAppsIsEmptyWhereHidden() {
        val suits = mapOf(ShaderSurface.APPS to ShaderFit.GOOD)
        assertTrue(ratedSurfaces(suits, overApps = false).isEmpty())
        assertEquals(listOf(ShaderSurface.APPS), ratedSurfaces(suits, overApps = true))
    }

    /** The others show in their own order, whatever the header's order. */
    @Test
    fun inOrderWithoutOtherAppsWhereHidden() {
        val suits = mapOf(
            ShaderSurface.APPS to ShaderFit.FAIR,
            ShaderSurface.WALLPAPER to ShaderFit.POOR,
            ShaderSurface.DARK to ShaderFit.GOOD,
        )
        assertEquals(listOf(ShaderSurface.DARK, ShaderSurface.WALLPAPER), ratedSurfaces(suits, overApps = false))
    }
}
