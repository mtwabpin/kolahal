// LAST_UPDATED: [2026-12-23 Wed 23:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/*
 * Items of a lazy list that move with the list: an item that comes fades in, one that goes fades out,
 * and the others slide to their new places, with Material's default item motion (Modifier.animateItem).
 * With Android's animations off, each change shows at once. Each key must stay the same for the same
 * thing, so that a row that moves is seen to move. The parts of an item stack as in a plain item.
 */

/** [LazyListScope.item] whose content moves with the list. */
internal fun LazyListScope.animatedItem(
    key: Any,
    contentType: Any? = null,
    content: @Composable LazyItemScope.() -> Unit,
) = item(key, contentType) {
    val scope = this
    Column(Modifier.animateItem()) { scope.content() }
}

/**
 * The content type of a list's rows, apart from its single items (a search field, a header, a hint): a row that scrolls into
 * view then takes over what a row that left was made of, not what a header was, of which it can use nothing.
 */
internal const val ROW = "row"

/** [LazyListScope.items] whose rows move with the list. */
internal inline fun <T> LazyListScope.animatedItems(
    items: List<T>,
    noinline key: (T) -> Any,
    crossinline content: @Composable LazyItemScope.(T) -> Unit,
) = items(items.size, key = { key(items[it]) }, contentType = { ROW }) {
    val scope = this
    Column(Modifier.animateItem()) { scope.content(items[it]) }
}

/** [LazyListScope.items] with each row's index, whose rows move with the list. */
internal inline fun <T> LazyListScope.animatedItemsIndexed(
    items: List<T>,
    noinline key: (Int, T) -> Any,
    crossinline content: @Composable LazyItemScope.(Int, T) -> Unit,
) = items(items.size, key = { key(it, items[it]) }, contentType = { ROW }) {
    val scope = this
    Column(Modifier.animateItem()) { scope.content(it, items[it]) }
}

/**
 * A list at its top stays there when the rows over its others change ([rows]: which there are, compared by value).
 * A lazy list keeps its first row in place, so one that comes above it would be out of view, behind the top bar.
 * A list scrolled down stays where it is.
 *
 * The list's content must take what [rows] is made of as a plain value read in the composition. A state read in the
 * content redraws the list first, and with the new row above it the list is no longer at its top here.
 */
@Composable
internal fun StayAtTop(list: LazyListState, rows: Any) {
    val before = remember(list) { arrayOf(rows) }
    SideEffect {
        // Not before the list has rows: a page come back to still has its place to go to then.
        if (before[0] != rows && list.layoutInfo.totalItemsCount > 0 && !list.canScrollBackward) list.requestScrollToItem(0)
        before[0] = rows
    }
}
