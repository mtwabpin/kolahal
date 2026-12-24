// LAST_UPDATED: [2026-12-25 Fri 00:21]
// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import android.Manifest
import android.app.Notification
import android.app.NotificationManager
import android.content.pm.PackageManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/** A fetch you ask for, through the worker: what it logs, marks read and posts once new items come. */
@RunWith(AndroidJUnit4::class)
class FeedWorkerTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val repo = FeedRepository.get(context)
    private val logs = LogRepository.get(context)
    private val config = Config.get(context)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val before = logs.maxId()

    /** A feed server on this phone: every request gets [body]. */
    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))

    @Volatile
    private var body = ""

    /** The requests for an address with "stall" in it: they get no answer. */
    private val stalled = java.util.concurrent.CopyOnWriteArrayList<java.net.Socket>()

    init {
        thread(isDaemon = true) {
            while (!socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                val reader = client.getInputStream().bufferedReader()
                if ("stall" in runCatching { reader.readLine() }.getOrNull().orEmpty()) {
                    stalled += client
                    continue
                }
                client.use { c ->
                    while (reader.readLine()?.isNotEmpty() == true) Unit
                    val bytes = body.toByteArray()
                    val head =
                        "HTTP/1.1 200 OK\r\nContent-Type: application/rss+xml\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                    runCatching { c.getOutputStream().write(head.toByteArray() + bytes) }
                }
            }
        }
    }

    // Switched off, so a scheduled fetch leaves it to the test; a fetch of one feed runs all the same.
    private val feed =
        repo.add("http://127.0.0.1:${socket.localPort}/fwtest-${System.nanoTime()}.xml")
            .also { repo.setEnabled(it.id, false) }

    @After
    fun tearDown() {
        listOf(
            Keys.FEEDS_BACKLOG_READ,
            Keys.FEEDS_LOG_LINES,
            Keys.FEEDS_READ_SHOWN
        ).forEach(config::reset)
        notifications.activeNotifications.filter { it.id == FeedWorker.notificationId(feed.id) }
            .forEach { notifications.cancel(it.tag, it.id) }
        androidx.work.WorkManager.getInstance(context)
            .cancelUniqueWork("feeds-now-${feed.id}").result.get()
        repo.remove(feed.id)
        stalled.forEach { it.close() }
        socket.close()
        logs.recent(200).filter { it.id > before }.forEach { logs.delete(it.id) }
    }

    private fun rss(vararg ids: String) =
        "<rss version=\"2.0\"><channel><title>Fwtest</title>" + ids.joinToString("") { "<item><title>Post $it</title><link>https://example.com/$it</link><guid>$it</guid></item>" } + "</channel></rss>"

    private fun mine(): List<LogEntry> = logs.recent(200)
        .filter { it.id > before && it.ctx.values[FeedWorker.CTX_FEED] == feed.id.toString() }

    private fun waitFor(what: String, check: () -> Boolean) {
        val until = System.currentTimeMillis() + 30_000
        while (!check() && System.currentTimeMillis() < until) Thread.sleep(100)
        assertTrue(what, check())
    }

    /**
     * With feeds.backlog-read the first fetch marks what was there read and says so; the next logs
     * up to feeds.log-lines new items and a "+N more" line, counts the shown ones read
     * (feeds.read-shown), and posts one notification for the batch.
     */
    @Test
    fun newItemsAreLoggedUpToTheLimitAndPosted() {
        if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.POST_NOTIFICATIONS
            )
        }
        config.set(Keys.FEEDS_BACKLOG_READ, "on")
        config.set(Keys.FEEDS_LOG_LINES, "2")
        config.set(Keys.FEEDS_READ_SHOWN, "on")
        repo.setNotify(feed.id, true)

        body = rss("a", "b")
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the backlog line") { mine().any { it.text == "Fwtest: subscribed\n2 earlier posts marked read" } }
        assertEquals(0, repo.unreadCount(feed.id))

        body = rss("e", "d", "c", "a", "b")
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the +1 more line") { mine().any { it.text == "+1 more" } }
        assertEquals(
            listOf("Post e", "Post d", "+1 more"),
            mine().filter { it.kind == LogKind.SCRIPT }.map { it.text })
        // The two shown count as read; the one behind "+1 more" doesn't.
        assertEquals(1, repo.unreadCount(feed.id))
        waitFor("the notification") {
            notifications.activeNotifications.any {
                it.id == FeedWorker.notificationId(
                    feed.id
                )
            }
        }
        val posted =
            notifications.activeNotifications.single { it.id == FeedWorker.notificationId(feed.id) }.notification
        assertEquals("Fwtest", posted.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(
            "3 new — Post e",
            posted.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        )
    }

    /** One post in the feed is "1 earlier post". */
    @Test
    fun oneEarlierPostIsSaidAsOne() {
        config.set(Keys.FEEDS_BACKLOG_READ, "on")
        body = rss("a")
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the backlog line") { mine().any { it.text == "Fwtest: subscribed\n1 earlier post marked read" } }
    }

    /** A fetch of a tag fetches the feeds that are on and have it, and no other. */
    @Test
    fun aFetchOfATagFetchesItsFeedsAlone() {
        config.set(Keys.FEEDS_BACKLOG_READ, "on")
        body = rss("a")
        val base = "http://127.0.0.1:${socket.localPort}"
        val other = repo.add("$base/other-${System.nanoTime()}.xml")
        val off = repo.add("$base/off-${System.nanoTime()}.xml")
        val work = androidx.work.WorkManager.getInstance(context)
        try {
            repo.setEnabled(feed.id, true)
            repo.setEnabled(off.id, false)
            repo.changeTags(feed.id, add = listOf("fwtesttag"))
            repo.changeTags(off.id, add = listOf("fwtesttag"))
            val id = FeedScheduler.fetchNow(context, tag = "fwtesttag")
            waitFor("the fetch done") { work.getWorkInfoById(id).get()?.state?.isFinished == true }
            assertEquals("ok · 1 item", repo.all().first { it.id == feed.id }.lastStatus)
            assertEquals(null, repo.byId(other.id)!!.lastFetch)
            assertEquals(null, repo.byId(off.id)!!.lastFetch)
        } finally {
            work.cancelUniqueWork("feeds-now-#fwtesttag").result.get()
            repo.setEnabled(feed.id, false)
            repo.remove(other.id)
            repo.remove(off.id)
        }
    }

    /**
     * Work that Android stops while a feed doesn't answer (the network went) still reports the feeds it
     * had fetched: their items are stored, so no later fetch would call them new.
     */
    @Test
    fun aStoppedFetchReportsWhatItStored() {
        config.set(Keys.FEEDS_BACKLOG_READ, "on")
        body = rss("a", "b")
        val slow = repo.add("http://127.0.0.1:${socket.localPort}/stall-${System.nanoTime()}.xml")
        repo.setEnabled(feed.id, true)
        val work = androidx.work.WorkManager.getInstance(context)
        try {
            val id = FeedScheduler.fetchNow(context)
            waitFor("the first feed is stored") { repo.all().single { it.id == feed.id }.lastStatus == "ok · 2 items" }
            waitFor("the other one waits") { stalled.isNotEmpty() }
            work.cancelWorkById(id).result.get()
            waitFor("the backlog line") { mine().any { it.text == "Fwtest: subscribed\n2 earlier posts marked read" } }
            assertEquals(0, repo.unreadCount(feed.id))
        } finally {
            work.cancelUniqueWork("feeds-now").result.get()
            repo.setEnabled(feed.id, false)
            repo.remove(slow.id)
        }
    }

    /**
     * With history off, new items are logged as ever, once, but kept from the Feeds window and the
     * counts, and "+N more" points at nothing ('feed read' leaves them out). On again, they are kept.
     */
    @Test
    fun withHistoryOffNewItemsAreOnlyLogged() {
        config.set(Keys.FEEDS_BACKLOG_READ, "off")
        config.set(Keys.FEEDS_LOG_LINES, "2")
        repo.setHistory(feed.id, false)

        body = rss("c", "b", "a")
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the +1 more line") { mine().any { it.text == "+1 more" } }
        assertEquals(
            listOf("Post c", "Post b", "+1 more"),
            mine().filter { it.kind == LogKind.SCRIPT }.map { it.text })
        assertEquals(null, mine().single { it.text == "+1 more" }.ctx.command)
        assertEquals(0, repo.unreadCount(feed.id))
        assertEquals(0, repo.all().single { it.id == feed.id }.total)
        assertTrue(repo.items(feed.id).isEmpty())

        // The same list again: nothing new, nothing logged again.
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the second fetch") { repo.all().single { it.id == feed.id }.lastStatus == "ok · 0 new" }
        assertEquals(3, mine().count { it.kind == LogKind.SCRIPT })

        // On again: the next new item is kept, and logged.
        repo.setHistory(feed.id, true)
        body = rss("d", "c", "b", "a")
        FeedScheduler.fetchNow(context, feed.id)
        waitFor("the new line") { mine().any { it.text == "Post d" } }
        assertEquals(listOf("d"), repo.items(feed.id).map { it.guid })
        assertEquals(1, repo.unreadCount(feed.id))
    }
}
