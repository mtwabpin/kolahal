// REVIEWED: no
package com.mtwabpin.kolahal.script

import android.text.Html
import android.util.Xml
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.RssParser.MAX_TEXT
import org.xmlpull.v1.XmlPullParser
import java.io.Reader
import java.io.StringReader

/**
 * A minimal parser for RSS 2.0, RSS 1.0 (RDF) and Atom, with the extensions feeds use for pictures,
 * authors, durations and comment counts: Media RSS, iTunes, Dublin Core, slash and Atom threading.
 * An extension's elements are found by their namespace's address, not by the prefix a feed gives it.
 */
object RssParser {
    private val SPACES = Regex("\\s+")

    /** The start of a web address. */
    private val WEB = Regex("^https?://", RegexOption.IGNORE_CASE)

    data class Item(
        val title: String,
        val link: String?,
        val id: String,
        val date: String?,
        val summary: String?,
        /** A picture of the item, an https address ([FeedFields.picture]). */
        val image: String? = null,
        /** Who wrote it, as a name ([FeedFields.author]). */
        val author: String? = null,
        /** How long it is (a podcast's episode), in seconds. */
        val duration: Long? = null,
        /** How many comments it has, where the feed says. */
        val comments: Int? = null,
        /** [date] in milliseconds since 1970 ([FeedFields.date]), or null when it can't be read. */
        val published: Long? = null,
    ) {
        /** The item for a script: [published] as `time`, in seconds, as the other times scripts get. */
        fun toMap(): Map<String, Any?> = mapOf(
            "title" to title, "link" to link, "id" to id, "date" to date, "summary" to shortSummary(summary),
            "image" to image, "author" to author, "duration" to duration, "comments" to comments,
            "time" to published?.let { it / 1000 },
        )
    }

    /** A feed: its title, its site's address, its items, and its icon ([FeedFields.icon]), an https address. */
    data class Feed(
        val title: String?,
        val link: String?,
        val items: List<Item>,
        val icon: String? = null,
    ) {
        fun toMap(): Map<String, Any?> = mapOf(
            "title" to title, "link" to link, "icon" to icon, "items" to items.map { it.toMap() },
        )
    }

    /**
     * The most characters kept of an item's summary: enough for the feed page's preview sheet, which
     * shows it whole. Scripts get [SHORT_SUMMARY_MAX] of it ([shortSummary]).
     */
    private const val SUMMARY_MAX = 1000

    /** The most characters of a summary a script gets, as before the preview kept more. */
    const val SHORT_SUMMARY_MAX = 280

    /** [summary] cut to [SHORT_SUMMARY_MAX] characters, with "…" where it is cut: what scripts get. */
    fun shortSummary(summary: String?): String? =
        if (summary == null || summary.length <= SHORT_SUMMARY_MAX) summary
        else summary.takeWhole(SHORT_SUMMARY_MAX - 1).trimEnd() + "…"

    /** The most items read from one feed. The rest of a huge feed is not parsed, because feeds list the newest items first. */
    const val MAX_ITEMS = 300

    /** The most characters kept from one element's text: a feed's whole text is far longer than any item's. */
    private const val MAX_TEXT = 256 * 1024

    /** The most characters of HTML read for a title, an author or a summary, which keeps [SUMMARY_MAX] of its text. */
    private const val MAX_HTML = 16 * 1024

    /** A picture's address that holds the picture itself. Possessive, so the regex can't backtrack over a long one. */
    private val INLINE_PICTURE = Regex("data:image/[^\"'\\s>]*+", RegexOption.IGNORE_CASE)

    /** The most characters kept of an item's date as the feed wrote it. */
    private const val MAX_DATE = 100

    /** Namespace addresses, as [ns] gives them: lowercase, without a slash at the end. */
    private const val ATOM = "http://www.w3.org/2005/atom"
    private const val DC = "http://purl.org/dc/elements/1.1"
    private const val CONTENT = "http://purl.org/rss/1.0/modules/content"
    private const val MEDIA = "http://search.yahoo.com/mrss"
    private const val ITUNES = "http://www.itunes.com/dtds/podcast-1.0.dtd"
    private const val SLASH = "http://purl.org/rss/1.0/modules/slash"
    private const val THREAD = "http://purl.org/syndication/thread/1.0"

    /** The namespaces of the feed formats themselves. An element without a prefix is in them too. */
    private val CORE = setOf(
        "",
        ATOM,
        "http://purl.org/atom/ns#",
        "http://purl.org/rss/1.0",
        "http://my.netscape.com/rdf/simple/0.9",
        "http://backend.userland.com/rss2",
    )

    /** The namespace a prefix stands for when a feed uses it without declaring it. */
    private val USUAL = mapOf(
        "atom" to ATOM, "dc" to DC, "content" to CONTENT, "media" to MEDIA,
        "itunes" to ITUNES, "slash" to SLASH, "thr" to THREAD,
    )

    private fun norm(uri: String) = uri.trim().lowercase().removeSuffix("/")

    /**
     * The prefixes a feed declares (`xmlns:media="…"`), as it declares them. The parser reads names
     * as written, so a feed with a prefix it never declared still parses; such a prefix is read as
     * it is usually meant ([USUAL]).
     */
    private class Prefixes {
        private val declared = HashMap<String, String>()

        fun note(parser: XmlPullParser) {
            for (i in 0 until parser.attributeCount) {
                val name = parser.getAttributeName(i)
                if (name.startsWith("xmlns:")) declared[name.substring(6)] = norm(parser.getAttributeValue(i))
            }
        }

        /** The namespace of an element named [qname] as written: "" without a prefix. */
        fun ns(qname: String): String {
            val i = qname.indexOf(':')
            if (i < 0) return ""
            val prefix = qname.substring(0, i)
            return declared[prefix] ?: USUAL[prefix.lowercase()] ?: "?$prefix"
        }
    }

    /** What one item has said so far. */
    private class ItemState {
        var title: String? = null
        var link: String? = null
        var id: String? = null

        /** An RSS `<guid>` that is the item's address (`isPermaLink`, true unless it says false). */
        var guidLink: String? = null
        var date: String? = null

        /** When an Atom entry last changed: its date only when it doesn't say when it was published. */
        var updated: String? = null
        var summary: String? = null
        var htmlImage: FeedFields.Picture? = null
        val thumbnails = ArrayList<FeedFields.Picture>()
        val contents = ArrayList<FeedFields.Picture>()
        val enclosures = ArrayList<String>()

        /** The first attached file that is no picture, by its web address: a podcast's episode. */
        var file: String? = null

        /** Notes the attached file at [url]: a picture for [enclosures], anything else for [file]. */
        fun attached(url: String, type: String?) {
            if (isPictureType(type)) enclosures += url
            else if (file == null && WEB.containsMatchIn(url.trim())) file = url.trim()
        }
        var itunesImage: String? = null
        var dcCreator: String? = null
        var atomAuthor: String? = null
        var itunesAuthor: String? = null
        var rssAuthor: String? = null
        var itunesDuration: String? = null
        var mediaDuration: String? = null
        var slashComments: String? = null
        var threadTotal: String? = null
        var hnComments: Int? = null

        fun item(): Item {
            val page = plain(link ?: guidLink)
            // Some podcasts have no page for an episode: its file is what opens then.
            val address = page ?: plain(file)
            val l = FeedFields.link(address)
            val s = plain(summary)
            val d = plain(date ?: updated)?.takeWhole(MAX_DATE)
            val t = plain(title?.let(::stripHtml))?.trim().orEmpty()
            return Item(
                // Without a title (a Mastodon post): its text's start, else its link.
                title = FeedFields.title(t).ifEmpty { FeedFields.titleFrom(s) ?: l ?: "(untitled)" },
                link = l,
                // Not the file's address before the title: a podcast may give the same episode a new one each time.
                id = FeedFields.id(plain(id)?.takeIf { it.isNotBlank() } ?: page ?: t.ifEmpty { address.orEmpty() }),
                date = d,
                summary = s,
                image = FeedFields.picture(thumbnails, contents, enclosures, itunesImage, htmlImage),
                author = sequenceOf(dcCreator, atomAuthor, itunesAuthor, rssAuthor)
                    .firstNotNullOfOrNull { a -> a?.let { FeedFields.author(plain(stripHtml(it))) } },
                duration = FeedFields.duration(itunesDuration) ?: FeedFields.duration(mediaDuration),
                comments = FeedFields.count(slashComments) ?: FeedFields.count(threadTotal) ?: hnComments,
                published = FeedFields.date(d),
            )
        }
    }

    fun parse(xml: String): Feed = parse(StringReader(xml))

    /**
     * Parses a feed as it is read from [input], a download's text: it stops after [MAX_ITEMS]
     * items, so the rest of a huge feed is never read.
     */
    fun parse(input: Reader): Feed {
        val parser = Xml.newPullParser().apply {
            setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            // Android's parser expands a feed's own <!ENTITY> declarations, with no limit: a few nested
            // ones grow a small feed to gigabytes ("billion laughs"). Without DOCTYPE processing, they
            // aren't stored, so a reference to one fails or reads as nothing.
            setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
            setInput(input)
        }
        val prefixes = Prefixes()
        var feedTitle: String? = null
        var feedLink: String? = null
        var atomIcon: String? = null
        var rssImage: FeedFields.Picture? = null
        var channelItunesImage: String? = null
        val items = ArrayList<Item>()

        var item: ItemState? = null

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                prefixes.note(parser)
                val qname = parser.name
                val ns = prefixes.ns(qname)
                val name = qname.substringAfter(':').lowercase()
                val core = ns in CORE
                val cur = item
                when {
                    core && (name == "item" || name == "entry") -> item = ItemState()
                    // An Atom entry's <source> describes the feed it came from. It is not the entry's title or id.
                    cur != null && core && name == "source" -> readText(parser)
                    // The channel's logo: its address and size, not the channel's title or link.
                    cur == null && core && name == "image" -> rssImage = readImage(parser) ?: rssImage
                    cur == null && core && name == "icon" -> if (atomIcon == null) atomIcon = readText(parser).trim()
                    core && name == "title" -> readText(parser).let { text ->
                        if (cur != null) cur.title = text else if (feedTitle == null) feedTitle = text
                    }

                    core && name == "link" -> {
                        val href = parser.getAttributeValue(null, "href")
                        val rel = parser.getAttributeValue(null, "rel")
                        val type = parser.getAttributeValue(null, "type")
                        val value = href ?: readText(parser)
                        val usable = rel == null || rel == "alternate"
                        if (cur != null && rel == "enclosure") cur.attached(value, type)
                        if (usable && value.isNotBlank()) {
                            if (cur != null) {
                                if (cur.link == null) cur.link = value.trim()
                            } else if (feedLink == null) feedLink = value.trim()
                        }
                    }

                    cur != null && core && (name == "guid" || name == "id") -> {
                        val permaLink = name == "guid" &&
                                !parser.getAttributeValue(null, "isPermaLink")?.trim().equals("false", ignoreCase = true)
                        val id = readText(parser).trim()
                        cur.id = id
                        // Some feeds have no <link> beside it. An Atom <id> is a name, also when it looks like an address.
                        if (permaLink && WEB.containsMatchIn(id)) cur.guidLink = id
                    }
                    cur != null && core && name == "updated" -> if (cur.updated == null) cur.updated = readText(parser).trim()
                    cur != null && ((core && (name == "pubdate" || name == "published")) || (ns == DC && name == "date")) ->
                        if (cur.date == null) cur.date = readText(parser).trim()

                    cur != null && ((core && (name == "description" || name == "summary" || name == "content")) || (ns == CONTENT && name == "encoded")) -> {
                        val raw = readText(parser) { img -> if (cur.htmlImage == null) cur.htmlImage = img }
                        if (cur.summary == null) cur.summary = cleanSummary(raw)
                        if (cur.htmlImage == null) cur.htmlImage = FeedFields.firstImage(raw)
                        if (cur.hnComments == null && name == "description") cur.hnComments = FeedFields.hackerNewsComments(raw)
                    }

                    cur != null && ns == DC && name == "creator" -> if (cur.dcCreator == null) cur.dcCreator = readText(parser)
                    cur != null && core && name == "author" -> readAuthor(parser).let { (text, atom) ->
                        if (atom) {
                            if (cur.atomAuthor == null) cur.atomAuthor = text
                        } else if (cur.rssAuthor == null) cur.rssAuthor = text
                    }

                    cur != null && ns == ITUNES && name == "author" -> if (cur.itunesAuthor == null) cur.itunesAuthor = readText(parser)
                    cur != null && ns == ITUNES && name == "duration" -> if (cur.itunesDuration == null) cur.itunesDuration = readText(parser)
                    ns == ITUNES && name == "image" -> parser.getAttributeValue(null, "href")?.let { href ->
                        if (cur != null) {
                            if (cur.itunesImage == null) cur.itunesImage = href
                        } else if (channelItunesImage == null) channelItunesImage = href
                    }

                    cur != null && ns == MEDIA && name == "thumbnail" -> picture(parser)?.let { p -> cur.thumbnails += p }
                    cur != null && ns == MEDIA && name == "content" -> {
                        val medium = parser.getAttributeValue(null, "medium")
                        val type = parser.getAttributeValue(null, "type")
                        // The Guardian names neither: a picture's address ends as a picture file does.
                        val untyped = medium == null && type == null &&
                                FeedFields.looksLikePicture(parser.getAttributeValue(null, "url"))
                        if (medium == "image" || isPictureType(type) || untyped) {
                            picture(parser)?.let { p -> cur.contents += p }
                        }
                        if (cur.mediaDuration == null) cur.mediaDuration = parser.getAttributeValue(null, "duration")
                    }

                    cur != null && core && name == "enclosure" ->
                        parser.getAttributeValue(null, "url")?.let { url ->
                            cur.attached(url, parser.getAttributeValue(null, "type"))
                        }

                    cur != null && ns == SLASH && name == "comments" -> cur.slashComments = readText(parser)
                    cur != null && ns == THREAD && name == "total" -> cur.threadTotal = readText(parser)
                }
            } else if (event == XmlPullParser.END_TAG) {
                val ns = prefixes.ns(parser.name)
                val name = parser.name.substringAfter(':').lowercase()
                val cur = item
                if (cur != null && ns in CORE && (name == "item" || name == "entry")) {
                    item = null
                    items += cur.item()
                    if (items.size >= MAX_ITEMS) break
                }
            }
            event = parser.next()
        }
        val link = plain(feedLink)
        return Feed(
            plain(feedTitle)?.let(FeedFields::title),
            FeedFields.link(link),
            items,
            FeedFields.icon(atomIcon, rssImage, channelItunesImage, link),
        )
    }

    /** A feed's text must not be able to style a log line: [s] without Kolahal's markers. */
    private fun plain(s: String?): String? = s?.let(StyledText::strip)

    private fun isPictureType(type: String?) = type?.trim()?.lowercase()?.startsWith("image/") == true

    /** The picture an element names in its `url` attribute, with its `width` and `height`. */
    private fun picture(parser: XmlPullParser): FeedFields.Picture? {
        val url = parser.getAttributeValue(null, "url")?.takeIf { it.isNotBlank() } ?: return null
        return FeedFields.Picture(
            url.trim(),
            parser.getAttributeValue(null, "width")?.trim()?.toIntOrNull(),
            parser.getAttributeValue(null, "height")?.trim()?.toIntOrNull(),
        )
    }

    /** An RSS `<image>`: its `<url>`, `<width>` and `<height>`. The parser ends on its end tag. */
    private fun readImage(parser: XmlPullParser): FeedFields.Picture? {
        var url: String? = null
        var width: Int? = null
        var height: Int? = null
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.START_TAG -> when (parser.name.substringAfter(':').lowercase()) {
                    "url" -> url = readText(parser).trim()
                    "width" -> width = readText(parser).trim().toIntOrNull()
                    "height" -> height = readText(parser).trim().toIntOrNull()
                    else -> depth++
                }

                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return url?.takeIf { it.isNotEmpty() }?.let { FeedFields.Picture(it, width, height) }
    }

    /**
     * An item's `<author>`: an Atom author's `<name>` (then true), or the text of an RSS author, often an
     * address (then false). The parser ends on its end tag.
     */
    private fun readAuthor(parser: XmlPullParser): Pair<String, Boolean> {
        val text = StringBuilder()
        var name: String? = null
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (depth == 1 && text.length < 1000) text.append(parser.text)
                XmlPullParser.START_TAG ->
                    if (depth == 1 && name == null && parser.name.substringAfter(':').lowercase() == "name") name = readText(parser)
                    else depth++

                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return if (name != null) name to true else text.toString() to false
    }

    /**
     * Reads all text inside the current element, including nested markup (e.g. Atom XHTML content), up to
     * [MAX_TEXT] characters. [onImage] gets an `<img>` in that markup, with its declared size.
     */
    private fun readText(parser: XmlPullParser, onImage: ((FeedFields.Picture) -> Unit)? = null): String {
        val sb = StringBuilder()
        var depth = 1
        while (depth > 0) {
            when (parser.next()) {
                XmlPullParser.TEXT, XmlPullParser.CDSECT -> if (sb.length < MAX_TEXT) {
                    val text = parser.text
                    sb.append(text, 0, minOf(text.length, MAX_TEXT - sb.length))
                }

                XmlPullParser.START_TAG -> {
                    depth++
                    if (onImage != null && parser.name.substringAfter(':').equals("img", ignoreCase = true)) {
                        parser.getAttributeValue(null, "src")?.takeIf { it.isNotBlank() }?.let { src ->
                            onImage(
                                FeedFields.Picture(
                                    src.trim(),
                                    parser.getAttributeValue(null, "width")?.trim()?.toIntOrNull(),
                                    parser.getAttributeValue(null, "height")?.trim()?.toIntOrNull(),
                                )
                            )
                        }
                    }
                }

                XmlPullParser.END_TAG -> depth--
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return sb.toString()
    }

    /**
     * The text of [s], HTML, from its first [MAX_HTML] characters: the time Android takes grows with the square of the number of
     * tags. A picture written into a long one (`data:image/…`) is left out first, as its text comes after it.
     */
    private fun stripHtml(s: String): String {
        val html = if (s.length <= MAX_HTML) s else s.replace(INLINE_PICTURE, "").takeWhole(MAX_HTML)
        return Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString()
    }

    private fun cleanSummary(s: String): String? {
        val text = stripHtml(s).replace(SPACES, " ").trim()
        if (text.isEmpty()) return null
        return if (text.length > SUMMARY_MAX) text.takeWhole(SUMMARY_MAX - 1) + "…" else text
    }
}
