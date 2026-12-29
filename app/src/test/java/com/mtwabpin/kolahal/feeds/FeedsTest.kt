// REVIEWED: no
package com.mtwabpin.kolahal.feeds

import com.mtwabpin.kolahal.productivity.TodoTags
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OpmlTest {
    /** Some readers write an empty `title` beside the name in `text`: the first that says something counts, for a folder too. */
    @Test
    fun aBlankTitleLeavesTheText() {
        val xml = """
            <opml version="2.0"><body>
              <outline title="" text="Tech">
                <outline title=" " text="Ars" xmlUrl="https://a.example/feed"/>
                <outline title="Bee" text="" xmlUrl="https://b.example/feed"/>
                <outline title="" text="" xmlUrl="https://c.example/feed"/>
              </outline>
            </body></opml>
        """
        assertEquals(
            listOf(
                Opml.Entry("Ars", "https://a.example/feed", listOf("tech")),
                Opml.Entry("Bee", "https://b.example/feed", listOf("tech")),
                Opml.Entry(null, "https://c.example/feed", listOf("tech")),
            ),
            Opml.parse(xml),
        )
    }

    /** Valid XML, and other apps write it: only `<` and `&` have to be escaped in an attribute. */
    @Test
    fun aGreaterThanInAnAttributeIsntTheTagsEnd() {
        val xml = """
            <opml version="2.0"><body>
              <outline text="A > B" xmlUrl="https://a.example/feed"/>
              <outline title='C -> D' xmlUrl='https://b.example/feed' />
              <outline text="Folder > stuff">
                <outline xmlUrl="https://c.example/feed?a>b" text="E/>F"></outline>
              </outline>
              <outline text='It said "x > y"' xmlUrl="https://d.example/feed"/>
            </body></opml>
        """.trimIndent()
        assertEquals(
            listOf(
                Opml.Entry("A > B", "https://a.example/feed"),
                Opml.Entry("C -> D", "https://b.example/feed"),
                Opml.Entry("E/>F", "https://c.example/feed?a>b", listOf("folder-stuff")),
                Opml.Entry("It said \"x > y\"", "https://d.example/feed"),
            ),
            Opml.parse(xml),
        )
    }

    @Test
    fun aVeryLongAttributeDoesntStopTheRest() {
        val xml =
            "<outline text=\"" + "x > ".repeat(50_000) + "\" xmlUrl=\"https://a.example/\"/><outline xmlUrl=\"https://b.example/\"/>"
        assertEquals(
            listOf("https://a.example/", "https://b.example/"),
            Opml.parse(xml).map { it.url })
    }

    @Test
    fun parsesNestedOutlinesAndAttributeVariants() {
        val xml = """
            <?xml version="1.0"?>
            <opml version="1.0">
              <head><title>subs</title></head>
              <body>
                <outline text="Tech">
                  <outline type="rss" text="Ars &amp; Co" xmlUrl="https://example.com/feed?a=1&amp;b=2"/>
                  <outline text="Nested">
                    <outline title='Single quoted' xmlurl='http://b.example/rss.xml' />
                  </outline>
                </outline>
                <!-- <outline text="commented" xmlUrl="https://gone.example/"/> -->
                <outline text="No url"/>
                <outline type="rss" xmlUrl="https://c.example/atom"></outline>
                <outline text="dupe" xmlUrl="https://c.example/atom"/>
              </body>
            </opml>
        """.trimIndent()
        val entries = Opml.parse(xml)
        assertEquals(
            listOf(
                Opml.Entry("Ars & Co", "https://example.com/feed?a=1&b=2", listOf("tech")),
                Opml.Entry("Single quoted", "http://b.example/rss.xml", listOf("tech", "nested")),
                Opml.Entry(null, "https://c.example/atom"),
            ),
            entries,
        )
    }

    /** A folder is a tag for the feeds in it, and no longer once it ends; a feed in two folders has both. */
    @Test
    fun foldersBecomeTags() {
        val xml = """
            <opml version="2.0"><body>
              <outline text="Tech News"><outline xmlUrl="https://a.example/"/></outline>
              <outline title="2024">
                <outline text="Linux" ><outline xmlUrl="https://b.example/" text="B"></outline></outline >
                <outline xmlUrl="https://c.example/"/>
              </outline>
              <outline text="Daily"><outline xmlUrl="https://a.example/"/><outline text="Empty"/></outline>
              <outline xmlUrl="https://d.example/"/>
            </body></opml>
        """.trimIndent()
        assertEquals(
            listOf(
                Opml.Entry(null, "https://a.example/", listOf("tech-news", "daily")),
                Opml.Entry("B", "https://b.example/", listOf("linux")),
                Opml.Entry(null, "https://c.example/"),
                Opml.Entry(null, "https://d.example/"),
            ),
            Opml.parse(xml),
        )
    }

    /** OPML's own `category`: a comma between categories, a slash for one in another; the folder's tag comes first. */
    @Test
    fun categoriesBecomeTags() {
        fun tags(xml: String) = Opml.parse(xml).single().tags
        assertEquals(listOf("tech", "news", "world"), tags("""<outline xmlUrl="https://a.example/" category="Tech, /News/World,tech, ,42"/>"""))
        assertEquals(
            listOf("daily", "rock-n-roll"),
            tags("""<outline text="Daily"><outline xmlUrl="https://a.example/" category="Rock &amp; n &quot;Roll&quot;"/></outline>"""),
        )
        val many = (1..12).joinToString(",") { "t$it" }
        assertEquals(TodoTags.MAX, tags("""<outline xmlUrl="https://a.example/" category="$many"/>""").size)
    }

    /** An export says the tags in `category`, which an import reads; a feed without any has no such attribute. */
    @Test
    fun tagsGoOutAndComeBack() {
        val feeds = listOf(
            Opml.Entry("A", "https://a.example/", listOf("tech", "linux-news")),
            Opml.Entry("B", "https://b.example/"),
        )
        val xml = Opml.write(feeds)
        assertTrue(xml, """xmlUrl="https://a.example/" category="tech,linux-news"/>""" in xml)
        assertTrue(xml, """xmlUrl="https://b.example/"/>""" in xml)
        assertEquals(feeds, Opml.parse(xml))
    }

    @Test
    fun roundTrip() {
        val feeds = listOf(
            Opml.Entry("Quotes \"and\" <tags> & 'apos'", "https://x.example/feed?x=1&y=2"),
            Opml.Entry("Unicode — ünïcödé", "http://y.example/rss"),
        )
        assertEquals(feeds, Opml.parse(Opml.write(feeds)))
    }

    @Test
    fun untitledFeedExportsUrlAsText() {
        val parsed = Opml.parse(Opml.write(listOf(Opml.Entry(null, "https://z.example/"))))
        assertEquals(listOf(Opml.Entry("https://z.example/", "https://z.example/")), parsed)
    }

    @Test
    fun numericEntities() {
        assertEquals("a—b'", Opml.unescape("a&#8212;b&#x27;"))
        // Half a character, or no character at all: left as written.
        assertEquals("a&#xD800;b", Opml.unescape("a&#xD800;b"))
        assertEquals("&#99999999;", Opml.unescape("&#99999999;"))
        assertEquals("😀", Opml.unescape("&#x1F600;"))
    }
}

class FeedUrlTest {
    @Test
    fun normalizes() {
        assertEquals("https://example.com/", FeedUrl.normalize("example.com"))
        assertEquals(
            "https://example.com/feed.xml",
            FeedUrl.normalize("  HTTPS://Example.COM:443/feed.xml#top ")
        )
        assertEquals(
            "http://example.com:8080/rss?x=1",
            FeedUrl.normalize("http://example.com:8080/rss?x=1")
        )
        assertEquals("https://example.com/rss", FeedUrl.normalize("feed://example.com/rss"))
        // An international name, as the address it goes to.
        assertEquals("https://xn--bcher-kva.de/feed", FeedUrl.normalize("bücher.de/feed"))
        assertEquals(
            "https://xn--bcher-kva.de/feed?a=1",
            FeedUrl.normalize("https://Bücher.de/feed?a=1")
        )
        assertEquals("https://example.com/rss", FeedUrl.normalize("feed:https://example.com/rss"))
        assertEquals("https://example.com/Path", FeedUrl.normalize("https://example.com/Path"))
        assertEquals("https://xn--bcher-kva.de:8443/feed", FeedUrl.normalize("https://bücher.de:8443/feed"))
    }

    /** An address keeps its name and password, also a name that is an email address. Read again, it stays as it is. */
    @Test
    fun keepsTheLogin() {
        assertEquals("https://me:secret@example.com/feed", FeedUrl.normalize("me:secret@Example.com/feed"))
        val kept = "https://me%40mail.com:secret@example.com:8443/feed"
        assertEquals(kept, FeedUrl.normalize("https://me@mail.com:secret@example.com:8443/feed"))
        assertEquals(kept, FeedUrl.normalize(kept))
        assertEquals("https://me:p%40ss@example.com/feed", FeedUrl.normalize("https://me:p@ss@example.com/feed"))
        assertEquals("https://me@xn--bcher-kva.de/feed", FeedUrl.normalize("https://me@bücher.de/feed"))
    }

    @Test
    fun rejectsNonHttp() {
        assertNull(FeedUrl.normalize(""))
        assertNull(FeedUrl.normalize("ftp://example.com/feed"))
        assertNull(FeedUrl.normalize("javascript:alert(1)"))
        assertNull(FeedUrl.normalize("http://"))
        assertNull(FeedUrl.normalize("exa mple.com"))
        // Too long to be an address, and to be read back from the database.
        assertNull(FeedUrl.normalize("https://example.com/?" + "a".repeat(3_000_000)))
    }

    /** What is shown of an address: all but its name and password. An @ further on is part of the address. */
    @Test
    fun aLoginIsNotShown() {
        assertEquals("https://example.com/feed?a=1", FeedUrl.shown("https://me:secret@example.com/feed?a=1"))
        assertEquals("https://example.com:8443/", FeedUrl.shown("https://me%40mail.com:secret@example.com:8443/"))
        assertEquals("https://example.com", FeedUrl.shown("https://me:p@ss@example.com"))
        // As typed: without a scheme, or with one that no feed has.
        assertEquals("example.com/feed", FeedUrl.shown("me:secret@example.com/feed"))
        assertEquals("ftp://example.com/feed", FeedUrl.shown("ftp://me:secret@example.com/feed"))
        for (same in listOf("https://example.com/feed/@me", "https://example.com?to=me@mail.com", "example.com", "", "@", "/")) {
            assertEquals(if (same == "@") "" else same, FeedUrl.shown(same))
        }
        // A name Java's URI finds no host in.
        assertEquals("https://my host/feed", FeedUrl.host("https://me:secret@my host/feed"))
        assertEquals("https://my host/fe…", FeedUrl.shortName(null, "https://me:secret@my host/feed.xml", max = 19))
    }

    @Test
    fun shortName() {
        assertEquals("example.com", FeedUrl.shortName(null, "https://www.example.com/feed"))
        assertEquals("Blog", FeedUrl.shortName(" Blog ", "https://example.com/"))
        assertEquals(
            "Hacker News",
            FeedUrl.shortName("Hacker News: Front Page", "https://hnrss.org/")
        )
        assertEquals("abcd…", FeedUrl.shortName("abcdefgh", "https://example.com/", max = 5))
    }
}

class FeedScheduleTest {
    private val min = 60_000L

    @Test
    fun dueByInterval() {
        val now = 1_000_000_000L
        assertTrue(FeedScheduler.isDue(true, null, 60, now))
        assertFalse(FeedScheduler.isDue(false, null, 60, now))
        assertFalse(FeedScheduler.isDue(true, now - 30 * min, 60, now))
        assertTrue(FeedScheduler.isDue(true, now - 60 * min, 60, now))
        // Slack: a 30-minute feed is picked up by a run that fires slightly early, up to 3 minutes.
        assertTrue(FeedScheduler.isDue(true, now - 29 * min, 30, now))
        assertTrue(FeedScheduler.isDue(true, now - 27 * min, 30, now))
        assertFalse(FeedScheduler.isDue(true, now - 26 * min, 30, now))
        // Fetched while the clock was a month ahead: due once it is right, not a month later.
        assertTrue(FeedScheduler.isDue(true, now + 30 * 24 * 60 * min, 60, now))
        // Intervals below the floor are treated as 15 minutes.
        assertFalse(FeedScheduler.isDue(true, now - 5 * min, 1, now))
    }
}
