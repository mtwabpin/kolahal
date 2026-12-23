// LAST_UPDATED: [2026-12-23 Wed 23:16]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

/**
 * How a countdown writes its moment ("28 Jan 2027", "28 Jan", "17:25", as [WidgetWords.countdownEnds]
 * has it) where the room is small: beside its label, in a small tile, or at the end of its title.
 * Pure, so it is unit tested.
 */
internal object CountdownMoment {
    private val WORDS = Regex("""[^\p{L}\p{N}:]+""")

    /** What a small tile has: the moment's [day] ("28 Jan") and what is [under] it, or null for nothing. */
    data class Short(val day: String, val under: String?)

    /** [moment] without its year ("28 Jan"), and the year, or null when it has none. */
    fun parts(moment: String): Pair<String, String?> {
        val cut = moment.lastIndexOf(' ')
        val last = moment.substring(cut + 1)
        return if (cut > 0 && last.length >= 4 && last.all(Char::isDigit)) moment.substring(0, cut) to last else moment to null
    }

    /**
     * Whether [label] says [moment] already: "to 28 January" for "28 Jan 2027", "ends at 17:25" for
     * "17:25". The day and the month have to stand together, so "28 days in January" does not say it.
     */
    fun said(label: String?, moment: String): Boolean {
        if (label == null) return false
        val words = label.split(WORDS).filter(String::isNotEmpty)
        val wanted = parts(moment).first.split(WORDS).filter(String::isNotEmpty)
        if (wanted.isEmpty()) return false
        // Each word of the moment, in any order ("January 28"), in as many words of the label and one more ("28 de enero").
        return (words + "").windowed(wanted.size + 1, partialWindows = true).any { some ->
            wanted.all { w -> some.any { matches(it, w) } }
        }
    }

    /** Whether the label's word [word] is the moment's [wanted]: a number as it is or with its ending ("28th"), a month in full or short. */
    private fun matches(word: String, wanted: String): Boolean =
        if (wanted.first().isDigit()) word == wanted || word.length == wanted.length + 2 && word.startsWith(wanted) && word.takeLast(2).all(Char::isLetter)
        else word.startsWith(wanted, ignoreCase = true)

    /** [moment] for a small tile: its day, and under it its year with the [label], which is left out where it says the day too. */
    fun short(moment: String, label: String?): Short {
        val (day, year) = parts(moment)
        return Short(day, listOfNotNull(year, label.takeUnless { said(it, moment) }).joinToString(DotJoin.DOT).ifEmpty { null })
    }
}
