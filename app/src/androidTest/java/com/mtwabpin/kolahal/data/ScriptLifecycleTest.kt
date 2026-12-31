// REVIEWED: no
package com.mtwabpin.kolahal.data

import androidx.core.content.edit
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.terminal.ScriptChanges
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What a script keeps through a rename, what turning it on allows, and what new code over it
 * resets: the script's sheet and `script mv|on|every`, imports and updates all go through these.
 */
@RunWith(AndroidJUnit4::class)
class ScriptLifecycleTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = ScriptRepository.get(context)
    private val secrets = SecretStore(context)
    private val status = KvStore(context, Stores.STATUS)

    @get:Rule
    val configReset = ConfigReset()

    private val names = listOf("lc-a", "lc-b", "lc-c", "lc-d")

    @After
    fun tearDown() {
        for (name in names) {
            repo.byName(name)?.let { repo.delete(it.id) }
            secrets.clear(name)
            status.set(name, null)
        }
        for (rule in rules.all()) if (rule.id !in rulesBefore) rules.delete(rule.id)
        for (alias in listOf("lcx", "lcy")) prefs.setAlias(alias, null)
    }

    private val rules = RuleStore.get(context)
    private val rulesBefore = rules.all().map { it.id }
    private val prefs = AppPrefs.get(context)

    private fun rule(run: String) = rules.add(com.mtwabpin.kolahal.rules.Rule(on = RuleEvent(RuleKind.VPN_ON), run = run))!!.id

    private val key = ScriptMeta.Secret("KEY", listOf("api.example.com"), "")

    @Test
    fun renameKeepsTheScriptAndMovesWhatIsKeptByName() {
        val s =
            repo.create("lc-a", ScriptLang.LUA, "-- @secret KEY api.example.com a key\nreturn 1")
        secrets.set("lc-a", "KEY", "value-1234", key.hosts)
        status.set("lc-a", "its status line")
        // Left behind under the new name by an earlier script: replaced, not merged.
        status.set("lc-b", "stale line")
        context.getSharedPreferences("script_catalog", android.content.Context.MODE_PRIVATE)
            .edit { putString("installed:lc-a", "{}") }

        repo.rename(s.id, "lc-b")

        assertNull(repo.byName("lc-a"))
        assertEquals(s.id, repo.byName("lc-b")?.id)
        assertEquals("value-1234", secrets.get("lc-b", "KEY")?.value)
        assertNull(secrets.get("lc-a", "KEY"))
        assertEquals("its status line", status.get("lc-b"))
        assertNull(status.get("lc-a"))
        // Renamed, a shared script is yours: no updates for it under the old name.
        assertNull(
            context.getSharedPreferences(
                "script_catalog",
                android.content.Context.MODE_PRIVATE
            ).getString("installed:lc-a", null)
        )
    }

    /** The screensaver that is a plugin follows its name. Another one's stays. */
    @Test
    fun theScreensaverFollowsARename() {
        val s = repo.create("lc-a", ScriptLang.LUA, "-- @uses tty\ntty.screen{ start = function(g) end }")
        val config = Config.get(context)
        config.set(Keys.SCREEN_SAVER, "lc-a")
        repo.rename(s.id, "lc-b")
        assertEquals("lc-b", config[Keys.SCREEN_SAVER])
        config.set(Keys.SCREEN_SAVER, "decode")
        repo.rename(s.id, "lc-c")
        assertEquals("decode", config[Keys.SCREEN_SAVER])
    }

    /** What runs a plugin by its name runs it after a rename too: rules, aliases, gestures and header taps. */
    @Test
    fun yourCommandsFollowARename() {
        val s = repo.create("lc-a", ScriptLang.LUA, "-- @command\nreturn 1")
        val config = Config.get(context)
        val tap = Keys.HEADER_TAPS.getValue("battery")
        prefs.setAlias("lcx", "lc-a today", eager = true)
        val direct = rule("lc-a && echo lc-a")
        val aliased = rule("lcx")
        config.set(Keys.GESTURE_SWIPE_UP, "gui lc-a")
        config.set(tap, "plugin run lc-a")

        repo.rename(s.id, "lc-b")

        assertEquals("lc-b && echo lc-a", rules.byId(direct)?.run)
        assertEquals("lcx", rules.byId(aliased)?.run)
        assertEquals("lc-b today", prefs.alias("lcx"))
        assertTrue(prefs.isEager("lcx"))
        assertEquals("gui lc-b", config[Keys.GESTURE_SWIPE_UP])
        assertEquals("plugin run lc-b", config[tap])
        // As they are stored, not only as they are kept in memory.
        rules.reload()
        assertEquals("lc-b && echo lc-a", rules.byId(direct)?.run)
        assertEquals("lc-b today", Stores.ALIASES.open(context).getString("lcx", null))
        assertTrue("both are still on", listOf(direct, aliased).all { rules.byId(it)!!.enabled })
    }

    /** A rule of a deleted plugin is turned off, and says so: it would open an app of a similar name from then on. Undo turns it on again. */
    @Test
    fun theRulesOfADeletedPluginAreOff() {
        val s = repo.create("lc-a", ScriptLang.LUA, "-- @command\nreturn 1")
        prefs.setAlias("lcx", "lcy")
        prefs.setAlias("lcy", "lc-a today")
        val direct = rule("lc-a")
        val aliased = rule("echo hi && lcx")
        val other = rule("echo lc-a")
        val off = rule("lc-a now").also { rules.setEnabled(it, false) }
        val changes = ScriptChanges(context)

        val (said, deleted) = changes.delete(s)
        assertEquals("Deleted lc-a\n2 rules that ran it are off", said)
        fun on() = listOf(direct, aliased, other, off).map { rules.byId(it)!!.enabled }
        assertEquals(listOf(false, false, true, false), on())

        assertFalse("undone", changes.undelete(deleted!!).second)
        assertEquals("one that was off before stays off", listOf(true, true, true, false), on())
        rules.reload()
        assertEquals(listOf(true, true, true, false), on())
    }

    /**
     * An update that drops a `@uses` line takes the permission with it: a later update that declares
     * it again asks, instead of finding it still allowed. What you switched off stays off.
     */
    @Test
    fun aPermissionTheCodeDroppedIsAskedForAgain() {
        val s = repo.create("lc-d", ScriptLang.LUA, "-- @uses clipboard\n-- @uses apps\nreturn 1")
        assertEquals(
            mapOf("clipboard" to true, "apps" to true),
            repo.byId(s.id)!!.access.filterKeys { it in setOf("clipboard", "apps") })
        repo.setAccess(s.id, "apps", false)
        repo.saveCode(s.id, "return 1")
        assertEquals(mapOf("apps" to false), repo.byId(s.id)!!.access)
        repo.saveCode(s.id, "-- @uses clipboard\n-- @uses apps\nreturn 2")
        // Undecided, so not allowed until you say so (a line asks).
        val back = repo.byId(s.id)!!
        assertEquals(mapOf("apps" to false), back.access)
        assertFalse(back.grants.allows("clipboard"))
        assertFalse(back.grants.allows("apps"))
    }

    @Test
    fun aNewScriptStartsWithNothingAnEarlierOneLeft() {
        status.set("lc-c", "left by a deleted script")
        secrets.set("lc-c", "KEY", "old-value-1234", key.hosts)
        repo.create("lc-c", ScriptLang.LUA, "return 1")
        assertNull(status.get("lc-c"))
        assertNull(secrets.get("lc-c", "KEY"))
    }

    @Test
    fun aValueIsUsedOnlyForTheSitesItWasSetFor() {
        secrets.set("lc-d", "KEY", "value-1234", listOf("api.example.com"))
        assertTrue(secrets.isSet("lc-d", key))
        val wider = ScriptMeta.Secret("KEY", listOf("api.example.com", "other.example"), "")
        assertFalse(secrets.isSet("lc-d", wider))
        assertTrue(secrets.hostsChanged("lc-d", wider))
        assertEquals(mapOf("KEY" to "value-1234"), secrets.usable("lc-d", listOf(key)))
        assertEquals(emptyMap<String, String>(), secrets.usable("lc-d", listOf(wider)))
        // Setting it again, having seen the new sites, makes it usable there.
        secrets.set("lc-d", "KEY", "value-1234", wider.hosts)
        assertTrue(secrets.isSet("lc-d", wider))
    }

    @Test
    fun onlyAnExplicitGoAheadAllowsWhatItAsksFor() {
        val s = repo.create("lc-a", ScriptLang.LUA, "-- @uses clipboard\nreturn 1", enabled = false)
        repo.setEnabled(s.id, true)
        var now = repo.byId(s.id)!!
        assertTrue(now.enabled)
        assertFalse(now.grants.allows("clipboard"))
        assertEquals(listOf("clipboard"), now.grants.undecided)

        repo.setEnabled(s.id, true, grant = true)
        now = repo.byId(s.id)!!
        assertTrue(now.grants.allows("clipboard"))
    }

    @Test
    fun anEditAllowsOnlyWhatItAdds() {
        val s = repo.create("lc-a", ScriptLang.LUA, "-- @uses clipboard\nreturn 1", enabled = false)
        repo.setEnabled(s.id, true)
        repo.saveCode(s.id, "-- @uses clipboard, apps\nreturn 1", byUser = true)
        val now = repo.byId(s.id)!!
        assertTrue(now.grants.allows("apps"))
        assertFalse(now.grants.allows("clipboard"))
    }

    @Test
    fun anUpdateLeavesNewEventsOff() {
        val s = repo.create("lc-a", ScriptLang.LUA, "return 1")
        repo.saveCode(s.id, "-- @on unlock\nreturn 1")
        assertFalse(repo.byId(s.id)!!.grants.allows("unlock"))
        // Your own edit adding an event keeps it on.
        val mine = repo.create("lc-b", ScriptLang.LUA, "return 1")
        repo.saveCode(mine.id, "-- @on unlock\nreturn 1", byUser = true)
        assertTrue(repo.byId(mine.id)!!.grants.allows("unlock"))
    }

    @Test
    fun codeFromElsewhereSwitchesItOffAndAsksAgain() {
        val s = repo.create(
            "lc-a",
            ScriptLang.LUA,
            "-- @uses internet, clipboard\nreturn http.get(\"https://example.com\")"
        )
        repo.setAccess(s.id, "internet", false)
        status.set("lc-a", "a line")
        assertTrue(repo.byId(s.id)!!.grants.allows("clipboard"))

        repo.replaceCode(s.id, "-- @uses internet, clipboard\nreturn http.get(\"https://example.org\")")
        val now = repo.byId(s.id)!!
        assertFalse(now.enabled)
        assertEquals(listOf("clipboard"), now.grants.undecided)
        // What you switched off stays off.
        assertFalse(now.grants.allows("internet"))
        assertNull(status.get("lc-a"))
    }

    private val offline = "-- makes no http requests\nlog(\"ok\")"

    /** Code from before the `@uses` line for the internet, and the same with it. */
    private val online = "http.get(\"https://example.com\")"
    private val declared = "-- @uses internet\n$online"

    private fun mayGoOnline(name: String) = repo.byName(name)!!.grants.allows("internet")

    /** An update that adds the line asks, once. Until you allow it, the plugin has no internet. */
    @Test
    fun anUpdateThatAddsTheLineAsks() {
        val s = repo.create("lc-a", ScriptLang.LUA, offline)
        repo.saveCode(s.id, declared)
        assertFalse(mayGoOnline("lc-a"))
        assertEquals(listOf("internet"), repo.byId(s.id)!!.grants.undecided)
        // Allowed, it stays so through the updates that follow, and goes with the line.
        repo.setAccess(s.id, "internet", true)
        repo.saveCode(s.id, "$declared -- 2")
        assertTrue(mayGoOnline("lc-a"))
        repo.saveCode(s.id, online)
        assertFalse(mayGoOnline("lc-a"))
        assertNull(repo.byId(s.id)!!.access["internet"])
        // What you switched off stays off.
        repo.setAccess(s.id, "internet", false)
        repo.saveCode(s.id, declared)
        assertFalse(mayGoOnline("lc-a"))
        assertEquals(emptyList<String>(), repo.byId(s.id)!!.grants.undecided)
        // Your own edit allows it as you save.
        val mine = repo.create("lc-c", ScriptLang.LUA, offline)
        repo.saveCode(mine.id, declared, byUser = true)
        assertTrue(mayGoOnline("lc-c"))
    }

    /** A plugin that keeps the internet without the line keeps it through a rename, off and on, and an undo. Changed code needs the line. */
    @Test
    fun theKeptInternetStaysUntilTheCodeChanges() {
        val s = repo.create("lc-a", ScriptLang.LUA, online, keepsInternet = true)
        assertEquals(listOf("internet"), s.grants.undecided)
        repo.setEnabled(s.id, true, grant = true)
        assertTrue(mayGoOnline("lc-a"))
        repo.rename(s.id, "lc-b")
        assertTrue(mayGoOnline("lc-b"))
        repo.setEnabled(s.id, false)
        repo.setEnabled(s.id, true)
        assertTrue(mayGoOnline("lc-b"))
        // An update without the line takes it, and undo brings it back.
        val before = repo.byId(s.id)!!
        repo.saveCode(s.id, "$online -- 2")
        assertFalse(mayGoOnline("lc-b"))
        repo.putBack(before)
        assertTrue(mayGoOnline("lc-b"))
        assertTrue(repo.byId(s.id)!!.keepsInternet)
        // An update that only adds the line changes nothing for you.
        repo.saveCode(s.id, declared)
        assertTrue(mayGoOnline("lc-b"))
        assertFalse(repo.byId(s.id)!!.keepsInternet)
        // Another plugin made under a name it had starts from its own header.
        repo.create("lc-a", ScriptLang.LUA, online)
        assertFalse(mayGoOnline("lc-a"))
    }

    /**
     * A backup of 1.15.0 or older, which holds the switches that are off and says nothing of the `@uses` line: a plugin that used the internet
     * without it keeps it, one switched off stays off, and the rest have none. Here for a phone without them, and for one that has them.
     */
    @Test
    fun aBackupFromBeforeKeepsTheSwitches() {
        fun entry(name: String, code: String, access: Map<String, Boolean>) =
            mapOf("name" to name, "lang" to "lua", "code" to code, "every" to 0, "at" to emptyList<String>(), "notify" to true, "enabled" to true, "access" to access)

        val file = java.io.File(context.cacheDir, "kolahal-backup-lc.json")
        val backup = (Json.parse(Backup(context).text()) as Map<*, *>).filterKeys { it in setOf("kolahal", "version", "format", "app", "exported") } + mapOf(
            "scripts" to listOf(
                entry("lc-a", offline, emptyMap()),
                entry("lc-b", offline, mapOf("internet" to false)),
                entry("lc-c", online, emptyMap()),
                entry("lc-d", online, mapOf("internet" to false)),
            ),
        )
        try {
            file.writeText(Json.stringify(backup))
            repeat(2) { again ->
                val result = Backup(context).import(android.net.Uri.fromFile(file))
                for (name in names) assertEquals("$name $again $result", if (name in setOf("lc-a", "lc-b")) offline else online, repo.byName(name)?.code)
                // New ones wait for a review, as before; you turn them on here.
                for (name in names) repo.setEnabled(repo.byName(name)!!.id, true, grant = true)
                assertEquals(listOf(false, false, true, false), names.map { mayGoOnline(it) })
                assertEquals(listOf(false, false, true, true), names.map { repo.byName(it)!!.keepsInternet })
                assertEquals(false, repo.byName("lc-b")!!.access["internet"])
            }
        } finally {
            file.delete()
        }
    }
}
