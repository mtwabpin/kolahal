// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.productivity.DayPhrase
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.Shaders
import java.time.LocalDate

/**
 * What went wrong, for a line the user reads: the error's message, or the error's class name when it has none.
 * When no app opens what was asked for (`play` without the Play Store), Android's message is the raw intent, so it is
 * said in words.
 */
internal fun Throwable.reason(): String =
    if (this is ActivityNotFoundException) "No app on this phone can open this" else message ?: javaClass.simpleName

/** What is said of an act on a file that [e] ended, such as "font import": "Font import failed: can't open the file". */
internal fun failedLine(act: String, e: Throwable): String = "${act.replaceFirstChar(Char::uppercase)} failed: ${e.reason()}"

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

    /**
     * Whether [given] is more than the one [what] that [command] takes. It has said so then, and nothing should be done: with
     * the first alone, the others would seem done too.
     */
    protected fun takesOne(command: String, given: List<String>, what: String = "name"): Boolean {
        if (given.size <= 1) return false
        error("'$command' takes one $what")
        return true
    }

    /** Prints [text] as an error that a tap fixes: the tap runs [command] ("… needs usage access", and "Tap to allow it" under it). */
    protected fun fix(text: String, command: String) =
        error(text, LogContext.of(LogContext.RUN to command))

    /**
     * [a], about a day ([DayPhrase]): the day or the count large, and what it is under it. Copy gives the value. A tap on
     * a day still to come puts `remind` and its date in the prompt.
     */
    protected fun dayAnswer(a: DayPhrase.Answer) {
        val remind = a.day?.takeIf { it.isAfter(LocalDate.now()) }?.let { LogContext.COMMAND to "remind $it " }
        val ctx = LogContext.of(*listOfNotNull(LogContext.COPY to a.value, remind).toTypedArray())
        out(if (a.value.length > ANSWER_MAX) "${a.value}\n${a.label}" else StyledText.stats(listOf(a.value to a.label)), ctx)
    }

    /** [reason] as a line of its own, with a capital letter: "HTTP 404 from …". */
    protected fun sentence(reason: String) = reason.replaceFirstChar { it.uppercaseChar() }

    /**
     * Shader [name] isn't installed. For one that is shared, as far as the lists are known, a tap gets it ([then] says what
     * else the tap does, and [run] is what it runs). Otherwise the line says what lists them, and Copy gives that command.
     * May read a file: not on the main thread.
     */
    protected fun noShader(name: String, then: String = "", run: String = Shaders.getCommand(listOf(name))) =
        if (name in ShaderBox.NAMES || ShaderStore(context).cached().any { it.name == name }) {
            fix("The shader $name isn't installed\nTap to get it$then", run)
        } else error("No shader '$name'\n'shader' lists them", LogContext.of(LogContext.COPY to "shader"))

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
