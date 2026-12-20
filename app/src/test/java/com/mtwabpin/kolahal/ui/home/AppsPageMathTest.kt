// LAST_UPDATED: [2026-12-20 Sun 17:47]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.apps.ProfileKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Lab's Apps page ([AppsPageMath]): from the top under room to pull it down, its apps under letters, the profiles last, and its search at the bottom. */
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
     * Each item as a short word, from the top: the room above the first heading as `(room)`, a heading as `[A]` or
     * `[WORK]`, a row as its app's name, a grid row as its names from the left.
     */
    private fun AppsPlan<App>.words() = items.map {
        when (it) {
            AppsItem.Room -> "(room)"
            is AppsItem.Heading -> "[${it.profile?.name ?: it.letter}]"
            is AppsItem.Row -> it.app.label
            is AppsItem.Cells -> it.apps.joinToString("|") { a -> a.label }
        }
    }

    /**
     * The list, from the top: room to pull it down, then `#` and A–Z as the app selector sorts them (accents taken
     * off), a heading over each letter's apps; an app clone's with the personal ones; the work profile's then the
     * private space's at the bottom, each under its heading. The page opens past the room.
     */
    @Test
    fun theListRunsFromTheTopUnderRoomToPullItDown() {
        val p = plan(AppsLayout.LIST)
        assertEquals(
            listOf("(room)", "[#]", "2048", "[C]", "Calendar", "Camera", "Chrome", "[E]", "Ébène", "[M]", "Maps", "[WORK]", "Calendar", "Slack", "[PRIVATE]", "Bank"),
            p.words(),
        )
        assertEquals(1, p.start)
        // The strip brings each letter's heading to the middle.
        assertEquals(listOf('#' to 1, 'C' to 3, 'E' to 7, 'M' to 9), p.letters)
        assertTrue(p.letters.all { (letter, place) -> p.items[place] == AppsItem.Heading(letter, null) })
        // The rows of a letter go together, numbered from the top, for their shapes.
        val c = p.items.filterIsInstance<AppsItem.Row<*>>().filter { (it.app as App).let { a -> a.label.startsWith("C") && a.kind != ProfileKind.WORK } }
        assertEquals(listOf("Calendar" to 0, "Camera" to 1, "Chrome" to 2), c.map { (it.app as App).label to it.index })
        assertTrue(c.all { it.count == 3 })
        // Every key once.
        assertEquals(p.items.size, p.items.map { it.key }.toSet().size)
    }

    /** By letter: the same headings, each over its apps in rows of four, a short row last. */
    @Test
    fun theGridByLetterHasLettersAndRowsOfFour() {
        val many = (1..6).map { App("Cam $it") } + App("Maps")
        val p = plan(AppsLayout.GRID_LETTERS, many)
        assertEquals(listOf("(room)", "[C]", "Cam 1|Cam 2|Cam 3|Cam 4", "Cam 5|Cam 6", "[M]", "Maps"), p.words())
        assertEquals(listOf('C' to 1, 'M' to 4), p.letters)
    }

    /**
     * The plain grid: no letter headings, all the apps together, the first ones in its top row; a letter is at the row
     * with its first app. The profiles under it, under their headings.
     */
    @Test
    fun theGridHasNoLetters() {
        val p = plan(AppsLayout.GRID)
        assertTrue(p.items.none { it is AppsItem.Heading && it.letter != null })
        assertEquals(listOf("(room)", "2048|Calendar|Camera|Chrome", "Ébène|Maps", "[WORK]", "Calendar|Slack", "[PRIVATE]", "Bank"), p.words())
        assertEquals(listOf('#' to 1, 'C' to 1, 'E' to 2, 'M' to 2), p.letters)
    }

    /** With no apps there is nothing, not even the room. */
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
        // The matches run bottom-up: from the top, the best is last.
        assertEquals(listOf("Calendar", "Camera"), list.words().reversed())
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
