// LAST_UPDATED: [2026-12-22 Tue 18:30]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.TimeFormats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** The rules of `schedule.at` ([PlannedRuns]): what it takes, what it refuses and in which words, and which run is next. */
class PlannedRunsTest {
    private val zone = ZoneId.of("UTC")

    /** Tuesday 22 December 2026, 18:00. */
    private val start = ZonedDateTime.of(2026, 12, 22, 18, 0, 0, 0, zone).toInstant().toEpochMilli()
    private val now = TimeFormats.Now(start, zone, Locale.UK, clock24 = true)
    private val minute = 60_000L
    private val day = 86_400_000L

    private fun run(id: String, minutes: Long) = PlannedRun(id, start + minutes * minute)
    private fun waiting(id: String, minutes: Long) = PlannedRuns.Row(run(id, minutes))
    private fun refusal(run: PlannedRun, vararg rows: PlannedRuns.Row) = PlannedRuns.refusal(run, rows.toList(), now)
    private fun readError(time: Any?, opts: Any? = null) =
        assertThrows(IllegalArgumentException::class.java) { PlannedRuns.read(time, opts) }.message

    @Test
    fun itReadsATimeInSecondsAndItsOptions() {
        assertEquals(PlannedRun("run", 1_790_000_000_000), PlannedRuns.read(1_790_000_000L, null))
        // Kept to the second: JavaScript's Date.now() / 1000 has a fraction.
        assertEquals(PlannedRun("run", 1_790_000_000_000), PlannedRuns.read(1_790_000_000.75, emptyList<Any>()))
        assertEquals(
            PlannedRun("match", 1_790_000_000_000, "remind 10"),
            PlannedRuns.read(1_790_000_000.0, mapOf("id" to "match", "args" to " remind 10 ")),
        )
        assertNull(PlannedRuns.read(1_790_000_000L, mapOf("args" to " ")).args)
        // The sheet shows both, so a secret in them is masked.
        val masked = PlannedRuns.read(1_790_000_000L, mapOf("id" to "a key", "args" to "key b")) { it.replace("key", "***") }
        assertEquals("a ***" to "*** b", masked.id to masked.args)
    }

    @Test
    fun whatIsNoTimeIsAnError() {
        val bad = "schedule.at: the time must be a number\nIt is in seconds, as every time in the API"
        assertEquals(bad, readError(null))
        assertEquals(bad, readError("18:20"))
        assertEquals("schedule.at: the time must be a number, not NaN", readError(Double.NaN))
        assertEquals(
            "schedule.at: the time must be in seconds, not milliseconds\nDivide Date.now() by 1000",
            readError(1_790_000_000_000L),
        )
    }

    @Test
    fun wrongOptionsAreErrors() {
        assertEquals("schedule.at: its options must be a table/object\nOptions: id, args", readError(1L, "match"))
        assertEquals("schedule.at: no option name\nOptions: id, args", readError(1L, mapOf("name" to "match")))
        val id = "schedule.at: id must be text of 1 to 40 characters, on one line"
        for (wrong in listOf<Any>("", " ", "a\nb", "x".repeat(41), 5)) assertEquals(id, readError(1L, mapOf("id" to wrong)))
        assertEquals("x".repeat(40), PlannedRuns.read(1L, mapOf("id" to "x".repeat(40))).id)
        assertEquals(
            "schedule.at: args must be text\nThe words the run starts with, such as \"remind 10\"",
            readError(1L, mapOf("args" to listOf("a"))),
        )
        assertEquals(
            "schedule.at: args is over 200 characters\nKeep the long part in store and pass its key",
            readError(1L, mapOf("args" to "x".repeat(201))),
        )
    }

    @Test
    fun aMomentThatPassedOrIsTooFarIsRefused() {
        val hint = "\nThe time is a moment, such as now plus 600 seconds"
        assertEquals("schedule.at: 17:40 today has passed$hint", refusal(run("run", -20)))
        assertEquals("schedule.at: 18:00 yesterday has passed$hint", refusal(PlannedRun("run", start - day)))
        assertEquals("schedule.at: 00:10 on Thu 1 Jan 1970 has passed$hint", refusal(PlannedRun("run", 600_000)))
        // Soon is fine, this second too, and so is the last moment allowed.
        assertNull(refusal(PlannedRun("run", start + 30_000)))
        assertNull(PlannedRuns.refusal(PlannedRun("run", start), emptyList(), now.copy(ms = start + 900)))
        assertNull(refusal(PlannedRun("run", start + PlannedRuns.AHEAD_MS)))
        assertEquals(
            "schedule.at: 18:00 on Fri 24 Dec 2027 is more than 366 days ahead",
            refusal(PlannedRun("run", start + 367 * day)),
        )
    }

    @Test
    fun runsKeepFiveMinutesApart() {
        assertEquals(
            "schedule.at: 18:22 today is less than 5 minutes from another run\n'match' is set for 18:20 today",
            refusal(run("run", 22), waiting("match", 20)),
        )
        assertEquals(
            "schedule.at: 18:16 today is less than 5 minutes from another run\n'match' is set for 18:20 today",
            refusal(run("run", 16), waiting("match", 20)),
        )
        assertNull(refusal(run("run", 25), waiting("match", 20)))
        assertNull(refusal(run("run", 15), waiting("match", 20)))
        // The one it replaces doesn't count.
        assertNull(refusal(run("match", 22), waiting("match", 20)))
    }

    /** A run that started counts whatever its id, or a run could repeat itself without a pause. */
    @Test
    fun theLastRunCountsToo() {
        val onTime = PlannedRuns.Row(run("match", 0), started = start + 1_900)
        assertEquals(
            "schedule.at: 18:04 today is less than 5 minutes from another run\n'match' ran at 18:00 today",
            refusal(run("match", 4), onTime),
        )
        // On time, the distance is from the time it was set for: event.at + 300 is far enough.
        assertNull(refusal(run("match", 5), onTime))
        // Late, it is from the second it started in: os.time() + 300 is far enough, and no less.
        val late = PlannedRuns.Row(run("match", -60), started = start + 900)
        assertNull(refusal(run("match", 5), late))
        assertEquals(
            "schedule.at: 18:04 today is less than 5 minutes from another run\n'match' ran at 18:00 today",
            refusal(run("match", 4), late),
        )
    }

    @Test
    fun twentyMayWait() {
        val full = (1..20).map { waiting("r$it", it * 10L) }.toTypedArray()
        assertEquals(
            "schedule.at: 20 runs are waiting already\nschedule.cancel(id) cancels one",
            refusal(run("more", 300), *full),
        )
        assertNull(refusal(run("r3", 300), *full))
        assertNull(refusal(run("more", 300), *full.drop(1).toTypedArray(), PlannedRuns.Row(run("r1", -30), start - 30 * minute)))
    }

    /** All that are due start, the oldest first; one that started doesn't again; one a moment early counts. */
    @Test
    fun whatIsDue() {
        val rows = listOf(
            waiting("b", -10), waiting("a", -60), waiting("later", 1),
            PlannedRuns.Row(run("done", -5), started = start - 5 * minute),
            PlannedRuns.Row(PlannedRun("soon", start + 800)),
        )
        assertEquals(listOf("a", "b", "soon"), PlannedRuns.due(rows, start).map { it.id })
        assertTrue(PlannedRuns.due(rows, start - day).isEmpty())
    }

    @Test
    fun theEventSaysWhichRunAndForWhen() {
        val event = Json.parse(PlannedRuns.event(PlannedRun("match", 1_790_000_000_000, "remind"))) as Map<*, *>
        assertEquals(setOf("name", "id", "at"), event.keys)
        assertEquals("schedule", event["name"])
        assertEquals("match", event["id"])
        assertEquals(1_790_000_000L, (event["at"] as Number).toLong())
        // The editor's sample has the same fields.
        val sample = ScriptMeta.sampleEvent("schedule")
        assertEquals(event.keys, sample.keys)
        assertEquals("run", sample["id"])
    }

    private fun script(code: String, on: Boolean = true, access: Map<String, Boolean> = mapOf("schedule" to true)) =
        Script(1, "s", ScriptLang.LUA, code, 0, on, false, null, null, access = access)

    @Test
    fun whoMaySetRuns() {
        val code = "-- @uses schedule\nschedule.at(os.time() + 600)\n"
        assertTrue(PlannedRuns.may(script(code)))
        assertFalse(PlannedRuns.may(script(code, on = false)))
        assertFalse(PlannedRuns.may(script(code, access = emptyMap())))
        assertFalse(PlannedRuns.may(script(code, access = mapOf("schedule" to false))))
        assertFalse("an update without the line", PlannedRuns.may(script("schedule.at(os.time() + 600)\n")))
        assertFalse("a screen of its own", PlannedRuns.may(script("-- @uses schedule, tty\n")))
    }

    @Test
    fun thePermissionAndTheEditorKnowIt() {
        assertEquals("Choose when it runs", ScriptAccess.label("schedule"))
        assertEquals(
            "Sets its own next runs, such as 10 minutes before a match; when off, those waiting are cancelled and it can't set any",
            ScriptAccess.help("schedule"),
        )
        for (call in listOf("at", "list", "cancel")) {
            assertEquals(
                listOf("schedule.$call needs a `-- @uses schedule` line"),
                ScriptCheck.check("schedule.$call()\n", ScriptLang.LUA).map { it.text },
            )
            val doc = ApiDocs.all.single { it.name == "schedule.$call" }
            assertEquals(setOf(ScriptLang.LUA, ScriptLang.JS), doc.langs)
            assertTrue(doc.doc, doc.doc.endsWith("(needs @uses schedule)"))
        }
    }
}
