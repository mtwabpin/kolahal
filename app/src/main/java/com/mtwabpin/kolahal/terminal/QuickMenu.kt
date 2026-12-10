// LAST_UPDATED: [2026-12-10 Thu 15:01]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.CommandCatalog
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

    /** A section of the inner ring: its [label], its [icon] (a drawable) and its [items]. Never empty. */
    data class Section(val label: String, val icon: Int, val items: List<Item>)

    /** The most items a section shows on the outer ring at once. More go on further pages, behind "More…". */
    const val MAX_ITEMS = 8

    /** The commands the Commands section offers, those this build has and that aren't sensitive ([commands]). */
    val COMMANDS = listOf("torch", "wifi", "bt", "dnd", "battery", "weather", "timer 5m", "usage")

    /** What an empty section shows. */
    val NONE = Item("None yet", null)

    /**
     * The four sections, in their order on the ring:
     * - Screens: the first [MAX_ITEMS] pages `gui` offers ([GuiScreens.offered]), each `gui <name>`.
     * - Commands: [commands].
     * - Aliases: your [aliases], A–Z; an alias runs its name.
     * - Scripts: your command [scripts] that the style offers, the ones with a [pinned] line first, then by name.
     * [off] is the commands turned off (commands.off), [tty] whether home is in the tty style.
     */
    fun sections(off: Set<String>, aliases: Collection<String>, scripts: List<String>, pinned: Set<String>, tty: Boolean): List<Section> =
        listOf(
            Section("Screens", R.drawable.ic_fullscreen, GuiScreens.offered(off).take(MAX_ITEMS).map { Item(label(it), "gui ${it.name}") }),
            Section("Commands", R.drawable.ic_terminal, commands(off, tty).map { Item(it, it) }),
            Section("Aliases", R.drawable.ic_shortcut, aliases.sortedWith(String.CASE_INSENSITIVE_ORDER).map { Item(it, it) }),
            Section(
                "Scripts",
                R.drawable.ic_code,
                scripts.sortedWith(compareBy<String> { it !in pinned }.thenBy(String.CASE_INSENSITIVE_ORDER) { it }).map { Item(it, it) },
            ),
        ).map { if (it.items.isEmpty()) it.copy(items = listOf(NONE)) else it }

    /** [COMMANDS] that are built-in commands of this build, not turned off ([off]), offered in the style and not sensitive. */
    fun commands(off: Set<String>, tty: Boolean): List<String> = COMMANDS.filter { line ->
        val head = InstantRun.canonical(line.substringBefore(' '))
        head in CommandCatalog.COMMAND_NAMES && !CommandsOff.isOff(head, off) && (tty || head !in TtyCommands.ONLY) &&
            !InstantRun.isSensitive(line, tty)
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
