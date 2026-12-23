// LAST_UPDATED: [2026-12-23 Wed 10:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.app.WallpaperManager
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter

/** Whether the live wallpaper has to draw: it can be seen, and home doesn't cover it. Pure. */
internal class WallpaperSight {
    private var visible = false
    private var covered = false

    /** Someone can see it. */
    val seen: Boolean get() = visible && !covered

    /** Android shows or hides it. Each time it starts uncovered: home says again when it covers it. */
    fun visible(on: Boolean) {
        visible = on
        covered = false
    }

    /**
     * A command from home ([CoverWallpaper]). Android's [preview] of it is never covered. Nor is one that isn't shown,
     * such as the lock screen's own while home is in front: Android sends each command to all of them.
     */
    fun command(action: String?, preview: Boolean) {
        when (action) {
            COVERED -> covered = visible && !preview
            SHOWN -> covered = false
        }
    }

    companion object {
        const val COVERED = "com.mtwabpin.kolahal.covered"
        const val SHOWN = "com.mtwabpin.kolahal.shown"
    }
}

/** How long after the first time home says again that it covers the wallpaper: Android may show it only then. */
private const val AGAIN_MS = 500L

/**
 * While [covered], tells the live wallpaper that home covers it, so Kolahal's own stops drawing. Home's window can let
 * the wallpaper through on one page (`log.wallpaper`, `widgets.wallpaper`) while another, or a shader, hides it. To Android
 * it is visible all that time, and to change the window's flag would lay home out again.
 *
 * Only while home is in front. When it is left, or [covered] ends, the wallpaper draws again at once. Another app's
 * wallpaper doesn't know the command and ignores it.
 */
@Composable
internal fun CoverWallpaper(covered: Boolean) {
    if (!covered) return
    val view = LocalView.current
    val window = LocalWindowInfo.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(view, window, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                // Android passes a command on only from the window the wallpaper is behind, which home is once it has the focus.
                snapshotFlow { window.isWindowFocused }.filter { it }.collectLatest {
                    tell(view, WallpaperSight.COVERED)
                    delay(AGAIN_MS)
                    tell(view, WallpaperSight.COVERED)
                }
            } finally {
                tell(view, WallpaperSight.SHOWN)
            }
        }
    }
}

private fun tell(view: View, action: String) {
    val token = view.windowToken ?: return
    runCatching { WallpaperManager.getInstance(view.context).sendWallpaperCommand(token, action, 0, 0, 0, null) }
}
