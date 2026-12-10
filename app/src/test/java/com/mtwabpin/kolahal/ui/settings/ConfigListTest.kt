// LAST_UPDATED: [2026-12-10 Thu 12:32]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** `gui config`'s list: the settings grouped by prefix A–Z, the search and the Changed filter, and the subtitle. */
class ConfigListTest {
    private fun bool(key: String) = ConfigKey.Bool(key, true, "help of $key")

    @Test
    fun theSubtitleCountsTheChanged() {
        assertEquals("12 changed", changedSubtitle(12, changedOnly = false))
        assertEquals("Showing 12 changed", changedSubtitle(12, changedOnly = true))
        assertEquals("None changed", changedSubtitle(0, changedOnly = false))
        assertEquals("None changed", changedSubtitle(0, changedOnly = true))
        assertEquals("1 changed", changedSubtitle(1, changedOnly = false))
    }

    /** Groups by the prefix before the first dot, A–Z; keys A–Z inside; keys without a dot in Other, last. */
    @Test
    fun groupsByPrefixAToZ() {
        val keys = listOf(bool("log.wrap"), bool("theme"), bool("header.show"), bool("log.dim"), bool("alpha"), bool("header.left.x"))
        val groups = configGroups(keys)
        assertEquals(listOf("header", "log", "Other"), groups.map { it.first })
        assertEquals(listOf("header.left.x", "header.show"), groups[0].second.map { it.key })
        assertEquals(listOf("log.dim", "log.wrap"), groups[1].second.map { it.key })
        assertEquals(listOf("alpha", "theme"), groups[2].second.map { it.key })
    }

    @Test
    fun withoutPlainKeysThereIsNoOther() {
        assertEquals(listOf("a", "b"), configGroups(listOf(bool("b.x"), bool("a.x"))).map { it.first })
        assertEquals(emptyList<Pair<String, List<ConfigKey<*>>>>(), configGroups(emptyList()))
    }

    /** Every setting is listed once, in its prefix's group, and the groups are in order. */
    @Test
    fun everySettingIsInOneGroup() {
        val groups = configGroups(Keys.ALL)
        val listed = groups.flatMap { it.second }
        assertEquals(Keys.ALL.size, listed.size)
        assertEquals(Keys.ALL.toSet(), listed.toSet())
        val dotted = groups.map { it.first }.filter { it != "Other" }
        assertEquals(dotted.sorted(), dotted)
        for ((name, keys) in groups) {
            assertEquals(keys.map { it.key }.sorted(), keys.map { it.key })
            if (name != "Other") assertTrue(name, keys.all { it.key.startsWith("$name.") })
        }
        // The config-only ones are listed too.
        assertTrue(Keys.LOG_TABLES in groups.single { it.first == "log" }.second)
        assertTrue(Keys.NOTIFS_DISMISS_ON_DELETE in groups.single { it.first == "notifs" }.second)
    }

    /** The search finds a setting by its key, its title or a word of its description, as Settings search does. */
    @Test
    fun theSearchFindsByKeyTitleOrDescription() {
        assertEquals(listOf(Keys.LOG_TABLES), configShown(Keys.ALL, emptySet(), "log.tables", changedOnly = false))
        assertEquals(listOf(Keys.NOTIFS_DISMISS_ON_DELETE), configShown(Keys.ALL, emptySet(), "notifs.dismiss-on-delete", changedOnly = false))
        assertEquals(listOf(Keys.NOTIFS_DISMISS_ON_DELETE), configShown(Keys.ALL, emptySet(), "ongoing", changedOnly = false))
        // Any case, words in any order, blanks around them.
        assertEquals(listOf(Keys.NOTIFS_DISMISS_ON_DELETE), configShown(Keys.ALL, emptySet(), "  MUSIC ongoing ", changedOnly = false))
        assertTrue(Keys.LOG_TABLES in configShown(Keys.ALL, emptySet(), "tables", changedOnly = false))
        assertEquals(emptyList<ConfigKey<*>>(), configShown(Keys.ALL, emptySet(), "zzqx", changedOnly = false))
    }

    @Test
    fun aBlankSearchFindsEverySetting() {
        assertEquals(Keys.ALL, configShown(Keys.ALL, emptySet(), "", changedOnly = false))
        assertEquals(Keys.ALL, configShown(Keys.ALL, emptySet(), "   ", changedOnly = false))
    }

    /** Changed only keeps the changed settings, in the list's order; with a search, those the search finds too. */
    @Test
    fun changedOnlyKeepsTheChanged() {
        val changed = setOf(Keys.LOG_TABLES, Keys.NOTIFS_DISMISS_ON_DELETE, Keys.FONT_SIZE)
        assertEquals(Keys.ALL.filter { it in changed }, configShown(Keys.ALL, changed, "", changedOnly = true))
        assertEquals(listOf(Keys.LOG_TABLES), configShown(Keys.ALL, changed, "log.tables", changedOnly = true))
        assertEquals(emptyList<ConfigKey<*>>(), configShown(Keys.ALL, changed, "log.wrap", changedOnly = true))
        assertEquals(emptyList<ConfigKey<*>>(), configShown(Keys.ALL, emptySet(), "", changedOnly = true))
        // Off, the changed set doesn't narrow anything.
        assertEquals(Keys.ALL, configShown(Keys.ALL, changed, "", changedOnly = false))
    }
}
