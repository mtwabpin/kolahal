// LAST_UPDATED: [2026-12-04 Fri 01:22]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.feeds

import android.content.Intent
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.WindowActivity

/**
 * Feeds (`gui feeds`) in a window of its own, with a card in Recents ([WindowActivity],
 * [GuiWindows]): every feed's items on one page ([FeedReaderScreen]). Home leaves it open; opening
 * it again shows it as it was, with the feed that was picked.
 * - Opened on one feed ([GuiWindows.EXTRA_FEED], from that feed's row on the Feeds tab), it picks
 *   that feed's chip, the first time or in the window that is open.
 * - Its Settings brings home to the front on the Feeds tab ([GuiWindows.openFeedSettings]).
 */
class FeedReaderActivity : WindowActivity() {
    /** The feed the last intent asked for. */
    private var asked by mutableStateOf<FeedPick?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Opened again from Recents, or built again after Android closed it: the feed asked for when
        // the window first opened may not be the one picked since.
        val fromHistory = (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
        if (savedInstanceState == null && !fromHistory) pick(intent)
        setWindowContent {
            FeedReaderScreen(asked, onClose = ::close, onSettings = { GuiWindows.openFeedSettings(this) })
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        pick(intent)
    }

    private fun pick(intent: Intent) {
        if (intent.hasExtra(GuiWindows.EXTRA_FEED)) asked = FeedPick(intent.getLongExtra(GuiWindows.EXTRA_FEED, 0))
    }
}
