// LAST_UPDATED: [2026-12-23 Wed 13:59]
// REVIEWED: no
package com.mtwabpin.kolahal.status

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.JsEngine
import com.mtwabpin.kolahal.script.LuaEngine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeNotNull
import org.junit.Test

/**
 * A real VPN, as this device has it: run by hand with `-e vpn on` or `-e vpn off`, for what is true of the
 * device now. It only reads, and is skipped without the argument: the emulator has no VPN.
 */
class VpnOnDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun host() = HostApi(context, "test", scriptId = null, notifyEnabled = false)

    @Test
    fun aVpnIsSeenEverywhere() {
        val asked = InstrumentationRegistry.getArguments().getString("vpn")
        assumeNotNull(asked)
        val on = asked == "on"
        val active = NetworkKind.active(context)
        val status = runBlocking {
            withTimeoutOrNull(5_000) { DeviceStatus.get(context).status.first { it.vpn == on && it.network != "offline" } }
        } ?: DeviceStatus.get(context).status.value
        val lua = runBlocking { LuaEngine().run("device.network() .. ' ' .. tostring(device.vpn())", "t", host(), 5_000, true) }
        val js = runBlocking { JsEngine().run("device.network() + ' ' + String(device.vpn())", "t", host(), 5_000, true) }
        instrumentation.sendStatus(0, Bundle().apply {
            putString("said", "own connection is a VPN: ${NetworkKind.isVpn(active)}; kind: ${NetworkKind.of(active)}; " +
                "a VPN is on: ${NetworkKind.vpn(context)}; header: ${NetworkKind.label(status.network, status.vpn)}; Lua: $lua; JS: $js")
        })
        assertEquals("asked now", on, NetworkKind.vpn(context))
        assertEquals("the header's, which a callback fills", on, status.vpn)
        assertEquals("${NetworkKind.of(active)} $on", lua)
        assertEquals("${NetworkKind.of(active)} $on", js)
    }
}
