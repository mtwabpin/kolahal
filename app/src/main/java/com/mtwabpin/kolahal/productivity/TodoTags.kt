// LAST_UPDATED: [2026-12-24 Thu 13:53]
// REVIEWED: no
package com.mtwabpin.kolahal.productivity

import java.text.Normalizer
import java.util.Locale

/**
 * A todo's tags ([Todo.tags]): short lower-case words, such as `work` or `errands`. Pure.
 * A feed's tags follow the same rules ([com.mtwabpin.kolahal.feeds.FeedTags]).
 * - A tag is letters, digits, `-` and `_`, and starts with a letter; at most [MAX_LENGTH] characters.
 *   A letter's marks go with it, such as the vowel signs of Hindi, and count as characters.
 *   A todo has at most [MAX] of them.
 * - Typed in a todo's text, a word that is `#` and a tag makes it one ([split]): "Buy milk #errands"
 *   is "Buy milk", tagged `errands`. Only the whole word counts: "Room #4", "C#", "#1 priority" and
 *   "#work," stay text.
 * - The table keeps them as one text, the tags with a space between ([write], [read]).
 */
object TodoTags {
    /** The most characters a tag has. */
    const val MAX_LENGTH = 24

    /** The most tags a todo has. */
    const val MAX = 8

    /** What a tag holds: a letter, a digit, `-` or `_`, or a mark (a vowel sign, an accent) after a letter. */
    private const val PART = "(?:[\\p{L}\\p{Nd}_-]|(?<=[\\p{L}\\p{M}])\\p{M})"

    /** A tag: a letter, then up to [MAX_LENGTH] [PART]s with it. Lower case is the caller's ([of]). */
    private val TAG = Regex("\\p{L}$PART{0,${MAX_LENGTH - 1}}")
    private val PARTS = Regex(PART)

    /**
     * [text] in lower case, each accent as one letter with its own where there is such a letter, so that a tag typed in
     * two ways is one. Turkish's capital İ is an i: lower case alone leaves its dot as a mark.
     */
    private fun small(text: String): String =
        Normalizer.normalize(Normalizer.normalize(text, Normalizer.Form.NFC).lowercase(Locale.ROOT).replace("i\u0307", "i"), Normalizer.Form.NFC)

    /** [word] as a tag: lower case, without a `#` before it; null when it is no tag. */
    fun of(word: String): String? {
        val tag = small(word.trim().removePrefix("#"))
        return tag.takeIf { TAG.matches(it) }
    }

    /** What a field that takes one tag keeps of [typed]: only what a tag may hold, in lower case. A `#` typed first goes. */
    fun field(typed: String): String = PARTS.findAll(small(typed)).take(MAX_LENGTH).joinToString("") { it.value }

    /** What a tag can't hold, in a [name]. */
    private val OTHER = Regex("(?:(?!$PART).)+", RegexOption.DOT_MATCHES_ALL)

    /**
     * The tag for [name], a name from elsewhere that may have spaces and signs, such as a folder in
     * another reader's file: "Tech News" is `tech-news`, "News & Politics" `news-politics`. Longer ones
     * are cut. Null when no tag can say it: "2024".
     */
    fun named(name: String): String? {
        return small(name).replace("'", "").replace("’", "").replace(OTHER, "-").trim('-', '_')
            .take(MAX_LENGTH).trimEnd('-', '_').let(::of)
    }

    /** Whether [word] is a tag as it is typed in a todo's text: `#` and a tag ([of]). */
    fun isTyped(word: String): Boolean = word.length > 1 && word[0] == '#' && of(word) != null

    /**
     * A typed todo and its tags: "Buy milk #errands" is "Buy milk" and `errands`. Each word that is
     * a typed tag ([isTyped]) is taken out of the text, while the todo has room for it ([MAX]); one
     * typed twice counts once. Without a tag, the text is [typed] as it is, trimmed.
     */
    fun split(typed: String): Split {
        val words = Regex("\\S+").findAll(typed).map { it.value }.toList()
        if (words.none(::isTyped)) return Split(typed.trim(), emptyList())
        val tags = ArrayList<String>()
        val rest = ArrayList<String>()
        for (w in words) {
            val tag = if (isTyped(w)) of(w) else null
            when {
                tag == null -> rest += w
                tag in tags -> Unit
                tags.size < MAX -> tags += tag
                else -> rest += w
            }
        }
        return Split(rest.joinToString(" "), tags)
    }

    /** What [split] gives: the todo's [text], without the tags typed in it, and its [tags], in the order typed. */
    data class Split(val text: String, val tags: List<String>)

    /** [tags] and then [more], each once, at most [MAX]: a todo's tags with those typed added. */
    fun merged(tags: List<String>, more: List<String>): List<String> = (tags + more).distinct().take(MAX)

    /** The table's text for [tags]: each once, with a space between; null for none. */
    fun write(tags: List<String>): String? =
        tags.mapNotNull(::of).distinct().take(MAX).joinToString(" ").takeIf { it.isNotEmpty() }

    /** The tags the table's [text] holds ([write]). A word that is no tag (a hand-edited backup) is left out. */
    fun read(text: String?): List<String> =
        text?.split(' ', '\t', '\n', ',')?.mapNotNull { w -> w.takeIf { it.isNotBlank() }?.let(::of) }
            ?.distinct()?.take(MAX).orEmpty()

    /** The todos of [list] tagged [tag], in their order; all of them for a null [tag]. */
    fun filter(list: List<Todo>, tag: String?): List<Todo> =
        if (tag == null) list else list.filter { tag in it.tags }

    /** Every tag on a todo of [list], open or done, in the order of the alphabet. */
    fun all(list: List<Todo>): List<String> = inOrder(list.map { it.tags })

    /** The tags in [lists], the tags of one thing each, once, in the order of the alphabet. */
    fun inOrder(lists: List<List<String>>): List<String> = lists.flatten().distinct().sorted()

    /** For each tag on a todo of [list] ([all]), in that order: how many open todos have it. A tag on done todos alone has 0. */
    fun openCounts(list: List<Todo>): List<Pair<String, Int>> =
        all(list).map { tag -> tag to list.count { !it.done && tag in it.tags } }

    /** The tag the Todo window shows ([wanted]), while a todo of [list] has it; else null, all of them. */
    fun shown(list: List<Todo>, wanted: String?): String? = wanted?.takeIf { w -> list.any { w in it.tags } }

    /** The tags most used first, then in the order of the alphabet: the order the suggestions take ([suggested]). */
    fun byUse(list: List<Todo>): List<String> = mostUsed(list.map { it.tags })

    /** The tags in [lists], the tags of one thing each: most used first, then in the order of the alphabet. */
    fun mostUsed(lists: List<List<String>>): List<String> =
        lists.flatten().groupingBy { it }.eachCount().entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .map { it.key }

    /**
     * The tag being typed in [text] with the cursor at [cursor]: the word that ends there, when it is
     * `#` and the start of a tag (`#`, `#er`). Null when the cursor is elsewhere.
     */
    fun typing(text: String, cursor: Int): Typing? {
        if (cursor !in 0..text.length) return null
        // The cursor ends the word: nothing after it but a space or the end.
        if (cursor < text.length && !text[cursor].isWhitespace()) return null
        var start = cursor
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        val word = text.substring(start, cursor)
        if (!word.startsWith("#")) return null
        val part = word.drop(1)
        if (part.isEmpty()) return Typing(start, cursor, "")
        return if (part[0] == '#') null else of(part)?.let { Typing(start, cursor, it) }
    }

    /** A tag being typed ([typing]): `#` at [start], the cursor at [end], and the letters after the `#` ([part]). */
    data class Typing(val start: Int, val end: Int, val part: String)

    /**
     * The tags to offer while [typing] is typed in [text]: those of [known] (most used first) that start
     * with its letters, without one the text has typed already. At most [most].
     */
    fun suggested(known: List<String>, text: String, typing: Typing, most: Int = 8): List<String> {
        val typed = split(text.removeRange(typing.start, typing.end)).tags.toSet()
        return known.filter { it.startsWith(typing.part) && it !in typed }.take(most)
    }

    /** [text] with [typing] completed to [tag]: `#tag` and a space after it, and where the cursor goes, after the space. */
    fun complete(text: String, typing: Typing, tag: String): Pair<String, Int> {
        val after = text.substring(typing.end)
        val insert = "#$tag" + if (after.startsWith(" ")) "" else " "
        val out = text.substring(0, typing.start) + insert + after
        return out to typing.start + insert.length + if (after.startsWith(" ")) 1 else 0
    }

    /** How a todo's tags are written in the log and in a typed list: `#home #work`. Empty for none. */
    fun words(tags: List<String>): String = tags.joinToString(" ") { "#$it" }
}
