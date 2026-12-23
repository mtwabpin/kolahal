// LAST_UPDATED: [2026-12-23 Wed 10:29]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** When home covers the live wallpaper ([WallpaperSight]). */
class WallpaperSightTest {
    private val sight = WallpaperSight()

    private fun command(action: String?, preview: Boolean = false) = sight.command(action, preview)

    @Test
    fun itRestsWhileHomeCoversIt() {
        assertFalse(sight.seen)
        sight.visible(true)
        assertTrue(sight.seen)
        command(WallpaperSight.COVERED)
        assertFalse(sight.seen)
        command("android.wallpaper.tap")
        assertFalse(sight.seen)
        command(WallpaperSight.SHOWN)
        assertTrue(sight.seen)
    }

    /** Hidden and shown again, as on the lock screen, it isn't covered until home says so. */
    @Test
    fun shownAgainItIsUncovered() {
        sight.visible(true)
        command(WallpaperSight.COVERED)
        sight.visible(false)
        assertFalse(sight.seen)
        sight.visible(true)
        assertTrue(sight.seen)
    }

    /** Android sends a command to every wallpaper: the lock screen's own, hidden then, doesn't take it. */
    @Test
    fun aHiddenOneAndAPreviewArentCovered() {
        command(WallpaperSight.COVERED)
        sight.visible(true)
        assertTrue(sight.seen)
        command(WallpaperSight.COVERED, preview = true)
        assertTrue(sight.seen)
    }
}
