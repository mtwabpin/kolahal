// LAST_UPDATED: [2026-12-20 Sun 19:04]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.termux.Termux
import com.mtwabpin.kolahal.termux.TermuxMessages
import com.mtwabpin.kolahal.termux.TermuxRunner

/**
 * `t <command>` runs the line in Termux in the background: its output comes back as the command's,
 * stdout as it is, stderr in the error color, and a non-zero exit code on a line under them. `t open
 * <command>` runs it in a Termux session and opens Termux. `t` alone asks for what is missing, or
 * says how to use it.
 *
 * It is off until turned on ([com.mtwabpin.kolahal.commands.CommandsOff.UNTIL_ON]), and sensitive: it
 * never runs without Enter, and no plugin can send it.
 */
class TermuxCommands(
    context: Context,
    private val ui: TerminalUi,
    private val background: (String, () -> Unit) -> Unit,
) : CommandGroup(context) {

    fun run(rest: String) {
        val text = rest.trim()
        if (text.isEmpty()) return setUp()
        val open = text.substringBefore(' ').equals(OPEN, ignoreCase = true)
        val line = if (open) text.substringAfter(' ', "").trim() else text
        if (line.isEmpty()) return usage(NAME)
        TermuxRunner.missing(context)?.let { return say(it) }
        // It waits for Termux's answer, up to a minute, off the command's thread.
        background(NAME) { show(TermuxRunner.run(context, Termux.request(line, open))) }
    }

    /** `t` alone: asks for what is missing, or opens Android's page for the permission once Android said no. With nothing missing, the usage. */
    private fun setUp() {
        when (val missing = TermuxRunner.missing(context)) {
            null -> usage(NAME)
            Termux.Outcome.NoPermission -> if (AllowCommands.refused(WORD)) appSettings() else ui.requestTermuxPermission()
            else -> say(missing)
        }
    }

    /** A run's output, or what stopped it. */
    private fun show(outcome: Termux.Outcome) {
        if (outcome !is Termux.Outcome.Done) return say(outcome)
        val stdout = Termux.shown(outcome.stdout)
        val stderr = Termux.shown(outcome.stderr)
        // In the terminal font, so that columns line up as they do in Termux.
        if (stdout.isNotEmpty()) out(stdout, LogContext(LogContext.ALIGNED))
        // An output line in the error color, not an error line: a command may write to stderr and still work.
        if (stderr.isNotEmpty()) out(
            stderr.lines().joinToString("\n") { if (it.isEmpty()) it else StyledText.color(StyledText.ColorRole.BAD, it) },
            LogContext(LogContext.ALIGNED),
        )
        if (outcome.cut || Termux.cutForLog(outcome.stdout) || Termux.cutForLog(outcome.stderr)) info(TermuxMessages.CUT)
        // A non-zero exit code is an error line: the run failed.
        outcome.code?.takeIf { it != 0 }?.let { error(TermuxMessages.exitCode(it)) }
    }

    /** What stopped a run, in the log: each with the tap or the command that fixes it. */
    private fun say(outcome: Termux.Outcome) {
        if (outcome == Termux.Outcome.Opened) return info("Opened in Termux")
        val text = TermuxMessages.of(outcome) ?: return
        when (outcome) {
            Termux.Outcome.NotInstalled -> error(text, LogContext.of(LogContext.URL to TermuxMessages.F_DROID))
            Termux.Outcome.Refused -> error(text, LogContext.of(LogContext.COPY to TermuxMessages.ALLOW_COMMAND))
            Termux.Outcome.NoPermission -> if (AllowCommands.refused(WORD)) {
                fix(TermuxMessages.PERMISSION_DENIED, NAME)
            } else {
                fix(text, NAME)
                ui.requestTermuxPermission()
            }
            else -> error(text)
        }
    }

    /** Kolahal's page in Android's settings, where Additional permissions has Termux's. */
    private fun appSettings() = runCatching {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
    }.onFailure { error("Can't open app settings: ${it.reason()}") }

    companion object {
        const val NAME = "t"
        const val OPEN = "open"

        /** The word Android's answer is kept under ([AllowCommands.answered]), as an access's would be. */
        const val WORD = "termux"
    }
}
