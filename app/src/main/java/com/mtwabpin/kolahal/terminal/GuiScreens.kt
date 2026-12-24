// LAST_UPDATED: [2026-12-24 Thu 12:19]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.script.ScriptMeta

/**
 * The screens that open in a window of their own, as a separate app would: Notes, Todo, Reminders, Usage,
 * Feeds (every feed's items on one page), 2FA codes and Agenda.
 * - Each window is a task of its own, with its own card in Recents named after it. Going home closes
 *   nothing: Recents, the quick switch and split screen go between home and these windows.
 * - Opening one again brings its window to the front as it was left. There is one window for each.
 * - Back on its first page closes the window.
 *
 * Why not pages of the pages' window ([com.mtwabpin.kolahal.ui.PagesActivity]), as Settings is. That
 * window shows one page at a time behind one card in Recents: Settings, Plugins, Shaders and the other
 * pages that change home. These screens are used beside home and beside each other, so each has a card.
 *
 * The view layer opens them (`ui/GuiWindows.kt`): the terminal asks for one by [UiEvent.OpenWindow].
 */
enum class GuiWindow { NOTES, TODO, REMINDERS, USAGE, FEEDS, TOTP, AGENDA }

/**
 * The screens `gui <name>` opens, in both home styles. `gui` alone lists them.
 * - `notes`, `todo`, `reminders`, `usage`, `feeds`, `totp` (also `2fa`) and `agenda` each open in a window of their own ([GuiWindow]), drawn
 *   with the same frame ([com.mtwabpin.kolahal.ui.CommandScreen]): a top bar with Back and the
 *   title, and no tab bar. They have no tab beside Settings and no row in it. Only `gui` opens them:
 *   the plain words `notes`, `todo`, `reminders`, `usage` and `agenda` write in the log instead, and `feeds` opens the
 *   Feeds tab, with the subscriptions and their settings.
 * - `config` is a page of the pages' window, as Settings is ([screen]): every setting with its controls. Only
 *   `gui` opens it; the plain word `config` opens Settings.
 * - `alias` is a page of that window too: your aliases, to add and edit. The plain word `alias` lists them
 *   in the log.
 * - `settings`, `plugins`, `shaders`, `widgets`, `setup` and `tour` have a plain word that opens
 *   them too. `gui <name>` runs that word with no arguments, so both do the same thing; when the
 *   word is turned off (commands.off), `gui` doesn't offer or open it either. The word's other
 *   names ([com.mtwabpin.kolahal.commands.CommandCatalog.SYNONYMS]) open it too (`gui scripts`), but aren't offered.
 *
 * A new screen of the first kind is an entry with its [GuiWindow] in [ALL], a value in [GuiWindow],
 * and its activity, which `ui/GuiWindows.kt` and the manifest name (docs/developing.org says how).
 * One of the second kind is an entry without a window, named as its command. The `gui` command, its
 * completion and its listing read [ALL].
 */
object GuiScreens {
    /**
     * A screen that `gui [name]` opens, and [what] it is, in a few words, for the listing. [icon] is
     * its own picture beside its name in the suggestions, a drawable, so the screens are told apart
     * at a glance. [window] is the window only `gui` opens, [screen] the page of the pages' window only `gui`
     * opens; both null when the plain command [name] opens it, and `gui` runs it. [aka]: other names that open the same screen (`2fa` for `totp`). They
     * are offered in completion; the listing and its error name only [name].
     */
    data class Entry(
        val name: String,
        val what: String,
        val icon: Int,
        val window: GuiWindow? = null,
        val screen: Screen? = null,
        val aka: List<String> = emptyList(),
    ) {
        /** [name], then [aka]. */
        val names: List<String> get() = listOf(name) + aka
    }

    private val PLAIN: List<Entry> = listOf(
        Entry("notes", "Your notes, to read, search and edit", R.drawable.ic_edit, GuiWindow.NOTES),
        Entry("todo", "Your todo list, to tick, add and edit", R.drawable.ic_done_all, GuiWindow.TODO),
        Entry("reminders", "Your reminders, to add, edit and snooze", R.drawable.ic_alarm, GuiWindow.REMINDERS),
        Entry("usage", "Android's usage buckets, as Android keeps them", R.drawable.ic_schedule, GuiWindow.USAGE),
        Entry("feeds", "Every feed's items, newest first", R.drawable.ic_rss, GuiWindow.FEEDS),
        Entry("totp", "2FA codes, behind the phone's unlock", R.drawable.ic_key, GuiWindow.TOTP, aka = listOf("2fa")),
        Entry("config", "Every setting, with its controls", R.drawable.ic_tune, screen = Screen.CONFIG),
        Entry("alias", "Your aliases, to add and edit", R.drawable.ic_shortcut, screen = Screen.ALIASES),
        // After config and alias: the quick menu's Screens shows the first eight.
        Entry("agenda", "Your calendar's next 14 days", R.drawable.ic_calendar, GuiWindow.AGENDA),
        Entry("settings", "Kolahal settings", R.drawable.ic_settings),
        Entry("plugins", "Plugin manager: import files, timers", R.drawable.ic_extension),
        Entry("shaders", "Shaders: use one, add your own, get more", R.drawable.ic_shader),
        Entry("widgets", "Arrange widgets: add, resize and arrange them", R.drawable.ic_widgets),
        Entry("setup", "Setup checklist", R.drawable.ic_rule),
        Entry("tour", "How Kolahal works, a page at a time", R.drawable.ic_book),
    )

    private val WITH_PLANS: List<Entry> = PLAIN.map {
        if (it.window == GuiWindow.AGENDA) it.copy(what = "Events, reminders and todos of the next 14 days") else it
    }

    /** The screens, in order. With Lab's reminders and todos in the agenda, its entry says so. */
    val ALL: List<Entry> get() = if (Lab.has(Lab.Feature.AGENDA)) WITH_PLANS else PLAIN

    /** The names, in order: the windows, then the screens that have a plain word. Other names ([Entry.aka]) aren't here. */
    val names: List<String> get() = ALL.map { it.name }

    /**
     * The screen called [name], or one of its other names ([Entry.aka]), whatever its case, or null.
     * A plain word's other name as a command ([plainWord]) gives its screen too: `scripts` gives `plugins`.
     */
    fun named(name: String): Entry? =
        ALL.firstOrNull { e -> e.names.any { it.equals(name, ignoreCase = true) } } ?: plainWord(ALL, name)

    /**
     * The entry of [entries] that a plain word opens, when [name] is another name of that word as a
     * command ([com.mtwabpin.kolahal.commands.CommandCatalog.SYNONYMS]): `scripts` for `plugins`. Such
     * a name opens the screen when typed in full, and completion doesn't offer it. Null otherwise.
     */
    fun plainWord(entries: List<Entry>, name: String): Entry? {
        val command = com.mtwabpin.kolahal.commands.InstantRun.canonical(name)
        if (command == name.lowercase()) return null
        return entries.firstOrNull { it.window == null && it.screen == null && it.name == command }
    }

    /** The entries `gui` offers and opens while the commands in [off] are turned off: a plain word that is off isn't one. */
    fun offered(off: Set<String>): List<Entry> =
        ALL.filter { it.window != null || it.screen != null || !com.mtwabpin.kolahal.commands.CommandsOff.isOff(it.name, off) }

    /** What the listing says of a plugin's page. */
    const val PAGE_WHAT = "A plugin's page"

    /**
     * The plugins whose page `gui <name>` opens: each with an `@page`
     * line, its page switched on ([Script.pageOn]), and a name that no entry of [offered] has, as a
     * built-in screen wins.
     */
    fun pagePlugins(scripts: List<Script>, offered: List<Entry>): List<Script> =
        scripts.filter { s -> s.pageOn && ScriptMeta.parse(s.code).page != null && offered.none { s.name.lowercase() in it.names } }
}
