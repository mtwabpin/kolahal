// LAST_UPDATED: [2026-12-23 Wed 23:20]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

/** Where an agenda says how many events it has no room for ("+3 more"). Pure, so it is unit tested. */
internal object AgendaMore {
    /** The [count] of events a Plain or Tonal agenda draws, and whether "+3 more" ends the first day's heading, not a line under them. */
    data class Shown(val count: Int, val inHeading: Boolean)

    /**
     * What a Plain or Tonal agenda [heightDp] tall draws of days with [perDay] events ([WidgetWords.agendaShown] has the
     * measures). "+3 more" is a line under the events, [moreDp] tall. It ends the first day's heading instead where the
     * line would cost an event or has no room, as on a 4x1 card, and the heading has the room for it ([headingFits]).
     */
    fun shown(perDay: List<Int>, heightDp: Int, headDp: Int, rowDp: Int, moreDp: Int, headingFits: Boolean): Shown {
        val under = WidgetWords.agendaShown(perDay, heightDp, headDp, rowDp, moreDp)
        if (under >= perDay.sum() || !headingFits) return Shown(under, false)
        val all = WidgetWords.agendaShown(perDay, heightDp, headDp, rowDp, 0)
        val fits = usedDp(perDay, under, headDp, rowDp) + moreDp <= heightDp
        return if (all > under || !fits) Shown(all, true) else Shown(under, false)
    }

    /** What the first [count] events take: a row each, and a heading for each day that has one of them. */
    private fun usedDp(perDay: List<Int>, count: Int, headDp: Int, rowDp: Int): Int {
        var left = count
        var used = 0
        for (events in perDay) {
            if (left <= 0) break
            used += headDp + minOf(events, left) * rowDp
            left -= events
        }
        return used
    }

    /** Where a dated agenda says it: nowhere, on a [LINE] under the events, or at the [END] of the last one. */
    enum class Place { NONE, LINE, END }

    /**
     * Where the looks with a date say that [more] events are left out: on a line [lineDp] tall in the [freeDp] under the
     * events, else at the end of the last event's row on a [wide] card. A narrow card without that line doesn't say it.
     */
    fun place(more: Int, freeDp: Int, lineDp: Int, wide: Boolean): Place = when {
        more <= 0 -> Place.NONE
        freeDp >= lineDp -> Place.LINE
        wide -> Place.END
        else -> Place.NONE
    }
}
