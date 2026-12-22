// LAST_UPDATED: [2026-12-22 Tue 15:18]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.MutableStateFlow
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetForm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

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

    /** Only a run that refused nothing marks a log line's button done; the wait running out doesn't. */
    @Test
    fun onlyARunThatRefusedNothingCounts() {
        assertTrue(FormRuns.counts(FormRuns.Outcome.Done))
        assertFalse(FormRuns.counts(FormRuns.Outcome.Late(UUID.randomUUID())))
        assertFalse(FormRuns.counts(FormRuns.Outcome.Refused("Already taken", "what")))
        assertFalse(FormRuns.counts(FormRuns.Outcome.Failed("bad value")))
        assertFalse(FormRuns.counts(FormRuns.Outcome.NotRun("shop is off")))
    }

    /** A refusal no sheet can show is logged with a hint under it; a failure logs its own line. */
    @Test
    fun aRefusalWithoutItsSheetIsLogged() {
        assertEquals("Already taken\n${FormRuns.NOT_SAVED}", FormRuns.lost(FormRuns.Outcome.Refused("Already taken", "what")))
        assertNull(FormRuns.lost(FormRuns.Outcome.Done))
        assertNull(FormRuns.lost(FormRuns.Outcome.Failed("bad value")))
        assertNull(FormRuns.lost(FormRuns.Outcome.Late(UUID.randomUUID())))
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
        // A tap on a card, a page's tap and `gui <plugin>` split their args so too.
        assertEquals(listOf("add", "1"), FormRuns.words("add 1"))
        assertEquals(listOf("add", "1"), FormRuns.words("  add \t 1 "))
        assertEquals(
            mapOf("name" to "action", "label" to "Add a thing", "widget" to "w1", "instance" to 2, "values" to mapOf("what" to "milk")),
            FormRuns.event(request, mapOf("what" to "milk")),
        )
    }

    /** A work that WorkManager hasn't added yet isn't an ended one: its refusal would be lost. */
    @Test
    fun aRunThatIsNotQueuedYetHasNotEnded(): Unit = runBlocking {
        fun end(vararg states: String?) = runBlocking { FormRuns.endOf(flowOf(*states)) { it == "ended" } }
        assertEquals("ended", end(null, null, "queued", "running", "ended"))
        assertEquals("ended", end(null, "ended"))
        assertEquals("ended", end("ended"))
        // Gone after it was there: no answer to wait for.
        assertNull(end("queued", null, "ended"))
        // Never there.
        assertNull(FormRuns.endOf(MutableStateFlow<String?>(null), addedMs = 20) { true })
    }
}
