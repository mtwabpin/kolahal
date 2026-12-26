// LAST_UPDATED: [2026-12-26 Sat 11:21]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/**
 * For a window that another app or a computer can open and where a tap agrees to something: a tap through another app's window over
 * this one does nothing. Use it inside the sheet or dialog that has the button, as that is a window of its own.
 *
 * It is set on the parent of Compose's view. Android checks it in `View.dispatchTouchEvent`, which Compose's own view replaces.
 */
@Composable
internal fun IgnoreObscuredTouches() {
    val view = LocalView.current
    DisposableEffect(view) {
        (view.parent as? View)?.filterTouchesWhenObscured = true
        onDispose { }
    }
}
