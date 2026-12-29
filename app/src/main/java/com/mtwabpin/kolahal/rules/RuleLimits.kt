// REVIEWED: no
package com.mtwabpin.kolahal.rules

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.CommandSearch
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptMeta

/**
 * What a rule can't run. A rule runs by itself, with nobody there to stop it, so nothing that is hard to undo or may cost
 * something: a call or a message, anything that deletes or clears, code, a profile, a backup, and the rules and
 * aliases themselves.
 *
 * It is asked when a rule is made ([check]) and again each time one runs ([refused]): an alias in it may stand for
 * something else by then.
 */
object RuleLimits {
    /** What a first word may be, for [refused] to say that one is nothing. */
    class Names(
        /** The built-in commands and their other names. */
        val commands: Set<String>,
        /** Those of them that are turned off (`commands.off`). */
        val off: Set<String>,
        /** Those that are offered, for "did you mean". */
        val offered: Collection<String>,
        /** The plugins that are commands. */
        val plugins: Collection<String>,
        /** Whether a line opens an app: its name, or the start of one. */
        val opensApp: (String) -> Boolean,
    )

    /**
     * Why a rule can't run [line], or null when it can: a short line with a second one under it. [aliases] are expanded, and
     * each command of a `&&` line counts. With [names], a first word that is no command, alias, plugin or app is said too.
     * [reserved]: the names of commands, which win over an alias of the same name ([TtyCommands.reserved]).
     */
    fun refused(
        line: String,
        aliases: Map<String, String>,
        names: Names? = null,
        reserved: Set<String> = names?.commands ?: TtyCommands.ALWAYS_RESERVED,
    ): String? {
        val typed = CommandParsing.spaces(line).trim()
        if (typed.isEmpty()) return "What should it run?\nFor example: open music"
        if (Chains.split(typed).let { parts -> parts.size > 1 && parts.any { it.isEmpty() } }) {
            return "&& needs a command on each side\nFor example: open music && media play"
        }
        var name: String? = null
        val harms = InstantRun.anyCommand(typed, aliases) { command ->
            // `t` may be an alias of yours while the command is off: then what it stands for counts.
            if (standsForMore(command, aliases, reserved)) return@anyCommand false
            harmful(command)?.also { name = it } != null
        }
        if (harms) return name?.let { "A rule can't run '$it'\nNothing that calls, texts, deletes, runs code or changes rules" }
            ?: "A rule can't run this\nAn alias in it leads back to itself"
        if (names == null) return null
        var said: String? = null
        InstantRun.anyCommand(typed, aliases) { command -> unknown(command, aliases, names, reserved)?.also { said = it } != null }
        return said
    }

    /** [refused] for a rule that is being made, with all that is known on this phone. Not on the main thread, as [names]. */
    fun check(context: Context, line: String): String? =
        refused(line, AppPrefs.get(context).aliases(), names(context), TtyCommands.reserved(Config.get(context)))

    /** What a first word may be on this phone. Null when the plugins can't be read now. Not on the main thread. */
    fun names(context: Context): Names? = runCatching { read(context) }.getOrNull()

    private fun read(context: Context): Names {
        val conf = Config.get(context)
        val tty = HomeStyles.ttyNow(conf)
        val apps = AppRepository.get(context)
        val off = TtyCommands.off(CommandsOff.off(conf), tty)
        return Names(
            commands = TtyCommands.reserved(conf),
            off = off,
            offered = TtyCommands.offeredNames(tty) - off,
            plugins = ScriptRepository.get(context).all().filter { ScriptMeta.isCommand(it.code) }.map { it.name },
            // Just after a start the apps may not be read yet: then none is said to be missing.
            opensApp = { text -> apps.apps.value.isEmpty() || (apps.searchRanked(text).firstOrNull()?.second ?: Int.MAX_VALUE) <= OPENS },
        )
    }

    /** The words of [command] that make it one a rule can't run, or null. */
    private fun harmful(typed: String): String? {
        // `remind --yes rm 1` is `remind rm 1`.
        val command = typed.replaceFirst(YES, "$1")
        val words = CommandParsing.words(Pipes.split(command).firstOrNull() ?: return null)
        val head = InstantRun.canonical(words.name)
        val sub = words.args.firstOrNull()?.lowercase()
        // `plugins get` and `shaders get` are `plugin` and `shader`.
        val said = "${head.removeSuffix("s")} $sub"
        return when {
            command.startsWith("=") -> "="
            head in NEVER -> words.name
            said in SUBCOMMANDS -> "${words.name} $sub"
            said in CLEARS_LATER && words.args.drop(1).any { it.lowercase() in CLEARING } -> "${words.name} $sub"
            !InstantRun.lasting(command) -> null
            // Either the command itself is one, or its first argument makes it so.
            InstantRun.lasting(words.name) || sub == null -> words.name
            else -> "${words.name} $sub"
        }
    }

    /** What is wrong with the first word of [command], when nothing on this phone has that name. */
    private fun unknown(command: String, aliases: Map<String, String>, names: Names, reserved: Set<String>): String? {
        val text = Pipes.split(command).firstOrNull() ?: return null
        val head = text.substringBefore(' ').lowercase()
        val off = CommandsOff.isOff(head, names.off)
        if (standsForMore(command, aliases, reserved) || head in names.commands && !off) return null
        // The name of a command that is off opens the app it matches.
        if (names.plugins.any { it.equals(head, ignoreCase = true) } || names.opensApp(text)) return null
        if (off) return "'$head' is turned off\nTurn it on in Settings → Commands"
        val rest = text.substringAfter(' ', "")
        val meant = CommandSearch.instead(text, names.offered)
            ?: CommandParsing.nearest(head, names.offered + aliases.keys + names.plugins)?.let { "$it $rest".trim() }
        return "Command not found: $head\n" + (meant?.let { "Did you mean '$it'?" } ?: "'help' lists the commands")
    }

    /** Whether the first word of [command] is an alias. It isn't one when a command has that name: the command wins. */
    private fun standsForMore(command: String, aliases: Map<String, String>, reserved: Set<String>): Boolean {
        val head = command.substringBefore(' ')
        return head.lowercase() !in reserved && (head in aliases || head.lowercase() in aliases)
    }

    /** `remind --yes …`, as many times as it stands there: what a tap on its question sends. */
    private val YES = Regex("""^(\S+)(\s+--yes)+(?=\s|$)""", RegexOption.IGNORE_CASE)

    /**
     * What is refused whatever follows it, besides what [InstantRun.lasting] names: what changes the rules and the aliases, what
     * copies or replaces your data, what restarts Kolahal, and what switches a profile.
     */
    private val NEVER = setOf("when", "alias", "unalias", "backup", "restart", "work", "private")

    /** Subcommands that bring code, change it, give access or keep a secret, those that write files, and `remind cancel`. */
    private val SUBCOMMANDS: Set<String> = listOf(
        "get", "install", "source", "sources", "new", "edit", "allow", "secret", "secrets", "import", "export", "folder", "dir", "mv", "rename",
    ).mapTo(HashSet()) { "plugin $it" } + setOf("shader get", "shader edit", "shader save", "remind cancel")

    /** Those with a word after them that clears: `plugin data hn clear`, `remind past clear`. */
    private val CLEARS_LATER = setOf("plugin data", "plugin set", "plugin option", "plugin options", "remind past")
    private val CLEARING = CommandParsing.REMOVE + setOf("clear", "--clear", "--reset")

    /** The worst match that the prompt still opens ([AppRepository.searchRanked]): a word of the name starts so. */
    private const val OPENS = 2
}
