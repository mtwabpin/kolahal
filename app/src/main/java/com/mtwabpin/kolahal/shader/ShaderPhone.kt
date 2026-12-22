// LAST_UPDATED: [2026-12-22 Tue 21:29]
// REVIEWED: no
package com.mtwabpin.kolahal.shader

import android.animation.ValueAnimator
import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** The phone's state for [ShaderClock]. */
object ShaderPhone {
    fun of(context: Context): ShaderClock.Phone {
        val power = context.getSystemService(PowerManager::class.java)
        val heat = heat(power)
        val battery = context.getSystemService(BatteryManager::class.java)
        return ShaderClock.Phone(
            batterySaver = power?.isPowerSaveMode == true,
            animationsOff = !ValueAnimator.areAnimatorsEnabled(),
            hot = hot(heat),
            charging = battery?.isCharging == true,
            batteryPercent = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                ?.takeIf { it in 0..100 } ?: 100,
            warm = warm(heat),
        )
    }

    /** Android's thermal status (`PowerManager.THERMAL_STATUS_*`); 0, none, before Android 10. */
    fun heat(power: PowerManager?): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) power?.currentThermalStatus ?: 0 else 0

    /**
     * Whether what moves stops at [heat]. Not at `MODERATE`: Android says that is hardly noticed, and some phones are
     * there after a few minutes of use, with a skin of 40 °C.
     */
    fun hot(heat: Int): Boolean = heat >= PowerManager.THERMAL_STATUS_SEVERE

    /** Whether what moves is drawn less often at [heat], so the phone can cool. */
    fun warm(heat: Int): Boolean = heat == PowerManager.THERMAL_STATUS_MODERATE

    /** Whether this is a low-memory phone, such as one with Android Go: it can't give Display over other apps ([ShaderOverApps.phoneGives]). */
    fun lowRam(context: Context): Boolean =
        runCatching { context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true }.getOrDefault(false)
}
