// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What `shader check` says of how often a shader that moves is drawn ([ShaderCommands.redrawn]), and of its uniforms; what `shader values` lists. */
class ShaderCheckTest {
    private fun redrawn(vararg lines: String, uniforms: String) = ShaderCommands.redrawn(
        ShaderClock.Pace.of(ShaderMeta.parse(lines.joinToString("\n") + "\nuniform shader content; $uniforms")),
    )

    @Test
    fun itSaysWhatTheHeaderAsks() {
        // Without the lines, as before.
        assertEquals("redrawn 30 times a second", ShaderCommands.redrawn(ShaderClock.Pace.DEFAULT))
        assertEquals("redrawn 30 times a second", redrawn("// @animated", uniforms = "uniform float time; uniform float2 touch;"))
        assertEquals("redrawn 10 times a second", redrawn("// @animated", "// @fps 10", uniforms = "uniform float time;"))
        assertEquals(
            "redrawn 10 times a second, 30 for 5 s after a touch",
            redrawn("// @animated", "// @fps 10", "// @settles 5", uniforms = "uniform float time; uniform float2 touch;"),
        )
        assertEquals(
            "redrawn 30 times a second for 0.5 s after a touch",
            redrawn("// @animated", "// @settles 0.5", uniforms = "uniform float touchAge;"),
        )
        // One that asks for more than 30 has it, touched or not.
        val touch = "uniform float time; uniform float2 touch;"
        assertEquals("redrawn 60 times a second", redrawn("// @animated", "// @fps 60", "// @settles 5", uniforms = touch))
        assertEquals("redrawn 60 times a second for 4 s after a touch", redrawn("// @animated", "// @fps 60", "// @settles 4", uniforms = "uniform float touchAge;"))
    }

    /** Where the user's maximum is lower, it says so, and by which setting. */
    @Test
    fun itSaysWhereTheMaximumIsLower() {
        fun under(most: Int, vararg lines: String) =
            ShaderCommands.redrawn(ShaderClock.Pace.of(ShaderMeta.parse(lines.joinToString("\n") + "\nuniform shader content; uniform float time;")), most)
        assertEquals("redrawn 120 times a second, limited to 60 by screen.shader-fps", under(60, "// @animated", "// @fps 120"))
        assertEquals("redrawn 120 times a second", under(120, "// @animated", "// @fps 120"))
        assertEquals("redrawn 60 times a second", under(60, "// @animated", "// @fps 60"))
        assertEquals("redrawn 10 times a second", under(30, "// @animated", "// @fps 10"))
    }

    /** The uniforms Kolahal sets are listed as `shader check` finds them ([Shaders.check]): `corner` among them. */
    @Test
    fun itListsTheCorner() {
        val meta = ShaderMeta.parse("uniform shader content; uniform float2 resolution; uniform float corner, mine;")
        val check = Shaders.Check(null, meta.uniforms.map { it.name }.filter { it in ShaderMeta.KNOWN }, meta.unset(), meta.animated)
        val lines = ShaderCommands.checkLines(check)
        assertTrue(lines.toString(), "Kolahal sets: resolution, corner" in lines)
        assertTrue(lines.toString(), "Not set by Kolahal, so 0: mine" in lines)
    }

    /** `shader set koi fade 0`: the answer names the setting for all shaders, and the command that sets it to the same. */
    @Test
    fun theFadeIsOneSettingForAllShaders() {
        val fade = ShaderParam.read("fade 0.0..1.0 = 1.0 Fade toward the newest lines")!!
        assertEquals(
            "fade is one setting for all shaders\n'config set screen.shader-fade 0' sets it" to "config set screen.shader-fade 0",
            ShaderCommands.fadeLine(fade, "0"),
        )
        assertEquals("config set screen.shader-fade 35", ShaderCommands.fadeLine(fade, "0.35").second)
        val shows = "fade is one setting for all shaders\n'config get screen.shader-fade' shows it" to "config get screen.shader-fade"
        assertEquals(shows, ShaderCommands.fadeLine(fade, null))
        assertEquals(shows, ShaderCommands.fadeLine(fade, "much"))
    }

    /** `shader check` lists the parameters that are the shader's own, and the one that is the setting on a line of its own. */
    @Test
    fun itSaysWhichParameterIsTheSetting() {
        val meta = ShaderMeta.parse(
            "// @param glow 0.0..1.0 = 0.5 Glow\n// @param fade 0.0..1.0 = 1.0 Fade toward the newest lines\n" +
                "uniform shader content; uniform float glow; uniform float fade;",
        )
        val lines = ShaderCommands.checkLines(Shaders.Check(null, meta.sets(), meta.unset(), meta.animated, meta.params))
        assertTrue(lines.toString(), "Parameters: glow 0..1" in lines)
        assertTrue(lines.toString(), "Set by screen.shader-fade: fade" in lines)
    }

    /** A shader that can't be used says so on the first line, and the problem on the line under it. */
    @Test
    fun aProblemIsOnTheLineUnderIt() {
        assertEquals(
            "Shader rain can't be used\nLine 3: unknown identifier 'nope'",
            Shaders.problemLine("rain", ShaderMeta.CompileError(3, "unknown identifier 'nope'").toString()),
        )
        assertEquals(
            "Shader rain can't be used\n'time' must be a float, not float2",
            Shaders.problemLine("rain", "'time' must be a float, not float2"),
        )
    }

    /** `cutout` is listed among the uniforms Kolahal sets, as `corner` is. */
    @Test
    fun itListsTheCutout() {
        val meta = ShaderMeta.parse("uniform shader content; uniform float corner; uniform float4 cutout;")
        val check = Shaders.Check(null, meta.uniforms.map { it.name }.filter { it in ShaderMeta.KNOWN }, meta.unset(), meta.animated)
        val lines = ShaderCommands.checkLines(check)
        assertTrue(lines.toString(), "Kolahal sets: corner, cutout" in lines)
    }

    /** How the `@image` line was read: its uniform, its label, and optional or required; nothing without one. */
    @Test
    fun itSaysHowThePhotoWasRead() {
        fun lines(line: String): List<String> {
            val meta = ShaderMeta.parse("$line\nuniform shader content; uniform shader photo; uniform float2 photoSize;")
            return ShaderCommands.checkLines(Shaders.Check(null, meta.sets(), meta.unset(), meta.animated, image = meta.image))
        }
        assertTrue(lines("// @image photo Photo").toString(), "Photo: photo, label \"Photo\", optional" in lines("// @image photo Photo"))
        assertTrue(
            lines("// @image photo Your photo required").toString(),
            "Photo: photo, label \"Your photo\", required" in lines("// @image photo Your photo required"),
        )
        assertTrue(lines("").none { it.startsWith("Photo:") })
        assertEquals("a photo, optional: theme colors without one", ShaderCommands.photoKind(ShaderMeta.Image("photo", "Photo")))
        assertEquals("a photo, required", ShaderCommands.photoKind(ShaderMeta.Image("photo", "Photo", required = true)))
    }

    /** `shader values`: a value on each line, and a row of days or blocks on one. */
    @Test
    fun valuesAreListedWithTheirRows() {
        fun source(id: String, value: String?) = ShaderValues.Source(id, ShaderValues.label(id), value)
        val days = (1..7).map { source("unlocks.d$it", if (it == 7) "1" else "0.5") }
        val blocks = (1..8).map { source("screen.h$it", null) }
        val lines = ShaderCommands.valueLines(
            listOf(source("battery", "64.0"), source("unlocks", "12")) + days + blocks + source("away", null) + source("weather.rain", "0.25"),
        )
        assertEquals(
            listOf(
                "battery" to "64% · Battery",
                "unlocks" to "12 · Unlocks today",
                "unlocks.d1 … unlocks.d7" to "0.5 0.5 0.5 0.5 0.5 0.5 1 · Unlocks on each of the last 7 days, d7 today",
                "screen.h1 … screen.h8" to "no value yet · Screen time in each 3 hours of today, h1 from midnight",
                "away" to "no value yet · Time away before the last unlock",
                "weather.rain" to "0.25",
            ),
            lines,
        )
    }
}
