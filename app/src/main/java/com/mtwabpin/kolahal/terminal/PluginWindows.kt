// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The plugins' windows: each plugin's page (`page.show`) has a window of its own
 * ([com.mtwabpin.kolahal.ui.PluginPageActivity]), with its own card in Recents, so two plugins' pages can
 * be open side by side. This says which page each window shows and which windows are on screen, by the
 * plugin's name. [PluginPageRuns] fills the pages.
 *
 * Main thread only.
 */
class PluginWindows {
    /** One plugin's window. */
    private class Of {
        val page = mutableStateOf<PluginPageState?>(null)
        val notice = MutableStateFlow<Notice?>(null)

        /** How many times the window was asked to come up ([open]). */
        var opened = 0

        /** The window was asked to come up, and isn't on screen yet. */
        var coming = false

        /** The window while it is on screen. Two for a moment: one closing, and the one opened since. */
        val shown = StartedWindows()
    }

    private val all = HashMap<String, Of>()

    private fun of(script: String): Of = all.getOrPut(script) { Of() }

    /**
     * The page [script]'s window shows, with the plugin's pages under it ([PluginPageState.under]); null while
     * the window is closed.
     */
    fun page(script: String): MutableState<PluginPageState?> = of(script).page

    /**
     * What [script]'s window says in a snackbar: a line that a run of its page wrote, and what Kolahal says while the
     * window is in front.
     */
    fun notice(script: String): StateFlow<Notice?> = of(script).notice.asStateFlow()

    /** Says [notice] in [script]'s window ([notice]). */
    fun say(script: String, notice: Notice) {
        of(script).notice.value = notice
    }

    /** [state]'s plugin shows [state], and its window is to come up. What the window said before is forgotten. */
    fun open(state: PluginPageState) = with(of(state.script)) {
        page.value = state
        notice.value = null
        opened++
        coming = !shown.any
    }

    /** How many times [script]'s window was asked to come up. A window keeps the number it opened with, for [closed]. */
    fun opened(script: String): Int = of(script).opened

    /** Whether [script]'s window is on screen, alone or beside another one, or on its way there. */
    fun shows(script: String): Boolean = all[script]?.let { it.shown.any || it.coming } == true

    /** Whether a plugin's window is on screen. */
    val onScreen: Boolean get() = all.values.any { it.shown.any }

    /** [script]'s [window] came on screen ([on]), or left it. */
    fun started(script: String, window: Any, on: Boolean) = with(of(script)) {
        if (on) {
            coming = false
            shown.start(window)
        } else shown.stop(window)
    }

    /** Home came to the front: a window that was asked to come up and didn't (Android refused it) isn't on its way any more. */
    fun homeInFront() = all.values.forEach { it.coming = false }

    /**
     * [script]'s window that opened as number [opening] ([opened]) is closed for good: its page goes. A window
     * reports this late, once it is gone. False when the page was opened again meanwhile: it is the next window's.
     */
    fun closed(script: String, opening: Int): Boolean {
        val of = of(script)
        if (of.opened != opening) return false
        of.page.value = null
        of.notice.value = null
        of.coming = false
        return true
    }
}
