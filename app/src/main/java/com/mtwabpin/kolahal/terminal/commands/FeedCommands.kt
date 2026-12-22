// LAST_UPDATED: [2026-12-22 Tue 13:54]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.TerminalUi

/** The `feed` / `feeds`, `rss` and `notifs` commands. Like the other command groups, they live outside [CommandProcessor]. */
class FeedCommands(
    context: Context,
    /** Finds the app that `notifs mute <app>` names. */
    private val appCommands: AppCommands,
    private val ui: TerminalUi,
) : CommandGroup(context) {
    private val apps = AppRepository.get(context)


    fun rss(url: String) {
        if (url.isBlank()) {
            usage("rss")
            return
        }
        val quoted = url.replace("\\", "\\\\").replace("\"", "\\\"")
        ScriptScheduler.eval(
            context, ScriptLang.LUA,
            """
            local feed = rss.fetch("$quoted")
            for i, it in ipairs(feed.items) do
              if i > 15 then break end
              log(it.title, { url = it.link, gap = true })
            end
            return (feed.title or "feed") .. ": " .. #feed.items .. " items"
            """.trimIndent(),
            name = "rss",
        )
    }

    /** Returns whether feed [id] exists. If it doesn't, prints an error. */
    private fun exists(id: Long): Boolean =
        (com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
            .byId(id) != null).also { if (!it) error("No feed #$id\n$FEEDS_LIST", LIST_COPY) }

    /** Built-in RSS/Atom subscriptions. No scripting is needed. */
    fun feeds(args: List<String>) {
        val repo = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val scheduler = com.mtwabpin.kolahal.feeds.FeedScheduler
        // Changes go through FeedSubscriptions, as the Feeds screen's do: the feeds and their schedule together.
        val subscriptions = com.mtwabpin.kolahal.feeds.FeedSubscriptions(context)
        // `#3` too, as `feed` lists them.
        val id = args.getOrNull(1)?.removePrefix("#")?.toLongOrNull()
        // Without an id these act on every feed, so a word that names no feed is never taken as "all".
        if (args.firstOrNull() in TAKE_ALL && args.size > 1) {
            if (id == null) return error("No feed '${args.drop(1).joinToString(" ")}'\n$FEEDS_LIST", LIST_COPY)
            if (!exists(id)) return
        }
        when (args.firstOrNull()) {
            null, "ls", "list" -> {
                // In the order given on the Feeds tab. Each line names its feed by id, as the subcommands take it.
                val all = repo.all()
                if (all.isEmpty()) return info("No feeds yet\n'feed add <url>' adds one\n'feeds' opens the manager and OPML import")
                all.forEach { f ->
                    val flags = listOfNotNull(
                        "${f.unread}/${f.total} unread",
                        "every ${CommandParsing.formatInterval(f.intervalMin)}",
                        if (f.notify) "notify" else null,
                        if (f.history) null else "log only",
                        f.lastStatus,
                    ).joinToString(" · ")
                    // A feed that is switched off says so in a tag after its name.
                    val off = if (f.enabled) "" else " " + com.mtwabpin.kolahal.data.StyledText.tag(
                        com.mtwabpin.kolahal.data.StyledText.ColorRole.MUTED,
                        "off"
                    )
                    out(
                        "#${f.id} ${f.title ?: f.url}$off",
                        LogContext.of(
                            LogContext.COMMAND to "feed read ${f.id}",
                            LogContext.COPY to f.url,
                            LogContext.DESC to flags
                        ) + LogContext.ITEM,
                    )
                }
                info("Tap a feed to read it\n'feed read' shows all unread\n'feed fetch' refreshes now")
            }

            "add" -> {
                val url = args.getOrNull(1) ?: return error("Usage: $ADD_USAGE")
                // How often it refreshes: an hour unless an interval follows the address, as `feed every` takes it.
                val every = args.getOrNull(2)
                val minutes = if (every == null) scheduler.DEFAULT_INTERVAL_MIN
                else CommandParsing.parseInterval(every)?.takeIf { it > 0 }
                    ?: return error("Not an interval: $every\nUsage: $ADD_USAGE")
                val (feed, isNew) = runCatching { subscriptions.subscribe(url, minutes) }.getOrElse {
                    return error(
                        it.message ?: "Invalid URL"
                    )
                }
                if (!isNew) return info(
                    "Already subscribed as feed #${feed.id}\n${feed.url}",
                    LogContext.of(LogContext.URL to feed.url)
                )
                info(
                    "Subscribed to feed #${feed.id}, fetching…\n${feed.url}",
                    LogContext.of(LogContext.URL to feed.url)
                )
            }

            "url" -> {
                val url = args.getOrNull(2)
                if (id == null || url == null) return error("Usage: feed url <id> <address>")
                val feed = runCatching {
                    subscriptions.moveTo(
                        id,
                        url
                    )
                }.getOrElse {
                    val gone = repo.byId(id) == null
                    return error(
                        (it.message ?: "Invalid URL") + if (gone) "\n$FEEDS_LIST" else "",
                        if (gone) LIST_COPY else LogContext.EMPTY
                    )
                }
                info(
                    "Moved feed #${feed.id}, fetching…\n${feed.url}",
                    LogContext.of(LogContext.URL to feed.url)
                )
            }

            "rm", "remove" -> {
                id ?: return error("Usage: feed rm <id>")
                if (!exists(id)) return
                val kept = subscriptions.remove(id)
                // Saved items stay, under Saved in the Feeds window.
                info("Removed feed #$id" + if (kept > 0) "\n" + com.mtwabpin.kolahal.feeds.FeedWords.savedKept(kept) else "")
            }

            "fetch", "refresh" -> {
                scheduler.fetchNow(context, id)
                info("Fetching ${id?.let { "feed #$it" } ?: "all feeds"}…")
            }

            "read", "all" -> {
                val unreadOnly = args[0] == "read"
                val items = repo.items(feedId = id, unreadOnly = unreadOnly, limit = 40)
                if (items.isEmpty()) return info(if (unreadOnly) "Nothing unread" else "No items")
                val names = repo.feeds().associate { it.id to it.shortName }
                items.forEach {
                    logs.add(
                        LogKind.SCRIPT,
                        it.title,
                        names[it.feedId] ?: "feed",
                        LogContext.of(
                            LogContext.URL to it.link,
                            LogContext.COPY to it.title,
                            com.mtwabpin.kolahal.feeds.FeedWorker.CTX_ITEM to it.id.toString()
                        ) + com.mtwabpin.kolahal.feeds.FeedWords.lineContext(it) + LogContext.ITEM
                    )
                }
                // Mark only the shown items as read. Older unread items beyond the limit stay unread.
                // Before a filter (`feed read | head 3`), what it leaves is marked after it ([markRead]).
                val waits = unreadOnly && logs.capturing
                if (unreadOnly && !waits) repo.markRead(items.map { it.id })
                val left = if (unreadOnly) repo.unreadCount(id) - (if (waits) items.size else 0) else 0
                if (left > 0) "feed read${id?.let { " $it" }.orEmpty()}".let { more ->
                    info("$left more unread\n'$more' shows more", LogContext.of(LogContext.COPY to more))
                }
            }

            "open" -> {
                // Open the newest unread items that have links in the browser. Mark only those as read.
                val items = repo.items(feedId = id, unreadOnly = true, limit = 40)
                    .filter { it.link != null }.take(MAX_FEED_OPEN)
                if (items.isEmpty()) return info("Nothing unread")
                val opened = items.filter { item ->
                    runCatching {
                        startActivity(
                            Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse(item.link)
                            )
                        )
                    }.isSuccess
                }
                repo.markRead(opened.map { it.id })
                val left = repo.unreadCount(id)
                val failed = items.size - opened.size
                info(
                    "Opened ${opened.size} item${if (opened.size == 1) "" else "s"}" +
                            (if (failed > 0) "\n$failed couldn't be opened" else "") +
                            (if (left > 0) "\n$left still unread" else ""),
                )
            }

            "notify" -> {
                val word = args.getOrNull(2)
                val on = if (word == null) true else onOff(word)
                if (id == null || on == null) return error("Usage: feed notify <id> on|off")
                if (!exists(id)) return
                repo.setNotify(id, on)
                info("Feed #$id notifications ${if (on) "on" else "off"}")
            }

            "history" -> {
                val on = onOff(args.getOrNull(2))
                if (id == null || on == null) return error("Usage: $HISTORY_USAGE")
                if (!exists(id)) return
                repo.setHistory(id, on)
                info(
                    if (on) "Feed #$id adds new items to Unread"
                    else "Feed #$id logs new items only\nThey aren't added to Unread or counted"
                )
            }

            "every" -> {
                val minutes = CommandParsing.parseInterval(args.getOrNull(2))
                if (id == null || minutes == null || minutes <= 0) return error("Usage: feed every <id> <30m|2h|…>")
                if (!exists(id)) return
                info(
                    "Feed #$id every ${
                        CommandParsing.formatInterval(
                            subscriptions.setInterval(
                                id,
                                minutes
                            )
                        )
                    }"
                )
            }

            "on", "off" -> {
                id ?: return error("Usage: feed ${args[0]} <id>")
                if (!exists(id)) return
                subscriptions.setEnabled(id, args[0] == "on")
                info("Feed #$id ${args[0]}")
            }

            else -> usage("feed")
        }
    }

    /** Marks the feed items that [lines] show as read: those a filter left of a `feed read` ([readsItems]). */
    fun markRead(lines: List<LogRepository.Pending>) =
        com.mtwabpin.kolahal.feeds.FeedRepository.get(context).markRead(
            lines.mapNotNull { it.ctx.values[com.mtwabpin.kolahal.feeds.FeedWorker.CTX_ITEM]?.toLongOrNull() }
        )

    fun notifs(args: List<String>) {
        val actions = com.mtwabpin.kolahal.notifications.NotificationActions
        val store = com.mtwabpin.kolahal.notifications.NotificationStore
        val prefs = com.mtwabpin.kolahal.notifications.NotifPrefs.get(context)
        if (!actions.isEnabled(context)) {
            fix("Notification access is off\nTap to allow it", "allow read-notifications")
            return
        }
        when (args.firstOrNull()) {
            null, "all" -> {
                val list =
                    if (args.firstOrNull() == "all") store.items.value.take(40) else store.active()
                        .take(40)
                if (list.isEmpty()) return info("No notifications")
                list.forEach { n ->
                    logs.add(
                        LogKind.SCRIPT, n.line, n.app,
                        LogContext.of(
                            LogContext.PKG to n.pkg,
                            LogContext.USER to n.userSerial.toString(),
                            LogContext.COPY to n.line,
                            com.mtwabpin.kolahal.notifications.KolahalNotificationListener.CTX_KEY to n.key,
                            LogContext.ICON to n.icon,
                        ) + LogContext.ITEM,
                    )
                }
            }
            "unmute" -> args.drop(1).joinToString(" ").takeIf { it in prefs.muted.value }
                ?.let { pkg ->
                    prefs.unmute(pkg)
                    info("Unmuted ${apps.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg}\n$WILL_APPEAR")
                }
                ?: appCommands.withApp(args.drop(1)) { app -> prefs.unmute(app.pkg); info("Unmuted ${app.label}\n$WILL_APPEAR") }

            "mute" -> appCommands.withApp(args.drop(1)) { app ->
                prefs.mute(app.pkg)
                info("Muted ${app.label}\nIts notifications won't appear in the log")
            }

            "muted" -> {
                val muted = prefs.muted.value
                if (muted.isEmpty()) info("No muted apps")
                muted.forEach { pkg ->
                    out(
                        apps.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg,
                        LogContext.of(LogContext.COMMAND to "notifs unmute $pkg")
                    )
                }
            }

            "log" -> {
                val word = args.getOrNull(1)
                prefs.logToTerminal = if (word == null) true else onOff(word) ?: return error("Usage: notifs log [on|off]")
                info("Notifications ${if (prefs.logToTerminal) "appear" else "no longer appear"} in the log")
            }

            "clear" -> {
                actions.dismissAll()
                store.clear()
                // Also delete the snapshot that scripts read, so cleared notifications don't stay on disk.
                com.mtwabpin.kolahal.notifications.KolahalNotificationListener.clearMirror(context)
                info("Notifications cleared")
            }

            else -> usage("notifs")
        }
    }

    companion object {
        /** The most browser tabs that one `feed open` opens. The other items stay unread. */
        const val MAX_FEED_OPEN = 5

        /** Whether [command] is a `feed read`, which marks the items it shows as read. */
        fun readsItems(command: String): Boolean = CommandParsing.words(command).let { it.name in setOf("feed", "feeds") && it.args.firstOrNull() == "read" }

        /** The subcommands that act on every feed when no id follows. */
        private val TAKE_ALL = setOf("read", "all", "open", "fetch", "refresh")

        /** `on` or `off`, in any case. Null for any other word, and for none. */
        private fun onOff(word: String?): Boolean? = when (word?.lowercase()) {
            "on" -> true
            "off" -> false
            else -> null
        }

        /** How `feed add` is typed: an address, then how often to refresh it (an hour without one). */
        private const val ADD_USAGE = "feed add <url> [30m|2h|…]"

        /** How `feed history` is typed: on keeps a feed's new items in Feeds, off only logs them. */
        private const val HISTORY_USAGE = "feed history <id> on|off"

        /** The hint under "No feed #3": the command that lists the feeds, which Copy gives ([LIST_COPY]). */
        private const val FEEDS_LIST = "'feeds' lists them"
        private val LIST_COPY = LogContext.of(LogContext.COPY to "feeds")

        /** The line under "Unmuted <app>". */
        private const val WILL_APPEAR = "Its notifications will appear in the log"
    }
}
