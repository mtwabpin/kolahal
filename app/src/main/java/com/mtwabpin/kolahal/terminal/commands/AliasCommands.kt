// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.LogContext

/** The `alias` and `unalias` commands. [CommandProcessor] expands the aliases ([Aliases.expand]). */
class AliasCommands(context: Context) : CommandGroup(context) {
    private val prefs = AppPrefs.get(context)
    private val conf = Config.get(context)

    fun alias(rest: String) {
        // The names of the screens' commands are built-in only in the tty style, and `t` only once it is on ([TtyCommands.reserved]).
        when (val request = Aliases.parse(rest, TtyCommands.reserved(conf), prefs::alias)) {
            Aliases.Request.ShowAll -> {
                val all = prefs.aliases()
                val eager = prefs.eagerAliases()
                if (all.isEmpty()) info("No aliases\nFor example: alias m = open maps", LogContext.of(LogContext.COPY to "alias m = open maps"))
                all.forEach { (k, v) -> out(Aliases.shown(k, v, k in eager), LogContext.of(LogContext.COMMAND to k)) }
            }

            is Aliases.Request.Show -> prefs.alias(request.name)
                ?.let { out(Aliases.shown(request.name, it, prefs.isEager(request.name))) } ?: error("No alias '${request.name}'")

            Aliases.Request.Usage -> error(USAGE)
            is Aliases.Request.BadName -> error(USAGE)
            is Aliases.Request.BuiltIn -> error(builtIn(request.name))
            is Aliases.Request.Loop -> error(loop(request))
            is Aliases.Request.UnknownOption -> error(unknownOption(request.word))
            is Aliases.Request.Define -> {
                prefs.setAlias(request.name, request.expansion, request.eager)
                info("Alias " + Aliases.shown(request.name, request.expansion, request.eager))
            }
        }
    }

    fun unalias(args: List<String>) {
        if (args.isEmpty()) return usage("unalias")
        // They are kept in lowercase, and run in any case.
        val names = args.map { it.lowercase() }.distinct()
        // All of them or none.
        names.firstOrNull { prefs.alias(it) == null }?.let { return error("No alias '$it'") }
        names.forEach {
            prefs.setAlias(it, null)
            info("Removed alias $it")
        }
    }

    companion object {
        /** The error for a misspelt --eager, such as `--eagr` ([Aliases.misspelt]). */
        fun unknownOption(word: String) = "alias: unknown option $word\nDid you mean ${Aliases.EAGER}?"

        const val USAGE = "Usage: alias <name> = <command> [--eager]"

        /** The error for an alias named after a built-in command. */
        fun builtIn(name: String) = "'$name' is a built-in command\nIt can't be an alias"

        /** The error for an alias that leads back to itself. */
        fun loop(request: Aliases.Request.Loop) =
            "'${request.name}' would lead back to itself through '${request.via}'\nAn alias can't go in a circle"
    }
}
