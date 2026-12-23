// LAST_UPDATED: [2026-12-24 Thu 11:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Reminders (`gui reminders`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was.
 * An empty Reminders card's Add reminder opens it with its composer ready to type
 * ([GuiWindows.EXTRA_COMPOSE]), and a tap on a reminder in the agenda opens it with that reminder's
 * Edit ([GuiWindows.EXTRA_REMINDER]), the first time or in the window that is open.
 */
class RemindersActivity : WindowActivity() {
    private val vm: RemindersViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from Recents, or built again after Android closed it: the ask was for the first opening.
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) ask(intent)
        setWindowContent { RemindersScreen(vm, onClose = ::close) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        ask(intent)
    }

    private fun ask(intent: Intent) {
        if (intent.hasExtra(GuiWindows.EXTRA_REMINDER)) vm.edit(intent.getLongExtra(GuiWindows.EXTRA_REMINDER, 0))
        else if (intent.getBooleanExtra(GuiWindows.EXTRA_COMPOSE, false)) vm.compose()
    }
}
