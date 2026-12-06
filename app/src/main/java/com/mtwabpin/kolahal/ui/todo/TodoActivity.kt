// LAST_UPDATED: [2026-12-02 Wed 14:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import android.os.Bundle
import androidx.activity.viewModels
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Todo (`gui todo`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was.
 */
class TodoActivity : WindowActivity() {
    private val vm: TodoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setWindowContent { TodoScreen(vm, onClose = ::close) }
    }
}
