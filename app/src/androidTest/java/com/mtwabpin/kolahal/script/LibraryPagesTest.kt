// REVIEWED: no
package com.mtwabpin.kolahal.script

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.SharedPlugins
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.Stores
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.widgets.PageJson
import com.mtwabpin.kolahal.withUsageAccess
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Every plugin with an `@page` line of those that came with Kolahal until 1.15, run as `gui <plugin>` runs it (its `@page` words, a run
 * you started, pages on), shows a page that passes the real parser ([com.mtwabpin.kolahal.widgets.PageParser],
 * in `page.show`). A field the parser refuses ends that page for everyone who opens it.
 *
 * The network is a stand-in that answers as each service does. The plugins that read usage read the
 * phone's own, with usage access on.
 */
@RunWith(AndroidJUnit4::class)
class LibraryPagesTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val logs = LogRepository.get(context)
    private val library = SharedPlugins()

    /**
     * The files of the old library, and the two that took in one of its plugins with a page: habits has
     * habit's, and unlock-times has unlock-chart's. Any other plugin shared only on kolahal-scripts would
     * need a stand-in for its service here first ([setups]).
     */
    private val tested = context.assets.open("library-1.15.txt").bufferedReader().use { LibraryTakeover.parsePast(it.readLines()) }.keys +
            setOf("habits.lua", "unlock-times.lua")
    private val status = KvStore(context, Stores.STATUS)

    /** What a plugin's run needs besides its `@page` words: [more] words after them, its [options], and code to run first ([before]). */
    private class Setup(val more: String = "", val options: Map<String, String> = emptyMap(), val before: String = "")

    /** A JavaScript network whose answer to every request (`http.get`, `http.cached`) is [body], an expression of `url`. */
    private fun jsAnswers(body: String): String {
        val answer = "async (url) => ({ ok: true, status: 200, body: $body })"
        return "const http = { get: $answer, cached: $answer };\n"
    }

    /** A JavaScript network that answers every request with [text]. */
    private fun js(text: String) = jsAnswers(Json.stringify(text))

    /** A JavaScript network that answers Open-Meteo's place search with [geo], and every other request with [data]. */
    private fun jsGeo(geo: Any, data: Any) =
        jsAnswers("url.includes('geocoding') ? ${Json.stringify(Json.stringify(geo))} : ${Json.stringify(Json.stringify(data))}")

    /** A Lua network that answers every request with [text]. */
    private fun lua(text: String) =
        "http = { get = function() return { ok = true, status = 200, body = [==[$text]==] } end }\n"

    private val tokyo = mapOf(
        "results" to listOf(mapOf("name" to "Tokyo", "country_code" to "JP", "latitude" to 35.7, "longitude" to 139.7))
    )

    /** Open-Meteo's air quality: the last 24 hours of readings. */
    private val air = mapOf(
        "current" to mapOf("european_aqi" to 60),
        "hourly" to mapOf(
            "time" to List(24) { "2026-12-10T" + it.toString().padStart(2, '0') + ":00" },
            "pm2_5" to List(24) { 20.0 + it },
            "pm10" to List(24) { 40.0 + it },
            "nitrogen_dioxide" to List(24) { 31.0 },
            "sulphur_dioxide" to List(24) { 5.0 },
            "carbon_monoxide" to List(24) { 300.0 },
            "ozone" to List(24) { 44.0 },
        ),
    )

    /** Open-Meteo's 7 days. */
    private val week = mapOf(
        "daily" to mapOf(
            "time" to (11..17).map { "2026-12-$it" },
            "weather_code" to listOf(0, 2, 3, 45, 61, 71, 95),
            "temperature_2m_max" to listOf(12.4, 11.0, 10.2, 9.8, 8.1, 7.5, 9.0),
            "temperature_2m_min" to listOf(6.1, 5.0, 4.2, 3.3, 2.9, 1.5, 2.2),
            "precipitation_probability_max" to listOf(0, 10, 20, 35, 70, 85, 90),
        )
    )

    /** wttr.in's full answer (format j1): the weather now, and three days of every 3 hours. */
    private val wttr: Map<String, Any> = run {
        fun hours(low: Int, high: Int) = listOf(low, low, low + 1, low + 3, high, high - 1, low + 2, low + 1).mapIndexed { i, t ->
            mapOf(
                "time" to "${i * 300}", "tempC" to "$t", "chanceofrain" to "${i * 10}", "chanceofsnow" to "0",
                "weatherDesc" to listOf(mapOf("value" to if (i < 4) "Partly cloudy" else "Light rain")),
            )
        }

        fun day(date: String, high: Int, low: Int) = mapOf(
            "date" to date, "maxtempC" to "$high", "mintempC" to "$low",
            "astronomy" to listOf(mapOf("sunrise" to "07:56 AM", "sunset" to "03:51 PM")),
            "hourly" to hours(low, high),
        )
        mapOf(
            "current_condition" to listOf(
                mapOf(
                    "temp_C" to "11", "FeelsLikeC" to "9", "humidity" to "81", "winddir16Point" to "SW",
                    "windspeedKmph" to "14", "uvIndex" to "1", "weatherDesc" to listOf(mapOf("value" to "Light rain")),
                )
            ),
            "nearest_area" to listOf(
                mapOf("areaName" to listOf(mapOf("value" to "London")), "country" to listOf(mapOf("value" to "United Kingdom")))
            ),
            "weather" to listOf(day("2026-12-11", 12, 6), day("2026-12-12", 10, 5), day("2026-12-13", 9, 3)),
        )
    }

    /** Open-Meteo's sunrise and sunset, yesterday's and today's. */
    private val sunTimes: Map<String, Any> = run {
        val today = LocalDate.now()
        val days = listOf(today.minusDays(1), today)
        mapOf(
            "utc_offset_seconds" to 19800,
            "daily" to mapOf(
                "sunrise" to days.map { "${it}T06:12" },
                "sunset" to days.map { "${it}T18:00" },
                "daylight_duration" to listOf(42_540, 42_480),
            ),
        )
    }

    /** ESPN's cricket score panel: one live chase. */
    private val panel =
        """{"scores":[{"leagues":[{"id":"8000"}],"events":[{"id":"1","name":"India v New Zealand","date":"2026-11-08T08:00Z",""" +
            """"status":{"summary":"India require 64 runs with 60 balls remaining","type":{"state":"in","detail":"40 ov"}},""" +
            """"competitions":[{"description":"3rd ODI","class":{"internationalClassId":"2"},"competitors":[""" +
            """{"team":{"displayName":"India","shortDisplayName":"India","abbreviation":"IND"},"score":"237/4 (40/50 ov, target 300)"},""" +
            """{"team":{"displayName":"New Zealand","shortDisplayName":"New Zealand","abbreviation":"NZ"},"score":"299/8"}]}]}]}]}"""

    /** ESPN's football scoreboard: one live match with its goals and a booking. */
    private val board =
        """{"leagues":[{"name":"English Premier League"}],"day":{"date":"2026-11-08"},""" +
            """"events":[{"id":"9","name":"Chelsea at Arsenal","date":"2026-11-08T15:00Z","status":{"displayClock":"67'","type":{"state":"in","shortDetail":"67'"}},""" +
            """"competitions":[{"competitors":[{"id":"359","homeAway":"home","team":{"id":"359","abbreviation":"ARS","displayName":"Arsenal","shortDisplayName":"Arsenal"},"score":"2"},""" +
            """{"id":"363","homeAway":"away","team":{"id":"363","abbreviation":"CHE","displayName":"Chelsea","shortDisplayName":"Chelsea"},"score":"1"}],""" +
            """"details":[""" +
            """{"clock":{"value":1380,"displayValue":"23'"},"team":{"id":"359"},"scoringPlay":true,"athletesInvolved":[{"shortName":"T. Moss","displayName":"Tom Moss"}]},""" +
            """{"clock":{"value":600,"displayValue":"10'"},"team":{"id":"363"},"scoringPlay":false,"yellowCard":true,"athletesInvolved":[{"shortName":"R. Hale"}]},""" +
            """{"clock":{"value":3480,"displayValue":"58'"},"team":{"id":"363"},"scoringPlay":true,"ownGoal":true,"athletesInvolved":[{"shortName":"K. Okafor"}]}""" +
            """]}]}]}"""

    /** A feed of two items, as hnrss or a news site sends it. */
    private val feed =
        """<?xml version="1.0" encoding="UTF-8"?><rss version="2.0"><channel><title>Example news</title>""" +
            """<link>https://news.example/</link>""" +
            """<item><title>First story</title><link>https://news.example/1</link><pubDate>Thu, 10 Dec 2026 14:05:00 GMT</pubDate></item>""" +
            """<item><title>Second story</title><link>https://news.example/2</link><pubDate>Thu, 10 Dec 2026 12:00:00 GMT</pubDate></item>""" +
            """</channel></rss>"""

    /** Lobsters' hottest.json: a story, a text post, and one under the score option. */
    private val hottest =
        """[{"short_id":"aaa","title":"A story","url":"https://a.example/x","score":28,"comment_count":37,"tags":["security","rust"],"comments_url":"https://lobste.rs/s/aaa/a_story","short_id_url":"https://lobste.rs/s/aaa"},""" +
            """{"short_id":"bbb","title":"Ask: tools","url":"","score":61,"comment_count":1,"tags":["ask"],"comments_url":"https://lobste.rs/s/bbb/ask","short_id_url":"https://lobste.rs/s/bbb"},""" +
            """{"short_id":"ccc","title":"Too new","url":"https://c.example","score":2,"comment_count":0,"tags":[],"comments_url":"https://lobste.rs/s/ccc/new","short_id_url":"https://lobste.rs/s/ccc"}]"""

    /** hnrss's front page as rss.fetch reads it: each item's points, comments and discussion in its summary. */
    private val hnFront =
        "rss = { fetch = function() return { items = { " +
            "{ title = 'A story', link = 'https://a.example/story', summary = 'Points: 120\\n# Comments: 40\\nComments URL: https://news.ycombinator.com/item?id=1' }, " +
            "{ title = 'Ask HN: tools', link = 'https://news.ycombinator.com/item?id=2', summary = 'Points: 61\\n# Comments: 7\\nComments URL: https://news.ycombinator.com/item?id=2' } " +
            "} } end }\n"

    /** What the plugins that fetch need; the others run as they are. */
    private val setups = mapOf(
        "aqi.js" to Setup(options = mapOf("city" to "Tokyo"), before = jsGeo(tokyo, air)),
        "cricket.js" to Setup(before = js(panel)),
        "crypto.js" to Setup(before = js("""{"bitcoin":{"usd":67120.4,"usd_24h_change":-1.234},"ethereum":{"usd":3100.5,"usd_24h_change":0.4}}""")),
        "football.js" to Setup(before = js(board)),
        "forecast.js" to Setup(before = jsGeo(tokyo, week)),
        "headlines.js" to Setup(before = js(feed)),
        "hn.lua" to Setup(before = hnFront),
        "lobsters.lua" to Setup(before = lua(hottest)),
        // A place, so the page has the day: gui sun today 12.97 77.59.
        "sun.js" to Setup(more = "12.97 77.59", before = js(Json.stringify(sunTimes))),
        "weather.lua" to Setup(before = lua(Json.stringify(wttr))),
        "webnumber.js" to Setup(
            options = mapOf("url" to "https://api.example.com/price.json", "path" to "data.price"),
            before = js("""{"data":{"price":42.5}}"""),
        ),
        "xkcd.js" to Setup(
            before = js(
                Json.stringify(
                    mapOf(
                        "num" to 3000, "img" to "https://imgs.xkcd.com/comics/a_comic.png", "alt" to "What the comic says under it.",
                        "safe_title" to "A Comic", "title" to "A Comic", "year" to "2026", "month" to "12", "day" to "10",
                    )
                )
            )
        ),
    )

    /**
     * Runs [entry] as `gui` runs it, with [setup] and the words of its [page]: what went wrong, or null
     * when it showed a page that passed the parser. Its log lines, store and status line go after it.
     */
    private fun problem(
        entry: SharedPlugins.Plugin,
        setup: Setup,
        page: String = ScriptMeta.page(library.code(entry)).orEmpty(),
    ): String? {
        val code = library.code(entry)
        val name = "libpage${System.nanoTime()}"
        // A script id of its own, so the plugin's store starts empty.
        val id = 900_000_000L + System.nanoTime() % 1_000_000
        val store = KvStore(context, ScriptRepository.scopeOf(id))
        val host = HostApi(
            context,
            name,
            scriptId = id,
            notifyEnabled = false,
            // A run you started, as gui queues it, that may open the page.
            interactive = true,
            options = ScriptMeta.options(code).associate { it.name to it.default } + setup.options,
            secrets = HostApi.Secrets(ScriptMeta.secrets(code), emptyMap()),
            widget = ScriptMeta.widget(code),
            gives = ScriptMeta.gives(code),
        )
        host.pages = true
        val words = FormRuns.words(page + " " + setup.more)
        return try {
            val ran = runCatching {
                runBlocking {
                    ScriptEngine.forLang(entry.lang).run(setup.before + code, name, host, 20_000, false, words, null)
                }
            }
            host.flush()
            val logged = logs.recent(limit = 200).filter { it.source == name }.map { StyledText.plain(it.text) }
            when {
                ran.isFailure -> "failed: ${ran.exceptionOrNull()?.message}"
                PageJson.decode(host.pageJson) == null -> "showed no page, logged $logged"
                else -> null
            }
        } finally {
            logs.recent(limit = 200).filter { it.source == name }.forEach { logs.delete(it.id) }
            store.all().keys.forEach { store.set(it, null) }
            status.set(name, null)
            ShaderValues.forget(context, name)
        }
    }

    @Test
    fun everyPagePassesTheParser() {
        val paged = library.entries.filter { it.file in tested && ScriptMeta.page(library.code(it)) != null }
        assertTrue("${paged.size} plugins with a page", paged.size >= 20)
        assertEquals("setups for no plugin with a page", emptySet<String>(), setups.keys - paged.map { it.file }.toSet())
        val problems = sortedMapOf<String, String>()
        withUsageAccess("allow") {
            for (entry in paged) problem(entry, setups[entry.file] ?: Setup())?.let { problems[entry.file] = it }
        }
        assertEquals(emptyMap<String, String>(), problems)
    }

    /** The other views of the three plugins that took in another one, with their words after `gui <plugin>`: each is a page too. */
    @Test
    fun theOtherViewsPassTheParser() {
        val today = LocalDate.now()
        fun habit(id: Int, name: String) =
            mapOf("id" to id, "name" to name, "from" to today.minusDays(3).toString(), "marks" to "1011")

        val kept = Json.stringify(listOf(habit(1, "Read"), habit(2, "Floss")))
        val habits = Setup(before = "store.set('habits', [==[$kept]==])\n")
        val views = listOf(
            Triple("habits.lua", habits, listOf("days", "months", "month 1", "month 2 ${today.toString().take(7)}")),
            Triple("screen-time.lua", Setup(), listOf("weeks", "months", "years")),
            Triple("unlock-times.lua", Setup(), listOf("days")),
        )
        val problems = sortedMapOf<String, String>()
        withUsageAccess("allow") {
            for ((file, setup, pages) in views) {
                val entry = library.entries.single { it.file == file }
                for (page in pages) problem(entry, setup, page)?.let { problems["$file $page"] = it }
            }
        }
        assertEquals(emptyMap<String, String>(), problems)
    }
}
