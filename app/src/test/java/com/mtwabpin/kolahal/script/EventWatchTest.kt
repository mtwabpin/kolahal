// LAST_UPDATED: [2026-12-24 Thu 13:40]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The listening for `@on` events ([EventWatch]), with sources of the test's own: nothing listens that no plugin uses, and
 * only a real change is told.
 */
class EventWatchTest {
    /** Something on the phone that Android tells about. */
    private inner class Thing(private val name: String, var now: Any? = false, private val sticky: Boolean = false, private val state: String? = "on") {
        /** Who listens, one entry for each time it was registered and not ended. */
        val listeners = mutableListOf<(Intent?) -> Unit>()
        var started = 0

        val source = EventWatch.Source(
            state,
            listen = { heard ->
                listeners += heard
                started++
                log += "+$name"
                if (sticky) heard(null)
                val stop: () -> Unit = {
                    listeners -= heard
                    log += "-$name"
                }
                stop
            },
            now = { now.takeIf { it != UNKNOWN }?.let { mapOf("on" to it, "level" to 7) } },
        )

        fun tell() = listeners.toList().forEach { it(null) }

        fun becomes(value: Any?) {
            now = value
            tell()
        }
    }

    private val log = mutableListOf<String>()
    private val happened = mutableListOf<String>()

    /** What waits to run on the watch's thread; null: it runs at once. */
    private var queue: MutableList<() -> Unit>? = null

    private fun watch(vararg things: Pair<String, Thing>) = EventWatch(
        things.associate { (event, thing) -> event to thing.source },
        post = { block -> queue?.add(block) ?: block() },
    ) { event, state, payload -> happened += "$event $state ${payload["level"]}" }

    @Test
    fun nothingListensThatNoPluginUses() {
        val saver = Thing("saver")
        val airplane = Thing("airplane")
        val watch = watch("power-saver" to saver, "airplane" to airplane)
        watch.follow(emptySet())
        // An event of another part of Kolahal is none of its business.
        watch.follow(setOf("unlock", "todo"))
        assertEquals(emptyList<String>(), log)
        assertEquals(emptySet<String>(), watch.followed)
    }

    @Test
    fun itStartsAndStopsWithThePlugins() {
        val saver = Thing("saver")
        val airplane = Thing("airplane")
        val watch = watch("power-saver" to saver, "airplane" to airplane)
        watch.follow(setOf("power-saver"))
        watch.follow(setOf("power-saver", "unlock"))
        assertEquals("once, however often it is asked", 1, saver.started)
        watch.follow(setOf("airplane"))
        assertEquals(listOf("+saver", "-saver", "+airplane"), log)
        assertEquals(setOf("airplane"), watch.followed)
        watch.follow(emptySet())
        assertEquals(0, saver.listeners.size + airplane.listeners.size)
        saver.becomes(true)
        assertEquals(emptyList<String>(), happened)
    }

    @Test
    fun onlyAChangeIsTold() {
        val saver = Thing("saver")
        watch("power-saver" to saver).follow(setOf("power-saver"))
        saver.tell()
        saver.becomes(true)
        saver.tell()
        saver.tell()
        saver.becomes(false)
        assertEquals(listOf("power-saver true 7", "power-saver false 7"), happened)
    }

    /** A sticky broadcast comes at the registering, and says how it is already. */
    @Test
    fun howItIsAtTheStartIsNoChange() {
        for (at in listOf(true, false)) {
            val ringer = Thing("ringer", now = at, sticky = true)
            watch("ringer" to ringer).follow(setOf("ringer"))
            ringer.tell()
        }
        assertEquals(emptyList<String>(), happened)
    }

    /** The same when it is followed again: what changed while no plugin used it is no event. */
    @Test
    fun whatChangedWhileNothingListenedIsNoChange() {
        val saver = Thing("saver")
        val watch = watch("power-saver" to saver)
        watch.follow(setOf("power-saver"))
        watch.follow(emptySet())
        saver.now = true
        watch.follow(setOf("power-saver"))
        saver.tell()
        assertEquals(emptyList<String>(), happened)
        saver.becomes(false)
        assertEquals(listOf("power-saver false 7"), happened)
    }

    @Test
    fun aThingWithoutAStateIsToldEachTime() {
        val screen = Thing("screen", state = null)
        watch("screen-off" to screen).follow(setOf("screen-off"))
        screen.tell()
        screen.tell()
        assertEquals(listOf("screen-off null 7", "screen-off null 7"), happened)
    }

    /** While Android doesn't say how it is, nothing is known: the first answer is where it starts. */
    @Test
    fun notKnownIsNoState() {
        val dnd = Thing("dnd", now = UNKNOWN)
        watch("do-not-disturb" to dnd).follow(setOf("do-not-disturb"))
        dnd.tell()
        dnd.becomes(true)
        assertEquals(emptyList<String>(), happened)
        dnd.becomes(UNKNOWN)
        dnd.becomes(true)
        assertEquals(emptyList<String>(), happened)
        dnd.becomes(false)
        assertEquals(listOf("do-not-disturb false 7"), happened)
    }

    /** No alarm is a state too: the last one gone is a change. */
    @Test
    fun nothingThereIsAState() {
        val alarm = EventWatchAlarm()
        val watch = EventWatch(mapOf("alarm" to alarm.source), post = { it() }) { _, state, _ -> happened += "$state" }
        watch.follow(setOf("alarm"))
        alarm.becomes(100L)
        alarm.becomes(null)
        assertEquals(listOf("100", "null"), happened)
    }

    private class EventWatchAlarm {
        private var at: Long? = null
        private var heard: (Intent?) -> Unit = {}
        val source = EventWatch.Source("at", { h -> heard = h; {} }, { mapOf("at" to at) })
        fun becomes(value: Long?) {
            at = value
            heard(null)
        }
    }

    /** Android's word that is still on its way when the listening ends, or from before it began anew, does nothing. */
    @Test
    fun aLateWordDoesNothing() {
        val saver = Thing("saver")
        val watch = watch("power-saver" to saver)
        watch.follow(setOf("power-saver"))
        val waiting = mutableListOf<() -> Unit>().also { queue = it }
        saver.becomes(true)
        watch.follow(emptySet())
        saver.now = false
        watch.follow(setOf("power-saver"))
        saver.now = true
        waiting.toList().forEach { it() }
        assertEquals(emptyList<String>(), happened)
    }

    /** One that can't be registered doesn't keep the others from it, and is tried again the next time. */
    @Test
    fun oneThatFailsLeavesTheOthers() {
        var fails = true
        val saver = Thing("saver")
        val airplane = Thing("airplane")
        val broken = EventWatch.Source("on", { h -> check(!fails) { "no" }; saver.source.listen(h) }, saver.source.now)
        val watch = EventWatch(mapOf("power-saver" to broken, "airplane" to airplane.source), post = { it() }) { event, _, _ -> happened += event }
        watch.follow(setOf("power-saver", "airplane"))
        assertEquals(setOf("airplane"), watch.followed)
        fails = false
        watch.follow(setOf("power-saver", "airplane"))
        saver.becomes(true)
        assertEquals(listOf("power-saver"), happened)
    }

    private companion object {
        const val UNKNOWN = "?"
    }
}
