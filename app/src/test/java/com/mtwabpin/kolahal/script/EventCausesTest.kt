// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.app.NotificationManager
import org.junit.Assert.assertEquals
import org.junit.Test

/** No plugin runs itself without end by what its own event run does ([EventCauses]). */
class EventCausesTest {
    /**
     * The plugins that run, in order, when the event `todo` happens and each of [plugins] finishes a todo in its own
     * `@on todo` run. [led]: what led to the first event.
     */
    private fun runs(plugins: List<Long>, led: Set<Long> = emptySet()): List<Long> {
        val out = mutableListOf<Long>()
        val events = ArrayDeque(listOf(led))
        while (events.isNotEmpty()) {
            val chain = events.removeFirst()
            for (id in EventCauses.others(plugins, chain)) {
                out += id
                check(out.size < 5_000) { "without end" }
                events += EventCauses.chainOf(id, "todo", interactive = false, led = chain)
            }
        }
        return out
    }

    @Test
    fun aRoundOfPluginsEnds() {
        assertEquals("one that causes its own event", listOf(1L), runs(listOf(1)))
        // Each hears of what the other did, once.
        assertEquals(listOf(1L, 2L, 2L, 1L), runs(listOf(1, 2)))
        assertEquals(15, runs(listOf(1, 2, 3)).size)
        assertEquals(listOf(2L), runs(listOf(1, 2), led = setOf(1)))
    }

    /** Many plugins that each finish a new todo: three in a row, not all of them in every order (1,956 runs for six). */
    @Test
    fun manyPluginsDoNotMultiply() {
        assertEquals(6 + 6 * 5 + 6 * 5 * 4, runs((1L..6L).toList()).size)
        assertEquals(emptyList<Long>(), EventCauses.others(listOf(4, 5), setOf(1, 2, 3)))
        assertEquals(listOf(4L, 5L), EventCauses.others(listOf(2, 4, 5), setOf(1, 2)))
    }

    @Test
    fun onlyAnEventsRunHasCauses() {
        assertEquals(setOf(3L), EventCauses.chainOf(3, "do-not-disturb", interactive = false, led = emptySet()))
        assertEquals(setOf(1L, 3L), EventCauses.chainOf(3, "todo", interactive = false, led = setOf(1)))
        // A sample from the editor, a timer, a tap, a typed run and code typed at the prompt.
        assertEquals(emptySet<Long>(), EventCauses.chainOf(3, "todo", interactive = true, led = emptySet()))
        assertEquals(emptySet<Long>(), EventCauses.chainOf(3, "every", interactive = false, led = emptySet()))
        assertEquals(emptySet<Long>(), EventCauses.chainOf(3, "action", interactive = false, led = emptySet()))
        assertEquals(emptySet<Long>(), EventCauses.chainOf(3, null, interactive = false, led = emptySet()))
        // A rule's command ran it: what it changes is an event for each plugin, but for no rule. What it leads to keeps that.
        assertEquals(setOf(EventCauses.A_RULE), EventCauses.chainOf(3, null, interactive = true, led = setOf(EventCauses.A_RULE)))
        assertEquals(setOf(EventCauses.A_RULE, 4L), EventCauses.chainOf(4, "todo", interactive = false, led = setOf(EventCauses.A_RULE)))
        assertEquals(emptySet<Long>(), EventCauses.chainOf(null, "todo", interactive = false, led = emptySet()))
    }

    /** The plugin whose run it was is the last of a chain, through a note and with two runs at once too. */
    @Test
    fun whoMadeTheChange() {
        assertEquals(null, EventCauses.maker(emptySet()))
        val chain = EventCauses.chainOf(1, "todo", interactive = false, led = linkedSetOf(9, 4))
        assertEquals(1L, EventCauses.maker(chain))
        assertEquals(1L, EventCauses.maker(EventCauses.read(EventCauses.write(5, chain), 5)))
        assertEquals(listOf(4L, 9L, 1L), EventCauses.both(linkedSetOf(1, 4), linkedSetOf(9, 1)).toList())
    }

    /** Do Not Disturb set to what it is changes nothing, so your own change of the ringer after it is yours. */
    @Test
    fun onlyAChangeOfDoNotDisturbIsNoted() {
        val off = NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = NotificationManager.INTERRUPTION_FILTER_PRIORITY
        val none = NotificationManager.INTERRUPTION_FILTER_NONE
        for (filter in listOf(off, priority, none)) assertEquals(emptyList<String>(), EventCauses.dndNotes(filter, filter))
        assertEquals(listOf("made:do-not-disturb:true", "made:ringer"), EventCauses.dndNotes(off, priority))
        assertEquals(listOf("made:do-not-disturb:false", "made:ringer"), EventCauses.dndNotes(none, off))
        // On all along, but what may sound is another.
        assertEquals(listOf("made:ringer"), EventCauses.dndNotes(priority, none))
    }

    /** A note is for the change that comes right after it, and not for one you make later. */
    @Test
    fun aNoteIsGoodForAMoment() {
        val note = EventCauses.write(50_000, linkedSetOf(4, 9))
        assertEquals("50000:4,9", note)
        assertEquals(setOf(4L, 9L), EventCauses.read(note, 50_000))
        assertEquals(setOf(4L, 9L), EventCauses.read(note, 50_000 + EventCauses.MADE_MS))
        assertEquals(emptySet<Long>(), EventCauses.read(note, 50_001 + EventCauses.MADE_MS))
        assertEquals("from before a restart", emptySet<Long>(), EventCauses.read(note, 1_000))
        for (odd in listOf(null, "", "x", "5", "5:", ":4", "5:x")) assertEquals("$odd", emptySet<Long>(), EventCauses.read(odd, 5))
    }
}
