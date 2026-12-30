// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.feeds.FeedItem
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.Note
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ShownEvent
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.usage.AppUsage
import com.mtwabpin.kolahal.usage.UsageLevels
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * The parts of a script's list calls that need no Android ([HostData]): how each call reads its
 * arguments, and what a row holds. The lists themselves are read on a device (ScriptListsTest).
 */
class HostDataTest {
    private fun bold(text: String) = StyledText.wrap(StyledText.Style.BOLD, text)

    // ---- arguments ----------------------------------------------------------------------

    /** notifications.recent reads its count as the other lists do: 20 by default, 1 to 50, and an error for anything else. */
    @Test
    fun notificationsRecentCountsAsTheOtherListsDo() {
        fun recent(n: Any?) =
            listCount("notifications.recent", "n", n, HostApi.MAX_NOTIFICATIONS, HostApi.DEFAULT_NOTIFICATIONS)
        assertEquals(20, recent(null))
        assertEquals(5, recent(5.0))
        assertEquals(5, recent(5L))
        assertEquals(1, recent(0))
        assertEquals(1, recent(-3))
        assertEquals(2, recent(2.5))
        assertEquals(50, recent(500))
        val e = runCatching { recent("five") }.exceptionOrNull()
        assertEquals("notifications.recent: n must be a number from 1 to 50", e?.message)
    }

    /** No argument is the default. Lua passes every number as a double, JavaScript a whole one as an int or a long. */
    @Test
    fun aCountIsHeldBetweenOneAndTheMost() {
        fun notes(n: Any?) =
            listCount("notes.list", "n", n, HostData.MAX_NOTES, HostData.DEFAULT_NOTES)
        assertEquals(10, notes(null))
        assertEquals(5, notes(5))
        assertEquals(5, notes(5.0))
        assertEquals(5, notes(5L))
        assertEquals(5, notes(5.9))
        assertEquals(1, notes(0))
        assertEquals(1, notes(-4))
        assertEquals(1, notes(0.3))
        assertEquals(50, notes(51))
        assertEquals(50, notes(1e12))
        assertEquals(50, notes(Double.POSITIVE_INFINITY))
        assertEquals(1, notes(Double.NEGATIVE_INFINITY))
        assertEquals(1, notes(Double.NaN))
        // Each call has its own limits.
        assertEquals(
            3,
            listCount(
                "calendar.events",
                "days",
                null,
                HostData.MAX_CALENDAR_DAYS,
                HostData.DEFAULT_CALENDAR_DAYS
            )
        )
        assertEquals(
            30,
            listCount(
                "calendar.events",
                "days",
                365,
                HostData.MAX_CALENDAR_DAYS,
                HostData.DEFAULT_CALENDAR_DAYS
            )
        )
        assertEquals(
            10,
            listCount(
                "feeds.unread",
                "n",
                null,
                HostData.MAX_FEED_ITEMS,
                HostData.DEFAULT_FEED_ITEMS
            )
        )
        assertEquals(
            50,
            listCount(
                "feeds.unread",
                "n",
                500,
                HostData.MAX_FEED_ITEMS,
                HostData.DEFAULT_FEED_ITEMS
            )
        )
    }

    @Test
    fun aCountThatIsNoNumberIsAnErrorThatSaysWhatToPass() {
        for (wrong in listOf("5", "all", true, listOf(5), mapOf("n" to 5))) {
            val e = assertThrows(
                wrong.toString(),
                IllegalArgumentException::class.java
            ) { listCount("notes.list", "n", wrong, 50, 10) }
            assertEquals("notes.list: n must be a number from 1 to 50", e.message)
        }
        val e = assertThrows(IllegalArgumentException::class.java) {
            listCount(
                "calendar.events",
                "days",
                "week",
                30,
                3
            )
        }
        assertEquals("calendar.events: days must be a number from 1 to 30", e.message)
    }

    /** An id is a whole number above 0, as a number or as text of digits: a widget's tap gives its arguments back as text. */
    @Test
    fun aTodosIdIsANumberOrItsDigits() {
        assertEquals(12L, todoId(12))
        assertEquals(12L, todoId(12L))
        assertEquals(12L, todoId(12.0))
        assertEquals(12L, todoId("12"))
        assertEquals(12L, todoId(" 12 "))
        assertEquals(1L, todoId(1))
        assertEquals(123_456_789_012L, todoId(123_456_789_012.0))
    }

    /** Anything else is an error. No value is read as "some todo": a wrong call must never tick one. */
    @Test
    fun aWrongIdIsAnError() {
        val wrong = listOf(
            null,
            0,
            -3,
            1.5,
            Double.NaN,
            Double.POSITIVE_INFINITY,
            1e300,
            true,
            listOf(12),
            mapOf("id" to 12),
            "",
            " ",
            "abc",
            "12.0",
            "1e3",
            "-12",
            "+12",
            "#12",
            "12 13",
            "٣",
            "9".repeat(16),
        )
        for (id in wrong) {
            val e = assertThrows(id.toString(), IllegalArgumentException::class.java) { todoId(id) }
            assertEquals(
                "todos.setDone: id must be a todo's id\nAs todos.list() gives it",
                e.message
            )
        }
    }

    /** Only true and false say what to do. A missing value is not read as true. */
    @Test
    fun doneIsTrueOrFalse() {
        assertTrue(todoDone(true))
        assertFalse(todoDone(false))
        for (wrong in listOf(null, "true", "done", 1, 0, 1.0, listOf(true))) {
            val e = assertThrows(wrong.toString(), IllegalArgumentException::class.java) {
                todoDone(wrong)
            }
            assertEquals("todos.setDone: done must be true or false", e.message)
        }
    }

    // ---- rows ---------------------------------------------------------------------------

    /** `pinned` and `tags` are always there; `description`, `due` and `allDay` only for a todo that has them. */
    @Test
    fun aTodosRow() {
        assertEquals(
            mapOf("id" to 7L, "text" to "Buy milk", "done" to false, "pinned" to false, "tags" to emptyList<String>()),
            todoRow(Todo(7, "Buy milk", false))
        )
        assertEquals(
            mapOf("id" to 8L, "text" to "Call home", "done" to true, "pinned" to false, "tags" to listOf("home", "calls")),
            todoRow(Todo(8, "Call home", true, tags = listOf("home", "calls")))
        )
        val zone = ZoneId.of("Asia/Kolkata")
        val day = LocalDate.of(2026, 12, 19)
        assertEquals(
            mapOf(
                "id" to 9L, "text" to "Pay rent", "done" to false, "pinned" to true,
                "tags" to emptyList<String>(),
                "description" to "Flat 4\nBy transfer",
                "due" to day.atStartOfDay(zone).toEpochSecond(), "allDay" to true,
            ),
            todoRow(Todo(9, "Pay rent", false, description = "Flat 4\nBy transfer", dueDay = day, pinned = true), zone),
        )
        val timed = todoRow(Todo(10, "Call the bank", false, dueDay = day, dueTime = java.time.LocalTime.of(18, 30)), zone)
        assertEquals(day.atTime(18, 30).atZone(zone).toEpochSecond(), timed["due"])
        assertEquals(false, timed["allDay"])
    }

    /** A note keeps its line breaks. Its time is in seconds. */
    @Test
    fun aNotesRow() {
        assertEquals(
            mapOf("id" to 3L, "text" to "Wifi\nguest / 1234", "created" to 1_800_000_000L, "pinned" to false),
            noteRow(Note(3, "Wifi\nguest / 1234", 1_800_000_000_999)),
        )
    }

    /** `notifications.recent()`: the copy has each time in milliseconds, and a plugin gets whole seconds. */
    @Test
    fun aNotificationsRow() {
        val rows = notificationRows(
            """[{"pkg":"a.b","app":"Chat","title":"Alice","text":null,"time":1800000000999},{"pkg":"c.d","time":5000},{"pkg":"e.f","time":9}]""",
            2,
        )
        assertEquals(
            listOf(
                mapOf("pkg" to "a.b", "app" to "Chat", "title" to "Alice", "text" to null, "time" to 1_800_000_000L),
                mapOf("pkg" to "c.d", "time" to 5L),
            ),
            rows,
        )
        assertEquals(emptyList<Any?>(), notificationRows("[{", 5))
        assertEquals(emptyList<Any?>(), notificationRows("{}", 5))
    }

    /** `usage.today()`: Kolahal counts milliseconds, the limit is set in minutes, and a plugin gets whole seconds of both. */
    @Test
    fun todaysUsageIsInSeconds() {
        val times = AppUsage.Times(
            listOf(AppUsage.AppTime("a.maps", bold("Maps"), 2_880_999), AppUsage.AppTime("a.chat", "Chat", 60_000)),
            6_480_500,
        )
        val maps = mapOf("app" to "Maps", "pkg" to "a.maps", "seconds" to 2_880L)
        assertEquals(
            mapOf("total" to 6_480L, "limit" to 10_800L, "color" to null, "apps" to listOf(maps)),
            usageTodayRow(times, 180, 1),
        )
        val chat = mapOf("app" to "Chat", "pkg" to "a.chat", "seconds" to 60L)
        assertEquals(
            mapOf("total" to 6_480L, "limit" to null, "color" to null, "apps" to listOf(maps, chat)),
            usageTodayRow(times, 0, 10),
        )
        // 1h 48m against a limit of as much, and of an hour.
        assertEquals(listOf(6_480L, "warn"), usageTodayRow(times, 108, 10).let { listOf(it["limit"], it["color"]) })
        assertEquals(listOf(3_600L, "bad"), usageTodayRow(times, 60, 10).let { listOf(it["limit"], it["color"]) })
        // A plugin writes a time of it as it is.
        assertEquals("1h 48m", Fmt { it.toString() }.duration(listOf(usageTodayRow(times, 0, 0)["total"])))
    }

    /** `usage.days()` gives each day through this. */
    @Test
    fun aDaysUsageIsInWholeSeconds() {
        assertEquals(listOf(0L, 0L, 1L, 59L, 86_400L), listOf(0L, 999L, 1_000L, 59_999L, 86_400_000L).map(::usageSeconds))
    }

    /** `usage.summary()`: the times and the times a day in seconds, as the dates are. */
    @Test
    fun aUsageSummaryIsInSeconds() {
        val day = 86_400_000L
        val buckets = listOf(
            UsageLevels.Companion.Bucket(1_000 * day, 1_030 * day, mapOf("a.maps" to 90_000_000L, "a.chat" to 18_000_000L), 300, false),
            UsageLevels.Companion.Bucket(1_030 * day, 1_032 * day, mapOf("a.maps" to 7_200_999L), null, true),
        )
        val all = usageSummaryRow(buckets, null) { if (it == "a.maps") "Maps" else it }
        assertEquals(
            mapOf(
                // The current month counts once it has run a week.
                "perDay" to 3_600L,
                "rows" to listOf(
                    mapOf("from" to 86_400_000L, "to" to 88_992_000L, "seconds" to 108_000L, "perDay" to 3_600L, "unlocks" to 10, "current" to false),
                    mapOf("from" to 88_992_000L, "to" to 89_164_800L, "seconds" to 7_200L, "perDay" to 3_600L, "unlocks" to null, "current" to true),
                ),
                "top" to listOf(
                    mapOf("app" to "Maps", "pkg" to "a.maps", "seconds" to 97_200L),
                    mapOf("app" to "a.chat", "pkg" to "a.chat", "seconds" to 18_000L),
                ),
            ),
            all,
        )
        val chat = usageSummaryRow(buckets, "a.chat") { it }
        assertEquals(listOf(600L, null), listOf(chat["perDay"], chat["top"]))
        assertEquals(listOf(18_000L, 0L), (chat["rows"] as List<*>).map { (it as Map<*, *>)["seconds"] })
        assertEquals(mapOf("perDay" to null, "rows" to emptyList<Any?>(), "top" to emptyList<Any?>()), usageSummaryRow(emptyList(), null) { it })
    }

    /** `repeats` is there only for a reminder that repeats: how, in words. A rule that can't be read has none. */
    @Test
    fun aRemindersRow() {
        assertEquals(
            mapOf("id" to 4L, "text" to "Tea", "at" to 1_800_000_000L),
            reminderRow(Reminder(4, 1_800_000_000_500, "Tea"))
        )
        assertEquals(
            mapOf("id" to 5L, "text" to "Pills", "at" to 1_800_000_060L, "repeats" to "every day"),
            reminderRow(Reminder(5, 1_800_000_060_000, "Pills", repeat = "day", time = "08:00")),
        )
        assertEquals(
            "every Mon and Thu",
            reminderRow(Reminder(6, 0, "Gym", repeat = "mon,thu"))["repeats"]
        )
        assertEquals(
            "on the 15th of every month",
            reminderRow(Reminder(6, 0, "Rent", repeat = "month:15"))["repeats"]
        )
        // From a backup of a newer version, or damaged: the row is still there, as one that fires once.
        for (bad in listOf("month:x", "year:13", "")) {
            val row = reminderRow(Reminder(9, 60_000, "Odd", repeat = bad))
            assertEquals(bad, mapOf("id" to 9L, "text" to "Odd", "at" to 60L), row)
        }
    }

    @Test
    fun anEventsRow() {
        assertEquals(
            mapOf(
                "id" to 41L,
                "title" to "Standup",
                "starts" to 1_800_000_000L,
                "ends" to 1_800_001_800L,
                "allDay" to false
            ),
            eventRow(
                ShownEvent(
                    41,
                    "Standup",
                    1_800_000_000,
                    1_800_001_800,
                    false,
                    1_800_000_000_000
                )
            ),
        )
        // The calendar's own start is for Kolahal's cards. A script gets the times of the row only.
        assertFalse("begin" in eventRow(ShownEvent(41, "Standup", 1, 2, true, 3)))
    }

    private val item = FeedItem(
        90,
        2,
        "https://example.com/a?id=1",
        "A title",
        "https://example.com/a",
        "Sat, 14 Nov 2026 10:00:00 GMT",
        "A summary",
        1_800_000_000_000,
        false
    )

    /**
     * A feed item has the fields of an item of `rss.fetch`, and the name of its feed: its picture,
     * author, length and comment count, and its date in seconds. What the feed left out is nil.
     */
    @Test
    fun aFeedItemsRow() {
        val full = item.copy(
            image = "https://example.com/a.jpg",
            author = "Jane Doe",
            durationS = 1478,
            comments = 12,
            published = 1_794_650_400_000,
        )
        assertEquals(
            mapOf(
                "id" to "https://example.com/a?id=1",
                "feed" to "Example",
                "title" to "A title",
                "link" to "https://example.com/a",
                "date" to "Sat, 14 Nov 2026 10:00:00 GMT",
                "summary" to "A summary",
                "image" to "https://example.com/a.jpg",
                "author" to "Jane Doe",
                "duration" to 1478L,
                "comments" to 12,
                "time" to 1_794_650_400L,
            ),
            feedRow(full, "Example"),
        )
        val bare = feedRow(item.copy(link = null, publishedText = null, summary = null), "")
        assertEquals(
            listOf("id", "feed", "title", "link", "date", "summary", "image", "author", "duration", "comments", "time"),
            bare.keys.toList()
        )
        assertEquals(
            List(8) { null },
            listOf("link", "date", "summary", "image", "author", "duration", "comments", "time").map { bare[it] })
        // The same names as an item of rss.fetch, and `feed`.
        assertEquals(RssParser.Item("t", "l", "i", "d", "s").toMap().keys + "feed", bare.keys)
        // Kolahal's own row number, the feed's number, the fetch time and the read flag are not for a script.
        val values = feedRow(full, "Example").values
        for (own in listOf<Any>(90L, 2L, 1_800_000_000_000L, false)) assertFalse("$own", own in values)
    }

    /** An item of `rss.parse` has the same new fields, its date in seconds; the feed has its icon. */
    @Test
    fun anRssItemsFields() {
        val parsed = RssParser.Item(
            "t", "l", "i", "d", "s",
            image = "https://example.com/a.jpg", author = "Jane Doe", duration = 60, comments = 3, published = 5_000,
        ).toMap()
        assertEquals(
            listOf("https://example.com/a.jpg", "Jane Doe", 60L, 3, 5L),
            listOf("image", "author", "duration", "comments", "time").map { parsed[it] })
        assertEquals("https://example.com/favicon.ico", RssParser.Feed("T", null, emptyList(), "https://example.com/favicon.ico").toMap()["icon"])
    }

    /** A feed's name is its title, or its host. Never its address, which can hold a name and a password. */
    @Test
    fun aFeedsNameIsNeverItsAddress() {
        assertEquals(
            "Hacker News: Front Page",
            feedName(" Hacker News: Front Page ", "https://news.ycombinator.com/rss")
        )
        assertEquals("news.ycombinator.com", feedName(null, "https://news.ycombinator.com/rss"))
        assertEquals("example.com", feedName("  ", "https://www.example.com/feed.xml"))
        assertEquals(
            "example.com",
            feedName(null, "https://me:hunter2@www.example.com/private/feed?key=abc123")
        )
        assertEquals("", feedName(null, "not an address"))
        assertEquals("", feedName(null, ""))
    }

    // ---- what every row holds -------------------------------------------------------------

    private val longText = "x".repeat(5000)

    /** A row of every kind, with [text] as each of its texts. */
    private fun rows(text: String): List<Map<String, Any?>> = listOf(
        todoRow(Todo(1, text, false)),
        noteRow(Note(2, text, 5_000)),
        reminderRow(Reminder(3, 5_000, text, repeat = "weekdays")),
        eventRow(ShownEvent(4, text, 5, 6, true, 5_000)),
        feedRow(FeedItem(5, 1, text, text, text, text, text, 5_000, false), text),
    )

    /** Text from your lists and from the web may hold style marks. A row never does: it is plain text. */
    @Test
    fun everyTextLosesItsStyles() {
        val styled = "a " + bold("bold") + " and " + StyledText.color(
            StyledText.ColorRole.entries.first(),
            "red"
        ) + " b"
        assertTrue(StyledText.has(styled))
        for (row in rows(styled)) {
            for ((key, value) in row) {
                if (value !is String) continue
                assertFalse("$key keeps a mark: $row", StyledText.has(value))
            }
        }
        assertEquals("a bold and red b", todoRow(Todo(1, styled, false))["text"])
        // A feed's name and an item's guid come from the web too.
        val fromTheWeb = feedRow(item.copy(guid = styled), styled)
        assertEquals(
            listOf("a bold and red b", "a bold and red b"),
            listOf(fromTheWeb["id"], fromTheWeb["feed"])
        )
    }

    /** A very long text is cut, so a list has a size a run can hold. */
    @Test
    fun aLongTextIsCut() {
        for (row in rows(longText)) {
            for ((key, value) in row) {
                if (value !is String || key == "repeats") continue
                // A feed item's summary is shorter still ([aScriptGetsASummaryCutTo280]).
                val most = if (key == "summary") RssParser.SHORT_SUMMARY_MAX else HostData.MAX_TEXT
                assertEquals("$key: $row", most, value.length)
                assertTrue(key, value.endsWith("…"))
            }
        }
        assertEquals("x".repeat(4000), rowText("x".repeat(4000)))
        // An emoji at the cut is not left in half.
        val cut = rowText("x".repeat(3998) + "😀😀")
        assertFalse(cut.dropLast(1).last().isSurrogate())
        assertTrue(cut.endsWith("…"))
    }

    /**
     * A row reaches Lua and JavaScript as a plain table or object only when it holds text, whole
     * numbers and true or false, and lists of text (a todo's tags), which reach them as tables and
     * arrays. Anything else would arrive as a Java object in Lua.
     */
    @Test
    fun aRowHoldsOnlyTextWholeNumbersAndTrueOrFalse() {
        // With the feed item whose feed gave no link, date or summary: those are nil.
        for (row in rows("text") + feedRow(
            item.copy(
                link = null,
                publishedText = null,
                summary = null
            ), ""
        )) {
            for ((key, value) in row) {
                assertTrue(
                    "$key is a ${value?.javaClass?.simpleName}: $row",
                    value == null || value is String || value is Long || value is Boolean ||
                        (value is List<*> && value.all { it is String }),
                )
            }
        }
    }

    /**
     * A script writes `row.text` and `{ title = e.title }`. So no field is a Lua keyword (hence
     * `repeats` and `ends`), and none is `status` or `notify`: those words in a script's code switch
     * on access items ([ScriptMeta.setsStatus], [ScriptMeta.postsNotifications]).
     */
    @Test
    fun noFieldIsAKeywordOrAnAccessWord() {
        val fields = rows("text").flatMap { it.keys }.toSet()
        assertEquals(
            setOf(
                "id",
                "text",
                "done",
                "created",
                "pinned",
                "tags",
                "at",
                "repeats",
                "title",
                "starts",
                "ends",
                "allDay",
                "feed",
                "link",
                "date",
                "summary",
                "image",
                "author",
                "duration",
                "comments",
                "time"
            ),
            fields,
        )
        assertEquals(
            emptySet<String>(),
            fields intersect (ApiDocs.luaKeywords + ApiDocs.jsKeywords + listOf(
                "status",
                "notify"
            )).toSet()
        )
        // Reading the fields in a script shows no switch, and the editor asks for no line.
        val code = fields.joinToString("\n") { "log(row.$it)" }
        assertEquals(emptyList<ScriptCheck.Issue>(), ScriptCheck.check(code, com.mtwabpin.kolahal.data.ScriptLang.LUA))
        assertFalse(ScriptMeta.setsStatus(code))
        assertFalse(ScriptMeta.postsNotifications(code))
    }

    // ---- the calendar's rows in an agenda widget ------------------------------------------

    private val zone = ZoneId.of("Asia/Tokyo")
    private fun local(d: Int, h: Int, m: Int = 0) =
        LocalDateTime.of(2026, 10, d, h, m).atZone(zone).toInstant().toEpochMilli()

    private fun utcDay(d: Int) =
        LocalDate.of(2026, 10, d).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    /**
     * The times and the title of a calendar row are what an `agenda` widget takes: the widget's
     * check reads each row, with the same title, times and all-day flag as the Agenda card has.
     *
     * The row's `id` is taken out here. An agenda's event must take an `id` too, so that the list
     * goes in as it is (`widget.show{ events = calendar.events() }`). That is the widget check's
     * part, and it has a test of its own.
     */
    @Test
    fun aCalendarRowHasWhatAnAgendaWidgetTakes() {
        val now = local(17, 12)
        val events = listOf(
            AgendaEvent(1, "Standup", local(17, 13), local(17, 13, 30), false),
            AgendaEvent(2, "Holiday", utcDay(17), utcDay(18), true),
            AgendaEvent(3, "Ping", local(18, 9), local(18, 9), false),
        )
        val shown = Agenda.shown(events, zone, now, 3)
        val rows = shown.map { eventRow(it) - "id" }
        val spec = WidgetParser.parse(
            mapOf("events" to rows, "days" to 3),
            WidgetKind.AGENDA,
            text = { it },
            link = { it }) as WidgetSpec.Agenda
        assertEquals(shown.map { it.title }, spec.events.map { it.title })
        assertEquals(shown.map { it.starts }, spec.events.map { it.starts })
        assertEquals(shown.map { it.ends }, spec.events.map { it.ends })
        assertEquals(shown.map { it.allDay }, spec.events.map { it.allDay })
        assertEquals(listOf("Holiday", "Standup", "Ping"), spec.events.map { it.title })
    }

    /**
     * A summary is kept long for the feed page's preview, but a script gets it cut to 280 characters,
     * as before: from a feed item's row and from `rss.fetch`.
     */
    @Test
    fun aScriptGetsASummaryCutTo280() {
        val long = "word ".repeat(200).trim()
        val row = feedRow(item.copy(summary = long), "Example")["summary"] as String
        assertTrue(row, row.length <= RssParser.SHORT_SUMMARY_MAX && row.endsWith("…"))
        assertTrue(long.startsWith(row.removeSuffix("…")))
        val parsed = RssParser.Item("t", "l", "i", "d", long).toMap()["summary"] as String
        assertEquals(row, parsed)
        assertEquals("A summary", feedRow(item, "Example")["summary"])
        assertEquals(null, RssParser.shortSummary(null))
    }
}
