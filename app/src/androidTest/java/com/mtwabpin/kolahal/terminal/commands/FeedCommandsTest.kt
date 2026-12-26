// LAST_UPDATED: [2026-12-26 Sat 10:53]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.app.Instrumentation
import android.content.Intent
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.feeds.Feed
import com.mtwabpin.kolahal.feeds.FeedRepository
import com.mtwabpin.kolahal.feeds.FeedScheduler
import com.mtwabpin.kolahal.feeds.FeedWorker
import com.mtwabpin.kolahal.notifications.KolahalNotificationListener
import com.mtwabpin.kolahal.notifications.Notif
import com.mtwabpin.kolahal.notifications.NotifPrefs
import com.mtwabpin.kolahal.notifications.NotificationStore
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** What `feed`, `rss` and `notifs` print, and what they change; feeds point at a port nothing answers on. */
@RunWith(AndroidJUnit4::class)
class FeedCommandsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val logs = LogRepository.get(context)
    private val feeds = FeedRepository.get(context)
    private val notifPrefs = NotifPrefs.get(context)

    // Last, once the feeds are gone and nothing more can come from them; whatever went wrong before.
    @get:Rule
    val logLines = LogLinesSince()
    @get:Rule
    val access = NotificationAccess()
    private val mutedBefore = notifPrefs.muted.value
    private val logToTerminalBefore = notifPrefs.logToTerminal
    private val storeBefore = NotificationStore.items.value
    private val intentsBefore = storeBefore.associate { it.key to NotificationStore.intent(it.key) }

    private var asked = 0
    private val screens = mutableListOf<Screen>()

    /** The Undo bars the commands offered: their words and their Undo. */
    private val offered = mutableListOf<Pair<String, () -> Unit>>()
    private val commands = CommandRunner(context, object : TerminalUiStub() {
        override fun openScreen(screen: Screen) {
            screens += screen
        }

        override fun askNotificationAccess() {
            asked++
        }

        override fun offerUndo(text: String, undo: () -> Unit) {
            offered += text to undo
        }
    })

    @After
    fun tearDown() {
        feeds.all(withRemoved = true).filter { it.url.startsWith(BASE) }.forEach { f ->
            // Unsaved first, or removing would keep the saved items.
            feeds.items(f.id, limit = 1000, savedOnly = true).forEach { feeds.setSaved(it.id, false) }
            feeds.remove(f.id)
        }
        FeedScheduler.sync(context)
        (notifPrefs.muted.value - mutedBefore).forEach(notifPrefs::unmute)
        notifPrefs.logToTerminal = logToTerminalBefore
        // Access first: a listener binding as it comes back replaces the list with what is showing.
        access.restore()
        settleListener()
        NotificationStore.clear()
        storeBefore.asReversed().forEach { NotificationStore.put(it, intentsBefore[it.key]) }
    }

    /**
     * Waits a few seconds at most for the listener to be bound as access says. It can stay bound a
     * while after access goes, so a listener still there isn't a failure.
     */
    private fun settleListener(ms: Long = 5_000) {
        eventually(ms) { (KolahalNotificationListener.connected != null) == access.on }
    }

    private fun commandId(line: String) = commands.commandId(line)

    /** Runs [line] and returns the lines it printed: the ones marked as its output. */
    private fun lines(line: String) = commands.ownLines(line)

    private fun run(line: String): List<String> = lines(line).map { it.text }

    /** A feed at [path] on a port nothing listens on: any fetch of it fails at once. */
    private fun feed(path: String, title: String? = null): Feed = feeds.add("$BASE$path", title)

    /** [n] items, newest first: `Llat item 1` is the newest. */
    private fun items(feed: Feed, n: Int, link: (Int) -> String? = { "${BASE}item/$it" }) =
        feeds.insertItems(
            feed.id,
            (1..n).map {
                FeedRepository.NewItem(
                    "llat-$it",
                    "Llat item $it",
                    link(it),
                    null,
                    null
                )
            })

    /** The error line a failed fetch of [name] logs after [after], once it has. */
    private fun failure(name: String, after: Long, ms: Long = 30_000): LogEntry {
        fun find() = logs.recent(200, afterId = after)
            .firstOrNull { it.kind == LogKind.ERROR && it.text.startsWith("$name: ") }
        waitUntil("the fetch of $name fails", ms) { find() != null }
        return find()!!
    }

    /** Catches browser and settings screens the commands open, so none really opens. */
    private fun <T> catching(actions: Set<String>, opened: MutableList<Intent>, block: () -> T): T {
        val monitor = object : Instrumentation.ActivityMonitor() {
            override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
                if (intent.action !in actions || intent.scheme?.startsWith("kolahal-") == true) return null
                opened += intent
                return Instrumentation.ActivityResult(0, null)
            }
        }
        instrumentation.addMonitor(monitor)
        try {
            return block()
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    /** Access on and the listener bound, so its first list, from what is really showing, is in. */
    private fun allowNotifications() {
        access.set(true)
        waitUntil(
            "notification access",
            ms = 15_000
        ) { KolahalNotificationListener.connected != null }
    }

    /** `feed add` subscribes, says it is fetching, and the failed fetch comes as the command's own line; the same address twice is one feed. */
    @Test
    fun feedAddSubscribesAndFetches() {
        val before = logs.maxId()
        val said = lines("feed add ${BASE}feed").filterNot { it.kind == LogKind.ERROR }
        val feed = feeds.byUrl("${BASE}feed")!!
        assertEquals(listOf("Subscribed to feed #${feed.id}, fetching…\n${BASE}feed"), said.map { it.text })
        assertEquals(feed.url, said.single().ctx.url)
        assertEquals(60, feed.intervalMin)
        val failed = failure("127.0.0.1", before)
        assertEquals(commandId("feed add ${BASE}feed"), failed.ctx.values[LogContext.FROM])
        assertEquals(feed.id.toString(), failed.ctx.values[FeedWorker.CTX_FEED])
        assertEquals(feed.url, failed.ctx.url)

        // Another spelling of the same address: the same feed, said so, and not fetched again. The
        // first fetch is done before the test ends.
        assertEquals(
            "Already subscribed as feed #${feed.id}\n${BASE}feed",
            run("feed add HTTP://127.0.0.1:9/feed#top").first()
        )
        assertEquals(1, feeds.feeds().count { it.url.startsWith(BASE) })
        val work = androidx.work.WorkManager.getInstance(context)
        waitUntil(
            "no fetch to come",
            ms = 30_000
        ) {
            work.getWorkInfosForUniqueWork("feeds-now-${feed.id}").get().all { it.state.isFinished }
        }

        assertEquals(listOf("Usage: feed add <url> [30m|2h|…]"), run("feed add"))
        assertEquals(
            listOf("Not an http(s) URL: ftp://127.0.0.1/feed"),
            run("feed add ftp://127.0.0.1/feed")
        )
    }

    /** An interval after the address is how often the feed refreshes; one that isn't an interval subscribes to nothing. */
    @Test
    fun feedAddTakesAnInterval() {
        assertEquals(
            listOf("Not an interval: often\nUsage: feed add <url> [30m|2h|…]"),
            run("feed add ${BASE}every often")
        )
        assertEquals(
            listOf("Not an interval: off\nUsage: feed add <url> [30m|2h|…]"),
            run("feed add ${BASE}every off")
        )
        assertEquals(null, feeds.byUrl("${BASE}every"))

        run("feed add ${BASE}every 30m")
        val feed = feeds.byUrl("${BASE}every")!!
        assertEquals(30, feed.intervalMin)
        // Under the least a feed takes, it is fetched at that least.
        run("feed add ${BASE}often 5m")
        val often = feeds.byUrl("${BASE}often")!!
        assertEquals(FeedScheduler.MIN_INTERVAL_MIN, often.intervalMin)
        val work = androidx.work.WorkManager.getInstance(context)
        waitUntil("no fetch to come", ms = 30_000) {
            listOf(feed, often).all { f ->
                work.getWorkInfosForUniqueWork("feeds-now-${f.id}").get().all { it.state.isFinished }
            }
        }
    }

    /** `feed ls` is a line per feed, tapped to read it, with its counts and settings beside it; `feeds` alone opens the manager. */
    @Test
    fun feedListShowsEachFeedWithItsCounts() {
        if (feeds.all().isEmpty()) assertEquals(
            listOf("No feeds yet\n'feed add <url>' adds one\n'feeds' opens the manager and OPML import"),
            run("feed")
        )
        val news = feed("news", title = "Llat News")
        items(news, 3)
        feeds.markRead(feeds.items(news.id).last().id)
        val quiet = feed("quiet")
        feeds.setNotify(quiet.id, true)
        feeds.setInterval(quiet.id, 120)
        feeds.setEnabled(quiet.id, false)

        val listed = lines("feed ls")
        val first = listed.single { it.text == "#${news.id} Llat News" }
        assertEquals("feed read ${news.id}", first.ctx.command)
        assertEquals(news.url, first.ctx.copy)
        assertTrue(
            first.ctx.values[LogContext.DESC],
            first.ctx.values[LogContext.DESC]!!.startsWith("2/3 unread · every 1h")
        )
        // Switched off: a tag after its name says so.
        val second =
            listed.single { com.mtwabpin.kolahal.data.StyledText.plain(it.text) == "#${quiet.id} ${BASE}quiet off" }
        assertTrue(
            second.ctx.values[LogContext.DESC],
            second.ctx.values[LogContext.DESC]!!.startsWith("0/0 unread · every 2h · notify")
        )
        assertEquals(
            "Tap a feed to read it\n'feed read' shows all unread\n'feed fetch' refreshes now",
            listed.last().text
        )
        assertEquals(listed.map { it.text }, run("feed list"))
        assertEquals(listed.map { it.text }, run("feed"))
        assertEquals(listed.map { it.text }, run("feeds ls"))

        assertEquals(emptyList<String>(), run("feeds"))
        assertEquals(listOf(Screen.FEEDS), screens)
    }

    /**
     * `feed ls` lists the feeds in the order given on the Feeds tab ([FeedRepository.move]), not the
     * order they were added in. Each line names its feed by id, and a subcommand takes that id
     * whatever the order: `feed off` turns off the feed its line names.
     */
    @Test
    fun feedListFollowsTheFeedsOrder() {
        val a = feed("order-a", title = "Llat Alpha")
        val b = feed("order-b", title = "Llat Bravo")
        val c = feed("order-c", title = "Llat Charlie")

        /** The test's lines of `feed ls`, as plain text. */
        fun listed() = run("feed ls").map { com.mtwabpin.kolahal.data.StyledText.plain(it) }
            .filter { it.startsWith("#") && "Llat " in it }
        assertEquals(listOf("#${a.id} Llat Alpha", "#${b.id} Llat Bravo", "#${c.id} Llat Charlie"), listed())

        assertTrue(feeds.move(c.id, feeds.all().indexOfFirst { it.id == a.id }))
        assertEquals(listOf("#${c.id} Llat Charlie", "#${a.id} Llat Alpha", "#${b.id} Llat Bravo"), listed())
        assertEquals(listed(), run("feed").map { com.mtwabpin.kolahal.data.StyledText.plain(it) }
            .filter { it.startsWith("#") && "Llat " in it })

        // The first line's id is Charlie's, wherever Charlie was added.
        assertEquals(listOf("Feed #${c.id} off"), run("feed off ${c.id}"))
        assertFalse(feeds.byId(c.id)!!.enabled)
        assertTrue(feeds.byId(a.id)!!.enabled)
        assertEquals(listOf("#${c.id} Llat Charlie off", "#${a.id} Llat Alpha", "#${b.id} Llat Bravo"), listed())
    }

    /** `feed read` shows the unread items once, each a link, and marks them read; `feed all` shows them again. */
    @Test
    fun feedReadShowsUnreadItemsOnce() {
        val daily = feed("daily", title = "Llat Daily")
        val stored = items(daily, 3)
        val shown = lines("feed read ${daily.id}")
        assertEquals(listOf("Llat item 1", "Llat item 2", "Llat item 3"), shown.map { it.text })
        for ((line, item) in shown.zip(stored)) {
            assertEquals(LogKind.SCRIPT, line.kind)
            assertEquals("Llat Daily", line.source)
            assertEquals(item.link, line.ctx.url)
            assertEquals(item.title, line.ctx.copy)
            assertEquals(item.id.toString(), line.ctx.values[FeedWorker.CTX_ITEM])
            // Its grey line's time: when it was fetched, as the feed gave none.
            assertEquals(item.fetchedAt.toString(), line.ctx.values[LogContext.PUBLISHED])
        }
        assertEquals(0, feeds.unreadCount(daily.id))
        assertEquals(listOf("Nothing unread"), run("feed read #${daily.id}"))
        assertEquals(
            listOf("Llat item 1", "Llat item 2", "Llat item 3"),
            run("feed all ${daily.id}")
        )
        val empty = feed("empty")
        assertEquals(listOf("No items"), run("feed all ${empty.id}"))
    }

    /** After a filter, only the items it left are marked read, and `count` marks none. */
    @Test
    fun feedReadMarksOnlyWhatAFilterLeaves() {
        val f = feed("piped")
        items(f, 5)
        assertEquals(listOf("5"), run("feed read ${f.id} | count"))
        assertEquals(5, feeds.unreadCount(f.id))
        assertEquals(listOf("Llat item 1", "Llat item 3"), run("feed read ${f.id} | grep -v 2 | head 2"))
        assertEquals(3, feeds.unreadCount(f.id))
        assertEquals(listOf("Llat item 2", "Llat item 4", "Llat item 5"), run("feed all ${f.id} | grep [245]"))
        assertEquals(3, feeds.unreadCount(f.id))
        // A filter that fails shows every line.
        assertEquals("Usage: … | grep [-v] <pattern>", run("feed read ${f.id} | grep").last())
        assertEquals(0, feeds.unreadCount(f.id))
        items(feed("long"), 45)
        val long = feeds.all().single { it.url == "${BASE}long" }.id
        assertEquals("5 more unread\n'feed read $long' shows more", run("feed read $long | tail 1").single())
    }

    /** `feed tag` and `feed untag` change a feed's tags and say what it has then; what is no tag is refused. */
    @Test
    fun feedTagAndUntag() {
        val f = feed("tagged", title = "Llat Tagged")
        assertEquals(listOf("Feed #${f.id} tagged #llattech"), run("feed tag ${f.id} llattech"))
        assertEquals(listOf("Feed #${f.id} tagged #llattech #llatnews"), run("feed tag #${f.id} #LlatNews llattech"))
        assertEquals(listOf("llattech", "llatnews"), feeds.byId(f.id)!!.tags)
        val line = lines("feed ls").single { it.text == "#${f.id} Llat Tagged" }
        assertTrue(line.ctx.values[LogContext.DESC], "#llattech #llatnews" in line.ctx.values[LogContext.DESC]!!)

        assertEquals(
            listOf("Not a tag: '9lives'\nA tag starts with a letter: letters, digits, - and _, up to 24"),
            run("feed tag ${f.id} fine 9lives")
        )
        assertEquals(listOf("llattech", "llatnews"), feeds.byId(f.id)!!.tags)
        assertEquals(
            listOf("A feed has at most 8 tags\n'feed untag ${f.id} <tag>' takes one away"),
            run("feed tag ${f.id} a b c d e f g")
        )
        assertEquals(listOf("Usage: feed tag <id> <tag>"), run("feed tag ${f.id}"))
        assertEquals(listOf("Usage: feed untag <id> <tag>"), run("feed untag llattech"))
        assertEquals(listOf("No feed #999999\n'feeds' lists them"), run("feed tag 999999 llattech"))

        assertEquals(listOf("Feed #${f.id} tagged #llatnews"), run("feed untag ${f.id} llattech"))
        // One it hasn't is said, and nothing changes.
        assertEquals(listOf("Feed #${f.id} has no tag #llatnone"), run("feed untag ${f.id} llatnone"))
        assertEquals(listOf("llatnews"), feeds.byId(f.id)!!.tags)
        assertEquals(listOf("Feed #${f.id} has no tags"), run("feed untag ${f.id} llatnews llatnone"))
        assertEquals(emptyList<String>(), feeds.byId(f.id)!!.tags)
    }

    /** A tag in place of an id: `feed ls`, `feed read`, `feed all` take the feeds that have it, and those alone. */
    @Test
    fun aTagStandsForItsFeeds() {
        val a = feed("tag-a", title = "Llat Alpha")
        val b = feed("tag-b", title = "Llat Bravo")
        val c = feed("tag-c", title = "Llat Charlie")
        feeds.changeTags(a.id, add = listOf("llattech"))
        feeds.changeTags(c.id, add = listOf("llattech", "llatnews"))
        items(a, 1)
        items(b, 1)
        items(c, 45)
        val listed = listOf(
            "#${a.id} Llat Alpha", "#${c.id} Llat Charlie",
            "Tap a feed to read it\n'feed read #llattech' shows all unread\n'feed fetch #llattech' refreshes now",
        )
        assertEquals(listed, run("feed ls #llattech"))
        assertEquals(listed, run("feed #LlatTech"))

        assertEquals(40, lines("feed all #llattech").size)
        val shown = lines("feed read #llattech")
        assertTrue(shown.none { it.source == "Llat Bravo" })
        assertEquals("6 more unread\n'feed read #llattech' shows more", shown.last().text)
        assertEquals("feed read #llattech", shown.last().ctx.copy)
        assertEquals(6, feeds.unreadCount(null, "llattech"))
        assertEquals("another feed's are left", 1, feeds.unreadCount(b.id))

        for (line in listOf("feed ls #llatgone", "feed #llatgone", "feed read #llatgone", "feed open #llatgone", "feed fetch #llatgone")) {
            assertEquals(line, listOf("No feeds tagged #llatgone\n'feed tag <id> llatgone' tags one"), run(line))
        }
    }

    /** Over forty unread, `feed read` shows forty and says how many are left; the rest stay unread for next time. */
    @Test
    fun feedReadStopsAtFortyAndSaysHowManyAreLeft() {
        val many = feed("many")
        items(many, 45)
        val shown = lines("feed read ${many.id}")
        val first = shown.map { it.text }
        assertEquals(41, first.size)
        assertEquals("Llat item 1", first.first())
        assertEquals("5 more unread\n'feed read ${many.id}' shows more", first.last())
        assertEquals("feed read ${many.id}", shown.last().ctx.copy)
        assertEquals(5, feeds.unreadCount(many.id))
        assertEquals((41..45).map { "Llat item $it" }, run("feed read ${many.id}"))
        assertEquals(0, feeds.unreadCount(many.id))
    }

    /** Exactly forty unread: `feed read` shows all forty and no line about more. */
    @Test
    fun feedReadOfExactlyFortySaysNoMore() {
        val forty = feed("forty")
        items(forty, 40)
        assertEquals((1..40).map { "Llat item $it" }, run("feed read ${forty.id}"))
        assertEquals(0, feeds.unreadCount(forty.id))
    }

    /** `feed read` with no id shows every feed's unread items, each under its own feed, and marks them all read. */
    @Test
    fun feedReadWithNoIdReadsEveryFeed() {
        assumeTrue("other feeds on the emulator have unread items", feeds.unreadCount(null) == 0)
        val one = feed("one", title = "Llat One")
        items(one, 2)
        val two = feed("two", title = "Llat Two")
        feeds.insertItems(
            two.id,
            listOf(
                FeedRepository.NewItem(
                    "llat-two",
                    "Llat two's item",
                    "${BASE}two/1",
                    null,
                    null
                )
            )
        )
        val shown = lines("feed read")
        assertEquals(
            setOf(
                "Llat item 1" to "Llat One",
                "Llat item 2" to "Llat One",
                "Llat two's item" to "Llat Two"
            ),
            shown.map { it.text to it.source }.toSet(),
        )
        assertEquals(3, shown.size)
        assertEquals(0, feeds.unreadCount(null))
    }

    /** `feed open` opens the five newest unread links in the browser and marks only those read; a link nothing opens stays unread. */
    @Test
    fun feedOpenOpensTheNewestUnreadLinks() {
        val f = feed("open")
        items(f, 7) { if (it == 7) null else "${BASE}item/$it" }
        val opened = mutableListOf<Intent>()
        catching(setOf(Intent.ACTION_VIEW), opened) {
            assertEquals(listOf("Opened 5 items\n2 still unread"), run("feed open ${f.id}"))
            assertEquals((1..5).map { "${BASE}item/$it" }, opened.map { it.dataString })
            assertEquals(2, feeds.unreadCount(f.id))
            assertEquals(listOf("Opened 1 item\n1 still unread"), run("feed open ${f.id}"))
            assertEquals("${BASE}item/6", opened.last().dataString)
            // The one left has no link.
            assertEquals(listOf("Nothing unread"), run("feed open ${f.id}"))
            assertEquals(1, feeds.unreadCount(f.id))

            val bad = feed("bad")
            items(bad, 1) { "kolahal-none:nowhere" }
            assertEquals(
                listOf("Opened 0 items\n1 couldn't be opened\n1 still unread"),
                run("feed open ${bad.id}")
            )
            assertEquals(1, feeds.unreadCount(bad.id))
        }
        assertEquals(6, opened.size)
    }

    /** `feed notify`, `history`, `every`, `off` and `on` change one feed and say so; a wrong id or a missing one says how. */
    @Test
    fun feedSettingsChangeOneFeed() {
        val f = feed("set")
        // On, then off: whichever a new feed starts with, each one is a change.
        assertEquals(listOf("Feed #${f.id} notifications on"), run("feed notify ${f.id}"))
        assertTrue(feeds.byId(f.id)!!.notify)
        assertEquals(listOf("Feed #${f.id} notifications off"), run("feed notify ${f.id} off"))
        assertFalse(feeds.byId(f.id)!!.notify)
        assertEquals(listOf("Feed #${f.id} notifications on"), run("feed notify ${f.id} on"))
        assertTrue(feeds.byId(f.id)!!.notify)
        // In any case, and the id as `feed` lists it. Another word changes nothing.
        assertEquals(listOf("Feed #${f.id} notifications off"), run("feed notify #${f.id} OFF"))
        assertFalse(feeds.byId(f.id)!!.notify)
        assertEquals(listOf("Usage: feed notify <id> on|off"), run("feed notify ${f.id} no"))
        assertFalse(feeds.byId(f.id)!!.notify)

        assertEquals(listOf("Feed #${f.id} every 2h"), run("feed every ${f.id} 2h"))
        assertEquals(120, feeds.byId(f.id)!!.intervalMin)
        assertEquals(listOf("Feed #${f.id} every 15m"), run("feed every ${f.id} 5m"))
        assertEquals(15, feeds.byId(f.id)!!.intervalMin)
        val every = listOf("Usage: feed every <id> <30m|2h|…>")
        assertEquals(every, run("feed every ${f.id} soon"))
        assertEquals(every, run("feed every ${f.id} off"))
        assertEquals(15, feeds.byId(f.id)!!.intervalMin)

        assertEquals(listOf("Feed #${f.id} off"), run("feed off ${f.id}"))
        assertFalse(feeds.byId(f.id)!!.enabled)
        assertEquals(listOf("Feed #${f.id} on"), run("feed on ${f.id}"))
        assertTrue(feeds.byId(f.id)!!.enabled)

        // History: on by default; off only logs new items, and `feed ls` says so.
        assertTrue(feeds.byId(f.id)!!.history)
        assertEquals(
            listOf("Feed #${f.id} logs new items only\nThey aren't added to Unread or counted"),
            run("feed history ${f.id} off")
        )
        assertFalse(feeds.byId(f.id)!!.history)
        assertTrue(
            lines("feed ls").single { it.text.startsWith("#${f.id} ") }.ctx.values[LogContext.DESC]!!.contains("log only")
        )
        assertEquals(listOf("Feed #${f.id} adds new items to Unread"), run("feed history ${f.id} on"))
        assertTrue(feeds.byId(f.id)!!.history)
        // Turned off, the items it has are removed, and the line says so. Set to what it is already, nothing is.
        items(f, 2)
        assertEquals(listOf("Feed #${f.id} adds new items to Unread"), run("feed history ${f.id} on"))
        assertEquals(2, feeds.unreadCount(f.id))
        assertEquals(
            listOf("Feed #${f.id} logs new items only\nThey aren't added to Unread or counted\nIts 2 earlier items are removed from Feeds"),
            run("feed history ${f.id} off")
        )
        assertEquals(0, feeds.unreadCount(f.id))
        assertEquals(listOf("Feed #${f.id} adds new items to Unread"), run("feed history ${f.id} on"))
        val history = listOf("Usage: feed history <id> on|off")
        assertEquals(history, run("feed history ${f.id}"))
        assertEquals(history, run("feed history ${f.id} maybe"))
        assertEquals(history, run("feed history"))
        assertTrue(feeds.byId(f.id)!!.history)

        assertEquals(listOf("Usage: feed off <id> …"), run("feed off"))
        assertEquals(listOf("Usage: feed notify <id> on|off"), run("feed notify"))
        val none = lines("feed on 999999").single()
        assertEquals("No feed #999999\n'feeds' lists them", none.text)
        assertEquals("feeds", none.ctx.copy)
    }

    /** `feed rm` removes the feed and its items; then the id is unknown, and an unknown subcommand shows every one. */
    @Test
    fun feedRmRemovesAFeedAndItsItems() {
        val f = feed("rm")
        items(f, 2)
        assertEquals(listOf("Removed feed #${f.id}"), run("feed rm ${f.id}"))
        assertNull(feeds.byId(f.id))
        assertEquals(0, feeds.itemCount(f.id))
        assertEquals(listOf("No feed #${f.id}\n'feeds' lists them"), run("feed remove ${f.id}"))
        assertEquals(listOf("Usage: feed rm <id> …"), run("feed rm"))
        assertEquals(listOf("No feed 'first'\n'feeds' lists them"), run("feed rm first"))
        assertEquals(
            listOf("Usage: feed [add <url> [<interval>]|url <id> <url>|ls|rm|fetch|read|all|open|notify|history|every|tag|untag|on|off] [<id>|#tag]"),
            run("feed bogus")
        )
    }

    /** Several feeds at once, or none when one isn't there. `feed read` takes one, and marks nothing read when given more. */
    @Test
    fun severalFeedsAtOnce() {
        val a = feed("several-a")
        val b = feed("several-b")
        items(a, 1)
        assertEquals(listOf("Feed #${a.id} off", "Feed #${b.id} off"), run("feed off ${a.id} #${b.id}"))
        assertFalse(feeds.byId(a.id)!!.enabled || feeds.byId(b.id)!!.enabled)
        assertEquals(listOf("'feed read' takes one feed or tag"), run("feed read ${a.id} ${b.id}"))
        assertEquals(1, feeds.unreadCount(a.id))
        assertEquals(listOf("No feed #999999\n'feeds' lists them"), run("feed rm ${a.id} 999999"))
        assertNotNull(feeds.byId(a.id))
        assertEquals(listOf("Removed feed #${a.id}", "Removed feed #${b.id}"), run("feed rm ${a.id} ${b.id}"))
        assertNull(feeds.byId(b.id))
    }

    /** `feed rm` offers Undo, one for all it removed, which brings them back with their items. */
    @Test
    fun feedRmHasUndo() {
        val a = feed("undo-a")
        val b = feed("undo-b")
        items(a, 2)
        run("feed rm ${a.id} ${b.id}")
        assertEquals("Removed 2 feeds", offered.single().first)
        offered.removeAt(0).second()
        assertEquals(listOf(a.url, b.url), listOf(a, b).map { feeds.byId(it.id)?.url })
        assertEquals(2, feeds.unreadCount(a.id))
        run("feed rm ${b.id}")
        assertEquals("Removed feed", offered.removeAt(0).first)
        run("feed rm ${b.id}")
        assertTrue(offered.isEmpty())
    }

    /**
     * `feed rm` keeps a feed's saved items and says so. The feed is gone from `feed`, and its
     * items, unread as they are, from `feed read`.
     */
    @Test
    fun feedRmKeepsSavedItems() {
        val f = feed("rm-saved")
        items(f, 3)
        feeds.items(feedId = f.id).filter { it.title != "Llat item 3" }.forEach { feeds.setSaved(it.id, true) }
        assertEquals(listOf("Removed feed #${f.id}\nIts 2 saved items are kept"), run("feed rm ${f.id}"))
        assertNull(feeds.byId(f.id))
        assertEquals(2, feeds.itemCount(f.id))
        assertTrue(run("feed").none { "rm-saved" in it })
        assertEquals(listOf("No feed #${f.id}\n'feeds' lists them"), run("feed read ${f.id}"))
        assertTrue(run("feed read all").none { "rm-saved" in it })
        assertEquals(listOf("No feed #${f.id}\n'feeds' lists them"), run("feed rm ${f.id}"))
    }

    /** A feed behind a login keeps its name and password, and no line shows them: not `feed add`, the list, or an error. */
    @Test
    fun aFeedsLoginIsNotShown() {
        val before = logs.maxId()
        val address = "http://me:secret@127.0.0.1:9/feed"
        val said = commands.lines("feed add $address").first { it.kind == LogKind.INFO }
        val feed = feeds.byUrl(address)!!
        try {
            assertEquals("Subscribed to feed #${feed.id}, fetching…\n${BASE}feed", said.text)
            assertEquals("${BASE}feed", said.ctx.url)
            assertEquals("${BASE}feed", failure("127.0.0.1", before).ctx.url)
            val listed = lines("feed").single { it.ctx.command == "feed read ${feed.id}" }
            assertEquals("#${feed.id} ${BASE}feed", listed.text)
            assertEquals("${BASE}feed", listed.ctx.copy)
            assertEquals("Already subscribed as feed #${feed.id}\n${BASE}feed", commands.run("feed add $address").first())
            assertEquals("Not an http(s) URL: ftp://x", commands.run("feed url ${feed.id} ftp://me:secret@x").single())
            assertEquals(address, feeds.byId(feed.id)!!.url)
            // Nor does the line as typed, or ↑, which gives it again: it isn't logged.
            assertTrue(logs.recent(200, afterId = before).none { "secret" in it.text })
        } finally {
            feeds.remove(feed.id)
        }
    }

    /**
     * `feed url` moves a feed to another address, as for a typo: its items stay, what fetching the
     * old one learnt goes. One another feed has, one that isn't an address, or no feed, is said.
     */
    @Test
    fun feedUrlChangesAFeedsAddress() {
        val f = feed("typo")
        items(f, 2)
        feeds.recordFetch(f.id, "error: 404", etag = "\"old\"")
        val other = feed("other")
        val fixed = "${BASE}fixed"
        assertEquals(
            listOf("Moved feed #${f.id}, fetching…\n$fixed"),
            run("feed url ${f.id} $fixed").take(1)
        )
        val moved = feeds.byId(f.id)!!
        assertEquals(fixed, moved.url)
        assertNull(moved.etag)
        assertEquals(2, feeds.itemCount(f.id))
        assertTrue(feeds.all().first { it.id == f.id }.lastStatus != "error: 404")
        assertEquals(
            listOf("Already subscribed to ${other.url}"),
            run("feed url ${f.id} ${other.url}")
        )
        assertEquals(listOf("Not an http(s) URL: ftp://x"), run("feed url ${f.id} ftp://x"))
        val gone = lines("feed url 999999 $fixed").single()
        assertEquals("No feed #999999\n'feeds' lists them", gone.text)
        assertEquals("feeds", gone.ctx.copy)
        assertEquals(listOf("Usage: feed url <id> <address>"), run("feed url ${f.id}"))
    }

    /** `feed fetch` says which feed it fetches, or all; a feed that can't be reached says so under that command. */
    @Test
    fun feedFetchFetchesOneOrAll() {
        val f = feed("fetch", title = "Llat Fetch")
        val before = logs.maxId()
        assertEquals("Fetching feed #${f.id}…", run("feed fetch ${f.id}").first())
        assertEquals(
            commandId("feed fetch ${f.id}"),
            failure("Llat Fetch", before).ctx.values[LogContext.FROM]
        )
        val again = logs.maxId()
        assertEquals("Fetching all feeds…", run("feed refresh").first())
        assertEquals(
            commandId("feed refresh"),
            failure("Llat Fetch", again).ctx.values[LogContext.FROM]
        )
    }

    /**
     * `rss` with no address says how; an address it can't read ends in an error line from `rss`, and
     * subscribes to nothing. (A feed it can read isn't tried: the tests reach no server.)
     */
    @Test
    fun rssWithNoAddressOrOneItCantRead() {
        assertEquals(listOf("Usage: rss <url>"), run("rss"))
        val before = logs.maxId()
        commands.processor.run("rss ${BASE}feed")
        val command = commandId("rss ${BASE}feed")
        fun failed() = logs.recent(200, afterId = before)
            .firstOrNull { it.kind == LogKind.ERROR && it.source == "rss" }
        waitUntil("the script's error", ms = 30_000) { failed() != null }
        assertTrue(failed()!!.text, failed()!!.text.startsWith("rss: "))
        assertEquals(command, failed()!!.ctx.values[LogContext.FROM])
        assertEquals(0, feeds.feeds().count { it.url.startsWith(BASE) })
    }

    /** With notification access off, `notifs` says to tap to allow it, and `allow read-notifications` asks first. */
    @Test
    fun notifsNeedNotificationAccess() {
        access.set(false)
        for (typed in listOf("notifs", "notifs muted", "notifications all")) {
            val off = lines(typed).single()
            assertEquals("Notification access is off\nTap to allow it", off.text)
            assertEquals(LogKind.ERROR, off.kind)
            assertEquals("allow read-notifications", off.ctx.values[LogContext.RUN])
        }
        assertEquals(emptyList<String>(), run("allow read-notifications"))
        assertEquals(1, asked)
    }

    /** `notifs` lists the notifications showing, `notifs all` the dismissed ones too, and `notifs clear` empties the list. */
    @Test
    fun notifsListsAndClears() {
        allowNotifications()
        val serial = context.getSystemService(UserManager::class.java)
            .getSerialNumberForUser(Process.myUserHandle())
        val now = System.currentTimeMillis()
        val live = Notif("0|llat|1", SETTINGS, serial, "Settings", "Llat title", "Llat body", now)
        val gone = Notif(
            "0|llat|2",
            SETTINGS,
            serial,
            "Settings",
            "Llat gone",
            null,
            now - 1_000,
            removed = true
        )
        // The listener replaces the list with what is really showing as it connects, at any moment
        // after access is on: the two are added again until both lists keep them.
        var shown: List<LogEntry>
        var all: List<String>
        val until = System.currentTimeMillis() + 10_000
        do {
            NotificationStore.put(gone, null)
            NotificationStore.put(live, null)
            shown = lines("notifs")
            all = run("notifs all")
            if (shown.any { it.text == "Llat title — Llat body" } && "Llat gone" in all) break
            Thread.sleep(200)
        } while (System.currentTimeMillis() < until)
        val line = shown.single { it.text == "Llat title — Llat body" }
        assertEquals(LogKind.SCRIPT, line.kind)
        assertEquals("Settings", line.source)
        assertEquals(SETTINGS, line.ctx.pkg)
        assertEquals(serial, line.ctx.userSerial)
        assertEquals("Llat title — Llat body", line.ctx.copy)
        assertEquals(live.key, line.ctx.values[KolahalNotificationListener.CTX_KEY])
        assertTrue(shown.none { it.text == "Llat gone" })
        assertTrue(all.toString(), all.containsAll(listOf("Llat title — Llat body", "Llat gone")))

        // This dismisses every clearable notification on the device and deletes the copy kept for
        // scripts, not only the test's two: fine on the emulator, which the tests run on.
        assertEquals(listOf("Notifications cleared"), run("notifs clear"))
        assertNull(NotificationStore.find(live.key))
        assertNull(NotificationStore.find(gone.key))
    }

    /** A hidden app still notifies: its name mutes it, not the next app that matches. */
    @Test
    fun notifsMuteFindsAHiddenApp() {
        allowNotifications()
        val apps = AppRepository.get(context)
        val prefs = AppPrefs.get(context)
        val settings = apps.apps.value.first { it.pkg == SETTINGS && it.profile.kind == ProfileKind.PERSONAL }
        fun hidden() = apps.apps.value.single { it.key == settings.key }.hidden
        try {
            prefs.setHidden(settings.key, true)
            apps.refresh()
            waitUntil("Settings hidden") { hidden() }
            assertEquals("Muted Settings\nIts notifications won't appear in the log", run("notifs mute settings").single())
            assertTrue(SETTINGS in notifPrefs.muted.value)
        } finally {
            prefs.setHidden(settings.key, false)
            apps.refresh()
            waitUntil("Settings shown") { !hidden() }
        }
    }

    /** `notifs mute` keeps an app's notifications out of the log until `unmute`; `notifs log off` keeps them all out. */
    @Test
    fun notifsMuteAndLog() {
        allowNotifications()
        assertEquals(
            listOf("Muted Settings\nIts notifications won't appear in the log"),
            run("notifs mute Settings")
        )
        assertTrue(SETTINGS in notifPrefs.muted.value)
        val muted = lines("notifs muted").single { it.text == "Settings" }
        assertEquals("notifs unmute $SETTINGS", muted.ctx.command)
        assertEquals(
            listOf("Unmuted Settings\nIts notifications will appear in the log"),
            run("notifs unmute Settings")
        )
        assertEquals(listOf("Settings isn't muted"), run("notifs unmute Settings"))
        assertFalse(SETTINGS in notifPrefs.muted.value)
        if (mutedBefore.isEmpty()) assertEquals(listOf("No muted apps"), run("notifs muted"))
        assertEquals(listOf("No app matches 'zzqqxx'"), run("notifs mute zzqqxx"))
        assertEquals(listOf("Usage: notifs mute <app>"), run("notifs mute"))
        assertEquals(listOf("Usage: notifs unmute <app>"), run("notifs unmute"))

        assertEquals(listOf("Notifications no longer appear in the log"), run("notifs log off"))
        assertFalse(notifPrefs.logToTerminal)
        assertEquals(listOf("Usage: notifs log [on|off]"), run("notifs log never"))
        assertFalse(notifPrefs.logToTerminal)
        assertEquals(listOf("Notifications appear in the log"), run("notifs log ON"))
        assertTrue(notifPrefs.logToTerminal)
        assertEquals(
            listOf("Usage: notifs [all|mute <app>|unmute <app>|muted|log [on|off]|clear]"),
            run("notifs bogus")
        )

        // On already, `allow read-notifications` opens Android's screen, to turn it off there.
        val opened = mutableListOf<Intent>()
        catching(
            setOf(
                Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS,
                Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS
            ), opened
        ) {
            assertEquals(emptyList<String>(), run("allow read-notifications"))
        }
        assertEquals(1, opened.size)
        assertEquals(0, asked)
    }

    private companion object {
        const val BASE = "http://127.0.0.1:9/"
        const val SETTINGS = "com.android.settings"
    }
}
