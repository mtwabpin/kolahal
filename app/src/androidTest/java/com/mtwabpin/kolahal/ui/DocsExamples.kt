// LAST_UPDATED: [2026-12-23 Wed 11:23]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.content.Context
import com.mtwabpin.kolahal.data.KvStore
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.HostApi
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptEngine
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.ui.DocsExamples.KEEPS_SHOWN
import com.mtwabpin.kolahal.ui.reference.ReferenceExamples
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.WidgetSpec
import kotlinx.coroutines.runBlocking

/**
 * The examples of the scripting guide (site/src/content/docs/scripting/api.mdx) that the website
 * shows as pictures. Each [code] is the guide's Lua code, as it is there: change both together.
 * The widget examples are the editor reference's ([ReferenceExamples]).
 * [before] is code run first that the guide leaves out, such as a stand-in for the network.
 */
object DocsExamples {
    class Widget(
        val name: String,
        val kind: WidgetKind,
        val size: WidgetSize,
        /** The script's @title: the card's title when the code gives none. */
        val title: String,
        val code: String,
        val before: String = "",
        val options: Map<String, String> = emptyMap(),
    )

    class Log(val name: String, val code: String, val before: String = "")

    /** The picture link of the image example. The gallery puts a picture there, so nothing is fetched. */
    const val PICTURE = "https://example.com/pictures/1432.jpg"

    /** The xkcd link of the log example's picture line. The gallery puts a drawing there. */
    const val COMIC = "https://imgs.xkcd.com/comics/exploits_of_a_mom.png"

    /** What the picture example's address answers with. */
    private const val TODAY =
        """{"url":"$PICTURE","description":"Hills at sunrise","title":"Sunrise over the ghats","page":"https://example.com/pictures/1432"}"""

    /** What xkcd.com answers with, as far as the example of a whole picture reads it. */
    private const val LATEST =
        """{"num":327,"img":"$COMIC","alt":"A phone call from the school","safe_title":"Exploits of a Mom"}"""

    /**
     * What an example needs before its code, to run here: Do Not Disturb on, five glasses of water so
     * far, some reminders on, the porch light on, a stand-in for the network, the battery and the calendar.
     */
    val luaBefore = mapOf(
        "toggles" to "device = { dnd = function() return \"priority\" end, setDnd = function() end }; store.set(\"rain\", \"on\")\n",
        "counter" to "store.set(os.date(\"%Y-%m-%d\"), \"5\")\n",
        "counter-plain" to "store.set(\"rows\", \"34\")\n",
        "buttons-1" to "store.set(os.date(\"%Y-%m-%d\"), \"2\")\n",
        "list-checks" to "store.set(\"stretch\", os.date(\"%Y-%m-%d\")); store.set(\"read\", os.date(\"%Y-%m-%d\"))\n",
        "tiles-points" to "store.set(\"Asha\", \"12\"); store.set(\"Lee\", \"9\"); store.set(\"Mira\", \"14\")\n",
        "steps-live" to "device = { battery = function() return { level = 68, charging = false } end }\n",
        "image" to "http = { cached = function() return { ok = true, status = 200, body = [[$TODAY]] } end }\n",
        "image-whole" to "http = { cached = function() return { ok = true, status = 200, body = [[$LATEST]] } end }\n",
        "agenda-calendar" to """
            do
              local t = os.date("*t")
              local function at(day, hour)
                return os.time({ year = t.year, month = t.month, day = t.day + day, hour = hour })
              end
              calendar = { events = function() return {
                { id = 1, title = "Team lunch", starts = at(1, 13), ends = at(1, 14), allDay = false },
                { id = 2, title = "Mira's birthday", starts = at(2, 0), ends = at(3, 0), allDay = true },
                { id = 3, title = "Call with Lee", starts = at(2, 18), ends = at(2, 19), allDay = false },
              } end }
            end
        """.trimIndent() + "\n",
        "water" to "store.set(os.date(\"%Y-%m-%d\"), \"5\")\n",
        "toggles-2" to "store.set(\"Morning\", \"on\")\n",
        "toggles-4" to "store.set(\"Morning\", \"on\"); store.set(\"Evening\", \"on\")\n",
        "toggles-icons" to "store.set(\"Porch\", \"on\")\n",
        "toggles-values" to "store.set(\"Heating\", \"on\")\n",
    )

    /** [luaBefore] for the JavaScript code. */
    val jsBefore = mapOf(
        "toggles" to "const device = { dnd: () => \"priority\", setDnd: () => {} }; store.set(\"rain\", \"on\");\n",
        "counter" to "store.set(new Date().toDateString(), \"5\");\n",
        "counter-plain" to "store.set(\"rows\", \"34\");\n",
        "buttons-1" to "store.set(new Date().toDateString(), \"2\");\n",
        "list-checks" to "store.set(\"stretch\", new Date().toDateString()); store.set(\"read\", new Date().toDateString());\n",
        "tiles-points" to "store.set(\"Asha\", \"12\"); store.set(\"Lee\", \"9\"); store.set(\"Mira\", \"14\");\n",
        "steps-live" to "const device = { battery: () => ({ level: 68, charging: false }) };\n",
        "image" to "const http = { cached: async () => ({ ok: true, status: 200, body: '$TODAY' }) };\n",
        "image-whole" to "const http = { cached: async () => ({ ok: true, status: 200, body: '$LATEST' }) };\n",
        "agenda-calendar" to """
            const calendar = { events: () => {
              const t = new Date();
              const at = (day, hour) => new Date(t.getFullYear(), t.getMonth(), t.getDate() + day, hour).getTime() / 1000;
              return [
                { id: 1, title: "Team lunch", starts: at(1, 13), ends: at(1, 14), allDay: false },
                { id: 2, title: "Mira's birthday", starts: at(2, 0), ends: at(3, 0), allDay: true },
                { id: 3, title: "Call with Lee", starts: at(2, 18), ends: at(2, 19), allDay: false },
              ];
            } };
        """.trimIndent() + "\n",
        "water" to "{ const d0 = new Date(); store.set(d0.getFullYear() + \"-\" + (d0.getMonth() + 1) + \"-\" + d0.getDate(), \"5\"); }\n",
        "toggles-2" to "store.set(\"Morning\", \"on\");\n",
        "toggles-4" to "store.set(\"Morning\", \"on\"); store.set(\"Evening\", \"on\");\n",
        "toggles-icons" to "store.set(\"Porch\", \"on\");\n",
        "toggles-values" to "store.set(\"Heating\", \"on\");\n",
    )

    /** The options an example's code reads. */
    val optionsOf = mapOf("water" to mapOf("goal" to "8"))

    /** The widget examples: the editor reference's ([ReferenceExamples]), with their Lua code, but a page's own card. */
    val widgets: List<Widget> = ReferenceExamples.widgets.filter { !it.kind.pageOnly }.map { ex ->
        Widget(
            ex.name,
            ex.kind,
            ex.size,
            ex.title,
            ex.lua,
            before = luaBefore[ex.name].orEmpty(),
            options = optionsOf[ex.name].orEmpty()
        )
    }

    /** The rest of the guide's first log example. */
    private val LOG_REST = """
        log("xkcd #327", { image = "https://imgs.xkcd.com/comics/exploits_of_a_mom.png" })
        print("print() also logs", 42)   -- arguments joined with tabs
    """.trimIndent()

    /**
     * The log examples: the editor reference's ([ReferenceExamples]), with their Lua code. The first
     * one goes on as the guide's does, with a picture line and `print`, which the reference leaves out.
     */
    val logs: List<Log> = ReferenceExamples.logs.map { ex ->
        val code = ex.lua.trimIndent() + if (ex.name == "log") "\n" + LOG_REST else ""
        Log(ex.name, code)
    }

    /** Keeps what the code hands to `widget.show` in the script's store, as JSON, and passes it on. */
    private const val KEEPS_SHOWN =
        "do local show = widget.show; widget = { show = function(d) store.set('_shown', json.encode(d)); return show(d) end } end\n"

    /** [KEEPS_SHOWN] for JavaScript. */
    private const val JS_KEEPS_SHOWN =
        "const widget = { show: (d) => { store.set('_shown', JSON.stringify(d)); return globalThis.widget.show(d); } };\n"

    /**
     * Runs [ex]'s code as a script with its @widget line, and returns its card as `widget.show`
     * checks it. The widget isn't placed: nothing is stored but the script's own store, which is
     * emptied after.
     */
    fun spec(context: Context, ex: Widget): WidgetSpec = shown(
        context,
        ex.name,
        ex.kind,
        ex.size,
        ScriptLang.LUA,
        ex.before + ex.code.trimIndent(),
        ex.options
    )

    /**
     * Runs [code] in [lang] as a script with a `@widget` line of [kind] and [size], and returns the
     * card it handed `widget.show`, as `widget.show` checks it.
     */
    fun shown(
        context: Context,
        name: String,
        kind: WidgetKind,
        size: WidgetSize,
        lang: ScriptLang,
        code: String,
        options: Map<String, String> = emptyMap()
    ): WidgetSpec {
        val id = 910_000_000L + System.nanoTime() % 1_000_000
        val store = KvStore(context, ScriptRepository.scopeOf(id))
        try {
            val host = HostApi(
                context,
                "docs-$name",
                scriptId = id,
                notifyEnabled = false,
                options = options,
                widget = ScriptMeta.Widget(kind, size)
            )
            val keeps = if (lang == ScriptLang.LUA) KEEPS_SHOWN else JS_KEEPS_SHOWN
            runBlocking {
                ScriptEngine.forLang(lang)
                    .run(keeps + code, "docs-$name", host, 10_000, false, emptyList(), null)
            }
            host.flush()
            val json =
                checkNotNull(store.get("_shown")) { "$name ($lang): the code called no widget.show" }
            return WidgetParser.parse(
                Json.parse(json) as Map<*, *>,
                kind,
                text = { it },
                link = { it })
        } finally {
            store.all().keys.forEach { store.set(it, null) }
        }
    }
}
