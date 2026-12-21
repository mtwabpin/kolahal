// LAST_UPDATED: [2026-12-21 Mon 11:00]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.todo

import com.mtwabpin.kolahal.productivity.TodoSort

/** When the Todo page's Reorder ([TodoScreen]) can be used. Pure. */
internal object TodoReorder {
    /**
     * Whether the menu has Reorder, and Reorder stays on: the list can be dragged, with [sort] on
     * Custom and no search ([searching]), and it shows at least two open todos that aren't pinned
     * ([movable]): those are the ones a handle moves. Reorder ends by itself when this turns false.
     */
    fun offered(sort: TodoSort, searching: Boolean, movable: Int): Boolean =
        sort == TodoSort.CUSTOM && !searching && movable >= 2
}
