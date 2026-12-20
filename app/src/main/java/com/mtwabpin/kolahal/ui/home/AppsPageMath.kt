// LAST_UPDATED: [2026-12-20 Sun 17:31]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.Fuzzy
import com.mtwabpin.kolahal.apps.ProfileKind

/** How Lab's Apps page lays out the apps (`lab.apps-layout`). */
internal enum class AppsLayout(val value: String) {
    /** A row for each app, with its icon and name, under its letter. */
    LIST("list"),

    /** Icons with their names under them, in rows of [AppsPageMath.COLUMNS], under each letter. */
    GRID_LETTERS("grid-letters"),

    /** One grid of icons, A–Z, with no letters between them. */
    GRID("grid");

    /** Whether the apps show as icons in rows of [AppsPageMath.COLUMNS]. */
    val grid: Boolean get() = this != LIST

    /** Whether the apps are under letter headings. */
    val letters: Boolean get() = this != GRID

    companion object {
        /** The layout `lab.apps-layout`'s [value] names; the list for anything else. */
        fun of(value: String): AppsLayout = entries.firstOrNull { it.value == value } ?: LIST
    }
}

/**
 * One item of the Apps page's list, by its [key] in the list. The list runs bottom-up, as the log does: the first
 * item is at the bottom, by the search field.
 */
internal sealed class AppsItem<out T> {
    abstract val key: String

    /** A heading: a [letter] (`#`, A–Z), or the name of a [profile] whose apps come under it (Work profile, Private space). */
    data class Heading(val letter: Char?, val profile: ProfileKind?) : AppsItem<Nothing>() {
        override val key: String get() = if (profile != null) "h:${profile.name}" else "h:$letter"
    }

    /**
     * One app's row in the list: the [index]th from the top of [count] rows that go together, for the rows' shapes
     * (the top one rounded at its top, the bottom one at its bottom).
     */
    data class Row<T>(val app: T, val index: Int, val count: Int, override val key: String) : AppsItem<T>()

    /** A row of the grid: up to [AppsPageMath.COLUMNS] apps, from the left. */
    data class Cells<T>(val apps: List<T>, override val key: String) : AppsItem<T>()
}

/**
 * What the Apps page shows: its [items] from the bottom up (a list with `reverseLayout`), and where each letter's apps
 * are for the A–Z strip ([letters]: each letter with apps, `#` and A first, and the place in [items] to scroll to:
 * the bottom of the letter's apps, which then sit right above the search field).
 */
internal class AppsPlan<T>(val items: List<AppsItem<T>>, val letters: List<Pair<Char, Int>>)

/**
 * The pure part of Lab's Apps page: its items in order and its search. Unit tested.
 * - The apps are in the app selector's order ([SelectorMath.build]): `#` (digits, symbols, other scripts) then A–Z,
 *   by name, the same name by profile. The personal apps (and an app clone's) first; then the work profile's, then
 *   the private space's, each under a heading of its own, last ([OWN_SECTIONS]).
 * - The page runs bottom-up, in thumb reach: first is at the bottom, by the search field, and last at the top. So `#`
 *   and A are at the bottom, Z above them, and the work profile and the private space at the very top. Each group
 *   still reads as usual from the top: its heading, then its apps, A–Z, from the top down. [items] are from the
 *   bottom, so each group is in it the other way round: its last app first, its heading after its first app.
 * - The plain grid is one grid, its rows from the bottom up: the first apps in the bottom row, from the left.
 * - A search keeps the apps whose names match, as the prompt matches them ([AppRepository.tierOf]), best first: the
 *   best is at the bottom, right above the search field.
 */
internal object AppsPageMath {
    /** Apps in a row of the grid. */
    const val COLUMNS = 4

    /** The profiles whose apps come last, each under its own heading, in this order. */
    val OWN_SECTIONS = listOf(ProfileKind.WORK, ProfileKind.PRIVATE)

    /**
     * The page for [apps] in [layout], its items from the bottom up: [label] is an app's name, [key] its key (one per
     * app), [kind] its profile. Pass only the apps the page shows: hidden ones and a locked private space's are left
     * out before.
     */
    fun <T> plan(
        apps: List<T>,
        label: (T) -> String,
        key: (T) -> String,
        kind: (T) -> ProfileKind,
        layout: AppsLayout,
    ): AppsPlan<T> {
        val sorted = SelectorMath.build(apps, label, key, pinned = { false }, profileRank = { kind(it).ordinal })
        val items = ArrayList<AppsItem<T>>()
        val letters = ArrayList<Pair<Char, Int>>()
        val main = sorted.filter { kind(it.item) !in OWN_SECTIONS }
        if (layout.letters) {
            // Each letter's apps, its heading over them; the strip goes to the bottom of them.
            var start = 0
            while (start < main.size) {
                val letter = main[start].section
                var end = start
                while (end < main.size && main[end].section == letter) end++
                letters += letter to items.size
                group(items, AppsItem.Heading(letter, null), main.subList(start, end).map { it.item }, "$letter", key, layout)
                start = end
            }
        } else {
            // One grid, the first apps in its bottom row: a letter is at the row with its first app.
            main.chunked(COLUMNS).forEachIndexed { i, row ->
                row.forEach { entry -> if (letters.none { it.first == entry.section }) letters += entry.section to items.size }
                items += AppsItem.Cells(row.map { it.item }, "c:all:$i")
            }
        }
        for (profile in OWN_SECTIONS) {
            val own = sorted.filter { kind(it.item) == profile }.map { it.item }
            if (own.isNotEmpty()) group(items, AppsItem.Heading(null, profile), own, profile.name, key, layout)
        }
        return AppsPlan(items, letters)
    }

    /**
     * The page while a search has [found] these apps, best first: the best at the bottom, the others above it. No
     * headings, nothing on the strip.
     */
    fun <T> found(found: List<T>, key: (T) -> String, layout: AppsLayout): AppsPlan<T> {
        val items = ArrayList<AppsItem<T>>()
        if (layout.grid) found.chunked(COLUMNS).forEachIndexed { i, row -> items += AppsItem.Cells(row, "c:found:$i") }
        else found.forEachIndexed { i, app -> items += AppsItem.Row(app, found.size - 1 - i, found.size, "a:" + key(app)) }
        return AppsPlan(items, emptyList())
    }

    /**
     * Adds a group called [name]: [heading] over its [apps], which read from the top down, as rows or as rows of the
     * grid. From the bottom up, as [items] go: the last row first, the heading last.
     */
    private fun <T> group(
        items: MutableList<AppsItem<T>>,
        heading: AppsItem.Heading,
        apps: List<T>,
        name: String,
        key: (T) -> String,
        layout: AppsLayout,
    ) {
        if (layout.grid) {
            val rows = apps.chunked(COLUMNS)
            for (i in rows.indices.reversed()) items += AppsItem.Cells(rows[i], "c:$name:$i")
        } else {
            for (i in apps.indices.reversed()) items += AppsItem.Row(apps[i], i, apps.size, "a:" + key(apps[i]))
        }
        items += heading
    }

    /** An app found by a search: how well it matches ([tier], best 0) and its name in lower case, for the order. */
    private class Match<T>(val app: T, val tier: Int, val lower: String)

    /** The tier of a typing mistake ([Fuzzy.slip]), after every other. */
    private const val SLIP = 5

    /**
     * The apps whose names match [query], best first, or null while nothing is typed. [lower] is an app's name in
     * lower case without accents ([Fuzzy.fold]), [words] the words of it, [kind] its profile.
     * - The names match as the prompt matches them ([AppRepository.tierOf]): the whole name, its start, a word's start,
     *   a part of it, its letters in order. A typing mistake counts only when nothing else matches.
     * - Equally good matches go A–Z, the same name by profile, so Enter opens the first one shown.
     */
    fun <T> search(
        apps: List<T>,
        query: String,
        lower: (T) -> String,
        words: (T) -> List<String>,
        kind: (T) -> ProfileKind,
    ): List<T>? {
        val q = Fuzzy.fold(query.trim())
        if (q.isEmpty()) return null
        // Names only: no package names, which a person doesn't see on the page.
        val matched = apps.mapNotNull { app ->
            AppRepository.tierOf(lower(app), words(app), "", "", q)?.let { Match(app, it, lower(app)) }
        }.ifEmpty {
            apps.filter { Fuzzy.slip(q, listOf(lower(it)) + words(it)) }.map { Match(it, SLIP, lower(it)) }
        }
        return matched.sortedWith(compareBy<Match<T>>({ it.tier }, { it.lower }, { kind(it.app).ordinal })).map { it.app }
    }
}
