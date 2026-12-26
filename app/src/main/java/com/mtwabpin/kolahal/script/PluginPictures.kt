// LAST_UPDATED: [2026-12-26 Sat 10:28]
// REVIEWED: no
package com.mtwabpin.kolahal.script

/**
 * The pictures of a shared plugin: what they are called, their order and how large they may be. They are in its `pictures`
 * folder (`scripts/<name>/pictures/`), and Get plugins shows them on its sheet. The plugins repository's check
 * (tools/check.mjs) has the same rules. Pure.
 *
 * A picture's name says what it shows, and the order is always that of [Kind]: its pages, its widgets, then what its command
 * prints. So an author has nothing to set up.
 */
object PluginPictures {
    /** The folder beside the plugin. */
    const val FOLDER = "pictures"

    /** What a picture shows. [word] starts its name, and [most] is how many a plugin may have. */
    enum class Kind(val word: String, val most: Int) { PAGE("page", 3), WIDGET("widget", 3), COMMAND("command", 2) }

    /** One picture by its name: `page-2.webp` is the second one of a page. */
    data class Name(val kind: Kind, val number: Int) : Comparable<Name> {
        val file: String get() = "${kind.word}-$number.webp"

        override fun compareTo(other: Name): Int = compareValuesBy(this, other, { it.kind }, { it.number })
    }

    /** The most bytes of one picture, and of all of a plugin's. */
    const val MAX_BYTES = 150L * 1024
    const val MAX_ALL = 600L * 1024

    /** The most pixels of one picture's sides. */
    const val MAX_WIDTH = 1080
    const val MAX_HEIGHT = 2400

    private val NAME = Regex("^(page|widget|command)-([1-9])\\.webp$")

    /** The picture called [file], or null when that is no picture's name. */
    fun name(file: String): Name? {
        val (word, number) = NAME.matchEntire(file)?.destructured ?: return null
        val kind = Kind.entries.first { it.word == word }
        return Name(kind, number.toInt()).takeIf { it.number <= kind.most }
    }
}
