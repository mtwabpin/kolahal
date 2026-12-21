// LAST_UPDATED: [2026-12-21 Mon 20:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Todo (`gui todo`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was,
 * the open todo's page too.
 * - `gui todo <id>` and a tap on a todo's words on the widgets page's Todos card open that todo's
 *   page ([GuiWindows.EXTRA_TODO]), the first time or in the window that is open.
 * - An empty Todos card's Add todo opens the list with its composer ready to type ([GuiWindows.EXTRA_COMPOSE]).
 * - Back on a todo's page goes to the list; Back on the list closes the window.
 */
class TodoActivity : WindowActivity() {
    private val vm: TodoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from Recents, or built again after Android closed it: the todo asked for when
        // the window first opened may not be the one that was open since.
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) openTodo(intent)
        setWindowContent { TodoScreen(vm, onClose = ::close) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openTodo(intent)
    }

    private fun openTodo(intent: Intent) {
        if (intent.hasExtra(GuiWindows.EXTRA_TODO)) vm.openTodo(intent.getLongExtra(GuiWindows.EXTRA_TODO, 0))
        else if (intent.getBooleanExtra(GuiWindows.EXTRA_COMPOSE, false)) vm.compose()
    }
}
