// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The `@uses` items ([ScriptMeta.USES]), and the five that let a script read your own lists:
 * `todos`, `notes`, `reminders`, `calendar` and `feeds`.
 * - An item is off until you allow it.
 * - A shared script's install names it first.
 * - Every item has its words for the access and install dialogs, and its calls for the editor.
 * - The `@uses` tables of skill.md and the guide name every item, and nothing else.
 */
class ScriptUsesTest {
    private val lists = listOf("todos", "notes", "reminders", "calendar", "feeds")

    /** A script that declares every list, and calls each one. */
    private val code = """
        -- @uses todos, notes, reminders
        -- @uses calendar feeds
        local open = todos.list()
        todos.setDone(open[1].id, true)
        log(#notes.list(), #reminders.list(), #calendar.events(7), #feeds.unread())
    """.trimIndent()

    @Test
    fun theListsComeAfterTheOlderItems() {
        assertEquals(
            listOf(
                "internet",
                "notifications",
                "clipboard",
                "apps",
                "commands",
                "dnd",
                "work"
            ) + lists + "usage" + "tty" + "effects" + "termux" + "backup" + "schedule" + "files" + "wallpaper" + "add", ScriptMeta.USES
        )
    }

    @Test
    fun aUsesLineNamesThem() {
        assertEquals(lists.toSet(), ScriptMeta.uses(code))
        assertEquals(setOf("todos"), ScriptMeta.uses("// @uses Todos, todo, note\n"))
        assertTrue(ScriptMeta.uses("log(todos.list())").isEmpty())
    }

    /** Declared is not allowed: each item is off until you switch it on, and one that is not declared can't be on. */
    @Test
    fun eachItemIsOffUntilAllowed() {
        for (item in ScriptMeta.USES) {
            assertFalse(
                "$item, not decided",
                ScriptAccess.grants("-- @uses $item\n", emptyMap()).allows(item)
            )
            assertFalse(
                "$item, switched off",
                ScriptAccess.grants("-- @uses $item\n", mapOf(item to false)).allows(item)
            )
            assertTrue(
                "$item, allowed",
                ScriptAccess.grants("-- @uses $item\n", mapOf(item to true)).allows(item)
            )
            // A stored "on" for an item the code no longer declares gives nothing.
            assertFalse(
                "$item, not declared",
                ScriptAccess.grants("log(1)", mapOf(item to true)).allows(item)
            )
        }
        val undecided = ScriptAccess.grants(code, emptyMap())
        assertEquals(lists, undecided.undecided)
        assertTrue(lists.none(undecided::allows))
        // One switch allows one item, and no other.
        val one = ScriptAccess.grants(code, mapOf("notes" to true))
        assertEquals(listOf("notes"), lists.filter(one::allows))
    }

    /**
     * A shared script is installed at once only when it asks for nothing ([ScriptAccess.asksFor], [InstallConsent]).
     * A script that reads a list asks for it, so the list is named first.
     */
    @Test
    fun aSharedScriptThatReadsAListAsksForItFirst() {
        for (item in lists) assertEquals(
            listOf(item),
            ScriptAccess.asksFor("-- @uses $item\nlog(1)")
        )
        assertEquals(lists, ScriptAccess.asksFor(code))
        assertEquals(
            listOf("internet", "calendar"),
            ScriptAccess.asksFor("// @uses calendar, internet\nawait http.get(u)")
        )
        // The call without its line asks for nothing, and gives nothing: the run stops with an error.
        assertTrue(ScriptAccess.asksFor("log(#todos.list())").isEmpty())
    }

    /** Reading a list is no use of the internet, the header or a widget. */
    @Test
    fun aListIsNoOtherItem() {
        assertEquals(lists, ScriptAccess.items(code))
        assertEquals(lists, ScriptAccess.switchable(code))
        assertFalse(ScriptMeta.setsStatus(code))
        assertFalse(ScriptMeta.postsNotifications(code))
    }

    /** The access switches and the install dialog show an item by its label and help. An event's words would be wrong. */
    @Test
    fun everyItemHasItsOwnWords() {
        for (item in ScriptMeta.USES) {
            assertFalse("$item has no label", ScriptAccess.label(item).startsWith("Runs on"))
            assertFalse("$item has no help", ScriptAccess.help(item).startsWith("Runs when"))
            assertTrue(
                "$item: the help says what off means",
                "; when off, " in ScriptAccess.help(item)
            )
        }
        assertEquals(
            listOf("Your to-dos", "Your notes", "Your reminders", "Your calendar", "Your feeds"),
            lists.map(ScriptAccess::label),
        )
        // `@uses todos` covers reading and ticking, so its help says both.
        assertTrue(
            ScriptAccess.help("todos"),
            "marks to-dos done or open" in ScriptAccess.help("todos")
        )
        // A tap starts a run that sends commands, as the typed name does, so what you allow names both.
        val commands = ScriptAccess.help("commands")
        for (way in listOf("from the prompt", "with a tap", "widget", "page", "buttons")) assertTrue(commands, way in commands)
        // No item has the name of an event, or of a switch that no `@uses` line has.
        val others = ScriptMeta.EVENTS + listOf(
            ScriptAccess.HEADER,
            ScriptAccess.WIDGET,
            "notify"
        )
        assertEquals(emptyList<String>(), ScriptMeta.USES.filter { it in others })
        assertEquals(ScriptMeta.USES.size, ScriptMeta.USES.toSet().size)
    }

    /** The editor knows the calls of every item, so it can say which `@uses` line is missing. */
    @Test
    fun theEditorKnowsEachItemsCalls() {
        assertEquals(ScriptMeta.USES.toSet(), ScriptCheck.NEEDS.keys)
        assertTrue(ScriptCheck.check(code, ScriptLang.LUA).none { "@uses" in it.text })
        val calls = mapOf(
            "todos.list()" to "todos",
            "todos.setDone(3, true)" to "todos",
            "notes.list(5)" to "notes",
            "reminders.list()" to "reminders",
            "calendar.events()" to "calendar",
            "feeds.unread(20)" to "feeds",
            "todos.add('x')" to "add",
            "notes.add('x')" to "add",
            "reminders.add('x', 1)" to "add",
            "http.get('x')" to "internet",
            "http.request({})" to "internet",
            "http.cached('x', 60)" to "internet",
            "rss.fetch('x')" to "internet",
            "rss.fresh('x')" to "internet",
            "web.open('x')" to "internet",
            "fmt.link('x', 'y')" to "internet",
        )
        for ((call, item) in calls) {
            val name = call.substringBefore('(')
            assertEquals(
                listOf("$name needs a `-- @uses $item` line"),
                ScriptCheck.check("local x = $call", ScriptLang.LUA).map { it.text })
            assertEquals(
                listOf("$name needs a `// @uses $item` line"),
                ScriptCheck.check("const x = $call;", ScriptLang.JS).map { it.text })
            assertTrue(
                call,
                ScriptCheck.check("-- @uses $item\nlocal x = $call", ScriptLang.LUA)
                    .none { "@uses" in it.text })
        }
    }

    /** A table of the script's own with one of these names is not the API's: only the calls themselves count. */
    @Test
    fun aScriptsOwnTableIsNotACall() {
        val own =
            "local notes = { count = 2 }\nlog(notes.count)\nlocal feeds = {}\nfeeds.total = 1\nlog(self.todos.list, my_calendar.events)"
        assertTrue(ScriptCheck.check(own, ScriptLang.LUA).none { "@uses" in it.text })
    }

    /**
     * skill.md's `@uses` table (assets/skill/scripts.md) and the guide's (site, scripting/overview.md) name exactly
     * the items of [ScriptMeta.USES]: a name that is none of them is dropped from a script's header without a word.
     */
    @Test
    fun theUsesTablesNameEveryItem() {
        val project = sourceFile("src").absoluteFile.parentFile.parentFile
        val tables = mapOf(
            "skill.md" to sourceFile("src/main/assets/skill/scripts.md"),
            "the guide" to File(project, "site/src/content/docs/scripting/overview.md"),
        )
        for ((where, file) in tables) {
            val lines = file.readLines()
            val header = lines.indexOfFirst { it.startsWith("| `@uses` |") }
            assertTrue("$where has no @uses table", header >= 0)
            // The rows after the header and its | --- | line, up to the first line that is no row.
            val names = lines.drop(header + 2).takeWhile { it.startsWith("|") }
                .map { it.substringAfter("| `").substringBefore('`') }
            assertEquals(where, ScriptMeta.USES.sorted(), names.sorted())
        }
    }
}
