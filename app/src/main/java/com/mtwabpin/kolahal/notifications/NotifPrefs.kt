// LAST_UPDATED: [2026-12-25 Fri 00:53]
// REVIEWED: no
package com.mtwabpin.kolahal.notifications

import android.content.Context
import androidx.core.content.edit
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Singleton
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.readOrNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Notification feed settings. Each app's notifications go to the terminal log unless the app is muted.
 * When [logToTerminal] is false, no app is logged. The in-memory feed still works.
 */
class NotifPrefs private constructor(context: Context) {
    private val prefs = Stores.NOTIF_PREFS.open(context)

    private val _muted = MutableStateFlow(prefs.readOrNull { getStringSet(KEY_MUTED, null) }.orEmpty().toSet())
    val muted: StateFlow<Set<String>> = _muted.asStateFlow()

    var logToTerminal: Boolean
        get() = prefs.readOrNull { getBoolean(KEY_LOG, true) } ?: true
        set(value) = prefs.edit { putBoolean(KEY_LOG, value) }

    /**
     * The apps muted for a while ([muteUntil]), and when each mute ends, in milliseconds. One that has ended stays here until
     * another changes: nothing has to run at its end, so it ends on time with Kolahal closed, and after a restart.
     */
    @Volatile
    private var until: Map<String, Long> =
        prefs.readOrNull { getStringSet(KEY_UNTIL, null) }.orEmpty().mapNotNull(::readUntil).toMap()

    fun isMuted(pkg: String): Boolean = pkg in _muted.value || pkg in mutedUntil()

    /** The apps muted for a while at [now], and when each mute ends. None without Lab's switch ([Lab.Feature.MUTE_FOR]). */
    fun mutedUntil(now: Long = System.currentTimeMillis()): Map<String, Long> =
        if (Lab.has(Lab.Feature.MUTE_FOR)) until.filterValues { it > now } else emptyMap()

    fun mute(pkg: String) {
        setMuted(_muted.value + pkg)
        setUntil(pkg, null)
    }

    /** Mutes [pkg] until [end], in milliseconds. One muted for good is muted until then instead. */
    fun muteUntil(pkg: String, end: Long) {
        setUntil(pkg, end)
        if (pkg in _muted.value) setMuted(_muted.value - pkg)
    }

    fun unmute(pkg: String) {
        setMuted(_muted.value - pkg)
        setUntil(pkg, null)
    }

    private fun setUntil(pkg: String, end: Long?) = synchronized(this) {
        if (end == null && pkg !in until) return@synchronized
        val now = System.currentTimeMillis()
        val next = until.filterValues { it > now } - pkg + listOfNotNull(end?.let { pkg to it })
        until = next
        prefs.edit { if (next.isEmpty()) remove(KEY_UNTIL) else putStringSet(KEY_UNTIL, next.map { (p, at) -> "$at $p" }.toSet()) }
    }

    /** True when a notification from [pkg] should become a terminal line. */
    fun shouldLog(pkg: String): Boolean = logToTerminal && !isMuted(pkg)

    private fun setMuted(set: Set<String>) {
        _muted.value = set
        prefs.edit { putStringSet(KEY_MUTED, set) }
    }

    companion object : Singleton<NotifPrefs>(::NotifPrefs, mainOnly = true) {
        private const val KEY_LOG = "log_to_terminal"
        private const val KEY_MUTED = "muted"

        /** The apps muted for a while, each as `<when it ends, in milliseconds> <package>`. Not there while there is none. */
        private const val KEY_UNTIL = "muted_until"

        /** An app and the end of its mute from a line of [KEY_UNTIL]. */
        private fun readUntil(line: String): Pair<String, Long>? =
            line.substringBefore(' ').toLongOrNull()?.let { line.substringAfter(' ') to it }
    }
}
