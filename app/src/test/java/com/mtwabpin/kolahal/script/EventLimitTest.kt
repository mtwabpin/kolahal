// LAST_UPDATED: [2026-12-24 Thu 14:12]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Which events run a plugin when they come close together ([EventLimit]), with a clock of the test's own: no storm
 * of runs, and the last run says what is true.
 */
class EventLimitTest {
    /** A phone: its events in seconds, and the timer the dispatcher sets for [EventLimit.next]. */
    private class Phone(private val listens: Map<Long, List<String>>, private val timerLate: Long = 0) {
        private val limit = EventLimit<String>(30_000)
        val runs = mutableListOf<String>()
        private fun ran(id: Long, event: String, ms: Long) {
            runs += (if (listens.size > 1) "$id " else "") + "$event ${ms / 1000}"
        }

        /** The timers that go off up to [ms]. */
        fun until(ms: Long) {
            while (true) {
                val at = (limit.next() ?: return) + timerLate * 1000
                if (at > ms) return
                limit.due(at).forEach { ran(it.id, it.event, at) }
            }
        }

        fun happens(event: String, second: Int) {
            val ms = second * 1000L
            until(ms - 1)
            if (event == "mobile") limit.changed(EventLimit.NETWORK)
            else for ((id, events) in listens) if (event in events && limit.happened(id, event, event, ms)) ran(id, event, ms)
        }
    }

    /** The runs of a plugin on [listens], for events such as "charger 0, unplug 1", up to ten minutes later. */
    private fun runs(events: String, listens: String = "charger unplug wifi offline", timerLate: Long = 0): String {
        val phone = Phone(mapOf(1L to listens.split(" ")), timerLate)
        for (e in events.split(", ")) phone.happens(e.substringBefore(' '), e.substringAfter(' ').toInt())
        phone.until(600_000)
        return phone.runs.joinToString(", ")
    }

    @Test
    fun thePluginEndsWithWhatIsTrue() {
        val table = listOf(
            // One after the other, each its first: both at once.
            "charger 0, unplug 1" to "charger 0, unplug 1",
            // Out and in again: the second charger would be lost without its wait.
            "charger 0, unplug 1, charger 2" to "charger 0, unplug 1, charger 30",
            "unplug 0, charger 5, unplug 10" to "unplug 0, charger 5, unplug 30",
            // It ends as the plugin knows it, so nothing more runs.
            "charger 0, unplug 1, charger 2, unplug 3" to "charger 0, unplug 1",
            "charger 0, unplug 1, charger 2, unplug 3, charger 4" to "charger 0, unplug 1, charger 30",
            // The same event again tells nothing.
            "charger 0, charger 5" to "charger 0",
            // Its time is over: at once.
            "charger 0, unplug 1, charger 31" to "charger 0, unplug 1, charger 31",
            "charger 0, unplug 40, charger 50" to "charger 0, unplug 40, charger 50",
            // What waited ran, and the other side comes right after.
            "charger 0, unplug 1, charger 2, unplug 32" to "charger 0, unplug 1, charger 30, unplug 32",
            // The network, and a state of it that no event names.
            "wifi 0, offline 1, wifi 2" to "wifi 0, offline 1, wifi 30",
            "wifi 0, offline 1, wifi 2, mobile 3" to "wifi 0, offline 1",
            "offline 0, wifi 1, offline 2, mobile 3, offline 4" to "offline 0, wifi 1, offline 30",
            // The charger and the network don't touch each other.
            "charger 0, unplug 1, charger 2, wifi 3, mobile 4" to "charger 0, unplug 1, wifi 3, charger 30",
        )
        for ((events, expected) in table) assertEquals(events, expected, runs(events))
    }

    /** The phone slept, so the timer is late. A charger that comes before it isn't told twice. */
    @Test
    fun aLateTimerRunsItOnce() {
        assertEquals("charger 0, unplug 1, charger 100", runs("charger 0, unplug 1, charger 2", timerLate = 70))
        assertEquals("charger 0, unplug 1, charger 40", runs("charger 0, unplug 1, charger 2, charger 40", timerLate = 70))
        assertEquals("charger 0, unplug 1, unplug 40", runs("charger 0, unplug 1, charger 2, unplug 40", timerLate = 70))
    }

    /** A loose cable, a change each second for five minutes: two runs in 30 seconds at most, and the last one is true. */
    @Test
    fun aFlappingCableStartsNoStorm() {
        for (last in listOf(290, 299, 300, 301)) {
            val events = (0..last).map { (if (it % 2 == 0) "charger" else "unplug") + " $it" }
            val runs = runs(events.joinToString(", ")).split(", ")
            assertTrue("$runs", runs.size <= 2 * (last / 30 + 2))
            for (side in listOf("charger", "unplug")) {
                val times = runs.filter { it.startsWith(side) }.map { it.substringAfter(' ').toInt() }
                assertTrue("$side $times", times.zipWithNext().all { (a, b) -> b - a >= 30 })
            }
            assertEquals(events.last().substringBefore(' '), runs.last().substringBefore(' '))
        }
    }

    /** A plugin on one side has nothing to be wrong about: once in 30 seconds, and nothing late. */
    @Test
    fun oneSideAloneIsOnlyLimited() {
        assertEquals("charger 0", runs("charger 0, unplug 1, charger 2", listens = "charger"))
        assertEquals("charger 0, charger 31", runs("charger 0, charger 2, charger 31", listens = "charger"))
        assertEquals("unlock 0, unlock 30", runs("unlock 0, unlock 29, unlock 30, unlock 31", listens = "unlock"))
    }

    @Test
    fun eachPluginAndEachAppHasItsOwnLimit() {
        val both = Phone(mapOf(1L to listOf("charger", "unplug"), 2L to listOf("unplug")))
        both.happens("charger", 0)
        both.happens("unplug", 1)
        both.happens("charger", 2)
        both.until(600_000)
        assertEquals(listOf("1 charger 0", "1 unplug 1", "2 unplug 1", "1 charger 30"), both.runs)
        val limit = EventLimit<String>(30_000)
        assertTrue(limit.happened(1, "notification", "", 0, "com.example.chat"))
        assertTrue(limit.happened(1, "notification", "", 1, "com.example.mail"))
        assertTrue(!limit.happened(1, "notification", "", 2, "com.example.chat"))
        assertEquals(null, limit.next())
    }

    // ---- events that say how a thing is --------------------------------------------------------

    /** The runs of one plugin on [event], for its states such as "on 0, off 1", up to ten minutes later. "=off 2": the plugin did it itself. */
    private fun states(event: String, happens: String): String {
        val limit = EventLimit<String>(30_000)
        val runs = mutableListOf<String>()
        fun until(ms: Long) {
            while (true) {
                val at = limit.next()?.takeIf { it <= ms } ?: return
                limit.due(at).forEach { runs += "${it.what} ${at / 1000}" }
            }
        }
        for (h in happens.split(", ")) {
            val (state, second) = h.split(" ")
            val ms = second.toInt() * 1000L
            until(ms - 1)
            if (state.startsWith("=")) limit.made(1, listOf(1), event, state.drop(1))
            else if (limit.happened(1, event, state, ms, state = state)) runs += "$state $second"
        }
        until(600_000)
        return runs.joinToString(", ")
    }

    /** On and off are sides of one thing, as the charger in and out are. */
    @Test
    fun aStateEndsWithWhatIsTrue() {
        val table = listOf(
            "on 0, off 1" to "on 0, off 1",
            "on 0, off 1, on 2" to "on 0, off 1, on 30",
            "on 0, off 1, on 2, off 3" to "on 0, off 1",
            "on 0, off 1, on 2, off 3, on 4, off 5, on 6" to "on 0, off 1, on 30",
            "on 0, off 1, on 40" to "on 0, off 1, on 40",
            "normal 0, vibrate 1, silent 2, vibrate 3" to "normal 0, vibrate 1, silent 2, vibrate 31",
        )
        for ((happens, runs) in table) assertEquals(happens, runs, states("power-saver", happens))
    }

    /** Alarms at ever other times: one run, then the last of them. */
    @Test
    fun theNextAlarmHasOneLimit() {
        assertEquals("700 0, 730 30", states("alarm", "700 0, 710 1, 720 2, 730 3"))
        assertEquals("700 0", states("alarm", "700 0, 710 1, 700 2"))
    }

    /** What the plugin did itself runs nothing, also not later; what you do after it does. */
    @Test
    fun itsOwnChangeIsKnownToIt() {
        assertEquals("on 0", states("do-not-disturb", "on 0, =off 1"))
        assertEquals("on 0, on 30", states("do-not-disturb", "on 0, =off 1, on 2"))
        assertEquals("on 0, off 1", states("do-not-disturb", "on 0, off 1, on 2, =off 3"))
    }

    /**
     * Plugin 2 set Do Not Disturb on, and 1, which that ran, set it off again: neither gets a run for the off. 1 knows. 2
     * doesn't, so when it goes on and off once more, it is told.
     */
    @Test
    fun onlyTheOneThatMadeTheChangeKnows() {
        val limit = EventLimit<String>(30_000)
        fun happens(id: Long, state: String, s: Int) = limit.happened(id, "do-not-disturb", state, s * 1000L, state = state)
        assertTrue(happens(2, "on", 0))
        assertTrue(happens(2, "off", 1))
        assertTrue(happens(1, "off", 1))
        limit.made(2, listOf(1, 2), "do-not-disturb", "on")
        assertTrue(happens(1, "on", 2))
        limit.made(1, listOf(1, 2), "do-not-disturb", "off")
        assertEquals(null, limit.next())
        // You switch it on, and off. 2 takes it to be on since its own run, so the off waits for it; 1 has known off all along.
        assertEquals(false, happens(1, "on", 5))
        assertEquals(false, happens(2, "on", 5))
        assertEquals(false, happens(1, "off", 6))
        assertEquals(false, happens(2, "off", 6))
        assertEquals(listOf(2L), limit.due(31_000).map { it.id })
    }

    /** What waits for a plugin that gets no run for the change isn't true any more, so it doesn't run later either. */
    @Test
    fun whatWaitsIsDroppedWhenItIsNoLongerTrue() {
        val limit = EventLimit<String>(30_000)
        for ((s, state) in listOf("on", "off", "on").withIndex()) limit.happened(2, "do-not-disturb", state, s * 1000L, state = state)
        assertEquals(30_000L, limit.next())
        limit.made(1, listOf(1, 2), "do-not-disturb", "off")
        assertEquals(null, limit.next())
    }

    /** Each todo has its own limit: ten done in a row are ten runs. */
    @Test
    fun eachTodoHasItsOwnLimit() {
        val limit = EventLimit<String>(30_000)
        val ran = (1..10).filter { limit.happened(1, "todo", "$it", it * 100L, part = "$it") }
        assertEquals((1..10).toList(), ran)
        // Ticked, opened and ticked again.
        assertEquals(false, limit.happened(1, "todo", "3", 2_000, part = "3"))
        assertEquals(null, limit.next())
    }
}
