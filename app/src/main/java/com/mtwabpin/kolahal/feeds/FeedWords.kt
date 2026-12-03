/**
 * Manual Review - Pending
 */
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
     * What a log line of [item] keeps for its grey line: its feed's [icon], its author, its comment
     * count, and when it was published (or fetched). The age is worked out when the line is drawn.
     */
    fun lineContext(item: FeedItem, icon: String?): Map<String, String> = buildMap {
        icon?.let { put(LogContext.SITE_ICON, it) }
        item.author?.let { put(LogContext.AUTHOR, it) }
        item.comments?.let { put(LogContext.COMMENTS, it.toString()) }
        put(LogContext.PUBLISHED, (item.published ?: item.fetchedAt).toString())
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
