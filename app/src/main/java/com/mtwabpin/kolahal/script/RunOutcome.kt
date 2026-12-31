// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.takeWhole

/** What stopped a run before it ended by itself ([HostApi.stoppedBy]). It is recorded where it happens, never read from a message. */
sealed interface RunStop {
    /** The run's time was up: Lua's hook, a host call that waits, or QuickJS's interrupt. */
    data object Timeout : RunStop

    /**
     * [item] is switched off for the script, so a host call stopped the run with [message]. The
     * message tells this apart from a denial that the script caught before it went on.
     */
    data class Denied(val item: String, val message: String) : RunStop

    /**
     * A request went to [host], which isn't one of the [hosts] its `@connects` lines list, so the run
     * stopped with [message]. As with [Denied], the message tells this apart from a stop the script caught.
     */
    data class Unlisted(val host: String, val hosts: List<String>, val message: String) : RunStop
}

/**
 * How a run that ended in an error is reported:
 * - [line]: the error line in the log;
 * - [extra]: what goes into that line's context, besides the script's own;
 * - [status]: the result the script's card keeps.
 * - [switchOff]: a switch that is off for the script stopped the run ([RunStop.Denied]).
 */
internal data class RunOutcome(
    val line: String,
    val status: String,
    val extra: Map<String, String> = emptyMap(),
    val switchOff: Boolean = false,
)

/**
 * Works out how the run of [name] that threw [error] ended.
 * - [stop] is what stopped it, if anything did ([HostApi.stoppedBy]). A script that calls
 *   `error("script timed out")` stopped nothing, so its run is an error like any other.
 * - A denial counts only when [error] is the one it threw. A script can catch the denial and go on,
 *   then fail for another reason.
 * - [timeoutS] is how long the run had, in seconds ([limitSeconds]).
 * - [redact] masks what the message may quote (a URL, a header). [errorLine] finds the script's
 *   line in [error]. A REPL run has no line to edit.
 * - A Lua error starts with where it happened (`hn:12: bad value`). That start is left out: the
 *   line says the name once, and the line number under it (`hn: bad value`, then `Tap to edit line 12`).
 * - [place] finds the module it happened in, for a script with [modules] ([errorPlace]). The plugin
 *   editor opens that one: `Tap to edit forecast.lua, line 12`. [ext] is the files' ending.
 * - The lines under the message's first line follow it, up to [MORE_LINES] of them: an API error
 *   gives the reason and the fix there. Lua's and JavaScript's stack traces are left out.
 */
internal fun runOutcome(
    name: String,
    error: Throwable,
    stop: RunStop?,
    repl: Boolean,
    redact: (String) -> String,
    errorLine: (Throwable) -> Int?,
    timeoutS: Long = ScriptWorker.TIMEOUT_MS / 1000,
    modules: Collection<String> = emptyList(),
    place: (Throwable) -> ErrorPlace? = { null },
    ext: String = ScriptLang.LUA.ext,
): RunOutcome {
    if (stop == RunStop.Timeout) return RunOutcome("$name: timed out after ${timeoutS}s", "timeout")
    if (stop is RunStop.Denied && stop.item == PluginFolders.USES) {
        val why = stop.message.lines().first()
        if (error.message.orEmpty().contains(why)) return noFolder(name, why)
    }
    if (stop is RunStop.Denied && error.message.orEmpty().contains(stop.message)) {
        // A switch the user turned off stopped the run. Say which one, with a tap to allow it.
        val off = ScriptAccess.label(stop.item).lowercase()
        return RunOutcome(
            "$name: $off is off for this plugin\nTap to allow it",
            "stopped: $off off",
            mapOf(LogContext.RUN to "plugin allow $name ${stop.item}"),
            switchOff = true,
        )
    }
    if (stop is RunStop.Unlisted && error.message.orEmpty().contains(stop.message)) {
        // A request to a host its @connects doesn't list. Nothing to copy: the fix is in its code.
        return RunOutcome(
            unlistedLine(stop),
            "stopped: can't reach ${stop.host}".takeWhole(ScriptRepository.STATUS_MAX),
        )
    }
    // An error can quote a URL or a header, so mask it like everything else a run shows.
    val message = error.message?.let(redact)
    // The first line as the script made it, without Lua's `hn:12: ` before it. It can be any
    // length, so cut it for the line and the status.
    val first = message?.lines()?.firstOrNull { it.isNotBlank() }
    val msg = (first?.let { said -> said.replace(position(name, modules)) { it.groupValues[1] }.ifBlank { said } }
        ?: error.javaClass.simpleName).takeWhole(ScriptRepository.STATUS_MAX)
    val more = message?.lines()?.dropWhile { it.isBlank() }?.drop(1)
        ?.takeWhile { it.isNotBlank() && !it.first().isWhitespace() && !it.startsWith("stack traceback") }
        ?.take(MORE_LINES)?.map { it.takeWhole(ScriptRepository.STATUS_MAX) }.orEmpty()
    val at = if (modules.isEmpty()) null else place(error)
    if (at?.module != null) return RunOutcome(
        "$name: $msg" + more.joinToString("") { "\n$it" } +
                "\nTap to edit ${at.module.removePrefix(PluginPack.MODULES)}.$ext, line ${at.line}",
        "error: $msg ($at)",
        mapOf(LogContext.COPY to (message ?: msg), LogContext.MODULE to at.toString()),
    )
    val line = if (repl) null else if (modules.isEmpty()) errorLine(error) else at?.line
    val extra = buildMap {
        put(LogContext.COPY, message ?: msg)
        line?.let { put(LogContext.LINE, it.toString()) }
    }
    return RunOutcome(
        "$name: $msg" + more.joinToString("") { "\n$it" } + (line?.let { "\nTap to edit line $it" } ?: ""),
        "error: $msg" + (line?.let { " (line $it)" } ?: ""),
        extra,
    )
}

/**
 * How a run of [name] that its folder stopped is reported ([PluginFolders]). [why] is the first line of the error:
 * its files are off, or it has no folder that opens. A tap allows them, or opens its page, where a folder is picked.
 */
private fun noFolder(name: String, why: String): RunOutcome {
    val (hint, status, run) = when (why) {
        PluginFolders.OFF -> Triple("Tap to allow them", "files off", "plugin allow $name ${PluginFolders.USES}")
        PluginFolders.NONE -> Triple("Tap to pick one", "no folder", "gui plugins $name")
        else -> Triple("Tap to pick a folder again", "its folder can't be used", "gui plugins $name")
    }
    return RunOutcome(
        "$name: ${why.replaceFirstChar { it.lowercase() }}\n$hint",
        "stopped: $status",
        mapOf(LogContext.RUN to run),
        switchOff = true,
    )
}

/**
 * The log line of a run that a request to a host its `@connects` doesn't list stopped
 * ([RunStop.Unlisted]): "hn can't reach example.com", with what the line lists and how to allow it.
 * Where the line lists another host of the same domain, it also offers the `*.` that covers both
 * ([subdomainsOf]).
 */
internal fun unlistedLine(stop: RunStop.Unlisted): String =
    stop.message + "\nIts @connects lists: " + stop.hosts.joinToString(", ").ifEmpty { "nothing" } +
            "\nAdd the host to @connects to allow it" +
            (subdomainsOf(stop.host, stop.hosts)?.let { "\nOr add $it for every subdomain of ${it.removePrefix("*.")}" } ?: "")

/**
 * `*.wikimedia.org` for [host] thumb.wikimedia.org when [listed] names another host under
 * wikimedia.org, such as upload.wikimedia.org. Null for an address, a host of two parts, or a domain
 * the line names nothing under: a `*.` is offered only where the plugin already reaches that domain.
 */
internal fun subdomainsOf(host: String, listed: List<String>): String? {
    val h = host.lowercase().trimEnd('.')
    if (':' in h || h.all { it.isDigit() || it == '.' }) return null
    val domain = h.substringAfter('.', "").takeIf { '.' in it } ?: return null
    return "*.$domain".takeIf { listed.any { it.lowercase().removePrefix("*.").endsWith(".$domain") } }
}

/**
 * Whether the run that [stop] ended needs no error line, because the offer to allow what it asked for
 * says it: an item nobody has decided yet ([undecided]) stopped it, and the run is one that you started,
 * so that offer follows ([asks]). Otherwise the log would say the item is off, and then that it needs
 * permission.
 */
internal fun askedInstead(stop: RunStop?, undecided: Set<String>, asks: Boolean): Boolean =
    asks && stop is RunStop.Denied && stop.item in undecided

/**
 * The seconds a run that began at [startedAt] had, for the line that says it timed out: the usual limit, or
 * more when a request, a command in Termux or the backup asked to wait longer ([stretchedTo], [HostApi.stretchedTo]).
 */
internal fun limitSeconds(startedAt: Long, stretchedTo: Long): Long =
    maxOf(ScriptWorker.TIMEOUT_MS, stretchedTo - startedAt) / 1000

/** How many lines under its first line an error's log line keeps ([runOutcome]). */
private const val MORE_LINES = 2

/**
 * Where a Lua error of the script [name] happened, at the start of its message: `hn:12: `. A
 * script that throws an error again can have it twice (`hn:40: hn:12: `), so each is matched. With [modules], theirs
 * too, and that of a module JavaScript couldn't read, after the error's kind: `SyntaxError: forecast:12: `.
 */
private fun position(name: String, modules: Collection<String>) =
    if (modules.isEmpty()) Regex("""^()\s*(?:${Regex.escape(name)}:\d+:\s*)+""")
    else Regex("""^\s*(\w*Error: )?(?:${names(name, modules)}:\d+:\s*)+""")

/** The main file and the modules of the script [name], as an error's place names them, for a pattern. */
private fun names(name: String, modules: Collection<String>) =
    (modules.map { ScriptEngine.moduleLabel(it, name) } + name).joinToString("|", "(?:", ")") { Regex.escape(it) }

/**
 * A call of Kolahal's that failed in Lua code: [message] is the error's text, as the script gets it from `pcall`, and
 * [place] is where its code made the call, as Lua's own errors start with it: `hn:12:`. The text itself names no place.
 */
internal data class FailedCall(val message: String, val place: String)

/**
 * The text of the [error] that ended a run, with the place of [failed] in front when it is that call's error. A script can
 * catch one error and end in another, so the texts are compared.
 */
internal fun placed(error: String, failed: FailedCall?): String =
    if (failed != null && failed.message == error) "${failed.place} $error" else error

/** Where in a script's code an error happened: in the module [module], by its label, or in the main file when null. */
internal data class ErrorPlace(val module: String?, val line: Int) {
    override fun toString() = if (module == null) "$line" else "$module:$line"

    companion object {
        /** The module, by its own name, and the line that [text] names, such as `forecast:12`: a log line's ([com.mtwabpin.kolahal.data.LogContext.MODULE]). */
        fun inModule(text: String): ErrorPlace? {
            val module = text.substringBeforeLast(':').removePrefix(PluginPack.MODULES)
            val line = text.substringAfterLast(':', "").toIntOrNull()?.takeIf { it > 0 } ?: return null
            return if (PluginPack.isModuleName(module)) ErrorPlace(module, line) else null
        }
    }
}

/**
 * Where the error of the script [name] with [modules] happened, or null when it doesn't say.
 * - Lua's [message] starts with it: `forecast:12: bad value`. One thrown again starts with each place, the last where it
 *   began. Otherwise the first place in the text counts.
 * - JavaScript's [stack] has a frame for each call, the innermost first, with its file: `at f (forecast.js:13:5)`. The
 *   first one of the script's own files counts. Each file has one line before the script's code ([JsEngine]).
 */
internal fun errorPlace(message: String, stack: String?, lang: ScriptLang, name: String, modules: Collection<String>): ErrorPlace? {
    val files = names(name, modules)
    fun place(m: MatchResult, before: Int) = m.groupValues[2].toIntOrNull()?.minus(before)?.takeIf { it > 0 }
        ?.let { line -> ErrorPlace(m.groupValues[1].takeIf { it != name }, line) }
    // A module that JavaScript couldn't read has its place in the message, as Lua's errors do.
    val leading = Regex("""^\s*(?:\w*Error: )?((?:$files:\d+:\s*)+)""").find(message)
    if (leading != null) return Regex("""($files):(\d+):""").findAll(leading.groupValues[1]).last().let { place(it, 0) }
    return when (lang) {
        ScriptLang.LUA -> Regex("""(?:^|\s)($files):(\d+):""").find(message)?.let { place(it, 0) }
        ScriptLang.JS -> stack?.lineSequence()
            ?.firstNotNullOfOrNull { Regex("""(?:^\s*at |\()($files)\.js:(\d+)""").find(it) }?.let { place(it, 1) }
    }
}
