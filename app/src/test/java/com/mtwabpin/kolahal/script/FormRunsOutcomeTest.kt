// LAST_UPDATED: [2026-12-05 Sat 21:01]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import org.junit.Assert.assertEquals
import org.junit.Test

/** What a form's run answers its sheet, from its work's output ([FormRuns.outcomeOf]), and what the run gets. */
class FormRunsOutcomeTest {
    @Test
    fun anErrorWinsOverARefusal() {
        assertEquals(FormRuns.Outcome.Done, FormRuns.outcomeOf(null, null, null, workFailed = false))
        assertEquals(FormRuns.Outcome.Refused("Already taken", "what"), FormRuns.outcomeOf("Already taken", "what", null, false))
        assertEquals(FormRuns.Outcome.Refused("No room", null), FormRuns.outcomeOf("No room", null, null, false))
        assertEquals(FormRuns.Outcome.Failed("bad value"), FormRuns.outcomeOf("Already taken", "what", "bad value", true))
        assertEquals(FormRuns.Outcome.Failed(FormRuns.DID_NOT_RUN), FormRuns.outcomeOf(null, null, null, workFailed = true))
    }

    @Test
    fun theFailedLineIsTheErrorsFirstWithoutTheName() {
        assertEquals("bad value", FormRuns.failedLine("shop: bad value\nstack traceback:\n  [C]: in ?", "shop"))
        assertEquals("other: x", FormRuns.failedLine("other: x", "shop"))
        assertEquals("shop:", FormRuns.failedLine("shop: \nmore", "shop"))
    }

    @Test
    fun theRunGetsTheActionsArgsAndTheValues() {
        val request = FormRequest(
            "shop", "  add  to list ", "Add a thing", WidgetForm(fields = listOf(FormField.Text("what"))),
            widget = "w1", event = mapOf("widget" to "w1", "instance" to 2),
        )
        assertEquals(listOf("add", "to", "list"), FormRuns.words(request.args))
        assertEquals(emptyList<String>(), FormRuns.words(""))
        assertEquals(
            mapOf("name" to "action", "label" to "Add a thing", "widget" to "w1", "instance" to 2, "values" to mapOf("what" to "milk")),
            FormRuns.event(request, mapOf("what" to "milk")),
        )
    }
}
