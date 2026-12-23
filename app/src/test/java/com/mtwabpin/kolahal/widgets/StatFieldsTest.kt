// LAST_UPDATED: [2026-12-23 Wed 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shaderFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** A stat's `points` (its sparkline) and `scene` (a shader's still as its ground), and the Poster look. */
class StatFieldsTest {
    private fun parse(raw: Map<String, Any?>) =
        WidgetParser.parse(mapOf("value" to "6,240") + raw, WidgetKind.STAT, { it }, { it }) as WidgetSpec.Stat

    private fun refused(raw: Map<String, Any?>): String? =
        assertThrows(IllegalArgumentException::class.java) { parse(raw) }.message

    @Test
    fun pointsAreNumbersAndTheLast60AreKept() {
        assertEquals(listOf(5900f, 6100f, 6240f), parse(mapOf("points" to listOf(5900, 6100.0, 6240))).points)
        assertEquals((41..100).map { it.toFloat() }, parse(mapOf("points" to (1..100).toList())).points)
        assertEquals(emptyList<Float>(), parse(emptyMap()).points)
        assertEquals(emptyList<Float>(), parse(mapOf("points" to null)).points)
        assertEquals(
            "widget: points must be a list of numbers; one of them is 'many'",
            refused(mapOf("points" to listOf(1, "many")))
        )
        assertEquals(
            "widget: points must be a list of numbers, not 'many'",
            refused(mapOf("points" to "many"))
        )
    }

    @Test
    fun aSceneIsTheNameOfAShaderThatIsAScene() {
        assertEquals("pond", parse(mapOf("scene" to "pond")).scene)
        assertEquals("rain", parse(mapOf("scene" to " Rain ")).scene)
        // A user's own shader is checked on the phone, when the card draws it.
        assertEquals("my-sky", parse(mapOf("scene" to "my-sky")).scene)
        assertNull(parse(emptyMap()).scene)
        // Whether it is a scene is read from its header, where it is installed ([StatScenes.problem]).
        for (name in listOf("crt", "hearts")) assertEquals(
            "$name is no scene: it works on the text, plays once or needs a photo; use a scene such as pond, rain, snowfall, dunes or mountains",
            StatScenes.problem(name, ShaderMeta.parse(shaderFile(name).readText())),
        )
        assertEquals(
            "widget: scene must be a shader's name, such as pond, not 'clear night'",
            refused(mapOf("scene" to "clear night"))
        )
    }

    /** What `widget.show` checked comes back from the store as it was; a stored scene that is no scene reads as nothing. */
    @Test
    fun pointsAndSceneAreStored() {
        val spec = parse(mapOf("points" to listOf(1.0824, 1.0791, 1.0866), "scene" to "dunes"))
        assertEquals(spec, WidgetJson.decode(WidgetJson.encode(spec)))
        assertNull(WidgetJson.decode("""{"v":1,"kind":"stat","value":"7","scene":"Not a name"}"""))
        assertNull(WidgetJson.decode("""{"v":1,"kind":"stat","value":"7","points":[1,"x"]}"""))
        // A stat without them is stored as before: neither key is written.
        val plain = WidgetJson.encode(WidgetSpec.Stat(WidgetBase(), value = "7"))
        assertTrue(plain, "points" !in plain && "scene" !in plain)
    }

    /**
     * The shaders `widget.show` refuses as a scene are those that can't be a wallpaper (they work on the
     * text, or they play once) and those that need a photo (`@image … required`): a card has none. Read from their
     * headers. One whose photo is optional is a scene, drawn without it. One that isn't installed isn't refused.
     */
    @Test
    fun theShadersThatAreNoSceneAreTheOnesOnTextPlayedOnceOrNeedingAPhoto() {
        val notScenes = ShaderBox.NAMES.filter { name ->
            val meta = ShaderMeta.parse(shaderFile(name).readText())
            assertEquals(name, meta.text || meta.once != null || meta.image?.required == true, !StatScenes.isScene(meta))
            !StatScenes.isScene(meta)
        }
        assertTrue("photo-frame needs its photo", "photo-frame" in notScenes)
        fun problem(name: String) = StatScenes.problem(name, ShaderMeta.parse(shaderFile(name).readText()))
        for (name in notScenes) assertTrue(name, problem(name)!!.startsWith("$name is no scene"))
        for (name in ShaderBox.NAMES - notScenes.toSet()) assertNull(name, problem(name))
        assertTrue(ShaderBox.NAMES.containsAll(StatScenes.WEATHER))
        assertNull(StatScenes.problem("crt"))
        assertNotNull(StatScenes.problem("Not a name"))
        // Those that may take a photo are scenes, all but the frame.
        for (name in listOf("rain", "snowfall", "flurries", "leaf-fall", "cherry-fall", "mandala")) {
            val meta = ShaderMeta.parse(shaderFile(name).readText())
            assertNotNull(name, meta.image)
            assertTrue(name, StatScenes.isScene(meta))
        }
    }

    /** Only a required photo keeps a shader off the cards: an optional one draws in the theme's colors there. */
    @Test
    fun anOptionalPhotoIsAScene() {
        fun meta(line: String) = ShaderMeta.parse(
            "// @requires 1.4.0\n$line\nuniform shader content;\nuniform shader photo;\nuniform float2 photoSize;\n" +
                "half4 main(float2 p) { return content.eval(p); }",
        )
        assertTrue(StatScenes.isScene(meta("// @image photo Photo")))
        assertTrue(StatScenes.isScene(meta("// @image photo Your photo")))
        assertTrue(StatScenes.isScene(meta("")))
        assertTrue(!StatScenes.isScene(meta("// @image photo Photo required")))
        assertTrue(!StatScenes.isScene(meta("// @image photo required")))
        // It works on the text: no scene, with or without a photo.
        assertTrue(!StatScenes.isScene(meta("// @text\n// @image photo Photo")))
    }

    /** Poster is offered for the kinds with one value to make large, and for a widget whose kind isn't known yet. */
    @Test
    fun posterIsForAStatACountdownAndAClock() {
        listOf(WidgetKind.STAT, WidgetKind.COUNTDOWN, WidgetKind.CLOCK, null).forEach {
            assertTrue("$it", WidgetLook.POSTER in WidgetLook.offeredFor(it))
        }
        WidgetKind.entries.filter { it != WidgetKind.STAT && it != WidgetKind.COUNTDOWN && it != WidgetKind.CLOCK }
            .forEach { assertTrue("$it", WidgetLook.POSTER !in WidgetLook.offeredFor(it)) }
        assertEquals(WidgetLook.PLAIN, WidgetLook.POSTER.drawnFor(WidgetKind.LIST))
        assertEquals(WidgetLook.POSTER, WidgetLook.POSTER.drawnFor(WidgetKind.CLOCK))
        assertEquals(WidgetLook.POSTER, WidgetLook.named("Poster"))
    }
}
