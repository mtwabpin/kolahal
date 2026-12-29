// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.PrivateSpace
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.feeds.FeedUrl
import com.mtwabpin.kolahal.notifications.MuteTime
import com.mtwabpin.kolahal.productivity.TodoTags
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.TerminalUi
import java.time.ZoneId

/** The `feed` / `feeds`, `rss` and `notifs` commands. Like the other command groups, they live outside [CommandProcessor]. */
class FeedCommands(
    context: Context,
    private val ui: TerminalUi,
    /** Finds the app that `notifs mute <app>` names. */
    private val appCommands: AppCommands,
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

    /** The feeds that [words] name, `3` or `#3`, each once. All of them or none: null, and it has said so, when one isn't there or there is no word ([usage]). */
    private fun ids(words: List<String>, usage: String): List<Long>? {
        if (words.isEmpty()) {
            error("Usage: $usage")
            return null
        }
        return words.map { word ->
            val id = word.removePrefix("#").toLongOrNull()
            if (id == null) error("No feed '$word'\n$FEEDS_LIST", LIST_COPY)
            if (id == null || !exists(id)) return null
            id
        }.distinct()
    }

    /** Built-in RSS/Atom subscriptions. No scripting is needed. */
    fun feeds(args: List<String>) {
        val repo = com.mtwabpin.kolahal.feeds.FeedRepository.get(context)
        val scheduler = com.mtwabpin.kolahal.feeds.FeedScheduler
        // Changes go through FeedSubscriptions, as the Feeds screen's do: the feeds and their schedule together.
        val subscriptions = com.mtwabpin.kolahal.feeds.FeedSubscriptions(context)
        // `#3` too, as `feed` lists them.
        val id = args.getOrNull(1)?.removePrefix("#")?.toLongOrNull()
        // A tag alone (`feed #tech`) lists the feeds tagged so, as `todo #work` does.
        val sub = args.firstOrNull()?.let { if (args.size == 1 && TodoTags.isTyped(it)) "ls" else it }
        // `feed read #tech`: the feeds with that tag, in place of an id.
        val tag = (if (sub in TAKE_ALL || sub in LISTS) args.last() else null)
            ?.takeIf { args.size <= 2 && TodoTags.isTyped(it) }?.let(TodoTags::of)
        if (sub in LISTS && takesOne("feed ls", args.drop(1), "tag")) return
        if (tag != null && repo.feeds().none { tag in it.tags }) {
            return info("No feeds tagged #$tag\n'feed tag <id> $tag' tags one")
        }
        // Without an id or a tag these act on every feed, so a word that names no feed is never taken as "all".
        if (sub in TAKE_ALL && args.size > 1 && tag == null) {
            if (id == null) return error("No feed '${args.drop(1).joinToString(" ")}'\n$FEEDS_LIST", LIST_COPY)
            if (!exists(id)) return
            if (sub !in TAKE_SEVERAL && takesOne("feed $sub", args.drop(1), "feed or tag")) return
        }
        when (sub) {
            null, in LISTS -> {
                // In the order given on the Feeds tab. Each line names its feed by id, as the subcommands take it.
                val all = com.mtwabpin.kolahal.feeds.FeedTags.filter(repo.all(), tag)
                if (all.isEmpty()) return info("No feeds yet\n'feed add <url>' adds one\n'feeds' opens the manager and OPML import")
                all.forEach { f ->
                    val address = FeedUrl.shown(f.url)
                    val flags = listOfNotNull(
                        "${f.unread}/${f.total} unread",
                        "every ${CommandParsing.formatInterval(f.intervalMin)}",
                        if (f.notify) "notify" else null,
                        if (f.history) null else "log only",
                        TodoTags.words(f.tags).ifEmpty { null },
                        f.lastStatus,
                    ).joinToString(" · ")
                    // A feed that is switched off says so in a tag after its name.
                    val off = if (f.enabled) "" else " " + com.mtwabpin.kolahal.data.StyledText.tag(
                        com.mtwabpin.kolahal.data.StyledText.ColorRole.MUTED,
                        "off"
                    )
                    out(
                        "#${f.id} ${f.title ?: address}$off",
                        LogContext.of(
                            LogContext.COMMAND to "feed read ${f.id}",
                            LogContext.COPY to address,
                            LogContext.DESC to flags
                        ) + LogContext.ITEM,
                    )
                }
                val which = tag?.let { " #$it" }.orEmpty()
                info("Tap a feed to read it\n'feed read$which' shows all unread\n'feed fetch$which' refreshes now")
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
                val address = FeedUrl.shown(feed.url)
                info(
                    if (isNew) "Subscribed to feed #${feed.id}, fetching…\n$address" else "Already subscribed as feed #${feed.id}\n$address",
                    LogContext.of(LogContext.URL to address)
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
                val address = FeedUrl.shown(feed.url)
                info("Moved feed #${feed.id}, fetching…\n$address", LogContext.of(LogContext.URL to address))
            }

            in CommandParsing.REMOVE -> {
                val named = ids(args.drop(1), "feed rm <id> …") ?: return
                val gone = named.mapNotNull { each ->
                    subscriptions.take(each)?.also {
                        // Saved items stay, under Saved in the Feeds window.
                        info("Removed feed #$each" + if (it.kept > 0) "\n" + com.mtwabpin.kolahal.feeds.FeedWords.savedKept(it.kept) else "")
                    }
                }
                if (gone.isNotEmpty()) ui.offerUndo(if (gone.size == 1) "Removed feed" else "Removed ${gone.size} feeds") {
                    gone.forEach(subscriptions::restore)
                }
            }

            "fetch", "refresh" -> {
                if (args.size > 2) {
                    val several = ids(args.drop(1), "feed fetch [<id> …]") ?: return
                    several.forEach { scheduler.fetchNow(context, it) }
                    return info("Fetching feeds ${several.joinToString { "#$it" }}…")
                }
                scheduler.fetchNow(context, id, tag)
                info("Fetching ${id?.let { "feed #$it" } ?: tag?.let { "feeds tagged #$it" } ?: "all feeds"}…")
            }

            "read", "all" -> {
                val unreadOnly = args[0] == "read"
                val items = repo.items(feedId = id, unreadOnly = unreadOnly, limit = 40, tag = tag)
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
                val left = if (unreadOnly) repo.unreadCount(id, tag) - (if (waits) items.size else 0) else 0
                if (left > 0) "feed read${id?.let { " $it" } ?: tag?.let { " #$it" }.orEmpty()}".let { more ->
                    info("$left more unread\n'$more' shows more", LogContext.of(LogContext.COPY to more))
                }
            }

            "open" -> {
                // Open the newest unread items that have links in the browser. Mark only those as read.
                val items = repo.items(feedId = id, unreadOnly = true, limit = 40, tag = tag)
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
                val left = repo.unreadCount(id, tag)
                val failed = items.size - opened.size
                info(
                    "Opened ${opened.size} item${if (opened.size == 1) "" else "s"}" +
                            (if (failed > 0) "\n$failed couldn't be opened" else "") +
                            (if (left > 0) "\n$left still unread" else ""),
                )
            }

            "notify" -> {
                val word = args.getOrNull(2)
                val on = if (word == null) true else CommandParsing.onOff(word)
                if (id == null || on == null) return error("Usage: feed notify <id> on|off")
                if (!exists(id)) return
                repo.setNotify(id, on)
                info("Feed #$id notifications ${if (on) "on" else "off"}")
            }

            "history" -> {
                val on = CommandParsing.onOff(args.getOrNull(2))
                if (id == null || on == null) return error("Usage: $HISTORY_USAGE")
                if (!exists(id)) return
                val left = repo.setHistory(id, on)
                info(
                    (if (on) "Feed #$id adds new items to Unread" else "Feed #$id logs new items only\nThey aren't added to Unread or counted") +
                        (if (left > 0) "\n" + com.mtwabpin.kolahal.feeds.FeedWords.earlierRemoved(left) else "")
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

            "tag", "untag" -> {
                if (id == null || args.size < 3) return error("Usage: feed $sub <id> <tag>")
                val feed = repo.byId(id) ?: return error("No feed #$id\n$FEEDS_LIST", LIST_COPY)
                val named = args.drop(2).map { it to TodoTags.of(it) }
                named.firstOrNull { it.second == null }?.let { (word, _) ->
                    return error("Not a tag: '$word'\n${ProductivityCommands.TAG_RULE}")
                }
                val given = named.mapNotNull { it.second }.distinct()
                if (sub == "tag" && (feed.tags + given).distinct().size > TodoTags.MAX) {
                    return error("A feed has at most ${TodoTags.MAX} tags\n'feed untag $id <tag>' takes one away")
                }
                if (sub == "untag" && given.none(feed.tags::contains)) return error("Feed #$id has no tag ${TodoTags.words(given)}")
                val tags = (if (sub == "tag") repo.changeTags(id, add = given) else repo.changeTags(id, remove = given)).orEmpty()
                info(if (tags.isEmpty()) "Feed #$id has no tags" else "Feed #$id tagged ${TodoTags.words(tags)}")
            }

            "on", "off" -> {
                ids(args.drop(1), "feed $sub <id> …")?.forEach { each ->
                    subscriptions.setEnabled(each, sub == "on")
                    info("Feed #$each $sub")
                }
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
        val sub = args.firstOrNull()
        if ((sub == "mute" || sub == "unmute") && CommandParsing.withoutFlags(args.drop(1)).isBlank()) return error("Usage: notifs $sub <app>")
        when (sub) {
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
            "unmute" -> args.drop(1).joinToString(" ").takeIf { it in prefs.muted.value || it in prefs.mutedUntil() }
                ?.let { pkg ->
                    apps.privateOnly(pkg)?.let { typedFor(it) }
                    prefs.unmute(pkg)
                    info("Unmuted ${apps.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg}\n$WILL_APPEAR")
                }
                ?: appCommands.withApp(args.drop(1)) { app ->
                    if (!prefs.isMuted(app.pkg)) info("${app.label} isn't muted")
                    else {
                        prefs.unmute(app.pkg)
                        info("Unmuted ${app.label}\n$WILL_APPEAR")
                    }
                }

            "mute" -> muteTime(args.drop(1)).let { (named, until) ->
                appCommands.withApp(named) { app ->
                    if (until == null) {
                        // Muted for a while only, it is muted for good now, which is no "already".
                        val already = prefs.isMuted(app.pkg) && app.pkg !in prefs.mutedUntil()
                        prefs.mute(app.pkg)
                        info("${if (already) "Already muted:" else "Muted"} ${app.label}\nIts notifications won't appear in the log")
                    } else {
                        prefs.muteUntil(app.pkg, until)
                        info("Muted ${app.label} until ${shortWhen(until)}\nIts notifications won't appear in the log until then")
                    }
                }
            }

            "muted" -> {
                val until = prefs.mutedUntil()
                // An app that only the private space has isn't named while the space is locked, and its line hides once it is.
                val muted = (prefs.muted.value + until.keys).associateWith { apps.privateOnly(it) }
                    .filterValues { it == null || !PrivateSpace.locked(it) }
                if (muted.isEmpty()) info("No muted apps")
                muted.forEach { (pkg, space) ->
                    out(
                        apps.apps.value.firstOrNull { it.pkg == pkg }?.label ?: pkg,
                        LogContext.of(
                            LogContext.COMMAND to "notifs unmute $pkg",
                            LogContext.DESC to until[pkg]?.let { "until ${shortWhen(it)}" },
                            LogContext.USER to space?.serial?.toString(),
                        )
                    )
                }
            }

            "log" -> {
                val word = args.getOrNull(1)
                prefs.logToTerminal = if (word == null) true else CommandParsing.onOff(word) ?: return error("Usage: notifs log [on|off]")
                info("Notifications ${if (prefs.logToTerminal) "appear" else "no longer appear"} in the log")
            }

            "clear" -> {
                // While Android isn't connected to Kolahal's listener, just after a start, none can be dismissed.
                if (!actions.dismissAll()) return error("Notifications can't be dismissed right now\nTry again in a moment")
                val none = store.items.value.isEmpty()
                store.clear()
                // Also delete the snapshot that scripts read, so cleared notifications don't stay on disk.
                com.mtwabpin.kolahal.notifications.KolahalNotificationListener.clearMirror(context)
                info(if (none) "No notifications to clear" else "Notifications cleared")
            }

            else -> usage("notifs")
        }
    }

    /**
     * The app that `mute` names in [args], and until when ([MuteTime]). With an app whose whole name they are
     * (one called Big Monday), they are its name.
     */
    private fun muteTime(args: List<String>): MuteTime.Read {
        val forGood = MuteTime.Read(args, null)
        val name = CommandParsing.withoutFlags(args)
        if (apps.search(name, ProfileKind.fromFlags(args)).firstOrNull()?.label.equals(name, ignoreCase = true)) return forGood
        return MuteTime.read(args, System.currentTimeMillis(), ZoneId.systemDefault())
    }

    /** [at] as the reminders say a time: `18:30`, `tomorrow 09:00`, `Fri 23 Oct 08:00`. */
    private fun shortWhen(at: Long): String =
        TimeFormats.whenLabel(at, System.currentTimeMillis(), ZoneId.systemDefault(), Config.get(context)[Keys.CLOCK_24H])

    companion object {
        /** The most browser tabs that one `feed open` opens. The other items stay unread. */
        const val MAX_FEED_OPEN = 5

        /** Whether [command] is a `feed read`, which marks the items it shows as read. */
        fun readsItems(command: String): Boolean = CommandParsing.words(command).let { it.name in setOf("feed", "feeds") && it.args.firstOrNull() == "read" }

        /**
         * True for `feed add https://me:secret@example.com/feed`, and for `feed url` and `rss` with such an address: a line
         * with a feed's name and password. It is never logged, as one with a plugin's secret isn't
         * ([ScriptCommands.carriesSecret]): what it prints names the address without them.
         */
        fun carriesLogin(command: String): Boolean {
            val words = CommandParsing.words(command.trim())
            val addresses = when (words.name) {
                "feed", "feeds" -> if (words.args.firstOrNull()?.lowercase() in setOf("add", "url")) words.args.drop(1) else return false
                "rss" -> words.args
                else -> return false
            }
            return addresses.any { FeedUrl.shown(it) != it }
        }

        /** The subcommands that act on every feed when no id or tag follows. */
        internal val TAKE_ALL = setOf("read", "all", "open", "fetch", "refresh")

        /** The subcommands that take several feeds (`feed off 1 2`): completion offers another after each. */
        internal val TAKE_SEVERAL = setOf("on", "off", "fetch", "refresh") + CommandParsing.REMOVE

        /** The subcommands that list the feeds: all of them, or those with the tag that follows. */
        internal val LISTS = CommandParsing.LIST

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
