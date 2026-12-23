// LAST_UPDATED: [2026-12-23 Wed 09:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import com.mtwabpin.kolahal.shader.ShaderFit
import com.mtwabpin.kolahal.shader.ShaderSurface
import com.mtwabpin.kolahal.shader.SharedShader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The chips of Get more shaders for what the shaders are ([SharedShaderChips]). */
class SharedShaderChipsTest {
    private fun shader(name: String, vararg tags: String, animated: Boolean = true, once: Boolean = false, suits: Map<ShaderSurface, ShaderFit> = emptyMap()) =
        SharedShader(
            name, "shaders/$name/$name.agsl", name, "", "", "1.0", "MIT", tags.toList(), animated, null, "0".repeat(64),
            suits = suits, once = once,
        )

    private val earth = shader("earth", "space", "planet", suits = mapOf(ShaderSurface.LIGHT to ShaderFit.POOR))
    private val jupiter = shader("jupiter", "Space", "planet", "clouds", suits = mapOf(ShaderSurface.LIGHT to ShaderFit.GOOD))
    private val watch = shader("watch", "gears")
    private val wheel = shader("wheel", "gears", "space")
    private val all = listOf(earth, jupiter, watch, wheel)

    private fun labels(list: List<SharedShader>, vararg picked: String) = SharedShaderChips.of(list, picked.toList()).map { it.label }

    /** A kind that every shader is, or none, has no chip; a tag needs two shaders, and the commonest come first. */
    @Test
    fun onlyChipsThatNarrowTheListShow() {
        assertEquals(listOf("Light theme", "Space", "Gears", "Planet"), labels(all))
        assertEquals(listOf("Still", "Animated", "One-off"), labels(listOf(watch.copy(tags = emptyList(), animated = false), shader("pop", once = true))))
        assertEquals(emptyList<String>(), labels(listOf(earth)))
        assertEquals(emptyList<String>(), labels(emptyList()))
    }

    /** One that was chosen stays, also when it keeps every shader. */
    @Test
    fun aChosenChipStays() {
        assertEquals(listOf("Light theme", "Animated", "Space", "Gears", "Planet"), labels(all, "animated"))
    }

    @Test
    fun onlyTheCommonestTagsShow() {
        val many = (0..12).flatMap { t -> listOf(shader("a$t", "t%02d".format(t)), shader("b$t", "t%02d".format(t))) }
        assertEquals((0..7).map { "T%02d".format(it) }, labels(many))
        assertEquals("T12", labels(many, "tag:t12").last())
    }

    /** The chosen chips must all match, and each count is what the list has after a tap on it. */
    @Test
    fun chosenChipsMustAllMatch() {
        val chips = SharedShaderChips.of(all)
        fun counted(vararg picked: String) = SharedShaderChips.counted(chips, all, picked.toList()).map { (c, n) -> "${c.label} $n" }
        assertEquals(listOf("Light theme 1", "Space 3", "Gears 2", "Planet 2"), counted())
        assertEquals(listOf("Space 1", "Gears 2"), counted("tag:gears"))
        assertEquals(listOf(wheel), all.filter { SharedShaderChips.keeps(it, chips, listOf("tag:gears", "tag:space")) })
        // Chosen, it stays at 0, so it can be turned off.
        assertEquals(listOf("Gears 0", "Planet 0"), counted("tag:gears", "tag:planet"))
    }

    @Test
    fun itSaysWhatAShaderWorksWellOver() {
        val good = ShaderFit.GOOD
        assertEquals(
            "a dark theme, a light theme",
            SharedShaderChips.worksWellOver(mapOf(ShaderSurface.LIGHT to good, ShaderSurface.DARK to good, ShaderSurface.WALLPAPER to ShaderFit.POOR)),
        )
        assertNull(SharedShaderChips.worksWellOver(mapOf(ShaderSurface.APPS to good, ShaderSurface.DARK to ShaderFit.FAIR)))
    }

    @Test
    fun noMatchNamesTheFilters() {
        assertEquals("No shader matches the filters", SharedShaderChips.noMatch(" "))
        assertEquals("No shader matches “sea” and the filters", SharedShaderChips.noMatch(" sea "))
    }
}
