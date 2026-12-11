// LAST_UPDATED: [2026-12-11 Fri 16:49]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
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

/** [LazyListScope.items] whose rows move with the list. */
internal inline fun <T> LazyListScope.animatedItems(
    items: List<T>,
    noinline key: (T) -> Any,
    crossinline content: @Composable LazyItemScope.(T) -> Unit,
) = items(items.size, key = { key(items[it]) }) {
    val scope = this
    Column(Modifier.animateItem()) { scope.content(items[it]) }
}

/** [LazyListScope.items] with each row's index, whose rows move with the list. */
internal inline fun <T> LazyListScope.animatedItemsIndexed(
    items: List<T>,
    noinline key: (Int, T) -> Any,
    crossinline content: @Composable LazyItemScope.(Int, T) -> Unit,
) = items(items.size, key = { key(it, items[it]) }) {
    val scope = this
    Column(Modifier.animateItem()) { scope.content(it, items[it]) }
}
