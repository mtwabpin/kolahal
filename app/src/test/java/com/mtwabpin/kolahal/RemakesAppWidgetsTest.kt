// REVIEWED: no
package com.mtwabpin.kolahal

import android.content.pm.ActivityInfo
import com.mtwabpin.kolahal.ui.CONFIG_ASSETS_PATHS
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which changes of the phone's configuration make other apps' widgets again ([remakesAppWidgets]). */
class RemakesAppWidgetsTest {
    @Test
    fun forNewColorsAndAnotherDisplaySize() {
        assertTrue("dark mode", remakesAppWidgets(ActivityInfo.CONFIG_UI_MODE))
        assertTrue("the wallpaper's colors", remakesAppWidgets(CONFIG_ASSETS_PATHS))
        assertTrue("Display size", remakesAppWidgets(ActivityInfo.CONFIG_DENSITY))
        // Another Display size changes the window's size in dp too.
        assertTrue(remakesAppWidgets(ActivityInfo.CONFIG_DENSITY or ActivityInfo.CONFIG_SCREEN_SIZE or ActivityInfo.CONFIG_SMALLEST_SCREEN_SIZE))
    }

    @Test
    fun notForARotationOrAKeyboard() {
        assertFalse(remakesAppWidgets(0))
        assertFalse(remakesAppWidgets(ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE))
        assertFalse(remakesAppWidgets(ActivityInfo.CONFIG_KEYBOARD_HIDDEN))
    }
}
