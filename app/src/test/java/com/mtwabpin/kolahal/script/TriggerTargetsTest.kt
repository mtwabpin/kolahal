// LAST_UPDATED: [2026-12-23 Wed 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Which scripts an event runs ([TriggerDispatcher.targets]): a notification starts a script whose
 * `@on notification` names apps only when it comes from one of them. The others queue no run.
 */
class TriggerTargetsTest {
    private fun sub(id: Long, code: String, values: Map<String, Boolean> = mapOf("notifications" to true)) =
        TriggerDispatcher.Subscription.of(id, code, ScriptAccess.grants(code, values))

    private val subs = listOf(
        sub(1, "-- @on notification com.example.chat\n-- @uses notifications"),
        sub(2, "-- @on notification\n-- @uses notifications"),
        sub(3, "// @on notification com.example.chat org.example.mail, unlock\n// @uses notifications"),
        sub(4, "-- @on unlock"),
    )

    @Test
    fun aNotificationRunsTheScriptsForItsApp() {
        assertEquals(listOf(1L, 2L, 3L), TriggerDispatcher.targets(subs, "notification", "com.example.chat"))
        assertEquals(listOf(2L, 3L), TriggerDispatcher.targets(subs, "notification", "org.example.mail"))
    }

    @Test
    fun anotherAppRunsOnlyTheScriptsForEveryApp() {
        assertEquals(listOf(2L), TriggerDispatcher.targets(subs, "notification", "net.example.other"))
        assertEquals(listOf(2L), TriggerDispatcher.targets(subs, "notification", null))
    }

    /** The events of the networks [kinds], one after the other; the first is the one Kolahal starts with. */
    private fun events(vararg kinds: String): List<String> {
        var state: String? = TriggerDispatcher.netKind(kinds.first())
        return kinds.drop(1).map(TriggerDispatcher::netKind).mapNotNull { kind ->
            TriggerDispatcher.netEvent(state, kind).also { state = TriggerDispatcher.netAfter(state, kind) }
        }
    }

    @Test
    fun joiningWifiAndGoingOffline() {
        assertEquals(listOf("wifi"), events("cell", "wifi", "wifi"))
        assertEquals(listOf("offline", "wifi"), events("wifi", "offline", "wifi"))
        assertEquals(emptyList<String>(), events("wifi", "cell", "eth", "net"))
    }

    /** A VPN that doesn't say what is under it ("vpn") is no change of the connection. */
    @Test
    fun aVpnIsNoNewWifi() {
        assertEquals(emptyList<String>(), events("wifi", "vpn", "wifi"))
        assertEquals(emptyList<String>(), events("wifi", "vpn", "vpn", "wifi"))
        // Kolahal started under it.
        assertEquals(emptyList<String>(), events("vpn", "wifi"))
        assertEquals(listOf("wifi"), events("vpn", "cell", "wifi"))
        // A Wi-Fi that is new still fires, and so does going offline.
        assertEquals(listOf("wifi"), events("cell", "vpn", "wifi"))
        assertEquals(listOf("wifi"), events("offline", "vpn", "wifi"))
        assertEquals(listOf("offline"), events("offline", "vpn", "offline"))
        assertEquals(listOf("offline", "wifi"), events("wifi", "vpn", "offline", "wifi"))
    }

    /**
     * What [TriggerDispatcher.vpnChanges] gives when a VPN is [start] and then goes as [steps] say: each
     * is the state and how long it stays, in ms.
     */
    private fun vpn(start: Boolean, vararg steps: Pair<Boolean, Long>): List<Boolean> = runBlocking {
        var on = start
        val seen = flow {
            emit(false) // DeviceStatus before its first callback
            emit(start)
            delay(SETTLED)
            for ((state, ms) in steps) {
                on = state
                emit(state)
                delay(ms)
            }
        }
        TriggerDispatcher.vpnChanges(seen, 100) { on }.toList()
    }

    /** One event for each time a VPN goes on or off, however soon after the last. */
    @Test
    fun aVpnGoesOnAndOff() {
        assertEquals(listOf(true), vpn(false, true to SETTLED))
        assertEquals(listOf(true, false, true), vpn(false, true to SETTLED, false to SETTLED, true to SETTLED))
        assertEquals(listOf(false), vpn(true, false to SETTLED))
    }

    /** Nothing at the start, for a reconnect, or while it stays as it is (two VPNs, another connection under it). */
    @Test
    fun noVpnEventWithoutAChange() {
        assertEquals(emptyList<Boolean>(), vpn(false))
        assertEquals(emptyList<Boolean>(), vpn(true))
        assertEquals(emptyList<Boolean>(), vpn(true, true to SETTLED, true to SETTLED))
        assertEquals(emptyList<Boolean>(), vpn(true, false to 5, true to SETTLED))
        assertEquals(emptyList<Boolean>(), vpn(false, true to 5, false to SETTLED))
    }

    @Test
    fun aVpnRunsTheScriptsForIt() {
        val s = sub(5, "-- @on wifi, vpn")
        assertEquals(listOf("wifi", "vpn"), s.events)
        assertEquals(listOf(5L), TriggerDispatcher.targets(subs + s, "vpn", null))
        // Switched off in its sheet.
        assertEquals(listOf("wifi"), sub(6, "-- @on wifi, vpn", mapOf("vpn" to false)).events)
        assertEquals(mapOf("name" to "vpn", "on" to true), ScriptMeta.sampleEvent("vpn"))
    }

    private companion object {
        const val SETTLED = 400L
    }

    /** The names concern notifications only: another event runs the script as before. */
    @Test
    fun otherEventsIgnoreTheNames() {
        assertEquals(listOf(3L, 4L), TriggerDispatcher.targets(subs, "unlock", null))
    }

    /** Naming its app changes nothing about access: without notifications allowed, no notification runs it. */
    @Test
    fun itStillNeedsNotificationsAllowed() {
        val code = "-- @on notification com.example.chat\n-- @uses notifications"
        val denied = sub(5, code, values = emptyMap())
        assertEquals(emptyList<Long>(), TriggerDispatcher.targets(listOf(denied), "notification", "com.example.chat"))
        val off = sub(6, code, values = mapOf("notifications" to true, "notification" to false))
        assertEquals(emptyList<Long>(), TriggerDispatcher.targets(listOf(off), "notification", "com.example.chat"))
    }

    /** A name that isn't a package matches no app: the script runs for none until it is fixed. */
    @Test
    fun aBadNameMatchesNoApp() {
        val bad = sub(7, "-- @on notification com.example/chat\n-- @uses notifications")
        assertEquals(emptyList<Long>(), TriggerDispatcher.targets(listOf(bad), "notification", "com.example/chat"))
    }
}
