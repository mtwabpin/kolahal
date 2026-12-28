// LAST_UPDATED: [2026-12-28 Mon 18:22]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.takeWhole

/**
 * The card of a widgets page being drawn at this moment, so that a crash report can name it
 * ([com.mtwabpin.kolahal.CrashReports]). A crash while drawing stops all of home, and its stack trace shows only
 * Compose and Kolahal's own code, not which widget it was. In memory only: nothing is stored while cards draw.
 */
object DrawnCard {
    /** What a crash report calls it: "the widget weather". Null while no card is drawn. The main thread sets it. */
    @Volatile
    var now: String? = null

    /** How a report names [w]. An app's widget isn't named: it may be of an app in the private space. */
    fun nameOf(w: PlacedWidget): String =
        w.source?.let { "the widget " + WidgetSource.label(it).takeWhole(60) } ?: "another app's widget"

    /** Runs [block], which measures or draws [card]. When it throws, [now] keeps the card's name for the report. */
    inline fun <T> during(card: String?, block: () -> T): T {
        if (card == null) return block()
        val outer = now
        now = card
        val done = block()
        now = outer
        return done
    }
}
