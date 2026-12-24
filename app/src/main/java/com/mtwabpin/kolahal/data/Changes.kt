// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

/**
 * What a command or a page of Settings changed, for `undo` ([Lab.Feature.UNDO]): the values of what `undo` can take back, compared before
 * and after it. Pure.
 */
object Changes {
    /** What `undo` can take back: a setting, whether an app is hidden, the name you gave an app, an alias. */
    enum class Area { SETTING, HIDDEN, LABEL, ALIAS }

    /** One thing with a value: [name] is a setting's or an app's key, or an alias. */
    data class Item(val area: Area, val name: String)

    /** [item] went from [old] to [new]. Null: not set, not hidden, no name of its own, no alias. */
    data class Change(val item: Item, val old: String?, val new: String?) {
        fun reversed() = Change(item, new, old)
    }

    /** What differs between two readings of every item that has a value. */
    fun between(before: Map<Item, String>, after: Map<Item, String>): List<Change> =
        (before.keys + after.keys).map { Change(it, before[it], after[it]) }.filter { it.old != it.new }

    /** [first] and then [second], as one step. What ended as it began is no change. */
    fun joined(first: List<Change>, second: List<Change>): List<Change> {
        val later = second.associateBy { it.item }
        val both = first.map { c -> later[c.item]?.let { c.copy(new = it.new) } ?: c }
        return (both + second.filter { s -> first.none { it.item == s.item } }).filter { it.old != it.new }
    }
}
