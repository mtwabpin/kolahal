// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.commands.InstantRun.WHOLE_LINE_OK
import com.mtwabpin.kolahal.control.Tts


/**
 * `launch.instant`: runs what the user is typing, without Enter, as soon as it can mean only one thing.
 * - `apps`: only app names.
 * - `all`: also commands, and whole lines whose arguments leave nothing to choose (`torch on`). A typed
 *   alias waits for a space or Enter: only an eager one acts as it is typed. A tapped line still follows aliases ([canRun]).
 *
 * Sensitive commands (calls, messages, uninstall, profile switches, clearing, …) never run this way.
 * Two exceptions run as such a whole line ([wholeLine]): device and media state commands, and
 * `gui <page>`.
 */
object InstantRun {
    const val OFF = "off"
    const val APPS = "apps"
    const val ALL = "all"

    /**
     * The command that [head] names: another name ([CommandCatalog.SYNONYMS]) gives its command.
     * Checks always use this name. The sensitive commands ([CommandCatalog.SENSITIVE]) never run
     * without Enter, except those in [WHOLE_LINE_OK].
     */
    fun canonical(head: String): String = head.lowercase().let { CommandCatalog.SYNONYMS[it] ?: it }

    /**
     * True when [line] is a sensitive command, after synonyms are resolved. This is decided by:
     * - its first word; or
     * - what its arguments make it do:
     *   - `open phone:mom` starts a shortcut, which may place a call;
     *   - `open x -w --resume` turns a paused profile on;
     *   - `contacts --forget mom` removes a picked contact.
     *
     * [tty]: home is in the tty style. In the gui style a screen's name ([TtyCommands.SCREENS]) is no
     * command: `clock` there is an app, an alias or a script of the user's, which a script may start.
     */
    fun isSensitive(line: String, tty: Boolean = true): Boolean =
        // Each command of a `&&` line counts: `echo hi && clear` clears.
        Chains.split(CommandParsing.spaces(line)).any { sensitiveCommand(it, tty) }

    private fun sensitiveCommand(line: String, tty: Boolean): Boolean {
        // Without its filters, as it runs: `torch|head` runs `torch`, and a script may not send that.
        val stages = Pipes.split(line)
        val command = stages.firstOrNull() ?: return false
        // `… | copy` changes the clipboard, `… | note` your notes, and `… | share` opens another app.
        if (Pipes.taker(stages) != null) return true
        // `=…` runs code in the calculator. (`=notify(…)` has no space after the `=`.)
        if (command.startsWith("=")) return true
        val words = CommandParsing.words(command)
        val head = canonical(words.name)
        if (head in CommandCatalog.SENSITIVE && (tty || head !in TtyCommands.SCREENS)) return true
        return sensitiveArguments(words)
    }

    /**
     * Whether the arguments of a command that isn't sensitive by itself make it so: `open` with a
     * shortcut (`phone:mom`) or `--resume`, `contacts --forget`, and `tts` when it sets the voice or the
     * speed or opens Android's settings.
     */
    fun sensitiveArguments(words: CommandParsing.Words): Boolean = when (canonical(words.name)) {
        "open" -> words.args.any { ':' in it } || "--resume" in words.args
        "contacts" -> "--forget" in words.args
        "tts" -> Tts.isSensitive(Tts.parse(words.rest))
        else -> false
    }

    /**
     * Like [isSensitive], but also expands [aliases] the way the dispatcher does (up to 5 levels).
     * So an alias such as `c = clear` can't hide a sensitive command from the check.
     */
    fun isSensitive(line: String, aliases: Map<String, String>, tty: Boolean = true): Boolean =
        anyExpanded(CommandParsing.spaces(line), aliases) { sensitiveCommand(it, tty) }

    /**
     * Whether [line] waits for Enter when a swipe on the prompt completes it from the ghost text
     * ([com.mtwabpin.kolahal.terminal.Ghost]): what it does is hard to undo or may cost something. That is a call, a
     * message, code, a new wallpaper, or anything that removes or clears. These are far fewer than the lines
     * [isSensitive] names: the whole line is there to read, and the swipe is meant.
     * [aliases] are expanded as there, and each command of a `&&` line counts.
     */
    fun waitsForEnter(line: String, aliases: Map<String, String>): Boolean = anyCommand(line, aliases, ::lasting)

    /** Whether [command], one command with its aliases expanded, is one that [waitsForEnter]. */
    internal fun lasting(command: String): Boolean {
        val words = CommandParsing.words(Pipes.split(command).firstOrNull() ?: return false)
        val head = canonical(words.name)
        return command.startsWith("=") || head in LASTING || sensitiveArguments(words) ||
                (words.args.firstOrNull()?.lowercase() in LASTING_WORDS && !takesText(head))
    }

    /**
     * Whether [test] holds for a command of [line], [aliases] expanded: it is asked about each command as it is typed, and
     * again after each alias. True also for aliases that lead on for longer than a line expands.
     */
    internal fun anyCommand(line: String, aliases: Map<String, String>, test: (String) -> Boolean): Boolean =
        anyExpanded(CommandParsing.spaces(line), aliases, test = test)

    /** The commands that wait for Enter whatever follows them ([waitsForEnter]). */
    private val LASTING = setOf("call", "sms", "uninstall", "clear", "wallpaper", "update", "unalias", "lua", "js", "t")

    /** Whether all that follows the command [head] is text of the user's (`echo clear the table`, `search share prices`), so no word of it does anything. */
    private fun takesText(head: String): Boolean =
        CommandCatalog.COMMAND_USAGES[head]?.let { UsageLine.tokens(it).getOrNull(1)?.removeSurrounding("[", "]") } in setOf("<text>", "<query>", "<place>")

    /** The first words after a command, a plugin's too, that make it wait (`todo rm 3`, `crashes share`). */
    private val LASTING_WORDS = CommandParsing.REMOVE + setOf("clear", "reset", "uninstall", "share")

    /**
     * Whether a suggested [line] still needs something typed ([UsageLine.needsMore]), by its command's usage line in
     * [usages]. A line with a filter does: many of them take a word (`| grep`).
     */
    fun unfinished(line: String, usages: Map<String, String>): Boolean {
        val command = Chains.split(CommandParsing.spaces(line)).lastOrNull() ?: return true
        if (Pipes.split(command).size > 1) return true
        return usages[canonical(command.trim().substringBefore(' '))]?.let { UsageLine.needsMore(command, it) } == true
    }

    /**
     * Whether [test] holds for any command of [line], aliases expanded. An alias may stand for several (`a = echo hi && clear`).
     * - A name isn't expanded again in what it stands for, as when the line runs: `weather = weather berlin` is the plugin's.
     * - A longer way back to a name (`a = b`, `b = a`), and more levels than a line is expanded, hold: refuse rather than guess.
     *
     * [led]: the names that led to [line], the last one last.
     */
    private fun anyExpanded(line: String, aliases: Map<String, String>, led: List<String> = emptyList(), test: (String) -> Boolean): Boolean {
        val parts = Chains.split(line)
        if (parts.size > 1) return parts.any { anyExpanded(it, aliases, led, test) }
        var current = Pipes.spaced(line)
        var names = led
        while (true) {
            if (test(current)) return true
            val head = current.substringBefore(' ')
            val name = if (head in aliases) head else head.lowercase()
            val body = aliases[name] ?: return false
            if (name in names) return name != names.last()
            if (names.size > MOST_LEVELS) return true
            names = names + name
            current = CommandParsing.spaces(body) + " " + current.substringAfter(' ', "")
            if (Chains.separators(current).isNotEmpty()) return anyExpanded(current, aliases, names, test)
            current = Pipes.spaced(current)
        }
    }

    /** A little over the levels that a line is expanded (`Aliases.LEVELS`). */
    private const val MOST_LEVELS = 6

    sealed interface Target<out A> {
        data class App<A>(val app: A) : Target<A>
        data class Command(val line: String) : Target<Nothing>
    }

    /**
     * Returns the one thing that [text] refers to, or null if it is not unique.
     * - [rankedApps] is the app search, with tiers: 0 exact, 1 prefix, 2 word prefix, 3+ looser.
     *   Only the prefix tiers count, so "grov" picks Grove even when looser matches exist.
     * - In `all` mode, if a command and an app have the same name, the command wins
     *   (`settings` opens Kolahal's settings, not an app called Settings).
     * - [isOn] says whether the app's profile is on. Personal always is. A paused work profile
     *   or private space is not.
     * - [guiPages] are the pages `gui` offers now ([wholeLine]).
     * - [tty]: home is in the tty style, where an alias never stands for a screen's name ([canRun]).
     */
    fun <A> target(
        text: String,
        mode: String,
        minLength: Int,
        rankedApps: (String) -> List<Pair<A, Int>>,
        appLabel: (A) -> String,
        commands: Map<String, String>,
        aliases: Map<String, String>,
        scriptCommands: Collection<String>,
        isOn: (A) -> Boolean = { false },
        guiPages: Collection<String> = emptyList(),
        tty: Boolean = true,
    ): Target<A>? {
        if (mode == OFF) return null
        // A line of several commands (`wifi on && spot…`) always waits for Enter.
        if (Chains.AND in text) return null
        val q = text.trimStart().lowercase()
        // With arguments, the whole line runs once there is nothing left to choose (`torch on`).
        if (q.any { it.isWhitespace() }) return if (mode == ALL && wholeLine(
                q,
                commands,
                aliases,
                guiPages
            )
        ) Target.Command(q.trim()) else null
        if (q.length < minLength) return null
        // A command offered to nobody (CommandCatalog.HIDDEN) waits for Enter, so no prefix of its name runs it.
        val names = commands.keys - CommandCatalog.HIDDEN + aliases.keys + scriptCommands
        val nameMatches = names.filter { it.startsWith(q) }.distinct()
        // The same app in several profiles counts once: the copy that is on, whichever was used last
        // (a paused or locked copy would only ask to resume), else the copy ranked first. But if copies
        // are in two profiles that are on (personal and a running work profile), the user must choose.
        // Nothing launches, and the suggestions show both.
        val apps = rankedApps(q).filter { it.second <= 2 }.map { it.first }
            .groupBy { appLabel(it).lowercase() }.values
            .flatMap { copies -> pickCopy(copies, isOn) }
        if (mode == APPS) {
            // Typing a command must never launch an app that has the same prefix.
            if (nameMatches.isNotEmpty()) return null
            return apps.singleOrNull()?.let { Target.App(it) }
        }
        val otherApps = apps.filter { appLabel(it).lowercase() !in nameMatches }
        return when {
            nameMatches.isEmpty() -> otherApps.singleOrNull()?.let { Target.App(it) }
            nameMatches.size == 1 && otherApps.isEmpty() -> {
                val name = nameMatches[0]
                // An alias waits: a space expands it, Enter runs it. Only an eager one acts as it is typed (PromptActions).
                if (name !in aliases && canRun(name, commands, aliases, scriptCommands, tty = tty)) Target.Command(name) else null
            }

            else -> null
        }
    }

    /**
     * The copies of one app that typing may launch, from [copies] (best first): the one that is on
     * ([isOn]); every one that is on, when several are (the user must choose); the first when none is.
     */
    internal fun <A> pickCopy(copies: List<A>, isOn: (A) -> Boolean): List<A> {
        val on = copies.filter(isOn)
        return if (on.isEmpty()) listOf(copies.first()) else on
    }

    /**
     * Device and media state commands (`torch`, `dnd`, `media`, …) are sensitive. They never run
     * from a prefix or from a script. But a line with nothing left to choose (`torch on`) does run,
     * whether it is typed, picked, or tapped in the log.
     */
    private val WHOLE_LINE_OK = ControlSpecs.WHOLE_LINE_OK

    /**
     * Commands that are sensitive when typed or sent by a script, but run when tapped in the log.
     * `call` only opens the dialer with the number, and you still press Call there. So a tapped
     * contact doesn't need to wait for Enter.
     */
    private val TAP_OK = setOf("call")

    /**
     * True when [line] has arguments and fills its command's usage line completely ([UsageLine.complete]).
     * Or when it is `gui` and one of [guiPages] ([guiPage]).
     */
    fun wholeLine(
        line: String,
        commands: Map<String, String>,
        aliases: Map<String, String>,
        guiPages: Collection<String> = emptyList(),
    ): Boolean {
        // Several commands (`torch on && dnd on`) wait for Enter.
        if (Chains.AND in line) return false
        val word = line.trim().lowercase().substringBefore(' ')
        // An alias may stand for anything, so it waits for Enter.
        if (word in aliases) return false
        val head = canonical(word)
        if (head == GUI) return head in commands && guiPage(line, guiPages)
        return (head !in CommandCatalog.SENSITIVE || head in WHOLE_LINE_OK) && commands[head]?.let {
            UsageLine.complete(
                line,
                it
            )
        } == true
    }

    private const val GUI = "gui"

    /**
     * `gui` is sensitive: a script may not open a screen, and `gui` alone (the list) waits for Enter.
     * Its usage line (`gui [<name>]`) takes a value, so [UsageLine.complete] never accepts it. A
     * whole `gui <page>` line opens nothing but that screen, so it runs once the page is one of
     * [pages] (those `gui` offers now: not a word in commands.off) and no other page starts with it.
     * Then `gui s` doesn't open a page while `gui settings` is still being typed.
     */
    private fun guiPage(line: String, pages: Collection<String>): Boolean {
        val words = line.trim().lowercase().split(Regex("\\s+"))
        if (words.size != 2) return false
        val page = words[1]
        return page in pages && pages.none { it != page && it.startsWith(page) }
    }

    /**
     * Returns whether a whole command line (for example, one tapped in the history) may run without Enter.
     * - Aliases are expanded the way the dispatcher does: chained, safe against cycles, and never a
     *   built-in name of the style ([tty], [TtyCommands.reserved]). An alias that stands for several
     *   commands (`morning = wifi on && clear`) waits for Enter, and so does one that ends in a
     *   sensitive command.
     * - A word that is not a command runs only if [isApp] says it names an app.
     */
    fun canRun(
        line: String,
        commands: Map<String, String>,
        aliases: Map<String, String>,
        scriptCommands: Collection<String>,
        tapped: Boolean = false,
        tty: Boolean = true,
        isApp: (String) -> Boolean = { false },
    ): Boolean {
        // Several commands (a tapped `wifi on && feed read`) wait for Enter.
        if (Chains.AND in line) return false
        val reserved = TtyCommands.reserved(tty)
        var current = line.trim()
        val seen = HashSet<String>()
        while (true) {
            val head = current.substringBefore(' ').lowercase()
            if (head in reserved) break
            val expansion = aliases[head] ?: break
            if (!seen.add(head) || seen.size > 5) return false
            current = (expansion + " " + current.substringAfter(' ', "")).trim()
            if (Chains.separators(current).isNotEmpty()) return false
        }
        val parts = current.split(Regex("\\s+"))
        val head = canonical(parts.firstOrNull() ?: return false)
        if (head.isEmpty() || (sensitiveCommand(CommandParsing.spaces(current), tty) && !(tapped && head in TAP_OK))) return false
        // Script commands are in [commands] only when their usage is known (ScriptMeta.usage).
        val usage = commands[head] ?: return head !in scriptCommands && isApp(current)
        // A bare command runs only if it takes no arguments at all. `contacts` must still accept `contacts bob`.
        return parts.size > 1 || usage.trim() == head
    }
}
