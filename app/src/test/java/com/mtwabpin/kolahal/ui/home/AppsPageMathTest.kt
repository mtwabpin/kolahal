// LAST_UPDATED: [2026-12-20 Sun 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.apps.ProfileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lab's Apps page ([AppsPageMath]): its apps under letters, the profiles last, and its search. */
class AppsPageMathTest {
    private data class App(val label: String, val kind: ProfileKind = ProfileKind.PERSONAL) {
        val key get() = "$label@${kind.name}"
    }

    private val apps = listOf(
        App("Maps"), App("Camera"), App("Calendar"), App("2048"), App("Ébène"),
        App("Slack", ProfileKind.WORK), App("Calendar", ProfileKind.WORK),
        App("Bank", ProfileKind.PRIVATE),
        App("Chrome", ProfileKind.CLONE),
    )

    private fun plan(layout: AppsLayout, list: List<App> = apps) =
        AppsPageMath.plan(list, { it.label }, { it.key }, { it.kind }, layout)

    /** Each item as a short word: a heading as `[A]` or `[WORK]`, a row as its app's name, a grid row as its names. */
    private fun AppsPlan<App>.words() = items.map {
        when (it) {
            is AppsItem.Heading -> "[${it.profile?.name ?: it.letter}]"
            is AppsItem.Row -> it.app.label
            is AppsItem.Cells -> it.apps.joinToString("|") { a -> a.label }
        }
    }

    /**
     * The list: `#` first, then A–Z as the app selector sorts them (accents taken off), a heading for each letter; an
     * app clone's with the personal ones; the work profile's then the private space's last, each under its heading.
     */
    @Test
    fun theListHasLettersAndTheProfilesLast() {
        val p = plan(AppsLayout.LIST)
        assertEquals(
            listOf("[#]", "2048", "[C]", "Calendar", "Camera", "Chrome", "[E]", "Ébène", "[M]", "Maps", "[WORK]", "Calendar", "Slack", "[PRIVATE]", "Bank"),
            p.words(),
        )
        // The strip goes to each letter's heading.
        assertEquals(listOf('#' to 0, 'C' to 2, 'E' to 6, 'M' to 8), p.letters)
        // The rows of a letter go together, for their shapes.
        val c = p.items.filterIsInstance<AppsItem.Row<*>>().filter { (it.app as App).let { a -> a.label.startsWith("C") && a.kind != ProfileKind.WORK } }
        assertEquals(listOf(0 to 3, 1 to 3, 2 to 3), c.map { it.index to it.count })
        // Every key once.
        assertEquals(p.items.size, p.items.map { it.key }.toSet().size)
    }

    /** By letter: the same headings, each letter's apps in rows of four. */
    @Test
    fun theGridByLetterHasLettersAndRowsOfFour() {
        val many = (1..6).map { App("Cam $it") } + App("Maps")
        assertEquals(listOf("[C]", "Cam 1|Cam 2|Cam 3|Cam 4", "Cam 5|Cam 6", "[M]", "Maps"), plan(AppsLayout.GRID_LETTERS, many).words())
    }

    /** The plain grid: no letter headings, all the apps together; a letter starts at the row with its first app. */
    @Test
    fun theGridHasNoLetters() {
        val p = plan(AppsLayout.GRID)
        assertTrue(p.items.none { it is AppsItem.Heading && it.letter != null })
        assertEquals(listOf("2048|Calendar|Camera|Chrome", "Ébène|Maps", "[WORK]", "Calendar|Slack", "[PRIVATE]", "Bank"), p.words())
        assertEquals(listOf('#' to 0, 'C' to 0, 'E' to 1, 'M' to 1), p.letters)
    }

    @Test
    fun noAppsNoItems() {
        assertEquals(emptyList<String>(), plan(AppsLayout.LIST, emptyList()).words())
        assertEquals(emptyList<Pair<Char, Int>>(), plan(AppsLayout.GRID, emptyList()).letters)
    }

    private fun search(q: String, list: List<App> = apps) =
        AppsPageMath.search(list, q, { Fuzzy.fold(it.label) }, { Fuzzy.fold(it.label).split(' ', '-', '_', '.') }, { it.kind })
            ?.map { "${it.label}${if (it.kind == ProfileKind.PERSONAL) "" else "/" + it.kind.name.lowercase()}" }

    /** The search: nothing typed is no search; the best matches first, equally good ones A–Z, the same name by profile. */
    @Test
    fun theSearchKeepsTheNamesThatMatchBestFirst() {
        assertNull(search(""))
        assertNull(search("   "))
        // The start of a name before a part of one; a personal app before its work copy.
        assertEquals(listOf("Calendar", "Calendar/work", "Camera"), search("ca"))
        assertEquals(listOf("Maps"), search("maps"))
        // Accents don't count.
        assertEquals(listOf("Ébène"), search("eben"))
        // A word's start: "Google Maps" for "maps", after the name that is "Maps".
        assertEquals(listOf("Maps", "Google Maps"), search("maps", listOf(App("Google Maps"), App("Maps"))))
        // Only names: no package matches.
        assertEquals(emptyList<String>(), search("com.android"))
    }

    /** A typing mistake finds an app only when nothing matches as typed. */
    @Test
    fun aTypingMistakeCountsOnlyWhenNothingElseMatches() {
        assertEquals(listOf("Camera"), search("cmaera"))
        assertEquals(listOf("Calendar", "Calendar/work"), search("calen"))
    }

    /** The page while searching: the matches alone, no headings and no letters on the strip. */
    @Test
    fun foundHasNoHeadings() {
        val found = listOf(App("Camera"), App("Calendar"))
        val list = AppsPageMath.found(found, { it.key }, AppsLayout.LIST)
        assertEquals(listOf("Camera", "Calendar"), list.words())
        assertEquals(emptyList<Pair<Char, Int>>(), list.letters)
        assertEquals(listOf("Camera|Calendar"), AppsPageMath.found(found, { it.key }, AppsLayout.GRID_LETTERS).words())
    }

    @Test
    fun theLayoutIsReadFromItsValue() {
        assertEquals(AppsLayout.LIST, AppsLayout.of("list"))
        assertEquals(AppsLayout.GRID_LETTERS, AppsLayout.of("grid-letters"))
        assertEquals(AppsLayout.GRID, AppsLayout.of("grid"))
        assertEquals(AppsLayout.LIST, AppsLayout.of("other"))
    }
}
