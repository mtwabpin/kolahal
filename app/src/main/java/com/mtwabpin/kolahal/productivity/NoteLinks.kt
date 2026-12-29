// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import com.mtwabpin.kolahal.data.takeWhole

/**
 * Web addresses in a note's words, found so the Notes editor can underline them and offer to open
 * the one the cursor is in. The note's text is never changed.
 * - A link starts with `http://`, `https://` or `www.` and runs to the next space, `<`, `>` or `"`.
 * - Punctuation after it, as at the end of a sentence, is not part of it; a `)` is, when the link
 *   opened one (a Wikipedia link).
 * - A `www.` address opens over https. Bare names such as `example.com` are not links.
 * - The address opened has its `http` or `https` in lower case, as a keyboard that starts a line
 *   with a capital writes `Https://`: Android finds no app for a scheme in capitals.
 */
object NoteLinks {
    /** A link in some text: where it starts and ends (exclusive), and the address to open. */
    data class Link(val start: Int, val end: Int, val url: String)

    private val link = Regex("""(?:https?://|www\.)[^\s<>"]+""", RegexOption.IGNORE_CASE)

    /** Marks that end a sentence rather than an address, when they come last. */
    private const val TRAILING = ".,;:!?'\")]}"

    /** Every link in [text], in order. */
    fun find(text: CharSequence): List<Link> = link.findAll(text).mapNotNull { match ->
        val address = trim(match.value)
        if (address.length <= 4 || '.' !in address) return@mapNotNull null
        val url = if (address.startsWith("www.", ignoreCase = true)) "https://$address"
        else address.substringBefore("://").lowercase() + address.substring(address.indexOf("://"))
        Link(match.range.first, match.range.first + address.length, url)
    }.toList()

    /** The link [offset] falls in or at the end of, in [text], if any. */
    fun at(text: CharSequence, offset: Int): Link? = find(text).firstOrNull { offset in it.start..it.end }

    /**
     * [url] as a button shows it: without `https://` or `www.` and a last `/`, cut to [max]
     * characters with an ellipsis, such as `example.com/a-long-…`.
     */
    fun label(url: String, max: Int = 32): String {
        val bare = url.replaceFirst(Regex("^https?://", RegexOption.IGNORE_CASE), "")
            .replaceFirst(Regex("^www\\.", RegexOption.IGNORE_CASE), "")
            .removeSuffix("/")
        return if (bare.length <= max) bare else bare.takeWhole(max - 1) + "…"
    }

    private fun trim(address: String): String {
        var end = address.length
        // Counted once, as the end only moves back over `)`: an address may end in thousands of them.
        val opened = address.count { it == '(' }
        var closed = address.count { it == ')' }
        while (end > 0 && address[end - 1] in TRAILING) {
            if (address[end - 1] == ')') {
                if (opened >= closed) break
                closed--
            }
            end--
        }
        return address.substring(0, end)
    }
}
