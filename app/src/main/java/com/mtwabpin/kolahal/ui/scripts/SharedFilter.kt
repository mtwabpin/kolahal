// LAST_UPDATED: [2026-12-23 Wed 09:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import com.mtwabpin.kolahal.script.ScriptCatalog

/**
 * The chips under the search of Get more plugins and Get more shaders, by where each stands: which of them the list
 * shows. One is chosen at a time; [ALL] at start. Shaders have more after them ([com.mtwabpin.kolahal.ui.shaders.SharedShaderChips]).
 */
internal enum class SharedFilter(val label: String) {
    ALL("All"),

    /** Every script with a copy installed: up to date, edited, with an update, or its name installed from another source. */
    INSTALLED("Installed"),

    /** The scripts with an update. */
    UPDATES("Updates");

    /** Whether the list shows a script that stands at [state] under this chip. */
    fun keeps(state: SharedState?): Boolean = when (this) {
        ALL -> true
        INSTALLED -> state.installed()
        UPDATES -> state?.state == ScriptCatalog.State.UPDATE_AVAILABLE
    }
}

/**
 * A copy of the script is installed: up to date, edited, with an update, or its name installed
 * from another source ([SharedState.takenBy]). A name taken by a command, an app or a script of
 * your own isn't a copy of it.
 */
internal fun SharedState?.installed(): Boolean = when (this?.state) {
    ScriptCatalog.State.INSTALLED,
    ScriptCatalog.State.UPDATE_AVAILABLE,
    ScriptCatalog.State.MODIFIED -> true

    ScriptCatalog.State.NAME_TAKEN -> takenBy != null
    else -> false
}

/** How many of the scripts at [states] (those the search finds) each chip keeps. */
internal fun sharedCounts(states: List<SharedState?>): Map<SharedFilter, Int> =
    SharedFilter.entries.associateWith { f -> states.count(f::keeps) }

/**
 * The chip the list goes by: [chosen], or [SharedFilter.ALL] when [chosen] keeps no script any
 * more. With [hold] (a search is typed, the sheet is open, or the states aren't read yet) the
 * choice stays even at 0, so it isn't lost while you type or install from the sheet.
 */
internal fun sharedFilter(chosen: SharedFilter, counts: Map<SharedFilter, Int>, hold: Boolean): SharedFilter =
    if (chosen == SharedFilter.ALL || hold || (counts[chosen] ?: 0) > 0) chosen else SharedFilter.ALL

/** The chips to show: All always, the others when they keep a script or are the one chosen ([on]). */
internal fun sharedChips(counts: Map<SharedFilter, Int>, on: SharedFilter): List<SharedFilter> =
    SharedFilter.entries.filter { it == SharedFilter.ALL || it == on || (counts[it] ?: 0) > 0 }

/** A chip's label with its count: "Installed · 6". */
internal fun chipLabel(f: SharedFilter, count: Int): String = "${f.label} · $count"

/** What the list says when it shows no [thing] ("plugin", "shader") under the chip [on] and the search [query]. */
internal fun sharedNoMatch(query: String, on: SharedFilter, thing: String = "plugin"): String {
    val q = query.trim()
    return when (on) {
        SharedFilter.ALL -> if (q.isEmpty()) "No ${thing}s shared yet" else "No $thing matches “$q”"
        SharedFilter.INSTALLED -> if (q.isEmpty()) "No installed ${thing}s" else "No installed $thing matches “$q”"
        SharedFilter.UPDATES -> if (q.isEmpty()) "No updates" else "No $thing with an update matches “$q”"
    }
}

/**
 * The short label at the end of a shared script's row, never cut off: "Update", "Installed",
 * "Edited", "Name taken", "Needs 1.2". Null for one not installed. The full sentence is
 * [stateLabel]'s. [requires] is its entry's.
 */
internal fun shortStateLabel(state: SharedState?, requires: String?): String? =
    when (state?.state) {
        ScriptCatalog.State.INSTALLED -> "Installed"
        ScriptCatalog.State.UPDATE_AVAILABLE -> "Update"
        ScriptCatalog.State.MODIFIED -> "Edited"
        ScriptCatalog.State.NAME_TAKEN -> "Name taken"
        ScriptCatalog.State.NEEDS_NEWER -> requires?.let { "Needs $it" } ?: "Needs newer"
        else -> null
    }
