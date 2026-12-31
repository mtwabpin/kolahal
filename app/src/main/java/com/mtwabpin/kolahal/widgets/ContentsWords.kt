// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import kotlin.math.roundToInt

/**
 * What a contents card ([WidgetSpec.Contents]) says of how far the user is, on the page and in the log ([PageText]), and
 * which of its sections start open. Pure, so JVM tests cover it.
 */
object ContentsWords {
    /** Whether the plugin says of any item how much is done. Without one, the card has no rings and no counts: a recipe book. */
    fun hasDone(contents: WidgetSpec.Contents): Boolean = contents.sections.any { s -> s.items.any { it.done != null } }

    fun isDone(item: WidgetSpec.SectionItem): Boolean = (item.done ?: 0f) >= 1f

    /** How many of a section's items are done. */
    fun done(section: WidgetSpec.Section): Int = section.items.count(::isDone)

    /** "3 of 6": how many of a section's items are done. */
    fun count(section: WidgetSpec.Section): String = "${done(section)} of ${section.items.size}"

    /** "40%" for an item that is begun and not done; null for any other. It is never 0% or 100%. */
    fun percent(done: Float?): String? =
        done?.takeIf { it > 0f && it < 1f }?.let { "${(it * 100).roundToInt().coerceIn(1, 99)}%" }

    /**
     * What a screen reader says of an item after its words: "Done", "40% done" or "Not done", where the card has rings
     * ([rings], [hasDone]), and "Current" before it for the one the user is at. Null for nothing.
     */
    fun said(item: WidgetSpec.SectionItem, rings: Boolean): String? {
        val done = when {
            !rings -> null
            isDone(item) -> "Done"
            else -> percent(item.done)?.let { "$it done" } ?: "Not done"
        }
        if (!item.now) return done
        return listOfNotNull("Current", done?.lowercase()).joinToString(", ")
    }

    /**
     * The sections that start open, by their place: those with `open`; without any, the one with the item the user is
     * at (`now`); without that, the first.
     */
    fun startOpen(contents: WidgetSpec.Contents): Set<Int> {
        val sections = contents.sections
        val asked = sections.indices.filter { sections[it].open }
        if (asked.isNotEmpty()) return asked.toSet()
        return setOf(sections.indexOfFirst { s -> s.items.any { it.now } }.coerceAtLeast(0))
    }
}
