// REVIEWED: no
package com.mtwabpin.kolahal.gesture

import android.content.Context

/** Built-in gesture actions. Any other gesture value runs as a terminal command. */
@android.annotation.SuppressLint("WrongConstant")
object Gestures {
    const val LOCK = "lock"
    const val SHADE = "shade"
    const val QUICK = "quick"
    const val NONE = "none"

    /**
     * What a gesture set to [value] does: a built-in action in lower case, however it is written (a phone's keyboard
     * writes None), [NONE] for an empty value, else the command as it is written.
     */
    fun action(value: String): String {
        val text = value.trim()
        val word = text.lowercase()
        return if (word.isEmpty()) NONE else if (word in BUILT_IN) word else text
    }

    /** Whether a gesture set to [value] does anything. One that doesn't gets no detector, so it holds up no tap. */
    fun isSet(value: String): Boolean = action(value) != NONE

    /** The words that are actions, whatever command or plugin has the name. */
    val BUILT_IN = setOf(LOCK, SHADE, QUICK, NONE)

    /**
     * Pulls down the notification shade. It uses a hidden API that most launchers use.
     * If the system blocks the call, nothing happens.
     */
    fun expandShade(context: Context) {
        runCatching {
            val sbm = context.getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel")
                .invoke(sbm)
        }
    }
}
