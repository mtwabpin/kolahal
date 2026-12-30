// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptCheckTest {
    private fun lua(code: String) = ScriptCheck.check(code.trimIndent(), ScriptLang.LUA)

    @Test
    fun aNameTheApiDoesntHave() {
        assertEquals(
            listOf(ScriptCheck.Issue(2, "http.gte isn't in the API: http.get?")), lua(
                """
            local ok = 1
            local r = http.gte("https://example.com")
        """
            )
        )
    }

    /** A `sleep` with a plain number over 5. What it holds in a variable can't be told. The other cases are in site/scripts/plugin-cases.json. */
    @Test
    fun aSleepInMilliseconds() {
        val hint = "sleep takes seconds, up to 5: sleep(0.3) waits 300 ms"
        assertEquals(
            listOf(ScriptCheck.Issue(1, hint), ScriptCheck.Issue(3, hint)),
            lua("sleep(300)\nsleep(0.3) sleep(5) sleep(5.0) sleep(ms) sleep(60 / 20)\nsleep( 5.5 ) sleep(10)"),
        )
        assertEquals(listOf(ScriptCheck.Issue(2, hint)), ScriptCheck.check("await sleep(1);\nawait sleep(1000);", ScriptLang.JS))
        // Each way to write a number.
        assertEquals(
            listOf(1, 2, 3),
            ScriptCheck.check("await sleep(1_500);\nawait sleep(1e3);\nawait sleep(300.);\nawait sleep(.3);", ScriptLang.JS).map { it.line },
        )
        assertEquals(
            listOf(ScriptCheck.Issue(1, hint, "wait")),
            ScriptCheck.check("-- @modules wait\nrequire('wait')", ScriptLang.LUA, mapOf("wait" to "sleep(300)")),
        )
        // In a comment or a text, a function of another table, or one of the plugin's own.
        assertEquals(emptyList<ScriptCheck.Issue>(), lua("-- sleep(300)\nlocal s = 'sleep(300)'\nphone.sleep(300) phone:sleep(300)"))
        assertEquals(emptyList<ScriptCheck.Issue>(), lua("local function sleep(n) end\nsleep(300)"))
    }

    @Test
    fun linesCountWithCommentsAboveThem() {
        assertEquals(
            listOf(3),
            lua("-- @every 1h\n-- a note\nlocal r = http.gte('x')").map { it.line })
    }

    @Test
    fun aCallThatNeedsUses() {
        assertEquals(
            listOf(
                ScriptCheck.Issue(
                    1,
                    "clipboard.get needs a `-- @uses clipboard` line"
                )
            ), lua("log(clipboard.get())")
        )
        assertTrue(lua("-- @uses clipboard\nlog(clipboard.get())").isEmpty())
        assertEquals(
            "launcher.run needs a `// @uses commands` line",
            ScriptCheck.check("launcher.run('torch')", ScriptLang.JS).single().text
        )
        assertEquals(
            "usage.summary needs a `-- @uses usage` line",
            lua("log(usage.summary(\"month\"))").single().text
        )
    }

    /** A run reads `@uses` in any case, with tabs too: so does the check. */
    @Test
    fun usesInCapitalsOrAfterATab() {
        assertTrue(lua("-- @uses Clipboard\tapps\nlog(clipboard.get(), apps.list())").isEmpty())
        assertEquals(setOf("clipboard", "apps"), ScriptMeta.uses("-- @uses Clipboard\tapps"))
    }

    @Test
    fun statusLinesItCantRead() {
        val issues = lua(
            """
            -- @evrey 1h
            -- @every 5x
            -- @at 25:00
            -- @on unlok
            -- @uses clipbord
        """
        )
        assertEquals(listOf(1, 2, 3, 4, 5), issues.map { it.line })
        assertEquals("Unknown directive @evrey: @every?", issues[0].text)
        assertTrue(issues[1].text.startsWith("@every 5x isn't an interval"))
        assertTrue(issues[2].text.startsWith("@at 25:00 isn't a time"))
        assertTrue(issues[3].text.startsWith("@on unlok isn't an event"))
        assertTrue(issues[4].text.startsWith("@uses clipbord isn't valid"))
    }

    /** Package names after `notification` read well; each word that isn't one is named, with its line. */
    @Test
    fun anOnLineWithPackages() {
        assertTrue(lua("-- @uses notifications\n-- @on notification com.example.chat org.example.mail, unlock\nlog(1)").isEmpty())
        assertTrue(lua("-- @uses notifications\n-- @on unlock, notification com.example.chat_2\nlog(1)").isEmpty())
        assertEquals(
            listOf(
                ScriptCheck.Issue(
                    2,
                    "@on notification com.example/chat isn't a package name: letters, digits, _ and dots, such as com.example.chat"
                )
            ),
            lua("-- @uses notifications\n-- @on notification com.example/chat\nlog(1)")
        )
        assertEquals(
            "@on notification 2com.example isn't a package name: letters, digits, _ and dots, such as com.example.chat",
            lua("-- @on notification 2com.example").single().text
        )
        assertEquals(
            "@on chat isn't an event or a package name: ${ScriptMeta.EVENTS.joinToString(", ")}",
            lua("-- @on notification chat").single().text
        )
        // A package after another event belongs to no notification; after a comma it goes to the last one.
        assertEquals(
            "@on com.example.chat: only notification takes package names, as in @on notification com.example.chat",
            lua("-- @on unlock com.example.chat").single().text
        )
        assertTrue(lua("-- @uses notifications\n-- @on notification, com.example.chat\nlog(1)").isEmpty())
        assertTrue(lua("-- @uses notifications\n-- @on notification com.example.chat, org.example.mail\nlog(1)").isEmpty())
    }

    /** A comment isn't a call, and a table of the script's own by that name is its own. */
    @Test
    fun notEverythingIsAnIssue() {
        assertTrue(lua("-- http.gte is a typo of mine\nlog(1)").isEmpty())
        assertTrue(lua("local store = {}\nstore.thing = 1").isEmpty())
        assertTrue(lua("-- @every 1h\n-- @at 07:00, 18:30\n-- @on unlock\n-- @uses internet\n-- @connects x\nlog(http.get('x').status)").isEmpty())
    }

    /** `@widget <kind> [<size>]`: a kind or a size that doesn't exist is pointed out. */
    @Test
    fun aWidgetLineItCantRead() {
        assertTrue(lua("-- @widget stat\n-- @widget list 4x2").isEmpty())
        assertTrue(lua("-- @widget buttons\n-- @widget toggles 2x2\n-- @widget clock 4x1\n-- @widget agenda").isEmpty())
        // `media` is a kind only Kolahal fills, so for a script it is no kind.
        assertEquals(
            "@widget media isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader",
            lua("-- @widget media").single().text
        )
        assertEquals(
            listOf(
                ScriptCheck.Issue(
                    1,
                    "@widget graph isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader"
                )
            ), lua("-- @widget graph")
        )
        assertEquals(
            listOf(
                ScriptCheck.Issue(
                    1,
                    "@widget stat 3x3 isn't a size: 1x1, 2x1, 2x2, 4x1, 4x2, 4x4"
                )
            ), lua("-- @widget stat 3x3")
        )
        assertEquals(emptyList<ScriptCheck.Issue>(), lua("-- @widget table 4x2"))
        assertEquals(
            "@widget needs a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader",
            ScriptCheck.check("// @widget", ScriptLang.JS).single().text
        )
    }

    /**
     * A `@widget` line whose kind isn't one leaves the script without a widget. A run's
     * `widget.show` then says what the editor says about that line, not that the line is missing.
     */
    @Test
    fun aRunSaysWhatTheEditorSaysAboutTheKind() {
        val code = "-- @title Stats\n-- @widget stats 2x1\nwidget.show{ value = 1 }"
        assertNull(ScriptMeta.widget(code))
        assertEquals(lua(code).single().text, ScriptCheck.widgetKindIssue(code))
        assertEquals(
            "@widget stats isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader",
            ScriptCheck.widgetKindIssue(code)
        )
        assertEquals(
            "@widget needs a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky, tiles, columns, table, code, terminal, choice, counter, share, trip, deck, shader",
            ScriptCheck.widgetKindIssue("// @widget\nwidget.show({ value: 1 });")
        )
        assertNull(ScriptCheck.widgetKindIssue("-- @widget Table"))
        // A kind that is one, even with a size that isn't, gives a widget: nothing to say at run time.
        assertNull(ScriptCheck.widgetKindIssue("-- @widget stat"))
        assertNull(ScriptCheck.widgetKindIssue("-- @widget stat 3x3"))
        // No line: the run says to add one.
        assertNull(ScriptCheck.widgetKindIssue("widget.show{ value = 1 }"))
        // The first line counts, as for the widget itself.
        assertNull(ScriptCheck.widgetKindIssue("-- @widget list\n-- @widget lists"))
    }

    @Test
    fun theWidgetCallsAreInTheApi() {
        assertTrue(lua("-- @widget stat\nif widget then widget.show{ value = 1 } end\nwidget.clear()").isEmpty())
        assertTrue(
            ScriptCheck.check(
                "// @widget text\nif (typeof widget !== \"undefined\") widget.show({ text: \"x\" });",
                ScriptLang.JS
            ).isEmpty()
        )
        assertEquals(
            "widget.shwo isn't in the API: widget.show?",
            lua("widget.shwo{}").single().text
        )
    }

    private fun js(code: String) = ScriptCheck.check(code.trimIndent(), ScriptLang.JS)

    /** Text in a string is no call: a file's name ("kolahal-backup.json", "notes.txt") names no API. */
    @Test
    fun aStringIsNoCall() {
        assertEquals(
            emptyList<ScriptCheck.Issue>(),
            lua(
                """
                local name = "kolahal-backup.json"
                local other = 'notes.txt'
                local long = [[see notes.list and http.gte]]
                local longer = [==[ clipboard.get ]] still inside ]==]
                log("say \"notes.txt\" twice", 'it\'s notes.txt')
                """
            ),
        )
        assertEquals(
            emptyList<ScriptCheck.Issue>(),
            js(
                """
                const name = "kolahal-backup.json";
                const other = 'notes.txt';
                const t = `saved to notes.txt and backup.json`;
                log("say \"notes.txt\"", 'it\'s notes.txt');
                """
            ),
        )
        // What follows a string is code again, on the same line and the next.
        assertEquals(
            listOf(ScriptCheck.Issue(1, "http.gte isn't in the API: http.get?"), ScriptCheck.Issue(2, "notes.lst isn't in the API: notes.list?")),
            lua("local a = 'notes.txt' .. http.gte('x')\nlocal b = [[x]] .. notes.lst()"),
        )
        assertEquals(
            listOf(ScriptCheck.Issue(1, "http.gte isn't in the API: http.get?")),
            js("const a = \"notes.txt\" + await http.gte('x');"),
        )
    }

    /** What goes online without the line: the calls, and the fields that hold a link or a picture. */
    @Test
    fun theInternetNeedsItsLine() {
        fun lua(code: String) = this.lua(code).map { it.text }
        fun js(code: String) = this.js(code).map { it.text }
        val missing = listOf("http.get needs a `-- @uses internet` line")
        assertEquals(missing, lua("local r = http.get('https://a.com')\nlog('x', nil, { url = r.url })"))
        assertEquals(listOf("rss.fetch needs a `// @uses internet` line"), js("const f = await rss.fetch(u);"))
        assertEquals(listOf("url needs a `-- @uses internet` line"), lua("log('x', nil, {\n  url = link })"))
        assertEquals(listOf("image needs a `// @uses internet` line"), js("log('x', '', { copy: a, image: pic });"))
        // The line, or one that brings the internet along, and there is nothing to say.
        for (uses in listOf("internet", "commands", "termux", "apps, Internet")) {
            assertEquals(uses, emptyList<String>(), lua("-- @uses $uses\nlocal r = http.get('https://a.com')"))
        }
        // No request: reading a feed's text, a file's Base64, a field of an answer, a variable of the script's own.
        for (code in listOf(
            "local f = rss.parse(text)", "local b = http.base64(file)", "local url = 'a'", "log(event.url, item.image)",
            "-- http.get\nlog('http.get, { url = x }')", "local ok = f(a, url == b)",
        )) assertEquals(code, emptyList<String>(), lua(code))
        assertEquals(emptyList<String>(), js("const pick = (a, url) => url;\nconst { title, image } = item;"))
    }

    /** A template's `${ … }` is code, with strings and templates of its own; the text around it isn't. */
    @Test
    fun aTemplatesPlacesAreCode() {
        assertEquals(
            listOf("notes.list needs a `// @uses notes` line"),
            js("const t = `in notes.txt: ${'$'}{notes.list().length} notes`;").map { it.text },
        )
        assertEquals(
            listOf(ScriptCheck.Issue(1, "http.gte isn't in the API: http.get?")),
            js("const t = `a ${'$'}{ { k: `b ${'$'}{'notes.txt'} c` }.k } d ${'$'}{http.gte}` + 'notes.txt';"),
        )
        // A template across lines keeps every line where it is.
        assertEquals(
            listOf(ScriptCheck.Issue(3, "http.gte isn't in the API: http.get?")),
            js("const t = `one notes.txt\ntwo backup.json`;\nhttp.gte('x');"),
        )
    }

    /** A comment is no call either: one at the end of a line, and a long or block one over lines. */
    @Test
    fun aCommentIsNoCall() {
        assertEquals(
            emptyList<ScriptCheck.Issue>(),
            lua("local x = 1 -- like notes.txt\n--[[ http.gte\nnotes.lst ]]\n--[==[ backup.json ]==]\nlog(x)"),
        )
        assertEquals(
            emptyList<ScriptCheck.Issue>(),
            js("const x = 1; // like notes.txt\n/* http.gte\nnotes.lst */\nlog(x);"),
        )
        // A quote in a comment opens no string: the code after the comment is still read.
        assertEquals(listOf(3), lua("-- don't\nlocal x = 1\nhttp.gte('x')").map { it.line })
        assertEquals(listOf(2), js("// it's\nhttp.gte('x');").map { it.line })
    }

    /** What is turned into spaces keeps its length and its line breaks, so every issue keeps its line. */
    @Test
    fun codeOnlyKeepsEveryOffset() {
        val code = "local a = \"x.y\" -- c\nlocal b = [[\nz.w]]\n"
        val out = CodeText.codeOnly(code, ScriptLang.LUA)
        assertEquals(code.length, out.length)
        assertEquals(code.indices.filter { code[it] == '\n' }, out.indices.filter { out[it] == '\n' })
        fun spaces(n: Int) = " ".repeat(n)
        assertEquals("local a =${spaces(11)}\nlocal b =${spaces(3)}\n${spaces(5)}\n", out)
        // A string that no quote closes ends with its line, as Lua and JavaScript read it.
        assertEquals("local a =${spaces(5)}\nnotes.lst()", CodeText.codeOnly("local a = 'x.y\nnotes.lst()", ScriptLang.LUA))
        assertEquals("const a =${spaces(5)}\nnotes.lst()", CodeText.codeOnly("const a = \"x.y\nnotes.lst()", ScriptLang.JS))
    }
}
