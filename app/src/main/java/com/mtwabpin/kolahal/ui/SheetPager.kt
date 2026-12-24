// LAST_UPDATED: [2026-12-24 Thu 20:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerScope
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/**
 * The pager of a sheet that shows one of a list's items at a time, and goes to the next with a swipe
 * left and to the one before with a swipe right: a shader's ([com.mtwabpin.kolahal.ui.shaders.ShaderSheet]), a
 * feed item's preview.
 * Left and right are the screen's, also in a right-to-left layout, as a feed item's swipes are: the
 * pager is laid out left to right, while each page keeps the layout's own direction for its words
 * and rows. [key] names each page's item, so the item shown stays when the list changes. Pages sit
 * at the top of their room.
 */
@Composable
internal fun SheetPager(
    state: PagerState,
    key: (Int) -> Any,
    modifier: Modifier = Modifier,
    page: @Composable PagerScope.(Int) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        HorizontalPager(
            state,
            key = key,
            verticalAlignment = Alignment.Top,
            // A swipe's leftover speed would stretch the page once it is in place.
            overscrollEffect = null,
            modifier = modifier,
        ) { index ->
            // The page's whole width, so a narrow page sits at its own start, the right in a
            // right-to-left layout, and not at the pager's left.
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                Box(Modifier.fillMaxWidth()) { page(index) }
            }
        }
    }
}

/**
 * Calls [onSettled] with the page [pager] comes to rest on: the first one, then the one after each
 * swipe. It calls the newest [onSettled] by identity: two references to one function are equal, yet
 * each holds the caller's values of its time.
 */
@Composable
internal fun OnSettled(pager: PagerState, onSettled: (Int) -> Unit) {
    val newest = remember { mutableStateOf(onSettled, referentialEqualityPolicy()) }.apply { value = onSettled }
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.collect { newest.value(it) }
    }
}

/**
 * Where a sheet's item is in its list, for page [page] of [count]: "3 of 40". With [more], the list
 * goes on past the [count] items read so far: "3 of 100+". Null for the only one: there is nothing to swipe to.
 */
internal fun placeOf(page: Int, count: Int, more: Boolean = false): String? =
    if (count <= 1 && !more) null else "${page + 1} of $count" + if (more) "+" else ""

/** A sheet's [place] in its list ([placeOf]). Nothing for null. */
@Composable
internal fun SheetPlace(place: String?, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.labelLarge) {
    if (place == null) return
    Text(
        place,
        style = style,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * A sheet's grey line, [line], with the item's [place] in its list at its end ([placeOf]): a plugin's facts, a shared one's
 * file, a feed item's details. So the place takes no line of its own, and the texts around it stay where they are without it.
 * [style] is the line's: the place is as tall as one line of it, and stands beside the first when there are more.
 */
@Composable
internal fun LineWithPlace(place: String?, style: TextStyle, line: @Composable (Modifier) -> Unit) {
    Row {
        line(Modifier.weight(1f).alignByBaseline())
        SheetPlace(place, Modifier.alignByBaseline().padding(start = 12.dp), MaterialTheme.typography.labelLarge.copy(lineHeight = style.lineHeight))
    }
}
