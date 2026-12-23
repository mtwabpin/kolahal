// LAST_UPDATED: [2026-12-23 Wed 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** The kind of network, named the same in the header and for scripts (`device.network()`), and whether a VPN is on (`device.vpn()`). */
object NetworkKind {
    /**
     * The kind of a network: "wifi", "cell", "eth", "vpn" or "net" (any other); "offline" without one.
     * A VPN's network has the transports of the connection under it too, and is named by that one. It is
     * "vpn" only when Android doesn't say what is under it.
     */
    fun of(caps: NetworkCapabilities?): String = if (caps == null) "offline" else of(caps::hasTransport)

    /** The kind of a network with the transports [has] says it has. */
    internal fun of(has: (Int) -> Boolean): String = when {
        has(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
        has(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cell"
        has(NetworkCapabilities.TRANSPORT_ETHERNET) -> "eth"
        has(NetworkCapabilities.TRANSPORT_VPN) -> "vpn"
        else -> "net"
    }

    /**
     * Whether a VPN is on: any network is one, so also a VPN that leaves Kolahal out, or one of another
     * profile. The active network alone would miss those. getAllNetworks is deprecated for a callback,
     * but only it answers at once, and before Android 12 a callback isn't told of a VPN that leaves
     * Kolahal out.
     */
    @Suppress("DEPRECATION")
    fun vpn(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.allNetworks.any { isVpn(cm.getNetworkCapabilities(it)) }
    }

    fun isVpn(caps: NetworkCapabilities?): Boolean = caps?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true

    /**
     * [network], as [Status.network] names it, with the VPN: "wifi+vpn", "cell+vpn?". "vpn" stays as it
     * is, and so does "offline": nothing goes through a VPN then.
     */
    fun label(network: String, vpn: Boolean): String {
        val kind = network.removeSuffix("?")
        if (!vpn || kind == "vpn" || kind == "offline") return network
        return kind + PLUS_VPN + network.removePrefix(kind)
    }

    /** What [label] puts after the kind while a VPN is on. */
    const val PLUS_VPN = "+vpn"

    /** Whether Android found the network reaches the internet. The header marks one that doesn't with "?". */
    fun validated(caps: NetworkCapabilities?): Boolean =
        caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true

    /** The active network's capabilities, or null when offline. */
    fun active(context: Context): NetworkCapabilities? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)
    }
}
