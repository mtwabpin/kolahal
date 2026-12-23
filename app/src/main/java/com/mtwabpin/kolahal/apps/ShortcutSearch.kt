// LAST_UPDATED: [2026-12-24 Thu 00:06]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

/**
 * One launcher shortcut of [app] ("New tab" of Browser), read once and kept for the search while you
 * type ([ShortcutSearch]). What the search compares is worked out here, not on each key.
 * [appWords]: the words of the app's name, lowercase and without accents ([AppEntry.words]).
 * [longLabel]: Android's longer name for it, which finds it too. [rank]: its place among its app's.
 */
class NamedShortcut<A>(
    val app: A,
    internal val appWords: List<String>,
    val label: String,
    longLabel: String = "",
    val rank: Int = 0,
) {
    internal val names: List<String> = listOf(label, longLabel).map { Fuzzy.fold(it.trim()) }.filter { it.isNotEmpty() }.distinct()
    internal val words: List<String> = names.flatMap { it.split(' ', '-', '_', '.') }.filter { it.isNotEmpty() }.distinct()
}

/**
 * Finds app shortcuts by what is typed: `new t` finds Browser › New tab, and `camera se` finds Camera › Selfie.
 * Only the starts of words count, and no typing mistakes: the apps come first, and a loose match below
 * them would be noise. Pure.
 */
object ShortcutSearch {
    /** Shorter queries find nothing: one letter starts a word of almost every app's shortcuts. */
    const val SHORTEST = 2

    /**
     * The shortcuts of [all] that [query] (as [Fuzzy.fold] gives it) names, best first: by how well they match
     * ([tier]), then by how much the app is used ([frecency]), then in the app's own order. One an app lists
     * twice under a name counts once.
     */
    fun <A> find(all: List<NamedShortcut<A>>, query: String, frecency: (A) -> Double): List<NamedShortcut<A>> {
        val q = query.trim()
        if (q.length < SHORTEST) return emptyList()
        val words = q.split(' ').filter { it.isNotEmpty() }
        val inside = " $q"
        val found = all.mapNotNull { s -> tier(s, q, words, inside)?.let { Found(s, it) } }
        if (found.size < 2) return found.map { it.shortcut }
        return found.onEach { it.frecency = frecency(it.shortcut.app) }
            .sortedWith(
                compareBy<Found<A>> { it.tier }
                    .thenByDescending { it.frecency }
                    .thenBy { it.shortcut.rank }
                    .thenBy { it.shortcut.label.length }
            )
            .map { it.shortcut }
            .distinctBy { it.app to it.names.first() }
    }

    private class Found<A>(val shortcut: NamedShortcut<A>, val tier: Int) {
        var frecency = 0.0
    }

    /**
     * How [q] ([words]: its words; [inside]: it after a space) names [s]: 0 its whole name, 1 the start of it,
     * 2 the start of a later word, 3 each word starts a word of the shortcut's; one more for each word that
     * only the app's name has. Null when it doesn't: the app's name alone finds the app, not its shortcuts.
     */
    private fun <A> tier(s: NamedShortcut<A>, q: String, words: List<String>, inside: String): Int? {
        if (s.names.any { it == q }) return 0
        if (s.names.any { it.startsWith(q) }) return 1
        if (s.names.any { inside in it }) return 2
        var ofApp = 0
        for (w in words) {
            if (s.words.any { it.startsWith(w) }) continue
            if (s.appWords.none { it.startsWith(w) }) return null
            ofApp++
        }
        return if (ofApp == words.size) null else 3 + ofApp
    }
}
