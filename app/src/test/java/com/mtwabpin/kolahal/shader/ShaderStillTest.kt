// LAST_UPDATED: [2026-12-23 Wed 16:54]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which shaders Battery optimization mode holds, and which moments they show ([ShaderStill]). */
class ShaderStillTest {
    private fun meta(vararg header: String) =
        ShaderMeta.parse(header.joinToString("") { "// $it\n" } + "uniform shader content;\nuniform float time;\nhalf4 main(float2 p) { return content.eval(p); }")

    @Test
    fun itHoldsWhatCanBeAWallpaper() {
        assertTrue(ShaderStill.keeps(true, meta("@animated")))
        assertFalse(ShaderStill.keeps(false, meta("@animated")))
        assertFalse("a one-off", ShaderStill.keeps(true, meta("@once 3")))
        assertFalse("on text", ShaderStill.keeps(true, meta("@animated", "@text")))
    }

    /** Each moment is another, the header's `@still` is the first, and the clock stays small. */
    @Test
    fun itsMoments() {
        val rain = meta("@animated")
        assertEquals(ShaderStill.FIRST, ShaderStill.moment(rain, 0), 0f)
        assertEquals(41.5f, ShaderStill.moment(meta("@animated", "@still 41.5"), 0), 0f)
        val all = (0 until ShaderStill.MOMENTS).map { ShaderStill.moment(rain, it) }
        assertEquals(ShaderStill.MOMENTS, all.toSet().size)
        assertTrue("${all.max()}", all.max() <= 600f)
        assertEquals(all[0], ShaderStill.moment(rain, ShaderStill.MOMENTS), 0f)
        assertEquals(all.last(), ShaderStill.moment(rain, -1), 0f)
    }

    /** What is kept: when a plugin last asked, and which moment that gave. */
    @Test
    fun whatIsKeptOfARequest() {
        val asked = ShaderStill.Asked(1_766_484_000_000L, 3)
        assertEquals(asked, ShaderStill.Asked.read(asked.text()))
        assertEquals(ShaderStill.Asked(0L, 0), ShaderStill.Asked.read(null))
        assertEquals(ShaderStill.Asked(12L, 0), ShaderStill.Asked.read("12"))
        assertEquals(ShaderStill.Asked(0L, 0), ShaderStill.Asked.read("odd"))
    }

    @Test
    fun aPluginCantAnimateWithIt() {
        val at = 1_766_484_000_000L
        assertTrue(ShaderStill.mayAsk(byUser = false, at, 0L))
        assertFalse(ShaderStill.mayAsk(byUser = false, at, at))
        assertFalse(ShaderStill.mayAsk(byUser = false, at + ShaderStill.EVERY_MS - 1, at))
        assertTrue(ShaderStill.mayAsk(byUser = false, at + ShaderStill.EVERY_MS, at))
        assertTrue(ShaderStill.mayAsk(byUser = true, at + 1, at))
        assertTrue("the clock was set back", ShaderStill.mayAsk(byUser = false, at - 1, at))
    }

    @Test
    fun inkSaysThatItNeedsATouch() {
        fun of(name: String) = ShaderMeta.parse(sourceFile("src/main/assets/shaders/$name.agsl").readText())
        assertTrue(ShaderStill.needsTouch(of("ink")))
        for (name in listOf("rain", "koi", "pond", "dunes")) assertFalse(name, ShaderStill.needsTouch(of(name)))
    }
}
