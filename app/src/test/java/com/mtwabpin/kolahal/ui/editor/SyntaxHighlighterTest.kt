// LAST_UPDATED: [2026-12-23 Wed 23:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import androidx.compose.ui.text.AnnotatedString
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.withValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The editor's colors: kept tokens and a kept answer give what coloring afresh gives. */
class SyntaxHighlighterTest {
    private val lua = """
        -- @every 1h
        local n = 0
        for i = 1, 10 do n = n + i end
        if n > 3 then print("sum " .. n) end
        return 'done'
    """.trimIndent()

    private val js =
        "// @every 1h\nconst x = `a\nb`;\nif (x) { http.get(\"https://example.com\"); }\nreturn 42.5;"

    @Test
    fun keptTokensColorAsAFreshHighlighter() {
        for ((lang, code) in listOf(Syntax.LUA to lua, Syntax.JS to js)) {
            val tokens = LineTokens(lang)
            // Warm the shared tokens with other text first, as typing does.
            SyntaxHighlighter(lang, tokens).filter(AnnotatedString(code.replace("1", "2")))
            val fresh = SyntaxHighlighter(lang).filter(AnnotatedString(code)).text
            val kept = SyntaxHighlighter(lang, tokens).filter(AnnotatedString(code)).text
            assertEquals("$lang", fresh, kept)
        }
    }

    /** A shader's code: its types, the names Kolahal sets, its numbers and its comments each have their color. */
    @Test
    fun aShadersCodeIsColored() {
        val code = "uniform float time; // seconds\nhalf4 main(float2 p) { return half4(0.5); }"
        val colored = SyntaxHighlighter(Syntax.AGSL).filter(AnnotatedString(code)).text
        val parts = colored.spanStyles.map { code.substring(it.start, it.end) }
        assertEquals(
            listOf("uniform", "float", "time", "// seconds", "half4", "float2", "return", "half4", "0.5"),
            parts
        )
    }

    /**
     * A shader's header line has its word after the @ in the keyword color, inside the comment; a comment after code
     * is a comment only. The names Kolahal sets have a color of their own, and other names none.
     */
    @Test
    fun aShadersHeaderAndKolahalsNames() {
        fun tokens(line: String): List<Pair<String, Int>> {
            val t = LineTokens(Syntax.AGSL).of(line)
            return (t.indices step 3).map { line.substring(t[it], t[it + 1]) to t[it + 2] }
        }
        assertEquals(
            listOf("// " to LineTokens.COMMENT, "@name" to LineTokens.KEYWORD, " Glow" to LineTokens.COMMENT),
            tokens("// @name Glow"),
        )
        assertEquals(
            listOf("//" to LineTokens.COMMENT, "@animated" to LineTokens.KEYWORD),
            tokens("  //@animated"),
        )
        assertEquals(
            listOf("float" to LineTokens.KEYWORD, "1" to LineTokens.NUMBER, "// @name not a header" to LineTokens.COMMENT),
            tokens("float x = 1; // @name not a header"),
        )
        assertEquals(
            listOf(
                "uniform" to LineTokens.KEYWORD, "shader" to LineTokens.KEYWORD, "content" to LineTokens.HOST,
                "uniform" to LineTokens.KEYWORD, "float2" to LineTokens.KEYWORD, "resolution" to LineTokens.HOST,
                "half4" to LineTokens.KEYWORD, "accent" to LineTokens.HOST,
            ),
            tokens("uniform shader content; uniform float2 resolution; half4 mine = accent;"),
        )
        // Scripts have no such names: `time` in Lua is a plain name.
        assertTrue(LineTokens(Syntax.LUA).of("local time = 1").let { t -> (t.indices step 3).none { t[it + 2] == LineTokens.HOST } })
        // The names Kolahal sets have the info color.
        val code = "uniform float time;"
        val time = SyntaxHighlighter(Syntax.AGSL).filter(AnnotatedString(code)).text.spanStyles
            .single { code.substring(it.start, it.end) == "time" }.item
        assertEquals(Term.info, time.color)
    }

    /**
     * The uniforms a shader's photo brings, its name and its size, have the color of the names Kolahal sets. They
     * follow the `@image` line: another name there colors the lines already seen again.
     */
    @Test
    fun aShadersPhotoIsColored() {
        val tokens = LineTokens(Syntax.AGSL)
        fun named(code: String) = SyntaxHighlighter(Syntax.AGSL, tokens).filter(AnnotatedString(code)).text.spanStyles
            .filter { it.item.color == Term.info }.map { code.substring(it.start, it.end) }
        val body = "\nuniform shader photo;\nuniform float2 photoSize;\nuniform shader other;"
        assertEquals(listOf("photo", "photoSize"), named("// @image photo Photo$body"))
        assertEquals(listOf("other"), named("// @image other$body"))
        assertEquals(emptyList<String>(), named("// @name Glow$body"))
    }

    @Test
    fun theSameTextIsntColoredAgain() {
        val h = SyntaxHighlighter(Syntax.LUA)
        val first = h.filter(AnnotatedString(lua))
        assertSame(first, h.filter(AnnotatedString(lua)))
        // A changed text is colored for what it now says.
        val changed = h.filter(AnnotatedString("$lua\nprint(1)"))
        assertEquals(
            SyntaxHighlighter(Syntax.LUA).filter(AnnotatedString("$lua\nprint(1)")).text,
            changed.text
        )
    }

    /** The last answer stands only for the theme it was colored in. */
    @Test
    fun aNewThemeColorsAgain() {
        withValue(Term::palette, Palettes.green) {
            val h = SyntaxHighlighter(Syntax.LUA)
            val green = h.filter(AnnotatedString(lua))
            withValue(Term::palette, Palettes.dracula) {
                val dracula = h.filter(AnnotatedString(lua))
                assertNotSame(green, dracula)
                assertEquals(
                    SyntaxHighlighter(Syntax.LUA).filter(AnnotatedString(lua)).text,
                    dracula.text
                )
            }
        }
    }

    /** A big script is colored without bold and italic, which make its layout far slower; a usual one keeps them. */
    @Test
    fun aBigScriptIsColoredOnly() {
        fun fonts(code: String) =
            SyntaxHighlighter(Syntax.LUA).filter(AnnotatedString(code)).text.spanStyles
                .count { it.item.fontWeight != null || it.item.fontStyle != null }
        assertTrue(fonts(lua) > 0)
        val big = buildString { while (length <= 8_000) append(lua).append('\n') }
        assertEquals(0, fonts(big))
        // The colors stay.
        assertTrue(SyntaxHighlighter(Syntax.LUA).filter(AnnotatedString(big)).text.spanStyles.size > 100)
    }

    /** The kept tokens hold a bounded amount of text, not a number of lines: a long script stays whole. */
    @Test
    fun keptTokensAreBoundedByText() {
        val tokens = LineTokens(Syntax.LUA)
        // More lines than the 8,000 once kept, all of them kept.
        val short = (0 until 9_000).map { "local x$it = $it" }
        short.forEach { tokens.of(it) }
        assertEquals(short.sumOf { it.length }.toLong(), tokens.keptChars)
        // Copies of a long line typed on, and very long lines: no more than the cap.
        repeat(3_000) { tokens.of("local s = '" + "a".repeat(1_500) + it + "'") }
        repeat(500) { tokens.of("-- " + "b".repeat(5_000) + it) }
        assertTrue(tokens.keptChars <= LineTokens.KEPT_CHARS + LineTokens.KEPT_LONG_CHARS)
        // A line let go is tokenized again alike.
        assertTrue(LineTokens(Syntax.LUA).of(short[0]).contentEquals(tokens.of(short[0])))
    }

    /** A window colors its lines as the whole script would, and no others. */
    @Test
    fun aWindowColorsOnlyItsLines() {
        for ((lang, code) in listOf(
            Syntax.LUA to lua,
            Syntax.JS to "$js\nconst y = `x\ny`;\n// end"
        )) {
            val starts = listOf(0) + code.indices.filter { code[it] == '\n' }.map { it + 1 }
            fun lineOf(offset: Int) = starts.indexOfLast { it <= offset }
            val whole = SyntaxHighlighter(lang).filter(AnnotatedString(code)).text.spanStyles
            for (window in listOf(0..0, 1..2, 2..100, 50..60)) {
                val part = SyntaxHighlighter(
                    lang,
                    window = window
                ).filter(AnnotatedString(code)).text.spanStyles
                // Every color in the window, as colored whole; none outside it.
                val expected =
                    whole.filter { r -> (lineOf(r.start)..lineOf((r.end - 1).coerceAtLeast(r.start))).any { it in window } }
                assertEquals(
                    "$lang $window",
                    expected.map { Triple(it.start, it.end, it.item) }.toSet(),
                    part.map { Triple(it.start, it.end, it.item) }.toSet()
                )
            }
        }
        assertNotEquals(
            SyntaxHighlighter(Syntax.LUA, window = 0..10),
            SyntaxHighlighter(Syntax.LUA, window = 5..15)
        )
    }

    @Test
    fun findMatchesAreEqualByWhatTheyMark() {
        assertEquals(
            MatchHighlights(intArrayOf(1, 5), 2, 5),
            MatchHighlights(intArrayOf(1, 5), 2, 5)
        )
        assertNotEquals(
            MatchHighlights(intArrayOf(1, 5), 2, 5),
            MatchHighlights(intArrayOf(1, 5), 2, 1)
        )
    }

    /** Two languages' highlighters are not the same. */
    @Test
    fun eachLanguageHasItsOwnHighlighter() {
        assertNotEquals(SyntaxHighlighter(Syntax.LUA), SyntaxHighlighter(Syntax.JS))
        assertEquals(SyntaxHighlighter(Syntax.LUA), SyntaxHighlighter(Syntax.LUA))
    }

    /** A very long line (minified JSON) has no colors; the lines around it keep theirs. */
    @Test
    fun aVeryLongLineIsNotColored() {
        val long = "\"b\": [" + (1..2_000).joinToString(",") { "\"k$it\"" } + "],"
        assertTrue(long.length > SyntaxHighlighter.MAX_COLORED_LINE)
        val code = "{\"a\": 1,\n$long\n\"c\": 2}"
        val spans = SyntaxHighlighter(Syntax.JSON).filter(AnnotatedString(code)).text.spanStyles
        val from = code.indexOf(long)
        val to = from + long.length
        assertTrue("the first line is colored", spans.any { it.end <= from })
        assertTrue("the last line is colored", spans.any { it.start > to })
        assertTrue("the long line is not", spans.none { it.start in from until to })
    }

    /** JSON: keys in the keyword color, string values in the string color, other values in the number color. */
    @Test
    fun jsonColorsKeysAndValues() {
        val line =
            """  "name" : "Tea \"hot\"", "n": -1.5e3, "ok": true, "none": null, "list": ["a", 2]"""
        val t = LineTokens(Syntax.JSON).of(line)
        val got = (t.indices step 3).map { line.substring(t[it], t[it + 1]) to t[it + 2] }
        assertEquals(
            listOf(
                "\"name\"" to LineTokens.KEYWORD,
                "\"Tea \\\"hot\\\"\"" to LineTokens.STRING,
                "\"n\"" to LineTokens.KEYWORD,
                "-1.5e3" to LineTokens.NUMBER,
                "\"ok\"" to LineTokens.KEYWORD,
                "true" to LineTokens.NUMBER,
                "\"none\"" to LineTokens.KEYWORD,
                "null" to LineTokens.NUMBER,
                "\"list\"" to LineTokens.KEYWORD,
                "\"a\"" to LineTokens.STRING,
                "2" to LineTokens.NUMBER,
            ),
            got,
        )
        // Backticks mean nothing in JSON: no template string is colored across lines.
        val code = "{\n  \"a\": \"`x\",\n  \"b\": 1,\n  \"c\": \"y`\"\n}"
        val spans = SyntaxHighlighter(Syntax.JSON).filter(AnnotatedString(code)).text.spanStyles
        assertTrue(spans.none { it.end - it.start > 6 })
    }
}
