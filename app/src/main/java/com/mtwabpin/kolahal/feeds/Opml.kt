// LAST_UPDATED: [2026-12-24 Thu 13:57]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.productivity.TodoTags

/**
 * OPML import and export.
 * - OPML is simple, so a small scanner over the attributes of `<outline>` tags is enough. This avoids
 *   Android's XML parser, so the code can be tested on the JVM.
 * - Only outlines with an `xmlUrl` become feeds. The folders around one (outlines without an `xmlUrl`)
 *   become its tags, and so does its `category`, OPML's own place for them: names with a comma
 *   between, a `/` for a category in another. Each name is made a tag as [TodoTags.named] does; one no
 *   tag can say is left out.
 * - A file that lists a feed in several folders, as other readers do, gives it once, with a tag for each.
 * - An export is a plain list with the tags in `category`: other readers get every feed once, and an
 *   import here gives the tags back.
 */
object Opml {
    /** A feed in the file: its [tags] as a feed here has them ([Feed.tags]). */
    data class Entry(val title: String?, val url: String, val tags: List<String> = emptyList())

    // Match quoted values as a whole, because a `>` inside quotes doesn't need escaping.
    // The quantifiers are possessive, so the regex can't backtrack over a long value.
    // The other half is an outline's end, which closes a folder.
    private val OUTLINE =
        Regex("<outline\\b((?:[^>\"']++|\"[^\"]*+\"|'[^']*+')*+)>|</outline\\s*+>", RegexOption.IGNORE_CASE)
    private val ATTR = Regex("([A-Za-z_:][-A-Za-z0-9_:.]*)\\s*=\\s*(\"([^\"]*)\"|'([^']*)')")
    private val COMMENT = Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL)

    /** Returns the feeds listed in [xml], in document order, without duplicate URLs. */
    fun parse(xml: String): List<Entry> {
        val out = LinkedHashMap<String, Entry>()
        // The outlines open here, the outermost first: a folder's tag, or null for a feed's own outline
        // and a folder whose name makes no tag.
        val open = ArrayList<String?>()
        for (m in OUTLINE.findAll(xml.replace(COMMENT, ""))) {
            // An outline's end: the match without attributes.
            val raw = m.groups[1]?.value
            if (raw == null) {
                if (open.isNotEmpty()) open.removeAt(open.lastIndex)
                continue
            }
            val attrs = attributes(raw)
            val title = listOf(attrs["title"], attrs["text"]).firstNotNullOfOrNull { it?.trim()?.ifEmpty { null } }
            val url = attrs["xmlurl"]?.trim()?.takeIf { it.isNotEmpty() }
            if (url != null) {
                val tags = open.filterNotNull() + categories(attrs["category"])
                val known = out[url]
                out[url] = if (known == null) Entry(title, url, TodoTags.merged(tags, emptyList()))
                else known.copy(tags = TodoTags.merged(known.tags, tags))
            }
            // `<outline …/>` is closed already.
            if (!raw.trimEnd().endsWith("/")) open += if (url == null) title?.let(TodoTags::named) else null
        }
        return out.values.toList()
    }

    /** The tags of a `category` attribute: `Tech,/News/World` is `tech`, `news` and `world`. */
    private fun categories(value: String?): List<String> =
        value?.split(',', '/')?.mapNotNull(TodoTags::named).orEmpty()

    /** Builds an OPML 2.0 document for [feeds]. */
    fun write(feeds: List<Entry>, title: String = "Kolahal feeds"): String = buildString {
        append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        append("<opml version=\"2.0\">\n")
        append("  <head><title>").append(escape(title)).append("</title></head>\n")
        append("  <body>\n")
        for ((feedTitle, url, tags) in feeds) {
            val name = escape(feedTitle ?: url)
            append("    <outline type=\"rss\" text=\"").append(name)
                .append("\" title=\"").append(name)
                .append("\" xmlUrl=\"").append(escape(url))
            if (tags.isNotEmpty()) append("\" category=\"").append(escape(tags.joinToString(",")))
            append("\"/>\n")
        }
        append("  </body>\n")
        append("</opml>\n")
    }

    /** Attribute names are lowercased, because OPML files use both `xmlUrl` and `xmlurl`. */
    private fun attributes(raw: String): Map<String, String> =
        ATTR.findAll(raw).associate { m ->
            val value = m.groups[3]?.value ?: m.groups[4]?.value.orEmpty()
            m.groupValues[1].lowercase() to unescape(value)
        }

    fun escape(s: String): String = buildString(s.length) {
        for (c in s) when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }

    private val ENTITY = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|amp|lt|gt|quot|apos);")

    fun unescape(s: String): String = if ('&' !in s) s else ENTITY.replace(s) { m ->
        when (val e = m.groupValues[1]) {
            "amp" -> "&"
            "lt" -> "<"
            "gt" -> ">"
            "quot" -> "\""
            "apos" -> "'"
            else -> {
                val code =
                    if (e.startsWith("#x")) e.substring(2).toIntOrNull(16) else e.substring(1)
                        .toIntOrNull()
                // A lone surrogate is only half a character, so keep the entity as written.
                code?.takeIf { Character.isValidCodePoint(it) && it !in 0xD800..0xDFFF }
                    ?.let { String(Character.toChars(it)) } ?: m.value
            }
        }
    }
}

/**
 * Subscribes to every feed in an OPML document and returns how many were new. Invalid URLs are
 * skipped. The new feeds come last, in the document's order ([FeedRepository.add]), with the tags the
 * document gives them. A feed you have already stays as it is, its tags too.
 */
fun FeedRepository.importOpml(xml: String): Int {
    val before = feeds().mapTo(HashSet()) { it.id }
    for ((title, url, tags) in Opml.parse(xml)) runCatching {
        val feed = add(url, title, FeedScheduler.DEFAULT_INTERVAL_MIN)
        if (feed.id !in before && tags.isNotEmpty()) changeTags(feed.id, add = tags)
    }
    return feeds().size - before.size
}

/** Returns all subscriptions as an OPML document, in their order ([FeedRepository.move]). */
fun FeedRepository.exportOpml(): String = Opml.write(feeds().map { Opml.Entry(it.title, it.url, it.tags) })
