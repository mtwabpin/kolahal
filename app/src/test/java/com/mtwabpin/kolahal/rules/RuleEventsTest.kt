// REVIEWED: no
package com.mtwabpin.kolahal.rules

import com.mtwabpin.kolahal.script.EventCauses
import com.mtwabpin.kolahal.script.EventTable
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** Which rules an event starts ([RuleEvents]). */
class RuleEventsTest {
    private var now = 1_000_000L
    private val events = RuleEvents(GAP) { now }

    private fun rule(id: Long, kind: RuleKind, run: String = "torch on", hours: Hours? = null, app: RuleApp? = null, words: String? = null) =
        Rule(id = id, on = RuleEvent(kind, app, words), run = run, hours = hours)

    private fun starts(vararg rules: Rule, event: String, payload: Map<String, Any?> = emptyMap(), time: LocalTime = LocalTime.NOON, part: String = "") =
        events.starts(rules.toList(), event, payload, now, time, part).map { it.id }

    @Test
    fun onlyTheRulesThatWaitForIt() {
        val headset = rule(1, RuleKind.HEADSET)
        assertEquals(listOf(1L, 4L), starts(headset, rule(2, RuleKind.WIFI), headset.copy(id = 3, enabled = false), headset.copy(id = 4), event = "headset"))
        // The side counts too.
        val low = rule(5, RuleKind.BATTERY_LOW)
        assertEquals(emptyList<Long>(), starts(low, event = "battery", payload = mapOf("low" to false)))
        assertEquals(listOf(5L), starts(low, event = "battery", payload = mapOf("low" to true)))
    }

    @Test
    fun anEventRunsARuleAtMostOnceInTheTime() {
        val r = rule(1, RuleKind.CHARGER)
        assertEquals(listOf(1L), starts(r, event = "charger"))
        now += GAP - 1
        assertEquals(emptyList<Long>(), starts(r, event = "charger"))
        now += 1
        assertEquals(listOf(1L), starts(r, event = "charger"))
        // Another rule has a limit of its own.
        assertEquals(listOf(2L), starts(r, r.copy(id = 2), event = "charger"))
    }

    /** What isn't the rule's doesn't use up its time. */
    @Test
    fun hoursWordsAndSideComeBeforeTheLimit() {
        val night = rule(1, RuleKind.CHARGER, hours = Hours(LocalTime.of(22, 0), LocalTime.of(6, 0)))
        assertEquals(emptyList<Long>(), starts(night, event = "charger", time = LocalTime.of(21, 59, 59)))
        now += 1_000
        assertEquals(listOf(1L), starts(night, event = "charger", time = LocalTime.of(22, 0)))

        val ride = rule(2, RuleKind.NOTIFICATION, app = RuleApp("com.rides", "Rides"), words = "arriving")
        fun told(text: String) = starts(ride, event = "notification", payload = mapOf("pkg" to "com.rides", "text" to text), part = "com.rides")
        assertEquals(emptyList<Long>(), told("Rate your ride"))
        assertEquals(listOf(2L), told("Your ride is arriving"))
        assertEquals(emptyList<Long>(), told("Still arriving"))
    }

    /** A chatty app holds up no other. */
    @Test
    fun eachAppHasALimitOfItsOwn() {
        val any = rule(1, RuleKind.NOTIFICATION)
        assertEquals(listOf(1L), starts(any, event = "notification", part = "com.a"))
        assertEquals(emptyList<Long>(), starts(any, event = "notification", part = "com.a"))
        assertEquals(listOf(1L), starts(any, event = "notification", part = "com.b"))
    }

    /** `when dnd on: dnd off` and `when dnd off: dnd on` would call each other without end. */
    @Test
    fun whatARuleCausesStartsNoRule() {
        val off = rule(1, RuleKind.DND_ON, run = "dnd off")
        val on = rule(2, RuleKind.DND_OFF, run = "dnd on")
        fun went(state: Boolean) = starts(off, on, event = EventTable.DND, payload = mapOf("on" to state))
        assertEquals(listOf(1L), went(true))
        val causes = RuleEvents.causes("dnd off")
        events.busy(true, causes)
        now += 100
        assertEquals("while it runs", emptyList<Long>(), went(false))
        events.busy(false, causes)
        now += EventCauses.MADE_MS
        assertEquals("Android may tell of it later", emptyList<Long>(), went(false))
        now += 1
        assertEquals("then it is yours", listOf(2L), went(false))
    }

    @Test
    fun aRuleHoldsUpOnlyWhatItCauses() {
        val off = rule(1, RuleKind.SCREEN_OFF, run = "dnd on")
        // `when unlock: torch on`, and the screen goes off five seconds later.
        events.busy(true, RuleEvents.causes("torch on"))
        events.busy(false, RuleEvents.causes("torch on"))
        now += 5_000
        assertEquals(listOf(1L), starts(off, event = "screen-off"))
        now += GAP
        events.busy(true, RuleEvents.causes("lock"))
        assertEquals("the rule's own", emptyList<Long>(), starts(off, event = "screen-off"))
        assertEquals("not what `lock` can't cause", listOf(2L), starts(rule(2, RuleKind.TODO), event = EventTable.TODO))
        // It happened before the rule's command started.
        val before = events.starts(listOf(rule(3, RuleKind.SCREEN_OFF)), "screen-off", emptyMap(), now - 100, LocalTime.NOON)
        assertEquals(listOf(3L), before.map { it.id })
    }

    @Test
    fun whatACommandCauses() {
        for (line in listOf("dnd on", "DND off", "ring silent", "volume ring 0", "vol 3")) assertEquals(line, setOf(EventTable.DND, EventTable.RINGER), RuleEvents.causes(line))
        assertEquals(setOf(EventTable.TODO), RuleEvents.causes("todo done 1 | copy"))
        assertEquals(setOf("screen-off"), RuleEvents.causes("lock"))
        for (line in listOf("torch on", "open music", "weather", "echo dnd on")) assertEquals(line, emptySet<String>(), RuleEvents.causes(line))
    }

    /** Two at once: the time after counts from the end of the last. */
    @Test
    fun aSlowCommandIsCountedToItsEnd() {
        val ringer = setOf(EventTable.RINGER)
        events.busy(true, ringer)
        events.busy(true, ringer)
        events.busy(false, ringer)
        now += 10 * EventCauses.MADE_MS
        val r = rule(1, RuleKind.RINGER_SILENT)
        val silent = mapOf("mode" to "silent")
        assertEquals(emptyList<Long>(), starts(r, event = EventTable.RINGER, payload = silent))
        events.busy(false, ringer)
        now += EventCauses.MADE_MS + 1
        assertEquals(listOf(1L), starts(r, event = EventTable.RINGER, payload = silent))
    }

    private val charging = rule(1, RuleKind.CHARGER, run = "dnd on")
    private val unplugged = rule(2, RuleKind.UNPLUGGED, run = "dnd off")
    private fun due(vararg rules: Rule, time: LocalTime = LocalTime.NOON) = events.due(rules.toList(), now, time).map { it.first.id }

    /** The plug slips out and is pushed in again: the rule for the charger is the last one that ran. */
    @Test
    fun ofTwoSidesTheOneThatIsTrueRunsLast() {
        val from = now
        assertEquals(listOf(1L), starts(charging, unplugged, event = "charger"))
        now = from + 5_000
        assertEquals(listOf(2L), starts(charging, unplugged, event = "unplug"))
        now = from + 8_000
        assertEquals("too soon", emptyList<Long>(), starts(charging, unplugged, event = "charger"))
        assertEquals(from + GAP, events.next())
        now = from + GAP - 1
        assertEquals(emptyList<Long>(), due(charging, unplugged))
        now = from + GAP
        assertEquals(listOf(1L), due(charging, unplugged))
        assertEquals(null, events.next())
        // And it counts as a run.
        now += 1_000
        assertEquals(emptyList<Long>(), starts(charging, unplugged, event = "charger"))
        assertEquals(null, events.next())
    }

    /** Out again before the time is up: the rule for that ran last already. */
    @Test
    fun whatIsNoLongerTrueDoesNotWait() {
        starts(charging, unplugged, event = "charger")
        now += 5_000
        starts(charging, unplugged, event = "unplug")
        now += 1_000
        starts(charging, unplugged, event = "charger")
        now += 1_000
        assertEquals(emptyList<Long>(), starts(charging, unplugged, event = "unplug"))
        assertEquals(null, events.next())
        // On mobile data now, say: no event of a rule, but Wi-Fi isn't true any more.
        val wifi = rule(3, RuleKind.WIFI)
        val offline = rule(4, RuleKind.OFFLINE)
        starts(wifi, offline, event = "wifi")
        starts(wifi, offline, event = "offline")
        starts(wifi, offline, event = "wifi")
        assertEquals(now + GAP, events.next())
        events.happened("wifi")
        assertEquals(null, events.next())
    }

    /** With a rule for one side alone nothing waits, and one turned off or out of its hours by then doesn't run. */
    @Test
    fun whatWaitsIsAskedAgain() {
        starts(charging, event = "charger")
        assertEquals(emptyList<Long>(), starts(charging, event = "charger"))
        assertEquals(null, events.next())
        // The sides of a state count too.
        val on = rule(5, RuleKind.POWER_SAVER_ON, hours = Hours(LocalTime.of(22, 0)))
        val off = rule(6, RuleKind.POWER_SAVER_OFF)
        val late = LocalTime.of(23, 59, 50)
        for (state in listOf(true, false, true)) starts(on, off, event = "power-saver", payload = mapOf("on" to state), time = late)
        assertEquals(now + GAP, events.next())
        now += GAP
        assertEquals("after midnight", emptyList<Long>(), due(on, off, time = LocalTime.of(0, 0, 20)))
    }

    /** A notification that changed quietly starts only a rule whose words it didn't have before. */
    @Test
    fun wordsThatCameWithAChange() {
        val ride = rule(1, RuleKind.NOTIFICATION, words = "arriving")
        val looking = mapOf("title" to "Rides", "text" to "Looking for a driver")
        assertEquals(true, RuleEvents.gained(ride, looking))
        assertEquals(false, RuleEvents.gained(ride, mapOf("title" to "Rides", "text" to "Arriving in 3 min")))
        assertEquals("no words: each change would do", false, RuleEvents.gained(rule(2, RuleKind.NOTIFICATION), looking))
        assertEquals(false, RuleEvents.gained(ride.copy(enabled = false), looking))
    }

    /** The words are taken from the log, which has one space for a line break and for one that doesn't break. */
    @Test
    fun wordsMatchWhateverTheSpaces() {
        val on = RuleEvent(RuleKind.NOTIFICATION, words = "is  here")
        assertEquals(true, on.fits(mapOf("text" to "Your ride\nis\u00a0here")))
        assertEquals(true, RuleEvent(RuleKind.NOTIFICATION, words = "Prix\u202f: 3").fits(mapOf("title" to "prix : 3 \u20ac")))
        assertEquals(false, on.fits(mapOf("text" to "ishere")))
    }

    /** The log never gets a notification's text. */
    @Test
    fun whatTheLogSaysHappened() {
        val payload = mapOf("app" to "Rides", "title" to "Secret", "text" to "Your code is 1234")
        assertEquals("Notification from Rides", RuleEvents.said(rule(1, RuleKind.NOTIFICATION, words = "code"), payload))
        assertEquals("Todo done", RuleEvents.said(rule(1, RuleKind.TODO), mapOf("text" to "Buy milk")))
        assertEquals("Headset connected", RuleEvents.said(rule(1, RuleKind.HEADSET), mapOf("device" to "Buds")))
    }

    @Test
    fun itListensForWhatTheRulesThatAreOnUse() {
        val rules = listOf(rule(1, RuleKind.DND_ON), rule(2, RuleKind.DND_OFF), rule(3, RuleKind.AIRPLANE_ON).copy(enabled = false))
        assertEquals(setOf(EventTable.DND), RuleEvents.wanted(rules))
    }

    private companion object {
        const val GAP = 30_000L
    }
}
