// LAST_UPDATED: [2026-12-10 Thu 12:54]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScriptCheckTest {
    private fun lua(code: String) = ScriptCheck.check(code.trimIndent(), ScriptLang.LUA)

    /** [lua] without the hint for a missing `@connects` line, for code about something else that mentions `http`. */
    private fun luaNoConnects(code: String) = lua(code).filter { it.text != ScriptCheck.CONNECTS_MISSING }

    /** A real mistake comes before the hint for a missing `@connects`, though the hint is on line 1: saving says the first. */
    @Test
    fun aMistakeComesBeforeTheConnectsHint() {
        assertEquals(
            listOf(
                ScriptCheck.Issue(2, "http.gte isn't in the API: http.get?"),
                ScriptCheck.Issue(1, ScriptCheck.CONNECTS_MISSING),
            ),
            lua(
                """
                -- @every 1h
                local r = http.gte('x')
                """
            ),
        )
    }

    @Test
    fun aNameTheApiDoesntHave() {
        assertEquals(
            listOf(ScriptCheck.Issue(2, "http.gte isn't in the API: http.get?")), luaNoConnects(
                """
            local ok = 1
            local r = http.gte("https://example.com")
        """
            )
        )
    }

    @Test
    fun linesCountWithCommentsAboveThem() {
        assertEquals(
            listOf(3),
            luaNoConnects("-- @every 1h\n-- a note\nlocal r = http.gte('x')").map { it.line })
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
        assertTrue(luaNoConnects("-- http.gte is a typo of mine\nlog(1)").isEmpty())
        assertTrue(lua("local store = {}\nstore.thing = 1").isEmpty())
        assertTrue(lua("-- @every 1h\n-- @at 07:00, 18:30\n-- @on unlock\n-- @connects x\nlog(http.get('x').status)").isEmpty())
    }

    /** `@widget <kind> [<size>]`: a kind or a size that doesn't exist is pointed out. */
    @Test
    fun aWidgetLineItCantRead() {
        assertTrue(lua("-- @widget stat\n-- @widget list 4x2").isEmpty())
        assertTrue(lua("-- @widget buttons\n-- @widget toggles 2x2\n-- @widget clock 4x1\n-- @widget agenda").isEmpty())
        // `media` is a kind only Kolahal fills, so for a script it is no kind.
        assertEquals(
            "@widget media isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky",
            lua("-- @widget media").single().text
        )
        assertEquals(
            listOf(
                ScriptCheck.Issue(
                    1,
                    "@widget graph isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky"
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
        assertEquals(
            "@widget needs a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky",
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
            "@widget stats isn't a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky",
            ScriptCheck.widgetKindIssue(code)
        )
        assertEquals(
            "@widget needs a kind: stat, text, list, progress, chart, countdown, buttons, toggles, clock, agenda, image, versus, sky",
            ScriptCheck.widgetKindIssue("// @widget\nwidget.show({ value: 1 });")
        )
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
}
