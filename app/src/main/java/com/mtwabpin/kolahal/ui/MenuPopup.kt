// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.DropdownMenuPopupPositionProvider
import androidx.compose.material3.MenuAnchorPosition
import androidx.compose.material3.MenuDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mtwabpin.kolahal.ui.theme.OnGround
import kotlinx.coroutines.flow.first

/**
 * The app's menu: Material's [DropdownMenuPopup], which takes at most the room it has above or below
 * its anchor and scrolls, so every item can be reached however many there are (a long list of feeds
 * or tags). Its groups keep their shapes and shadows, and grey and red words read on their color
 * ([OnGround]). Every menu in the app opens through this one; a picked item gets [inViewAtOpen], so it
 * is in view when the menu opens.
 */
@Composable
fun MenuPopup(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val density = LocalDensity.current
    val inner = MenuDefaults.rememberDropdownMenuPopupPositionProvider(MenuAnchorPosition.Below)
    val provider = remember(inner, density) {
        RoomyProvider(inner, with(density) { SHADOW_ROOM.roundToPx() }, with(density) { MENU_MARGIN.roundToPx() })
    }
    DropdownMenuPopup(expanded = expanded, onDismissRequest = onDismissRequest, popupPositionProvider = provider) {
        val pad = provider.pad
        CompositionLocalProvider(LocalMenuRoom provides provider) {
            OnGround(MenuDefaults.groupStandardContainerColor) {
                Column(
                    Modifier
                        .heightIn(max = with(density) { (provider.room + 2 * pad).toDp() })
                        .verticalScroll(rememberScrollState())
                        // Room for the groups' shadows, which the scroll would cut off at its edges.
                        .padding(SHADOW_ROOM)
                        .then(modifier),
                    content = content,
                )
            }
        }
    }
}

/**
 * On a menu's picked item ([selected]): scrolls it into view as the menu opens, when the list is longer
 * than the menu's room ([MenuPopup]).
 */
@Composable
fun Modifier.inViewAtOpen(selected: Boolean): Modifier {
    if (!selected) return this
    val requester = remember { BringIntoViewRequester() }
    val menu = LocalMenuRoom.current
    LaunchedEffect(requester) {
        // Once the menu has its room (it opens with none, until it is first placed) and is laid out in it.
        if (menu != null) snapshotFlow { menu.room }.first { it > 0 }
        withFrameNanos {}
        withFrameNanos {}
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester)
}

/** The menu [MenuPopup] opened, for [inViewAtOpen] to wait for its room. */
private val LocalMenuRoom = staticCompositionLocalOf<RoomyProvider?> { null }

/** Clear space around a menu's groups for their shadows, which [MenuPopup]'s position takes back. */
private val SHADOW_ROOM = 8.dp

/** Material's room kept between a menu and the window's edge (its internal MenuVerticalMargin). */
private val MENU_MARGIN = 48.dp

/**
 * Places a menu as [inner] does, by its groups without [pad] around them, and says in [room] how tall
 * they may be: the more of the room above and below the anchor, less Material's [margin] at the edge.
 */
private class RoomyProvider(
    private val inner: DropdownMenuPopupPositionProvider,
    val pad: Int,
    private val margin: Int,
) : DropdownMenuPopupPositionProvider {
    /** Until the menu is first placed, none: it opens from nothing, so that frame isn't seen. */
    var room by mutableIntStateOf(0)
        private set

    override val transformOrigin: TransformOrigin get() = inner.transformOrigin

    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize,
    ): IntOffset {
        val above = anchorBounds.top - margin
        val below = windowSize.height - margin - anchorBounds.bottom
        room = maxOf(above, below, 0)
        val shown = IntSize((popupContentSize.width - 2 * pad).coerceAtLeast(0), (popupContentSize.height - 2 * pad).coerceAtLeast(0))
        val at = inner.calculatePosition(anchorBounds, windowSize, layoutDirection, shown)
        return IntOffset(at.x - pad, at.y - pad)
    }
}
