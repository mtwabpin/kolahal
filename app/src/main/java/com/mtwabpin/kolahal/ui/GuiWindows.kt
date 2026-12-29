// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.ui.agenda.AgendaActivity
import com.mtwabpin.kolahal.ui.feeds.FeedReaderActivity
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.ui.reminders.RemindersActivity
import com.mtwabpin.kolahal.ui.rules.RulesActivity
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.ui.totp.TotpActivity
import com.mtwabpin.kolahal.ui.usage.UsageActivity

/**
 * Opens the screens that have a window of their own ([GuiWindow]): Notes, Todo, Reminders, Usage, Feeds, 2FA codes, Agenda and Rules.
 * Home asks for one by [com.mtwabpin.kolahal.terminal.UiEvent.OpenWindow] (`gui notes`, a `note`
 * line's tap, the header's Feeds, the Agenda card, a todo's words on the Todos card); the Feeds tab opens the Feeds window itself.
 *
 * One window for each. In the manifest each activity has a `taskAffinity` of its own and
 * `launchMode="singleTask"`: Android finds the task by its affinity and brings it to the front as it
 * was, and the activity gets the new intent ([android.app.Activity.onNewIntent]), so opening a window
 * again never makes a second one. Its card in Recents takes the activity's label: the window's name.
 */
object GuiWindows {
    /** The note the Notes window opens in its editor, by its id. */
    const val EXTRA_NOTE = "com.mtwabpin.kolahal.extra.NOTE"

    /** The todo the Todo window opens on its page, by its id. */
    const val EXTRA_TODO = "com.mtwabpin.kolahal.extra.TODO"

    /** The reminder the Reminders window opens for editing, by its id. */
    const val EXTRA_REMINDER = "com.mtwabpin.kolahal.extra.REMINDER"

    /** The feed the Feeds window shows alone, by its id: its chip is picked. */
    const val EXTRA_FEED = "com.mtwabpin.kolahal.extra.FEED"

    /** The Notes window opens its editor on a new note, as its New note does: the Notes card's +. */
    const val EXTRA_NEW_NOTE = "com.mtwabpin.kolahal.extra.NEW_NOTE"

    /** The Todo or Reminders window opens with its composer ready to type: an empty card's Add todo or Add reminder. */
    const val EXTRA_COMPOSE = "com.mtwabpin.kolahal.extra.COMPOSE"

    /** The activity that is [window]. */
    fun activity(window: GuiWindow): Class<out WindowActivity> = when (window) {
        GuiWindow.NOTES -> NotesActivity::class.java
        GuiWindow.TODO -> TodoActivity::class.java
        GuiWindow.REMINDERS -> RemindersActivity::class.java
        GuiWindow.USAGE -> UsageActivity::class.java
        GuiWindow.FEEDS -> FeedReaderActivity::class.java
        GuiWindow.TOTP -> TotpActivity::class.java
        GuiWindow.AGENDA -> AgendaActivity::class.java
        GuiWindow.RULES -> RulesActivity::class.java
    }

    /**
     * Opens [window], or brings it to the front as it was left. With [note], the Notes window opens
     * that note in its editor, with [newNote] on a new note; with [todo], the Todo window opens that
     * todo's page; with [reminder], the Reminders window opens that reminder for editing; with [feed], the Feeds window shows that feed's items alone; with [compose], the Todo
     * or Reminders window has its composer ready to type ([EXTRA_COMPOSE]). From any context: it
     * starts a task of its own either way.
     */
    fun open(
        context: Context,
        window: GuiWindow,
        note: Long? = null,
        feed: Long? = null,
        newNote: Boolean = false,
        todo: Long? = null,
        compose: Boolean = false,
        reminder: Long? = null,
    ) {
        val intent = Intent(context, activity(window)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (compose) intent.putExtra(EXTRA_COMPOSE, true)
        if (note != null) intent.putExtra(EXTRA_NOTE, note)
        if (todo != null) intent.putExtra(EXTRA_TODO, todo)
        if (reminder != null) intent.putExtra(EXTRA_REMINDER, reminder)
        if (newNote) intent.putExtra(EXTRA_NEW_NOTE, true)
        if (feed != null) intent.putExtra(EXTRA_FEED, feed)
        context.startActivity(intent)
    }

    /**
     * Opens the pages' window on its Feeds tab, the subscriptions and their settings: the Feeds
     * window's Settings. The Feeds window stays, with its card in Recents.
     */
    fun openFeedSettings(context: Context) = PagesActivity.open(context, Screen.FEEDS)
}
