/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.terminal

/**
 * The screens `gui <name>` opens, in both home styles. `gui` alone lists them.
 * - `notes`, `todo` and `usage` open only this way: their plain words write in the log instead. They
 *   have no tab beside Settings and no row in it, and each is drawn with the same frame
 *   ([com.mtwabpin.kolahal.ui.CommandScreen]): a top bar with Back and the title, and no tab bar.
 * - `settings`, `scripts`, `shaders`, `feeds`, `widgets`, `setup` and `tour` have a plain word that
 *   opens them too. `gui <name>` runs that word with no arguments, so both do the same thing; when
 *   the word is turned off (commands.off), `gui` doesn't offer or open it either.
 *
 * A new screen of the first kind is an entry with its [Screen] in [ALL], a value in [Screen] and its
 * branch in MainActivity, which the compiler asks for. One of the second kind is an entry without a
 * screen, named as its command. The `gui` command, its completion and its listing read [ALL].
 */
object GuiScreens {
    /**
     * A screen that `gui [name]` opens, and [what] it is, in a few words, for the listing. [screen]
     * is the screen only `gui` opens; null when the plain command [name] opens it, and `gui` runs it.
     */
    data class Entry(val name: String, val what: String, val screen: Screen? = null)

    val ALL: List<Entry> = listOf(
        Entry("notes", "Your notes, to read, search and edit", Screen.NOTES),
        Entry("todo", "Your todo list, to tick, add and edit", Screen.TODO),
        Entry("usage", "Android's usage buckets, as Android keeps them", Screen.USAGE),
        Entry("settings", "Kolahal settings"),
        Entry("scripts", "Script manager: import files, timers"),
        Entry("shaders", "Shaders: use one, add your own, get more"),
        Entry("feeds", "Feed manager: add, intervals, notifications, OPML"),
        Entry("widgets", "Arrange widgets: add, resize and arrange them"),
        Entry("setup", "Setup checklist"),
        Entry("tour", "How Kolahal works, a page at a time"),
    )

    /** The names, in order: `notes`, `todo`, `usage`, then the screens that have a plain word. */
    val names: List<String> get() = ALL.map { it.name }

    /** The screen called [name], whatever its case, or null. */
    fun named(name: String): Entry? = ALL.firstOrNull { it.name.equals(name, ignoreCase = true) }

    /** The entries `gui` offers and opens while the commands in [off] are turned off: a plain word that is off isn't one. */
    fun offered(off: Set<String>): List<Entry> =
        ALL.filter { it.screen != null || !com.mtwabpin.kolahal.commands.CommandsOff.isOff(it.name, off) }
}
