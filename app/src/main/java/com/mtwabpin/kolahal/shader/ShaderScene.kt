// REVIEWED: no
package com.mtwabpin.kolahal.shader

/**
 * The two programs Kolahal makes of a shader that stands still, a moving one only while it is kept still ([ShaderStill]),
 * and has its scene in a function of its own, `half4 scene(float2 xy)`, so that the scene is worked out once and kept as a picture:
 * - [scene] draws only the scene, with nothing over it: the picture;
 * - [over] is the shader with the scene read from that picture ([PICTURE]). The rest of it, what it does to the
 *   text too, is as it was.
 *
 * Pure: it works on the text. A shader that can't be taken apart ([of]) is drawn whole, as any other.
 */
class ShaderScene private constructor(val scene: String, val over: String) {
    companion object {
        /** The uniform of the scene's picture in [over]. */
        const val PICTURE = "kolahalScene"

        private val COMMENTS = Regex("""//[^\n]*|/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
        private val UNIFORM = Regex("""\buniform\s[^;]*;""")
        private val CONTENT = Regex("""\buniform\s+shader\s+${ShaderMeta.INPUT}\s*;""")
        private val SCENE = Regex("""\b(half4)\s+scene\s*\(\s*(?:float2|vec2)\s+(\w+)\s*\)\s*\{""")
        private val MAIN = Regex("""\b(half4|float4|vec4)\s+main\s*\(\s*(?:float2|vec2)\s+(\w+)\s*\)\s*\{""")
        private val CALL = Regex("""\bscene\s*\(""")

        /**
         * What a scene can't read, nor any function beside `main`: the surface it is drawn over, which isn't in the
         * picture, and what changes many times a second, which would draw the picture again each time.
         */
        private val BARRED = Regex("""\b(?:${ShaderMeta.INPUT}|touch|touchAge|${ShaderMeta.PRESSED}|${ShaderTilt.NAME}|$PICTURE)\b""")

        /** Barred as well, but only in a shader that declares it: others have a variable of that name. */
        private val TURN = Regex("""\b${ShaderTurn.NAME}\b""")

        /**
         * [source] taken apart, or null when it has no scene of its own: no `half4 scene(float2 xy)`, one that reads
         * something it can't ([BARRED], [TURN]), or a `main` that asks for it anywhere but at its own pixel.
         */
        fun of(source: String): ShaderScene? {
            // As long as the source, so a place in one is the same place in the other.
            val code = COMMENTS.replace(source) { c -> c.value.map { if (it == '\n') '\n' else ' ' }.joinToString("") }
            val content = CONTENT.find(code)?.range ?: return null
            val scene = function(code, SCENE) ?: return null
            val main = function(code, MAIN) ?: return null

            val inMain = code.substring(main.body)
            val beside = UNIFORM.replace(code.replaceRange(main.whole, " "), " ")
            if (BARRED.containsMatchIn(beside)) return null
            if (TURN.containsMatchIn(beside) && ShaderMeta.uniforms(source).any { it.name == ShaderTurn.NAME }) return null
            // Its definition is the only other place that names it.
            if (CALL.findAll(beside).count() != 1) return null
            val calls = CALL.findAll(inMain).count()
            if (calls == 0 || calls != Regex("""\bscene\s*\(\s*${main.at}\s*\)""").findAll(inMain).count()) return null
            // A place that main moves isn't its pixel any more.
            if (Regex("""\b${main.at}\s*(?:\.\w+\s*)?(?:[-+*/]?=(?!=)|\+\+|--)""").containsMatchIn(inMain)) return null

            return ShaderScene(
                scene = edit(source, main.body to "{ return ${main.type}(scene(${main.at})); }", content to ""),
                over = edit(
                    source,
                    scene.body to "{ return $PICTURE.eval(${scene.at}); }",
                    scene.whole.first until scene.whole.first to "uniform shader $PICTURE;\n",
                ),
            )
        }

        /** A function in the code: all of it, its body with the braces, its type and the name of its place. */
        private class Part(val whole: IntRange, val body: IntRange, val type: String, val at: String)

        /** The one function that [head] finds in [code]; null for none, for two, and when its braces don't close. */
        private fun function(code: String, head: Regex): Part? {
            val m = head.findAll(code).singleOrNull() ?: return null
            val open = m.range.last
            var depth = 0
            for (i in open until code.length) {
                if (code[i] == '{') depth++
                if (code[i] == '}' && --depth == 0) return Part(m.range.first..i, open..i, m.groupValues[1], m.groupValues[2])
            }
            return null
        }

        /** [source] with each range replaced by its text. */
        private fun edit(source: String, vararg edits: Pair<IntRange, String>): String =
            edits.sortedByDescending { it.first.first }.fold(source) { text, (range, new) -> text.replaceRange(range, new) }
    }
}

/**
 * What a scene's picture is drawn with. While it is the same, the picture holds; another one makes it stale. The
 * theme's colors and the grid aren't in it: another theme or grid makes the surface's drawing anew, picture and all.
 */
data class SceneKey(
    val width: Float,
    val height: Float,
    /** The year, the month, the day and the minute of the day; null for a shader without `date`. */
    val minute: List<Int>?,
    /** The shader's clock: 0 for one that isn't `@animated`, and the moment that a moving one is kept still at ([ShaderStill]). */
    val seconds: Float,
    val battery: Float,
    val charging: Float,
    val corner: Float,
    val cutout: List<Float>,
    val params: List<Float>,
    /** The shader's photo. Another one, even an equal one, is another. */
    val photo: Any?,
) {
    companion object {
        /** For a surface drawn with [frame], whose `date` is set when the shader reads it. */
        fun of(frame: ShaderFrame, params: List<Float>, photo: Any?): SceneKey = SceneKey(
            frame.width, frame.height,
            frame.date?.let { listOf(it[0].toInt(), it[1].toInt(), it[2].toInt(), (it[3] / 60f).toInt()) },
            frame.seconds,
            frame.battery, frame.charging, frame.corner, frame.cutout.toList(), params, photo,
        )
    }
}
