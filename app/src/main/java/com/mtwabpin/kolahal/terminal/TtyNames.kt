// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens

/**
 * The full-screen screens `tty` lists and opens: Kolahal's own ([TtyScreens]), then your plugins that
 * draw one (`@uses tty`). A plugin with the name of one of Kolahal's isn't among them: `tty top` is `top`,
 * and `plugin run top` runs the plugin.
 */
object TtyNames {
    /** What `tty <name>` does. */
    sealed interface Answer {
        /** It opens Kolahal's own screen [name]. */
        data class Own(val name: String) : Answer

        /** It runs [script], which opens its screen. */
        data class Plugin(val script: Script) : Answer

        /** The plugin [name] is turned off. */
        data class Off(val name: String) : Answer

        /** There is none by that name: [text] says so, and [copy] is the command it suggests, if any. */
        data class None(val text: String, val copy: String? = null) : Answer
    }

    /** The screens Kolahal had itself before 1.25.0, each now the plugin `tty-<name>` ([Answer.None] says so). */
    val NOW_PLUGINS: Set<String> = setOf("matrix", "pipes", "sl", "clock", "boot")

    /** The plugins among [scripts] that `tty` lists: each draws a screen, is turned on, and has a name of its own. */
    fun plugins(scripts: List<Script>): List<Script> =
        scripts.filter { it.enabled && it.parsed.isScreen && it.name.lowercase() !in TtyScreens.names }

    /** The names `tty` lists, each with a few words on it. */
    fun listed(scripts: List<Script>): List<Pair<String, String>> {
        val shorts = CommandCatalog.COMMANDS.associate { it.name to it.short }
        return TtyScreens.names.map { it to shorts[it].orEmpty() } +
                plugins(scripts).map { it.name to (it.parsed.title ?: it.parsed.description ?: "A plugin's screen") }
    }

    /** What `tty` does with [asked], a name typed in any case, while [scripts] are installed. */
    fun answer(asked: String, scripts: List<Script>): Answer {
        val name = asked.lowercase()
        if (name in TtyScreens.names) return Answer.Own(name)
        fun plugin(named: String) = scripts.firstOrNull { it.name.lowercase() == named && it.parsed.isScreen }
        plugin(name)?.let { return if (it.enabled) Answer.Plugin(it) else Answer.Off(it.name) }
        if (name in NOW_PLUGINS) {
            val now = plugin("tty-$name")
            val (command, what) = when {
                now == null -> "plugin get tty-$name" to "installs it"
                !now.enabled -> "plugin on ${now.name}" to "turns it on"
                else -> now.name to "runs it"
            }
            return Answer.None("$name is a plugin now\n'$command' $what", command)
        }
        return Answer.None("No TTY screen called $name\nScreens: ${listed(scripts).joinToString(", ") { it.first }}")
    }
}
