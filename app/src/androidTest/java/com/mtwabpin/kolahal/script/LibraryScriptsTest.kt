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

    /** The widget counts to the nearest date: its label is "To 20 December" ("To 20 Dec 2027" in another year), and its bar starts on the day it was saved. */
    @Test
    fun countdownsWidgetSaysToTheDay() {
        val today = LocalDate.now()
        val trip = today.plusDays(30)
        run("countdown.lua", "add $trip Trip", before = luaKeepsShown)
        val shown = shown() as Map<*, *>
        val day = trip.format(
            java.time.format.DateTimeFormatter.ofPattern(
                if (trip.year == today.year) "d MMMM" else "d MMM yyyy",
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
                            // The date has its year when it isn't this one.
                            if (party.year == today.year) "MMM EEEE" else "MMM yyyy EEEE",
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
        "do local show, write = page.show, page.log; " +
                "page = { show = function(d) store.set('_page', json.encode(d)); return show(d) end, log = write } end\n"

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

    /** The page the last run handed to `page.show`, with every number as a double. It is forgotten once read. */
    private fun pageShown(): Map<*, *> {
        val page = doubles(Json.parse(store.get("_page")!!)) as Map<*, *>
        store.set("_page", null)
        return page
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

    /**
     * Wiktionary's pronunciation, from the entry's own section: the one between slashes before a closer
     * one in brackets, and the one of the language that shows. A word whose entry has none, or for
     * which that request fails, shows without it. A ’ typed for ' finds the word.
     */
    @Test
    fun wiktionaryShowsThePronunciation() {
        val meanings =
            """{"en":[{"partOfSpeech":"Noun","language":"English","definitions":[{"definition":"A breed"}]}],""" +
                    """"de":[{"partOfSpeech":"Noun","language":"German","definitions":[{"definition":"dog"}]}]}"""
        val sections =
            """{"parse":{"sections":[{"level":"2","line":"English","index":"1"},{"level":"3","line":"Etymology","index":"2"},""" +
                    """{"level":"4","line":"Pronunciation","index":"3"},{"level":"2","line":"German","index":"4"},{"level":"3","line":"Noun","index":"5"}]}}"""

        // Answers the meanings, then the sections, then a section's text; [sections] or [text] null: that request fails.
        fun net(sections: String?, text: String?) = """
            const http = { get: async (url) => {
              store.set('_asked', (store.get('_asked') || '') + url + '\n');
              const body = url.includes('/page/definition/') ? ${Json.stringify(meanings)}
                : url.includes('prop=sections') ? ${sections?.let(Json::stringify)}
                : ${text?.let { Json.stringify(Json.stringify(mapOf("parse" to mapOf("text" to it)))) }};
              if (body === null) throw new Error('offline');
              return { ok: true, status: 200, body };
            } };
        """.trimIndent() + "\n"

        // The addresses the last run asked for.
        var asked = emptyList<String>()

        /** Runs it for [word] in [lang]: the titles logged. */
        fun titles(word: String, lang: String, before: String): List<String> {
            store.set("_asked", null)
            run("wiktionary.js", word, options = mapOf("lang" to lang), before = before)
            asked = store.get("_asked")!!.trim().lines()
            return lines().map { StyledText.plain(it.text) }
        }

        fun ipa(vararg sounds: String) = sounds.joinToString("", "<ul><li>", "</li></ul>") { "<span class=\"IPA nowrap\" lang=\"en\">$it</span>" }
        val rest = listOf("noun  A breed", "1 more language on Wiktionary")

        assertEquals(listOf("dog's  /dɒɡz/  English") + rest, titles("dog’s", "English", net(sections, ipa("[dɒːɡz]", "/dɒɡz/", "/dɔɡz/"))))
        val wiki = "https://en.wiktionary.org"
        assertEquals(
            listOf(
                "$wiki/api/rest_v1/page/definition/dog's",
                "$wiki/w/api.php?action=parse&page=dog's&prop=sections&format=json&formatversion=2",
                "$wiki/w/api.php?action=parse&page=dog's&prop=text&section=3&format=json&formatversion=2",
            ),
            asked,
        )
        // Only one in brackets.
        assertEquals("dog  [dɒːɡ]  English", titles("dog", "English", net(sections, ipa("[dɒːɡ]"))).first())
        // The German entry has no pronunciation, so English's isn't shown for it, nor asked for.
        assertEquals("dog  German", titles("dog", "German", net(sections, ipa("/dɒɡ/"))).first())
        assertEquals(2, asked.size)
        // A section with none in it.
        assertEquals("dog  English", titles("dog", "English", net(sections, "<p>Rhymes: -ɒɡ</p>")).first())

        // The request fails, for the sections and then for the text: the word and its meanings, and no error.
        assertEquals(listOf("dog  English") + rest, titles("dog", "English", net(null, null)))
        assertEquals(listOf("dog  English") + rest, titles("dog", "English", net(sections, null)))
        assertEquals(3, asked.size)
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
     * A habit as Habits keeps it: its first day, [first] days back, and a digit a day from that one to
     * the last day done, 1 for each of [done] (in days back) and 0 for any other.
     */
    private fun habit(id: Int, name: String, first: Long, vararg done: Long): Map<String, Any> = mapOf(
        "id" to id,
        "name" to name,
        "from" to LocalDate.now().minusDays(first).toString(),
        "marks" to if (done.isEmpty()) "" else (first downTo done.min()).joinToString("") { if (it in done) "1" else "0" },
    )

    /** Puts [habits] in the store, in this order, in place of any there. */
    private fun keepHabits(vararg habits: Map<String, Any>) = store.set("habits", Json.stringify(habits.toList()))

    /** Checks that the store has [habits], in this order, and no other. */
    private fun assertHabits(vararg habits: Map<String, Any>) =
        assertEquals(doubles(habits.toList()), doubles(Json.parse(store.get("habits")!!)))

    /** The days of a habit's widget from the habit's first, [first] days back, the oldest first: 1 for a day done. */
    private fun dots(first: Long, vararg done: Long) = (first downTo 0L).map { if (it in done) 1.0 else 0.0 }

    /** A tap on a widget, as the widgets page starts it, with the label of the card's tap. */
    private fun tapped(label: String) = mapOf("name" to "action", "label" to label, "widget" to true)

    /** What opens the month of the habit with this [id], in a card's or a row's menu. */
    private fun monthOf(id: Int) = mapOf("label" to "Month", "args" to "month @$id", "page" to "plugin")

    /** A day as Habits writes it: "8 Dec". */
    private fun dayMonth(d: LocalDate) =
        d.format(java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH))

    /**
     * Habits with a habit's name as its `show` option: the streak is the days in a row up to today, or
     * up to yesterday while today is open. The widget has a dot for each of the last 35 days, the
     * oldest first. A tap marks today done and logs nothing. Typed, a mark logs the streak.
     */
    @Test
    fun habitsShowsOneHabitsDaysInARow() {
        val today = LocalDate.now()
        val exercise = mapOf("show" to "Exercise")
        fun card() = shown() as Map<*, *>

        // Nothing is done yet: the habit starts today, so its widget has today's dot alone.
        run("habits.lua", "add Read")
        run("habits.lua", "add Exercise", options = exercise, before = luaKeepsShown)
        assertEquals(Triple("Added Exercise as #2", "'habits done 2' marks it done today", null), only())
        assertEquals(
            listOf("0 days", "Exercise", listOf(0.0), "dots", null),
            card().let { listOf(it["value"], it["label"], it["points"], it["style"], it["color"]) })
        assertHabits(habit(1, "Read", 0), habit(2, "Exercise", 0))

        // Two days in a row up to yesterday, and one before a missed day: the streak is 2 while today is open.
        keepHabits(habit(1, "Read", 0), habit(2, "Exercise", 4, 4, 2, 1))
        run("habits.lua", event = forWidget, options = exercise, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        val shownCard = card()
        assertEquals(
            mapOf(
                "kind" to "chart",
                "style" to "dots",
                "title" to "Habits",
                "icon" to "check",
                "value" to "2 days",
                "label" to "Exercise",
                "summary" to "Exercise, 2 days in a row",
                "points" to dots(4, 4, 2, 1),
                "tap" to mapOf("args" to "done @2", "label" to "Done today"),
                // Its menu: Done today (or Undo), its month, which opens the page at once, and the page of all habits.
                "menu" to listOf(
                    mapOf("label" to "Done today", "args" to "done @2"),
                    monthOf(2),
                    mapOf("label" to "All habits", "args" to "days", "page" to "plugin"),
                ),
            ),
            shownCard - "staleAfter",
        )
        // Its content is old at midnight, and after 15 minutes at most: the widgets page then runs it
        // for the new day when the card is next seen.
        val toMidnight = java.time.Duration.between(java.time.LocalDateTime.now(), today.plusDays(1).atStartOfDay()).seconds
        assertEquals(maxOf(60L, minOf(900L, toMidnight)).toDouble(), shownCard["staleAfter"] as Double, 5.0)

        // The tap marks today done: the streak is 3, in the good color, and nothing is logged. The other habit stays as it was.
        run("habits.lua", "done @2", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(
            listOf("3 days", dots(4, 4, 2, 1, 0), "good", "Done today", "Exercise, 3 days in a row, done today"),
            card().let { listOf(it["value"], it["points"], it["color"], it["note"], it["summary"]) })
        assertHabits(habit(1, "Read", 0), habit(2, "Exercise", 4, 4, 2, 1, 0))
        // "done" again, from a card not yet drawn anew, changes nothing. (The card's tap is Undo now: habitsUndoTakesOnlyTodayBack.)
        run("habits.lua", "done @2", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals("3 days", card()["value"])
        assertHabits(habit(1, "Read", 0), habit(2, "Exercise", 4, 4, 2, 1, 0))

        // Typed, it marks and unmarks today too, by the habit's number, and says so in the log.
        run("habits.lua", "undo 2", options = exercise, before = luaKeepsShown)
        assertEquals(Triple("Took today's mark from Exercise", null, null), only())
        assertEquals(
            listOf("2 days", null, null),
            card().let { listOf(it["value"], it["color"], it["note"]) })
        assertHabits(habit(1, "Read", 0), habit(2, "Exercise", 4, 4, 2, 1))
        run("habits.lua", "undo 2")
        assertEquals("Exercise isn't done today", only().first)
        run("habits.lua", "done 2")
        assertEquals(Triple("Exercise done today", "3 days in a row", null), only())
        run("habits.lua", "done 2")
        assertEquals("Exercise is already done today", only().first)
        run("habits.lua", "skip")
        assertEquals(
            Triple(
                "Usage: habits [add|rm|done|undo|month|set|days|months]",
                "habits add <name>\nhabits rm|done|undo <n>\nhabits month <n> [YYYY-MM]\nhabits set <n> <YYYY-MM-DD> <done|clear>",
                StyledText.ColorRole.MUTED,
            ), only()
        )

        // Yesterday was missed: the streak starts again, with "day" for one. The habit began 40 days
        // ago, and its widget shows the last 35 days.
        keepHabits(habit(2, "Exercise", 40, 40, 30, 3, 2))
        run("habits.lua", event = forWidget, options = exercise, before = luaKeepsShown)
        assertEquals("0 days", card()["value"])
        run("habits.lua", "done @2", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals(
            listOf("1 day", dots(34, 30, 3, 2, 0)),
            card().let { listOf(it["value"], it["points"]) })
        // Every day done is kept, for the page: the one 40 days ago too.
        assertHabits(habit(2, "Exercise", 40, 40, 30, 3, 2, 0))
    }

    /**
     * Habits' checklist: a row for each habit, with its checkbox and its streak. On a new day every
     * checkbox is open again: a streak up to yesterday goes on, and one that missed yesterday is over.
     * A tap on a row marks it, all done is the good color, and a tap on a habit that is gone shows
     * the list as it is.
     */
    @Test
    fun habitsChecklistStartsEachDayOpen() {
        fun row(id: Int, name: String, streak: String, done: Boolean) = mapOf(
            "title" to name, "trailing" to streak, "done" to done,
            "tap" to if (done) mapOf("args" to "undo @$id", "label" to "Undo") else mapOf("args" to "done @$id", "label" to "Done today"),
            "menu" to listOf(monthOf(id)),
        )

        fun card(title: String, vararg rows: Map<String, Any>, color: String? = null) = listOfNotNull(
            "title" to title, "icon" to "check", color?.let { "color" to it },
            "items" to rows.toList(),
            "empty" to "No habits yet. Tap to add one",
            "tap" to mapOf("args" to "days", "page" to "plugin", "label" to "Open the habits"),
        ).toMap()

        fun shownCard() = (shown() as Map<*, *>) - "staleAfter"

        // As yesterday left them: Read done three days in a row up to it, Floss last done the day before.
        keepHabits(habit(1, "Read", 3, 3, 2, 1), habit(2, "Floss", 2, 2))
        run("habits.lua", event = forWidget, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(card("Today · 0 of 2", row(1, "Read", "3 days", false), row(2, "Floss", "0 days", false)), shownCard())

        run("habits.lua", "done @1", event = tapped("Done today"), before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(card("Today · 1 of 2", row(1, "Read", "4 days", true), row(2, "Floss", "0 days", false)), shownCard())
        run("habits.lua", "done @2", event = tapped("Done today"), before = luaKeepsShown)
        val all = card("Today · 2 of 2", row(1, "Read", "4 days", true), row(2, "Floss", "1 day", true), color = "good")
        assertEquals(all, shownCard())
        run("habits.lua", "done @9", event = tapped("Done today"), before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(all, shownCard())

        // Typed, the list has each habit's number.
        run("habits.lua")
        assertEquals("Habits: 2 of 2 done today", only().first)
        assertEquals(
            listOf("#\tHabit\tToday\tStreak", "1\tRead\t✓\t4 days", "2\tFloss\t✓\t1 day"),
            StyledText.plain(only().second!!).lines(),
        )
    }

    /**
     * A widget whose `show` option is a habit's name finds it in any case. A name that no habit has
     * (it was removed, or is spelled another way) says so, and a tap opens the page.
     */
    @Test
    fun habitsShowFindsTheHabitByItsName() {
        keepHabits(habit(1, "Read", 1, 1), habit(2, "Exercise", 0))
        fun shows(name: String): Map<*, *> {
            run("habits.lua", event = forWidget, options = mapOf("show" to name), before = luaKeepsShown)
            return shown() as Map<*, *>
        }
        assertEquals("Read", shows("Read")["label"])
        assertEquals("Exercise", shows(" exercise ")["label"])
        assertEquals("Today · 0 of 2", shows("Checklist")["title"])
        assertEquals("Today · 0 of 2", shows("")["title"])
        assertEquals(
            mapOf(
                "title" to "Habits", "icon" to "check",
                "empty" to "No habit named Swim. Change it in Settings",
                "tap" to mapOf("args" to "days", "page" to "plugin", "label" to "Open the habits"),
            ),
            shows("Swim") - "items" - "staleAfter",
        )
    }

    /**
     * Habits' Undo: once today is done, a tap on a habit's card takes the mark away. The streak, the
     * dots and the habit's first day are then as they were before the mark, and the next tap marks
     * today again. Only today changes: a streak longer than the card's 35 days keeps every day.
     */
    @Test
    fun habitsUndoTakesOnlyTodayBack() {
        val exercise = mapOf("show" to "Exercise")

        // Without staleAfter, the seconds to midnight, which go down from run to run (habitsShowsOneHabitsDaysInARow checks it).
        fun card() = (shown() as Map<*, *>) - "staleAfter"
        fun parts(card: Map<*, *>) =
            listOf(card["value"], card["points"], card["color"], card["note"], card["tap"])

        val mark = mapOf("args" to "done @1", "label" to "Done today")
        val undo = mapOf("args" to "undo @1", "label" to "Undo")

        // A habit begun 10 days ago, done 4, 2 and 1 days back: 2 days in a row while today is open.
        keepHabits(habit(1, "Exercise", 10, 4, 2, 1))
        run("habits.lua", event = forWidget, options = exercise, before = luaKeepsShown)
        val open = card()
        assertEquals(listOf("2 days", dots(10, 4, 2, 1), null, null, mark), parts(open))

        // Done: 3 in a row, today's dot filled, and a tap on the card is Undo now.
        run("habits.lua", "done @1", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals(listOf("3 days", dots(10, 4, 2, 1, 0), "good", "Done today", undo), parts(card()))

        // Undo: the card is as it was before the mark, its days and its first day too, and nothing is logged.
        run("habits.lua", "undo @1", event = tapped("Undo"), options = exercise, before = luaKeepsShown)
        assertEquals(emptyList<LogEntry>(), lines())
        assertEquals(open, card())
        assertHabits(habit(1, "Exercise", 10, 4, 2, 1))
        // An undo with today open changes nothing.
        run("habits.lua", "undo @1", event = tapped("Undo"), options = exercise, before = luaKeepsShown)
        assertEquals(open, card())
        assertHabits(habit(1, "Exercise", 10, 4, 2, 1))
        // The next tap marks today again.
        run("habits.lua", "done @1", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals(listOf("3 days", dots(10, 4, 2, 1, 0), "good", "Done today", undo), parts(card()))

        // 50 days in a row up to yesterday: a mark and an undo keep every one of them, and the card
        // shows its 35 days, the last one open.
        val fifty = (50L downTo 1L).toList().toLongArray()
        keepHabits(habit(1, "Exercise", 60, *fifty))
        run("habits.lua", "done @1", event = tapped("Done today"), options = exercise, before = luaKeepsShown)
        assertEquals("51 days", card()["value"])
        run("habits.lua", "undo @1", event = tapped("Undo"), options = exercise, before = luaKeepsShown)
        assertEquals(listOf("50 days", List(34) { 1.0 } + 0.0, mark),
            card().let { listOf(it["value"], it["points"], it["tap"]) })
        assertHabits(habit(1, "Exercise", 60, *fifty))
    }

    /**
     * Habits' Set a day: a day set done far back makes it the habit's first; cleared again, the first
     * day is the oldest day done after it, so the days between don't count as missed. The page's form
     * gives the day and its state, and a day after today is refused.
     */
    @Test
    fun habitsDaySetBackAndClearedLeavesNoMissedDays() {
        val back = LocalDate.now().minusDays(20)
        run("habits.lua", "add Exercise")
        run("habits.lua", "done 1")
        assertHabits(habit(1, "Exercise", 0, 0))
        run("habits.lua", "set 1 $back done")
        assertEquals(Triple("Exercise on ${dayMonth(back)} ${back.year}: done", "Streak 1 day, longest 1 day", null), only())
        assertHabits(habit(1, "Exercise", 20, 20, 0))
        run("habits.lua", "set 1 $back clear", options = mapOf("show" to "Exercise"), before = luaKeepsShown)
        assertEquals("Exercise on ${dayMonth(back)} ${back.year}: not done", only().first)
        assertHabits(habit(1, "Exercise", 0, 0))
        // The card has today's dot alone, done.
        assertEquals(listOf(1.0), (shown() as Map<*, *>)["points"])

        fun form(day: LocalDate, state: String) = onPage + ("values" to mapOf("day" to day.toString(), "state" to state))
        run("habits.lua", "set @1", event = form(back, "done"))
        assertHabits(habit(1, "Exercise", 20, 20, 0))
        run("habits.lua", "set @1", event = form(back, "clear"))
        assertHabits(habit(1, "Exercise", 0, 0))
        run("habits.lua", "set @1", event = form(LocalDate.now().plusDays(1), "done"))
        assertEquals("Not after today", only().first)
        assertHabits(habit(1, "Exercise", 0, 0))
    }

    /**
     * A habit's month on Habits' page: a dot a day from its first day to today or the month's end, and
     * its streaks, whose tap marks today on this month's page only. Previous goes back to the month
     * the habit began in, and next as far as this month. Typed, the month is a grid in the log.
     */
    @Test
    fun habitsPageShowsAHabitsMonth() {
        val today = LocalDate.now()
        val first = today.minusDays(40)
        val thisMonth = java.time.YearMonth.from(today)
        val done = mutableSetOf(40L, 39L, 38L, 2L, 1L)
        fun days(n: Int) = if (n == 1) "1 day" else "$n days"
        fun name(m: java.time.YearMonth) = m.month.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.ENGLISH)

        // The dots of month [m]: the days of it from the habit's first up to today.
        fun dotsOf(m: java.time.YearMonth) = (40L downTo 0L)
            .filter { java.time.YearMonth.from(today.minusDays(it)) == m }
            .map { if (it in done) 1.0 else 0.0 }

        /** Checks the page that the last run showed: [m] of the habit, with its streak and what a tap on it does. */
        fun check(m: java.time.YearMonth, streak: String, label: String, tap: Map<String, String>?) {
            val page = pageShown()
            val points = dotsOf(m)
            val figure = "${points.count { it == 1.0 }} of ${days(points.size)}"
            assertEquals("Exercise", page["title"])
            assertEquals("${name(m)} ${m.year}, $figure done", page["subtitle"])
            assertEquals(mapOf("args" to "month @1 $m"), page["refresh"])
            val (chart, stat) = (page["cards"] as List<*>).map { it as Map<*, *> }
            assertEquals(
                mapOf(
                    "kind" to "chart", "size" to "4x4", "style" to "dots", "points" to points, "min" to 0.0, "max" to 1.0,
                    "last" to minOf(m.atEndOfMonth(), today).toString(), "summary" to "Done on $figure of ${name(m)}.",
                ),
                chart,
            )
            assertEquals(
                listOf(streak, label, listOf(mapOf("value" to "3 days", "label" to "longest")), tap),
                listOf(stat["value"], stat["label"], stat["more"], stat["tap"]),
            )
            fun turn(to: java.time.YearMonth) = mapOf("label" to name(to), "args" to "month @1 $to")
            assertEquals(if (m > java.time.YearMonth.from(first)) turn(m.minusMonths(1)) else null, page["previous"])
            assertEquals(if (m < thisMonth) turn(m.plusMonths(1)) else null, page["next"])
        }

        keepHabits(habit(1, "Exercise", 40, *done.toLongArray()))
        run("habits.lua", "month @1", event = onPage, before = luaKeepsPage)
        check(thisMonth, "2 days", "Current streak, tap when done today", mapOf("args" to "done @1 $thisMonth", "label" to "Done today"))
        // The tap on the streak marks today, and the month shows again.
        run("habits.lua", "done @1 $thisMonth", event = onPage, before = luaKeepsPage)
        done += 0L
        check(thisMonth, "3 days", "Current streak, done today", mapOf("args" to "undo @1 $thisMonth", "label" to "Undo"))
        assertHabits(habit(1, "Exercise", 40, *done.toLongArray()))

        // Each month before it, to the one the habit began in.
        var m = thisMonth
        while (m > java.time.YearMonth.from(first)) {
            m = m.minusMonths(1)
            run("habits.lua", "month @1 $m", event = onPage, before = luaKeepsPage)
            check(m, "3 days", "Current streak", null)
        }
        run("habits.lua", "month @1 ${m.minusMonths(1)}", event = onPage, before = luaKeepsPage)
        assertEquals("Nothing in ${name(m.minusMonths(1))}: the first day is ${dayMonth(first)}", pageCards()[0]["empty"])

        // Typed: the grid has a ✓ for each day done, then the count and the streaks.
        run("habits.lua", "month 1")
        val (grid, count) = lines()
        val shown = dotsOf(thisMonth)
        assertEquals("Exercise in ${name(thisMonth)} ${thisMonth.year}", StyledText.plain(grid.text))
        assertEquals(shown.count { it == 1.0 }, StyledText.plain(grid.ctx.body!!).count { it == '✓' })
        assertEquals("${shown.count { it == 1.0 }} of ${days(shown.size)} done", StyledText.plain(count.text))
        assertEquals("Streak 3, longest 3", count.ctx.body)
        val next = thisMonth.plusMonths(1)
        run("habits.lua", "month 1 $next")
        assertEquals("No days of ${name(next)} ${next.year} yet", only().first)
    }

    /**
     * Habits' page. Today: the checklist, whose rows offer Month and Remove, and with two habits a bar
     * for each of the last 30 days with how many were done. Months: how many of the last 30 days each
     * was done, its longest streak, and the way to its month. Add habit saves one, and none twice.
     */
    @Test
    fun habitsPageHasTheChecklistAndTheMonths() {
        fun page(words: String, event: Map<String, Any?> = onPage): Map<*, *> {
            run("habits.lua", words, event = event, before = luaKeepsPage)
            return pageShown()
        }

        fun cards(page: Map<*, *>) = (page["cards"] as List<*>).map { it as Map<*, *> }
        fun rows(page: Map<*, *>) = (cards(page)[0]["items"] as List<*>).map { it as Map<*, *> }
        fun views(on: String) = listOf("Today" to "days", "Months" to "months")
            .map { (label, args) -> mapOf("label" to label, "args" to args, "on" to (args == on)) }

        // No habit yet: a line that says how to add one, and no views to choose between.
        store.set("habits", null)
        val none = page("days")
        assertNull(none["views"])
        assertEquals(listOf("No habits yet. Tap Add habit to add one"), cards(none).map { it["empty"] })

        // Read is done today and the two days before, Floss yesterday only.
        keepHabits(habit(1, "Read", 2, 2, 1, 0), habit(2, "Floss", 1, 1))
        val today = page("days")
        assertEquals("1 of 2 done today", today["subtitle"])
        assertEquals(views("days"), today["views"])
        assertEquals(
            listOf(listOf("Read", true, "3 days"), listOf("Floss", false, "1 day")),
            rows(today).map { listOf(it["title"], it["done"], it["trailing"]) },
        )
        assertEquals(
            listOf(
                monthOf(2),
                mapOf("label" to "Remove", "args" to "rm @2", "danger" to true, "form" to mapOf("title" to "Remove Floss?", "button" to "Remove")),
            ),
            rows(today)[1]["menu"],
        )
        val bars = cards(today)[1]
        assertEquals(List(27) { 0.0 } + listOf(1.0, 2.0, 1.0), bars["points"])
        assertEquals(listOf("1 of 2", "2 of 2", "1 of 2"), (bars["texts"] as List<*>).takeLast(3))
        assertEquals("Today", (bars["labels"] as List<*>).last())
        assertEquals(mapOf("value" to 2.0, "label" to "All"), bars["goal"])
        assertEquals(listOf(mapOf("from" to 2.0, "color" to "good")), bars["zones"])
        assertEquals("All 2 done on 1 of the last 30 days", bars["summary"])

        val months = page("months")
        assertEquals(views("months"), months["views"])
        assertEquals(1, cards(months).size)
        assertEquals(
            listOf(
                mapOf(
                    "title" to "Read", "detail" to "3 of the last 30 days, longest 3 days",
                    "tap" to mapOf("label" to "Open the month", "args" to "month @1", "page" to "plugin"),
                ),
                mapOf(
                    "title" to "Floss", "detail" to "1 of the last 30 days, longest 1 day",
                    "tap" to mapOf("label" to "Open the month", "args" to "month @2", "page" to "plugin"),
                ),
            ),
            rows(months),
        )

        // Remove, then Add habit with its form. One habit alone has no bars.
        val left = page("rm @1")
        assertEquals(listOf("Floss"), rows(left).map { it["title"] })
        assertEquals(1, cards(left).size)
        store.set("next", "3")
        fun named(name: String) = onPage + ("values" to mapOf("name" to name))
        assertEquals(listOf("Floss", "Run"), rows(page("add", named(" Run "))).map { it["title"] })
        assertHabits(habit(2, "Floss", 1, 1), habit(3, "Run", 0))
        run("habits.lua", "add", event = named("floss"))
        assertEquals("Already in the list", only().first)
        assertHabits(habit(2, "Floss", 1, 1), habit(3, "Run", 0))
    }

    /**
     * Habits 2.0 reads what 1.7 kept: each habit's last day done, the days in a row up to it, the days
     * done in the last 60, and the longest streak that had ended. No habit and no day is lost, a run
     * longer than those 60 days included, and the store is in the new form from the first run on.
     */
    @Test
    fun habitsReadsAStoreFromBefore2() {
        val today = LocalDate.now()
        fun day(back: Long) = "\"${today.minusDays(back)}\""
        fun days(back: Iterable<Long>) = back.joinToString(",", "[", "]") { day(it) }
        store.set("next", "6")
        store.set(
            "habits",
            listOf(
                // 75 days in a row up to today, of which 1.7 kept 60 as days.
                """{"id":1,"name":"Read","last":${day(0)},"run":75,"best":0,"days":${days(59L downTo 0L)}}""",
                // Two in a row up to yesterday, three before them, and a longer streak whose days are gone.
                """{"id":2,"name":"Floss","last":${day(1)},"run":2,"best":12,"days":${days(listOf(20L, 19L, 18L, 2L, 1L))}}""",
                // Added, and never done.
                """{"id":4,"name":"Marché à pied","run":0,"best":0,"days":[]}""",
                // Its last mark was taken back, so it has no last day.
                """{"id":5,"name":"Swim","run":0,"best":9,"days":${days(listOf(30L))}}""",
            ).joinToString(",", "[", "]"),
        )
        val read = habit(1, "Read", 74, *(74L downTo 0L).toList().toLongArray())
        val floss = habit(2, "Floss", 20, 20, 19, 18, 2, 1) + ("best" to 12)
        val walk = habit(4, "Marché à pied", 0)
        val swim = habit(5, "Swim", 30, 30) + ("best" to 9)

        run("habits.lua", event = forWidget, before = luaKeepsShown)
        assertHabits(read, floss, walk, swim)
        fun rows(card: Any?) = ((card as Map<*, *>)["items"] as List<*>).map { it as Map<*, *> }
        assertEquals(
            listOf(
                listOf("Read", true, "75 days"), listOf("Floss", false, "2 days"),
                listOf("Marché à pied", false, "0 days"), listOf("Swim", false, "0 days"),
            ),
            rows(shown()).map { listOf(it["title"], it["done"], it["trailing"]) },
        )
        // The page's Months: the days of the last 30, and the longest streak, also one whose days weren't kept.
        run("habits.lua", "months", event = onPage, before = luaKeepsPage)
        assertEquals(
            listOf(
                "30 of the last 30 days, longest 75 days", "5 of the last 30 days, longest 12 days",
                "0 of the last 30 days, longest 0 days", "0 of the last 30 days, longest 9 days",
            ),
            rows(pageCards()[0]).map { it["detail"] },
        )
        // A tap from a card drawn before the update finds its habit, and the rest stays.
        run("habits.lua", "done @2", event = tapped("Done today"))
        assertHabits(read, habit(2, "Floss", 20, 20, 19, 18, 2, 1, 0) + ("best" to 12), walk, swim)

        // As 1.0 kept them: no ids and no days. Its days are those of the run.
        store.set("next", null)
        store.set("habits", """[{"name":"Read","last":${day(1)},"run":4},{"name":"Floss","run":0}]""")
        run("habits.lua", event = forWidget)
        assertHabits(habit(1, "Read", 4, 4, 3, 2, 1), habit(2, "Floss", 0))
        assertEquals("3", store.get("next"))
    }

    // ---- Unlocks and Screen time ----

    /** Code to run first: [counts] as Kolahal's unlock counts, the oldest day first and today's last, and [limit] as your daily limit. */
    private fun luaUnlocks(limit: Int?, vararg counts: Int) = """
        do
          local counts = { ${counts.joinToString()} }
          device.unlocks = function(n)
            if n == nil then return counts[#counts] end
            return { table.unpack(counts, math.max(1, #counts - n + 1)) }
          end
          device.unlockLimit = function() return ${limit ?: "nil"} end
        end
    """.trimIndent() + "\n"

    /** The short name of the day [back] days before today: "Mon". */
    private fun weekday(back: Int) = LocalDate.now().minusDays(back.toLong())
        .format(java.time.format.DateTimeFormatter.ofPattern("EEE", java.util.Locale.ENGLISH))

    /** 15 days of unlocks, today's 8 the last. */
    private val fifteen = intArrayOf(5, 12, 30, 0, 45, 7, 1, 3, 9, 40, 10, 20, 30, 40, 8)

    /**
     * Unlocks with its view option on `days`: today's count over a bar for each of the last 7 days.
     * Your daily limit is a line across the bars, and the scale takes it in; without one there is no
     * line. A run for the widgets page logs nothing.
     */
    @Test
    fun unlocksDaysCardDrawsTheLimit() {
        val days = mapOf("view" to "days")
        fun card(limit: Int?, vararg counts: Int): Map<*, *> {
            run("unlock-times.lua", event = forWidget, options = days, before = luaUnlocks(limit, *counts) + luaKeepsShown)
            assertEquals(emptyList<LogEntry>(), lines())
            return shown() as Map<*, *>
        }

        val said = "${weekday(6)} 9, ${weekday(5)} 40, ${weekday(4)} 10, ${weekday(3)} 20, ${weekday(2)} 30, ${weekday(1)} 40, Today 8."
        val limited = mapOf(
            "kind" to "chart", "title" to "Unlocks", "icon" to "unlock", "style" to "bars",
            "points" to listOf(9.0, 40.0, 10.0, 20.0, 30.0, 40.0, 8.0), "min" to 0.0, "max" to 60.0,
            "value" to "8", "label" to "Unlocks today", "labels" to listOf(weekday(6), "Today"),
            "summary" to "Limit 60 a day. $said",
            "goal" to mapOf("value" to 60.0, "label" to "Limit"),
            "tap" to mapOf("args" to "days", "page" to "plugin", "label" to "Show 30 days"),
            "staleAfter" to 300.0,
        )
        assertEquals(limited, card(60, *fifteen))
        // No limit: no line, and the busiest of the 7 days is the top.
        assertEquals(limited - "goal" + ("max" to 40.0) + ("summary" to said), card(null, *fifteen))
        // A week with no unlocks: the top stays above the bottom. One unlock is "Unlock".
        val none = card(null, 0, 0, 0, 0, 0, 0, 0)
        assertEquals(listOf("0", "Unlocks today", 0.0, 1.0), listOf(none["value"], none["label"], none["min"], none["max"]))
        assertEquals("Unlock today", card(null, 3, 1)["label"])
    }

    /** Unlocks' other three views, each with a tap that opens the page's Today. */
    @Test
    fun unlocksOtherViewsOpenToday() {
        fun card(view: String): Map<*, *> {
            run("unlock-times.lua", event = forWidget, options = mapOf("view" to view), before = luaUnlocks(null, *fifteen) + luaKeepsShown)
            return shown() as Map<*, *>
        }

        val today = LocalDate.now()
        store.set("start", (System.currentTimeMillis() / 1000 - 40 * 86_400).toString())
        store.set("firsts", "${today.minusDays(2)}=420 ${today.minusDays(1)}=480")
        val (hours, first, longest) = listOf("hours", "first", "longest").map(::card)
        assertEquals(listOf("chart", "Unlocks by hour", "8"), listOf(hours["kind"], hours["title"], hours["value"]))
        // Seven and eight hours after midnight, and the average of the two. None is kept today yet.
        assertEquals(
            listOf("chart", "First unlock", listOf(7.0, 8.0), 7.5, "–", "No unlock yet today"),
            listOf(first["kind"], first["title"], first["points"], (first["goal"] as Map<*, *>)["value"], first["value"], first["label"]),
        )
        assertEquals(
            listOf("stat", "Longest without unlocking", "–", "No unlock yet today"),
            listOf(longest["kind"], longest["title"], longest["value"], longest["label"]),
        )
        for (c in listOf(hours, first, longest)) {
            assertEquals(mapOf("args" to "today", "page" to "plugin", "label" to "Show today's unlocks"), c["tap"])
        }
    }

    /**
     * Unlocks' page. Days: today's count with the averages of the 7 days before today and the 7 before
     * them, and a bar for each day, with those over your limit in the warning color. Today: the hours.
     * Where no page opens, and typed, the last 7 days go to the log.
     */
    @Test
    fun unlocksPageHasTodayAndDays() {
        fun page(words: String, limit: Int?, vararg counts: Int): Map<*, *> {
            run("unlock-times.lua", words, event = onPage, before = luaUnlocks(limit, *counts) + luaKeepsPage)
            return pageShown()
        }

        fun cards(page: Map<*, *>) = (page["cards"] as List<*>).map { it as Map<*, *> }
        fun views(on: String) = listOf("Today" to "today", "Days" to "days")
            .map { (label, args) -> mapOf("label" to label, "args" to args, "on" to (args == on)) }

        val days = page("days", 40, *fifteen)
        assertEquals(listOf("Unlocks", "The last 15 days, 3 over your limit"), listOf(days["title"], days["subtitle"]))
        assertEquals(views("days"), days["views"])
        val (stat, chart) = cards(days)
        assertEquals("8", stat["value"])
        assertEquals(
            listOf(mapOf("value" to "22", "label" to "7-day average"), mapOf("value" to "14", "label" to "the week before")),
            stat["more"],
        )
        assertEquals(fifteen.map { it.toDouble() }, chart["points"])
        assertEquals("Today", (chart["labels"] as List<*>).last())
        assertEquals(mapOf("value" to 40.0, "label" to "Limit"), chart["goal"])
        assertEquals(listOf(mapOf("from" to 40.0, "color" to "warn")), chart["zones"])

        val free = page("days", null, *fifteen)
        assertEquals("The last 15 days", free["subtitle"])
        assertEquals(listOf(null, null), cards(free)[1].let { listOf(it["goal"], it["zones"]) })
        // Today alone has nothing to be set against: its count, and no bars.
        val new = page("days", 40, 4)
        assertEquals("Today", new["subtitle"])
        assertEquals(listOf<Any?>("4"), cards(new).map { it["value"] })
        assertNull(cards(new)[0]["more"])

        val today = page("today", null, *fifteen)
        assertEquals(views("today"), today["views"])
        assertEquals(listOf("By hour", "8"), cards(today)[0].let { listOf(it["title"], it["value"]) })

        run("unlock-times.lua", "days", before = luaUnlocks(null, *fifteen))
        val week = listOf(9, 40, 10, 20, 30, 40).mapIndexed { i, n -> "${weekday(6 - i)}\t$n" }
        assertEquals(
            Triple("Unlocks in the last 7 days", (week + "Today\t8" + "7-day average 22, the week before 14").joinToString("\n"), null),
            plainOnly(),
        )
    }

    /**
     * Code to run first: a phone's usage. Today has 1h 48m, the last 10 days end with it, and each of
     * Android's periods has three rows, of 30 days each. [limit] is your daily limit in minutes. The numbers here are
     * minutes, and the plugin gets seconds.
     */
    private fun luaUsage(limit: Int?): String {
        fun row(from: Int, to: Int, perDay: Int, more: String) =
            "{ from = ${noonBefore(from)}, to = ${noonBefore(to)}, seconds = ${perDay * 30 * 60}, perDay = ${perDay * 60}, $more }"
        return """
            do
              local days = { ${listOf(200, 150, 108, 60, 75, 90, 300, 252, 190, 108).joinToString { "${it * 60}" }} }
              usage = {
                today = function() return { total = ${108 * 60}, limit = ${limit?.let { it * 60 } ?: "nil"}, apps = { { app = "Maps", pkg = "com.example.maps", seconds = ${48 * 60} } } } end,
                days = function(n) return { table.unpack(days, math.max(1, #days - n + 1)) } end,
                summary = function(period)
                  store.set("_period", period)
                  return {
                    perDay = ${101 * 60},
                    rows = { ${row(90, 60, 58, "unlocks = 30")}, ${row(60, 30, 211, "unlocks = 41")}, ${row(30, 0, 124, "current = true")} },
                    top = { { app = "Maps", pkg = "com.example.maps", seconds = ${7000 * 60} } },
                  }
                end,
              }
            end
        """.trimIndent() + "\n"
    }

    /** Noon of the day [back] days before today, in seconds. */
    private fun noonBefore(back: Int) =
        LocalDate.now().minusDays(back.toLong()).atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toEpochSecond()

    /**
     * Screen time's two cards, picked with its view option: today over the last 7 days, and a day over
     * Android's months. With a daily limit, both have it as a line, and say it first in their summary.
     */
    @Test
    fun screenTimeCardsShowDaysOrMonths() {
        fun card(view: String, limit: Int?): Map<*, *> {
            run("screen-time.lua", event = forWidget, options = mapOf("view" to view), before = luaUsage(limit) + luaKeepsShown)
            assertEquals(emptyList<LogEntry>(), lines())
            return shown() as Map<*, *>
        }

        val line = mapOf("value" to 180.0, "label" to "Limit")
        val week = "Most used: Maps 48m. ${weekday(6)} 1h, ${weekday(5)} 1h 15m, ${weekday(4)} 1h 30m, ${weekday(3)} 5h, " +
            "${weekday(2)} 4h 12m, ${weekday(1)} 3h 10m, Today 1h 48m"
        val days = mapOf(
            "title" to "Screen time", "icon" to "timer", "value" to "1h 48m", "label" to "Screen time today", "note" to "Maps 48m",
            "points" to listOf(60.0, 75.0, 90.0, 300.0, 252.0, 190.0, 108.0), "style" to "bars", "min" to 0.0,
            "labels" to listOf(weekday(6), "Today"), "summary" to week, "staleAfter" to 900.0,
            "tap" to mapOf("args" to "today", "page" to "plugin", "label" to "Show today's apps"),
        )
        assertEquals(days, card("days", null))
        assertEquals(
            days + ("label" to "1h 12m left") + ("goal" to line) + ("summary" to "1h 12m left of your 3h limit. $week"),
            card("days", 180),
        )

        fun day(back: Int) = dayMonth(LocalDate.now().minusDays(back.toLong()))
        val said = "${day(90)} 58m, ${day(60)} 3h 31m, ${day(30)} 2h 4m"
        val months = mapOf(
            "title" to "Screen time by month", "icon" to "timer", "value" to "≈1h 41m", "label" to "A day · 3 months",
            "points" to listOf(58.0, 211.0, 124.0), "style" to "bars", "min" to 0.0,
            "labels" to listOf(day(90), "Now"), "summary" to said, "staleAfter" to 3600.0,
            "tap" to mapOf("args" to "months", "page" to "plugin", "label" to "Show the months"),
        )
        assertEquals(months, card("months", null))
        assertEquals("month", store.get("_period"))
        assertEquals(months + ("goal" to line) + ("summary" to "Limit 3h a day. $said"), card("months", 180))
    }

    /**
     * Screen time's page has four views: today's apps, and Android's weeks, months and years. Each has
     * its bars with the limit's line, and the last three a table of their periods, the newest first.
     */
    @Test
    fun screenTimePageHasFourViews() {
        fun page(words: String, limit: Int?): Map<*, *> {
            run("screen-time.lua", words, event = onPage, before = luaUsage(limit) + luaKeepsPage)
            return pageShown()
        }

        fun cards(page: Map<*, *>) = (page["cards"] as List<*>).map { it as Map<*, *> }
        val names = listOf("Today" to "today", "Weeks" to "weeks", "Months" to "months", "Years" to "years")
        fun views(on: String) = names.map { (label, args) -> mapOf("label" to label, "args" to args, "on" to (args == on)) }
        val line = mapOf("value" to 180.0, "label" to "Limit")
        val zones = listOf(mapOf("from" to 180.0, "color" to "warn"), mapOf("from" to 270.0, "color" to "bad"))

        val today = page("today", 180)
        assertEquals(views("today"), today["views"])
        assertEquals(mapOf("args" to "today"), today["refresh"])
        val (stat, apps, bars) = cards(today)
        assertEquals("1h 48m", stat["value"])
        assertEquals(
            listOf(mapOf("value" to "2h 33m", "label" to "daily average"), mapOf("value" to "4 days", "label" to "over the limit")),
            stat["more"],
        )
        assertEquals(
            listOf(mapOf("title" to "Maps", "app" to "com.example.maps", "trailing" to "48m", "range" to mapOf("low" to 0.0, "high" to 2_880.0))),
            apps["items"],
        )
        assertEquals(10, (bars["points"] as List<*>).size)
        assertEquals(listOf(line, zones), listOf(bars["goal"], bars["zones"]))
        assertEquals(listOf(null, null), cards(page("today", null))[2].let { listOf(it["goal"], it["zones"]) })

        for ((view, period, column) in listOf(Triple("weeks", "week", "Week"), Triple("months", "month", "Month"), Triple("years", "year", "Year"))) {
            val shown = page(view, 180)
            assertEquals(view, period, store.get("_period"))
            assertEquals(view, views(view), shown["views"])
            assertEquals(view, mapOf("args" to view), shown["refresh"])
            val (average, chart, top, table) = cards(shown)
            assertEquals(view, listOf("≈1h 41m", "Daily average"), listOf(average["value"], average["label"]))
            assertEquals(view, listOf(mapOf("value" to "2h 4m", "label" to "this $period")), average["more"])
            assertEquals(view, listOf(58.0, 211.0, 124.0), chart["points"])
            assertEquals(view, listOf("58m", "3h 31m", "2h 4m"), chart["texts"])
            assertEquals(view, "Now", (chart["labels"] as List<*>).last())
            assertEquals(view, listOf(line, zones), listOf(chart["goal"], chart["zones"]))
            assertEquals(view, listOf("117h"), (top["items"] as List<*>).map { (it as Map<*, *>)["trailing"] })
            val rows = (table["rows"] as List<*>).map { it as List<*> }
            assertEquals(view, listOf(column, "Total", "A day", "Unlocks a day"), rows.first())
            assertEquals(view, listOf("2h 4m", "3h 31m", "58m"), rows.drop(1).map { it[2] })
            assertEquals(view, listOf("", "41", "30"), rows.drop(1).map { it[3] })
            assertEquals(view, listOf(null, null), cards(page(view, null))[1].let { listOf(it["goal"], it["zones"]) })
        }

        // By hand: the apps, in the log.
        run("screen-time.lua", before = luaUsage(null))
        assertEquals(Triple("Screen time today: 1h 48m", "Maps\t48m", null), plainOnly())
    }

    /**
     * Without usage access, both of Screen time's cards say so, and their taps open the page that says
     * what to do; where no page opens, the log does.
     */
    @Test
    fun screenTimeSaysItNeedsUsageAccess() {
        val refused = "usage = { today = function() end, days = function() end, summary = function() end }\n"
        for ((view, words) in listOf("days" to "today", "months" to "months")) {
            run("screen-time.lua", event = forWidget, options = mapOf("view" to view), before = refused + luaKeepsShown)
            assertEquals(view, emptyList<LogEntry>(), lines())
            assertEquals(
                view,
                mapOf(
                    "kind" to "stat", "title" to "Screen time", "icon" to "timer", "value" to "–", "label" to "Needs usage access",
                    "tap" to mapOf("args" to words, "page" to "plugin", "label" to "Show what to do"),
                ),
                shown(),
            )
        }
        for (view in listOf("today", "weeks", "months", "years")) {
            run("screen-time.lua", view, event = onPage, before = refused + luaKeepsPage)
            val page = pageShown()
            assertEquals(view, listOf("Needs usage access", mapOf("args" to view)), listOf(page["subtitle"], page["refresh"]))
            assertEquals(
                view,
                "Run allow usage, and turn on \"Your app usage\" on this plugin's sheet",
                StyledText.plain(((page["cards"] as List<*>).single() as Map<*, *>)["text"] as String),
            )
            assertEquals(view, "Screen time needs usage access", only().first)
        }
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
        val openPage = mapOf("args" to "", "page" to "plugin", "label" to "Open its page")
        assertEquals(mapOf("icon" to "globe", "zones" to start, "staleAfter" to 604_800.0, "tap" to openPage), shown())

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
     * A tap's run on Habits then marks today done, and a second one takes the mark back. On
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
                    WidgetBase(
                        icon = "globe",
                        staleAfter = 604_800,
                        tap = WidgetTap(args = "", label = "Open its page", toPage = true)
                    ),
                    listOf(
                        WidgetSpec.Zone("Asia/Tokyo", "Tokyo"),
                        WidgetSpec.Zone("Europe/London", "London"),
                        WidgetSpec.Zone("America/New_York", "New York")
                    ),
                ),
                t.stored(clocks.name).spec,
            )

            // Habits with one habit, and its first widget about that one.
            val made = t.create("habits", code("habits.lua"))
            KvStore(context, ScriptRepository.scopeOf(made.id)).set("habits", Json.stringify(listOf(habit(1, "Exercise", 0))))
            ScriptOptions(context).set(made.name, "show", "Exercise")
            val habits = t.place(made)
            fun chart() = t.stored(habits.name).spec as WidgetSpec.Chart
            assertNull(t.stored(habits.name).error)
            assertEquals(
                listOf("Habits", "0 days", "Exercise", null),
                chart().let { listOf(it.base.title, it.value, it.label, it.base.color) })
            assertEquals(WidgetTap(args = "done @1", label = "Done today"), chart().base.tap)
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
            tap(habits.id, "done @1", "Done today")
            assertNull(t.stored(habits.name).error)
            assertEquals(
                listOf("1 day", "Exercise", StyledText.ColorRole.GOOD, 1f),
                chart().let { listOf(it.value, it.label, it.base.color, it.points.last()) })
            assertEquals(WidgetTap(args = "undo @1", label = "Undo"), chart().base.tap)
            // The second tap is Undo: the card is as it was placed.
            tap(habits.id, "undo @1", "Undo")
            assertNull(t.stored(habits.name).error)
            assertEquals(
                listOf("0 days", "Exercise", null, 0f),
                chart().let { listOf(it.value, it.label, it.base.color, it.points.last()) })
            assertEquals(WidgetTap(args = "done @1", label = "Done today"), chart().base.tap)

            // A further widget with an option of its own shows the checklist, and the first one stays as it was.
            val list = t.placeAnother(habits)
            ScriptOptions(context).set(habits.name, "show", "checklist", list.id)
            t.refresh(habits, list)
            assertNull(t.stored(list).error)
            assertEquals("Today · 0 of 1", (t.stored(list).spec as WidgetSpec.Rows).base.title)
            assertEquals("Exercise", chart().label)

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
