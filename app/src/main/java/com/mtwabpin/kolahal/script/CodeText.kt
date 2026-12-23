// LAST_UPDATED: [2026-12-23 Wed 19:08]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang

/**
 * Tells a plugin's code from its comments and strings, for everything that searches the code for names:
 * which switches show for a plugin ([ScriptMeta.setsStatus]) and the editor's check ([ScriptCheck]).
 *
 * It reads the text once, as the engines do: Lua 5.4 (LuaJava) and QuickJS. It never takes code for a comment or a
 * string: at the first place it isn't sure of, [names] stops, and all that follows counts as code. Such places are:
 * - a string, template, comment or regular expression that doesn't end, and brackets that don't match;
 * - in JavaScript, a `/` that may divide or start a regular expression (after a block's `}`, or a word such as
 *   `await`), and `<!--`, a `-->` that starts a line, `#!` and a `\` in a name.
 *
 * kolahal-scripts' tools/rules.mjs reads plugins the same way.
 */
internal object CodeText {
    private enum class Part { COMMENT, STRING, REGEX }

    /**
     * The language [code] is written in, from the comment it starts with, as each plugin with a header does. Null
     * when it starts with anything else. The text alone decides, so that every reader of a plugin gets one answer.
     */
    fun langOf(code: String): ScriptLang? {
        val start = code.indexOfFirst { !it.isWhitespace() }
        return when {
            start < 0 -> null
            code.startsWith("--", start) -> ScriptLang.LUA
            code.startsWith("//", start) || code.startsWith("/*", start) -> ScriptLang.JS
            else -> null
        }
    }

    /**
     * [code] without what is only prose, to search for the names it uses: its comments, regular expressions and
     * strings are left out. Of a string this stays:
     * - all of it, when it is one word: `_G["http"]`, `{ "url": link }`;
     * - the names of its fields, when it holds JSON: `'{"image": …}'`;
     * - all of it, when the code can run text ([runsText]): `load("return http")`. The code in a template's
     *   `${ … }` is code.
     * When its language isn't known ([langOf]), it is read as both, and what either leaves in stays.
     * U+FEFF, a space in JavaScript, is made a plain one: beside it, Android's `\b` finds no end of a word.
     */
    fun names(code: String): String =
        (langOf(code)?.let { names(code, it) } ?: ScriptLang.entries.joinToString("\n") { names(code, it) }).replace('\uFEFF', ' ')

    private fun names(code: String, lang: ScriptLang): String {
        val out = StringBuilder(code.length)
        // The comments, two numbers each, for code that can run text: its strings go back in.
        val comments = ArrayList<Int>()
        var from = 0
        scan(code, lang, guess = false) { part, start, end ->
            out.append(code, from, start).append(' ')
            from = end
            if (part == Part.COMMENT) {
                comments += start
                comments += end
            } else if (part == Part.STRING) {
                val text = code.substring(start, end)
                if (text.length <= WORD_MAX && WORD.matches(text)) out.append(text)
                else if (':' in text) for (key in KEY.findAll(text)) out.append('{').append(key.groupValues[1]).append(':')
                out.append(' ')
            }
        }
        out.append(code, from, code.length)
        if (!runsText(out, lang)) return out.toString()
        out.setLength(0)
        from = 0
        for (k in comments.indices step 2) {
            out.append(code, from, comments[k]).append(' ')
            from = comments[k + 1]
        }
        return out.append(code, from, code.length).toString()
    }

    /** A string of one word, in the quotes of either language. */
    private val WORD = Regex("""(["'`])\w+\1|\[(=*)\[\s*\w+]\2]""")
    private const val WORD_MAX = 60

    /** A field's name in JSON, also where its quotes are escaped. */
    private val KEY = Regex("""["'](\w{1,40})\\?["']\s*:""")

    private val OWN_LOAD = Regex("""\bfunction\s+load\b""")
    private val LOAD = Regex("""\bload\b""")
    private val GLOBAL_LOAD = Regex("""\.\s*load\b|["'\[]load["'\]]""")
    private val EVAL = Regex("""\b(eval|Function)\b|\.\s*constructor\b|["'`]constructor["'`]|\bconstructor\s*:""")

    /**
     * Whether code of these [names] can run text as code. Lua's sandbox has `load` alone, and a plugin's own
     * `function load()` isn't it. QuickJS has `eval`, and `Function`, which each function's `constructor` is too.
     */
    private fun runsText(names: CharSequence, lang: ScriptLang): Boolean = when (lang) {
        ScriptLang.LUA -> (if (OWN_LOAD.containsMatchIn(names)) GLOBAL_LOAD else LOAD).containsMatchIn(names)
        ScriptLang.JS -> EVAL.containsMatchIn(names)
    }

    /**
     * [code] with its comments, strings and regular expressions turned into spaces, for the editor's hints. Line
     * breaks stay where they are, so every offset keeps its line. The `${ … }` parts of a template are code.
     * Where it isn't sure it goes on with a guess: a quoted string that no quote closes ends with its line, and
     * anything else that never closes runs to the end.
     */
    fun codeOnly(code: String, lang: ScriptLang): String {
        val out = code.toCharArray()
        scan(code, lang, guess = true) { _, start, end ->
            for (k in start until end) if (out[k] != '\n') out[k] = ' '
        }
        return String(out)
    }

    /** Gives [found] each comment, string and regular expression of [code], in order. Where it isn't sure it stops, or goes on with a [guess]. */
    private fun scan(code: String, lang: ScriptLang, guess: Boolean, found: (Part, Int, Int) -> Unit) =
        if (lang == ScriptLang.LUA) lua(code, guess, found) else JsScan(code, guess, found).run()

    private fun lua(code: String, guess: Boolean, found: (Part, Int, Int) -> Unit) {
        val n = code.length
        // The level of the long bracket at [at] (`[[` is 0, `[==[` is 2), or -1 when there is none.
        fun level(at: Int): Int {
            if (at >= n || code[at] != '[') return -1
            var k = at + 1
            while (k < n && code[k] == '=') k++
            return if (k < n && code[k] == '[') k - at - 1 else -1
        }

        // Where the long bracket at [at] ends, or -1 when nothing closes it.
        fun longEnd(at: Int, level: Int): Int {
            val close = "]" + "=".repeat(level) + "]"
            val k = code.indexOf(close, at + level + 2)
            return if (k < 0) -1 else k + close.length
        }

        var i = 0
        while (i < n) {
            val c = code[i]
            val part = if (c == '-' && i + 1 < n && code[i + 1] == '-') Part.COMMENT else Part.STRING
            val end = when {
                part == Part.COMMENT -> level(i + 2).let { level -> if (level >= 0) longEnd(i + 2, level) else lineEnd(code, i) { it == '\n' || it == '\r' } }
                c == '[' && level(i) >= 0 -> longEnd(i, level(i))
                c == '"' || c == '\'' -> luaQuotedEnd(code, i)
                else -> {
                    i++
                    continue
                }
            }
            if (end < 0 && !guess) return
            val to = if (end >= 0) end else if (c == '"' || c == '\'') lineEnd(code, i) { it == '\n' || it == '\r' } else n
            found(part, i, to)
            i = to
        }
    }

    /** Where the quoted Lua string at [start] ends, or -1 when it doesn't. `\z` skips the spaces and line breaks after it. */
    private fun luaQuotedEnd(code: String, start: Int): Int {
        var k = start + 1
        while (k < code.length) {
            when (code[k]) {
                code[start] -> return k + 1
                '\n', '\r' -> return -1
                '\\' -> {
                    val next = code.getOrNull(k + 1) ?: return -1
                    k += 2
                    if (next == 'z') while (k < code.length && (code[k] == ' ' || code[k] in '\t'..'\r')) k++
                    // A line break of two characters is one, in either order.
                    else if ((next == '\n' || next == '\r') && k < code.length && code[k] != next && (code[k] == '\n' || code[k] == '\r')) k++
                }

                else -> k++
            }
        }
        return -1
    }

    private inline fun lineEnd(code: String, start: Int, ends: (Char) -> Boolean): Int {
        var k = start
        while (k < code.length && !ends(code[k])) k++
        return k
    }

    /** JavaScript's line ends: more than Lua's. */
    private fun endsLine(c: Char) = c == '\n' || c == '\r' || c == '\u2028' || c == '\u2029'

    /** The words that a `( … )` and then a statement follow: a `/` there starts a regular expression. */
    private val HEADS = setOf("if", "while", "for", "with")

    /** The words that a value follows: a `/` there starts a regular expression. */
    private val BEFORE_VALUE = setOf("return", "typeof", "case", "in", "delete", "void", "throw", "new", "do", "else", "instanceof")

    /** Words that are a name in one place and part of the language in another, or that no `/` follows. */
    private val EITHER = HEADS + setOf(
        "await", "yield", "of", "let", "break", "continue", "debugger", "default", "extends", "class", "function",
        "import", "export", "enum", "var", "const", "switch", "catch", "finally", "try",
    )

    /** What a `/` is after the last token: a division, the start of a regular expression, or one of the two. */
    private enum class Slash { DIVIDES, REGEX, UNSURE }

    private class JsScan(private val code: String, private val guess: Boolean, private val found: (Part, Int, Int) -> Unit) {
        private val n = code.length
        private var i = 0
        private var slash = Slash.REGEX

        /** The brackets open here: `(` `[` `{`, `i` for the `(` of a head ([HEADS]), `$` for a template's `${`. */
        private val open = ArrayList<Char>()

        /** Whether a line break came since the last token, or nothing did. */
        private var freshLine = true

        /** The last token is a `.`, so a word after it is a property: `x.return / 2`. */
        private var afterDot = false

        /** The last token is a head's word ([HEADS]). */
        private var head = false

        /** The end of the line where a [guess] found no end to a regular expression: it looks for no other before it. */
        private var noRegexTo = 0

        fun run() {
            if (code.startsWith("#!") && !guess) return
            while (i < n) {
                val c = code[i]
                val next = code.getOrElse(i + 1) { ' ' }
                val ok = when {
                    endsLine(c) -> { freshLine = true; i++; true }
                    c.isWhitespace() || c == '\uFEFF' -> { i++; true }
                    c == '/' && next == '/' -> { take(Part.COMMENT, lineEnd(code, i, ::endsLine)); true }
                    c == '/' && next == '*' -> comment()
                    c == '"' || c == '\'' -> quoted()
                    c == '`' -> template()
                    c == '/' -> slash()
                    c in '0'..'9' -> number()
                    isWord(c) || c == '#' -> { word(); true }
                    else -> sign(c, next)
                }
                if (!ok) return
            }
        }

        private fun take(part: Part, end: Int) {
            found(part, i, end)
            i = end
        }

        /** Ends a token, after which a `/` is what [slash] says. */
        private fun token(slash: Slash, dot: Boolean = false, head: Boolean = false) {
            this.slash = slash
            afterDot = dot
            this.head = head
            freshLine = false
        }

        private fun comment(): Boolean {
            val close = code.indexOf("*/", i + 2)
            if (close < 0 && !guess) return false
            val end = if (close < 0) n else close + 2
            if ((i until end).any { endsLine(code[it]) }) freshLine = true
            take(Part.COMMENT, end)
            return true
        }

        private fun quoted(): Boolean {
            var k = i + 1
            while (k < n && code[k] != code[i]) {
                if (code[k] == '\n' || code[k] == '\r') {
                    if (!guess) return false
                    take(Part.STRING, k)
                    token(Slash.DIVIDES)
                    return true
                }
                k += if (code[k] != '\\') 1 else if (code.startsWith("\r\n", k + 1)) 3 else 2
            }
            if (k >= n && !guess) return false
            take(Part.STRING, minOf(k + 1, n))
            token(Slash.DIVIDES)
            return true
        }

        /** A template's text, from its first quote or from the `}` that ends a `${`, to its last quote or the next `${`. */
        private fun template(): Boolean {
            var k = i + 1
            while (k < n) {
                when {
                    code[k] == '\\' -> k += 2
                    code[k] == '`' -> {
                        take(Part.STRING, k + 1)
                        token(Slash.DIVIDES)
                        return true
                    }

                    code[k] == '$' && code.getOrNull(k + 1) == '{' -> {
                        take(Part.STRING, k + 2)
                        open += '$'
                        token(Slash.REGEX)
                        return true
                    }

                    else -> k++
                }
            }
            if (guess) take(Part.STRING, n)
            return guess
        }

        /** A `/` that starts no comment. */
        private fun slash(): Boolean {
            if (slash == Slash.UNSURE && !guess) return false
            if (slash == Slash.REGEX && i >= noRegexTo) {
                val end = regexEnd()
                if (end >= 0) {
                    take(Part.REGEX, end)
                    token(Slash.DIVIDES)
                    return true
                }
                if (!guess) return false
                noRegexTo = lineEnd(code, i, ::endsLine)
            }
            i++
            token(Slash.REGEX)
            return true
        }

        /** Where the regular expression at [i] ends, with its flags, or -1 when it doesn't end on its line. A `/` in `[ … ]` doesn't end it. */
        private fun regexEnd(): Int {
            var k = i + 1
            var set = false
            while (k < n && !endsLine(code[k])) {
                when (code[k]) {
                    '\\' -> if (++k >= n || endsLine(code[k])) return -1
                    '[' -> set = true
                    ']' -> set = false
                    '/' -> if (!set) {
                        k++
                        while (k < n && isWord(code[k])) k++
                        return k
                    }
                }
                k++
            }
            return -1
        }

        private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_' || c == '$' || (c.code >= 0x80 && !c.isWhitespace() && !endsLine(c) && c != '\uFEFF')

        /**
         * A number, with the dot that belongs to it: the first after decimal digits. Any other makes a property of the
         * word after it, as in `0x1.return / 2`. False where the scan stops: at the dot of `017.`, which may be either.
         */
        private fun number(): Boolean {
            val start = i
            while (i < n && isWord(code[i])) i++
            val digits = code.substring(start, i)
            val decimal = digits.length == 1 || digits[0] != '0' || digits[1] == 'e' || digits[1] == 'E'
            if (!afterDot && digits.all { it in '0'..'9' || it == '_' } && code.getOrNull(i) == '.') {
                if (!decimal && !guess) return false
                i++
                while (i < n && isWord(code[i])) i++
            }
            // `1e-3`: the exponent's digits are the number's too.
            if (decimal && (code[i - 1] == 'e' || code[i - 1] == 'E') && (code.getOrNull(i) == '+' || code.getOrNull(i) == '-')) {
                i++
                while (i < n && isWord(code[i])) i++
            }
            token(Slash.DIVIDES)
            return true
        }

        /** A name or a word of the language. */
        private fun word() {
            val start = i++
            while (i < n && isWord(code[i])) i++
            val word = if (afterDot) "" else code.substring(start, i)
            // `for await ( … )` is a head too.
            val isHead = word in HEADS || word == "await" && head
            token(
                when (word) {
                    in BEFORE_VALUE -> Slash.REGEX
                    in EITHER -> Slash.UNSURE
                    else -> Slash.DIVIDES
                },
                head = isHead,
            )
        }

        /** Any other sign. False where the scan stops. */
        private fun sign(c: Char, next: Char): Boolean {
            when (c) {
                '(', '[', '{' -> {
                    open += if (c == '(' && head) 'i' else c
                    token(Slash.REGEX)
                }

                ')', ']', '}' -> {
                    val from = open.removeLastOrNull()
                    val matches = when (c) {
                        ')' -> from == '(' || from == 'i'
                        ']' -> from == '['
                        else -> from == '{' || from == '$'
                    }
                    if (!matches && !guess) return false
                    if (c == '}' && from == '$') return template()
                    token(if (from == 'i') Slash.REGEX else if (c == '}') Slash.UNSURE else Slash.DIVIDES)
                }

                '+', '-' -> if (next == c) {
                    if (!guess && c == '-' && freshLine && code.getOrNull(i + 2) == '>') return false
                    // After a value on its line it belongs to the value: `n++ / 2`.
                    val after = slash == Slash.DIVIDES && !freshLine
                    i++
                    token(if (after) Slash.DIVIDES else Slash.UNSURE)
                } else token(Slash.REGEX)

                '.' -> if (next == '.') {
                    // `...`, which a value follows.
                    while (code.getOrNull(i + 1) == '.') i++
                    token(Slash.REGEX)
                } else token(Slash.REGEX, dot = true)

                '<' -> {
                    if (!guess && code.startsWith("<!--", i)) return false
                    token(Slash.REGEX)
                }

                '\\' -> {
                    if (!guess) return false
                    token(Slash.DIVIDES)
                }

                else -> token(Slash.REGEX)
            }
            i++
            return true
        }
    }
}
