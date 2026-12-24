// LAST_UPDATED: [2026-12-24 Thu 12:41]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.sourceFile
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

    /** The weather plugin's card shows the pond today and the rain tomorrow; an alias and a plugin's picture name others. */
    @Test
    fun whatAPluginOrACommandNamesIsKept() {
        val weather = sourceFile("src/shared/scripts/weather.lua").readText()
        val all = ShaderBox.NAMES
        assertTrue(ShaderUses.named(all, emptyList(), listOf(weather)).containsAll(listOf("rain", "snowfall", "pond")))
        assertEquals(
            setOf("koi", "leaf-fall", "crt"),
            ShaderUses.named(all, listOf("shader koi", "open Leaf-Fall"), listOf("shader.picture({ shader: 'crt', value: 'the pond' }) // no rain")),
        )
        assertEquals(setOf("rain", "ink", "koi"), ShaderUses.named(all, emptyList(), listOf("""{"rain","ink"} .. [[koi]] .. "rain-window2" """)))
        assertTrue("a part of a word", ShaderUses.named(listOf("rain"), listOf("open rainbow", "my-rain"), listOf("'rainy'")).isEmpty())
    }

    /** A shader only a deleted plugin asked for isn't missed any more. */
    @Test
    fun aDeletedPluginAsksForNothing() {
        val missed = mapOf("rain" to setOf("weather", "mood"), "koi" to setOf("mood"))
        assertEquals(setOf("rain", "koi"), ShaderUses.askedBy(setOf("weather", "mood"), missed))
        assertEquals(setOf("rain"), ShaderUses.askedBy(setOf("weather"), missed))
        assertTrue(ShaderUses.askedBy(emptySet(), missed).isEmpty())
    }

    /** `off` is no shader, nor is what no shader can be called. */
    @Test
    fun nothingInUse() {
        assertTrue(ShaderUses.of("off", null, listOf(null), listOf(null), emptySet()).isEmpty())
        assertTrue(ShaderUses.of(null, null, emptyList(), listOf("Not a name"), emptySet()).isEmpty())
    }
}
