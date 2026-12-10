// LAST_UPDATED: [2026-12-10 Thu 17:15]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

/** The shaders a widgets page's Background lists ([PageBackgrounds]). */
class PageBackgroundsTest {
    /**
     * Each shader that brings its own ground, by its title (its name without one), sorted by title in any case, then
     * by name. Not one that works on text, and not a one-off.
     */
    @Test
    fun scenesByTitleNotTextOrOneOffs() {
        val choices = PageBackgrounds.choices(
            listOf(
                "starry" to "// @name Starry night\nuniform shader content;\n",
                "crt" to "// @name CRT\n// @text\n",
                "pulse" to "// @name Pulse\n// @once 2\n",
                "aurora" to "uniform shader content;\n",
                "my-dusk" to "// @name dusk\n",
                "dusk" to "// @name Dusk\n",
            )
        )
        assertEquals(
            listOf(
                PageBackgrounds.Choice("aurora", "aurora"),
                PageBackgrounds.Choice("dusk", "Dusk"),
                PageBackgrounds.Choice("my-dusk", "dusk"),
                PageBackgrounds.Choice("starry", "Starry night"),
            ),
            choices,
        )
    }

    /** A shader turned off after a crash stays in the list, said to be off. */
    @Test
    fun oneTurnedOffIsSaidToBeOff() {
        val choices = PageBackgrounds.choices(
            listOf("starry" to "// @name Starry night\n", "dusk" to "// @name Dusk\n"),
        ) { name, _ -> name == "starry" }
        assertEquals(
            listOf(
                PageBackgrounds.Choice("dusk", "Dusk", off = false),
                PageBackgrounds.Choice("starry", "Starry night", off = true),
            ),
            choices,
        )
    }
}
