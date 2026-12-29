// REVIEWED: no
package com.mtwabpin.kolahal.ui.rules

import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.RulesViewModel
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Rules (`gui when`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was, with an open sheet
 * and what was typed in it.
 */
class RulesActivity : WindowActivity() {
    private val vm: RulesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setWindowContent { RulesScreen(vm, onClose = ::close) }
    }
}
