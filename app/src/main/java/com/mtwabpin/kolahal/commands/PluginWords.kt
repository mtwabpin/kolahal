// REVIEWED: no
package com.mtwabpin.kolahal.commands

/**
 * Where a command line names the plugin [name]: as its command (`habits today`), or as a word of a command that takes a
 * plugin (`gui habits`, `plugin run habits`). Your rules, aliases, gestures and header taps are such lines, and this is how
 * they follow a plugin that is renamed or deleted (`PluginMentions`, in data). It reads a line as the dispatcher does: each
 * command of a `&&` line, its filters apart. Pure, so it is tested on the JVM.
 *
 * - [command]: whether the plugin runs by its name.
 * - [aliases]: your aliases, each with what it stands for. One of the plugin's name wins over it.
 * - [reserved]: the names of commands, which win over both ([TtyCommands.reserved]).
 * - [opensApp]: whether a name typed alone opens an app of that name, and not the plugin.
 */
class PluginWords(
    private val name: String,
    private val command: Boolean,
    private val aliases: Map<String, String>,
    private val reserved: Set<String>,
    private val opensApp: (String) -> Boolean = { false },
) {
    /** One place in a line: where the name starts, and whether it is the command itself, with nothing after it ([alone]). */
    private class Place(val at: Int, val first: Boolean, val alone: Boolean)

    /**
     * [line] with the name [to] wherever it names the plugin. Where [to] by itself would be something else, an alias or an
     * app, it is `plugin run <to>`. [winning]: the first words that aren't the plugin's.
     */
    fun renamed(line: String, to: String, winning: Set<String> = aliases.keys): String {
        val out = StringBuilder(line)
        for (place in places(CommandParsing.spaces(line), winning).asReversed()) {
            val taken = place.first && (to in winning || place.alone && opensApp(to))
            out.replace(place.at, place.at + name.length, if (taken) "plugin run $to" else to)
        }
        return out.toString()
    }

    /** What the alias [alias] stands for, with the name [to] as in [renamed]. Its own name in it is no alias: it isn't expanded again there. */
    fun renamedIn(alias: String, to: String): String = renamed(aliases.getValue(alias), to, aliases.keys - alias)

    /** Whether [line] names the plugin, itself or through your aliases. */
    fun isIn(line: String): Boolean = isIn(line, aliases)

    private fun isIn(line: String, left: Map<String, String>): Boolean {
        val text = CommandParsing.spaces(line)
        return places(text, left.keys).isNotEmpty() || Chains.split(text).any { part ->
            val said = Pipes.spaced(part)
            val alias = aliasOf(said.substringBefore(' '), left.keys)
            // Without that alias from here on: a name isn't expanded again in what it stands for, so this ends.
            alias != null && isIn(left.getValue(alias) + " " + said.substringAfter(' ', ""), left - alias)
        }
    }

    /** The alias among [names] that the first word [head] is, or null: a command of that name wins. */
    private fun aliasOf(head: String, names: Set<String>): String? =
        if (head.lowercase() in reserved) null else head.takeIf { it in names } ?: head.lowercase().takeIf { it in names }

    /** Each place in [text] that names the plugin, in order. */
    private fun places(text: String, winning: Set<String>): List<Place> {
        val ands = Chains.separators(text)
        val starts = listOf(0) + ands.map { it + Chains.AND.length }
        return starts.zip(ands + text.length).flatMap { (from, end) -> inCommand(text.substring(from, end), from, winning) }
    }

    /** The places in [part], one command of a line, which starts at [from] in it. */
    private fun inCommand(part: String, from: Int, winning: Set<String>): List<Place> {
        val typed = part.trimStart()
        val start = from + part.length - typed.length
        // The first stage is the command: it is the start of what was typed, up to the first filter.
        val words = WORD.findAll(Pipes.split(typed).firstOrNull() ?: return emptyList()).toList()
        val head = words.firstOrNull()?.value ?: return emptyList()
        if (aliasOf(head, winning) != null) return emptyList()
        if (head.lowercase() == name) {
            val alone = words.size == 1
            val runs = command && name !in reserved && !(alone && opensApp(name))
            return if (runs) listOf(Place(start, first = true, alone)) else emptyList()
        }
        val sub = words.getOrNull(1)?.value?.lowercase()
        val named = when (InstantRun.canonical(head)) {
            "gui" -> if (name in SCREENS || name in reserved) emptyList() else words.drop(1).take(1)
            "tty" -> if (name in TtyCommands.SCREENS) emptyList() else words.drop(1).take(1)
            "follow" -> words.drop(1).take(1)
            "plugin", "plugins" -> if (sub in NOT_YOURS) emptyList() else words.drop(2).let { if (sub in SEVERAL) it else it.take(1) }
            else -> emptyList()
        }
        return named.filter { it.value.lowercase().removeSuffix(".lua").removeSuffix(".js") == name }
            .map { Place(start + it.range.first, first = false, alone = false) }
    }

    companion object {
        private val WORD = Regex("\\S+")

        /** The names of `gui`'s screens that are no command's, so a plugin may have one: `gui rules` opens the screen all the same (GuiScreensTest). */
        internal val SCREENS = setOf("totp", "2fa", "rules")

        /** The words after `plugin` that take the name of a plugin to come, or of a source. */
        private val NOT_YOURS = setOf("get", "install", "new", "source", "sources", "import")

        /** Those that take the names of several plugins. */
        private val SEVERAL = setOf("on", "enable", "off", "disable", "pin", "unpin")
    }
}
