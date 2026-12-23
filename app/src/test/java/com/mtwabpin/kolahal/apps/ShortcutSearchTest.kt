// LAST_UPDATED: [2026-12-24 Thu 00:06]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

import org.junit.Assert.assertEquals
import org.junit.Test

/** App shortcuts found by what is typed, and their order. */
class ShortcutSearchTest {
    private fun shortcut(app: String, label: String, long: String = "", rank: Int = 0) =
        NamedShortcut(app, Fuzzy.fold(app).split(' '), label, long, rank)

    private val all = listOf(
        shortcut("Browser", "New tab", rank = 0),
        shortcut("Browser", "Incognito tab", "New Incognito tab", rank = 1),
        shortcut("Tasks", "New task"),
        shortcut("Mail", "Compose"),
        shortcut("Maps", "Home", rank = 0),
        shortcut("Maps", "Work", rank = 1),
        shortcut("Google Maps", "Café nearby"),
    )

    private fun find(typed: String, used: Map<String, Double> = emptyMap()) =
        ShortcutSearch.find(all, Fuzzy.fold(typed)) { used[it] ?: 0.0 }.map { "${it.app} › ${it.label}" }

    @Test
    fun byTheirName() {
        assertEquals(listOf("Mail › Compose"), find("compose"))
        assertEquals(listOf("Mail › Compose"), find("Comp"))
        assertEquals(listOf("Browser › New tab", "Tasks › New task", "Browser › Incognito tab"), find("new t"))
        // A later word of the name, and the long name.
        assertEquals(listOf("Browser › New tab", "Browser › Incognito tab"), find("tab"))
        assertEquals(listOf("Browser › Incognito tab"), find("new inc"))
        // Without its accent.
        assertEquals(listOf("Google Maps › Café nearby"), find("cafe"))
    }

    /** With the app's name or its start first, or after. The app's name alone finds the app, not its shortcuts. */
    @Test
    fun withTheAppsName() {
        assertEquals(listOf("Maps › Home"), find("maps ho"))
        assertEquals(listOf("Maps › Work"), find("work ma"))
        assertEquals(listOf("Browser › New tab", "Browser › Incognito tab"), find("bro new"))
        assertEquals(emptyList<String>(), find("maps"))
        assertEquals(emptyList<String>(), find("maps office"))
        // `c` starts a word of New call, but only the app's name for New group.
        val chat = listOf(shortcut("Chat", "New group", rank = 0), shortcut("Chat", "New call", rank = 1))
        assertEquals(listOf("New call", "New group"), ShortcutSearch.find(chat, "chat new c") { 0.0 }.map { it.label })
    }

    /** One letter finds none, nor does the middle of a word or a typing mistake: a slip of a command stays one. */
    @Test
    fun nothingLoose() {
        assertEquals(emptyList<String>(), find("n"))
        assertEquals(emptyList<String>(), find(""))
        assertEquals(emptyList<String>(), find("mpose"))
        assertEquals(emptyList<String>(), find("compoes"))
        assertEquals(emptyList<String>(), find("dentist mon 10:30"))
    }

    /** The better match first, then the app used more. */
    @Test
    fun theOrder() {
        assertEquals(
            listOf("Tasks › New task", "Browser › New tab", "Browser › Incognito tab"),
            find("new t", mapOf("Tasks" to 3.0)),
        )
        // The start of the name goes before a later word of it, however much the other app is used.
        val list = listOf(shortcut("A", "My home"), shortcut("B", "Home page"), shortcut("C", "Home"))
        assertEquals(listOf("C", "B", "A"), ShortcutSearch.find(list, "home") { if (it == "A") 9.0 else 0.0 }.map { it.app })
    }

    /** An app that lists a shortcut twice, by itself and from its manifest, shows it once. */
    @Test
    fun oneRowForOneName() {
        val twice = listOf(shortcut("A", "Scan"), shortcut("A", "scan", rank = 1), shortcut("B", "Scan"))
        assertEquals(listOf("A", "B"), ShortcutSearch.find(twice, "scan") { 0.0 }.map { it.app })
    }
}
