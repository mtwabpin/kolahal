// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.net.NetworkCapabilities.TRANSPORT_BLUETOOTH
import android.net.NetworkCapabilities.TRANSPORT_CELLULAR
import android.net.NetworkCapabilities.TRANSPORT_ETHERNET
import android.net.NetworkCapabilities.TRANSPORT_VPN
import android.net.NetworkCapabilities.TRANSPORT_WIFI
import com.mtwabpin.kolahal.sourceFile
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

    /** Some phones with Android 11 refuse a question about the networks, which ended home as it came to the front. */
    @Test
    fun aRefusedQuestionIsNotKnown() {
        assertEquals("not known", NetworkKind.asked("not known") { throw SecurityException("Package android does not belong to 10123") })
        assertEquals("wifi", NetworkKind.asked("not known") { "wifi" })
    }

    /** Nothing else asks Android for a network's capabilities: a question of its own would have no answer for a refusal. */
    @Test
    fun onlyNetworkKindAsksAndroid() {
        val asking = sourceFile("src/main/java/com/mtwabpin/kolahal").walkTopDown()
            .filter { f -> f.extension == "kt" && f.readLines().any { "getNetworkCapabilities(" in it && !it.trimStart().startsWith("*") } }
            .map { it.name }.toList()
        assertEquals(listOf("NetworkKind.kt"), asking)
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
