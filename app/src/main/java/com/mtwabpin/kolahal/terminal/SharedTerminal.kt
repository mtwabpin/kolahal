// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Activity
import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The one [TerminalViewModel] of the process, which home's window, the pages' window and the plugins'
 * windows share: the same config, scripts, notices, peeks and navigation in all of them.
 *
 * Each window takes it with [of] when it is created and gives it back with [release] when it is
 * destroyed. While one of them is there, the view model lives on; once none is (home stopped being
 * the home app, a test closed its window), it is cleared as an activity's view model would be. So
 * its start (the receivers, the script screens, the first run's tour) runs once, whichever window
 * Android creates first, and a window built again for a configuration change keeps it.
 *
 * Main thread only.
 */
object SharedTerminal {
    private val store = ViewModelStore()

    /** Home's windows that are on screen ([StartedWindows]). */
    internal val homes = StartedWindows()

    /** The windows that hold it now. */
    private val holders: MutableSet<Activity> = Collections.newSetFromMap(IdentityHashMap())

    /** The view model while there is one, for what runs without a window ([RuleRunner]): it is never made for that. */
    internal var current: TerminalViewModel? = null
        private set

    /** The view model, for [activity], which holds it until [release]. */
    fun of(activity: Activity): TerminalViewModel {
        holders += activity
        return model(activity.application).also { current = it }
    }

    /**
     * [activity] is destroyed. When no window holds the view model any more it is cleared, unless
     * the activity is only being built again (a configuration change).
     */
    fun release(activity: Activity) {
        holders -= activity
        if (holders.isEmpty() && !activity.isChangingConfigurations) {
            current = null
            store.clear()
        }
    }

    private fun model(app: Application): TerminalViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TerminalViewModel(app) as T
        }
        return ViewModelProvider(store, factory)[KEY, TerminalViewModel::class.java]
    }

    private const val KEY = "terminal"
}

/**
 * Which windows of one kind are started: home's, or one plugin's ([PluginWindows]). Android can have two of home's for a
 * moment: one opened as an app, from the Play Store or another home screen, and the one the Home button opens once
 * Kolahal is the home app. The first stops only after the second shows, so what runs while home shows (reading the log,
 * the battery, other apps' widgets) ends with the last one.
 *
 * Main thread only.
 */
internal class StartedWindows {
    private val started: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())

    fun start(window: Any) {
        started += window
    }

    /** True when [window] was the last one started: none is on screen any more. */
    fun stop(window: Any): Boolean = started.remove(window) && started.isEmpty()

    /** Whether one is started. */
    val any: Boolean get() = started.isNotEmpty()
}
