// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.widgets.WidgetJson
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * How [RssParser] reads an item's extra fields: its picture, author, duration, comment count and
 * time, and a feed's icon. Pure, so it is tested on the JVM.
 */
object FeedFields {
    private val SPACES = Regex("\\s+")

    /** A picture the feed names, with the size it declares, if any. */
    data class Picture(val url: String, val width: Int? = null, val height: Int? = null)

    /** The longest picture or icon address kept: as long as a widget's link. */
    private const val MAX_URL = WidgetJson.MAX_LINK

    /** The longest title kept, of an item or a feed. */
    private const val LONGEST_TITLE = 500

    /**
     * [raw] without the spaces around it, cut to [LONGEST_TITLE] characters with "…" where it is cut. An item is one row of
     * the database, and a row of more than 2 MB can't be read back: with one, no list of items could be read.
     */
    fun title(raw: String): String {
        val s = raw.trim()
        return if (s.length > LONGEST_TITLE) s.takeWhole(LONGEST_TITLE - 1).trimEnd() + "…" else s
    }

    /** An item's address, or null when it is over [MAX_URL] characters: cut, it would lead elsewhere. */
    fun link(raw: String?): String? = raw?.takeIf { it.length <= MAX_URL }

    /** What tells an item from the feed's others: [raw], or its SHA-256 when it is over [MAX_URL] characters. Cut, two could become one. */
    fun id(raw: String): String = if (raw.length <= MAX_URL) raw else sha256Hex(raw.toByteArray())

    /** A picture declared this small or smaller is an avatar or a tracking pixel, not a preview. */
    private const val TINY = 64

    /** Of several sizes, the smallest at least this wide is taken. */
    private const val WIDE_ENOUGH = 200

    /** The longest author kept, in characters. */
    private const val MAX_AUTHOR = 80

    /** The largest icon a feed's own image may be, in pixels, to count as an icon. */
    private const val MAX_ICON = 256

    /**
     * [url] as an address to load a picture from: https only, at most [MAX_URL] characters, and not
     * declared [TINY] or smaller. Null when it isn't usable.
     */
    fun usable(url: String?, width: Int? = null, height: Int? = null): String? {
        val u = url?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_URL } ?: return null
        if ((width != null && width <= TINY) || (height != null && height <= TINY)) return null
        val parsed = u.toHttpUrlOrNull()?.takeIf { it.isHttps } ?: return null
        return parsed.toString().takeIf { it.length <= MAX_URL }
    }

    /**
     * An item's picture, the first usable one in this order:
     * 1. a Media RSS thumbnail ([thumbnails]); 2. a Media RSS picture ([contents]); 3. an enclosure
     * that is a picture ([enclosures]); 4. the item's iTunes image ([itunes]); 5. the first `<img>`
     * in its HTML ([html]).
     * Of several sizes, the smallest at least [WIDE_ENOUGH] pixels wide; else one of unknown size;
     * else the largest.
     */
    fun picture(
        thumbnails: List<Picture>,
        contents: List<Picture>,
        enclosures: List<String>,
        itunes: String?,
        html: Picture?,
    ): String? = best(thumbnails) ?: best(contents)
    ?: enclosures.firstNotNullOfOrNull { usable(it) }
    ?: usable(itunes)
    ?: html?.let { usable(it.url, it.width, it.height) }

    private fun best(list: List<Picture>): String? {
        val ok = list.filter { usable(it.url, it.width, it.height) != null }
        val pick = ok.filter { (it.width ?: 0) >= WIDE_ENOUGH }.minByOrNull { it.width ?: 0 }
            ?: ok.firstOrNull { it.width == null }
            ?: ok.maxByOrNull { it.width ?: 0 }
            ?: return null
        return usable(pick.url, pick.width, pick.height)
    }

    /**
     * A feed's icon, the first usable one: its Atom icon ([atomIcon]); its RSS image ([rssImage])
     * when its size is given, at most [MAX_ICON] pixels and less than twice as wide as tall (or tall
     * as wide), so not a wordmark; its podcast art ([itunes]); else `/favicon.ico` on the host of the
     * feed's own site ([siteLink]), over https. Never a favicon service.
     */
    fun icon(atomIcon: String?, rssImage: Picture?, itunes: String?, siteLink: String?): String? =
        iconUrl(atomIcon)
            ?: rssImage?.takeIf { squareEnough(it.width, it.height) }?.let { iconUrl(it.url) }
            ?: iconUrl(itunes)
            ?: favicon(siteLink)

    private fun iconUrl(url: String?): String? = usable(url)

    private fun squareEnough(w: Int?, h: Int?): Boolean =
        w != null && h != null && w in 1..MAX_ICON && h in 1..MAX_ICON && maxOf(w, h) < 2 * minOf(w, h)

    /** `https://<host>/favicon.ico` for the site at [link], or null when it isn't a web address. */
    fun favicon(link: String?): String? {
        val host = link?.trim()?.toHttpUrlOrNull()?.host ?: return null
        return usable("https://$host/favicon.ico")
    }

    private val PICTURE_FILE = Regex("\\.(jpe?g|png|webp|gif|avif)$", RegexOption.IGNORE_CASE)

    /** Whether [url]'s path ends as a picture file does (`.jpg`, `.png`…), for a Media RSS item that names no type. */
    fun looksLikePicture(url: String?): Boolean {
        val path = url?.trim()?.toHttpUrlOrNull()?.encodedPath ?: return false
        return PICTURE_FILE.containsMatchIn(path)
    }

    private val IMG = Regex("<img\\b", RegexOption.IGNORE_CASE)
    private val SRC = Regex("\\bsrc\\s*=\\s*(?:\"([^\"]*)\"|'([^']*)'|([^\\s>]+))", RegexOption.IGNORE_CASE)
    private val WIDTH = Regex("\\bwidth\\s*=\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE)
    private val HEIGHT = Regex("\\bheight\\s*=\\s*[\"']?(\\d+)", RegexOption.IGNORE_CASE)

    /**
     * The first `<img>` in [html] with an address, and the size its tag declares. The text is read once:
     * a tag that never closes ends the search, as looking for its end from each `<img` again would take
     * minutes on a long text made of them.
     */
    fun firstImage(html: String): Picture? {
        var from = 0
        while (true) {
            val start = IMG.find(html, from)?.range?.first ?: return null
            val end = html.indexOf('>', start)
            if (end < 0) return null
            from = end + 1
            val tag = html.substring(start, from)
            val m = SRC.find(tag) ?: continue
            val src = m.groupValues.drop(1).firstOrNull { it.isNotEmpty() } ?: continue
            return Picture(
                unescape(src),
                WIDTH.find(tag)?.groupValues?.get(1)?.toIntOrNull(),
                HEIGHT.find(tag)?.groupValues?.get(1)?.toIntOrNull(),
            )
        }
    }

    /** The entities an address in HTML may carry: `&amp;` as WordPress writes it, `&#038;`, and quotes. */
    private fun unescape(s: String): String =
        s.replace("&amp;", "&").replace("&#038;", "&").replace("&#38;", "&")
            .replace("&quot;", "\"").replace("&#039;", "'").trim()

    private val EMAIL = Regex("^[^\\s@()<>]+@[^\\s@()<>]+$")
    private val EMAIL_THEN_NAME = Regex("^[^\\s@()<>]+@[^\\s@()<>]+\\s*\\((.*)\\)$")
    private val NAME_THEN_EMAIL = Regex("^(.*?)\\s*<[^\\s@()<>]+@[^\\s@()<>]+>$")

    /**
     * An author as a feed wrote it, as a name: spaces folded, at most [MAX_AUTHOR] characters.
     * `x@y (Name)` and `Name <x@y>` keep only the name; an address alone is no name (null).
     */
    fun author(raw: String?): String? {
        var s = raw?.replace(SPACES, " ")?.trim() ?: return null
        EMAIL_THEN_NAME.matchEntire(s)?.let { s = it.groupValues[1].trim() }
        NAME_THEN_EMAIL.matchEntire(s)?.let { s = it.groupValues[1].trim() }
        if (s.isEmpty() || EMAIL.matches(s)) return null
        return if (s.length > MAX_AUTHOR) s.takeWhole(MAX_AUTHOR - 1).trimEnd() + "…" else s
    }

    /** The longest title made from a summary. */
    private const val MAX_TITLE = 80

    /** Where a sentence ends: its mark, then a space. */
    private val SENTENCE_END = Regex("""[.!?…](?=\s)""")

    /**
     * A title for an item that has none (a Mastodon post, a micro.blog note), from its [summary]
     * (plain text): its first sentence, or its first 80 characters cut at a word. Null when the
     * summary is blank.
     */
    fun titleFrom(summary: String?): String? {
        val s = summary?.replace(SPACES, " ")?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val first = SENTENCE_END.find(s)?.let { s.substring(0, it.range.last + 1) } ?: s
        if (first.length <= MAX_TITLE) return first
        val cut = first.takeWhole(MAX_TITLE - 1)
        // At the last space, unless that leaves too little (one very long word, an address).
        val space = cut.lastIndexOf(' ')
        return (if (space >= MAX_TITLE / 2) cut.substring(0, space) else cut).trimEnd() + "…"
    }

    /** The longest duration kept: anything longer is a mistake in the feed. */
    private const val MAX_DURATION_S = 1000L * 3600

    /**
     * A duration in seconds, from `HH:MM:SS`, `MM:SS` or plain seconds (`3367`, `3367.5`), as
     * `itunes:duration` and `media:content duration` write it. Null when it isn't one, or is 0.
     */
    fun duration(raw: String?): Long? {
        val s = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val parts = s.split(':')
        if (parts.size > 3) return null
        val total = if (parts.size == 1) {
            s.toDoubleOrNull()?.takeIf { it.isFinite() }?.toLong() ?: return null
        } else {
            var t = 0L
            for ((i, p) in parts.withIndex()) {
                val n = (if (i == parts.lastIndex) p.trim().toDoubleOrNull()?.toLong() else p.trim().toLongOrNull())
                    ?: return null
                if (n < 0 || (i > 0 && n >= 60)) return null
                t = t * 60 + n
            }
            t
        }
        return total.takeIf { it in 1..MAX_DURATION_S }
    }

    /** A count as `slash:comments` or `thr:total` write it: a whole number, 0 or more. */
    fun count(raw: String?): Int? = raw?.trim()?.toIntOrNull()?.takeIf { it >= 0 }

    private val HN_COMMENTS = Regex("<p>#\\s*Comments:\\s*(\\d+)</p>")

    /**
     * The comment count in a Hacker News item's description, as hnrss.org writes it
     * (`<p># Comments: 17</p>` under a link to the discussion). Null for any other HTML.
     */
    fun hackerNewsComments(html: String): Int? {
        if ("news.ycombinator.com/item?id=" !in html) return null
        return HN_COMMENTS.find(html)?.groupValues?.get(1)?.toIntOrNull()
    }

    private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** RFC 822 and its common variants: a day name or none, one- or two-digit days, full month names, two-digit years, no seconds. */
    private val RFC822 = Regex(
        "^(?:[A-Za-z]+\\.?,?\\s*)?(\\d{1,2})[\\s-]+([A-Za-z]{3,9})\\.?[\\s-]+(\\d{4}|\\d{2})(?!\\d)" +
                "(?:,?\\s+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)?)?\\s*(.*)$"
    )

    /** RFC 3339 and ISO 8601 as feeds write it: a `T` or a space, seconds and fractions optional, a zone or none (UTC). */
    private val ISO = Regex(
        "^(\\d{4})-(\\d{2})-(\\d{2})(?:[Tt ](\\d{2}):(\\d{2})(?::(\\d{2})(?:[.,](\\d{1,9}))?)?)?\\s*(Z|z|UTC|GMT|[+-]\\d{2}(?::?\\d{2})?)?$"
    )

    private val OFFSET = Regex("^(?:GMT|UTC|UT)?([+-])(\\d{1,2}):?(\\d{2})?$")

    /** Zone names feeds use, in minutes from UTC. US ones, as RFC 822 lists them, and a few common others. */
    private val ZONES = mapOf(
        "GMT" to 0, "UT" to 0, "UTC" to 0, "Z" to 0,
        "EST" to -300, "EDT" to -240, "CST" to -360, "CDT" to -300,
        "MST" to -420, "MDT" to -360, "PST" to -480, "PDT" to -420,
        "BST" to 60, "CET" to 60, "CEST" to 120, "EET" to 120, "EEST" to 180,
        "MSK" to 180, "JST" to 540, "AEST" to 600, "AEDT" to 660,
    )

    /** Minutes from UTC for a zone as feeds write it (`+0000`, `-05:00`, `GMT`, `EST`); none means UTC. Null when unknown. */
    private fun offsetMinutes(raw: String): Int? {
        val s = raw.trim().uppercase()
        if (s.isEmpty()) return 0
        ZONES[s]?.let { return it }
        val m = OFFSET.matchEntire(s) ?: return null
        val minutes = m.groupValues[2].toInt() * 60 + (m.groupValues[3].takeIf { it.isNotEmpty() }?.toInt() ?: 0)
        return if (m.groupValues[1] == "-") -minutes else minutes
    }

    /**
     * A feed's date in milliseconds since 1970: RFC 822 (`Wed, 02 Dec 2026 15:56:39 +0000`) in its
     * common variants, or RFC 3339 / ISO 8601 (`2026-12-02T15:56:39Z`). A date without a zone is
     * read as UTC. Null when it can't be read.
     */
    fun date(raw: String?): Long? {
        val s = raw?.trim()?.replace(SPACES, " ")?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { iso(s) ?: rfc822(s) }.getOrNull()
    }

    private fun iso(s: String): Long? {
        val m = ISO.matchEntire(s) ?: return null
        val g = m.groupValues
        val nanos = g[7].takeIf { it.isNotEmpty() }?.padEnd(9, '0')?.toInt() ?: 0
        val offset = g[8].takeIf { it.isNotEmpty() }?.let { offsetMinutes(it) ?: return null } ?: 0
        return epochMillis(g[1].toInt(), g[2].toInt(), g[3].toInt(), g[4], g[5], g[6], nanos, offset)
    }

    private fun rfc822(s: String): Long? {
        val m = RFC822.matchEntire(s) ?: return null
        val g = m.groupValues
        val month = MONTHS.indexOf(g[2].take(3).lowercase()).takeIf { it >= 0 }?.plus(1) ?: return null
        var year = g[3].toInt()
        if (g[3].length == 2) year += if (year < 50) 2000 else 1900
        val offset = offsetMinutes(g[7]) ?: return null
        return epochMillis(year, month, g[1].toInt(), g[4], g[5], g[6], 0, offset)
    }

    private fun epochMillis(
        year: Int, month: Int, day: Int, hour: String, minute: String, second: String, nanos: Int, offsetMinutes: Int,
    ): Long {
        val time = LocalDateTime.of(
            year, month, day,
            hour.takeIf { it.isNotEmpty() }?.toInt() ?: 0,
            minute.takeIf { it.isNotEmpty() }?.toInt() ?: 0,
            second.takeIf { it.isNotEmpty() }?.toInt() ?: 0,
            nanos,
        )
        return time.toEpochSecond(ZoneOffset.ofTotalSeconds(offsetMinutes * 60)) * 1000 + nanos / 1_000_000
    }
}
