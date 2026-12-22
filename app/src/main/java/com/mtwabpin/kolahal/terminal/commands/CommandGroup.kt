// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository

/** What went wrong, for a line the user reads: the error's message, or the error's class name when it has none. */
internal fun Throwable.reason(): String = message ?: javaClass.simpleName

/** Base class for each group of commands. It gives them ways to print to the log and to start other screens. */
abstract class CommandGroup(protected val context: Context) {
    protected val logs = LogRepository.get(context)

    protected fun out(text: String, ctx: LogContext = LogContext.EMPTY) {
        logs.add(LogKind.OUTPUT, text, ctx = ctx)
    }

    protected fun info(text: String, ctx: LogContext = LogContext.EMPTY) {
        logs.add(LogKind.INFO, text, ctx = ctx)
    }

    protected fun error(text: String, ctx: LogContext = LogContext.EMPTY) {
        logs.add(LogKind.ERROR, text, ctx = ctx)
    }

    /** Prints "Usage: " and the usage lines of the commands [names] as an error. The lines come from [CommandCatalog], the same ones that help shows. */
    protected fun usage(vararg names: String) =
        error("Usage: " + names.joinToString(" · ") { CommandCatalog.COMMAND_USAGES.getValue(it) })

    /** Prints [text] as an error that a tap fixes: the tap runs [command] ("… needs usage access", and "Tap to allow it" under it). */
    protected fun fix(text: String, command: String) =
        error(text, LogContext.of(LogContext.RUN to command))

    /** [reason] as a line of its own, with a capital letter: "HTTP 404 from …". */
    protected fun sentence(reason: String) = reason.replaceFirstChar { it.uppercaseChar() }

    /** There is no shader [name]: the line says what lists them, and Copy gives that command. */
    protected fun noShader(name: String) =
        error("No shader '$name'\n'shader' lists them", LogContext.of(LogContext.COPY to "shader"))

    /** The plugin [name] is off: a tap turns it on. */
    protected fun pluginOff(name: String) = fix("$name is off\nTap to turn it on", "plugin on $name")

    /**
     * The typed line being run named an app of [profile]. When that is a private space, the line is
     * marked with it, as the lines about the app are ([appContext]): it then hides while the space is
     * locked. A space that is locked now isn't marked, or the line would hide at once.
     */
    protected fun typedFor(profile: com.mtwabpin.kolahal.apps.Profile) {
        if (profile.kind == com.mtwabpin.kolahal.apps.ProfileKind.PRIVATE && !profile.quiet) logs.markCause(profile.serial)
    }

    protected fun startActivity(intent: Intent) {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** A line that stands for [app]: a tap opens it, and a long-press offers its actions (info, uninstall…). */
internal fun appContext(app: com.mtwabpin.kolahal.apps.AppEntry) = LogContext.of(
    LogContext.PKG to app.pkg,
    LogContext.CLS to app.component.className,
    LogContext.USER to app.profile.serial.toString(),
)
