// LAST_UPDATED: [2026-12-14 Mon 12:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Reminders (`gui reminders`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was.
 */
class RemindersActivity : WindowActivity() {
    private val vm: RemindersViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setWindowContent { RemindersScreen(vm, onClose = ::close) }
    }
}
