// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import android.content.Context
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileMemory
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Saving
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.rules.Rule
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore

/** Which lines Next time… is for, and what it takes from one. Pure, so it is tested on the JVM (NextTimeTest). */
object NextTime {
    /** What stands between a notification's title and its text on a line ([com.mtwabpin.kolahal.notifications.NotifFormat.line]). */
    private const val BETWEEN = " — "

    /** Whether [entry] is an app's notification: a rule can wait for the next one like it. */
    fun offered(entry: LogEntry): Boolean =
        entry.id >= 0 && KolahalNotificationListener.CTX_KEY in entry.ctx.values && !entry.ctx.pkg.isNullOrBlank()

    /** The title of [entry]'s notification, or its text when it has no title. A line that was cut short is given without its "…". */
    fun title(entry: LogEntry): String = Later.text(entry).substringBefore(BETWEEN).removeSuffix("…").trim()

    /** The sheet for [entry], from the app that is called [name]: its title is the words to look for, to shorten. */
    fun draft(entry: LogEntry, name: String): RuleDraft {
        val title = title(entry)
        return RuleDraft(
            kind = RuleKind.NOTIFICATION,
            app = RuleApp(entry.ctx.pkg.orEmpty(), name),
            words = title,
            about = title.ifEmpty { null },
            next = true,
        )
    }
}

/**
 * Next time… in a notification line's long-press sheet: it opens the sheet of a new rule for that app, with the title as
 * the words ([LogLineActions.Host.makeRule]). What was added is in the log, and Undo takes both away.
 */
internal class LineNextTime(private val context: Context, private val host: LogLineActions.Host) {
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val apps = AppRepository.get(context)

    /**
     * Next time… for [entry], none when it isn't for it ([NextTime.offered]). A private space's line has none: the rule
     * would show its app and words while the space is locked, and its notifications start no rule.
     */
    fun actions(entry: LogEntry): List<LogAction> {
        if (!NextTime.offered(entry)) return emptyList()
        entry.ctx.userSerial?.let { if (ProfileMemory.privateCheck(context)(it)) return emptyList() }
        return listOf(LogAction("Next time…", icon = ActionIcon.Drawable(R.drawable.ic_repeat), place = LogLineActions.LINE) {
            host.makeRule(NextTime.draft(entry, nameOf(entry)))
        })
    }

    /** The app's name as Kolahal lists it, a renamed one too; for an app that is gone, as its line has it. */
    private fun nameOf(entry: LogEntry): String {
        val pkg = entry.ctx.pkg.orEmpty()
        return apps.find(pkg, null, entry.ctx.userSerial)?.label ?: entry.source?.ifBlank { null } ?: pkg
    }

    /** Adds [rule], as the sheet made it, and says so as `when` does. */
    fun add(rule: Rule) = host.io {
        val store = RuleStore.get(context)
        val clock24 = config[Keys.CLOCK_24H]
        // Null twice over: it couldn't be saved (said already), or there are too many.
        val saved = Saving.orSay(RuleWords.NOT_SAVED, { logs.add(LogKind.ERROR, it) }) { listOf(store.add(rule)) } ?: return@io
        val added = saved.single()
        if (added == null) {
            logs.add(LogKind.ERROR, RuleWords.FULL)
            return@io
        }
        val line = logs.add(LogKind.INFO, "${RuleWords.added(added, clock24)}\n${RuleWords.HINT}", ctx = RuleWords.context(added))
        host.offerUndo("Added rule") {
            store.delete(added.id)
            logs.delete(line)
        }
    }
}
