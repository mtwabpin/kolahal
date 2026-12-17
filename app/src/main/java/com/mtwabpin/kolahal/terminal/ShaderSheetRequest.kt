// LAST_UPDATED: [2026-12-17 Thu 21:24]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The shader whose sheet the Shaders tab ([Screen.SHADERS]) opens with: set by `gui shaders <name>` (a tap on the line
 * of `shader set <name> <image>` runs it), just before the tab opens. The tab takes it ([take]) once it shows the sheet.
 */
object ShaderSheetRequest {
    private val _shader = MutableStateFlow<String?>(null)

    /** The shader's name, or null when none is asked for. */
    val shader: StateFlow<String?> = _shader.asStateFlow()

    /** Asks for the sheet of shader [name]. The caller opens [Screen.SHADERS]. */
    fun ask(name: String) {
        _shader.value = name
    }

    /** The tab showed the sheet: it isn't asked for again. */
    fun take() {
        _shader.value = null
    }
}
