// LAST_UPDATED: [2026-12-10 Thu 17:01]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.widgets.WidgetLocation
import com.mtwabpin.kolahal.widgets.WidgetPage
import com.mtwabpin.kolahal.widgets.WidgetPages

/**
 * `widgets.start`: the widgets page home opens on, or none. Pure, so it can be unit tested.
 * - It is stored as the page's id in `home.pages` ([HomeOrder.idOf]): `widgets` for page 1,
 *   `widgets:3` for a later one. The id stays with the page when it is renamed, moved in Page order,
 *   or when a page before it is removed, so home keeps opening on the same page.
 * - It is typed as the page's number or name ([typed]): `config widgets.start 2`.
 * - A page that is gone gives page 1 ([index]).
 */
object WidgetsStart {
    /** Home opens on the log. */
    const val OFF = "off"

    /** [raw] as stored: off, or the id a widgets page can have. Null for anything else. */
    fun parse(raw: String): String? {
        val v = raw.trim().lowercase()
        return if (v == OFF || HomeOrder.isWidgetsId(v)) v else null
    }

    /**
     * What was typed ([raw]) as stored, with [pages] the widgets pages there are: off; a page's id; or a
     * page's number or name ([WidgetPages.find]) as that page's id. Null when no page is meant.
     */
    fun typed(raw: String, pages: List<WidgetPage>): String? {
        val v = raw.trim()
        parse(v)?.let { id -> if (id == OFF || pages.any { HomeOrder.idOf(it.location) == id }) return id }
        return WidgetPages.find(pages, v)?.let { of(pages[it]) }
    }

    /** The value that makes home open on [page]. */
    fun of(page: WidgetPage): String = HomeOrder.idOf(page.location)

    /**
     * A backup's [value] as stored here: off, or its page's id here ([HomeOrder.importedId]); page 1 when
     * its page didn't come.
     */
    fun imported(value: String, into: Map<String, String>): String =
        if (value == OFF) OFF else HomeOrder.importedId(value, into) ?: HomeOrder.idOf(WidgetLocation.PANEL)

    /**
     * [value] once the page at [removed] is gone: page 1 when home opened on that page, so a page added
     * later, which can get the same id ([WidgetPages.added]), doesn't take its place. Else [value].
     */
    fun afterRemoving(value: String, removed: String): String =
        if (value == HomeOrder.idOf(removed)) HomeOrder.idOf(WidgetLocation.PANEL) else value

    /**
     * The index in [pages] of the page home opens on with [value]: null for off, or with no pages;
     * page 1 (0) when its page is gone.
     */
    fun index(value: String, pages: List<WidgetPage>): Int? {
        if (value == OFF || pages.isEmpty()) return null
        return pages.indexOfFirst { of(it) == value }.takeIf { it >= 0 } ?: 0
    }
}
