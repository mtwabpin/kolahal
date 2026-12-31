// REVIEWED: no
package com.mtwabpin.kolahal.control

import android.app.ActivityManager
import android.app.ActivityManager.RunningAppProcessInfo
import android.os.Build

/**
 * Whether Android did what `volume` and `ring` asked. Since Android 17, an app changes the volume and the ringer only
 * while one of its windows is on screen. Otherwise nothing changes, and Android reports no error, so what is read back
 * is compared with what was asked.
 */
object SoundChange {
    /** The first Android version that leaves the sound as it is for an app that isn't on screen. */
    private const val SINCE = 37

    /** The media volume as Android has it: its [step], which is 0 while it is [muted]. */
    data class Volume(val step: Int, val muted: Boolean)

    /**
     * Whether [level] asked for another volume than [was], on a scale of 0..[max] steps, and [now] is still the same.
     * In steps, as a phone with few of them rounds the percent. A volume that changed to something else isn't ignored.
     */
    fun ignored(level: ControlArgs.Level, was: Volume, now: Volume, max: Int): Boolean = now == was && when (level) {
        is ControlArgs.Level.Percent -> ControlArgs.toSteps(level.pct, max) != was.step
        is ControlArgs.Level.By -> ControlArgs.changed(was.step, level.pct, max) != was.step
        ControlArgs.Level.Up -> was.muted || was.step < max
        ControlArgs.Level.Down -> was.step > 0
        ControlArgs.Level.Mute -> !was.muted
        ControlArgs.Level.Unmute -> was.muted
        ControlArgs.Level.Auto -> false
    }

    /** Whether Android leaves the sound as it is for Kolahal at this moment: none of its windows is on screen, on Android 17 or newer. */
    fun needsScreen(): Boolean {
        if (Build.VERSION.SDK_INT < SINCE) return false
        val own = RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        // A run in the foreground (a service) counts less than a window, and doesn't give Kolahal the sound.
        return own.importance > RunningAppProcessInfo.IMPORTANCE_FOREGROUND
    }

    /** What the log says of a change that was ignored: [still] is what it is, "The volume is still 40%". */
    fun said(still: String): String = "$still\nSince Android 17, an app can change it only while it is on screen"
}
