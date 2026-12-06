// LAST_UPDATED: [2026-12-03 Thu 23:22]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

/**
 * A message for a GUI page, shown there as a snackbar. [seq] makes the same text shown twice count as
 * two messages, so both show. With [undo], the page offers Undo for a while.
 */
data class Notice(val text: String, val seq: Long, val undo: (() -> Unit)? = null)

/**
 * The messages of a window of its own (Notes, Todo: [GuiWindow]), as home's view model has its own.
 * Each shows on the window's page ([current]) and is written in the log as an info line, so home has
 * it too: the log is one store for every window.
 */
class Notices(private val logs: LogRepository) {
    private val _current = MutableStateFlow<Notice?>(null)
    private val seq = AtomicLong()

    // The log is a database: written off the main thread, one line at a time so they keep their order.
    // Not the view model's scope: a notice shown as the window closes (onCleared) is still written.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** The last message, for the page's snackbar. */
    val current: StateFlow<Notice?> = _current.asStateFlow()

    /** Shows [text], with Undo when [undo] is given, and writes it in the log. */
    fun show(text: String, undo: (() -> Unit)? = null) {
        _current.value = Notice(text, seq.incrementAndGet(), undo)
        writes.launch { logs.add(LogKind.INFO, text) }
    }
}
