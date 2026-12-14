// LAST_UPDATED: [2026-12-14 Mon 12:41]
// REVIEWED: no
package com.mtwabpin.kolahal

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import org.junit.rules.ExternalResource

/**
 * View models a test makes, cleared after it as an activity's are. Left alive, each one goes on
 * listening through every later test: it runs the commands scripts send, reads the log again at
 * every line, and an Undo it offered deletes lines seconds later.
 */
class TestViewModels : ExternalResource() {
    private val store = ViewModelStore()
    private var made = 0

    /**
     * A new [TerminalViewModel], cleared after the test; made on the main thread, as the activity makes it.
     * It is not a first start ([notFirstStart]) unless [firstStart]: then the test decides, with the
     * `intro_shown` flag and the log, as the view model does.
     */
    fun terminal(app: Application, firstStart: Boolean = false): TerminalViewModel {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            lateinit var vm: TerminalViewModel
            InstrumentationRegistry.getInstrumentation().runOnMainSync { vm = terminal(app, firstStart) }
            return vm
        }
        if (!firstStart) notFirstStart(app)
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TerminalViewModel(app, SavedStateHandle()) as T
        }
        return ViewModelProvider(store, factory)["vm${made++}", TerminalViewModel::class.java]
    }

    /** A new view model of the Notes window, cleared after the test. */
    fun notes(app: Application) = of { com.mtwabpin.kolahal.terminal.NotesViewModel(app) }

    /** The same, for the Todo window. */
    fun todo(app: Application) = of { com.mtwabpin.kolahal.terminal.TodoViewModel(app) }

    /** The same, for the Reminders window. */
    fun reminders(app: Application) = of { com.mtwabpin.kolahal.terminal.RemindersViewModel(app) }

    /** The same, for a script editor's window. */
    fun scriptEditor(app: Application) = of { com.mtwabpin.kolahal.terminal.ScriptEditorViewModel(app) }

    /** The same, for a shader editor's window. */
    fun shaderEditor(app: Application) = of { com.mtwabpin.kolahal.terminal.ShaderEditorViewModel(app) }

    /** A view model [make] makes, on the main thread, kept in the store so it is cleared after the test. */
    private inline fun <reified T : ViewModel> of(crossinline make: () -> T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: Class<V>): V = make() as V
        }
        lateinit var vm: T
        // From a test thread, or on the main thread already (a screen of the test making one).
        val get = { vm = ViewModelProvider(store, factory)["vm${made++}", T::class.java] }
        if (Looper.myLooper() == Looper.getMainLooper()) get() else InstrumentationRegistry.getInstrumentation().runOnMainSync { get() }
        return vm
    }

    override fun after() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { store.clear() }
    }
}

/**
 * Marks the tour as shown, so home's next start is not a first start. A first start logs the
 * welcome, opens the tour over home and installs the starting scripts
 * ([com.mtwabpin.kolahal.script.ScriptLibrary.installStartingScripts]): a script that every later
 * test would find, running on every charger event. Each test that starts home calls this first,
 * through [TestViewModels.terminal] or before it starts [MainActivity].
 */
fun notFirstStart(context: Context) {
    Stores.LAUNCHER.open(context).edit().putBoolean("intro_shown", true).commit()
}
