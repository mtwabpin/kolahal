// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.BatteryManager
import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import com.mtwabpin.kolahal.data.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class Status(
    val batteryPct: Int? = null,
    val charging: Boolean = false,
    /** The connection's kind ([NetworkKind.of]), with "?" after it when Android found no internet. */
    val network: String = "offline",
    /** Whether a VPN is on. [NetworkKind.label] names both. */
    val vpn: Boolean = false,
    /** Epoch millis of the next alarm clock, if any. */
    val nextAlarm: Long? = null,
)

/** Battery, connectivity and next-alarm state for the header. */
class DeviceStatus private constructor(private val context: Context) {
    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status.asStateFlow()
    private var started = false

    fun start() {
        if (started) return
        started = true

        // Read the current level once, without listening. Home listens only while it is on screen
        // (watchBattery). So when the process starts in the background (a feed fetch, a reminder),
        // battery changes don't wake it.
        ContextCompat.registerReceiver(
            context,
            null,
            IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )?.let(::onBattery)

        ContextCompat.registerReceiver(
            context,
            object : BroadcastReceiver() {
                override fun onReceive(c: Context, intent: Intent) = refreshAlarm()
            },
            IntentFilter(AlarmManager.ACTION_NEXT_ALARM_CLOCK_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        refreshAlarm()

        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                // Named as scripts name it (NetworkKind); "?" marks a network without internet.
                val type = NetworkKind.of(caps)
                _status.update { it.copy(network = if (NetworkKind.validated(caps)) type else "$type?") }
                if (!VPN_CALLBACK) refreshVpn(NetworkKind.isVpn(caps))
            }

            override fun onLost(network: Network) {
                _status.update { it.copy(network = "offline") }
                if (!VPN_CALLBACK) refreshVpn()
            }
        })
        if (VPN_CALLBACK) watchVpn(cm)
    }

    /**
     * Follows every VPN, also one that leaves Kolahal out: the default network doesn't change with that
     * one. Before Android 12 no callback tells of it, so [homeShown] looks.
     */
    @RequiresApi(Build.VERSION_CODES.S)
    private fun watchVpn(cm: ConnectivityManager) {
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_VPN)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .setIncludeOtherUidNetworks(true)
            .build()
        cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
            private val on = HashSet<Network>()

            override fun onAvailable(network: Network) {
                on += network
                _status.update { it.copy(vpn = true) }
            }

            override fun onLost(network: Network) {
                on -= network
                _status.update { it.copy(vpn = on.isNotEmpty()) }
            }
        })
    }

    /** [active]: whether the active network is known to be a VPN. [unknown]: what counts when Android doesn't say whether one is on. */
    private fun refreshVpn(active: Boolean = false, unknown: Boolean = false) {
        val on = active || NetworkKind.vpn(context, unknown)
        _status.update { it.copy(vpn = on) }
    }

    /** Home is on screen again: before Android 12, a VPN that leaves Kolahal out may have gone on or off. */
    fun homeShown() {
        if (!VPN_CALLBACK) refreshVpn(unknown = _status.value.vpn)
    }

    private val battery = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) = onBattery(intent)
    }
    private var batteryOn = false

    /**
     * The battery broadcast comes on every change of level, voltage or temperature. This is frequent
     * while charging, so we listen only while home is on screen. When home returns, the sticky value
     * brings the state up to date.
     */
    fun watchBattery(on: Boolean) {
        if (on == batteryOn) return
        batteryOn = on
        if (on) {
            ContextCompat.registerReceiver(
                context,
                battery,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )?.let(::onBattery)
        } else {
            runCatching { context.unregisterReceiver(battery) }
        }
    }

    private fun onBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else null
        _status.update { it.copy(batteryPct = pct, charging = plugged) }
    }

    fun refreshAlarm() {
        val am = context.getSystemService(AlarmManager::class.java)
        _status.update { it.copy(nextAlarm = am.nextAlarmClock?.triggerTime) }
    }

    companion object : Singleton<DeviceStatus>(::DeviceStatus) {
        /** Android 12 and newer tell a callback of VPNs that leave Kolahal out. */
        @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.S)
        private val VPN_CALLBACK = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    }
}
