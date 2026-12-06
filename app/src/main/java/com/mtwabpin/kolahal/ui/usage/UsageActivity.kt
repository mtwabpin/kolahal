// LAST_UPDATED: [2026-12-02 Wed 14:08]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.usage

import android.os.Bundle
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Usage (`gui usage`) in a window of its own, with a card in Recents ([WindowActivity],
 * [com.mtwabpin.kolahal.ui.GuiWindows]). Home leaves it open; opening it again shows it as it was:
 * the interval, the picked bucket and the app page that was open.
 */
class UsageActivity : WindowActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setWindowContent { UsageScreen(onClose = ::close) }
    }
}
