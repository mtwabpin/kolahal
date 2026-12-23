// LAST_UPDATED: [2026-12-23 Wed 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.net.NetworkCapabilities.TRANSPORT_BLUETOOTH
import android.net.NetworkCapabilities.TRANSPORT_CELLULAR
import android.net.NetworkCapabilities.TRANSPORT_ETHERNET
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** The kind of a network by its transports, and its name with a VPN on ([NetworkKind]). */
class NetworkKindTest {
    private fun kind(vararg transports: Int) = NetworkKind.of { it in transports }

    @Test
    fun aConnectionIsNamedByItsTransport() {
        assertEquals("wifi", kind(TRANSPORT_WIFI))
        assertEquals("cell", kind(TRANSPORT_CELLULAR))
        assertEquals("eth", kind(TRANSPORT_ETHERNET))
        assertEquals("net", kind(TRANSPORT_BLUETOOTH))
        assertEquals("offline", NetworkKind.of(null))
        assertFalse(NetworkKind.isVpn(null))
    }

    /** A VPN's network has the transport under it too, and that one names it. */
    @Test
    fun aVpnIsNamedByTheConnectionUnderIt() {
        assertEquals("wifi", kind(TRANSPORT_VPN, TRANSPORT_WIFI))
        assertEquals("cell", kind(TRANSPORT_VPN, TRANSPORT_CELLULAR))
        assertEquals("eth", kind(TRANSPORT_VPN, TRANSPORT_ETHERNET))
        assertEquals("vpn", kind(TRANSPORT_VPN))
    }

    @Test
    fun theNameWithAVpn() {
        for (network in listOf("wifi", "cell?", "eth", "net", "vpn", "offline")) {
            assertEquals(network, NetworkKind.label(network, vpn = false))
        }
        assertEquals("wifi+vpn", NetworkKind.label("wifi", vpn = true))
        assertEquals("cell+vpn", NetworkKind.label("cell", vpn = true))
        assertEquals("cell+vpn?", NetworkKind.label("cell?", vpn = true))
        assertEquals("eth+vpn", NetworkKind.label("eth", vpn = true))
        assertEquals("net+vpn", NetworkKind.label("net", vpn = true))
        assertEquals("vpn", NetworkKind.label("vpn", vpn = true))
        assertEquals("vpn?", NetworkKind.label("vpn?", vpn = true))
        assertEquals("offline", NetworkKind.label("offline", vpn = true))
    }
}
