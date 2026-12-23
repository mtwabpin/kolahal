// LAST_UPDATED: [2026-12-23 Wed 15:50]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [CodeText] tells code from comments and strings. What each plugin is then read to use has its cases in
 * site/scripts/plugin-cases.json ([SiteScriptCheckTest]), which the website runs too.
 */
class CodeTextTest {
    /** [CodeText.names] of [code] after a header line of [lang], without the spaces around it. */
    private fun names(lang: ScriptLang, code: String): String {
        val header = if (lang == ScriptLang.LUA) "--\n" else "//\n"
        return CodeText.names(header + code).trim().replace(Regex(" +"), " ")
    }

    @Test
    fun theLanguageIsTheFirstCommentsMark() {
        assertEquals(ScriptLang.LUA, CodeText.langOf("\n  -- @title A"))
        assertEquals(ScriptLang.LUA, CodeText.langOf("--[[ a ]] log(1)"))
        assertEquals(ScriptLang.JS, CodeText.langOf("// @title A"))
        assertEquals(ScriptLang.JS, CodeText.langOf("/* a */ log(1)"))
        for (code in listOf("", " \n", "log(1) -- a", "#!lua\n-- a", "\uFEFF-- a")) assertNull(code, CodeText.langOf(code))
    }

    @Test
    fun ofAStringOnlyAWordAndTheFieldsOfJsonStay() {
        assertEquals("log( )", names(ScriptLang.LUA, "log(\"see http.get\") -- http"))
        assertEquals("log( \"http\" )", names(ScriptLang.LUA, "log(\"http\")"))
        assertEquals("log( [=[http]=] )", names(ScriptLang.LUA, "log([=[http]=])"))
        assertEquals("f( {url:{at: )", names(ScriptLang.JS, "f('{\"url\": \"to the web\", \"at\": 1}')"))
        assertEquals("f( a.b )", names(ScriptLang.JS, "f(`one \${a.b} two`)"))
    }

    @Test
    fun codeThatRunsTextKeepsItsStringsButNotItsComments() {
        assertEquals("load(\"return http\")", names(ScriptLang.LUA, "load(\"return http\") -- web"))
        assertEquals("eval(\"http.get(a)\");", names(ScriptLang.JS, "eval(\"http.get(a)\"); // web"))
        // A comment or a string that says load runs nothing.
        assertEquals("log( )", names(ScriptLang.LUA, "log(\"can't load http\") -- load"))
    }

    /** From the first place it isn't sure of, everything stays: a comment may be code there. */
    @Test
    fun whereItIsNotSureTheRestIsCode() {
        assertEquals("{ }\n/a/; // web", names(ScriptLang.JS, "{ }\n/a/; // web"))
        assertEquals("a = \"b\n-- web", names(ScriptLang.LUA, "a = \"b\n-- web"))
        assertEquals("a = 017.b; // web", names(ScriptLang.JS, "a = 017.b; // web"))
    }

    /** The scan reads every plugin of the library to its end, so none has a comment that counts as code. */
    @Test
    fun theLibraryIsReadToItsEnd() {
        val files = sourceFile("src/main/assets/library").walk().filter { it.extension in setOf("lua", "js") }.toList()
        assertTrue(files.size > 40)
        for (file in files) {
            val code = file.readText()
            assertEquals(file.name, ScriptLang.entries.first { it.ext == file.extension }, CodeText.langOf(code))
            val mark = if (file.extension == "lua") "--" else "//"
            assertTrue(file.name, "LASTLINE" !in CodeText.names("$code\n$mark LASTLINE"))
        }
    }

    /** The check of a plugin that is being written goes on where the scan isn't sure, and every offset stays. */
    @Test
    fun codeOnlyGoesOn() {
        val code = "{ }\n/a.b/; let c = \"notes.txt; // d\nnotes.lst(`\${web.x} e`) /* f"
        val out = CodeText.codeOnly(code, ScriptLang.JS)
        assertEquals(code.length, out.length)
        assertEquals("notes.lst(   web.x    )", out.lines()[2].trimEnd())
        assertTrue("notes" !in out.lines()[1])
    }

    /** Text made to be slow: a line of regular expressions that never end, quotes and brackets by the thousand. */
    @Test(timeout = 20_000)
    fun oddTextIsReadInOnePass() {
        for (unit in listOf("(/[", "[=", "'\\\n", "`\${", "{\"a\" ", "--[[", "/*", "\"a\":", "}/", "load", "1e")) {
            val text = unit.repeat(256 * 1024 / unit.length)
            CodeText.names(text)
            for (lang in ScriptLang.entries) CodeText.codeOnly(text, lang)
        }
    }

    /** U+FEFF is a space in JavaScript. It goes, as Android's regular expressions see no end of a word beside it (OfflinePluginsTest). */
    @Test
    fun anOddSpaceIsAPlainOne() {
        assertEquals("  \nawait http .get(link)", CodeText.names("// a\nawait\uFEFFhttp\uFEFF.get(link)").replace(Regex("^ +"), "  "))
    }
}
