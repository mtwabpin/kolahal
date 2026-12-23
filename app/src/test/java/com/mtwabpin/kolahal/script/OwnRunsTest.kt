// LAST_UPDATED: [2026-12-23 Wed 23:31]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.widgets.WidgetRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** Which runs' errors are logged once, and when the same error is logged again ([OwnRuns]). */
class OwnRunsTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun name(event: String) = (Json.parse(event) as Map<*, *>)["name"] as String

    /** Each start by Kolahal is a kind, by the name its event really has. */
    @Test
    fun eachStartIsAKindOfItsOwn() {
        assertEquals("every", OwnRuns.kind(name(ScriptScheduler.everyEvent())))
        assertEquals("at", OwnRuns.kind(name(ScriptScheduler.atEvent("07:00", listOf("07:00")))))
        assertEquals("schedule", OwnRuns.kind(PlannedRuns.USES))
        for (event in ScriptMeta.EVENTS) assertEquals(event, OwnRuns.kind(event))
    }

    /** A typed run, a tap's, a page's, and the quiet runs, which have a rule of their own. */
    @Test
    fun otherRunsAreNoKind() {
        for (on in listOf(null, "action", PluginPages.EVENT, PluginShare.EVENT, ScriptScheduler.WIDGET, ScriptScheduler.REFRESH)) {
            assertNull(on, OwnRuns.kind(on))
        }
    }

    /** Its key is no widget's, and starts as theirs do, so it is deleted with the script. */
    @Test
    fun itsKeyIsNoWidgets() {
        assertEquals("refresh-error:12#@every", OwnRuns.errorKey(12, "every"))
        assertFalse(WidgetRef.ID.matches("@every"))
    }

    @Test
    fun aTimersAndAnEventsErrorIsTheSameOnAnotherDay() {
        for (kind in listOf("every", "unlock", "notification")) {
            assertEquals(kind, OwnRuns.stamp(kind, 5, today), OwnRuns.stamp(kind, 5, today.plusDays(1)))
        }
    }

    @Test
    fun aDailyTimesAndAPlannedRunsErrorIsSaidEachDay() {
        for (kind in listOf("at", "schedule")) {
            assertEquals(kind, OwnRuns.stamp(kind, 5, today), OwnRuns.stamp(kind, 5, today))
            assertNotEquals(kind, OwnRuns.stamp(kind, 5, today), OwnRuns.stamp(kind, 5, today.plusDays(1)))
        }
    }

    @Test
    fun changedCodeSaysItsErrorAgain() {
        for (kind in listOf("every", "at", "schedule", "unlock")) {
            assertNotEquals(kind, OwnRuns.stamp(kind, 5, today), OwnRuns.stamp(kind, 6, today))
            assertEquals(kind, OwnRuns.stamp(kind, null, today), OwnRuns.stamp(kind, 0, today))
        }
    }
}
