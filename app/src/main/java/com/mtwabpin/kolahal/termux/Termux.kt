// LAST_UPDATED: [2026-12-21 Mon 13:48]
// REVIEWED: no
package com.mtwabpin.kolahal.termux

import com.mtwabpin.kolahal.data.StyledText

/**
 * Termux's RUN_COMMAND intent, as plain Kotlin: what Kolahal sends to run a line in Termux, and how it
 * reads Termux's answer. [TermuxRunner] sends it; the `t` command and the plugins' `termux.run` use it.
 *
 * Termux runs a command from another app only when:
 * - Termux is installed, from F-Droid or GitHub (package [PACKAGE]);
 * - the user allowed Kolahal its permission [PERMISSION] ("Run commands in Termux environment");
 * - the user set `allow-external-apps=true` in `~/.termux/termux.properties`. Without it, Termux answers
 *   with an error that names the property ([Outcome.Refused]).
 *
 * The names are Termux's own (TermuxConstants in termux-app): https://github.com/termux/termux-app/wiki/RUN_COMMAND-Intent
 */
object Termux {
    const val PACKAGE = "com.termux"
    const val SERVICE = "com.termux.app.RunCommandService"
    const val PERMISSION = "com.termux.permission.RUN_COMMAND"
    const val ACTION = "com.termux.RUN_COMMAND"

    const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
    const val EXTRA_ARGUMENTS = "com.termux.RUN_COMMAND_ARGUMENTS"
    const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    const val EXTRA_SESSION_ACTION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    const val EXTRA_COMMAND_LABEL = "com.termux.RUN_COMMAND_COMMAND_LABEL"
    const val EXTRA_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

    /** Termux's shell and home folder. A line runs as `bash -lc <line>`, so your profile and aliases count. */
    const val BASH = "/data/data/com.termux/files/usr/bin/bash"
    const val HOME = "/data/data/com.termux/files/home"

    /** The session action that opens Termux on the new session (Termux's VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY). */
    const val SESSION_SWITCH_AND_OPEN = "0"

    /** The bundle in the intent Termux sends back, and its keys. */
    const val RESULT = "result"
    const val STDOUT = "stdout"
    const val STDERR = "stderr"
    const val STDOUT_ORIGINAL_LENGTH = "stdout_original_length"
    const val STDERR_ORIGINAL_LENGTH = "stderr_original_length"
    const val EXIT_CODE = "exitCode"
    const val ERR = "err"
    const val ERRMSG = "errmsg"

    /** [ERR] when Termux had no error of its own (Android's Activity.RESULT_OK). */
    const val NO_ERROR = -1

    /** The property Termux names in its error when it doesn't take commands from other apps. */
    const val ALLOW_EXTERNAL_APPS = "allow-external-apps"

    /** How long `t` waits for a command's output. */
    const val WAIT_MS = 60_000L

    /** How long a plugin's `termux.run` waits when it doesn't say. */
    const val PLUGIN_WAIT_MS = 30_000L

    /** How long `t open` waits for Termux to refuse before it opens Termux. */
    const val OPEN_WAIT_MS = 1_500L

    /** What the log shows of one stream, at most: the end of it, as Termux keeps the end when it cuts. */
    const val MAX_SHOWN = 32_000

    /** What to send for [line]: in the background ([open] false, the output comes back) or in a Termux session that opens. */
    data class Request(
        val path: String,
        val arguments: List<String>,
        val workdir: String,
        val background: Boolean,
        val label: String,
    )

    fun request(line: String, open: Boolean = false): Request =
        Request(BASH, listOf("-lc", line), HOME, background = !open, label = "Kolahal: $line")

    /**
     * The extras of the intent for [request], by name, without the pending intent the answer comes back by.
     * Open, it asks Termux to switch to the new session and come to the front.
     */
    fun extras(request: Request): Map<String, Any> = buildMap {
        put(EXTRA_PATH, request.path)
        put(EXTRA_ARGUMENTS, request.arguments.toTypedArray())
        put(EXTRA_WORKDIR, request.workdir)
        put(EXTRA_BACKGROUND, request.background)
        put(EXTRA_COMMAND_LABEL, request.label)
        if (!request.background) put(EXTRA_SESSION_ACTION, SESSION_SWITCH_AND_OPEN)
    }

    /** How a run in Termux ended. */
    sealed interface Outcome {
        /**
         * Termux ran it. [code] is the exit code (null when Termux gave none). [stdoutLength] and
         * [stderrLength] are the streams' lengths before Termux cut them, when it did.
         */
        data class Done(
            val stdout: String,
            val stderr: String,
            val code: Int?,
            val stdoutLength: Int? = null,
            val stderrLength: Int? = null,
        ) : Outcome {
            /** Termux sent only the end of a stream. */
            val cut: Boolean
                get() = (stdoutLength ?: 0) > stdout.length || (stderrLength ?: 0) > stderr.length
        }

        /** Termux isn't installed. */
        data object NotInstalled : Outcome

        /** The Termux installed doesn't define [PERMISSION], so it takes no commands from other apps. */
        data object NoCommands : Outcome

        /** Kolahal doesn't have [PERMISSION]. */
        data object NoPermission : Outcome

        /** `allow-external-apps` is off in Termux. */
        data object Refused : Outcome

        /** Termux had an error of its own ([ERR]): [message] is its first line. */
        data class Failed(val message: String) : Outcome

        /** Termux didn't answer within [ms]. */
        data class NoAnswer(val ms: Long) : Outcome

        /** Android didn't start Termux's service: [reason] says why. */
        data class NotStarted(val reason: String) : Outcome

        /** `t open`: Termux took the line and opens a session for it. */
        data object Opened : Outcome
    }

    /**
     * Termux's answer ([RESULT]'s values by key) as an [Outcome]. An error that names
     * [ALLOW_EXTERNAL_APPS] is [Outcome.Refused]; any other error is [Outcome.Failed].
     */
    fun outcome(result: Map<String, Any?>?): Outcome {
        if (result == null) return Outcome.Failed("Termux sent no result")
        val err = (result[ERR] as? Number)?.toInt() ?: NO_ERROR
        val errmsg = (result[ERRMSG] as? String).orEmpty()
        if (err != NO_ERROR) {
            if (ALLOW_EXTERNAL_APPS in errmsg) return Outcome.Refused
            val first = errmsg.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
            return Outcome.Failed(first ?: "Termux couldn't run it (error $err)")
        }
        return Outcome.Done(
            stdout = (result[STDOUT] as? String).orEmpty(),
            stderr = (result[STDERR] as? String).orEmpty(),
            code = (result[EXIT_CODE] as? Number)?.toInt(),
            stdoutLength = length(result[STDOUT_ORIGINAL_LENGTH]),
            stderrLength = length(result[STDERR_ORIGINAL_LENGTH]),
        )
    }

    /** An original length: Termux sends it as text. */
    private fun length(value: Any?): Int? = when (value) {
        is Number -> value.toInt()
        is String -> value.trim().toIntOrNull()
        else -> null
    }

    private val CSI = Regex("\u001B\\[[0-?]*[ -/]*[@-~]")
    private val OSC = Regex("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)")
    private val OTHER_ESCAPE = Regex("\u001B[@-Z\\\\-_]")

    /**
     * [text] as the log shows it: without terminal colors and cursor moves (`ls --color`), and with what a
     * carriage return wrote over left out, so a progress bar shows its last state. No trailing line breaks,
     * no style markers of the log's own ([StyledText.strip]), and at most [MAX_SHOWN] characters: the end.
     */
    fun shown(text: String): Shown {
        val clean = clean(text)
        return if (clean.length <= MAX_SHOWN) Shown(clean, cut = false)
        else Shown(clean.takeLast(MAX_SHOWN).substringAfter('\n'), cut = true)
    }

    /** One stream as the log shows it ([shown]): its [text], and whether it was [cut] to fit. */
    data class Shown(val text: String, val cut: Boolean)

    private fun clean(text: String): String {
        val plain = text.replace(OSC, "").replace(CSI, "").replace(OTHER_ESCAPE, "")
        val lines = plain.replace("\r\n", "\n").split('\n').map { it.substringAfterLast('\r') }
        return StyledText.strip(lines.joinToString("\n")).trimEnd()
    }
}
