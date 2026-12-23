// LAST_UPDATED: [2026-12-23 Wed 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.script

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
