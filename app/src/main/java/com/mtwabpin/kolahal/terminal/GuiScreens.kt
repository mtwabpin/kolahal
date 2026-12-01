/**
 * Manual Review - Pending
 */
package com.mtwabpin.kolahal.terminal

/**
 * The screens that only a command opens: `gui <name>`, in both home styles. They have no tab beside
 * Settings and no row in it, and each is drawn with the same frame ([com.mtwabpin.kolahal.ui.CommandScreen]):
 * a top bar with Back and the title, and no tab bar. `gui` alone lists them.
 *
 * A new one is an entry in [ALL], a value in [Screen] and its branch in MainActivity, which the
 * compiler asks for. The `gui` command, its completion and its listing read [ALL].
 */
object GuiScreens {
    /** A screen that `gui [name]` opens: [screen], and [what] it is, in a few words, for the listing. */
    data class Entry(val name: String, val screen: Screen, val what: String)

    val ALL: List<Entry> = listOf(
        Entry("notes", Screen.NOTES, "Your notes, to read, search and edit"),
        Entry("todo", Screen.TODO, "Your todo list, to tick, add and edit"),
        Entry("usage", Screen.USAGE, "Android's usage buckets, as Android keeps them"),
    )

    /** The names, in order: `notes`, `todo`, `usage`. */
    val names: List<String> get() = ALL.map { it.name }

    /** The screen called [name], whatever its case, or null. */
    fun named(name: String): Entry? = ALL.firstOrNull { it.name.equals(name, ignoreCase = true) }
}
