// LAST_UPDATED: [2026-12-22 Tue 18:30]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.ContentValues
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.data.Db
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.number
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.ScriptChanges
import com.mtwabpin.kolahal.waitUntil
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The runs a script sets for itself ([PlannedRuns]), with real scripts: set, listed, replaced and
 * cancelled from Lua and JavaScript, dropped with the permission or the script, and started by the
 * alarm's receiver in the `:script` process.
 */
@RunWith(AndroidJUnit4::class)
class PlannedRunsDeviceTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)

    @get:Rule
    val logLines = LogLinesSince()

    @Before
    @After
    fun removeScripts() {
        scripts.all().filter { it.name.startsWith(NAME) }.forEach { scripts.delete(it.id) }
    }

    private fun script(code: String, lang: ScriptLang = ScriptLang.LUA): Script =
        scripts.create(NAME + lang.ext, lang, (if (lang == ScriptLang.LUA) "-- " else "// ") + "@uses schedule\n" + code)

    private fun now(s: Script) = scripts.byId(s.id)!!

    /** Runs [code] as the saved script [s], in this process, and gives what it returns. */
    private fun run(s: Script, code: String): String? {
        val host = HostApi(context, s.name, s.id, notifyEnabled = false, grants = now(s).grants)
        val engine: ScriptEngine = if (s.lang == ScriptLang.LUA) LuaEngine() else JsEngine()
        return runBlocking { engine.run(code, s.name, host, 10_000, true) }
    }

    private fun error(s: Script, code: String) = runCatching { run(s, code) }.exceptionOrNull()?.message.orEmpty()

    /** Whether the script's alarm waits. dumpsys lists alarms gone too, in its histories further down. */
    private fun alarm(s: Script) = shell("dumpsys alarm").substringBefore("Allow while idle history")
        .substringBefore("Removal history").lines().any { "${ScriptAlarms.ACTION_PLANNED}/${s.id}" in it }

    private fun fire(s: Script) = context.sendBroadcast(
        Intent(context, ScriptAlarmReceiver::class.java)
            .setAction("${ScriptAlarms.ACTION_PLANNED}/${s.id}")
            .putExtra(ScriptAlarms.EXTRA_ID, s.id)
    )

    /** What the script logged, the oldest first. */
    private fun lines(s: Script) = logs.recent(400, afterId = logLines.start).filter { it.source == s.name }
        .sortedBy { it.id }.map { StyledText.plain(it.text) }

    /** A run as the table has it, also one whose time has passed, which `schedule.at` refuses. */
    private fun store(s: Script, id: String, at: Long, args: String? = null) {
        Db.get(context).writableDatabase.insertOrThrow(PlannedRuns.TABLE, null, ContentValues().apply {
            put("script", s.id)
            put("id", id)
            put("at", at)
            put("args", args)
        })
    }

    private fun rows(s: Script) =
        Db.get(context).readableDatabase.number("SELECT COUNT(*) FROM ${PlannedRuns.TABLE} WHERE script = ?", s.id.toString())

    @Test
    fun bothLanguagesSetListReplaceAndCancel() {
        for (lang in ScriptLang.entries) {
            val s = script("", lang)
            val lua = lang == ScriptLang.LUA
            val base = System.currentTimeMillis() / 1000 + 3600
            fun opts(id: String, args: String) = if (lua) "{ id = \"$id\", args = \"$args\" }" else "{ id: \"$id\", args: \"$args\" }"

            run(s, "schedule.at(${base + 600}, ${opts("late", "two words")})")
            run(s, "schedule.at($base)")
            assertEquals(
                listOf(PlannedRun("run", base * 1000), PlannedRun("late", (base + 600) * 1000, "two words")),
                PlannedRuns.of(context, s.id),
            )
            assertEquals(PlannedRun("run", base * 1000), PlannedRuns.next(context)[s.id])
            assertTrue("$lang: no alarm", alarm(s))

            // The plugin reads the same, the earliest first.
            val first = if (lua) "schedule.list()[1]" else "schedule.list()[0]"
            val second = if (lua) "schedule.list()[2]" else "schedule.list()[1]"
            assertEquals("true", run(s, "$first.at == $base"))
            assertEquals("two words", run(s, "$second.args"))

            // The same id takes the waiting one's place.
            run(s, "schedule.at(${base + 1200}, ${opts("late", "new")})")
            assertEquals(listOf("run" to null, "late" to "new"), PlannedRuns.of(context, s.id).map { it.id to it.args })

            assertTrue(error(s, "schedule.at(${base + 60}, ${opts("near", "x")})").contains("less than 5 minutes from another run"))
            assertTrue(error(s, "schedule.at(600)").contains("has passed"))

            assertEquals("true", run(s, "schedule.cancel(\"run\")"))
            assertEquals("false", run(s, "schedule.cancel(\"run\")"))
            // A missing id is no "all of them".
            for (none in if (lua) listOf("nil") else listOf("null", "undefined")) {
                assertTrue("$lang: cancel($none)", error(s, "schedule.cancel($none)").contains("id must be text"))
            }
            assertEquals(listOf("late"), PlannedRuns.of(context, s.id).map { it.id })
            assertTrue("$lang: the alarm is for the one left", alarm(s))
            assertEquals("true", run(s, "schedule.cancel()"))
            assertTrue(PlannedRuns.of(context, s.id).isEmpty())
            assertFalse("$lang: an alarm is left", alarm(s))
        }
    }

    @Test
    fun switchedOffItsRunsGo() {
        val s = script("")
        val at = System.currentTimeMillis() + 3_600_000
        PlannedRuns.set(context, now(s), PlannedRun("a", at))
        ScriptChanges(context).access(s, "schedule", false)
        assertEquals(0L, rows(s))
        assertFalse(alarm(s))
        assertTrue(error(s, "schedule.at(${at / 1000})").contains(PlannedRuns.OFF))
        assertEquals("0", run(s, "#schedule.list()"))
        assertEquals("false", run(s, "schedule.cancel()"))

        // An update that lost the line.
        ScriptChanges(context).access(s, "schedule", true)
        PlannedRuns.set(context, now(s), PlannedRun("b", at))
        scripts.saveCode(s.id, "log(1)")
        ScriptScheduler.sync(context, now(s))
        assertEquals(0L, rows(s))
    }

    @Test
    fun theyGoWithTheScript() {
        val s = script("")
        PlannedRuns.set(context, now(s), PlannedRun("a", System.currentTimeMillis() + 3_600_000))
        scripts.delete(s.id)
        assertEquals(0L, rows(s))
        assertFalse(alarm(s))
        // One left behind goes at the next sync of all.
        store(s, "orphan", System.currentTimeMillis() + 3_600_000)
        ScriptScheduler.syncAll(context)
        assertEquals(0L, rows(s))
    }

    /** The alarm and the test's broadcast may both come: the run starts once. In it, the script sets its next run with the same id. */
    @Test
    fun aRunStartsOnceAndSetsItsNext() {
        val s = script("schedule.at(event.at + 600, { id = event.id, args = \"again\" })\nlog(event.name .. \" \" .. event.id .. \" \" .. table.concat(args, \"|\"))")
        val at = (System.currentTimeMillis() / 1000 + 2) * 1000
        PlannedRuns.set(context, now(s), PlannedRun("match", at, "remind 'two words'"))
        Thread.sleep(at - System.currentTimeMillis() + 100)
        fire(s)
        fire(s)
        waitUntil("the run logged nothing", 30_000) { lines(s).isNotEmpty() }
        Thread.sleep(2_000)
        assertEquals(listOf("schedule match remind|two words"), lines(s))
        assertEquals(listOf(PlannedRun("match", at + 600_000, "again")), PlannedRuns.of(context, s.id))
        assertTrue(alarm(s))
    }

    /** After a time with the phone off, each missed run comes once, the oldest first, and the next one keeps its alarm. */
    @Test
    fun missedRunsComeInOrder() {
        val s = script("log(event.id)")
        val hour = 3_600_000L
        val now = System.currentTimeMillis()
        for (i in 3 downTo 1) store(s, "missed$i", now - i * hour)
        store(s, "next", now + hour)
        fire(s)
        waitUntil("not all missed runs came", 60_000) { lines(s).size >= 3 }
        assertEquals(listOf("missed3", "missed2", "missed1"), lines(s))
        assertEquals(listOf("next"), PlannedRuns.of(context, s.id).map { it.id })
        assertTrue(alarm(s))
    }

    private companion object {
        const val NAME = "planned_test_"
    }
}
