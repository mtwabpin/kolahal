// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.media.AudioDeviceInfo
import com.mtwabpin.kolahal.script.HeadsetDevices.Device
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which audio devices are a headset that just connected ([HeadsetDevices]). */
class HeadsetDevicesTest {
    private val speaker = Device(1, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, "Phone", plays = true, records = false)
    private val music = Device(2, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, "Buds", plays = true, records = false)
    private val calls = Device(3, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "Buds", plays = true, records = false)
    private val mic = Device(4, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, "Buds", plays = false, records = true)

    @Test
    fun whatIsThereAtTheStartIsNoEvent() {
        val devices = HeadsetDevices()
        assertEquals(emptyList<Device>(), devices.added(listOf(speaker, music)))
        assertEquals(emptyList<Device>(), devices.added(listOf(calls)))
        devices.removed(listOf(2, 3))
        assertEquals(listOf(music), devices.added(listOf(music)))
    }

    /** Its parts for music and calls come one after the other: one headset. */
    @Test
    fun oneHeadsetCountsOnce() {
        val devices = HeadsetDevices()
        devices.added(listOf(speaker))
        assertEquals(listOf(music), devices.added(listOf(music, calls)))
        assertFalse(devices.hasMic(music))
        assertEquals(emptyList<Device>(), devices.added(listOf(mic)))
        assertTrue(devices.hasMic(music))
        assertEquals("another one", listOf("Other"), devices.added(listOf(music.copy(id = 9, name = "Other"))).map { it.name })
    }

    @Test
    fun itsKind() {
        assertEquals("bluetooth", HeadsetDevices.kindOf(AudioDeviceInfo.TYPE_BLE_HEADSET))
        assertEquals("usb", HeadsetDevices.kindOf(AudioDeviceInfo.TYPE_USB_HEADSET))
        assertEquals("told of by the broadcast", null, HeadsetDevices.kindOf(AudioDeviceInfo.TYPE_WIRED_HEADSET))
    }
}
