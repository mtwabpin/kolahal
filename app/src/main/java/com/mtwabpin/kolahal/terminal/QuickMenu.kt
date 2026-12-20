// LAST_UPDATED: [2026-12-20 Sun 09:56]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandCatalog
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.TtyCommands

/**
 * What Lab's quick menu holds ([com.mtwabpin.kolahal.data.Lab.Feature.QUICK_MENU]): four sections, each with its items.
 * An item runs its [Item.line] as if it were typed and Enter pressed. For now the sections are fixed; a page to choose
 * them may come later.
 */
object QuickMenu {
    /** An item of a section: its [label] on the ring, and the [line] it runs. Null: it does nothing ("None yet"). */
    data class Item(val label: String, val line: String?)

    /**
     * A section of the inner ring: its [label], its [icon] (a drawable) and its [items], never empty. The ring shows
     * [short], which fits its wedge under the icon; [label] is what a screen reader says.
     */
    data class Section(val label: String, val icon: Int, val items: List<Item>, val short: String = label)

    /** The most items a section shows on the outer ring at once. More go on further pages, behind "More…". */
    const val MAX_ITEMS = 8

    /** What fills the Commands section after your most used lines ([commands]): device toggles, then two more. */
    val FILL = listOf("torch", "wifi", "bt", "dnd", "timer 5m", "usage")

    /** How many times a line must have been typed to count as one of your most used. */
    const val MIN_USES = 2

    /** What an empty section shows. */
    val NONE = Item("None yet", null)

    /**
     * The four sections, in their order on the ring:
     * - Plugins: your command [scripts] that the style offers, the ones with a [pinned] line first, then by name.
     * - Commands: [commands], from your [used] lines.
     * - Aliases: your [aliases], A–Z; an alias runs its name.
     * - Screens: the first [MAX_ITEMS] pages `gui` offers ([GuiScreens.offered]), each `gui <name>`.
     * [off] is the commands turned off (commands.off), [tty] whether home is in the tty style.
     */
    fun sections(off: Set<String>, used: List<String>, aliases: Collection<String>, scripts: List<String>, pinned: Set<String>, tty: Boolean): List<Section> =
        listOf(
            Section(
                "Plugins",
                R.drawable.ic_extension,
                scripts.sortedWith(compareBy<String> { it !in pinned }.thenBy(String.CASE_INSENSITIVE_ORDER) { it }).map { Item(it, it) },
            ),
            Section("Commands", R.drawable.ic_terminal, used.map { Item(it, it) }, short = "Cmds"),
            Section("Aliases", R.drawable.ic_shortcut, aliases.sortedWith(String.CASE_INSENSITIVE_ORDER).map { Item(it, it) }),
            Section("Screens", R.drawable.ic_fullscreen, GuiScreens.offered(off).take(MAX_ITEMS).map { Item(label(it), "gui ${it.name}") }),
        ).map { if (it.items.isEmpty()) it.copy(items = listOf(NONE)) else it }

    /**
     * The Commands section: your most used lines, then [FILL], [MAX_ITEMS] in all. [counts] is how often each line was
     * typed, as the log keeps them. A line counts once it was typed [MIN_USES] times, spaces tidied ([normal]). Left
     * out: `gui …` lines (Screens has them), alias names (Aliases has them), and what one tap could do harm with
     * ([harmful]). A line and a [FILL] line show only when their command is not turned off ([off]) and is offered in the
     * style ([offered]): in the gui style, no tty-only command and none of the [screens] (scripts that draw a screen).
     * A [FILL] line also needs its command in this build.
     */
    fun commands(
        counts: Map<String, Int>,
        off: Set<String>,
        aliases: Map<String, String>,
        tty: Boolean,
        screens: Set<String> = emptySet(),
    ): List<String> {
        val tidy = HashMap<String, Int>()
        for ((line, n) in counts) normal(line).takeIf { it.isNotEmpty() }?.let { tidy[it] = (tidy[it] ?: 0) + n }
        val used = tidy.entries
            .filter { (line, n) ->
                val first = line.substringBefore(' ')
                n >= MIN_USES && InstantRun.canonical(first) != "gui" && line !in aliases && !harmful(line, aliases) &&
                    offered(first, off, tty) && (tty || screens.none { it.equals(first, ignoreCase = true) })
            }
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }
        val fill = FILL.filter { line ->
            val first = line.substringBefore(' ')
            InstantRun.canonical(first) in CommandCatalog.COMMAND_NAMES && offered(first, off, tty)
        }
        return (used + fill).distinct().take(MAX_ITEMS)
    }

    /** Whether the command [first] (a line's first word) is offered: not turned off ([off]), and not tty-only in the gui style. */
    private fun offered(first: String, off: Set<String>, tty: Boolean): Boolean {
        val head = InstantRun.canonical(first)
        return !CommandsOff.isOff(head, off) && (tty || head !in TtyCommands.ONLY)
    }

    /** [line] trimmed, its runs of spaces made one. */
    fun normal(line: String): String = line.trim().split(Regex("\\s+")).joinToString(" ")

    /**
     * The commands one tap on could do harm with: calls and messages, uninstalling, clearing the log, switching a
     * profile, and losing an alias or the running app. The rest of [CommandCatalog.SENSITIVE] is there so a prefix never
     * runs it; a whole line of it, tapped, does what Enter does.
     */
    private val HARM = setOf("call", "sms", "uninstall", "clear", "work", "private", "unalias", "restart")

    /**
     * Whether one tap on [line] could do harm: a command of it is one of [HARM], opens a shortcut (`open phone:mom`, which
     * may place a call) or resumes a profile (`--resume`), or sets a script's secret. An alias is followed to what it
     * stands for ([aliases], up to 5 levels).
     */
    fun harmful(line: String, aliases: Map<String, String>, depth: Int = 0): Boolean =
        depth > 5 || Chains.split(CommandParsing.spaces(line)).flatMap { it.split('|') }.any { part ->
            val words = part.trim().split(' ').filter { it.isNotEmpty() }
            val first = words.firstOrNull() ?: return@any false
            aliases[first]?.let { return@any harmful((listOf(it) + words.drop(1)).joinToString(" "), aliases, depth + 1) }
            val head = InstantRun.canonical(first)
            val args = words.drop(1)
            head in HARM || (head == "open" && (args.any { ':' in it } || "--resume" in args)) ||
                (head == "plugin" && args.firstOrNull()?.lowercase() == "secret")
        }

    /** A page's name on the ring: `totp` shows as 2FA, its other name; the rest capitalized. */
    private fun label(entry: GuiScreens.Entry): String =
        if (entry.name == "totp") "2FA" else entry.name.replaceFirstChar { it.uppercaseChar() }

    /**
     * The items of a section with [count] items shown on page [page]: their indexes, and whether "More…" is last.
     * Up to [MAX_ITEMS] fit on one page; more show [MAX_ITEMS] - 1 at a time, with "More…" for the next page.
     */
    fun page(count: Int, page: Int): Pair<IntRange, Boolean> {
        if (count <= MAX_ITEMS) return 0 until count to false
        val per = MAX_ITEMS - 1
        val pages = (count + per - 1) / per
        val p = page.mod(pages)
        return p * per until minOf(count, (p + 1) * per) to true
    }
}
