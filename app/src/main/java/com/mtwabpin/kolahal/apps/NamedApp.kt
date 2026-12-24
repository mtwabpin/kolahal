// LAST_UPDATED: [2026-12-25 Fri 03:47]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

/**
 * Which app a command takes for the name typed after it (`hide maps`), out of the matches as [AppRepository.searchRanked]
 * gives them: the best first, each with its tier.
 *
 * An app with exactly that name is the one that was meant, also when the command has nothing to change about it: it says
 * so then. Typed twice, `hide maps` must not hide the next app that matches. When two have the name, as an app and its
 * work copy do, it is the one that can still be changed.
 */
internal object NamedApp {
    /** For `hide` and `pin`: the best match of all, [can] it be changed or not. Null when nothing matches. */
    fun <A> best(ranked: List<Pair<A, Int>>, can: (A) -> Boolean): A? =
        exact(ranked, can) ?: ranked.firstOrNull()?.first

    /**
     * For a command that is about a few of the apps, those that [can] be changed: `unpin ma` takes the pinned Maps, though
     * Mail, which isn't pinned, matches better. Null when no app has the name and none of the matches can be changed.
     */
    fun <A> among(ranked: List<Pair<A, Int>>, can: (A) -> Boolean): A? =
        exact(ranked, can) ?: ranked.firstOrNull { can(it.first) }?.first

    private fun <A> exact(ranked: List<Pair<A, Int>>, can: (A) -> Boolean): A? {
        val named = ranked.filter { it.second == AppRepository.EXACT }
        return (named.firstOrNull { can(it.first) } ?: named.firstOrNull())?.first
    }
}
