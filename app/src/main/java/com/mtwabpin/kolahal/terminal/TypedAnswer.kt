// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.takeWhole
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What a screen reader says when a typed command answers: the first line of the answer ([said]). The answer's lines are
 * known by the command line they carry ([LogContext.FROM]), so a notification, a timer or a plugin that runs by itself is
 * never said. Only the command typed last is waited for, and a line that changes later isn't said again.
 *
 * The view model tells it of each typed command ([ran]) and of the lines the log shows ([look]).
 */
class TypedAnswer {
    private val _said = MutableStateFlow("")

    /** The first line of the answer to the command typed last; empty until it comes. */
    val said: StateFlow<String> = _said.asStateFlow()

    /** The id of the command line whose answer hasn't come yet. */
    private var waiting: Long? = null
    private var last = ""

    /**
     * A typed command starts. [id] is its line in the log, or null when it isn't logged (`fresh`, a line with a secret):
     * its answer can't be told from other lines then, so nothing is said.
     */
    @Synchronized
    fun ran(id: Long?) {
        waiting = id
        _said.value = ""
    }

    /** Looks for the answer in [lines], the lines the log shows, oldest first. */
    @Synchronized
    fun look(lines: List<LogEntry>) {
        val command = waiting ?: return
        val from = command.toString()
        val first = lines.subList(lines.indexOfLast { it.id <= command } + 1, lines.size).firstNotNullOfOrNull { e ->
            if (e.kind == LogKind.COMMAND || e.ctx.values[LogContext.FROM] != from) null else firstLineOf(e)
        } ?: return
        waiting = null
        // A screen reader says only what changed. The same answer again ends with a space, which makes it another text.
        last = if (first == last) "$first " else first
        _said.value = last
    }

    private companion object {
        /** More than this isn't said: the line itself is in the log. */
        const val MAX = 200

        /** The first line of [e] with words in it, as a screen reader hears the row ([spoken]). Null for a line of only a picture. */
        fun firstLineOf(e: LogEntry): String? =
            lineModel(
                LogRow.Entry(e, dimmed = false, gutter = Gutter.COMMAND, showSource = false),
                LineOptions(TimeMode.OFF, foldLines = 0),
            ).spoken(null).lineSequence().map(String::trim).firstOrNull(String::isNotEmpty)?.takeWhole(MAX)
    }
}
