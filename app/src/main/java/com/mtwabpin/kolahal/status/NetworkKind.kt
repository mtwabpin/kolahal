// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.VisibleForTesting

/**
 * The kind of network, named the same in the header and for scripts (`device.network()`), and whether a VPN is on (`device.vpn()`).
 * Android's `getNetworkCapabilities` is asked only here ([asked]).
 */
object NetworkKind {
    /**
     * Android's answer to [ask], or [unknown] when it refuses: on some phones with Android 11, a question about the networks
     * ends in a SecurityException ("Package android does not belong to …").
     */
    internal fun <T> asked(unknown: T, ask: () -> T): T = runCatching(ask).getOrDefault(unknown)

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
     * Kolahal out. [unknown] when Android doesn't say.
     */
    @Suppress("DEPRECATION")
    fun vpn(context: Context, unknown: Boolean = false): Boolean = asked(unknown) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.allNetworks.any { isVpn(cm.getNetworkCapabilities(it)) }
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

    /** The active network's kind at this moment ([of]), or [unknown] when Android doesn't say. */
    fun now(context: Context, unknown: String = "net"): String = asked(unknown) { of(active(context)) }

    /** Whether the active network is one with internet. True when Android doesn't say: a run that waits for a network then might never come. */
    fun online(context: Context): Boolean =
        asked(true) { active(context)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true }

    /** The active network's capabilities, or null when offline. It throws where Android refuses the question ([asked]): the app asks [now] or [online]. */
    @VisibleForTesting
    internal fun active(context: Context): NetworkCapabilities? {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm.getNetworkCapabilities(cm.activeNetwork)
    }
}
