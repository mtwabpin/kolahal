// LAST_UPDATED: [2026-12-25 Fri 03:51]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.notify.Notifier
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Duration.Companion.milliseconds

/**
 * Fetches the feeds that are due, or the requested ones when forced. Runs in the main process.
 * It reports new items to the terminal log. For feeds with notify on, it also posts one
 * notification per feed.
 */
class FeedWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val repo = FeedRepository.get(ctx)
        val force = inputData.getBoolean(KEY_FORCE, false)
        val feedId = inputData.getLong(KEY_FEED_ID, -1L)
        val tag = inputData.getString(KEY_TAG)

        // feeds.wifi: scheduled runs wait for an unmetered network. A fetch the user asked for always runs.
        if (!force && Config.get(ctx)[Keys.FEEDS_WIFI] &&
            ctx.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != false
        ) return Result.success()

        val now = System.currentTimeMillis()
        val targets = when {
            feedId >= 0 -> listOfNotNull(repo.byId(feedId))
            force -> repo.feeds().filter { it.enabled && (tag == null || tag in it.tags) }
            else -> repo.feeds().filter { FeedScheduler.isDue(it, now) }
        }
        if (targets.isEmpty()) return Result.success()

        // Android stops a worker after about ten minutes. Items fetched by then would be stored but
        // never reported. So we stop early and report what is done. The other feeds are due again.
        val fetcher = FeedFetcher(ctx)
        // Fetch a few feeds at a time. Each one mostly waits on the network, and a feed that doesn't
        // answer doesn't block the others. Each result keeps its feed's index, so the report order
        // stays the same.
        val results = arrayOfNulls<FeedFetcher.Result>(targets.size)
        try {
            kotlinx.coroutines.withTimeoutOrNull(FETCH_DEADLINE_MS.milliseconds) {
                val slots = Semaphore(PARALLEL_FETCHES)
                coroutineScope {
                    targets.forEachIndexed { i, feed ->
                        launch {
                            slots.withPermit {
                                results[i] = fetcher.fetchOne(feed)
                            }
                        }
                    }
                }
            }
        } finally {
            // Also when Android stops the work before that, as it does when the network goes: the items fetched
            // by then are stored, so the next run finds none of them new.
            report(
                ctx,
                results.filterNotNull(),
                explicit = force || feedId >= 0,
                from = inputData.getLong(KEY_FROM, -1L).takeIf { it >= 0 })
        }
        return Result.success()
    }

    /** Logs up to `feeds.log-lines` lines per feed. [from] is the `feed fetch` line that these lines answer. */
    private fun report(
        ctx: Context,
        results: List<FeedFetcher.Result>,
        explicit: Boolean,
        from: Long?
    ) {
        val config = Config.get(ctx)
        val repo = FeedRepository.get(ctx)
        val toLog = config[Keys.FEEDS_LOG]
        val maxLines = config[Keys.FEEDS_LOG_LINES]
        val shownRead = config[Keys.FEEDS_READ_SHOWN]
        val lines = ArrayList<LogRepository.Pending>()
        val ts = System.currentTimeMillis()
        for ((fetched, newItems, error, first) in results) {
            // Read the feed again, so we use a title learned during this fetch. One removed meanwhile has nothing to say.
            val feed = repo.byId(fetched.id) ?: continue
            val source = feed.shortName
            val feedCtx =
                mapOf(CTX_FEED to feed.id.toString()) + (from?.let { mapOf(LogContext.FROM to it.toString()) }
                    ?: emptyMap())
            if (error != null) {
                // Scheduled failures are only saved in last_status. Only a fetch the user asked for logs its error.
                if (explicit) {
                    lines += LogRepository.Pending(
                        LogKind.ERROR, "$source: $error", source,
                        LogContext(feedCtx + (LogContext.URL to FeedUrl.shown(feed.url))), ts,
                    )
                }
                continue
            }
            if (newItems.isEmpty()) continue
            // History off ([FeedRepository.setHistory]): the items are only in the log, so no line points
            // at `feed read` or `feed all`, which leave them out.
            val logOnly = newItems.first().logOnly
            // feeds.backlog-read: the posts a feed already had when you subscribed are not "new" to you.
            if (first && config[Keys.FEEDS_BACKLOG_READ]) {
                repo.markRead(newItems.map { it.id })
                if (toLog) lines += LogRepository.Pending(
                    LogKind.INFO,
                    "$source: subscribed\n${newItems.size} earlier ${if (newItems.size == 1) "post" else "posts"} marked read",
                    source,
                    (if (logOnly) LogContext.EMPTY else LogContext.of(LogContext.COMMAND to "feed all ${feed.id}")) + feedCtx,
                    ts,
                )
                continue
            }
            if (toLog) {
                val shown = newItems.take(maxLines)
                for (item in shown) {
                    lines += LogRepository.Pending(
                        LogKind.SCRIPT,
                        item.title,
                        source,
                        // An item each: a long title wraps, and the gap keeps the items apart. Its
                        // site, its age and its comment count show with it.
                        LogContext.of(
                            LogContext.URL to item.link,
                            LogContext.COPY to item.title,
                            CTX_ITEM to item.id.toString()
                        ) + FeedWords.lineContext(item) + feedCtx + LogContext.ITEM,
                        ts,
                    )
                }
                if (shownRead) repo.markRead(shown.map { it.id })
                val more = newItems.size - shown.size
                if (more > 0) {
                    lines += LogRepository.Pending(
                        LogKind.SCRIPT, "+$more more", source,
                        (if (logOnly) LogContext.EMPTY else LogContext.of(LogContext.COMMAND to "feed read ${feed.id}")) + feedCtx, ts,
                    )
                }
            }
            // A notification problem (bad link, system refusal) must not stop the log lines.
            if (feed.notify) runCatching { notify(ctx, feed, newItems) }
        }
        if (lines.isEmpty()) return
        val logs = LogRepository.get(ctx)
        logs.addAll(lines)
        logs.trim()
    }

    private fun notify(ctx: Context, feed: Feed, items: List<FeedItem>) {
        val first = items.first()
        val title = feed.title?.takeIf { it.isNotBlank() } ?: feed.shortName
        val body = if (items.size == 1) first.title else "${items.size} new — ${first.title}"
        // Each feed has a fixed id, so a newer batch replaces the old notification instead of adding one.
        Notifier.post(ctx, "feed-${feed.id}", title, body, first.link, id = notificationId(feed.id))
    }

    companion object {
        const val KEY_FEED_ID = "feed_id"
        const val KEY_FORCE = "force"

        /** Of a forced fetch: only the feeds with this tag ([Feed.tags]). */
        const val KEY_TAG = "tag"

        /** Fetching stops after this time, well before the system stops the worker. */
        private const val FETCH_DEADLINE_MS = 8 * 60_000L

        /** Feeds fetched at the same time. OkHttp allows five per host, and each fetch holds the items it parsed. */
        private const val PARALLEL_FETCHES = 4
        const val KEY_FROM = "from"

        /** Log context key that holds the feed id on feed lines. */
        const val CTX_FEED = "feed"

        /** Log context key that holds the item id. Opening the line marks that item as read. */
        const val CTX_ITEM = "feed_item"

        /** Notification id for [feedId]. It is the same in every run, so each feed has at most one notification. */
        internal fun notificationId(feedId: Long): Int = ("feed:$feedId").hashCode()
    }
}
