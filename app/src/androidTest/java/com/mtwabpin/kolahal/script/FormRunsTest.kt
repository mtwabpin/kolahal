// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.database.sqlite.SQLiteDiskIOException
import android.database.sqlite.SQLiteException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A form's run ([FormRuns]): the script runs with `event.values`, and its `form.error` comes back to
 * the sheet as the run's answer, through WorkManager and the `:script` process. Outside a form's run,
 * `form.error` is an error line in the log.
 */
@RunWith(AndroidJUnit4::class)
class FormRunsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val scripts = ScriptRepository.get(context)
    private val logs = LogRepository.get(context)
    private val before = logs.maxId()
    private val name = "formrun${System.nanoTime() % 100_000}"

    @After
    fun tearDown() {
        for (n in listOf(name, "$name-js")) scripts.byName(n)?.let { ScriptScheduler.cancel(context, it.id); scripts.delete(it.id) }
        logs.recent(200).filter { it.id > before }.forEach { logs.delete(it.id) }
    }

    private val lua = """
        if event and event.values then
          local v = event.values
          if v.what == "taken" then return form.error("Already taken", "what") end
          if v.what == "boom" then error("bad value") end
          log("added " .. v.what .. " " .. math.type(v.count) .. " " .. tostring(v.urgent))
        end
    """.trimIndent()

    private val js = """
        if (event && event.values) {
          const v = event.values;
          if (v.what === "taken") form.error("Already taken", "what");
          else log("added " + v.what + " " + typeof v.count + " " + v.urgent);
        }
    """.trimIndent()

    private val form = WidgetForm(
        title = "Add a thing",
        fields = listOf(
            FormField.Text("what"),
            FormField.Number("count", optional = true),
            FormField.Switch("urgent"),
        ),
    )

    private fun request(script: String) = FormRequest(script, "add", "Add a thing", form)

    private fun run(script: String, values: Map<String, Any>) =
        runBlocking { FormRuns.run(context, request(script), values, timeoutMs = 30_000) }

    private fun added() = logs.recent(200).filter { it.id > before }.map { it.text }

    /** A value the script refuses comes back with the message and the field; another runs, with the values' types. */
    @Test
    fun formErrorRefusesAndOtherValuesRun() {
        scripts.create(name, ScriptLang.LUA, lua)
        assertEquals(
            FormRuns.Outcome.Refused("Already taken", "what"),
            run(name, mapOf("what" to "taken", "urgent" to false)),
        )
        assertEquals(FormRuns.Outcome.Done, run(name, mapOf("what" to "milk", "count" to 2L, "urgent" to true)))
        assertTrue(added().toString(), "added milk integer true" in added())
        // A refusal is the sheet's alone: nothing in the log.
        assertTrue(added().toString(), added().none { "Already taken" in it })
    }

    /** JavaScript gets the values as an object, numbers as numbers. */
    @Test
    fun javaScriptGetsTheValuesToo() {
        scripts.create("$name-js", ScriptLang.JS, js)
        assertEquals(
            FormRuns.Outcome.Refused("Already taken", "what"),
            run("$name-js", mapOf("what" to "taken", "urgent" to false)),
        )
        assertEquals(FormRuns.Outcome.Done, run("$name-js", mapOf("what" to "milk", "count" to 2L, "urgent" to true)))
        assertTrue(added().toString(), "added milk number true" in added())
    }

    /** A run the sheet stopped waiting for still answers: its refusal comes once its work ends. */
    @Test
    fun aLateRunStillAnswers() {
        scripts.create(name, ScriptLang.LUA, lua)
        val late = runBlocking { FormRuns.run(context, request(name), mapOf("what" to "taken", "urgent" to false), timeoutMs = 0) }
        assertTrue(late.toString(), late is FormRuns.Outcome.Late)
        val end = runBlocking { withTimeout(30_000) { FormRuns.finished(context, (late as FormRuns.Outcome.Late).work) } }
        assertEquals(FormRuns.Outcome.Refused("Already taken", "what"), end)
    }

    /** A run that fails says the error's first line, without the script's name. */
    @Test
    fun aFailedRunSaysItsError() {
        scripts.create(name, ScriptLang.LUA, lua)
        val outcome = run(name, mapOf("what" to "boom", "urgent" to false))
        assertTrue(outcome.toString(), outcome is FormRuns.Outcome.Failed && "bad value" in outcome.line)
    }

    /** A script that is gone or switched off runs nothing, and says so as a tap on its card does. */
    @Test
    fun aMissingOrSwitchedOffScriptRunsNothing() {
        assertEquals(FormRuns.Outcome.NotRun("No plugin named '$name'"), run(name, mapOf("what" to "x")))
        val s: Script = scripts.create(name, ScriptLang.LUA, lua, enabled = false)
        assertEquals(FormRuns.Outcome.NotRun("$name is off"), run(s.name, mapOf("what" to "x")))
    }

    /** When the phone can't read the plugin, nothing runs, and the sheet says why. A fault in our own SQL isn't taken for that. */
    @Test
    fun aPluginThatCantBeReadRunsNothing() {
        fun answer(e: SQLiteException) = runBlocking { FormRuns.run(context, request(name), mapOf("what" to "x")) { throw e } }
        assertEquals(FormRuns.Outcome.NotRun("Couldn't run $name: disk I/O error"), answer(SQLiteDiskIOException("disk I/O error")))
        assertThrows(SQLiteException::class.java) { answer(SQLiteException("no such table: scripts")) }
    }

    /** Outside a form's run, form.error is an error line in the log, and the run has no answer. */
    @Test
    fun outsideAFormFormErrorLogsAnError() {
        val s = scripts.create(name, ScriptLang.LUA, lua)
        val answer = FormAnswer()
        val event = Json.stringify(mapOf("name" to "action", "values" to mapOf("what" to "taken")))
        runBlocking {
            ScriptRun.run(
                context,
                workDataOf(
                    ScriptWorker.KEY_SCRIPT_ID to s.id,
                    ScriptWorker.KEY_INTERACTIVE to true,
                    ScriptWorker.KEY_EVENT to event,
                ),
                answer = answer,
            )
        }
        assertNull(answer.refused)
        assertTrue(
            added().toString(),
            logs.recent(200).any { it.id > before && it.kind == LogKind.ERROR && "Already taken" in it.text },
        )
    }
}
