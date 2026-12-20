// LAST_UPDATED: [2026-12-20 Sun 09:56]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.notes

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.NotesViewModel
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Notes (`gui notes`) in a window of its own, with a card in Recents ([WindowActivity],
 * [GuiWindows]). Home leaves it open; opening it again shows it as it was, the open note too.
 * - A tap on a `note` line opens that note in its editor ([GuiWindows.EXTRA_NOTE]), the first time
 *   or into the window that is open.
 * - The Notes card's + opens the editor on a new note ([GuiWindows.EXTRA_NEW_NOTE]), as New note does.
 * - What is typed is saved when the window goes to the background, as it is while typing.
 */
class NotesActivity : WindowActivity() {
    private val vm: NotesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from Recents, or built again after Android closed it: the note asked for when
        // the window first opened may not be the one that was open since.
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) openNote(intent)
        setWindowContent { NotesScreen(vm, onClose = ::close) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openNote(intent)
    }

    override fun onPause() {
        super.onPause()
        vm.actions.flush()
    }

    private fun openNote(intent: Intent) {
        if (intent.hasExtra(GuiWindows.EXTRA_NOTE)) vm.actions.openById(intent.getLongExtra(GuiWindows.EXTRA_NOTE, 0))
        else if (intent.getBooleanExtra(GuiWindows.EXTRA_NEW_NOTE, false)) vm.actions.openNew()
    }
}
