// LAST_UPDATED: [2026-12-22 Tue 22:38]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The plugin whose sheet the Plugins tab ([Screen.SCRIPTS]) opens with: set by `gui plugins <name>` (a tap on the line
 * of `plugin allow <name> files` without a folder runs it), just before the tab opens. The tab takes it ([take]) once
 * it shows the sheet.
 */
object PluginSheetRequest {
    private val _plugin = MutableStateFlow<Long?>(null)

    /** The plugin's id, or null when none is asked for. */
    val plugin: StateFlow<Long?> = _plugin.asStateFlow()

    /** Asks for the sheet of the plugin [id]. The caller opens [Screen.SCRIPTS]. */
    fun ask(id: Long) {
        _plugin.value = id
    }

    /** The tab showed the sheet: it isn't asked for again. */
    fun take() {
        _plugin.value = null
    }
}
