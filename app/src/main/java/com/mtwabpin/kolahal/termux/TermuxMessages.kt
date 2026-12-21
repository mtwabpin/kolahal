// LAST_UPDATED: [2026-12-21 Mon 13:40]
// REVIEWED: no
package com.mtwabpin.kolahal.termux

/**
 * What `t` and a plugin's `termux.run` say when Termux can't run a line: a short first line, a hint to
 * a line under it, and for the log the one command it suggests ([copy]) or what a tap runs ([run]).
 */
object TermuxMessages {
    /** Termux's page on F-Droid: a tap on the "isn't installed" line opens it. */
    const val F_DROID = "https://f-droid.org/packages/com.termux/"

    /** What to run in Termux so that it takes commands from other apps. */
    const val ALLOW_COMMAND =
        "mkdir -p ~/.termux && echo allow-external-apps=true >> ~/.termux/termux.properties && termux-reload-settings"

    const val NOT_INSTALLED = "Termux isn't installed\nGet it from F-Droid or from GitHub\nTap to open its F-Droid page"

    const val NO_COMMANDS = "This Termux takes no commands from other apps\nThe F-Droid and GitHub builds of Termux do"

    /** The permission is missing, for the log: a tap asks for it (`t` alone). */
    const val NO_PERMISSION = "Permission needed to run commands in Termux\nTap to allow it"

    /**
     * The permission is missing, for a plugin, which can't ask. Only `t` alone asks for it, and `t` is
     * off until turned on: while it is off, typing `t` opens an app. So the hint says both steps, and
     * holds whether `t` is on or off.
     */
    const val NO_PERMISSION_PLUGIN =
        "Permission needed to run commands in Termux\nTurn on t in Settings → Commands, if it is off\nThen type t at the prompt to allow it"

    /** Android said no before: a tap opens Kolahal's page in Android's settings (`t` alone). */
    const val PERMISSION_DENIED = "Termux permission denied\nTap to open app settings\nThen allow Run commands in Termux environment"

    const val REFUSED = "Termux doesn't accept commands from other apps yet\nRun this in Termux, then try again:\n$ALLOW_COMMAND"

    /** What `t` says for [outcome] when it isn't a run's output. Null for [Termux.Outcome.Done] and [Termux.Outcome.Opened]. */
    fun of(outcome: Termux.Outcome, plugin: Boolean = false): String? = when (outcome) {
        is Termux.Outcome.Done, Termux.Outcome.Opened -> null
        // A plugin's error line has no tap: its last hint goes.
        Termux.Outcome.NotInstalled -> if (plugin) NOT_INSTALLED.substringBeforeLast('\n') else NOT_INSTALLED
        Termux.Outcome.NoCommands -> NO_COMMANDS
        Termux.Outcome.NoPermission -> if (plugin) NO_PERMISSION_PLUGIN else NO_PERMISSION
        Termux.Outcome.Refused -> REFUSED
        is Termux.Outcome.Failed -> "Termux couldn't run it\n${outcome.message}"
        is Termux.Outcome.NoAnswer -> "Termux didn't answer in ${outcome.ms / 1000} seconds\nThe command may still be running there"
        is Termux.Outcome.NotStarted -> "Couldn't start Termux\n${outcome.reason}"
    }

    /** The line under a run's output when its exit code isn't 0. */
    fun exitCode(code: Int): String = "Exit code $code"

    /** The line under a run's output when only its end is shown. */
    const val CUT = "Only the end of the output is shown"
}
