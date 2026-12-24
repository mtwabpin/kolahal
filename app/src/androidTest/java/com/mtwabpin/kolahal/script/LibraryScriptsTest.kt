// LAST_UPDATED: [2026-12-24 Thu 19:44]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.workDataOf
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.TestScriptWidgets
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/** The shared plugins that need no network, run as Kolahal runs them: what each one logs. */
@RunWith(AndroidJUnit4::class)
class LibraryScriptsTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val library = SharedPlugins()
    private val name = "lib${System.nanoTime()}"

    // A script id of its own, so the script's store starts empty.
    private val id = 900_000_000L + System.nanoTime() % 1_000_000
    private val store = KvStore(context, ScriptRepository.scopeOf(id))
    private val status = KvStore(context, Stores.STATUS)

    /** [options]: the ones you set; the rest are the script's defaults. [before]: code to run first, such as a stand-in for the network. */
    private fun run(
        file: String,
        argline: String = "",
        event: Map<String, Any?>? = null,
        options: Map<String, String> = emptyMap(),
        before: String = ""
    ) {
        lines().forEach { logs.delete(it.id) }
        val entry = library.entries.single { it.file == file }
        val declared = ScriptMeta.options(library.code(entry)).associate { it.name to it.default }
        // Its @secret lines, none set yet, as after an install.
        val secrets = HostApi.Secrets(ScriptMeta.secrets(library.code(entry)), emptyMap())
        // Its @widget line, as a run has it. The widget isn't placed here, so widget.show checks and stores nothing.
        val host = HostApi(
            context,
            name,
            scriptId = id,
            notifyEnabled = false,
            options = declared + options,
            secrets = secrets,
            widget = ScriptMeta.widget(library.code(entry)),
            // Its @gives line, as a run has it: the names shader.give takes.
            gives = ScriptMeta.gives(library.code(entry)),
            // A run you started, as Kolahal queues a typed command, a tap or a page's button: not one
            // on a timer, an event or for the widgets page. Pages stay off, so page.show returns
            // false and the plugin writes to the log.
            interactive = event == null || event["name"] in setOf("action", PluginPages.EVENT),
        )
        val args = argline.split(' ').filter(String::isNotEmpty)
        // A test's stand-in for the network has http.get alone: http.cached asks that one, and keeps nothing.
        val cached = when {
            "http = {" !in before -> ""
            entry.lang == ScriptLang.JS -> "http.cached = async (url) => ({ ...(await http.get(url)), cached: false });\n"
            else -> "http.cached = function(url) local r = http.get(url); r.cached = false; return r end\n"
        }
        runBlocking {
            ScriptEngine.forLang(entry.lang)
                .run(before + cached + library.code(entry), name, host, 10_000, false, args, event)
        }
        host.flush()
    }

    private fun lines(): List<LogEntry> = logs.recent(limit = 200).filter { it.source == name }

    /** The one line logged: its title as shown, its body, and the color of all of its title (null: none, or mixed). */
    private fun only(): Triple<String, String?, StyledText.ColorRole?> = lines().single()
        .let { Triple(it.text.let(StyledText::plain), it.ctx.body, colorOf(it.text)) }

    private fun colorOf(text: String) =
        StyledText.lines(text).single().spans.map { it.color }.distinct().singleOrNull()

    /** [only], with its body as plain text: without a bar, which reads as nothing. */
    private fun plainOnly() =
        only().let { (title, body, color) -> Triple(title, body?.let(StyledText::plain), color) }

    @After
    fun tearDown() {
        lines().forEach { logs.delete(it.id) }
        store.all().keys.forEach { store.set(it, null) }
        status.set(name, null)
        ShaderValues.forget(context, name)
    }

    /** The widget counts to the nearest date: its label is "To 20 December", and its bar starts on the day it was saved. */
    @Test
    fun countdownsWidgetSaysToTheDay() {
        val today = LocalDate.now()
        val trip = today.plusDays(30)
        run("countdown.lua", "add $trip Trip", before = luaKeepsShown)
        val shown = shown() as Map<*, *>
        val day = trip.format(
            java.time.format.DateTimeFormatter.ofPattern(
                if (trip.year == today.year) "d MMMM" else "d MMMM yyyy",
                java.util.Locale.ENGLISH
            )
        )
        assertEquals("To $day", shown["label"])
        assertEquals("Trip", shown["title"])
        assertEquals(
            today.atStartOfDay(java.time.ZoneId.systemDefault()).toEpochSecond().toDouble(),
            shown["from"]
        )
    }

    @Test
    fun countdownSavesListsAndRemoves() {
        val today = LocalDate.now()
        run("countdown.lua")
        assertEquals(
            Triple(
                "No countdowns yet: countdown add 2026-12-25 Christmas",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )

        // A date as the script shows it, under the days: "25 Dec Friday", with the year when it isn't this one.
        fun shown(d: LocalDate) = d.format(
            java.time.format.DateTimeFormatter.ofPattern(
                if (d.year == today.year) "d MMM" else "d MMM yyyy",
                java.util.Locale.ENGLISH
            )
        ) +
                " " + d.format(
            java.time.format.DateTimeFormatter.ofPattern(
                "EEEE",
                java.util.Locale.ENGLISH
            )
        )

        val saved = "Saved · countdown lists them"
        // Its name is the title, colored by how near: this week's in the warning color, today's in
        // the good one, past ones muted. Under it, big numbers: the days, then the date.
        run("countdown.lua", "add ${today.plusDays(3)} Soon")
        assertEquals(
            Triple(
                "Soon",
                "3 Days to go · ${shown(today.plusDays(3))}\n$saved",
                StyledText.ColorRole.WARN
            ), plainOnly()
        )
        val big = StyledText.lines(lines().single().ctx.body!!).first().stats!!
        assertEquals(
            listOf("3", "Days to go"),
            big.first()
                .let { s -> listOf(s.value, s.label).map { p -> p.joinToString("") { it.text } } })
        assertEquals(StyledText.ColorRole.WARN, big.first().value.single().color)
        run("countdown.lua", "add $today Now")
        assertEquals(
            Triple("Now", "Today · ${shown(today)}\n$saved", StyledText.ColorRole.GOOD),
            plainOnly()
        )
        run("countdown.lua", "add ${today.minusDays(10)} Past")
        assertEquals(
            Triple(
                "Past",
                "10 Days ago · ${shown(today.minusDays(10))}\n$saved",
                StyledText.ColorRole.MUTED
            ), plainOnly()
        )
        run("countdown.lua", "add ${today.plusDays(30)} Trip")
        assertEquals(
            Triple("Trip", "30 Days to go · ${shown(today.plusDays(30))}\n$saved", null),
            plainOnly()
        )
        run("countdown.lua", today.plusDays(1).toString())
        assertEquals("1 Day to go · ${shown(today.plusDays(1))}", plainOnly().second)

        run("countdown.lua")
        // The next one in big numbers, then a table: the number `rm` takes, the countdown, its date and when it is.
        val list = lines().single()
        assertEquals("Countdowns", list.text)
        assertEquals(
            listOf(
                "Today Now · ${shown(today)}",
                "#\tCountdown\tDate\tWhen",
                "1\tPast\t${today.minusDays(10)}\t10 days ago",
                "2\tNow\t$today\ttoday",
                "3\tSoon\t${today.plusDays(3)}\tin 3 days",
                "4\tTrip\t${today.plusDays(30)}\tin 30 days",
            ),
            StyledText.plain(list.ctx.body!!).lines(),
        )
        // "When" is colored by how near it is, as a single countdown is; a past one is muted throughout.
        val rows = StyledText.lines(list.ctx.body!!).mapNotNull { it.row }
        assertEquals(
            listOf(StyledText.ColorRole.MUTED, StyledText.ColorRole.GOOD, StyledText.ColorRole.WARN, null),
            rows.drop(1).map { it.cells[3].spans.single().color },
        )
        assertEquals(StyledText.ColorRole.MUTED, rows[1].cells[1].spans.single().color)
        // The nearest one not past is its status line.
        assertEquals("Now: today", status.get(name))

        run("countdown.lua", "rm 1")
        val removed = lines().single()
        assertEquals("Removed Past", removed.shownText.lines().first())
        // The line has a body (the date), so it is a bold heading already: the label needs no bold of its own.
        assertEquals(
            listOf(null),
            StyledText.lines(removed.text).single().spans.map { it.styles.ifEmpty { null } })
        run("countdown.lua", "rm 9")
        assertEquals(
            Triple("No countdown #9: countdown lists them", null, StyledText.ColorRole.MUTED),
            only()
        )
        run("countdown.lua", "add someday Trip")
        assertEquals(
            Triple(
                "Usage: countdown YYYY-MM-DD | add [yearly] YYYY-MM-DD label | rm N",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )

        // A date on its own is counted, not saved.
        run("countdown.lua", "${today.plusDays(5)}")
        assertEquals(
            Triple(
                "${today.plusDays(5)}",
                "5 Days to go · ${shown(today.plusDays(5))}",
                StyledText.ColorRole.WARN
            ), plainOnly()
        )
        // Not saved: the list still has the three left.
        run("countdown.lua")
        assertEquals(
            3,
            StyledText.lines(lines().single().ctx.body!!).count { it.row?.header == false })
    }

    /** 5 November comes before the 20th, and is the nearest, however it was typed. */
    @Test
    fun countdownSortsByTheDayNotTheText() {
        val year = LocalDate.now().year + 1
        run("countdown.lua", "add $year-11-20 Later")
        run("countdown.lua", "add $year-11-5 Sooner")
        run("countdown.lua")
        // The table's rows, after the big numbers and the header.
        assertEquals(
            listOf("1\tSooner", "2\tLater"),
            StyledText.plain(lines().single().ctx.body!!).lines()
                .filter { '\t' in it && it.first().isDigit() }
                .map { it.split('\t').take(2).joinToString("\t") })
        assertEquals(true, status.get(name).orEmpty().contains("Sooner"))
    }

    /**
     * A birthday or an anniversary comes every year: it counts to its next day, never into the past,
     * and says which one it is (25th). A date without a year comes every year too.
     */
    @Test
    fun countdownYearlyCountsToTheNextOne() {
        val today = LocalDate.now()
        fun next(d: LocalDate) =
            d.withYear(today.year).let { if (it < today) d.withYear(today.year + 1) else it }

        fun days(d: LocalDate) = java.time.temporal.ChronoUnit.DAYS.between(today, next(d))
        fun every(d: LocalDate) = "every ${d.dayOfMonth} " + d.format(
            java.time.format.DateTimeFormatter.ofPattern(
                "MMM",
                java.util.Locale.ENGLISH
            )
        )

        val yearly = "Saved · every year · countdown lists them"

        val wedding = today.plusDays(10).minusYears(25)
        run("countdown.lua", "add yearly $wedding Wedding")
        val (title, body) = plainOnly()
        assertEquals("Wedding · ${next(wedding).year - wedding.year}th", title)
        assertTrue(body, body!!.startsWith("${days(wedding)} Days to go") && body.endsWith(yearly))

        // Its day has passed this year: next year's, the 31st.
        val birthday = today.minusDays(3).minusYears(30)
        run("countdown.lua", "add yearly $birthday Asha")
        assertEquals("Asha · 31st", plainOnly().first)
        assertTrue(
            plainOnly().second,
            plainOnly().second!!.startsWith("${days(birthday)} Days to go")
        )

        // No year: every year, with no count.
        val party = today.plusDays(2)
        run(
            "countdown.lua",
            "add ${party.format(java.time.format.DateTimeFormatter.ofPattern("MM-dd"))} Party"
        )
        assertEquals(
            Triple(
                "Party",
                "2 Days to go · ${party.dayOfMonth} ${
                    party.format(
                        java.time.format.DateTimeFormatter.ofPattern(
                            "MMM EEEE",
                            java.util.Locale.ENGLISH
                        )
                    )
                }\n$yearly",
                StyledText.ColorRole.WARN
            ), plainOnly()
        )

        // Listed by when each comes next, with "every" and the day as the date.
        run("countdown.lua")
        assertEquals(
            listOf(
                "1\tParty\t${every(party)}\tin 2 days",
                "2\tWedding · 25th\t${every(wedding)}\tin ${days(wedding)} days",
                "3\tAsha · 31st\t${every(birthday)}\tin ${days(birthday)} days",
            ),
            StyledText.plain(lines().single().ctx.body!!).lines()
                .filter { '\t' in it && it.first().isDigit() },
        )
        assertEquals("Party: in 2 days", status.get(name))
        run("countdown.lua", "rm 1")
        assertEquals("Removed Party", lines().single().shownText.lines().first())

        // A one-time date over a year ago says how to have it every year.
        val old = today.minusYears(5)
        run("countdown.lua", "add $old Met")
        assertTrue(
            plainOnly().second,
            plainOnly().second!!.endsWith("Every year instead: countdown add yearly $old Met")
        )
    }

    /**
     * Two countdowns on one day: the page's Remove on one of their rows removes that one. The page
     * shows the list as its run saved it, and the next run sorts it again: both keep one order.
     */
    @Test
    fun countdownPageRemovesTheRowItShows() {
        val today = LocalDate.now()
        run("countdown.lua", "add ${today.plusDays(1)} Alpha")
        run("countdown.lua", "add ${today.plusDays(5)} Flight")
        run("countdown.lua", "add ${today.plusDays(5)} Birthday")
        // The fourth is added on the page, which then shows the list in the order that run saved.
        run("countdown.lua", "add ${today.plusDays(10)} Delta", event = onPage, before = luaKeepsPage)
        val rows = (pageCards()[0] as Map<*, *>)["items"] as List<*>
        val birthday = rows.map { it as Map<*, *> }.single { it["title"] == "Birthday" }
        val remove = (birthday["menu"] as List<*>).single() as Map<*, *>
        run("countdown.lua", remove["args"] as String, event = onPage)

        run("countdown.lua")
        assertEquals(
            listOf("Alpha", "Flight", "Delta"),
            StyledText.plain(lines().single().ctx.body!!).lines()
                .filter { '\t' in it && it.first().isDigit() }
                .map { it.split('\t')[1] })
    }

    /** A page opened before the list changed: Remove on its row still removes that countdown, and only once. */
    @Test
    fun countdownRemoveOnAnOldPageFindsItsRow() {
        val today = LocalDate.now()
        // Saved without ids, as up to 1.6.
        store.set(
            "items",
            Json.stringify(listOf("Alpha", "Birthday", "Delta").mapIndexed { i, label ->
                mapOf("date" to today.plusDays(i + 1L).toString(), "label" to label)
            })
        )
        run("countdown.lua", "list", event = onPage, before = luaKeepsPage)
        val rows = (pageCards()[0] as Map<*, *>)["items"] as List<*>
        val birthday = rows.map { it as Map<*, *> }.single { it["title"] == "Birthday" }
        val remove = (birthday["menu"] as List<*>).single() as Map<*, *>
        run("countdown.lua", "rm 1")
        assertEquals("Removed Alpha", lines().single().shownText.lines().first())
        repeat(2) { run("countdown.lua", remove["args"] as String, event = onPage) }
        assertEquals(
            listOf("Delta"),
            (Json.parse(store.get("items")!!) as List<*>).map { (it as Map<*, *>)["label"] }
        )
    }

    /** Fifteen countdowns: the page lists every one in one list, the nearest first, and says which comes next. */
    @Test
    fun countdownPageListsEveryCountdown() {
        val today = LocalDate.now()
        store.set(
            "items",
            Json.stringify((1..15).map { mapOf("date" to today.plusDays(it.toLong()).toString(), "label" to "Day $it") })
        )
        run("countdown.lua", "list", event = onPage, before = luaKeepsPage)
        val page = Json.parse(store.get("_page")!!) as Map<*, *>
        val cards = pageCards()
        assertEquals(listOf("list"), cards.map { it["kind"] })
        assertEquals(listOf("Coming", "15"), listOf(cards[0]["title"], cards[0]["badge"]))
        assertEquals((1..15).map { "Day $it" }, (cards[0]["items"] as List<*>).map { (it as Map<*, *>)["title"] })
        assertEquals("Next: Day 1, tomorrow", page["subtitle"])
    }

    /** The nightly timer sets the status line and fills the widget, and writes nothing to the log. */
    @Test
    fun countdownLogsNothingOnItsTimer() {
        run("countdown.lua", event = at("00:05"))
        assertEquals(emptyList<LogEntry>(), lines())
        run("countdown.lua", "add ${LocalDate.now().plusDays(3)} Soon")
        run("countdown.lua", event = at("00:05"))
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals("Soon: in 3 days", status.get(name))
    }

    /** The event of a run that a tap on a plugin's page starts. */
    private val onPage = PluginPages.event(null)

    /**
     * Code to run first: it keeps what the plugin hands to `page.show` in its store, as JSON, and
     * passes it on. Pages are off here, so `page.show` checks the page and returns false.
     */
    private val luaKeepsPage =
        "do local show = page.show; page = { show = function(d) store.set('_page', json.encode(d)); return show(d) end } end\n"

    /** A network that answers with [body], and a notify that says so in the log. */
    private fun standIns(body: String) =
        "const http = { get: async () => ({ ok: true, status: 200, body: ${
            com.mtwabpin.kolahal.script.Json.stringify(
                body
            )
        } }) };\n" +
                "const notify = (title) => log('notified ' + title);\n"

    /** [standIns] for a Lua script: a network that answers with [body], and a notify that says so in the log. */
    private fun luaStandIns(body: String) =
        "http = { get = function() return { ok = true, status = 200, body = [==[$body]==] } end }\n" +
                "notify = function(title) log('notified ' .. title) end\n"

    /**
     * Code to run first: it keeps what the script hands to `widget.show` in the script's store, as
     * JSON, and passes it on. The widget isn't placed here, so `widget.show` checks the description
     * with the real parser and stores nothing: a field it refuses ends the run with an error.
     */
    private val jsKeepsShown =
        "const widget = { show: (d) => { store.set('_shown', JSON.stringify(d)); return globalThis.widget.show(d); } };\n"

    /** [jsKeepsShown] for a Lua script. */
    private val luaKeepsShown =
        "do local show = widget.show; widget = { show = function(d) store.set('_shown', json.encode(d)); return show(d) end } end\n"

    /**
     * [jsKeepsShown] for `page.show`. Pages are off here, so `page.show` checks the page with the
     * real parser and returns false, and the plugin goes on to write to the log.
     */
    private val jsKeepsPage =
        "const page = { show: (p) => { store.set('_page', JSON.stringify(p)); return globalThis.page.show(p); } };\n"

    /** The cards the last run handed to `page.show`. They are forgotten once read. */
    private fun pageCards(): List<Map<*, *>> {
        val page = Json.parse(store.get("_page")!!) as Map<*, *>
        store.set("_page", null)
        return (page["cards"] as List<*>).map { it as Map<*, *> }
    }

    /** What the last run handed to `widget.show`, with every number as a double. Null when it handed nothing. It is forgotten once read. */
    private fun shown(): Any? = store.get("_shown")?.let {
        store.set("_shown", null)
        doubles(Json.parse(it))
    }

    private fun doubles(v: Any?): Any? = when (v) {
        is Map<*, *> -> v.mapValues { doubles(it.value) }
        is List<*> -> v.map(::doubles)
        is Number -> v.toDouble()
        else -> v
    }

    /** The event of a run that the widgets page asks for. */
    private val forWidget = mapOf("name" to "widget")

    /**
     * Lobsters: each new story once, with its tags, score and a link to its comments; a text post's
     * line opens its discussion; a story under the score option waits.
     */
    @Test
    fun lobstersShowsEachNewStoryOnce() {
        val body = """[
            {"short_id":"aaa","title":"A story","url":"https://a.example/x","score":28,"comment_count":37,"tags":["security","rust","web"],"comments_url":"https://lobste.rs/s/aaa/a_story","short_id_url":"https://lobste.rs/s/aaa"},
            {"short_id":"bbb","title":"Ask: tools","url":"","score":61,"comment_count":1,"tags":["ask"],"comments_url":"https://lobste.rs/s/bbb/ask","short_id_url":"https://lobste.rs/s/bbb"},
            {"short_id":"ccc","title":"Too new","url":"https://c.example","score":2,"comment_count":0,"tags":[],"comments_url":"https://lobste.rs/s/ccc/new","short_id_url":"https://lobste.rs/s/ccc"}
        ]"""
        run("lobsters.lua", before = luaStandIns(body))
        val (story, ask, notified) = lines()
        assertEquals(
            "A story security rust · 28 points · 37 comments",
            StyledText.plain(story.text)
        )
        assertEquals("https://a.example/x", story.ctx.url)
        assertEquals(
            listOf("37 comments" to "https://lobste.rs/s/aaa/a_story"),
            StyledText.linkTexts(story.text)
        )
        assertEquals(
            listOf("security", "rust"),
            StyledText.lines(story.text).single().spans.filter { StyledText.Style.TAG in it.styles }
                .map { it.text })
        assertEquals("Ask: tools ask · 61 points · 1 comment", StyledText.plain(ask.text))
        assertEquals("https://lobste.rs/s/bbb/ask", ask.ctx.url)
        assertEquals(emptyList<Pair<String, String>>(), StyledText.linkTexts(ask.text))
        assertEquals("notified Lobsters", notified.text)
        assertEquals(3, lines().size)
        // The same front page again: nothing new.
        run("lobsters.lua", before = luaStandIns(body))
        assertEquals(emptyList<LogEntry>(), lines())
        // The waiting one, once it has the score.
        run("lobsters.lua", before = luaStandIns(body.replace("\"score\":2,", "\"score\":9,")))
        assertEquals(
            listOf("Too new · 9 points · 0 comments", "notified Lobsters"),
            lines().map { StyledText.plain(it.text) })
    }

    /** Weather: the place as the title, then big numbers; a run with no arguments keeps "Tokyo: ☀️ 25°C" as its status line. */
    @Test
    fun weatherShowsBigNumbers() {
        val answer = "Tokyo|☀️ |Sunny|+25°C|36%|←9km/h|3"
        run("weather.lua", "Tokyo", before = luaStandIns(answer))
        val e = lines().single()
        assertEquals("Tokyo", e.text)
        val stats = StyledText.lines(e.ctx.body!!).single().stats!!
        assertEquals(
            listOf("25°C", "36%", "← 9 km/h", "3"),
            stats.map { s -> s.value.joinToString("") { it.text } })
        assertEquals(
            listOf("☀️ Sunny", "Humidity", "Wind", "UV"),
            stats.map { s -> s.label.joinToString("") { it.text } })
        assertNull(status.get(name))
        run("weather.lua", before = luaStandIns(answer.replace("+25", "-3")))
        assertEquals("Tokyo: ☀️ -3°C", status.get(name))
        // On its timer it sets the status line and logs nothing.
        run("weather.lua", event = onTimer, before = luaStandIns(answer))
        assertEquals("Tokyo: ☀️ 25°C", status.get(name))
        assertEquals(emptyList<LogEntry>(), lines())
        // Not the line it expects: a failure that says so.
        run("weather.lua", "Tokyo", before = luaStandIns("Tokyo: ☀️ +25°C"))
        assertEquals("No weather", only().first)
    }

    /**
     * A second weather widget with a city of its own fills its card only: the status line and the
     * values for shaders stay the script's own city's.
     */
    @Test
    fun weatherSecondWidgetKeepsToItsCard() {
        run("weather.lua", options = mapOf("city" to "Tokyo"), before = luaStandIns("Tokyo|☀️ |Sunny|+12°C|40%|←9km/h|3"))
        assertEquals("Tokyo: ☀️ 12°C", status.get(name))
        val values = KvStore(context, Stores.SHADER_VALUES).get(name)
        run(
            "weather.lua",
            event = forWidget + ("instance" to "2"),
            options = mapOf("city" to "Paris"),
            before = luaStandIns("Paris|🌦 |Light rain|+6°C|80%|↙12km/h|1") + luaKeepsShown
        )
        assertEquals("Paris", (shown() as Map<*, *>)["title"])
        assertEquals("Tokyo: ☀️ 12°C", status.get(name))
        assertEquals(values, KvStore(context, Stores.SHADER_VALUES).get(name))
    }

    /** The big numbers of a line's body: each value with its label, as they read. */
    private fun bigNumbers(body: String) =
        StyledText.lines(body).first { it.stats != null }.stats!!.map { s ->
            s.value.joinToString("") { it.text } to s.label.joinToString("") { it.text }
        }

    /** The command template, in Lua and in JavaScript: the same lines from the same words. */
    @Test
    fun theCommandTemplatesSayHello() {
        for (file in listOf("template-command.lua", "template-command-js.js")) {
            run(file, "Ada Lovelace")
            val titles = lines().map { StyledText.plain(it.text) }
            assertEquals(file, "Hello, Ada Lovelace!", titles.first())
            assertEquals(file, "You gave 2 words", lines().first().ctx.body?.let(StyledText::plain))
            // The returned "It's 10:42" is the run's result: this test runs the code, without logging it.
            assertEquals("$file: $titles", "The plugins guide", titles.last())
        }
    }

    /** The event template, in Lua and in JavaScript: plugged in at 40%, unplugged at 75%, it says what the charge added. */
    @Test
    fun theEventTemplatesSayWhatAChargeAdded() {
        for (file in listOf("template-event.lua", "template-event-js.js")) {
            run(file, event = mapOf("name" to "charger", "level" to 40, "plug" to "usb"))
            assertEquals(file, "Charging from 40%", status.get(name))
            run(file, event = mapOf("name" to "unplug", "level" to 75))
            val (title, body, _) = plainOnly()
            assertEquals(file, "Charged +35%", title)
            assertEquals(file, "40% → 75% in 0m", body)
        }
    }

    /**
     * The logging template, in Lua and in JavaScript: every part logs its line, from 1 to 21 (the result),
     * with the table, the bars and the big numbers as rich bodies, and the line that line.set changed.
     */
    @Test
    fun theLogsTemplatesShowEveryKindOfLine() {
        for (file in listOf("template-logs.lua", "template-logs-js.js")) {
            run(file)
            val shown = lines()
            val titles = shown.map { StyledText.plain(it.text) }
            for (n in 1..19) assertTrue(
                "$file: part $n in $titles",
                titles.any { it.startsWith("$n · ") })
            assertTrue("$file: $titles", "19 · Done: line.set changed this line in place" in titles)
            assertTrue(
                "$file: $titles",
                titles.none { it.startsWith("19 · Working") || it.startsWith("19 · Step") })
            fun body(title: String) =
                StyledText.lines(shown.first { StyledText.plain(it.text) == title }.ctx.body!!)
            assertTrue(file, body("11 · A table").isNotEmpty())
            assertTrue(file, body("13 · Big numbers").any { it.stats != null })
            assertEquals(
                file,
                "https://imgs.xkcd.com/comics/exploits_of_a_mom.png",
                shown.first { StyledText.plain(it.text) == "14 · A picture" }.ctx.values["image"]
            )
        }
    }

    /**
     * The widget template, in Lua and in JavaScript: for the widgets page, a card with the project's
     * stars, forks and open issues, and a tap that opens it, and no line in the log. Run by hand,
     * the numbers as a line, and where to place the card. A failure is a line by hand, an error for
     * the widget.
     */
    @Test
    fun theWidgetTemplatesShowAProjectsStars() {
        val answer =
            """{"name":"kolahal","full_name":"mtwabpin/kolahal","stargazers_count":1234,"forks_count":56,"open_issues_count":7,"html_url":"https://github.com/mtwabpin/kolahal"}"""
        val missing = mapOf(
            "template-widget.lua" to "http = { get = function() return { ok = false, status = 404, body = '' } end }\n",
            "template-widget-js.js" to "const http = { get: async () => ({ ok: false, status: 404, body: '' }) };\n",
        )
        for (file in listOf("template-widget.lua", "template-widget-js.js")) {
            val lua = file.endsWith(".lua")
            val net = if (lua) luaStandIns(answer) else standIns(answer)
            val keeps = if (lua) luaKeepsShown else jsKeepsShown
            run(file, event = forWidget, before = net + keeps)
            assertEquals(file, emptyList<LogEntry>(), lines())
            assertEquals(
                file,
                mapOf(
                    "title" to "kolahal", "icon" to "star", "value" to 1234.0, "label" to "Stars",
                    "more" to listOf(
                        mapOf("value" to 56.0, "label" to "forks"),
                        mapOf("value" to 7.0, "label" to "open issues")
                    ),
                    "tap" to mapOf(
                        "url" to "https://github.com/mtwabpin/kolahal",
                        "label" to "Open the project"
                    ),
                ),
                shown(),
            )

            // By hand: the numbers, then where the card is, as the widget isn't placed here.
            run(file, before = net + keeps)
            val (numbers, hint) = lines()
            assertEquals(file, "mtwabpin/kolahal", numbers.text)
            assertEquals(
                file,
                listOf("1234" to "Stars", "56" to "Forks", "7" to "Open issues"),
                bigNumbers(numbers.ctx.body!!)
            )
            assertEquals(file, "https://github.com/mtwabpin/kolahal", numbers.ctx.url)
            assertTrue(
                file,
                StyledText.plain(hint.text).startsWith("To see the card: run widget add")
            )
            shown()

            // A project that isn't there, and a repo option that is no owner/name.
            run(file, options = mapOf("repo" to "nobody/nothing"), before = missing.getValue(file))
            assertEquals(
                file,
                Triple("No numbers", "nobody/nothing is no GitHub project", StyledText.ColorRole.BAD),
                plainOnly()
            )
            run(file, options = mapOf("repo" to "kolahal"))
            assertTrue(file, plainOnly().second!!.startsWith("Set its repo option to owner/name"))
            val failed = runCatching {
                run(
                    file,
                    event = forWidget,
                    options = mapOf("repo" to "nobody/nothing"),
                    before = missing.getValue(file)
                )
            }
            assertTrue("$file: $failed", failed.isFailure || lines().isEmpty())
        }
    }

    /**
     * The checklist template, in Lua and in JavaScript: a row with an empty checkbox for each thing;
     * a tap ticks a row and takes the tick away again; all ticked is the good color. A new day,
     * and each further widget, starts with no ticks. Run by hand, it logs the list.
     */
    @Test
    fun theChecklistTemplatesTickARowOnATap() {
        val today = LocalDate.now().toString()
        fun row(title: String, n: Int, done: Boolean) =
            mapOf("title" to title, "done" to done, "tap" to mapOf("args" to "tick $n"))

        fun card(title: String, vararg done: Boolean, color: String? = null) = listOfNotNull(
            "title" to title, "icon" to "check", color?.let { "color" to it },
            "items" to listOf("Water the plants", "Vitamins", "A walk").mapIndexed { i, t ->
                row(
                    t,
                    i + 1,
                    done[i]
                )
            },
            "empty" to "Set its items option",
        ).toMap()

        val tap = mapOf("name" to "action", "widget" to true)
        for (file in listOf("template-widget-list.lua", "template-widget-list-js.js")) {
            store.all().keys.forEach { store.set(it, null) }
            val keeps = if (file.endsWith(".lua")) luaKeepsShown else jsKeepsShown
            run(file, event = forWidget, before = keeps)
            assertEquals(file, emptyList<LogEntry>(), lines())
            assertEquals(file, card("Today · 0 of 3", false, false, false), shown())

            // A tap ticks its row, keeps it for today, and logs nothing.
            run(file, "tick 2", event = tap, before = keeps)
            assertEquals(file, emptyList<LogEntry>(), lines())
            assertEquals(file, card("Today · 1 of 3", false, true, false), shown())
            assertEquals(
                file,
                listOf(today, "Vitamins"),
                listOf(store.get("day"), store.get("ticked"))
            )
            run(file, "tick 1", event = tap, before = keeps)
            run(file, "tick 3", event = tap, before = keeps)
            assertEquals(file, card("Today · 3 of 3", true, true, true, color = "good"), shown())
            // A second tap takes the tick away. A row that isn't there changes nothing.
            run(file, "tick 2", event = tap, before = keeps)
            assertEquals(file, card("Today · 2 of 3", true, false, true), shown())
            run(file, "tick 9", event = tap, before = keeps)
            assertEquals(file, card("Today · 2 of 3", true, false, true), shown())

            // By hand: the list, then where the card is.
            run(file, before = keeps)
            val (list, hint) = lines()
            assertEquals(file, "Today · 2 of 3", list.text)
            assertEquals(file, "✓ Water the plants\n· Vitamins\n✓ A walk", list.ctx.body)
            assertTrue(file, StyledText.plain(hint.text).startsWith("To see the card"))
            shown()

            // A further widget keeps its own ticks.
            run(file, "tick 3", event = tap + ("instance" to "2"), before = keeps)
            assertEquals(file, card("Today · 1 of 3", false, false, true), shown())
            assertEquals(
                file,
                listOf("A walk", "Water the plants\nA walk"),
                listOf(store.get("ticked2"), store.get("ticked"))
            )

            // Yesterday's ticks don't count on a new day.
            store.set("day", "2000-01-01")
            run(file, event = mapOf("name" to "at", "time" to "00:01"), before = keeps)
            assertEquals(file, card("Today · 0 of 3", false, false, false), shown())

            // Its own things, from the items option.
            run(
                file,
                event = forWidget,
                options = mapOf("items" to " Read ,, Write "),
                before = keeps
            )
            assertEquals(
                file,
                listOf(row("Read", 1, false), row("Write", 2, false)),
                (shown() as Map<*, *>)["items"]
            )
        }
    }

    /**
     * Wiktionary: the word in your language, then one line per meaning, its sub-meanings apart and an
     * example under it; with no entry in your language, the languages that have one.
     */
    @Test
    fun wiktionaryShowsMeaningsInYourLanguage() {
        val answer =
            """{"other":[{"partOfSpeech":"Noun","language":"Alemannic German","definitions":[{"definition":"dog"}]}],""" +
                    """"de":[{"partOfSpeech":"Noun","language":"German","definitions":[{"definition":"<a href=\"/wiki/dog\">dog</a>, hound"},""" +
                    """{"definition":"scoundrel","parsedExamples":[{"example":"ein gemeiner <b>Hund</b>","translation":"a mean dog"}]}]}],""" +
                    """"en":[{"partOfSpeech":"Verb","language":"English","definitions":[{"definition":"To move swiftly.\n<ol><li>To move forward quickly","examples":["Run!"]}]}]}"""
        run("wiktionary.js", "Hund", options = mapOf("lang" to "German"), before = standIns(answer))
        assertEquals(
            listOf(
                "Hund  German",
                "noun  dog, hound",
                "noun  scoundrel",
                "2 more languages on Wiktionary"
            ), lines().map { StyledText.plain(it.text) })
        assertEquals(
            "“ein gemeiner Hund” (a mean dog)",
            lines()[2].ctx.body?.let(StyledText::plain)
        )
        assertEquals("https://en.wiktionary.org/wiki/Hund#German", lines()[2].ctx.url)
        assertEquals("https://en.wiktionary.org/wiki/Hund", lines().last().ctx.url)

        run(
            "wiktionary.js",
            "Hund",
            options = mapOf("lang" to "English"),
            before = standIns(answer)
        )
        assertEquals("verb  To move swiftly.", StyledText.plain(lines()[1].text))
        assertEquals(null, lines()[1].ctx.body)

        run("wiktionary.js", "Hund", options = mapOf("lang" to "Hindi"), before = standIns(answer))
        val shown = lines().map { StyledText.plain(it.text) }
        assertEquals("No Hindi entry for 'Hund'. Other languages:", shown.first())
        // The languages with a code come before "other": German before Alemannic German.
        assertEquals(
            listOf("Hund  German", "Hund  English", "Hund  Alemannic German"),
            shown.filter { it.startsWith("Hund") })
    }

    /** One coin: its name, then its price large and the day's change in its color. */
    @Test
    fun cryptoOneCoinShowsBigNumbers() {
        run(
            "crypto.js",
            "bitcoin",
            before = standIns("""{"bitcoin":{"usd":67120.4,"usd_24h_change":-1.234}}""")
        )
        val e = lines().single()
        assertEquals("Bitcoin", e.text)
        assertEquals(
            listOf("67,120.40" to "BTC in USD", "▼ 1.2%" to "24 hours"),
            bigNumbers(e.ctx.body!!)
        )
        assertEquals(
            StyledText.ColorRole.BAD,
            StyledText.lines(e.ctx.body!!).first().stats!![1].value.single().color
        )
        assertEquals("https://www.coingecko.com/en/coins/bitcoin", e.ctx.url)
    }

    /** The event of a run on the script's timer. */
    private val onTimer = mapOf("name" to ScriptScheduler.EVERY)

    /**
     * crypto on its timer logs nothing, a failure included: its status line has the prices. Typed,
     * it logs them.
     */
    @Test
    fun cryptoLogsNothingOnItsTimer() {
        val body = """{"bitcoin":{"usd":67120.4,"usd_24h_change":-1.234},"ethereum":{"usd":3100.5,"usd_24h_change":0.4}}"""
        run("crypto.js", event = onTimer, before = standIns(body))
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals("BTC 67.1k ▼ 1.2% · ETH 3.1k ▲ 0.4%", status.get(name))
        val offline = "const http = { get: async () => { throw new Error('offline'); } };\n"
        run("crypto.js", event = onTimer, before = offline)
        assertEquals(emptyList<LogEntry>(), lines())
        run("crypto.js", before = standIns(body))
        assertEquals("Prices in USD", lines().single().text)
        run("crypto.js", before = offline)
        assertEquals("No prices", only().first)
    }

    /** crypto's page before it has kept two readings: the coins alone, and the list's last line says why once, with no chart. */
    @Test
    fun cryptoPageWithoutReadingsSaysWhyOnce() {
        val body = """{"bitcoin":{"usd":67120.4,"usd_24h_change":-1.234},"ethereum":{"usd":3100.5,"usd_24h_change":0.4}}"""
        run("crypto.js", "coins", event = mapOf("name" to "action"), before = standIns(body) + jsKeepsPage)
        val cards = pageCards()
        assertEquals(listOf("list"), cards.map { it["kind"] })
        assertEquals("Not enough readings yet: one comes each 30 minutes", cards[0]["footer"])
    }

    /**
     * Headlines' page with an item whose date Kolahal can't read as a time, "Thursday, 10 December":
     * the plugin reads the day itself and puts it at the row's end, as an age is, not under the title.
     */
    @Test
    fun headlinesDateWithoutAYearIsTheRowsDay() {
        val feed = "const rss = { parse: () => ({ title: 'News', items: [{ title: 'A story', date: 'Thursday, 10 December', time: null }] }) };\n"
        run("headlines.js", "items", event = mapOf("name" to "action"), before = standIns("<rss/>") + feed + jsKeepsPage)
        val row = (pageCards().single { it["kind"] == "list" }["items"] as List<*>).single() as Map<*, *>
        assertNull(row["detail"])
        // Its day, "Thu 10 Dec", or how long ago it was where the engine reads the date itself.
        assertNotNull(row["trailing"])
    }

    /**
     * crypto with twenty coins in its option: the card's tap opens the page with "coins" alone,
     * which reads the same option, so the card stays within a tap's 200 characters. The tap is the
     * one way in: the card has no menu.
     */
    @Test
    fun cryptoManyCoinsFillTheCard() {
        val ids = (1..20).map { "coin-number-$it" }
        val body = ids.joinToString(",", "{", "}") { "\"$it\":{\"usd\":1.5,\"usd_24h_change\":0.5}" }
        run(
            "crypto.js",
            event = forWidget,
            options = mapOf("coins" to ids.joinToString(" ")),
            before = standIns(body) + jsKeepsShown,
        )
        val card = shown() as Map<*, *>
        assertEquals(mapOf("args" to "coins", "page" to "plugin", "label" to "Open charts"), card["tap"])
        assertNull(card["menu"])
        // A coin's row: its price at the end, the day's change under it in words.
        val first = (card["items"] as List<*>)[0] as Map<*, *>
        assertEquals(listOf("1.50", "+0.5%"), listOf(first["trailing"], StyledText.plain(first["detail"] as String)))
    }

    /**
     * ip, typed, logs the address. On its timer it logs and notifies only when the address changed,
     * and says nothing on its first run or when there is no network.
     */
    @Test
    fun ipLogsOnItsTimerOnlyWhenTheAddressChanges() {
        fun answer(ip: String) = luaStandIns("""{"ip":"$ip"}""")
        val offline = "http = { get = function() error('offline') end }\n"
        run("ip.lua", event = onTimer, before = answer("203.0.113.1"))
        assertEquals(emptyList<LogEntry>(), lines())
        run("ip.lua", event = onTimer, before = answer("203.0.113.1"))
        assertEquals(emptyList<LogEntry>(), lines())
        run("ip.lua", before = answer("203.0.113.1"))
        assertEquals("203.0.113.1", lines().single().text)
        run("ip.lua", event = onTimer, before = answer("203.0.113.2"))
        assertEquals(
            setOf("notified Public IP changed", "IP changed"),
            lines().map { StyledText.plain(it.text) }.toSet()
        )
        run("ip.lua", event = onTimer, before = offline)
        assertEquals(emptyList<LogEntry>(), lines())
        run("ip.lua", before = offline)
        assertEquals("No IP address", only().first)
    }

    /** One currency: the value large, then the rate; the line copies the value. */
    @Test
    fun exchangeOneCurrencyShowsBigNumbers() {
        run(
            "exchange.js",
            "100 usd inr",
            before = standIns("""{"result":"success","rates":{"INR":83.42,"USD":1}}""")
        )
        val e = lines().single()
        assertEquals("100 USD", e.text)
        assertEquals(
            listOf("8,342.00" to "INR", "83.420" to "1 USD in INR"),
            bigNumbers(e.ctx.body!!)
        )
        assertEquals("8342.00", e.ctx.copy)
    }

    /** An amount with a decimal comma, and with commas or points between the thousands. */
    @Test
    fun exchangeReadsADecimalComma() {
        for ((typed, amount) in listOf(
            "12,50" to "12.500", "0,5" to "0.50000", "0,500" to "0.50000", "1.250,50" to "1,250.50",
            "1,250" to "1,250", "1,250.50" to "1,250.50", "12.5" to "12.500",
        )) {
            run("exchange.js", "$typed eur usd", before = standIns("""{"result":"success","rates":{"USD":1,"EUR":1}}"""))
            assertEquals(typed, "$amount EUR", lines().single().text)
        }
    }

    /**
     * Exchange's widget: one unit of its from option in each of its to options. A run for the
     * widget logs nothing. A run with arguments leaves the widget alone.
     */
    @Test
    fun exchangeFillsItsWidgetWithItsOwnCurrencies() {
        val rates =
            standIns("""{"result":"success","rates":{"USD":1,"EUR":0.92,"GBP":0.79,"INR":83.42,"JPY":149.5}}""") + jsKeepsShown

        fun row(code: String, rate: String) = mapOf("title" to code, "trailing" to rate)
        fun card(title: String, vararg rows: Map<String, String>) = mapOf(
            "title" to title, "icon" to "money", "items" to rows.toList(), "empty" to "No rates",
            "tap" to mapOf("args" to "rates", "page" to "plugin", "label" to "Show the rates"), "staleAfter" to 43_200.0,
        )
        run("exchange.js", event = forWidget, before = rates)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(
            card(
                "1 USD",
                row("EUR", "0.92000"),
                row("GBP", "0.79000"),
                row("INR", "83.420"),
                row("JPY", "149.50")
            ), shown()
        )
        // It sets no status line: a rate that changes once a day says little at the top of home.
        assertNull(status.get(name))

        // Its options pick the currencies. One that isn't known is left out, and doesn't stop the run.
        run(
            "exchange.js",
            event = forWidget,
            options = mapOf("from" to "usd", "to" to "inr, xxx"),
            before = rates
        )
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(card("1 USD", row("INR", "83.420")), shown())

        // On its timer it fills the widget and logs nothing, an unknown currency included.
        run("exchange.js", event = onTimer, options = mapOf("to" to "inr, xxx"), before = rates)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(card("1 USD", row("INR", "83.420")), shown())

        // Typed, and after a tap on the card, it fills the widget and logs the table too.
        run("exchange.js", before = rates)
        assertEquals("1 USD", lines().single().text)
        assertEquals(4, (shown() as Map<*, *>)["items"].let { it as List<*> }.size)

        // With arguments it converts, and the card keeps what it has.
        run("exchange.js", "100 usd inr", before = rates)
        assertEquals("100 USD", lines().single().text)
        assertNull(shown())
        run("exchange.js", "50", before = rates)
        assertNull(shown())
    }

    /**
     * Forecast's widget: a row a day by its short name, with its sky, its low and high, and its
     * range for the bar. A run for the widget logs nothing; a typed one logs the days and fills the
     * widget too. Its widget's description passes the real parser, ranges and all.
     */
    @Test
    fun forecastFillsItsWidgetWithRanges() {
        val geo =
            """{"results":[{"name":"Tokyo","country_code":"JP","latitude":35.7,"longitude":139.7}]}"""
        // Friday 20 November 2026 and the two days after it.
        val days =
            """{"daily":{"time":["2026-11-20","2026-11-21","2026-11-22"],"weather_code":[0,61,95],
            "temperature_2m_max":[30.6,28.2,26.4],"temperature_2m_min":[18.2,17.4,-1.4],"precipitation_probability_max":[0,70,90]}}"""
        val before =
            "const http = { get: async (url) => ({ ok: true, status: 200, body: url.includes('geocoding') ? " +
                    "${Json.stringify(geo)} : ${
                        Json.stringify(
                            days.replace(
                                "\n",
                                ""
                            )
                        )
                    } }) };\n" + jsKeepsShown

        fun day(title: String, icon: String, detail: String, low: Int, high: Int) = mapOf(
            "title" to title, "icon" to icon, "detail" to detail, "trailing" to "${if (low < 0) "−${-low}" else "$low"}–$high°",
            "range" to mapOf("low" to low.toDouble(), "high" to high.toDouble()),
        )

        val card = mapOf(
            "title" to "Tokyo, JP", "icon" to "sun",
            "items" to listOf(
                day("Fri", "sun", "Clear", 18, 31),
                day("Sat", "rain", "Rain", 17, 28),
                day("Sun", "storm", "Thunderstorm", -1, 26)
            ),
            // A tap opens the page of 7 days.
            "tap" to mapOf("args" to "week", "page" to "plugin", "label" to "Open 7 days"),
        )
        run("forecast.js", event = forWidget, before = before)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(card, shown())
        // Typed, it logs the days, still as today and tomorrow, and fills the widget the same.
        run("forecast.js", before = before)
        val logged = lines().single().shownText.lines()
        assertEquals("Tokyo, JP", logged[0])
        assertEquals(
            listOf("Today", "Tomorrow", "Sun"),
            logged.drop(1).map { it.substringBefore(' ') })
        assertEquals(card, shown())
    }

    /** The index large in its band's color, with the band under it; the 24-hour figure and PM2.5 beside it; the other readings in a table. */
    @Test
    fun aqiLeadsWithBigNumbers() {
        val hours = { v: Int -> List(24) { v }.joinToString(",", "[", "]") }
        val geo =
            """{"results":[{"name":"Tokyo","country_code":"JP","latitude":35.7,"longitude":139.7}]}"""
        val air =
            """{"current":{"european_aqi":60},"hourly":{"pm2_5":${hours(72)},"pm10":${hours(98)},"nitrogen_dioxide":${
                hours(31)
            },"sulphur_dioxide":${hours(5)},"carbon_monoxide":${hours(300)},"ozone":${hours(44)}}}"""
        val before =
            "const http = { get: async (url) => ({ ok: true, status: 200, body: url.includes('geocoding') ? ${
                com.mtwabpin.kolahal.script.Json.stringify(geo)
            } : ${com.mtwabpin.kolahal.script.Json.stringify(air)} }) };\n"
        run("aqi.js", "Tokyo", before = before)
        val e = lines().first { it.text.startsWith("Tokyo, JP") }
        val numbers = bigNumbers(e.ctx.body!!)
        assertEquals(
            listOf("last hour", "24 hours", "PM2.5 µg/m³"),
            numbers.map { it.second.substringAfter(" · ") })
        assertEquals("72", numbers[2].first)
        assertTrue(numbers[0].second, numbers[0].second.startsWith("Unhealthy"))
        val lines = StyledText.lines(e.ctx.body!!)
        assertTrue(lines.any { it.meter != null })
        assertEquals(
            listOf("PM10", "NO₂", "O₃"),
            lines.mapNotNull { it.row }.map { r -> r.cells[0].spans.joinToString("") { it.text } })
    }

    /** A live chase: the batting side's score large, then the runs to win and the balls left, which the summary said. */
    @Test
    fun cricketLiveShowsTheScoreBig() {
        val panel =
            """{"scores":[{"leagues":[{"id":"8000"}],"events":[{"id":"1","name":"India v New Zealand","date":"2026-11-08T08:00Z",
            "status":{"summary":"India require 64 runs with 60 balls remaining","type":{"state":"in","detail":"40 ov"}},
            "competitions":[{"description":"3rd ODI","class":{"internationalClassId":"2"},"competitors":[
              {"team":{"displayName":"India","shortDisplayName":"India","abbreviation":"IND"},"score":"237/4 (40/50 ov, target 300)"},
              {"team":{"displayName":"New Zealand","shortDisplayName":"New Zealand","abbreviation":"NZ"},"score":"299/8"}]}]}]}]}"""
        run("cricket.js", "India", before = standIns(panel.replace("\n", "")))
        val e = lines().single()
        assertEquals(
            listOf("237/4" to "India · 40 overs", "64" to "To win", "60" to "Balls left"),
            bigNumbers(e.ctx.body!!)
        )
        // The summary said the same, so it goes.
        assertTrue(e.ctx.body!!, !StyledText.plain(e.ctx.body!!).contains("require"))
    }

    /**
     * A live match: the teams' names as the title, then the score large and the minute. Its card
     * has each team's own score and its scorers as its lines, in the order of their first goal: a
     * scorer's goals on one line, a penalty and an own goal marked, a booking and a shootout kick
     * left out. An own goal counts for the team ESPN gives it to.
     */
    @Test
    fun footballLiveShowsTheScoreBig() {
        val board =
            """{"events":[{"id":"9","name":"Chelsea at Arsenal","date":"2026-11-08T15:00Z","status":{"displayClock":"67'","type":{"state":"in","shortDetail":"67'"}},
            "competitions":[{"competitors":[{"id":"359","homeAway":"home","team":{"id":"359","abbreviation":"ARS","displayName":"Arsenal"},"score":"2"},
            {"id":"363","homeAway":"away","team":{"id":"363","abbreviation":"CHE","displayName":"Chelsea"},"score":"1"}],
            "details":[
            {"clock":{"value":3660,"displayValue":"61'"},"team":{"id":"359"},"scoringPlay":true,"penaltyKick":true,"athletesInvolved":[{"shortName":"T. Moss","displayName":"Tom Moss"}]},
            {"clock":{"value":600,"displayValue":"10'"},"team":{"id":"363"},"scoringPlay":false,"yellowCard":true,"athletesInvolved":[{"shortName":"R. Hale"}]},
            {"clock":{"value":1380,"displayValue":"23'"},"team":{"id":"359"},"scoringPlay":true,"athletesInvolved":[{"shortName":"T. Moss","displayName":"Tom Moss"}]},
            {"clock":{"value":3480,"displayValue":"58'"},"team":{"id":"363"},"scoringPlay":true,"ownGoal":true,"athletesInvolved":[{"shortName":"K. Okafor"}]},
            {"clock":{"value":7200,"displayValue":"120'"},"team":{"id":"363"},"scoringPlay":true,"shootout":true,"athletesInvolved":[{"shortName":"R. Hale"}]}
            ]}]}]}"""
        run("football.js", "Arsenal", before = standIns(board.replace("\n", "")) + jsKeepsShown)
        val e = lines().single()
        assertEquals("LIVE Arsenal v Chelsea", StyledText.plain(e.text))
        assertEquals(listOf("2–1" to "ARS v CHE", "67'" to "Minute"), bigNumbers(e.ctx.body!!))
        val card = shown() as Map<*, *>
        assertEquals(
            listOf(
                mapOf("name" to "Arsenal", "score" to "2", "mark" to "A", "lines" to listOf("Moss 23', 61' pen")),
                mapOf("name" to "Chelsea", "score" to "1", "mark" to "C", "lines" to listOf("Okafor 58' og")),
            ),
            card["sides"],
        )
        // Each side has its own score, so the card has none.
        assertNull(card["score"])
        assertEquals("61' Penalty, T. Moss", card["caption"])
    }

    /**
     * A second football widget with a team of its own follows that team's match, kept under a key
     * of its own: the script's followed match and its status line stay as they were.
     */
    @Test
    fun footballSecondWidgetFollowsItsOwnMatch() {
        val board =
            """{"events":[{"id":"9","name":"Chelsea at Arsenal","date":"2026-11-08T15:00Z","status":{"displayClock":"67'","type":{"state":"in","shortDetail":"67'"}},
            "competitions":[{"competitors":[{"homeAway":"home","team":{"abbreviation":"ARS","displayName":"Arsenal"},"score":"2"},
            {"homeAway":"away","team":{"abbreviation":"CHE","displayName":"Chelsea"},"score":"1"}]}]},
            {"id":"10","name":"Brighton at Hull","date":"2026-11-08T15:00Z","status":{"displayClock":"80'","type":{"state":"in","shortDetail":"80'"}},
            "competitions":[{"competitors":[{"homeAway":"home","team":{"abbreviation":"HUL","displayName":"Hull City"},"score":"0"},
            {"homeAway":"away","team":{"abbreviation":"BHA","displayName":"Brighton"},"score":"0"}]}]}]}"""
        val before = standIns(board.replace("\n", "")) + jsKeepsShown
        run("football.js", options = mapOf("team" to "Arsenal"), before = before)
        assertEquals("ARS 2–1 CHE · 67'", status.get(name))
        run("football.js", event = forWidget + ("instance" to "2"), options = mapOf("team" to "Hull"), before = before)
        val sides = (shown() as Map<*, *>)["sides"] as List<*>
        assertEquals("Hull City", (sides[0] as Map<*, *>)["name"])
        // Each side's own score; no goals, so no lines.
        assertEquals(listOf("0", "0"), sides.map { (it as Map<*, *>)["score"] })
        assertEquals(listOf(null, null), sides.map { (it as Map<*, *>)["lines"] })
        assertEquals("ARS 2–1 CHE · 67'", status.get(name))
        assertEquals(true, store.get("match")?.contains("\"9\""))
        assertEquals(true, store.get("match.2")?.contains("\"10\""))
    }

    /**
     * A day of 30 matches on Football's page: the first large on top, the other 29 in one list with
     * its count, each row the teams with the kick-off at its end, and a tap that opens the match's own
     * page.
     */
    @Test
    fun footballDayListsEveryMatch() {
        val matches = (1..30).joinToString(",") {
            """{"id":"$it","name":"B$it at A$it","date":"2026-11-08T15:00Z","status":{"type":{"state":"pre"}},"competitions":[{"competitors":[{"homeAway":"home","team":{"abbreviation":"A$it"}},{"homeAway":"away","team":{"abbreviation":"B$it"}}]}]}"""
        }
        run(
            "football.js",
            "match 20261108",
            event = mapOf("name" to "action"),
            before = standIns("""{"events":[$matches]}""") + jsKeepsPage,
        )
        val list = pageCards().single { it["kind"] == "list" }
        assertEquals(listOf("Other matches", "29", null), listOf(list["title"], list["badge"], list["footer"]))
        val rows = list["items"] as List<*>
        assertEquals(29, rows.size)
        val first = rows[0] as Map<*, *>
        assertEquals("A2 v B2", first["title"])
        assertEquals(mapOf("args" to "game 2 20261108", "page" to "plugin", "label" to "Show this match"), first["tap"])
    }

    /** No network, and an error from ESPN: Football says the request failed, and why under it, never that the league is missing. */
    @Test
    fun footballSaysARequestFailed() {
        val offline = "const http = { get: async () => { throw new Error('offline'); } };\n"
        val down = "const http = { get: async () => ({ ok: false, status: 503, body: '' }) };\n"
        run("football.js", "match", before = offline)
        assertEquals(Triple("Can't reach ESPN", "offline", StyledText.ColorRole.BAD), only())
        run("football.js", "match", before = down)
        assertEquals(Triple("ESPN sent an error", "HTTP 503", StyledText.ColorRole.BAD), only())
    }

    /** xkcd on its timer logs and notifies once for a new comic. The first one it sees isn't new. */
    @Test
    fun xkcdLogsOnItsTimerOnlyANewComic() {
        fun latest(num: Int) = standIns("""{"num":$num,"title":"Comic","alt":"Words","img":"","year":"2026","month":"12","day":"21"}""")
        run("xkcd.js", event = onTimer, before = latest(10))
        assertEquals(emptyList<LogEntry>(), lines())
        run("xkcd.js", event = onTimer, before = latest(11))
        assertEquals(2, lines().size)
        assertEquals(1, lines().count { it.text.startsWith("notified") })
        run("xkcd.js", event = onTimer, before = latest(11))
        assertEquals(emptyList<LogEntry>(), lines())
        // Typed, it always logs the comic.
        run("xkcd.js", before = latest(11))
        assertEquals(1, lines().size)
    }

    /** No network, and an error from xkcd.com for the latest comic: xkcd says the request failed, and why under it, never "no comic #null". */
    @Test
    fun xkcdSaysARequestFailed() {
        val offline = "const http = { get: async () => { throw new Error('offline'); } };\n"
        val down = "const http = { get: async () => ({ ok: false, status: 503, body: '' }) };\n"
        run("xkcd.js", before = offline)
        assertEquals(Triple("Can't reach xkcd.com", "offline", StyledText.ColorRole.BAD), only())
        run("xkcd.js", before = down)
        assertEquals(Triple("xkcd.com sent an error", "HTTP 503", StyledText.ColorRole.BAD), only())
    }

    /**
     * 30 matches to come on Cricket's page: the first large on top, the other 29 in one list named To
     * come, with its count; each row the sides, with a tap that opens the match's own page.
     */
    @Test
    fun cricketPageListsEveryMatch() {
        val matches = (1..30).joinToString(",") {
            """{"id":"$it","name":"A$it v B$it","date":"2026-11-08T08:00Z","status":{"type":{"state":"pre"}},"competitions":[{"competitors":[{"team":{"displayName":"A$it","abbreviation":"A$it"}},{"team":{"displayName":"B$it","abbreviation":"B$it"}}]}]}"""
        }
        run(
            "cricket.js",
            "match",
            event = mapOf("name" to "action"),
            before = standIns("""{"scores":[{"leagues":[{"id":"8000"}],"events":[$matches]}]}""") + jsKeepsPage,
        )
        val list = pageCards().single { it["kind"] == "list" }
        assertEquals(listOf("To come", "29", null), listOf(list["title"], list["badge"], list["footer"]))
        val rows = list["items"] as List<*>
        assertEquals(29, rows.size)
        val first = rows[0] as Map<*, *>
        assertEquals("A2 v B2", first["title"])
        assertEquals(mapOf("args" to "game 2", "page" to "plugin", "label" to "Show this match"), first["tap"])
    }

    /** Typed, the quote is on screen; the notification is for its daily time. */
    @Test
    fun quoteNotifiesOnlyAtItsTime() {
        val before = standIns("""[{"q":"Be kind","a":"Someone"}]""")
        run("quote.js", before = before)
        assertEquals(listOf("“Be kind”"), lines().map { it.text.let(StyledText::plain) })
        run("quote.js", event = at("08:00"), before = before)
        assertEquals(
            setOf("“Be kind”", "notified Someone"),
            lines().map { it.text.let(StyledText::plain) }.toSet()
        )
    }

    /** 10 hours and 59.5 minutes reads as 11 hours, as fmt.duration writes a whole hour, not "10h 60m". */
    @Test
    fun sunsDayLengthRoundsAsAWhole() {
        fun length(secs: Int): String {
            run(
                "sun.js",
                "12.97 77.59",
                before = standIns("""{"daily":{"sunrise":["2026-10-16T06:12"],"sunset":["2026-10-16T17:12"],"daylight_duration":[$secs]}}""")
            )
            // That day is over here, so the big number is its length, with "of daylight today" under it.
            val first = StyledText.lines(only().second!!).first().stats!!.first()
            return listOf(
                first.value,
                first.label
            ).joinToString(" ") { s -> s.joinToString("") { it.text } }
        }
        assertEquals("11h Of daylight today", length(39_570))
        assertEquals("10h 50m Of daylight today", length(39_000))
        assertEquals("10h 59m Of daylight today", length(39_569))
    }

    /**
     * Under the midnight sun, Open-Meteo gives sunrise at 00:00 and sunset at 00:00 the next day: a
     * whole day, which a sky card refuses. The widget is then the day's length, as in the polar
     * night, and the run logs the times, not an error.
     */
    @Test
    fun sunUnderTheMidnightSunShowsTheDaysLength() {
        run(
            "sun.js",
            "69.65 18.96",
            before = standIns("""{"daily":{"sunrise":["2026-06-21T00:00"],"sunset":["2026-06-22T00:00"],"daylight_duration":[86400]}}""") + jsKeepsShown
        )
        val card = shown() as Map<*, *>
        assertEquals(listOf("stat", "24h", "Of daylight"), listOf(card["kind"], card["value"], card["label"]))
        assertEquals("69.65, 18.96", only().first)
    }

    @Test
    fun releasesWatchesAndListsRepos() {
        run("releases.lua", "list")
        val defaults = listOf("mtwabpin/kolahal", "neovim/neovim", "termux/termux-app")
        assertEquals(defaults, lines().map { it.text })
        assertEquals(defaults.map { "https://github.com/$it/releases" }, lines().map { it.ctx.url })
        // Each repo a line of its own: no body under one.
        assertEquals(listOf(null, null, null), lines().map { it.ctx.body })

        run("releases.lua", "add sharkdp/fd")
        assertEquals(Triple("Watching sharkdp/fd", "4 repos", null), only())
        assertEquals("https://github.com/sharkdp/fd/releases", lines().single().ctx.url)
        run("releases.lua", "add SharkDP/fd")
        assertEquals(Triple("SharkDP/fd is watched already", null, StyledText.ColorRole.MUTED), only())
        run("releases.lua", "add fd")
        assertEquals(
            Triple("Usage: releases add owner/repo", null, StyledText.ColorRole.MUTED),
            only()
        )
        run("releases.lua", "rm neovim/neovim")
        assertEquals(Triple("Stopped watching neovim/neovim", "3 repos left", null), only())
        run("releases.lua", "rm neovim/neovim")
        assertEquals(Triple("neovim/neovim isn't watched", null, StyledText.ColorRole.MUTED), only())
        run("releases.lua", "list")
        assertEquals(
            listOf("mtwabpin/kolahal", "termux/termux-app", "sharkdp/fd"),
            lines().map { it.text })
        // A word it doesn't know.
        run("releases.lua", "nope")
        assertEquals(
            Triple(
                "Usage: releases [add|rm owner/repo | list | repo owner/repo]",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )
    }

    /** A first check cut short isn't one done: the next run shows each repo's latest release again, and notifies none of the old ones. */
    @Test
    fun releasesFirstCheckCutShortIsntOneDone() {
        // Every repo has three releases, and a notification says so in the log.
        val feed =
            "rss = { fresh = function(url) return { items = { { title = 'v3', link = url }, { title = 'v2', link = url }, { title = 'v1', link = url } } } end }\n" +
                    "notify = function(title, body) log('notified ' .. title .. ' ' .. body) end\n"
        // The run stops at its second line, as a timeout or Android would stop it.
        val cut = runCatching {
            run(
                "releases.lua",
                before = feed + "local shown, logged = 0, log\nlog = function(...) shown = shown + 1; if shown == 2 then error('cut short') end; return logged(...) end\n"
            )
        }
        assertEquals(true, cut.exceptionOrNull()?.message?.contains("cut short"))

        run("releases.lua", before = feed)
        // One line a repo, with no body: a list in normal weight, not a heading for each.
        assertEquals(
            listOf(
                "mtwabpin/kolahal latest v3",
                "neovim/neovim latest v3",
                "termux/termux-app latest v3"
            ),
            lines().map { StyledText.plain(it.text) },
        )
        assertEquals(listOf(null), lines().map { it.ctx.body }.distinct())
    }

    /**
     * A repo checked before its newest release was kept, with no card placed: the check finds nothing
     * fresh, so it reads the feed once with rss.fetch and keeps the newest for the page. The next
     * check reads it no more.
     */
    @Test
    fun releasesCheckKeepsTheNewestOfARepoCheckedBefore() {
        val repos = listOf("mtwabpin/kolahal", "neovim/neovim", "termux/termux-app")
        repos.forEach { store.set("init:$it", "1") }
        val feed = """
            allowed = function(what) return what ~= "widget" end
            rss = {
              fresh = function() return { items = {} } end,
              fetch = function(url)
                store.set("_fetched", (store.get("_fetched") or "") .. "x")
                local link = url:gsub("%.atom$", "/tag/v2.0")
                return { items = { { title = "v2.0", link = link, date = "2026-12-01T10:00:00Z" } } }
              end,
            }
        """.trimIndent() + "\n"

        run("releases.lua", "check", before = feed)
        assertEquals("xxx", store.get("_fetched"))
        for (repo in repos) assertEquals(
            "v2.0\t2026-12-01T10:00:00Z\thttps://github.com/$repo/releases/tag/v2.0",
            store.get("newest:$repo"),
        )

        run("releases.lua", "check", before = feed)
        assertEquals("xxx", store.get("_fetched"))
    }

    /**
     * Releases' widget: a row for each repo, with its newest release's tag as a chip and how old it
     * is, as Kolahal says an age ("3 d"). It is read with rss.fetch, so a release on the card is
     * still new to the check. A run for the widget checks nothing and logs nothing.
     */
    @Test
    fun releasesFillsItsWidgetAndLeavesTheCheckAlone() {
        val now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
        // How long ago each repo's newest release came out, in hours, clear of an age's edges.
        val ages = mapOf(
            "mtwabpin/kolahal" to 73L,
            "x/today" to 2L,
            "x/yesterday" to 25L,
            "x/months" to 75L * 24,
            "x/years" to 800L * 24
        )
        val dates = ages.mapValues { (_, hours) -> now.minus(java.time.Duration.ofHours(hours)) }
        // An age as the plugin's fmt.ago writes it: "3 d", "2 h", then the day ("28 Sep").
        fun age(repo: String) = com.mtwabpin.kolahal.data.TimeFormats.age(dates.getValue(repo).toEpochMilli(), System.currentTimeMillis())
        // Each repo's newest release is as old as [ages] says, and has an older one after it. neovim
        // has none yet, termux can't be read, and x/undated has no date and no tag in its link.
        // A check (rss.fresh) leaves a mark in the store.
        val feeds = """
            local dates = { ${dates.entries.joinToString { (repo, at) -> "[\"$repo\"] = \"$at\"" }} }
            local function feed(url)
              local repo = url:match("github%.com/(.-)/releases%.atom")
              if repo == "termux/termux-app" then error("HTTP 404") end
              if repo == "neovim/neovim" then return { items = {} } end
              if repo == "x/undated" then return { items = { { title = "First", link = "https://github.com/x/undated/releases/1" } } } end
              return { items = {
                { title = "Newest", link = "https://github.com/" .. repo .. "/releases/tag/v2.0", date = dates[repo] },
                { title = "Older", link = "https://github.com/" .. repo .. "/releases/tag/v1.0", date = "2020-01-01T10:00:00Z" },
              } }
            end
            rss = { fetch = feed, fresh = function(url) store.set("_checked", "1"); return feed(url) end }
            notify = function(title, body) log('notified ' .. title .. ' ' .. body) end
        """.trimIndent() + "\n" + luaKeepsShown
        val empty = "No repos: releases add owner/repo"
        // Each row starts with its owner's GitHub picture, round (avatars).
        fun picture(repo: String) = "https://github.com/${repo.substringBefore('/')}.png?size=96"
        fun release(repo: String) = mapOf(
            "title" to repo,
            "detail" to StyledText.tag(StyledText.ColorRole.ACCENT, "v2.0"),
            "trailing" to age(repo),
            "tap" to mapOf("url" to "https://github.com/$repo/releases/tag/v2.0"),
            "image" to picture(repo),
        )

        run("releases.lua", event = forWidget, before = feeds)
        assertEquals(emptyList<LogEntry>(), lines())
        assertNull(store.get("_checked"))
        assertEquals(
            mapOf(
                "items" to listOf(
                    release("mtwabpin/kolahal"),
                    mapOf("title" to "neovim/neovim", "detail" to "No releases yet", "image" to picture("neovim/neovim")),
                    mapOf(
                        "title" to "termux/termux-app",
                        "detail" to "Couldn't read its releases",
                        "color" to "bad",
                        "image" to picture("termux/termux-app"),
                    ),
                ),
                "empty" to empty, "icon" to "code", "staleAfter" to 21_600.0, "avatars" to true,
                // A tap on the card opens the page of the repositories.
                "tap" to mapOf("args" to "list", "page" to "plugin", "label" to "Show the repositories"),
            ),
            shown(),
        )

        // Each age in Kolahal's words, the newest release first. A release with no date has nothing at its end, and one with no tag has its name as the chip.
        for (repo in listOf("neovim/neovim", "termux/termux-app")) run("releases.lua", "rm $repo")
        for (repo in listOf(
            "x/today",
            "x/yesterday",
            "x/months",
            "x/years",
            "x/undated"
        )) run("releases.lua", "add $repo")
        run("releases.lua", event = forWidget, before = feeds)
        assertEquals(
            listOf(
                release("x/today"),
                release("x/yesterday"),
                release("mtwabpin/kolahal"),
                release("x/months"),
                release("x/years"),
                mapOf(
                    "title" to "x/undated",
                    "detail" to StyledText.tag(StyledText.ColorRole.ACCENT, "First"),
                    "tap" to mapOf("url" to "https://github.com/x/undated/releases/1"),
                    "image" to picture("x/undated"),
                ),
            ),
            (shown() as Map<*, *>)["items"],
        )

        // No feed can be read: the run fails, and shows nothing, so the card keeps what it has.
        val offline = "rss = { fetch = function() error('offline') end }\n" + luaKeepsShown
        val failed = runCatching { run("releases.lua", event = forWidget, before = offline) }
        assertEquals(
            true,
            failed.exceptionOrNull()?.message?.contains("Couldn't read the releases")
        )
        assertNull(shown())

        // On its timer it fills the widget and then checks. What the card showed is still new to the check.
        run("releases.lua", before = feeds)
        assertEquals(6, ((shown() as Map<*, *>)["items"] as List<*>).size)
        assertEquals("1", store.get("_checked"))
        assertEquals("mtwabpin/kolahal latest Newest", StyledText.plain(lines().first().text))
        assertEquals(6, lines().size)

        // No repo is watched: the card says how to add one, and so does the log in a run by hand.
        for (repo in ages.keys + "x/undated") run("releases.lua", "rm $repo")
        run("releases.lua", event = forWidget, before = feeds)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(empty, (shown() as Map<*, *>)["empty"])
        run("releases.lua", before = feeds)
        assertEquals(
            Triple(
                "No repos watched: releases add owner/repo",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )
    }

    /**
     * Habit: the streak is the days in a row up to today, or up to yesterday while today is open.
     * Its widget has a dot for each of the last 35 days, the oldest first. A tap on its widget marks
     * today done and logs nothing. Run by hand, it logs the streak and the week.
     */
    @Test
    fun habitCountsTheDaysInARow() {
        val today = LocalDate.now()
        fun days(vararg back: Long) = back.joinToString(" ") { today.minusDays(it).toString() }

        // The days done as the store keeps them: the first day done, then a digit a day to the last, 1 for a day done.
        fun history(vararg back: Long) = today.minusDays(back.max()).toString() + ":" +
            (back.max() downTo back.min()).joinToString("") { if (it in back) "1" else "0" }

        // The widget's days from the habit's first, [first] days back, the oldest first: 1 for a day done.
        fun points(first: Long, vararg done: Long) =
            (first downTo 0L).map { if (it in done) 1.0 else 0.0 }

        // The week's line in the log: each day's name with a mark, the oldest first.
        fun week(vararg done: Int) = (6 downTo 0).joinToString("  ") { back ->
            val day = if (back == 0) "Today" else today.minusDays(back.toLong()).format(
                java.time.format.DateTimeFormatter.ofPattern(
                    "EEE",
                    java.util.Locale.ENGLISH
                )
            )
            "$day ${if (back in done) "✓" else "·"}"
        }

        fun card() = shown() as Map<*, *>
        // A tap on the widget, as the widgets page starts it.
        val tap = mapOf("name" to "action", "label" to "Done today", "widget" to true)

        // Nothing is done yet: the habit starts today, so its widget has today's dot alone.
        run("habit.lua", before = luaKeepsShown)
        assertEquals(Triple("Exercise", "0 Days in a row\n${week()}", null), plainOnly())
        assertEquals(
            listOf(0.0, listOf(0.0), "dots", null),
            card().let { listOf(it["value"], it["points"], it["style"], it["color"]) })
        assertEquals(today.toString(), store.get("since"))

        // A store from before it kept a first day: its oldest kept day is the first. Two days in a row up
        // to yesterday, and one before a missed day: the streak is 2 while today is open.
        store.set("since", null)
        store.set("days", days(4, 2, 1))
        run("habit.lua", event = forWidget, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        val shownCard = card()
        assertEquals(
            mapOf(
                "title" to "Exercise",
                "icon" to "check",
                "value" to 2.0,
                "label" to "Days in a row",
                "points" to points(4, 4, 2, 1),
                "style" to "dots",
                "tap" to mapOf("args" to "done", "label" to "Done today"),
                // Its menu: Done (or Undo), and Month, which opens the month's page at once.
                "menu" to listOf(
                    mapOf("label" to "Done", "args" to "done"),
                    mapOf("label" to "Month", "args" to "month", "page" to "plugin"),
                ),
            ),
            shownCard - "staleAfter",
        )
        // Its content is old at midnight: a second card gets no run at 00:01, so the widgets page
        // runs it for the new day when it is next seen, at most 15 minutes later.
        val toMidnight = java.time.Duration.between(java.time.LocalDateTime.now(), today.plusDays(1).atStartOfDay()).seconds
        assertEquals(maxOf(60L, minOf(900L, toMidnight)).toDouble(), shownCard["staleAfter"] as Double, 5.0)
        assertEquals(days(4), store.get("since"))

        // The tap marks today done: the streak is 3, in the good color, and nothing is logged.
        run("habit.lua", "done", event = tap, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(
            listOf(3.0, 1.0, "good", "Done today"),
            card().let {
                listOf(
                    it["value"],
                    (it["points"] as List<*>).last(),
                    it["color"],
                    it["note"]
                )
            })
        assertEquals(history(4, 2, 1, 0), store.get("history"))
        // "done" again, from a card not yet drawn anew, changes nothing. (The card's tap is Undo now: habitsUndoTakesOnlyTodayBack.)
        run("habit.lua", "done", event = tap, before = luaKeepsShown)
        assertEquals(3.0, card()["value"])
        assertEquals(history(4, 2, 1, 0), store.get("history"))

        // Typed, it marks and unmarks today too, and logs the streak and the week.
        run("habit.lua", "undo", before = luaKeepsShown)
        assertEquals(Triple("Exercise", "2 Days in a row\n${week(4, 2, 1)}", null), plainOnly())
        assertEquals(
            listOf(2.0, null, null),
            card().let { listOf(it["value"], it["color"], it["note"]) })
        assertEquals(history(4, 2, 1), store.get("history"))
        run("habit.lua", "done", options = mapOf("name" to "Read"))
        assertEquals(Triple("Read", "3 Days in a row\n${week(4, 2, 1, 0)}", null), plainOnly())
        run("habit.lua", "skip")
        assertEquals(
            Triple(
                "Usage: habit [done|undo|month|set]",
                "habit month [YYYY-MM]\nhabit set <YYYY-MM-DD> <done|clear>",
                StyledText.ColorRole.MUTED,
            ), only()
        )

        // Yesterday was missed: the streak starts again, with "day" for one.
        // A habit begun 30 days ago: day 40 is before its first, so it has no dot.
        store.set("since", days(30))
        // Kept as before 2.0, one date after another: the next run reads them and keeps them its own way.
        store.set("history", null)
        store.set("days", days(40, 30, 3, 2))
        run("habit.lua", before = luaKeepsShown)
        assertEquals("0 Days in a row", plainOnly().second!!.lines().first())
        run("habit.lua", "done", event = tap, before = luaKeepsShown)
        assertEquals(
            listOf(1.0, "Day in a row", points(30, 30, 3, 2, 0)),
            card().let { listOf(it["value"], it["label"], it["points"]) })
        // Every day done is kept, for the page: the day 40 days ago too, though it is before the first.
        assertEquals(history(40, 30, 3, 2, 0), store.get("history"))

        // At its daily time it starts the widget's new day, and logs nothing.
        run("habit.lua", event = at("00:01"), before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(1.0, card()["value"])
    }

    /**
     * Habit's Undo: once today is done, a tap on the card takes the mark away. The streak, the dots
     * and the habit's first day are then as they were before the mark, and the next tap marks today
     * again. Only today changes: a streak longer than the card's 35 days keeps every day.
     */
    @Test
    fun habitsUndoTakesOnlyTodayBack() {
        val today = LocalDate.now()
        fun days(vararg back: Long) = back.joinToString(" ") { today.minusDays(it).toString() }

        // The days done as the store keeps them: the first day done, then a digit a day to the last, 1 for a day done.
        fun history(vararg back: Long) = today.minusDays(back.max()).toString() + ":" +
            (back.max() downTo back.min()).joinToString("") { if (it in back) "1" else "0" }

        // The widget's days from the habit's first, [first] days back, the oldest first: 1 for a day done.
        fun points(first: Long, vararg done: Long) =
            (first downTo 0L).map { if (it in done) 1.0 else 0.0 }

        // Without staleAfter, the seconds to midnight, which go down from run to run (habitCountsTheDaysInARow checks it).
        fun card() = (shown() as Map<*, *>) - "staleAfter"
        fun parts(card: Map<*, *>) =
            listOf(card["value"], card["points"], card["color"], card["note"], card["tap"])

        // A tap on the widget, as the widgets page starts it, with the label of the card's tap.
        fun tap(label: String) = mapOf("name" to "action", "label" to label, "widget" to true)
        val mark = mapOf("args" to "done", "label" to "Done today")
        val undo = mapOf("args" to "undo", "label" to "Undo")

        // A habit begun 10 days ago, done 4, 2 and 1 days back: 2 days in a row while today is open.
        store.set("since", days(10))
        store.set("days", days(4, 2, 1))
        run("habit.lua", event = forWidget, before = luaKeepsShown)
        val open = card()
        assertEquals(listOf(2.0, points(10, 4, 2, 1), null, null, mark), parts(open))

        // Done: 3 in a row, today's dot filled, and a tap on the card is Undo now.
        run("habit.lua", "done", event = tap("Done today"), before = luaKeepsShown)
        assertEquals(listOf(3.0, points(10, 4, 2, 1, 0), "good", "Done today", undo), parts(card()))

        // Undo: the card is as it was before the mark, its days and its first day too, and nothing is logged.
        run("habit.lua", "undo", event = tap("Undo"), before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(open, card())
        assertEquals(history(4, 2, 1), store.get("history"))
        assertEquals(days(10), store.get("since"))
        // An undo with today open changes nothing.
        run("habit.lua", "undo", event = tap("Undo"), before = luaKeepsShown)
        assertEquals(open, card())
        assertEquals(history(4, 2, 1), store.get("history"))
        // The next tap marks today again.
        run("habit.lua", "done", event = tap("Done today"), before = luaKeepsShown)
        assertEquals(listOf(3.0, points(10, 4, 2, 1, 0), "good", "Done today", undo), parts(card()))

        // 50 days in a row up to yesterday: a mark and an undo keep every one of them, and the card
        // shows its 35 days, the last one open.
        val fifty = (50 downTo 1L).joinToString(" ") { today.minusDays(it).toString() }
        store.set("since", days(60))
        store.set("history", null)
        store.set("days", fifty)
        run("habit.lua", "done", event = tap("Done today"), before = luaKeepsShown)
        assertEquals(51.0, card()["value"])
        run("habit.lua", "undo", event = tap("Undo"), before = luaKeepsShown)
        assertEquals(listOf(50.0, List(34) { 1.0 } + 0.0, mark),
            card().let { listOf(it["value"], it["points"], it["tap"]) })
        assertEquals(history(*(50L downTo 1L).toList().toLongArray()), store.get("history"))
        assertEquals(days(60), store.get("since"))
    }

    /**
     * Habit's Set a day: a day set done far back makes it the habit's first; cleared again, the first
     * day is the oldest day done after it, so the days between don't count as missed.
     */
    @Test
    fun habitDaySetBackAndClearedLeavesNoMissedDays() {
        val today = LocalDate.now()
        val back = today.minusDays(20).toString()
        run("habit.lua", "done")
        assertEquals(today.toString(), store.get("since"))
        run("habit.lua", "set $back done")
        assertEquals(back, store.get("since"))
        run("habit.lua", "set $back clear", before = luaKeepsShown)
        assertEquals(today.toString(), store.get("since"))
        // The card has today's dot alone, done.
        assertEquals(listOf(1.0), (shown() as Map<*, *>)["points"])
    }

    /** Daily counter's card, as the script sends it, without its staleAfter: today's [count], and the words − and + run it with. */
    private fun counterCard(
        count: Int,
        title: String = "Water",
        icon: String? = "drop",
        goal: Int? = 8,
        unit: String? = "glasses",
        color: String? = null,
    ) = listOfNotNull(
        "title" to title,
        icon?.let { "icon" to it },
        color?.let { "color" to it },
        "value" to count.toDouble(),
        "min" to 0.0,
        goal?.let { "goal" to it.toDouble() },
        unit?.let { "unit" to it },
        "tap" to mapOf("args" to "set ${LocalDate.now()}"),
        "menu" to listOf(mapOf("label" to "Month", "args" to "month", "page" to "plugin")),
    ).toMap()

    /**
     * Daily counter with its target, 8 glasses of water: − and + set today's count. A card placed
     * before still runs add and undo, down to 0. At the target the card is in the good color. Taps log
     * nothing. Typed, it adds and logs today's count and the last 7 days. Each day starts at 0, also
     * for a tap on a card that still shows the day before.
     */
    @Test
    fun counterCountsTowardItsTarget() {
        val today = LocalDate.now()
        fun card() = shown() as Map<*, *>
        fun tap(label: String?) = listOfNotNull("name" to "action", label?.let { "label" to it }, "widget" to true).toMap()
        fun set(words: String) = run("counter.lua", "set $words", event = tap(null), before = luaKeepsShown)

        // Placed: nothing counted yet today. The card is old after 15 minutes, or at midnight if that comes first. Its menu opens the month.
        run("counter.lua", event = forWidget, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        val placed = card()
        assertEquals(counterCard(0), placed - "staleAfter")
        assertTrue("${placed["staleAfter"]}", (placed["staleAfter"] as Double) in 60.0..900.0)

        // − and + send the new count, after the day they counted on. It is kept for today, and nothing is logged.
        set("$today 5")
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(counterCard(5), card() - "staleAfter")
        assertEquals("$today=5", store.get("days"))
        // A card that still shows yesterday's 6 was tapped to 8: today has the two taps, and yesterday stays.
        store.set("days", "${today.minusDays(1)}=6")
        set("${today.minusDays(1)} 8")
        assertEquals(counterCard(2), card() - "staleAfter")
        assertEquals("${today.minusDays(1)}=6 $today=2", store.get("days"))
        // Back to 0: the day isn't kept.
        store.set("days", "$today=2")
        set("$today 0")
        assertEquals(counterCard(0), card() - "staleAfter")
        assertNull(store.get("days"))

        // A card placed before has add and undo: three taps, then Undo. Undo stops at 0.
        repeat(3) { run("counter.lua", "add", event = tap("Add 1 glass"), before = luaKeepsShown) }
        run("counter.lua", "undo", event = tap("Undo"), before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(counterCard(2), card() - "staleAfter")
        assertEquals("$today=2", store.get("days"))
        repeat(3) { run("counter.lua", "undo", event = tap("Undo"), before = luaKeepsShown) }
        assertEquals(counterCard(0), card() - "staleAfter")
        assertNull(store.get("days"))

        // The target reached: the good color. Past it, the count goes on.
        set("$today 8")
        assertEquals(counterCard(8, color = "good"), card() - "staleAfter")
        set("$today 9")
        assertEquals(counterCard(9, color = "good"), card() - "staleAfter")

        // Typed, it adds one and logs: today's count large, then each of the last 7 days with its bar,
        // on the scale of the target. A day 9 days back is kept, for the page, but not in the week.
        store.set("days", "${today.minusDays(9)}=5 ${today.minusDays(2)}=7 $today=9")
        run("counter.lua", "add")
        fun name(back: Int) = if (back == 0) "Today" else today.minusDays(back.toLong())
            .format(java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale.ENGLISH))

        val week = (6 downTo 0).map { back ->
            name(back) + "\t" + mapOf(2 to 7, 0 to 10).getOrDefault(
                back,
                0
            )
        }
        assertEquals(
            Triple(
                "Water",
                (listOf("10 of 8 glasses Today") + week).joinToString("\n"),
                null
            ), plainOnly()
        )
        assertEquals("${today.minusDays(9)}=5 ${today.minusDays(2)}=7 $today=10", store.get("days"))

        // Typed, set makes the count a number, and logs it as add does.
        run("counter.lua", "set 4")
        assertEquals("$today=4", store.get("days")!!.substringAfterLast(' '))
        assertEquals("4 of 8 glasses Today", plainOnly().second!!.lines().first())

        // A word it doesn't know, and set without a number: how to use it, and the count stays.
        for (words in listOf("drink", "set", "set many", "set -1")) {
            run("counter.lua", words)
            assertEquals(words, Triple("Usage: counter [add|undo|set <number>|month [YYYY-MM]]", null, StyledText.ColorRole.MUTED), only())
        }
        assertEquals("$today=4", store.get("days")!!.substringAfterLast(' '))
    }

    /**
     * Without a target the card has the unit under the count, "cup" for one and "cups" for more, and is
     * never in the good color. With no unit it is the number alone. Each placed widget keeps its own
     * count: a run for the second widget leaves the first one's alone.
     */
    @Test
    fun counterWithoutATargetAndForEachWidget() {
        val today = LocalDate.now()
        fun card() = (shown() as Map<*, *>) - "staleAfter"
        val coffee =
            mapOf("name" to "Coffee", "unit" to "cups", "target" to "0", "icon" to "coffee")
        val tap = mapOf("name" to "action", "widget" to true)
        fun cups(count: Int, unit: String) = counterCard(count, "Coffee", "coffee", goal = null, unit = unit)

        run("counter.lua", "set $today 1", event = tap, options = coffee, before = luaKeepsShown)
        assertEquals(cups(1, "cup"), card())
        run("counter.lua", "set $today 3", event = tap, options = coffee, before = luaKeepsShown)
        assertEquals(cups(3, "cups"), card())

        // An empty target is no target either. With no unit and no icon, the count is the number alone.
        run(
            "counter.lua",
            event = forWidget,
            options = mapOf("name" to "Push-ups", "unit" to "", "target" to "", "icon" to ""),
            before = luaKeepsShown
        )
        assertEquals(counterCard(3, "Push-ups", icon = null, goal = null, unit = null), card())

        // A second widget of the script, with its own options: its own count.
        run(
            "counter.lua",
            "set $today 1",
            event = tap + ("instance" to "2"),
            options = coffee,
            before = luaKeepsShown
        )
        assertEquals(cups(1, "cup"), card())
        assertEquals(listOf("$today=3", "$today=1"), listOf(store.get("days"), store.get("days2")))
    }

    /**
     * World clocks: a place for each zone of its option, with the label written after the zone, or
     * else the last part of the zone's name. Run by hand, it logs the places.
     */
    @Test
    fun worldClocksReadsItsZonesOption() {
        fun place(zone: String, label: String) = mapOf("zone" to zone, "label" to label)
        val start = listOf(
            place("Asia/Tokyo", "Tokyo"),
            place("Europe/London", "London"),
            place("America/New_York", "New York")
        )
        run("world-clocks.lua", event = forWidget, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        // The clocks never get old: the content counts as current for a week.
        assertEquals(mapOf("icon" to "globe", "zones" to start, "staleAfter" to 604_800.0), shown())

        // A label of its own, with "_" for a space. Commas work between zones too.
        run(
            "world-clocks.lua",
            event = forWidget,
            options = mapOf("zones" to "Asia/Dubai=Head_office, UTC"),
            before = luaKeepsShown
        )
        assertEquals(
            listOf(place("Asia/Dubai", "Head office"), place("UTC", "UTC")),
            (shown() as Map<*, *>)["zones"]
        )
        // With nothing in the option, the zones it starts with.
        run(
            "world-clocks.lua",
            event = forWidget,
            options = mapOf("zones" to " "),
            before = luaKeepsShown
        )
        assertEquals(start, (shown() as Map<*, *>)["zones"])

        // A zone that Kolahal doesn't know: the run fails, and the error names it.
        val wrong = runCatching {
            run(
                "world-clocks.lua",
                event = forWidget,
                options = mapOf("zones" to "Europe/Atlantis")
            )
        }
        assertEquals(true, wrong.exceptionOrNull()?.message?.contains("no time zone 'Europe/Atlantis'"))

        run("world-clocks.lua")
        assertEquals(
            Triple(
                "World clocks",
                "Tokyo (Asia/Tokyo)\nLondon (Europe/London)\nNew York (America/New_York)\nTheir time is on its widget: run widget add",
                null
            ),
            only(),
        )
    }

    /**
     * Placed on the widgets page, the new scripts that need no access fill their widget as it is
     * done for real: the run that placing asks for, in the `:script` process, stores what it shows.
     * A tap's run on Habit streak then marks today done, and a second one takes the mark back. On
     * Daily counter, the run after a few taps sets today's count.
     */
    @Test
    fun placedTheNewScriptsFillTheirWidgets() {
        val t = TestScriptWidgets("libw")
        fun code(file: String) = library.code(library.entries.single { it.file == file })
        try {
            val clocks = t.place(t.create("clocks", code("world-clocks.lua")))
            assertNull(t.stored(clocks.name).error)
            assertEquals(
                WidgetSpec.Clock(
                    WidgetBase(icon = "globe", staleAfter = 604_800),
                    listOf(
                        WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                        WidgetSpec.Zone("Europe/London", "London"),
                        WidgetSpec.Zone("America/New_York", "New York")
                    ),
                ),
                t.stored(clocks.name).spec,
            )

            val habit = t.place(t.create("habit", code("habit.lua")))
            fun chart() = t.stored(habit.name).spec as WidgetSpec.Chart
            assertNull(t.stored(habit.name).error)
            assertEquals(
                listOf("Exercise", "0", "Days in a row", null),
                chart().let { listOf(it.base.title, it.value, it.label, it.base.color) })
            assertEquals(WidgetTap(args = "done", label = "Done today"), chart().base.tap)
            // A tap on a card, as the widgets page starts it: its script runs with the tap's words.
            fun tap(id: Long, args: String, label: String) = runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_ARGS to args.split(' ').toTypedArray(),
                        ScriptWorker.KEY_EVENT to "{\"name\":\"action\",\"label\":\"$label\",\"widget\":true}",
                    ),
                )
            }
            tap(habit.id, "done", "Done today")
            assertNull(t.stored(habit.name).error)
            assertEquals(
                listOf("1", "Day in a row", StyledText.ColorRole.GOOD, 1f),
                chart().let { listOf(it.value, it.label, it.base.color, it.points.last()) })
            assertEquals(WidgetTap(args = "undo", label = "Undo"), chart().base.tap)
            // The second tap is Undo: the card is as it was placed.
            tap(habit.id, "undo", "Undo")
            assertNull(t.stored(habit.name).error)
            assertEquals(
                listOf("0", "Days in a row", null, 0f),
                chart().let { listOf(it.value, it.label, it.base.color, it.points.last()) })
            assertEquals(WidgetTap(args = "done", label = "Done today"), chart().base.tap)

            val counter = t.place(t.create("counter", code("counter.lua")))
            assertNull(t.stored(counter.name).error)
            val set = "set ${LocalDate.now()}"
            fun shown() = t.stored(counter.name).spec as WidgetSpec.Counter
            assertEquals(
                WidgetSpec.Counter(shown().base, value = 0.0, min = 0.0, goal = 8.0, unit = "glasses"),
                shown()
            )
            assertEquals(
                listOf("Water", "drop", null, WidgetTap(args = set)),
                shown().base.let { listOf(it.title, it.icon, it.color, it.tap) })
            tap(counter.id, "$set 2", "")
            assertNull(t.stored(counter.name).error)
            assertEquals(2.0, shown().value, 0.0)
            // A card placed before: its Undo.
            tap(counter.id, "undo", "Undo")
            assertNull(t.stored(counter.name).error)
            assertEquals(1.0, shown().value, 0.0)
        } finally {
            t.close()
        }
    }

    @Test
    fun chargeReminderSumsUpASession() {
        run("charge-reminder.lua")
        assertEquals(
            Triple(
                "No charging session yet: plug in the charger",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )

        run(
            "charge-reminder.lua",
            event = mapOf("name" to "charger", "level" to 15, "plug" to "usb")
        )
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(true, status.get(name)?.startsWith("Charging since "))
        // Unplugged still below 30%: the warning color; under it, big numbers (the battery, what it added, how long) and the bar.
        run(
            "charge-reminder.lua",
            event = mapOf("name" to "unplug", "level" to 20, "plug" to "usb")
        )
        assertEquals(
            Triple(
                "Unplugged at 20%",
                "20% Battery · +5% Added · 0m Charging\n15%\t20%",
                StyledText.ColorRole.WARN
            ), plainOnly()
        )
        // A bar under it, in the same color, from where the charge started (15%) to where it is (20%).
        val bar = StyledText.lines(lines().single().ctx.body!!).last().meter!!
        assertEquals(0.15f, bar.from, 0.001f)
        assertEquals(0.2f, bar.to, 0.001f)
        assertEquals(StyledText.ColorRole.WARN, bar.color)
        assertNull(status.get(name))
        run(
            "charge-reminder.lua",
            event = mapOf("name" to "charger", "level" to 20, "plug" to "ac")
        )
        run("charge-reminder.lua", event = mapOf("name" to "unplug", "level" to 90, "plug" to "ac"))
        assertEquals(
            Triple(
                "Unplugged at 90%",
                "90% Battery · +70% Added · 0m Charging\n20%\t90%",
                StyledText.ColorRole.GOOD
            ), plainOnly()
        )

        run("charge-reminder.lua")
        val (title, body) = only()
        assertEquals("Last charge", title)
        assertEquals(true, body?.endsWith(" · Unplugged at 90% (+70% in 0m)"))

        // Its low option: 20% is fine above 10%.
        run(
            "charge-reminder.lua",
            event = mapOf("name" to "charger", "level" to 15, "plug" to "usb"),
            options = mapOf("low" to "10")
        )
        run(
            "charge-reminder.lua",
            event = mapOf("name" to "unplug", "level" to 20, "plug" to "usb"),
            options = mapOf("low" to "10")
        )
        assertEquals(
            Triple(
                "Unplugged at 20%",
                "20% Battery · +5% Added · 0m Charging\n15%\t20%",
                StyledText.ColorRole.GOOD
            ), plainOnly()
        )
    }

    private val nm = context.getSystemService(android.app.NotificationManager::class.java)

    /** The `event` of a run at daily [time] of a plugin whose daily times are [times], as Kolahal makes it. */
    @Suppress("UNCHECKED_CAST")
    private fun at(time: String, times: List<String> = listOf(time)) =
        Json.parse(ScriptScheduler.atEvent(time, times)) as Map<String, Any?>

    /**
     * Do Not Disturb as you set it ([mode]: off, priority, alarms), waiting for Android to apply it.
     * From the shell: since Android 15 an app's own changes are a mode of its own, beside yours.
     */
    private fun youSet(mode: String, filter: Int) {
        shell("cmd notification set_dnd $mode")
        dndIs(filter)
    }

    private fun dndIs(filter: Int) {
        val until = System.currentTimeMillis() + 3_000
        while (nm.currentInterruptionFilter != filter && System.currentTimeMillis() < until) Thread.sleep(
            50
        )
        assertEquals(filter, nm.currentInterruptionFilter)
    }

    /** The daily times of night-dnd and night-work as they come, from their `@at` lines. */
    private val night = listOf("07:00", "23:00")

    /** The event of a run after the phone started, as `@on boot` gives it. */
    private val boot = mapOf<String, Any?>("name" to "boot", "uptime" to 42)

    /** Runs [block] with Do Not Disturb access and Do Not Disturb off, and leaves both as they were. */
    private fun withDnd(block: () -> Unit) {
        val had = nm.isNotificationPolicyAccessGranted
        shell("cmd notification allow_dnd ${context.packageName}")
        try {
            // Kolahal's own off too: one left on would keep it on, whatever the shell sets.
            nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
            youSet("off", android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
            block()
        } finally {
            nm.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
            shell("cmd notification set_dnd off")
            // Do Not Disturb access as it was.
            if (!had) shell("cmd notification disallow_dnd ${context.packageName}")
        }
    }

    /** Night Do Not Disturb: on at its evening time and off in the morning, but only what it turned on. */
    @Test
    fun nightDndTurnsOffOnlyWhatItTurnedOn() = withDnd {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        val alarms = android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS
        run("night-dnd.lua", event = at("23:00", night))
        dndIs(priority)
        assertEquals("Do Not Disturb on until 07:00", only().first)
        // A second run the same night changes nothing.
        run("night-dnd.lua", event = at("23:00", night))
        assertEquals(0, lines().size)
        run("night-dnd.lua", event = at("07:00", night))
        dndIs(all)
        assertEquals("Do Not Disturb off", only().first)
        assertNull(store.get("on"))

        // On already at night: yours, left alone at both times.
        youSet("alarms", alarms)
        run("night-dnd.lua", event = at("23:00", night))
        run("night-dnd.lua", event = at("07:00", night))
        dndIs(alarms)
        assertEquals(0, lines().size)

        // Run by hand: what it will do.
        run("night-dnd.lua")
        assertEquals("Do Not Disturb alarms", only().first)
    }

    /**
     * Night Do Not Disturb at the daily times you set, with nothing changed in its code: counting
     * from noon, the first turns it on and the second off, on either side of midnight. A run at
     * 23:30 once did nothing, as only 23:00 was its night time.
     */
    @Test
    fun nightDndFollowsItsDailyTimes() = withDnd {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        for ((on, off) in listOf("23:30" to "07:00", "00:30" to "06:30", "21:00" to "09:15")) {
            val times = listOf(on, off).sorted()
            run("night-dnd.lua", event = at(on, times))
            dndIs(priority)
            assertEquals("$on to $off", "Do Not Disturb on until $off", only().first)
            run("night-dnd.lua", event = at(off, times))
            dndIs(all)
            assertEquals("$on to $off", "Do Not Disturb off", only().first)
            assertNull(store.get("on"))
        }
        // An event from before event.times: the times of its @at line.
        run("night-dnd.lua", event = mapOf("name" to "at", "time" to "23:00"))
        dndIs(priority)
        run("night-dnd.lua", event = mapOf("name" to "at", "time" to "07:00"))
        dndIs(all)
    }

    /** The phone was off at the morning time: its start turns Do Not Disturb off, but not before that time. */
    @Test
    fun nightDndEndsWhenThePhoneStartsAfterItsMorningTime() = withDnd {
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        run("night-dnd.lua", event = at("23:00", night))
        dndIs(priority)
        // A start in the night leaves it on.
        run("night-dnd.lua", event = boot)
        dndIs(priority)
        assertEquals(0, lines().size)
        // The morning time passed while the phone was off.
        store.set("until", (System.currentTimeMillis() / 1000 - 60).toString())
        run("night-dnd.lua", event = boot)
        dndIs(all)
        assertEquals("Do Not Disturb off", only().first)
        assertNull(store.get("on"))
        // Nothing of its own is on: a start changes nothing.
        youSet("alarms", android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS)
        run("night-dnd.lua", event = boot)
        dndIs(android.app.NotificationManager.INTERRUPTION_FILTER_ALARMS)
        assertEquals(0, lines().size)
    }

    /**
     * Night work profile, with `device.work` and `device.setWork` standing in for a work profile
     * (the emulator has none), its state kept in the script's store between runs.
     */
    private fun runWork(event: Map<String, Any?>?, canSet: Boolean = true) {
        lines().forEach { logs.delete(it.id) }
        val entry = library.entries.single { it.file == "night-work.lua" }
        val stub = """
            device.work = function() return store.get("_work") end
            device.setWork = function(on)
              if not $canSet then return false end
              store.set("_work", on and "on" or "paused")
              return true
            end
        """.trimIndent()
        val host = HostApi(context, name, scriptId = id, notifyEnabled = false)
        runBlocking {
            ScriptEngine.forLang(entry.lang).run(
                stub + "\n" + library.code(entry),
                name,
                host,
                10_000,
                false,
                emptyList(),
                event
            )
        }
        host.flush()
    }

    @Test
    fun nightWorkResumesOnlyWhatItPaused() {
        store.set("_work", "on")
        runWork(at("23:00", night))
        assertEquals("paused", store.get("_work"))
        assertEquals("Work profile paused until 07:00", only().first)
        runWork(at("07:00", night))
        assertEquals("on", store.get("_work"))
        assertEquals("Work profile on", only().first)

        // Paused already at night: yours, left alone at both times.
        store.set("_work", "paused")
        runWork(at("23:00", night))
        runWork(at("07:00", night))
        assertEquals("paused", store.get("_work"))
        assertEquals(0, lines().size)

        // No work profile: nothing to do.
        store.set("_work", null)
        runWork(at("23:00", night))
        assertEquals(0, lines().size)
        runWork(null)
        assertEquals("No work profile on this phone", only().first)

        // Android said no: it says why, and remembers nothing.
        store.set("_work", "on")
        runWork(at("23:00", night), canSet = false)
        assertEquals(
            Triple(
                "Couldn't pause the work profile",
                "Kolahal must be the default launcher (type home), with Alarms & reminders allowed",
                StyledText.ColorRole.BAD
            ), only()
        )
        assertNull(store.get("paused"))
    }

    /** Night work profile at the daily times you set: counting from noon, the first pauses it and the second resumes it. */
    @Test
    fun nightWorkFollowsItsDailyTimes() {
        for ((on, off) in listOf("23:30" to "07:00", "00:30" to "06:30")) {
            val times = listOf(on, off).sorted()
            store.set("_work", "on")
            runWork(at(on, times))
            assertEquals("paused", store.get("_work"))
            assertEquals("$on to $off", "Work profile paused until $off", only().first)
            runWork(at(off, times))
            assertEquals("on", store.get("_work"))
            assertEquals("$on to $off", "Work profile on", only().first)
        }
    }

    /** The phone was off at the morning time: its start resumes the work profile, and tries again at the next one if refused. */
    @Test
    fun nightWorkEndsWhenThePhoneStartsAfterItsMorningTime() {
        store.set("_work", "on")
        runWork(at("23:00", night))
        runWork(boot)
        assertEquals("paused", store.get("_work"))
        assertEquals(0, lines().size)

        store.set("until", (System.currentTimeMillis() / 1000 - 60).toString())
        runWork(boot, canSet = false)
        assertEquals("paused", store.get("_work"))
        assertEquals("Couldn't resume the work profile", only().first)
        runWork(boot)
        assertEquals("on", store.get("_work"))
        assertEquals("Work profile on", only().first)
        assertNull(store.get("paused"))
        assertNull(store.get("until"))
    }

    /** The emulator has no work profile: device.work() says so with nil. */
    @Test
    fun noWorkProfileIsNil() {
        val host = HostApi(context, name, scriptId = id, notifyEnabled = false)
        runBlocking {
            ScriptEngine.forLang(com.mtwabpin.kolahal.data.ScriptLang.LUA)
                .run("log(tostring(device.work()))", name, host, 10_000, false, emptyList(), null)
        }
        host.flush()
        assertEquals("nil", only().first)
    }

    /** A tap on one of Quick toggles' switches, as the widgets page starts it. The word is the switch's `args`. */
    private val switchTap = mapOf("name" to "action", "widget" to true)

    /** The switches Quick toggles last showed: each label with its state. */
    private fun switches(): List<Pair<Any?, Any?>> =
        ((shown() as Map<*, *>)["items"] as List<*>).map { (it as Map<*, *>).let { s -> s["label"] to s["on"] } }

    /**
     * Quick toggles, with Do Not Disturb and the work profile standing in, their state kept in the
     * script's store between runs. A tap changes the thing and shows its new state. A change that
     * didn't work still shows the state as it is, and then fails the run.
     */
    @Test
    fun quickTogglesShowTheStateAfterEachTap() {
        // _noAccess: Kolahal has no Do Not Disturb access. _yours: you turned Do Not Disturb on, so
        // Kolahal's "off" changes nothing. _refuse: Android refuses to pause or resume.
        val standIns = """
            device.dnd = function() return store.get("_dnd") or "off" end
            device.setDnd = function(mode)
              if store.get("_noAccess") then return false end
              if not store.get("_yours") then store.set("_dnd", mode == "on" and "priority" or mode) end
              return true
            end
            device.work = function() return store.get("_work") end
            device.setWork = function(on)
              if store.get("_refuse") then return false end
              store.set("_work", on and "on" or "paused")
              return true
            end
            sleep = function() end
        """.trimIndent() + "\n" + luaKeepsShown

        fun tap(word: String) = run("quick-toggles.lua", word, event = switchTap, before = standIns)

        /** Taps [word]'s switch, and checks that the run fails with [why]. */
        fun fails(word: String, why: String) {
            val message = runCatching { tap(word) }.exceptionOrNull()?.message.orEmpty()
            assertTrue(message, message.contains(why))
        }

        // No work profile: the one switch. A run for the widgets page logs nothing.
        run("quick-toggles.lua", event = forWidget, before = standIns)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(
            mapOf(
                "items" to listOf(
                    mapOf(
                        "label" to "Do Not Disturb",
                        "icon" to "moon",
                        "on" to false,
                        "tap" to mapOf("args" to "dnd")
                    )
                ),
                "staleAfter" to 60.0,
            ),
            shown(),
        )
        // A tap on a switch that isn't there changes nothing.
        tap("work")
        assertEquals(listOf("Do Not Disturb" to false), switches())

        store.set("_work", "on")
        tap("dnd")
        assertEquals("priority", store.get("_dnd"))
        assertEquals(listOf("Do Not Disturb" to true, "Work profile" to true), switches())
        tap("work")
        assertEquals("paused", store.get("_work"))
        assertEquals(listOf("Do Not Disturb" to true, "Work profile" to false), switches())
        tap("dnd")
        tap("work")
        assertEquals(listOf("off", "on"), listOf(store.get("_dnd"), store.get("_work")))
        // No tap logs a line.
        assertEquals(emptyList<LogEntry>(), lines())

        // Without Do Not Disturb access the switch stays as it is, and the run fails with what to do.
        store.set("_noAccess", "1")
        fails("dnd", "Kolahal needs Do Not Disturb access: type allow dnd")
        assertEquals(listOf("Do Not Disturb" to false, "Work profile" to true), switches())
        store.set("_noAccess", null)
        // Do Not Disturb that you turned on outside Kolahal stays on.
        store.set("_dnd", "alarms")
        store.set("_yours", "1")
        fails("dnd", "Do Not Disturb is still on")
        assertEquals(listOf("Do Not Disturb" to true, "Work profile" to true), switches())
        store.set("_yours", null)
        store.set("_dnd", null)
        // Android refuses to pause, and then to resume.
        store.set("_refuse", "1")
        fails("work", "Couldn't pause the work profile")
        assertEquals(listOf("Do Not Disturb" to false, "Work profile" to true), switches())
        store.set("_work", "paused")
        fails("work", "Couldn't resume the work profile")
        assertEquals(listOf("Do Not Disturb" to false, "Work profile" to false), switches())

        // Run by hand, it logs both states. A word that is no switch gets the usage.
        run("quick-toggles.lua", before = standIns)
        assertEquals(
            Triple("Quick toggles", "Do Not Disturb off\nWork profile paused", null),
            only()
        )
        run("quick-toggles.lua", "wifi", before = standIns)
        assertEquals(
            Triple(
                "Usage: plugin run quick-toggles [dnd|work]",
                null,
                StyledText.ColorRole.MUTED
            ), only()
        )
    }

    /**
     * Quick toggles as it runs for real: placed on the widgets page, with what its `@uses` line
     * names allowed, as after an install. The run that placing asks for shows the switch, and a
     * tap's run switches Do Not Disturb. Without Do Not Disturb access, a tap's run still shows the
     * state as it is and then fails: the card has the error, until a tap that works.
     */
    @Test
    fun placedQuickTogglesSwitchForReal() {
        val t = TestScriptWidgets("libq")
        val had = nm.isNotificationPolicyAccessGranted
        shell("cmd notification allow_dnd ${context.packageName}")
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        try {
            nm.setInterruptionFilter(all)
            youSet("off", all)
            val s = t.place(
                t.create(
                    "toggles",
                    library.code(library.entries.single { it.file == "quick-toggles.lua" })
                )
            )

            fun state() = t.stored(s.name)
            fun switches() = (state().spec as WidgetSpec.Toggles).items.map { it.label to it.on }

            // A tap on the switch, as the widgets page starts it.
            fun tap() = runBlocking {
                ScriptRun.run(
                    context,
                    workDataOf(
                        ScriptWorker.KEY_SCRIPT_ID to s.id,
                        ScriptWorker.KEY_INTERACTIVE to true,
                        ScriptWorker.KEY_ARGS to arrayOf("dnd"),
                        ScriptWorker.KEY_EVENT to "{\"name\":\"action\",\"widget\":true}",
                    ),
                )
            }
            // The emulator has no work profile, so there is the one switch.
            assertNull(state().error)
            assertEquals(listOf("Do Not Disturb" to false), switches())
            assertEquals(60, state().spec!!.base.staleAfter)

            tap()
            assertEquals(priority, nm.currentInterruptionFilter)
            assertEquals(listOf("Do Not Disturb" to true), switches())
            tap()
            assertEquals(all, nm.currentInterruptionFilter)
            assertEquals(listOf("Do Not Disturb" to false), switches())

            // Without Do Not Disturb access the change can't be made.
            shell("cmd notification disallow_dnd ${context.packageName}")
            waitUntil("Do Not Disturb access is still there") { !nm.isNotificationPolicyAccessGranted }
            val before = state()
            tap()
            val after = state()
            assertEquals(all, nm.currentInterruptionFilter)
            assertEquals(listOf("Do Not Disturb" to false), switches())
            // The script showed the state again before it failed, so the content's time moved.
            assertTrue(
                "set at ${after.setAt}, before the tap ${before.setAt}",
                after.setAt > before.setAt
            )
            // The tap's run is noted for the card, with its error: the card says "Failed".
            assertTrue(
                after.error.orEmpty(),
                after.error.orEmpty()
                    .contains("Kolahal needs Do Not Disturb access: type allow dnd")
            )
            assertTrue(
                "tried at ${after.triedAt}, set at ${after.setAt}",
                after.triedAt >= after.setAt
            )
            val status = t.scripts.byId(s.id)!!.lastStatus.orEmpty()
            assertTrue(status, status.startsWith("error: Couldn't change Do Not Disturb"))

            // With the access back, a tap that works forgets the error.
            shell("cmd notification allow_dnd ${context.packageName}")
            waitUntil("Do Not Disturb access didn't come back") { nm.isNotificationPolicyAccessGranted }
            tap()
            assertNull(state().error)
            assertEquals(listOf("Do Not Disturb" to true), switches())
        } finally {
            shell("cmd notification allow_dnd ${context.packageName}")
            nm.setInterruptionFilter(all)
            shell("cmd notification set_dnd off")
            // Do Not Disturb access as it was.
            if (!had) shell("cmd notification disallow_dnd ${context.packageName}")
            t.close()
            // The failed run's error line is the test's own.
            logs.recent(limit = 200)
                .filter { it.source.orEmpty().startsWith("libq") || it.text.startsWith("libq") }
                .forEach { logs.delete(it.id) }
        }
    }

    /** Quick toggles' first switch turns the phone's real Do Not Disturb on and off, and waits until Android has done it. */
    @Test
    fun quickTogglesSwitchDoNotDisturb() {
        val had = nm.isNotificationPolicyAccessGranted
        shell("cmd notification allow_dnd ${context.packageName}")
        val all = android.app.NotificationManager.INTERRUPTION_FILTER_ALL
        val priority = android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
        try {
            // Kolahal's own off too: one left on would keep it on, whatever the shell sets.
            nm.setInterruptionFilter(all)
            youSet("off", all)
            run("quick-toggles.lua", "dnd", event = switchTap, before = luaKeepsShown)
            assertEquals(priority, nm.currentInterruptionFilter)
            // The emulator has no work profile, so this is the one switch. It is on by the time the script shows it.
            assertEquals(listOf("Do Not Disturb" to true), switches())
            run("quick-toggles.lua", "dnd", event = switchTap, before = luaKeepsShown)
            assertEquals(all, nm.currentInterruptionFilter)
            assertEquals(listOf("Do Not Disturb" to false), switches())
            assertEquals(emptyList<LogEntry>(), lines())
        } finally {
            nm.setInterruptionFilter(all)
            shell("cmd notification set_dnd off")
            // Do Not Disturb access as it was.
            if (!had) shell("cmd notification disallow_dnd ${context.packageName}")
        }
    }
}
