// LAST_UPDATED: [2026-12-24 Thu 13:44]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * A message for a GUI page, shown there as a snackbar. [seq] makes the same text shown twice count as
 * two messages, so both show. With [undo], the page offers Undo for a while.
 *
 * It shows once. The view model that holds it outlives the screen (a rotation, a theme change), so the
 * page marks it [done] once its snackbar has gone (timed out, dismissed or its Undo taken), and a
 * screen built again from the same view model shows nothing old. One still showing when the screen
 * goes isn't done, so the new screen shows it again, in full.
 */
data class Notice(val text: String, val seq: Long, val undo: (() -> Unit)? = null) {
    private val finished = AtomicBoolean()

    /** Whether a page has shown it to the end. */
    val done: Boolean get() = finished.get()

    /** Marks it shown to the end. True the first time only, so only one page acts on its Undo. */
    fun markDone(): Boolean = finished.compareAndSet(false, true)
}

/**
 * The messages of a window of its own (Notes, Todo: [GuiWindow]), as home's view model has its own.
 * Each shows on the window's page ([current]) and is written in the log as an info line, so home has
 * it too: the log is one store for every window. One that is only for the page is not ([show] with
 * `log` false): the Todo window's "Marked done", which would fill the log at every tick.
 */
class Notices(context: Context) {
    private val app = context.applicationContext
    private val logs = LogRepository.get(app)
    private val _current = MutableStateFlow<Notice?>(null)
    private val seq = AtomicLong()

    // The log is a database: written off the main thread, one line at a time so they keep their order.
    // Not the view model's scope: a notice shown as the window closes (onCleared) is still written.
    private val writes = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    /** The last message, for the page's snackbar. */
    val current: StateFlow<Notice?> = _current.asStateFlow()

    /** Shows [text], with Undo when [undo] is given, and writes it in the log, with [ctx], unless [log] is false. */
    fun show(text: String, undo: (() -> Unit)? = null, log: Boolean = true, ctx: LogContext = LogContext.EMPTY) {
        _current.value = Notice(text, seq.incrementAndGet(), undo)
        if (log) writes.launch { Quietly.storing(app, "Logging a message") { logs.add(LogKind.INFO, text, ctx = ctx) } }
    }
}
