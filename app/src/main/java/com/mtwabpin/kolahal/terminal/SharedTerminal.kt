// LAST_UPDATED: [2026-12-11 Fri 01:27]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.app.Activity
import android.app.Application
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import java.util.Collections
import java.util.IdentityHashMap

/**
 * The one [TerminalViewModel] of the process, which home's window and the pages' window share: the
 * same config, scripts, notices, peeks and navigation in both.
 *
 * Each window takes it with [of] when it is created and gives it back with [release] when it is
 * destroyed. While either is there, the view model lives on; once neither is (home stopped being
 * the home app, a test closed its window), it is cleared as an activity's view model would be. So
 * its start (the receivers, the script screens, the first run's tour) runs once, whichever window
 * Android creates first, and a window built again for a configuration change keeps it.
 *
 * Main thread only.
 */
object SharedTerminal {
    private val store = ViewModelStore()

    /** The windows that hold it now. */
    private val holders: MutableSet<Activity> = Collections.newSetFromMap(IdentityHashMap())

    /** The view model, for [activity], which holds it until [release]. */
    fun of(activity: Activity): TerminalViewModel {
        holders += activity
        return model(activity.application)
    }

    /**
     * [activity] is destroyed. When no window holds the view model any more it is cleared, unless
     * the activity is only being built again (a configuration change).
     */
    fun release(activity: Activity) {
        holders -= activity
        if (holders.isEmpty() && !activity.isChangingConfigurations) store.clear()
    }

    /** The view model a window holds, or null while none does. For tests. */
    fun current(app: Application): TerminalViewModel? = if (holders.isEmpty()) null else model(app)

    private fun model(app: Application): TerminalViewModel {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = TerminalViewModel(app, SavedStateHandle()) as T
        }
        return ViewModelProvider(store, factory)[KEY, TerminalViewModel::class.java]
    }

    private const val KEY = "terminal"
}
