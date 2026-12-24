// LAST_UPDATED: [2026-12-25 Fri 00:38]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.res.Configuration
import android.media.AudioManager
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.sourceFile
import com.mtwabpin.kolahal.ui.scripts.PILL_ICONS
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The events of [EventTable]: each has all that an event needs, and those about your data run nothing without it allowed.
 * The older ones ([ScriptMeta.EVENTS]) are held to the same: each is told to the plugins, and has its icon, its fields and
 * its place in the guides.
 */
class EventTableTest {
    @Test
    fun theEvents() {
        assertEquals(
            listOf("battery", "screen-off", "do-not-disturb", "ringer", "power-saver", "airplane", "theme", "alarm", "todo", "reminder"),
            EventTable.NAMES,
        )
        assertEquals(EventTable.NAMES, ScriptMeta.EVENTS.takeLast(EventTable.NAMES.size))
        assertEquals("one name each", ScriptMeta.EVENTS.size, ScriptMeta.EVENTS.toSet().size)
        // A plugin's switches go by one name each, so an event can't have the name of an access.
        assertEquals(emptyList<String>(), ScriptMeta.EVENTS.filter { it in ScriptMeta.USES })
    }

    @Test
    fun eachHasItsWordsAndItsIcon() {
        for (row in EventTable.ROWS) {
            assertTrue(row.name, row.name in PILL_ICONS)
            assertTrue(row.name, ScriptAccess.help(row.name).startsWith("Runs when ${row.happens}"))
            assertEquals(row.name, "Runs on ${row.name}", ScriptAccess.label(row.name))
        }
        assertEquals("Runs when a todo is done, with Your to-dos allowed (@on todo)", ScriptAccess.help("todo"))
        assertEquals("Runs when the screen goes off (@on screen-off)", ScriptAccess.help("screen-off"))
    }

    /** What happens in Kolahal has nothing to register; all else has, and its state is a field of what a run gets. */
    @Test
    fun whatIsRegistered() {
        assertEquals(listOf("todo", "reminder"), EventTable.ROWS.filter { it.follow == null }.map { it.name })
        for (row in EventTable.ROWS) row.follow?.state?.let { assertTrue(row.name, it in row.sample()) }
        assertNull(EventTable.row("screen-off")!!.follow!!.state)
        assertNull(EventTable.row("unlock"))
    }

    @Test
    fun aSampleRunGetsWhatARealOneDoes() {
        assertEquals(mapOf("name" to "battery", "low" to true, "level" to 15), ScriptMeta.sampleEvent("battery"))
        assertEquals(mapOf("name" to "screen-off"), ScriptMeta.sampleEvent("screen-off"))
        assertEquals(mapOf("name" to "ringer", "mode" to "vibrate"), ScriptMeta.sampleEvent("ringer"))
        val todo = ScriptMeta.sampleEvent("todo")
        assertEquals(listOf("name", "id", "text", "done", "pinned", "tags", "due", "allDay"), todo.keys.toList())
        assertEquals(true, todo["done"])
        assertEquals(listOf("name", "id", "text", "at"), ScriptMeta.sampleEvent("reminder").keys.toList())
        assertTrue(ScriptMeta.sampleEvent("alarm")["at"] as Long > System.currentTimeMillis() / 1000)
    }

    @Test
    fun androidsStatesInWords() {
        assertEquals("normal", EventTable.ringerWord(AudioManager.RINGER_MODE_NORMAL))
        assertEquals("vibrate", EventTable.ringerWord(AudioManager.RINGER_MODE_VIBRATE))
        assertEquals("silent", EventTable.ringerWord(AudioManager.RINGER_MODE_SILENT))
        assertNull(EventTable.ringerWord(9))
        assertEquals(true, EventTable.dark(Configuration.UI_MODE_NIGHT_YES or Configuration.UI_MODE_TYPE_NORMAL))
        assertEquals(false, EventTable.dark(Configuration.UI_MODE_NIGHT_NO))
        assertNull(EventTable.dark(Configuration.UI_MODE_NIGHT_UNDEFINED))
    }

    private fun events(code: String, vararg allowed: Pair<String, Boolean>) =
        TriggerDispatcher.Subscription.of(1, code, ScriptAccess.grants(code, mapOf(*allowed))).events

    /** `todo` and `reminder` need what reading todos and reminders needs, as `notification` does. */
    @Test
    fun yourDataNeedsItsAccess() {
        assertEquals(mapOf("notification" to "notifications", "todo" to "todos", "reminder" to "reminders"), ScriptMeta.EVENT_USES)
        for ((event, use) in ScriptMeta.EVENT_USES) {
            val code = "-- @on $event, unlock\n-- @uses $use"
            assertEquals("allowed", listOf("unlock", event).toSet(), events(code, use to true).toSet())
            assertEquals("not asked yet", listOf("unlock"), events(code))
            assertEquals("access off", listOf("unlock"), events(code, use to false))
            assertEquals("event off", listOf("unlock"), events(code, use to true, event to false))
            assertEquals("not declared", listOf("unlock"), events("-- @on $event, unlock", use to true))
            // Before it is installed, the sheet asks for it.
            assertTrue(use, use in ScriptAccess.asksFor(code))
        }
        assertEquals(listOf("battery"), events("-- @on battery"))
    }

    @Test
    fun theEditorAsksForTheAccess() {
        fun said(code: String, lang: ScriptLang = ScriptLang.LUA) = ScriptCheck.check(code, lang).map { "${it.line}: ${it.text}" }
        assertEquals(listOf("1: @on todo needs a `-- @uses todos` line"), said("-- @on todo"))
        assertEquals(listOf("1: @on reminder needs a `// @uses reminders` line"), said("// @on battery, reminder", ScriptLang.JS))
        assertEquals(emptyList<String>(), said("-- @on todo, reminder\n-- @uses todos, reminders"))
        assertFalse(said("-- @on dnd").isEmpty())
    }

    /** An event without a row in the table is one that some receiver tells [TriggerDispatcher.fire], by its name. */
    @Test
    fun eachOlderEventIsFired() {
        val told = Regex("""\bfire\(\s*"([\w-]+)"""")
        val fired = sourceFile("src/main/java/com/mtwabpin/kolahal").walk().filter { it.extension == "kt" }
            .flatMap { file -> told.findAll(file.readText()).map { it.groupValues[1] } }.toSet()
        assertEquals(ScriptMeta.EVENTS.toSet() - EventTable.NAMES.toSet(), fired)
    }

    /** A switch without an icon is a pill with its word alone among pills with icons, and nothing else says that it was forgotten. */
    @Test
    fun eachSwitchHasItsIcon() {
        val switches = ScriptMeta.EVENTS + ScriptMeta.USES + ScriptAccess.HEADER
        assertEquals(emptyList<String>(), switches.filter { it !in PILL_ICONS })
    }

    /** What `event` holds is in the reference, under the event's name. A new event without a sample is named here, or has one. */
    @Test
    fun theReferenceHasTheFieldsOfEachEvent() {
        val fields = ApiDocs.find("event", ScriptLang.LUA)!!.fields.flatMap { f -> f.name.split(", ").map { it to f.doc } }.toMap()
        val missing = ScriptMeta.EVENTS.flatMap { event ->
            (ScriptMeta.sampleEvent(event).keys - "name")
                .filter { !Regex("(?<![\\w-])$event(?![\\w-])").containsMatchIn(fields[it].orEmpty()) }.map { "$event: $it" }
        }
        assertEquals(emptyList<String>(), missing)
        assertEquals(listOf("unlock", "offline", "screen-off"), ScriptMeta.EVENTS.filter { ScriptMeta.sampleEvent(it).size == 1 })
    }

    /** The guide's table, the reference's and skill.md's name every event: each is a list by hand. */
    @Test
    fun theGuidesNameEachEvent() {
        val docs = File(sourceFile("src").absoluteFile.parentFile.parentFile, "site/src/content/docs/scripting")
        val guide = File(docs, "overview.md").readText().substringAfter("| Event | When it runs the plugin |").substringBefore("\n\n")
        val reference = File(docs, "api.mdx").readText().substringAfter("\n### event\n").substringBefore("\nOther runs:")
        val skill = sourceFile("src/main/assets/skill/scripts.md").readText().substringAfter("| `event.name` |").substringBefore("\n\n")
        for ((where, text) in mapOf("overview.md" to guide, "api.mdx" to reference, "skill/scripts.md" to skill)) {
            assertEquals(where, emptyList<String>(), ScriptMeta.EVENTS.filter { "`$it`" !in text })
        }
    }
}
