// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Make pictures of a plugin ([com.mtwabpin.kolahal.ui.pictures.MakePicturesHost]), which its row in the plugin's sheet and `plugin pictures <name>`
 * open: a sheet over whatever the window in front shows, in either style, as [InstallAsks] has its question.
 */
object PictureAsks {
    /** The plugin whose pictures are made, by its name. Each opening is one of its own. */
    class Ask(val plugin: String)

    private val _ask = MutableStateFlow<Ask?>(null)
    val ask: StateFlow<Ask?> = _ask.asStateFlow()

    /** Opens the sheet for the plugin [name]. */
    fun show(name: String) {
        _ask.value = Ask(name)
    }

    /** The sheet of [ask] closed. */
    fun closed(ask: Ask) {
        _ask.compareAndSet(ask, null)
    }

    /** Closes it, as when the windows are gone. */
    fun clear() {
        _ask.value = null
    }
}
