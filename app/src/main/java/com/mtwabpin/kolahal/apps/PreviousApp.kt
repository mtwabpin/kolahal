// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.apps

/**
 * The app `open -` goes back to ([com.mtwabpin.kolahal.data.Lab.Feature.OPEN_LAST]), as `cd -` goes to the directory before: the one
 * opened before the last. Opening it makes it the last, so `open -` again returns to the first. Pure.
 */
object PreviousApp {
    /**
     * The app of [apps] opened before the last one, by [openedAt] (milliseconds, 0 for never). One that isn't [shown] (a hidden
     * app) is passed over, but still counts as the last one opened. Null when there is none.
     */
    fun <A> of(apps: List<A>, openedAt: (A) -> Long, shown: (A) -> Boolean): A? =
        apps.map { it to openedAt(it) }.filter { it.second > 0 }.sortedByDescending { it.second }.drop(1).firstOrNull { shown(it.first) }?.first
}
