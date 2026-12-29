// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.shader.ShaderMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What a plugin gives a shader against the shader's header, and a slider's numbers ([ShaderCard]). */
class ShaderCardTest {
    private val meta = ShaderMeta.parse(
        """
        // @param count 1..7 = 3 Shells
        // @param amp 0.0..1.0 = 0.5 Height
        // @param shape round|star = round Shape
        // @data electrons 4
        uniform shader content;
        uniform float count, amp, shape;
        uniform float electrons[4];
        """.trimIndent()
    )
    private val amp = WidgetSpec.ShaderSlider("amp", "A", 0.2f, 1f, step = 0.1f)

    @Test
    fun aSliderWinsOverWhatIsGivenAndThatOverTheShadersOwn() {
        assertEquals(listOf(3f, 0.5f, 0f), ShaderCard.params(meta, emptyMap()))
        assertEquals(listOf(4f, 0.5f, 1f), ShaderCard.params(meta, mapOf("count" to "4", "shape" to "star", "nope" to "1")))
        assertEquals(listOf(4f, 0.25f, 0f), ShaderCard.params(meta, mapOf("count" to "4", "amp" to "1"), mapOf("amp" to 0.25f)))
        // Out of its range, it is brought into it, whoever gives it.
        assertEquals(1f, ShaderCard.params(meta, emptyMap(), mapOf("amp" to 9f))[1])
    }

    /** The weather plugin says "rain" as it rains. Whatever is installed under that name, the run goes on; a shader card's own is checked. */
    @Test
    fun aScenesShaderNeverStopsARun() {
        val once = ShaderMeta.parse("// @once 3\nuniform shader content;")
        val stat = WidgetSpec.Stat(WidgetBase(), value = "7", scene = "rain")
        val card = WidgetSpec.Shader(WidgetBase(), "shells", "Shells", params = mapOf("size" to "4"))
        val metas = mapOf("rain" to once, "shells" to meta)
        assertNull(ShaderCard.refused(listOf(stat), metas::get))
        assertEquals("the shader shells has no parameter 'size': it has count, amp, shape", ShaderCard.refused(listOf(stat, card), metas::get))
        assertNull("it isn't installed", ShaderCard.refused(listOf(card)) { null })
    }

    @Test
    fun whatTheShaderHasntGotIsNamed() {
        fun problem(params: Map<String, String> = emptyMap(), data: Map<String, List<Float>> = emptyMap(), vararg sliders: WidgetSpec.ShaderSlider) =
            ShaderCard.problem("shells", meta, params, data, sliders.toList())
        assertNull(problem(mapOf("count" to "4", "shape" to "star"), mapOf("electrons" to listOf(2f, 8f)), amp))
        assertEquals("the shader shells has no parameter 'size': it has count, amp, shape", problem(mapOf("size" to "4")))
        assertTrue(problem(mapOf("shape" to "square"))!!.startsWith("the shader shells can't take 'square' for shape"))
        assertEquals("the shader shells has no @data 'points': it has electrons", problem(data = mapOf("points" to listOf(1f))))
        assertEquals("the shader shells takes 4 numbers for electrons, not 5", problem(data = mapOf("electrons" to List(5) { 1f })))
        assertEquals("the shader shells takes words for shape: a slider sets a number", problem(sliders = arrayOf(amp.copy(param = "shape"))))
        assertTrue(problem(sliders = arrayOf(amp.copy(param = "size")))!!.contains("no parameter 'size'"))
    }

    @Test
    fun aSliderStartsAtItsOwnValueThenTheCardsThenTheShaders() {
        assertEquals(0.8f, ShaderCard.start(amp.copy(value = 0.8f), meta, mapOf("amp" to "0.3")))
        assertEquals(0.3f, ShaderCard.start(amp, meta, mapOf("amp" to "0.3")))
        assertEquals("before the header is read", 0.3f, ShaderCard.start(amp, null, mapOf("amp" to "0.3")))
        assertEquals(0.5f, ShaderCard.start(amp, meta, emptyMap()))
        assertEquals("at its end", 0.2f, ShaderCard.start(amp, meta, mapOf("amp" to "0")))
        // No slider can draw a value that isn't a number: it would end the app.
        for (text in listOf("NaN", "Infinity", "-Infinity")) assertEquals(text, amp.min, ShaderCard.start(amp, null, mapOf("amp" to text)))
    }

    @Test
    fun aSlidersStepsAndWords() {
        assertEquals(0.5f, ShaderCard.snap(amp, 0.52f), 0.0001f)
        assertEquals(1f, ShaderCard.snap(amp, 7f))
        assertEquals(0.52f, ShaderCard.snap(amp.copy(step = null), 0.52f))
        assertEquals("the stops between 0.2 and 1", 7, ShaderCard.stops(amp))
        assertEquals("too many to tell apart", 0, ShaderCard.stops(amp.copy(step = 0.01f)))
        assertEquals(0, ShaderCard.stops(amp.copy(step = null)))
        assertEquals("0.8", ShaderCard.text(amp, 0.8000001f))
        assertEquals("1.0", ShaderCard.text(amp, 1f))
        val angle = WidgetSpec.ShaderSlider("phase", "φ", -90f, 90f, step = 5f, unit = "°")
        assertEquals("45°", ShaderCard.text(angle, 45f))
        assertEquals("2 rad/s", ShaderCard.text(angle.copy(unit = "rad/s"), 2f))
        assertEquals("no minus zero", "0°", ShaderCard.text(angle, -0f))
    }
}
