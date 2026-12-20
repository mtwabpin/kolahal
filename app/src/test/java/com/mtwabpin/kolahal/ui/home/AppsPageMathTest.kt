// LAST_UPDATED: [2026-12-20 Sun 17:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.apps.ProfileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lab's Apps page ([AppsPageMath]): bottom-up, its apps under letters, the profiles last (at the top), and its search. */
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

    /**
     * Each item as a short word, from the bottom up as [AppsPlan.items] are: a heading as `[A]` or `[WORK]`, a row as
     * its app's name, a grid row as its names from the left.
     */
    private fun AppsPlan<App>.words() = items.map {
        when (it) {
            is AppsItem.Heading -> "[${it.profile?.name ?: it.letter}]"
            is AppsItem.Row -> it.app.label
            is AppsItem.Cells -> it.apps.joinToString("|") { a -> a.label }
        }
    }

    /** The same words as the page shows them from the top down: the list is bottom-up. */
    private fun AppsPlan<App>.fromTop() = words().reversed()

    /**
     * The list, bottom-up: `#` at the bottom, then A–Z upward as the app selector sorts them (accents taken off); an app
     * clone's with the personal ones; the work profile's then the private space's at the top. Read from the top, each
     * heading is over its apps, and they go A–Z from the top down.
     */
    @Test
    fun theListRunsBottomUpWithEachHeadingOverItsApps() {
        val p = plan(AppsLayout.LIST)
        assertEquals(
            listOf("2048", "[#]", "Chrome", "Camera", "Calendar", "[C]", "Ébène", "[E]", "Maps", "[M]", "Slack", "Calendar", "[WORK]", "Bank", "[PRIVATE]"),
            p.words(),
        )
        assertEquals(
            listOf("[PRIVATE]", "Bank", "[WORK]", "Calendar", "Slack", "[M]", "Maps", "[E]", "Ébène", "[C]", "Calendar", "Camera", "Chrome", "[#]", "2048"),
            p.fromTop(),
        )
        // The strip goes to the bottom of each letter's apps, which then sit above the search field.
        assertEquals(listOf('#' to 0, 'C' to 2, 'E' to 6, 'M' to 8), p.letters)
        // The rows of a letter go together, numbered from the top, for their shapes: Calendar is the top one.
        val c = p.items.filterIsInstance<AppsItem.Row<*>>().filter { (it.app as App).let { a -> a.label.startsWith("C") && a.kind != ProfileKind.WORK } }
        assertEquals(listOf("Chrome" to 2, "Camera" to 1, "Calendar" to 0), c.map { (it.app as App).label to it.index })
        assertTrue(c.all { it.count == 3 })
        // Every key once.
        assertEquals(p.items.size, p.items.map { it.key }.toSet().size)
    }

    /** By letter: the same headings, each over its apps in rows of four, the first row under the heading. */
    @Test
    fun theGridByLetterHasLettersAndRowsOfFour() {
        val many = (1..6).map { App("Cam $it") } + App("Maps")
        val p = plan(AppsLayout.GRID_LETTERS, many)
        assertEquals(listOf("Cam 5|Cam 6", "Cam 1|Cam 2|Cam 3|Cam 4", "[C]", "Maps", "[M]"), p.words())
        assertEquals(listOf("[M]", "Maps", "[C]", "Cam 1|Cam 2|Cam 3|Cam 4", "Cam 5|Cam 6"), p.fromTop())
        assertEquals(listOf('C' to 0, 'M' to 3), p.letters)
    }

    /**
     * The plain grid: no letter headings, all the apps together, the first ones in its bottom row; a letter is at the
     * row with its first app. The profiles above it, under their headings.
     */
    @Test
    fun theGridHasNoLetters() {
        val p = plan(AppsLayout.GRID)
        assertTrue(p.items.none { it is AppsItem.Heading && it.letter != null })
        assertEquals(listOf("2048|Calendar|Camera|Chrome", "Ébène|Maps", "Calendar|Slack", "[WORK]", "Bank", "[PRIVATE]"), p.words())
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

    /** The page while searching: the matches alone, the best at the bottom, no headings and no letters on the strip. */
    @Test
    fun foundHasTheBestAtTheBottom() {
        val found = listOf(App("Camera"), App("Calendar"))
        val list = AppsPageMath.found(found, { it.key }, AppsLayout.LIST)
        assertEquals(listOf("Camera", "Calendar"), list.words())
        assertEquals(listOf("Calendar", "Camera"), list.fromTop())
        // The best is the bottom row of the two, for its shape.
        assertEquals(listOf(1, 0), list.items.map { (it as AppsItem.Row<*>).index })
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
