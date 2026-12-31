// REVIEWED: no
package com.mtwabpin.kolahal.shader

import com.mtwabpin.kolahal.shaderFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** A still shader's scene taken apart from the rest ([ShaderScene]), and what makes its picture stale ([SceneKey]). */
class ShaderSceneTest {
    private val head = "uniform shader content;\nuniform float2 resolution;\nuniform float2 touch;\n"
    private val scene = "half4 scene(float2 p) {\n    if (p.x > 1.0) { return half4(1.0); }\n    return half4(0.0); // } a brace\n}\n"
    private val main = "half4 main(float2 xy) {\n    half4 c = content.eval(xy);\n    return c.a > 0.999 ? c : scene(xy);\n}\n"

    private fun of(source: String) = ShaderScene.of(source)

    @Test
    fun theTwoProgramsAreMadeOfTheOne() {
        val made = checkNotNull(of(head + scene + main))
        assertEquals(
            "\nuniform float2 resolution;\nuniform float2 touch;\n" + scene + "half4 main(float2 xy) { return half4(scene(xy)); }\n",
            made.scene,
        )
        assertEquals(
            head + "uniform shader kolahalScene;\nhalf4 scene(float2 p) { return kolahalScene.eval(p); }\n" + main,
            made.over,
        )
    }

    /** The order of the functions, and words in comments, don't matter. */
    @Test
    fun itIsFoundWhereverItIs() {
        assertNotNull(of(main + head + "// half4 scene(float2 xy) { of content }\n/* scene(touch) */\n" + scene))
        assertNotNull(of(head + scene + main.replace("scene(xy)", "scene( xy )")))
        assertNotNull(of(head + scene + main.replace("half4 main", "float4 main")))
    }

    @Test
    fun aShaderWithoutASceneOfItsOwnIsDrawnWhole() {
        assertNull(of(head + main.replace("scene(xy)", "c")))
        assertNull(of(head + scene.replace("half4 scene", "float3 scene") + main))
        // Never asked for.
        assertNull(of(head + scene + main.replace("scene(xy)", "c")))
        assertNull(of(head + scene.dropLast(2) + main))
        assertNull(of(""))
    }

    /** What isn't in the picture, or changes many times a second, can't be in the scene or a function it may use. */
    @Test
    fun aSceneThatReadsWhatThePictureCantHaveIsDrawnWhole() {
        for (name in listOf("content.eval(p).r", "touch.x", "touchAge", "pressed", "tilt.x")) {
            assertNull(name, of(head + scene.replace("half4(0.0)", "half4($name)") + main))
            assertNull(name, of(head + "float other(float2 p) { return $name; }\n" + scene + main))
        }
        // The rest of the shader can read them.
        assertNotNull(of(head + scene + main.replace("c.a >", "touch.x + c.a >")))
    }

    /** The turn is as the touch, where it is the uniform. A variable of that name, as shaders from before it have, is nothing. */
    @Test
    fun aSceneThatReadsTheTurnIsDrawnWhole() {
        val turns = head + "uniform float2 turn;\n"
        assertNull(of(turns + scene.replace("half4(0.0)", "half4(turn.x)") + main))
        assertNull(of(turns + "float other(float2 p) { return turn.y; }\n" + scene + main))
        assertNotNull(of(turns + scene + main.replace("c.a >", "turn.x + c.a >")))
        assertNotNull(of(head + "float other(float turn) { return turn; }\n" + scene + main))
    }

    /** The picture holds each pixel's own place only. */
    @Test
    fun aSceneAskedForElsewhereIsDrawnWhole() {
        assertNull(of(head + scene + main.replace("scene(xy)", "scene(xy + 1.0)")))
        assertNull(of(head + scene + main.replace("scene(xy)", "scene(xy) + scene(c.rg)")))
        assertNull(of(head + scene + "half4 twice(float2 p) { return scene(p); }\n" + main))
        for (moved in listOf("xy = xy.yx;", "xy += 2.0;", "xy.x *= 0.5;")) {
            assertNull(moved, of(head + scene + main.replace("    return", "    $moved\n    return")))
        }
        // Compared, it is where it was.
        assertNotNull(of(head + scene + main.replace("    return", "    if (xy == float2(0.0)) return c;\n    return")))
    }

    @Test
    fun theseOfKolahalsHaveOne() {
        for (name in listOf("starry", "kintsugi", "windows", "dunes", "seismograph", "plant-shadow", "stained-glass", "hourglass")) {
            val source = shaderFile(name).readText()
            val made = checkNotNull(of(source)) { name }
            assertFalse(name, Regex("""content\s*\.\s*eval""").containsMatchIn(made.scene))
            assertTrue(name, "content.eval(xy)" in made.over && "${ShaderScene.PICTURE}.eval(xy)" in made.over)
            // Kolahal sets the same uniforms in both.
            val uniforms = ShaderMeta.uniforms(source)
            assertEquals(name, uniforms.filter { it.name != ShaderMeta.INPUT }, ShaderMeta.uniforms(made.scene))
            assertEquals(name, uniforms, ShaderMeta.uniforms(made.over).filter { it.name != ShaderScene.PICTURE })
        }
    }

    private fun frame(change: ShaderFrame.() -> Unit = {}) = ShaderFrame().apply {
        width = 1080f
        height = 2340f
        date = floatArrayOf(2026f, 12f, 23f, 36_005f)
        change()
    }

    private fun key(params: List<Float> = listOf(0.5f), photo: Any? = null, change: ShaderFrame.() -> Unit = {}) =
        SceneKey.of(frame(change), params, photo)

    /** The seconds of the minute, a touch and the lean don't make the picture stale. */
    @Test
    fun thePictureHoldsWhileWhatItShowsIsTheSame() {
        assertEquals(key(), key())
        assertEquals(key(), key { date = floatArrayOf(2026f, 12f, 23f, 36_059f) })
        assertEquals(key(), key { touched(5f, 6f, 0f, animated = false) })
        assertEquals(key(), key { pressed = true })
        assertEquals(key(), key { tiltX = 0.4f })
    }

    @Test
    fun whatItShowsMakesItStale() {
        val changed = mapOf(
            "width" to key { width = 1000f },
            "height" to key { height = 2000f },
            "minute" to key { date = floatArrayOf(2026f, 12f, 23f, 36_060f) },
            "day" to key { date = floatArrayOf(2026f, 12f, 24f, 36_005f) },
            "the moment of the clock" to key { seconds = 3f },
            "battery" to key { battery = 0.4f },
            "charging" to key { charging = 1f },
            "corner" to key { corner = 90f },
            "cutout" to key { cutout[3] = 80f },
            "a parameter" to key(params = listOf(0.51f)),
            "the photo" to key(photo = Any()),
        )
        for ((what, other) in changed) assertNotEquals(what, key(), other)
    }

    /** The key is of the moment: the frame it was made from is used again for the next. */
    @Test
    fun theKeyDoesntChangeWithTheFrame() {
        val frame = frame()
        val key = SceneKey.of(frame, emptyList(), null)
        frame.cutout[0] = 5f
        frame.date!![3] = 0f
        assertEquals(SceneKey.of(frame(), emptyList(), null), key)
    }
}
