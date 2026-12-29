// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import androidx.core.content.ContextCompat

/**
 * Tells of a headset that connects, for the event `headset`: `type` is `wired`, `bluetooth` or `usb`, `device` its name, and
 * `mic` whether it has a microphone.
 * - A wired one comes with Android's broadcast, the others as an audio device ([AudioManager.registerAudioDeviceCallback]),
 *   which needs no permission.
 * - A Bluetooth speaker and a car are the same kind of device as Bluetooth headphones (A2DP), and Android doesn't
 *   say which it is without the Bluetooth permission. So they count as a headset too; `device` tells them apart.
 * - What is connected when it starts to listen is no event.
 */
internal class Headsets(
    private val context: Context,
    private val main: Handler,
    private val connected: (type: String, device: String?, mic: Boolean) -> Unit,
) {
    private val audio = context.getSystemService(AudioManager::class.java)

    /** Used on the main thread only. */
    private val devices = HeadsetDevices()

    fun register() {
        ContextCompat.registerReceiver(context, object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                // A sticky broadcast: registering delivers the current state, which is not a new connection.
                if (isInitialStickyBroadcast) return
                if (intent.getIntExtra("state", 0) != 1) return
                // Android sends this one for a USB headset too, which the callback below tells of.
                val out = runCatching { audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type } }.getOrDefault(emptyList())
                if (AudioDeviceInfo.TYPE_USB_HEADSET in out && out.none { it in WIRED }) return
                connected("wired", intent.getStringExtra("name"), intent.getIntExtra("microphone", 0) == 1)
            }
        }, IntentFilter(AudioManager.ACTION_HEADSET_PLUG), ContextCompat.RECEIVER_NOT_EXPORTED)
        runCatching {
            audio.registerAudioDeviceCallback(object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) {
                    for (d in devices.added(added.map { device(it) })) main.postDelayed({ told(d) }, SETTLE_MS)
                }

                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = devices.removed(removed.map { it.id })
            }, main)
        }
    }

    /** [d] connected [SETTLE_MS] ago: by now its microphone, a device of its own, is there too. */
    private fun told(d: HeadsetDevices.Device) {
        if (!devices.isThere(d.id)) return
        connected(HeadsetDevices.kindOf(d.type) ?: return, d.name.ifBlank { null }, devices.hasMic(d))
    }

    private fun device(d: AudioDeviceInfo) = HeadsetDevices.Device(d.id, d.type, d.productName?.toString().orEmpty(), d.isSink, d.isSource)

    private companion object {
        /** A Bluetooth headset connects in steps: for music, for calls. */
        const val SETTLE_MS = 1_000L

        val WIRED = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_LINE_ANALOG)
    }
}

/**
 * The audio devices that are connected, as Android tells of them, and which new ones are a headset. One headset is several
 * devices, all with its name: one for music, one for calls, its microphone. It counts once. No Android here but its constants.
 */
internal class HeadsetDevices {
    data class Device(val id: Int, val type: Int, val name: String, val plays: Boolean, val records: Boolean)

    /** What is connected, by id. Null before Android's first word, which lists what is there already. */
    private var there: Map<Int, Device>? = null

    /** Android says that [devices] are there now. Returns the headsets that just connected, each once. */
    fun added(devices: List<Device>): List<Device> {
        val before = there
        there = before.orEmpty() + devices.associateBy { it.id }
        if (before == null) return emptyList()
        val known = before.values.filter(::isHeadset).mapTo(HashSet()) { it.name }
        return devices.filter { it.id !in before && isHeadset(it) && it.name !in known }.distinctBy { it.name }
    }

    fun removed(ids: List<Int>) {
        there = there?.minus(ids.toSet())
    }

    fun isThere(id: Int): Boolean = there?.containsKey(id) == true

    /** Whether [device] has a microphone: a device that records has its name. */
    fun hasMic(device: Device): Boolean = there.orEmpty().values.any { it.records && it.name == device.name }

    private fun isHeadset(d: Device) = d.plays && kindOf(d.type) != null

    companion object {
        /** `bluetooth` or `usb` for the [type] of a device that is a headset, or may be one. The part for calls (SCO) isn't asked: it comes with one of these. */
        fun kindOf(type: Int): String? = when (type) {
            // The numbers of newer Androids are harmless on an older one: no device there has them.
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_HEARING_AID -> "bluetooth"
            AudioDeviceInfo.TYPE_USB_HEADSET -> "usb"
            else -> null
        }
    }
}
