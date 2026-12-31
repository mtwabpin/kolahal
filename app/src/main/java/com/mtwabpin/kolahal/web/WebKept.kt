// REVIEWED: no
package com.mtwabpin.kolahal.web

/**
 * The web cards' pages that are away: their card isn't on the screen, and they stay open so that they come back as they
 * were. This says which of them to close. Pure, so JVM tests cover it. The times are in milliseconds of one clock.
 */
internal class WebKept<T> {
    /** Each page and when it went away, the one away longest first. */
    private val since = LinkedHashMap<T, Long>()

    val pages: List<T> get() = since.keys.toList()

    /** [page] is away from [now] on. One that is away already keeps its time. */
    fun away(page: T, now: Long) {
        since.getOrPut(page) { now }
    }

    /** [page] isn't away any more: it is back, or gone. False when it wasn't. */
    fun back(page: T): Boolean = since.remove(page) != null

    /** The pages to close so that [most] are left: those away longest. */
    fun over(most: Int): List<T> = pages.take((since.size - most).coerceAtLeast(0))

    /** The pages that have been away for [ms] at [now]. */
    fun due(now: Long, ms: Long): List<T> = since.filterValues { now - it >= ms }.keys.toList()

    /** How long after [now] the next page is [due]. Null with none away. */
    fun next(now: Long, ms: Long): Long? = since.values.minOrNull()?.let { (it + ms - now).coerceAtLeast(0) }
}
