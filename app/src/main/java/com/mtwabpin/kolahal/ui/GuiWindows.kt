// LAST_UPDATED: [2026-12-09 Wed 02:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.ui.feeds.FeedReaderActivity
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.ui.totp.TotpActivity
import com.mtwabpin.kolahal.ui.usage.UsageActivity

/**
 * Opens the screens that have a window of their own ([GuiWindow]): Notes, Todo, Usage, Feeds and 2FA codes.
 * Home asks for one by [com.mtwabpin.kolahal.terminal.UiEvent.OpenWindow] (`gui notes`, a `note`
 * line's tap, the header's Feeds); the Feeds tab opens the Feeds window itself.
 *
 * One window for each. In the manifest each activity has a `taskAffinity` of its own and
 * `launchMode="singleTask"`: Android finds the task by its affinity and brings it to the front as it
 * was, and the activity gets the new intent ([android.app.Activity.onNewIntent]), so opening a window
 * again never makes a second one. Its card in Recents takes the activity's label (Notes, Todo, Usage,
 * Feeds).
 */
object GuiWindows {
    /** The note the Notes window opens in its editor, by its id. */
    const val EXTRA_NOTE = "com.mtwabpin.kolahal.extra.NOTE"

    /** The feed the Feeds window shows alone, by its id: its chip is picked. */
    const val EXTRA_FEED = "com.mtwabpin.kolahal.extra.FEED"

    /** What home is started with to open its Feeds tab ([openFeedSettings]). */
    const val ACTION_FEED_SETTINGS = "com.mtwabpin.kolahal.action.FEED_SETTINGS"

    /** The activity that is [window]. */
    fun activity(window: GuiWindow): Class<out WindowActivity> = when (window) {
        GuiWindow.NOTES -> NotesActivity::class.java
        GuiWindow.TODO -> TodoActivity::class.java
        GuiWindow.USAGE -> UsageActivity::class.java
        GuiWindow.FEEDS -> FeedReaderActivity::class.java
        GuiWindow.TOTP -> TotpActivity::class.java
    }

    /**
     * Opens [window], or brings it to the front as it was left. With [note], the Notes window opens
     * that note in its editor; with [feed], the Feeds window shows that feed's items alone. From any
     * context: it starts a task of its own either way.
     */
    fun open(context: Context, window: GuiWindow, note: Long? = null, feed: Long? = null) {
        val intent = Intent(context, activity(window)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (note != null) intent.putExtra(EXTRA_NOTE, note)
        if (feed != null) intent.putExtra(EXTRA_FEED, feed)
        context.startActivity(intent)
    }

    /**
     * Brings home to the front on its Feeds tab, the subscriptions and their settings: the Feeds
     * window's Settings. The window stays, with its card in Recents.
     */
    fun openFeedSettings(context: Context) {
        val intent = Intent(context, MainActivity::class.java).setAction(ACTION_FEED_SETTINGS)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }
}
