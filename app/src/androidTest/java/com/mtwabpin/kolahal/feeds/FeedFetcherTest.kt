// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.FullBackup
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.holdsFor
import com.mtwabpin.kolahal.script.Net
import com.mtwabpin.kolahal.script.RssParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** A feed fetched from a web server on this phone: what is stored, what a refetch asks, and what a failure records. */
@RunWith(AndroidJUnit4::class)
class FeedFetcherTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val repo = FeedRepository.get(context)
    private val fetcher = FeedFetcher(context)
    private val server = FeedServer()

    // Switched off, so a scheduled fetch of the feeds due leaves it to the test.
    private val feed = repo.add("${server.url}fetchtest-${System.nanoTime()}.xml")
        .also { repo.setEnabled(it.id, false) }

    @After
    fun tearDown() {
        repo.remove(feed.id)
        server.close()
    }

    /**
     * A web server on 127.0.0.1: answers each connection with [answer], on a thread of its own, and
     * keeps each request's header lines (names lowercased).
     */
    private class FeedServer : AutoCloseable {
        private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val url = "http://127.0.0.1:${socket.localPort}/"
        val requests = CopyOnWriteArrayList<Map<String, String>>()

        @Volatile
        var answer: (Socket) -> Unit = { it.getOutputStream().write(response("404 Not Found", "")) }

        init {
            thread(isDaemon = true) {
                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        client.use { c ->
                            val reader = c.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                            val head = generateSequence {
                                reader.readLine()?.takeIf { it.isNotEmpty() }
                            }.toList()
                            requests += head.drop(1).associate {
                                it.substringBefore(':').trim().lowercase() to it.substringAfter(':')
                                    .trim()
                            }
                            // The client may hang up mid-answer (a body too large, a cancel).
                            runCatching { answer(c) }
                        }
                    }
                }
            }
        }

        override fun close() = socket.close()
    }

    /** Every request gets [status], [headers] and [body]. */
    private fun serve(status: String, body: String, vararg headers: String) {
        server.answer = { it.getOutputStream().write(response(status, body, *headers)) }
    }

    private fun stored() = repo.byId(feed.id)!!

    private fun status() = repo.all().single { it.id == feed.id }.lastStatus

    private fun fetchOne() = runBlocking { fetcher.fetchOne(stored()) }

    /**
     * The first fetch stores the items as the feed's backlog, newest first, with safe links; takes the
     * feed's title and its ETag and Last-Modified; and asks as Kolahal, for a feed, with nothing to match yet.
     */
    @Test
    fun theFirstFetchStoresTheItemsTheTitleAndTheValidators() {
        serve(
            "200 OK",
            rss(
                "Cptest Feed",
                item("p2", "Second post", "/posts/2"),
                item("p1", "First post", "javascript:alert(1)")
            ),
            ETAG_1,
            MODIFIED,
            RSS_TYPE
        )
        val result = fetchOne()
        assertNull(result.error)
        assertTrue("the backlog, not news", result.first)
        // Newest first, as the feed lists them; a relative link resolved against the feed, a script link dropped.
        assertEquals(listOf("Second post", "First post"), result.newItems.map { it.title })
        assertEquals(listOf("${server.url}posts/2", null), result.newItems.map { it.link })
        assertEquals("ok · 2 items", status())
        with(stored()) {
            assertEquals("Cptest Feed", title)
            assertEquals("\"v1\"", etag)
            assertEquals(MODIFIED.substringAfter(": "), lastModified)
        }
        val asked = server.requests.single()
        assertEquals(Net.USER_AGENT, asked["user-agent"])
        assertTrue(
            asked["accept"],
            asked["accept"].orEmpty().startsWith("application/rss+xml, application/atom+xml")
        )
        assertFalse(
            "nothing to match yet",
            "if-none-match" in asked || "if-modified-since" in asked
        )
    }

    /** The next fetch sends the validators back; a 304 then costs nothing and changes no item. */
    @Test
    fun anUnchangedFeedIsA304() {
        serve(
            "200 OK",
            rss("Cptest Feed", item("p1", "First post", "/posts/1")),
            ETAG_1,
            MODIFIED,
            RSS_TYPE
        )
        fetchOne()
        serve("304 Not Modified", "")
        val result = fetchOne()
        assertNull(result.error)
        assertEquals(emptyList<FeedItem>(), result.newItems)
        assertEquals("not modified", status())
        assertEquals(1, repo.itemCount(feed.id))
        val asked = server.requests.last()
        assertEquals("\"v1\"", asked["if-none-match"])
        assertEquals(MODIFIED.substringAfter(": "), asked["if-modified-since"])
    }

    /** A later fetch returns only the items it hasn't seen, keeps the title it has, and takes the new ETag. */
    @Test
    fun aLaterFetchReturnsOnlyWhatIsNew() {
        serve("200 OK", rss("Cptest Feed", item("p1", "First post", "/posts/1")), ETAG_1, RSS_TYPE)
        fetchOne()
        serve(
            "200 OK",
            rss(
                "Renamed Feed",
                item("p2", "Second post", "/posts/2"),
                item("p1", "First post", "/posts/1")
            ),
            "ETag: \"v2\"",
            RSS_TYPE
        )
        val result = fetchOne()
        assertFalse(result.first)
        assertEquals(listOf("Second post"), result.newItems.map { it.title })
        assertEquals("ok · 1 new", status())
        assertEquals("Cptest Feed", stored().title)
        assertEquals("\"v2\"", stored().etag)
        assertEquals(2, repo.itemCount(feed.id))
    }

    /** A failed attempt sets the feed's last fetch too: the first one that works still brings the backlog, not news. */
    @Test
    fun aFeedThatFailedFirstStillGetsItsBacklogAsTheFirst() {
        serve("500 Internal Server Error", "")
        assertEquals("HTTP 500", fetchOne().error)
        assertNotNull(stored().lastFetch)
        serve(
            "200 OK",
            rss(
                "Cptest Feed",
                item("p2", "Second post", "/posts/2"),
                item("p1", "First post", "/posts/1")
            ),
            RSS_TYPE
        )
        val result = fetchOne()
        assertTrue(result.first)
        assertEquals("ok · 2 items", status())
    }

    /** A feed with no posts yet was fetched all the same: its first post is news. */
    @Test
    fun theFirstPostOfAnEmptyFeedIsNews() {
        serve("200 OK", rss("Cptest Feed"), RSS_TYPE)
        assertTrue(fetchOne().first)
        assertEquals("ok · 0 items", status())
        serve("200 OK", rss("Cptest Feed", item("p1", "First post", "/posts/1")), RSS_TYPE)
        val result = fetchOne()
        assertFalse(result.first)
        assertEquals(listOf("First post"), result.newItems.map { it.title })
        assertEquals("ok · 1 new", status())
    }

    /** Subscribed to again, a feed has only the items saved from it: the others come as its backlog. */
    @Test
    fun aFeedSubscribedToAgainBringsItsBacklog() {
        val body = rss("Cptest Feed", item("p2", "Second post", "/posts/2"), item("p1", "First post", "/posts/1"))
        serve("200 OK", body, RSS_TYPE)
        val saved = fetchOne().newItems.last()
        repo.setSaved(saved.id, true)
        repo.remove(feed.id)
        assertEquals(feed.id, repo.add(feed.url).id)
        repo.setEnabled(feed.id, false)
        val result = fetchOne()
        assertTrue(result.first)
        assertEquals(listOf("Second post"), result.newItems.map { it.title })
        // Nothing saved is left behind for the next test.
        repo.setSaved(saved.id, false)
    }

    /**
     * A server error and a document that isn't a feed are each recorded as the feed's status:
     * [FeedFetcher.fetchOne] returns the reason, [FeedFetcher.fetch] throws it, and no item is stored.
     */
    @Test
    fun aFailureIsRecordedAndThrown() {
        serve("503 Service Unavailable", "busy")
        val result = fetchOne()
        assertEquals("HTTP 503", result.error)
        assertEquals(emptyList<FeedItem>(), result.newItems)
        assertEquals("error: HTTP 503", status())

        serve(
            "200 OK",
            "<?xml version=\"1.0\"?><note><to>you</to></note>",
            "Content-Type: application/xml"
        )
        try {
            runBlocking { fetcher.fetch(stored()) }
            fail("a note isn't a feed")
        } catch (e: IOException) {
            assertEquals("not a feed", e.message)
        }
        assertEquals("error: not a feed", status())
        assertEquals(0, repo.itemCount(feed.id))
    }

    /** A large feed is read as it arrives: one of several megabytes is stored whole. */
    @Test
    fun aLargeFeedIsRead() {
        // 20 items of 200 KB each: 4 MB.
        val text = "x".repeat(200 * 1024)
        val items = (20 downTo 1).map { "<item><title>Big $it</title><link>/$it</link><guid>b$it</guid><description>$text</description></item>" }
        serve("200 OK", rss("Cptest", *items.toTypedArray()), RSS_TYPE)
        val result = fetchOne()
        assertNull(result.error)
        assertEquals(20, result.newItems.size)
        assertEquals("Big 20", result.newItems.first().title)
    }

    /**
     * Reading stops after the 300th item: a feed that goes on far past the most bytes read is
     * still stored, as its end is never downloaded.
     */
    @Test
    fun readingStopsAfterTheLastItemKept() {
        server.answer = {
            val out = it.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\n$RSS_TYPE\r\nConnection: close\r\n\r\n".toByteArray())
            out.write("<rss version=\"2.0\"><channel><title>Cptest</title>".toByteArray())
            out.write((400 downTo 1).joinToString("") { n -> item("s$n", "Item $n", "/$n") }.toByteArray())
            val pad = "<pad/>\n".repeat(8 * 1024).toByteArray()
            repeat(FeedFetcher.MAX_BODY_BYTES / pad.size + 2) { out.write(pad) }
            out.write("</channel></rss>".toByteArray())
        }
        val result = fetchOne()
        assertNull(result.error)
        assertEquals(RssParser.MAX_ITEMS, result.newItems.size)
        assertEquals("Item 400", result.newItems.first().title)
    }

    /** A feed whose items go on past 30 MB is refused, whatever length the server says. */
    @Test
    fun aFeedOverThirtyMegabytesIsRefused() {
        server.answer = {
            val out = it.getOutputStream()
            out.write("HTTP/1.1 200 OK\r\n$RSS_TYPE\r\nConnection: close\r\n\r\n".toByteArray())
            out.write("<rss version=\"2.0\"><channel><title>Cptest</title><item><title>Endless</title>".toByteArray())
            val pad = "<pad/>\n".repeat(8 * 1024).toByteArray()
            repeat(FeedFetcher.MAX_BODY_BYTES / pad.size + 2) { out.write(pad) }
        }
        assertEquals("feed too large (> 30 MB)", fetchOne().error)
        assertEquals("error: feed too large (> 30 MB)", status())
        assertEquals(0, repo.itemCount(feed.id))
    }

    /** The text is read in the charset the server names, else the one a byte-order mark names, else the XML prolog's, else UTF-8. */
    @Test
    fun theCharsetComesFromTheServerOrTheProlog() {
        fun titles(body: ByteArray, vararg headers: String): List<String> {
            server.answer = { it.getOutputStream().write(response("200 OK", body, *headers)) }
            return fetchOne().also { r -> assertNull(r.error) }.newItems.map { it.title }
        }

        val latin1 = Charsets.ISO_8859_1
        assertEquals(
            listOf("Café one"),
            titles(
                rss("Cptest", item("c1", "Café one", "/1")).toByteArray(latin1),
                "Content-Type: text/xml; charset=ISO-8859-1"
            )
        )
        val declared = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + rss(
            "Cptest",
            item("c2", "Crème two", "/2")
        )
        assertEquals(
            listOf("Crème two"),
            titles(declared.toByteArray(latin1), "Content-Type: application/xml")
        )
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + rss(
            "Cptest",
            item("c3", "Brûlée three", "/3")
        ).toByteArray()
        assertEquals(listOf("Brûlée three"), titles(bom, "Content-Type: application/xml"))
        // UTF-16 with its mark and no charset named: the mark says how to read it.
        val utf16 = "\uFEFF<?xml version=\"1.0\" encoding=\"UTF-16\"?>" + rss(
            "Cptest",
            item("c4", "Ñandú four", "/4")
        )
        assertEquals(
            listOf("Ñandú four"),
            titles(utf16.toByteArray(Charsets.UTF_16LE), "Content-Type: application/xml")
        )
        val utf16be = "\uFEFF" + rss("Cptest", item("c5", "Œuvre five", "/5"))
        assertEquals(
            listOf("Œuvre five"),
            titles(utf16be.toByteArray(Charsets.UTF_16BE), "Content-Type: application/xml")
        )
        // Where they disagree: the server over the prolog, the mark over the prolog.
        val serverWins = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" + rss(
            "Cptest",
            item("c6", "Café six", "/6")
        )
        assertEquals(
            listOf("Café six"),
            titles(serverWins.toByteArray(latin1), "Content-Type: text/xml; charset=ISO-8859-1")
        )
        val markWins = "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?>" + rss(
            "Cptest",
            item("c7", "Café seven", "/7")
        )
        assertEquals(
            listOf("Café seven"),
            titles(
                byteArrayOf(
                    0xEF.toByte(),
                    0xBB.toByte(),
                    0xBF.toByte()
                ) + markWins.toByteArray(), "Content-Type: application/xml"
            )
        )
        // Nothing to say which: UTF-8.
        assertEquals(
            listOf("Café eight"),
            titles(
                rss("Cptest", item("c8", "Café eight", "/8")).toByteArray(),
                "Content-Type: application/xml"
            )
        )
    }

    /** A feed with one item says so on its first fetch: "1 item". */
    @Test
    fun oneItemIsOneItem() {
        server.answer = {
            it.getOutputStream().write(
                response(
                    "200 OK",
                    rss("One", item("o1", "Only", "/1")).toByteArray(),
                    RSS_TYPE
                )
            )
        }
        assertNull(fetchOne().error)
        assertEquals("ok · 1 item", status())
    }

    /** A fetch stores what the parser read of each item (picture, author, comments, time) and the feed's icon. */
    @Test
    fun theItemsFieldsAndTheFeedsIconAreStored() {
        serve(
            "200 OK",
            """<rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:slash="http://purl.org/rss/1.0/modules/slash/">
               <channel><title>Cptest</title><link>https://example.com/</link>
               <item><title>Pictured</title><link>/p</link><guid>f1</guid><pubDate>Wed, 02 Dec 2026 15:56:39 GMT</pubDate>
               <dc:creator>Jane Doe</dc:creator><slash:comments>7</slash:comments>
               <media:thumbnail url="https://p.example/t.jpg" width="300"/></item></channel></rss>""",
            RSS_TYPE,
        )
        val fresh = fetchOne().newItems.single()
        assertEquals("https://p.example/t.jpg", fresh.image)
        for (item in listOf(fresh, repo.items(feed.id).single())) {
            assertEquals("https://p.example/t.jpg", item.image)
            assertEquals("Jane Doe", item.author)
            assertEquals(7, item.comments)
            assertEquals(1796226999000L, item.published)
            assertEquals("Wed, 02 Dec 2026 15:56:39 GMT", item.publishedText)
        }
        assertEquals("https://example.com/favicon.ico", stored().icon)
    }

    /** An item with a link of 3 MB, and one whose title, guid and link take 2.3 MB together: they are stored so that they can be read back. */
    @Test
    fun hugeItemsCanBeReadBack() {
        val long = "漢".repeat(256 * 1024)
        val body = rss(
            "漢".repeat(256 * 1024),
            "<item><title>Long link</title><guid isPermaLink=\"false\">h1</guid><link href=\"https://example.com/?" + "a".repeat(3 * 1024 * 1024) + "\"/></item>",
            item(long, long, long),
        )
        serve("200 OK", body, RSS_TYPE)
        assertNull(fetchOne().error)
        val items = repo.items(feed.id)
        assertEquals(2, items.size)
        assertTrue(items.all { it.title.length <= 500 && it.guid.length <= 64 && it.link == null })
        assertEquals("the feed's own title", 500, stored().title?.length)
        assertNotNull(FullBackup.export(context)["tables"])
        // The same items again are not new.
        assertTrue(fetchOne().newItems.isEmpty())
    }

    /** An item stored before there was a limit can't be read. The clean-up at an update's first start keeps it, without its link. */
    @Test
    fun aHugeItemStoredBeforeIsMended() {
        val w = FeedDb.get(context).writableDatabase
        val insert = "INSERT INTO items (feed_id, guid, title, link, fetched_at, saved) VALUES (?, ?, ?, ?, 1, 1)"
        w.execSQL(insert, arrayOf<Any>(feed.id, "m1", "Kept", "https://example.com/?" + "a".repeat(3 * 1024 * 1024)))
        w.execSQL(insert, arrayOf<Any>(feed.id, "m2" + "a".repeat(3 * 1024 * 1024), "Long guid", "https://example.com/2"))
        w.execSQL(insert, arrayOf<Any>(feed.id, "m3", "Small", "https://example.com/3"))
        try {
            assertTrue(runCatching { repo.items(feed.id) }.isFailure)
            KvStore.repairOversized(context)
            assertEquals(
                mapOf("Kept" to null, "Small" to "https://example.com/3"),
                repo.items(feed.id).associate { it.title to it.link },
            )
        } finally {
            w.delete("items", "feed_id = ?", arrayOf(feed.id.toString()))
        }
    }

    /** A title from an OPML file: no markers that style a line, and no longer than a title is. */
    @Test
    fun aGivenTitleIsCutAndPlain() {
        val added = repo.add("${server.url}titled-${System.nanoTime()}.xml", StyledText.wrap(StyledText.Style.BOLD, "Bold") + "漢".repeat(700_000))
        try {
            assertEquals(500, added.title?.length)
            assertTrue(added.title.orEmpty().startsWith("Bold漢"))
        } finally {
            repo.remove(added.id)
        }
    }

    /** Canceled while it waits for the server (the worker stopped): the download is dropped, and the feed's status isn't set to an error. */
    @Test
    fun aCanceledFetchIsntRecordedAsAFailure() {
        val asked = CountDownLatch(1)
        val hungUp = CountDownLatch(1)
        server.answer = { c ->
            asked.countDown()
            // No answer: it waits for the client to close the connection.
            runCatching { c.getInputStream().read() }
            hungUp.countDown()
        }
        var returned: FeedFetcher.Result? = null
        runBlocking {
            val job = launch(Dispatchers.Default) { returned = fetcher.fetchOne(stored()) }
            assertTrue("the request came", asked.await(10, TimeUnit.SECONDS))
            job.cancelAndJoin()
        }
        assertNull("it threw the cancellation rather than return a result", returned)
        assertTrue("the connection was closed", hungUp.await(10, TimeUnit.SECONDS))
        holdsFor(every = 100) { assertNull(status()) }
    }

    companion object {
        const val ETAG_1 = "ETag: \"v1\""
        const val MODIFIED = "Last-Modified: Tue, 03 Nov 2026 10:00:00 GMT"
        const val RSS_TYPE = "Content-Type: application/rss+xml; charset=utf-8"

        fun response(status: String, body: String, vararg headers: String) =
            response(status, body.toByteArray(), *headers)

        fun response(status: String, body: ByteArray, vararg headers: String): ByteArray =
            ("HTTP/1.1 $status\r\n" + (headers.toList() + "Content-Length: ${body.size}" + "Connection: close").joinToString(
                ""
            ) { "$it\r\n" } + "\r\n")
                .toByteArray() + body

        fun item(guid: String, title: String, link: String) =
            "<item><title>$title</title><link>$link</link><guid>$guid</guid></item>"

        fun rss(title: String, vararg items: String) =
            "<rss version=\"2.0\"><channel><title>$title</title>${items.joinToString("")}</channel></rss>"
    }
}
