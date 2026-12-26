// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.data.LogContext
import java.util.Locale

/** How a feed item's details are written, on the Feeds screen and in the log. */
object FeedWords {
    /** A comment count: `1 comment`, `214 comments`, `3.1k comments`, `12k comments`, `1.2M comments`. */
    fun comments(n: Int): String {
        val count = when {
            n < 1000 -> n.toString()
            n < 10_000 -> short(n / 1000.0) + "k"
            n < 1_000_000 -> "${n / 1000}k"
            else -> short(n / 1_000_000.0) + "M"
        }
        return if (n == 1) "1 comment" else "$count comments"
    }

    /** One decimal, without a trailing `.0`, rounded down so 9,999 is never `10.0k`. */
    private fun short(x: Double): String {
        val tenths = (x * 10).toLong()
        return if (tenths % 10 == 0L) "${tenths / 10}" else String.format(Locale.ROOT, "%d.%d", tenths / 10, tenths % 10)
    }

    /**
     * What a log line of [item] keeps for its grey line: its author, its comment count, and when
     * it was published (or fetched). The age is worked out when the line is drawn.
     */
    fun lineContext(item: FeedItem): Map<String, String> = buildMap {
        item.author?.let { put(LogContext.AUTHOR, it) }
        item.comments?.let { put(LogContext.COMMENTS, it.toString()) }
        put(LogContext.PUBLISHED, (item.published ?: item.fetchedAt).toString())
    }

    /** That a removed feed's [n] saved items stay ([FeedRepository.remove]): `Its 3 saved items are kept`. */
    fun savedKept(n: Int): String = if (n == 1) "Its saved item is kept" else "Its $n saved items are kept"

    /** That [n] earlier items left the Feeds window as their feed's Add to Unread was turned off or on ([FeedRepository.setHistory]). */
    fun earlierRemoved(n: Int): String = if (n == 1) "Its earlier item is removed from Feeds" else "Its $n earlier items are removed from Feeds"

    /**
     * What removing a feed of [total] stored items, [saved] of them saved for later, deletes and
     * keeps, as the Remove dialog says it.
     */
    fun removeNote(total: Int, saved: Int): String {
        val deleted = total - saved
        val what = when {
            saved == 0 -> "Unsubscribes and deletes its $deleted stored ${if (deleted == 1) "item" else "items"}."
            deleted == 0 -> "Unsubscribes. ${savedKept(saved)}."
            else -> "Unsubscribes and deletes its $deleted stored ${if (deleted == 1) "item" else "items"}. ${savedKept(saved)}."
        }
        return "$what Export OPML first to keep your list."
    }

    /** A length as a clock shows it: `1:04:20`, `12:48`, `0:45`. */
    fun clock(seconds: Long): String {
        val h = seconds / 3600
        val m = seconds % 3600 / 60
        val s = seconds % 60
        return if (h > 0) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.ROOT, "%d:%02d", m, s)
    }
}
