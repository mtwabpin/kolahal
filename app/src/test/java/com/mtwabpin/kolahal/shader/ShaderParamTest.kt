// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.shaderFile
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/** A shader's parameters ([ShaderParam]): what a header can say, and which values they take. */
class ShaderParamTest {
    private fun read(line: String) = ShaderParam.read(line)

    @After
    fun tearDown() {
        ShaderParams.showFade(null)
        ShaderParams.restore("zz", emptyMap(), emptyMap(), emptyMap())
    }

    @Test
    fun aNumberInARange() {
        val p = read("amount 0.0..2.0 = 1.0 Amount of snow")!!
        assertEquals("amount", p.name)
        assertEquals("Amount of snow", p.title)
        assertEquals("0..2", p.range)
        assertEquals(1f, p.default)
        assertFalse(p.whole)
        assertEquals(1.25f, p.parse("1.25"))
        assertEquals(2f, p.parse("9"))
        assertEquals(0f, p.parse("-3"))
        for (bad in listOf("", "much", "NaN", "Infinity")) assertNull(bad, p.parse(bad))
        assertEquals("1.35", p.text(1.3512f))
        assertEquals("1", p.text(0.999f))
        assertEquals("0", p.text(0f))
        // What it says is what it reads.
        assertEquals(p.text(0.777f), p.text(p.parse(p.text(0.777f))!!))
        assertEquals("-1.5..-0.5", read("a -1.5..-0.5 = -1.0")!!.range)
    }

    @Test
    fun wholeNumbersHaveNoPoint() {
        val p = read("petals 3..8 = 5")!!
        assertTrue(p.whole)
        assertEquals("Petals", p.title)
        assertEquals(4f, p.parse("4.4"))
        assertEquals("7", p.text(6.6f))
        assertFalse(read("petals 3..8 = 5.0")!!.whole)
        assertFalse(read("petals 3.0..8 = 5")!!.whole)
    }

    @Test
    fun oneOfSomeWords() {
        val p = read("shape round|star|ring = star Shape of the flakes")!!
        assertEquals(listOf("round", "star", "ring"), p.choices)
        assertEquals(1f, p.default)
        assertEquals(2f, p.parse("RING"))
        assertNull(p.parse("square"))
        assertNull(p.parse("1"))
        assertEquals("round", p.text(0f))
        assertEquals("ring", p.text(7f))
    }

    /** Up to eight words: the shader's details show more than four in two rows. A ninth is refused. */
    @Test
    fun eightWordsAtMost() {
        val p = read("style glossy|flat|gradient|outline|double|neon|cartoon|halftone = glossy Heart")!!
        assertEquals(ShaderParam.MAX_CHOICES, p.choices.size)
        assertEquals(0f, p.default)
        assertEquals(7f, p.parse("Halftone"))
        assertEquals("neon", p.text(5f))
        assertNull(read("style glossy|flat|gradient|outline|double|neon|cartoon|halftone|pixel = glossy Heart"))
    }

    @Test
    fun whatCantBeReadIsNone() {
        for (bad in listOf(
            "", "amount", "amount 0..2", "amount 2..0 = 1", "amount 1..1 = 1", "amount 0..2 = 3", "amount 0..2 = some",
            "9lives 0..2 = 1", "shape one = one", "shape a|b = c", "shape a|A = a", "shape a||b = a", "shape a|b|c|d|e|f|g|h|i = a",
        )) assertNull(bad, read(bad))
    }

    private fun shader(params: String, uniforms: String = "uniform float amount;") =
        "// @name A\n$params\nuniform shader content;\n$uniforms\nhalf4 main(float2 p) { return content.eval(p); }"

    @Test
    fun theHeadersParametersAreRead() {
        val meta = ShaderMeta.parse(shader("// @param amount 0.0..2.0 = 1.0 Amount\n// @param kind a|b = b Kind", "uniform float amount, kind, other;"))
        assertEquals(listOf("amount", "kind"), meta.params.map { it.name })
        // A parameter is set, so it isn't one that stays 0.
        assertEquals(listOf("other"), meta.unset())
    }

    @Test
    fun whatIsWrongWithThemIsSaid() {
        fun problems(params: String, uniforms: String = "uniform float amount;") = ShaderMeta.problems(shader(params, uniforms))
        assertEquals(emptyList<String>(), problems("// @param amount 0.0..2.0 = 1.0"))
        assertEquals(emptyList<String>(), problems("// @param amount 0.0..2.0 = 1.0", "uniform half amount;"))
        assertTrue("can't be read" in problems("// @param amount lots").single())
        assertTrue("uniform float amount" in problems("// @param amount 0.0..2.0 = 1.0", "").single())
        assertTrue("uniform float amount" in problems("// @param amount 0.0..2.0 = 1.0", "uniform float2 amount;").single())
        assertTrue("Kolahal sets it" in problems("// @param time 0.0..2.0 = 1.0", "uniform float time;").single())
        assertTrue("twice" in problems("// @param amount 0.0..2.0 = 1.0\n// @param amount 0.0..3.0 = 1.0").single())
        fun many(n: Int) = (1..n).joinToString("\n") { "// @param p$it 0.0..1.0 = 0.5" }
        fun floats(n: Int) = (1..n).joinToString("\n") { "uniform float p$it;" }
        assertEquals(emptyList<String>(), problems(many(24), floats(24)))
        assertEquals("it has 25 parameters, and can have 24", problems(many(25), floats(25)).single())
    }

    /** Up to 24 are read; past them, none: such a shader isn't drawn ([whatIsWrongWithThemIsSaid]). */
    @Test
    fun aShaderHasUpTo24() {
        val meta = ShaderMeta.parse(shader((1..25).joinToString("\n") { "// @param p$it 0.0..1.0 = 0.5" }, (1..25).joinToString("\n") { "uniform float p$it;" }))
        assertEquals((1..24).map { "p$it" }, meta.params.map { it.name })
    }

    /** What is set counts as long as the parameter can have it; else its default. */
    @Test
    fun aValueThatNoLongerFitsIsTheDefault() {
        val p = read("shape round|star = star")!!
        assertEquals(0f, ShaderParams.of(mapOf("shape" to "round"), p))
        assertEquals(1f, ShaderParams.of(mapOf("shape" to "gone"), p))
        assertEquals(1f, ShaderParams.of(emptyMap(), p))
        val n = read("amount 0.0..1.0 = 0.5")!!
        assertEquals(1f, ShaderParams.of(mapOf("amount" to "1.8"), n))
    }

    /** The shared shaders' parameters have nothing wrong, and each is used. */
    @Test
    fun theSharedOnesAreFine() {
        val with = ShaderBox.NAMES.filter { name ->
            val source = shaderFile(name).readText()
            assertEquals(name, emptyList<String>(), ShaderMeta.problems(source))
            val params = ShaderMeta.parse(source).params
            for (p in params) {
                // Its uniform line and at least one use, in main or in a function before it.
                val uses = Regex("\\b${p.name}\\b").findAll(source.replace(Regex("//[^\n]*"), "")).count()
                assertTrue("$name doesn't use ${p.name}", uses > 1)
                assertNotNull(p.title)
            }
            params.isNotEmpty()
        }
        assertTrue(with.toString(), with.containsAll(listOf("snowfall", "flurries", "leaf-fall", "cherry-fall", "rain", "fireflies")))
    }

    /**
     * The shared shaders that may take a photo: the falling ones fall over it and have one more parameter, last, for
     * how much it fades; mandala takes its colors from it and keeps its parameters as they were.
     */
    @Test
    fun theSharedOnesWithAPhoto() {
        val metas = ShaderBox.NAMES.associateWith { ShaderMeta.parse(shaderFile(it).readText()) }
        assertEquals(
            setOf("rain", "rain-window", "snowfall", "flurries", "leaf-fall", "cherry-fall", "mandala", "photo-frame"),
            metas.filterValues { it.image != null }.keys,
        )
        for (name in listOf("rain", "rain-window", "snowfall", "flurries", "leaf-fall", "cherry-fall", "mandala")) {
            val meta = metas.getValue(name)
            assertEquals(name, "1.4.0", meta.requires)
            assertEquals(name, ShaderMeta.Image("photo", "Photo"), meta.image)
        }
        val before = mapOf(
            "rain" to listOf("amount", "speed"),
            "snowfall" to listOf("amount", "size"),
            "flurries" to listOf("amount"),
            "leaf-fall" to listOf("amount"),
            "cherry-fall" to listOf("amount", "pile"),
        )
        for ((name, kept) in before) {
            val params = metas.getValue(name).params
            assertEquals(name, kept + "lines" + "fade", params.map { it.name })
            val fade = params.last()
            assertEquals(name, listOf("Photo fade", "0..1"), listOf(fade.title, fade.range))
            assertEquals(name, 0.4f, fade.default)
        }
        assertEquals(
            listOf("speed", "position", "glow", "detail", "fill", "size", "colors", "fade"),
            metas.getValue("mandala").params.map { it.name },
        )
    }

    /** Every scene and texture that can give way to the newest lines says how much in the same words, from 0 to 1. */
    @Test
    fun theFadeTowardTheNewestLines() {
        val fades = ShaderBox.NAMES.associateWith { name ->
            ShaderMeta.parse(shaderFile(name).readText()).params.filter { "newest lines" in it.title }
        }.filterValues { it.isNotEmpty() }
        assertEquals(35, fades.size)
        for ((name, params) in fades) {
            val fade = params.single()
            assertEquals(name, listOf("Fade toward the newest lines", "0..1"), listOf(fade.title, fade.range))
            assertTrue(name, fade.isFade)
        }
        // With a photo, `fade` is the photo's: this one is `lines` there.
        val withPhoto = setOf("rain", "rain-window", "snowfall", "flurries", "leaf-fall", "cherry-fall", "photo-frame")
        assertEquals(withPhoto, fades.filterValues { it.single().name == "lines" }.keys)
        assertEquals(setOf("fade", "lines"), fades.values.map { it.single().name }.toSet())
        // No other parameter of theirs is taken for it, and it isn't among a shader's own.
        for (name in ShaderBox.NAMES) {
            val meta = ShaderMeta.parse(shaderFile(name).readText())
            assertEquals(name, fades[name].orEmpty().map { it.name }, meta.params.filter { it.isFade }.map { it.name })
            assertEquals(name, fades[name]?.single()?.name, meta.fade?.name)
            assertEquals(name, meta.params.map { it.name } - setOfNotNull(meta.fade?.name), meta.ownParams.map { it.name })
        }
    }

    /** The parameter that `screen.shader-fade` sets is told by its title and range, whatever its name. */
    @Test
    fun theFadeIsToldByItsTitleAndRange() {
        assertTrue(read("fade 0.0..1.0 = 1.0 Fade toward the newest lines")!!.isFade)
        assertTrue(read("give_way 0.0..1.0 = 0.0 fade toward the Newest Lines")!!.isFade)
        assertTrue(read("fade 0.0..1.0 = 1.0 Fade toward the newest lines @follow battery")!!.isFade)
        for (other in listOf(
            "fade 0.0..1.0 = 0.4 Photo fade", "fade 0.0..1.0 = 1.0", "fade 0.0..2.0 = 1.0 Fade toward the newest lines",
            "fade 0..1 = 1 Fade toward the newest lines", "fade no|yes = yes Fade toward the newest lines",
        )) assertFalse(other, read(other)!!.isFade)
    }

    /** Where the newest lines are, the fade is the setting: nothing that is set or followed for the shader counts, and no other parameter changes. */
    @Test
    fun theFadeIsTheSettingWhereTheNewestLinesAre() {
        val fade = read("fade 0.0..1.0 = 1.0 Fade toward the newest lines @follow battery")!!
        val other = read("glow 0.0..1.0 = 0.5 Glow")!!
        val phone = ShaderValues.Phone(0.8f, false, LocalTime.NOON)
        ShaderParams.showFade(0.3f)
        ShaderParams.restore("zz", mapOf("fade" to "0.2", "glow" to "0.7"), mapOf("fade" to "battery"), mapOf("fade" to "battery / 200"))
        for (shader in listOf("zz", "zz-as-it-comes")) {
            assertEquals(shader, 0.3f, ShaderParams.of(shader, fade, lines = true))
            assertEquals(shader, 0.3f, ShaderParams.now(shader, fade, phone, lines = true))
            assertNull(shader, ShaderParams.followed(shader, fade, phone, lines = true))
        }
        assertEquals(0.7f, ShaderParams.now("zz", other, phone, lines = true))
        assertEquals(0.5f, ShaderParams.now("zz-as-it-comes", other, phone, lines = true))
    }

    /** Everywhere else it is as in 1.15, whatever the setting is: the value it follows, else what was set, else the shader's default. */
    @Test
    fun elsewhereTheFadeIsTheShaders() {
        val fade = read("fade 0.0..1.0 = 1.0 Fade toward the newest lines")!!
        val suggests = read("fade 0.0..1.0 = 1.0 Fade toward the newest lines @follow battery")!!
        val phone = ShaderValues.Phone(0.8f, false, LocalTime.NOON)
        // Null: as in the live wallpaper's process, where the setting is never read.
        for (setting in listOf(null, 0f, 0.3f)) {
            ShaderParams.showFade(setting)
            assertEquals(1f, ShaderParams.now("zz-as-it-comes", fade, phone))
            assertEquals(0.8f, ShaderParams.now("zz-as-it-comes", suggests, phone), 0.001f)
            ShaderParams.restore("zz", mapOf("fade" to "0.2"), emptyMap(), emptyMap())
            assertEquals(0.2f, ShaderParams.of("zz", fade))
            assertEquals(0.2f, ShaderParams.now("zz", fade, phone))
            ShaderParams.restore("zz", mapOf("fade" to "0.2"), mapOf("fade" to "battery"), mapOf("fade" to "battery / 200"))
            assertEquals("battery", ShaderParams.follow("zz", fade))
            assertEquals(0.4f, ShaderParams.now("zz", fade, phone), 0.001f)
        }
    }

    /** An update from when each shader had its own: the setting becomes what the shader over home had, unless it is set already. */
    @Test
    fun anUpdateKeepsHomesFade() {
        val full = read("fade 0.0..1.0 = 1.0 Fade toward the newest lines")!!
        val none = read("lines 0.0..1.0 = 0.0 Fade toward the newest lines")!!
        assertEquals(35, ShaderParams.fadeBefore(null, full, mapOf("fade" to "0.35")))
        assertEquals(0, ShaderParams.fadeBefore(null, none, emptyMap()))
        assertEquals(60, ShaderParams.fadeBefore(null, none, mapOf("lines" to "0.6", "fade" to "0.2")))
        assertEquals(100, ShaderParams.fadeBefore(null, full, emptyMap()))
        assertEquals(100, ShaderParams.fadeBefore(null, none, mapOf("lines" to "1")))
        // Set already, or a shader without it, or none.
        assertNull(ShaderParams.fadeBefore("80", none, emptyMap()))
        assertNull(ShaderParams.fadeBefore(null, null, mapOf("fade" to "0.2")))
    }

    /** A value worked out over an endless range is no number, and rounding it would end home. */
    @Test
    fun aRangeTooLargeForANumberIsRefused() {
        val nines = "9".repeat(40)
        val zeros = "0".repeat(38)
        assertNull(read("glow 0..$nines = 0 Glow @follow charging"))
        assertNull(read("glow -$nines..0 = 0"))
        assertNull(read("glow -$nines..$nines = 0"))
        // Each end is a number, and the way between them isn't.
        assertNull(read("glow -3$zeros..3$zeros = 0"))
        assertEquals(0f, read("glow 0..1$zeros = 0 Glow @follow charging")!!.followed("0"))
    }

    /** A shared shader's page reads its header on the main thread. */
    @Test(timeout = 10_000)
    fun aVeryLongLineIsRefusedAtOnce() {
        assertNull(read("glow 0..1 = 0 " + " ".repeat(400_000) + "x"))
        assertNotNull(read("glow 0..1 = 0 " + "Glow ".repeat(90)))
    }
}
