// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.widgets.ShaderUses.Use
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Where shaders are in use ([ShaderUses]): what Uninstall all leaves. */
class ShaderUsesTest {
    @Test
    fun eachIsNamedWithWhereItIsUsed() {
        assertEquals(
            mapOf(
                "rain" to setOf(Use.HOME, Use.PAGE), "pond" to setOf(Use.WALLPAPER, Use.CARD), "hearts" to setOf(Use.WORDS),
            ),
            ShaderUses.of(home = "rain", wallpaper = "pond", pages = listOf(null, "rain"), cards = listOf(null, "pond"), words = setOf("hearts")),
        )
    }

    /** `off` is no shader, nor is what no shader can be called. */
    @Test
    fun nothingInUse() {
        assertTrue(ShaderUses.of("off", null, listOf(null), listOf(null), emptySet()).isEmpty())
        assertTrue(ShaderUses.of(null, null, emptyList(), listOf("Not a name"), emptySet()).isEmpty())
    }
}
