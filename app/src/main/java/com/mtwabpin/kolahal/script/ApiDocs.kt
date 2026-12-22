// LAST_UPDATED: [2026-12-22 Tue 22:03]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.termux.Termux
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.WidgetFields
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSize
import java.util.Locale

/**
 * The script API as data. The editor uses it for completion, inline docs and the reference page.
 * Keep it in sync with the bindings in [LuaEngine] and [JsEngine]. ApiDocsTest checks the names.
 */
data class ApiDoc(
    /** Full dotted name, e.g. `http.get`. */
    val name: String,
    val signature: String,
    val doc: String,
    val langs: Set<ScriptLang> = BOTH,
    val kind: Kind = Kind.FUNCTION,
    /** Its options or fields, listed under [doc]. */
    val fields: List<Field> = emptyList(),
) {
    enum class Kind { FUNCTION, NAMESPACE, VALUE, KEYWORD }

    /** One option or field: its [name], and what it is in a line or two. */
    data class Field(val name: String, val doc: String)

    /** The namespace part (`http` for `http.get`), or null for globals. */
    val qualifier: String? get() = name.substringBeforeLast('.', "").ifEmpty { null }

    /** The last segment (`get` for `http.get`). */
    val member: String get() = name.substringAfterLast('.')

    private companion object {
        val BOTH = setOf(ScriptLang.LUA, ScriptLang.JS)
    }
}

object ApiDocs {
    private val LUA = setOf(ScriptLang.LUA)
    private val JS = setOf(ScriptLang.JS)
    private val NS = ApiDoc.Kind.NAMESPACE
    private val VALUE = ApiDoc.Kind.VALUE

    /**
     * What `widget.show` does, the same words for Lua and JavaScript. The editor shows the start
     * on one line, so what the call does and returns comes first. Then comes `kind`, which a script
     * may leave out: the parser ([com.mtwabpin.kolahal.widgets.WidgetParser.parse]) then takes the
     * kind of the `@widget` line. The fields of each kind come last.
     */
    private val WIDGET_SHOW =
        "Fill this plugin's widget (it needs an @widget line); true when you placed it, false when it was only checked. " +
                "kind is the card to draw; without it, the kind on the @widget line. The Widgets tab has an example of each kind. " +
                WidgetKind.forScripts.joinToString(" ") { "${it.id}: ${widgetFields(it)}." } + " " +
                "Every kind: " + WidgetFields.COMMON.drop(1).joinToString { it.described } + ". " +
                "An unknown field is an error"

    /**
     * The fields of a [kind] widget, as the reference lists them, from their one declaration
     * ([WidgetFields]). Only the kinds a script can use are asked for.
     */
    private fun widgetFields(kind: WidgetKind): String =
        WidgetFields.ownOf(kind).joinToString { it.described }

    /** What `tty.screen` does, the same words for Lua and JavaScript: the editor shows the start on one line. */
    private val TTY_SCREEN =
        "Open a full-screen screen over home once the plugin has run, only when you start it. " +
                "Give it start(g) or frame(g, t, dt), or both. frame runs fps times a second " +
                "(0 to ${ScreenSession.MAX_FPS}, ${ScreenSession.DEFAULT_FPS} by default; with 0, only start, key and tap draw); " +
                "t and dt are milliseconds. key(k) gets each key (\"a\", \"up\", \"down\", \"left\", \"right\", \"enter\", \"space\", \"escape\", " +
                "\"tab\", \"delete\"), tap(col, row) each tap. resize(g) runs when the size changes, stop() when it closes. " +
                "A function that returns false closes the screen; without key a key closes it, without tap a tap does, and Back always does. " +
                "g.cols and g.rows are the size in cells, counted from 0. Draw with g.put(col, row, text, style?), g.fill(col, row, width, height, char?, style?), " +
                "g.clear(style?), g.box(col, row, width, height, style?) and g.bar(col, row, width, value, style?); style is a color role or " +
                "{ color, bg, bold, faint, italic, underline, strike, inverse }. Each call has ${ScreenSession.CALL_MS / 1000} s; " +
                "the screen stays for as long as you leave it open. A plugin with @uses tty is a command, with no timer, event or widget (needs @uses tty)"

    /**
     * What `page.show` does, the same words for Lua and JavaScript, in the order of the guide's Pages
     * section: what it does and returns (the editor shows the start on one line), its fields, its
     * cards, its frame, its taps, a page over a page, and a run that shows none.
     */
    private val PAGE_SHOW =
        "Open this plugin's page in the pages' window once the run ends, only in a run you started; true when it opens, " +
                "false where none can (its page switched off on its sheet, a typed command or a line's button, a run another plugin started): " +
                "then write to the log with page.log; gui <name> opens the page. On a timer or an event it is an error. " +
                "title (needed, ${WidgetParser.MAX_TITLE}), subtitle (${PageParser.MAX_SUBTITLE}: under the title, after the plugin's title), " +
                "cards (1 to ${PageParser.MAX_CARDS}, top to bottom, each a widget's description with its kind, as widget.show takes it, " +
                "and size: ${PageParser.SIZES.joinToString { it.id }}; a table takes no size: it is as tall as its rows), buttons (up to ${PageParser.MAX_BUTTONS} { label, icon, args, url, page, form, danger } " +
                "in one row at the bottom: args runs the plugin, url opens a link), refresh ({ args }: Refresh in the title row and a drag down), " +
                "staleAfter (seconds, as a card's: an older page says its age, and runs its refresh once as it comes back), " +
                "previous and next ({ label, args } each: the ends of the row of buttons, and a sideways swipe; with either, " +
                "buttons holds ${PageParser.MAX_BUTTONS_WITH_TURNS} at most), views (${PageParser.MIN_VIEWS} to ${PageParser.MAX_VIEWS} " +
                "{ label, args, on } under the title, exactly one with on = true). More cards or buttons is an error, not a cut. " +
                "On a page a list keeps ${WidgetParser.MAX_PAGE_ITEMS} rows and a text ${WidgetParser.MAX_PAGE_TEXT} characters; " +
                "a list is as tall as its rows, and a text, a stat and an agenda show all they hold, with size their least height; a card's own title names it, and one without has none. " +
                "A tap on a button, a card, a row, a menu's entry, a view, previous or next runs the plugin with its args, " +
                "event.name \"${PluginPages.EVENT}\" and event.label its label (\"${PluginPage.REFRESH}\" for Refresh); " +
                "a page.show in that run changes the page in place, else the page says the run's first line " +
                "(a page still loading shows its lines, with Try again). Quick taps count, as on a card. " +
                "With page = \"plugin\" the run's page opens over this one, and Back returns to the page under it as it was; four at most. " +
                "A page a widget's tap opened is that widget's: its runs have that widget's options and event.instance. " +
                "A run that ends after you left Kolahal, or while another page shows, leaves a line to open it"

    /** What `page.log` does, the same words for Lua and JavaScript: the editor shows the start on one line. */
    private val PAGE_LOG =
        "Write the page page.show takes to the log as one line, for where page.show returns false; it never opens a page. " +
                "The title and subtitle are the line's title; each card follows in the log's form: its title in bold, " +
                "a stat as big numbers, a list as a table of title, detail and trailing, a table as fmt.table writes it, a chart as its summary, " +
                "times as Kolahal writes them; buttons with args are the line's buttons. A page page.show refuses is an error here too"

    val all: List<ApiDoc> = listOf(
        ApiDoc(
            "log",
            "log(title, body?, ctx?) -> line",
            "Append a line to the terminal: the title bold, the body muted under it; ctx.url makes it a tappable link, ctx.copy is what Copy text copies, ctx.image shows an image under it, ctx.actions puts up to 3 buttons under it that run this plugin again (style = \"link\" shows one as a link), ctx.gap = true puts a small space above it to start a new item of a list, ctx.mono = \"1\" keeps it in the terminal font. line.set(title, body?, ctx?) changes it in place while the plugin runs"
        ),
        ApiDoc(
            "logs",
            "logs(titles)",
            "Append one title line per item: logs({ \"a\", \"b\" }) or logs(\"a\", \"b\")",
            LUA
        ),
        ApiDoc(
            "logs",
            "logs(titles)",
            "Append one title line per item: logs([\"a\", \"b\"]) or logs(\"a\", \"b\")",
            JS
        ),
        ApiDoc("md", "md", "Markdown lines: log, escape", kind = NS),
        ApiDoc(
            "md.log",
            "md.log(title, body?, ctx?) -> line",
            "Like log, reading Markdown: **bold**, *italic*, ~~strike~~, ++underline++, `code`, [text](https://…) links; lists (- item, 1. item) in the body"
        ),
        ApiDoc(
            "md.escape",
            "md.escape(text) -> string",
            "Text with Markdown marks escaped, to show web text literally in md.log"
        ),
        ApiDoc(
            "fmt",
            "fmt",
            "Styles for any log line: bold, italic, underline, strike, code, color, tag, link, list, table, bar, bars, ranges, stats, plain; and times in Kolahal's words: clock, day, ago, duration",
            kind = NS
        ),
        ApiDoc(
            "fmt.bold",
            "fmt.bold(text) -> string",
            "Text shown bold in the log; join it with other text"
        ),
        ApiDoc("fmt.italic", "fmt.italic(text) -> string", "Text shown in italics in the log"),
        ApiDoc(
            "fmt.underline",
            "fmt.underline(text) -> string",
            "Text shown underlined in the log"
        ),
        ApiDoc("fmt.strike", "fmt.strike(text) -> string", "Text shown struck through in the log"),
        ApiDoc(
            "fmt.code",
            "fmt.code(text) -> string",
            "Text shown as code (a shaded chip) in the log"
        ),
        ApiDoc(
            "fmt.color",
            "fmt.color(role, text) -> string",
            "Text in one of the theme's colors: accent, link, info, muted, text, good, warn, bad"
        ),
        ApiDoc(
            "fmt.list",
            "fmt.list(items, numbered?) -> string",
            "A list, one item per line, for a body: bullets, or 1., 2. … with numbered"
        ),
        ApiDoc(
            "fmt.table",
            "fmt.table(rows, {header?, align?}) -> string",
            "A table for a body: rows of cells; header names the columns; align is one letter a column, l or r"
        ),
        ApiDoc(
            "fmt.tag",
            "fmt.tag(role?, text) -> string",
            "A short label on a shaded chip in one of the theme's colors (accent without a role): LIVE, NEW, v1.2. A widget's list row draws it in its title, detail and trailing; other widget texts show its words"
        ),
        ApiDoc(
            "fmt.link",
            "fmt.link(text, url) -> string",
            "Text that opens url when tapped; a line can have several. Web links only, like ctx.url"
        ),
        ApiDoc(
            "fmt.bar",
            "fmt.bar(value, {max?, color?}) -> string",
            "A bar as wide as the line, for a body: value out of max (1 by default), in a color role"
        ),
        ApiDoc(
            "fmt.bars",
            "fmt.bars(rows, {max?, color?, unit?}) -> string",
            "A bar for each row, all on one scale, for a body. A row is a list in this order: label, value, text?, as { \"Mon\", 42 }"
        ),
        ApiDoc(
            "fmt.ranges",
            "fmt.ranges(rows, {min?, max?, color?, unit?}) -> string",
            "A bar from low to high for each row, all on one scale, for a body: a forecast's days. A row is a list in this order: label, low, high, lowText?, highText?"
        ),
        ApiDoc(
            "fmt.stats",
            "fmt.stats(items) -> string",
            "A line of big numbers for a body: the first big, the rest smaller, each label under its number. An item is a list in this order: value, label. Up to 5"
        ),
        ApiDoc(
            "fmt.plain",
            "fmt.plain(text) -> string",
            "The text without its styles, for anything other than the log"
        ),
        // The time words: plain text, so they serve a log line, a widget and a page alike.
        ApiDoc(
            "fmt.clock",
            "fmt.clock(t) -> string",
            "A time of day as Kolahal writes it: 15:00, or 3:00 PM with clock.24h off. t is in seconds since 1970, as the API gives times (a notification's time is in milliseconds)"
        ),
        ApiDoc(
            "fmt.day",
            "fmt.day(t) -> string",
            "A day as the Agenda card heads it: Today, Tomorrow, Yesterday, else Tue 20 Oct, with the year when it isn't this one. t is in seconds"
        ),
        ApiDoc(
            "fmt.ago",
            "fmt.ago(t) -> string",
            "How long ago t (seconds) was, as the Feeds page says it: now, 12 min, 2 h, 3 d, then the day (3 Dec)"
        ),
        ApiDoc(
            "fmt.duration",
            "fmt.duration(s) -> string",
            "A span of s seconds as usage writes screen time: 4h 12m, 3h, 38m"
        ),
        ApiDoc(
            "notify",
            "notify(title, body, ctx?) -> bool",
            "Post a notification if this plugin's notifications are on; true when it was posted. ctx.url opens on tap; at most 10 a run"
        ),
        ApiDoc(
            "status",
            "status(text, opts?)",
            "This plugin's status line (the first line of text, up to ${HostApi.STATUS_MAX} characters), in its card and status, and at the top of home once you pin the plugin; opts.progress (0 to 1) adds a bar there, opts.color (a role: good, warn, bad…) is the bar's color, opts.refresh (seconds, 10 at the fastest) runs it again that often while it shows; status(nil) or status(null) clears it; ${HostApi.MAX_STATUS_PER_RUN} changes a run"
        ),
        // Every `@uses` item is named, from the list itself: a new item can't be left out here.
        ApiDoc(
            "allowed",
            "allowed(what) -> bool",
            "Whether this plugin may use `what`: internet, header, widget (true once you placed its widget), ${
                ScriptMeta.USES.joinToString(", ")
            } or an @on event"
        ),
        ApiDoc(
            "widget",
            "widget",
            "This plugin's widget on the widgets page: show, clear",
            kind = NS
        ),
        ApiDoc("widget.show", "widget.show{ kind, title, … } -> bool", WIDGET_SHOW, LUA),
        ApiDoc("widget.show", "widget.show({ kind, title, … }) -> bool", WIDGET_SHOW, JS),
        ApiDoc(
            "widget.clear",
            "widget.clear()",
            "Remove the widget's content; its card then has nothing to show"
        ),
        ApiDoc("page", "page", "This plugin's page of cards and buttons, opened when you run it: show, log", kind = NS),
        ApiDoc("page.show", "page.show{ title, subtitle, cards, buttons } -> bool", PAGE_SHOW, LUA),
        ApiDoc("page.show", "page.show({ title, subtitle, cards, buttons }) -> bool", PAGE_SHOW, JS),
        ApiDoc("page.log", "page.log{ title, subtitle, cards, buttons }", PAGE_LOG, LUA),
        ApiDoc("page.log", "page.log({ title, subtitle, cards, buttons })", PAGE_LOG, JS),
        ApiDoc("form", "form", "The run of a form that a widget's action or a line's button opened: error", kind = NS),
        ApiDoc(
            "form.error",
            "form.error(message, field?)",
            "In a form's run, refuse its values: the form stays open with the message under the field named field, or under its title, and your values; the last call counts, and the plugin goes on unless it returns. In any other run, an error line in the log"
        ),
        ApiDoc("shader", "shader", "Values that shaders' parameters can follow, and one-off shaders: give, play", kind = NS),
        ApiDoc(
            "shader.give",
            "shader.give(name, value)",
            "Give a value under a name from @gives: a number from 0 to 1, or a word; nil/null takes it away. A shader's parameter follows it when you pick it there"
        ),
        ApiDoc(
            "shader.play",
            "shader.play(name, seconds?)",
            "Play a one-off shader, such as hearts, over home once, for seconds (1 to 10) or its own time; one a run (needs @uses effects)"
        ),
        ApiDoc("tty", "tty", "A full-screen screen of its own over home, drawn on the character grid: screen", kind = NS),
        ApiDoc("tty.screen", "tty.screen{ fps, title, start, frame, key, tap, resize, stop }", TTY_SCREEN, LUA),
        ApiDoc("tty.screen", "tty.screen({ fps, title, start, frame, key, tap, resize, stop })", TTY_SCREEN, JS),
        ApiDoc("sleep", "sleep(ms)", "Pause up to ${HostApi.SLEEP_MAX_MS} ms", LUA),
        ApiDoc("sleep", "await sleep(ms)", "Pause up to ${HostApi.SLEEP_MAX_MS} ms (async)", JS),
        ApiDoc("print", "print(...)", "Log the values joined by tabs", LUA),
        ApiDoc("args", "args", "Arguments when run as a command, or a tap's or button's args (list of strings)", kind = VALUE),
        ApiDoc("argline", "argline", "Arguments joined by spaces", kind = VALUE),
        ApiDoc(
            "event",
            "event",
            "What started this run, an @on event, its timer (every), an @at time (at), a run it set itself (schedule), a button under its line or a tap on its widget (action), a tap on its page (page), a pinned status line's refresh (refresh) or the widgets page asking for new content (widget) (event.name, time and times, label, widget, instance, values, app, title, text, level…); a form's run has its values by field name in event.values (text, numbers, true/false; an empty optional field is left out, or gets its default); nil/null otherwise",
            kind = VALUE
        ),
        ApiDoc(
            "options",
            "options",
            "Its @option values by name, as text: your value if set, otherwise the default (options.city)",
            kind = VALUE
        ),

        ApiDoc("http", "http", "HTTP client: get, cached, request", kind = NS),
        ApiDoc(
            "http.get",
            "http.get(url, headers?) -> { status, ok, body, headers }",
            "HTTP GET; ok is true for 2xx, header names are lowercase, and up to ${HostApi.MAX_BODY / (1024 * 1024)} MB of the body is read",
            LUA
        ),
        ApiDoc(
            "http.get",
            "await http.get(url, headers?) -> { status, ok, body, headers }",
            "HTTP GET (async); ok is true for 2xx, header names are lowercase, and up to ${HostApi.MAX_BODY / (1024 * 1024)} MB of the body is read",
            JS
        ),
        ApiDoc(
            "http.cached",
            "http.cached(url, seconds?=600) -> response",
            "GET, reusing this plugin's stored response while fresh; adds `cached`",
            LUA
        ),
        ApiDoc(
            "http.cached",
            "await http.cached(url, seconds?=600) -> response",
            "GET, reusing this plugin's stored response while fresh; adds `cached`",
            JS
        ),
        ApiDoc(
            "http.request",
            "http.request{ url, method, body, contentType, headers, timeout, auth } -> response",
            "Any method; a table body is sent as JSON; timeout: seconds to wait, up to ${HostApi.MAX_REQUEST_TIMEOUT_S}; auth = { user, password }: HTTP Basic auth, where either may be a secrets.get mark (not with an Authorization header; no : in user); a PUT, PATCH or DELETE isn't followed on a 301, 302 or 303 redirect: that is its answer, with ok false",
            LUA
        ),
        ApiDoc(
            "http.request",
            "await http.request({ url, method, body, contentType, headers, timeout, auth }) -> response",
            "Any method; an object body is sent as JSON; timeout: seconds to wait, up to ${HostApi.MAX_REQUEST_TIMEOUT_S}; auth: { user, password }: HTTP Basic auth, where either may be a secrets.get mark (not with an Authorization header; no : in user); a PUT, PATCH or DELETE isn't followed on a 301, 302 or 303 redirect: that is its answer, with ok false",
            JS
        ),

        ApiDoc("rss", "rss", "Feeds: fetch, fresh, parse", kind = NS),
        ApiDoc(
            "rss.fetch",
            "rss.fetch(url) -> { title, link, icon, items }",
            "Download and parse an RSS/Atom feed",
            LUA
        ),
        ApiDoc(
            "rss.fetch",
            "await rss.fetch(url) -> { title, link, icon, items }",
            "Download and parse an RSS/Atom feed",
            JS
        ),
        ApiDoc(
            "rss.fresh",
            "rss.fresh(url) -> { title, link, icon, items }",
            "Only items not returned before; marked seen if the run succeeds",
            LUA
        ),
        ApiDoc(
            "rss.fresh",
            "await rss.fresh(url) -> { title, link, icon, items }",
            "Only items not returned before; marked seen if the run succeeds",
            JS
        ),
        ApiDoc(
            "rss.parse",
            "rss.parse(xml) -> { title, link, icon, items = [{ title, link, id, date, summary, image, author, duration, comments, time }] }",
            "Parse feed XML. image and icon are https addresses; duration and time are seconds; date is the feed's own text"
        ),

        ApiDoc("store", "store", "Persistent per-plugin strings: get, set", kind = NS),
        ApiDoc("store.get", "store.get(key) -> string?", "Read a stored string"),
        ApiDoc("store.set", "store.set(key, value)", "Store a string; nil/null deletes it"),
        ApiDoc("secrets", "secrets", "API keys and tokens you set for this plugin: get", kind = NS),
        ApiDoc(
            "secrets.get",
            "secrets.get(name) -> string?",
            "A placeholder for the value you set for an @secret name, filled in only in requests to its site; nil/null until you set it"
        ),

        ApiDoc("clipboard", "clipboard", "Clipboard: get, set", kind = NS),
        ApiDoc(
            "clipboard.get",
            "clipboard.get() -> string?",
            "Clipboard text; usually nil/null in timers, and always for a copy marked sensitive, such as a password (needs @uses clipboard)"
        ),
        ApiDoc(
            "clipboard.set",
            "clipboard.set(text)",
            "Copy text to the clipboard, up to ${"%,d".format(Locale.ROOT, HostApi.MAX_CLIP)} characters (needs @uses clipboard)"
        ),

        ApiDoc(
            "device",
            "device",
            "Device info: battery, network, unlocks; Do Not Disturb, the work profile",
            kind = NS
        ),
        ApiDoc(
            "device.battery",
            "device.battery() -> { level, charging }",
            "Battery percent (nil/null when unknown) and charging state"
        ),
        ApiDoc(
            "device.network",
            "device.network() -> string",
            "\"wifi\", \"cell\", \"eth\", \"vpn\", \"net\" or \"offline\""
        ),
        ApiDoc(
            "device.unlocks",
            "device.unlocks(days?) -> number | list",
            "Today's unlock count; with days (1 to $MAX_UNLOCK_DAYS), a list of the counts of the last days instead, the oldest first: one a day up to today's, the last, 0 for a day with none; the days before the first with a count are left out"
        ),
        ApiDoc(
            "device.unlockLimit",
            "device.unlockLimit() -> number?",
            "Your daily unlock limit (usage.unlock-limit); nil/null without one"
        ),
        ApiDoc(
            "device.dnd",
            "device.dnd() -> string?",
            "Do Not Disturb: \"off\", \"priority\", \"alarms\" or \"none\" (needs @uses dnd)"
        ),
        ApiDoc(
            "device.setDnd",
            "device.setDnd(mode) -> bool",
            "Set Do Not Disturb to \"off\", \"on\" (or \"priority\"), \"alarms\" or \"none\"; false without Do Not Disturb access (needs @uses dnd)"
        ),
        ApiDoc(
            "device.work",
            "device.work() -> string?",
            "The work profile: \"on\" or \"paused\"; nil/null without one (needs @uses work)"
        ),
        ApiDoc(
            "device.setWork",
            "device.setWork(on) -> bool",
            "Resume (true or \"on\") or pause (false or \"off\") the work profile; false if Android refuses (needs @uses work)"
        ),

        ApiDoc("apps", "apps", "Installed apps: list", kind = NS),
        ApiDoc(
            "apps.list",
            "apps.list() -> [{ label, pkg, profile }]",
            "Launchable apps across profiles, by label; profile is \"personal\" or \"other\"; a paused profile and the private space are left out (needs @uses apps)"
        ),

        ApiDoc("notifications", "notifications", "Recent notifications: recent", kind = NS),
        ApiDoc(
            "notifications.recent",
            "notifications.recent(n?=20) -> [{ pkg, app, title, text, time }]",
            "Newest first, up to ${HostApi.MAX_NOTIFICATIONS}, dismissed ones too; time is in milliseconds (needs @uses notifications and notification access)"
        ),

        ApiDoc("todos", "todos", "Your to-do list: list, setDone", kind = NS),
        ApiDoc(
            "todos.list",
            "todos.list() -> [{ id, text, done, pinned, tags, description, due, allDay }]",
            "Your todos in the list's order, the open ones first (pinned on top), then the done ones, as the todo command lists them; tags a list of words (work, not #work); due in seconds, allDay for a day alone; up to ${HostData.MAX_TODOS} (needs @uses todos)"
        ),
        ApiDoc(
            "todos.setDone",
            "todos.setDone(id, done) -> bool",
            "Mark the todo with this id done (true) or open again (false); true when it changed; at most ${HostData.MAX_TODO_CHANGES} per run (needs @uses todos)"
        ),
        ApiDoc("notes", "notes", "Your notes: list", kind = NS),
        ApiDoc(
            "notes.list",
            "notes.list(n?=10) -> [{ id, text, created, pinned }]",
            "Your notes, pinned ones first, then newest first, up to ${HostData.MAX_NOTES}; created is a time in seconds; pinned is whether it is pinned to the top of Notes (needs @uses notes)"
        ),
        ApiDoc("reminders", "reminders", "Your reminders: list", kind = NS),
        ApiDoc(
            "reminders.list",
            "reminders.list() -> [{ id, text, at, repeats }]",
            "The reminders that are set, soonest first, up to ${HostData.MAX_REMINDERS}; at is a time in seconds; repeats says how one repeats, and is nil/null for one that doesn't (needs @uses reminders)"
        ),
        ApiDoc("calendar", "calendar", "The phone's calendar: events", kind = NS),
        ApiDoc(
            "calendar.events",
            "calendar.events(days?=3) -> [{ id, title, starts, ends, allDay }]",
            "The events of the next days (1 to ${HostData.MAX_CALENDAR_DAYS}), up to ${HostData.MAX_EVENTS}, with times in seconds as an agenda widget takes them; an event that has ended is left out; empty without the calendar permission (needs @uses calendar)"
        ),
        ApiDoc("feeds", "feeds", "The feeds you follow: unread", kind = NS),
        ApiDoc(
            "feeds.unread",
            "feeds.unread(n?=10) -> [{ id, feed, title, link, date, summary, image, author, duration, comments, time }]",
            "The unread items of your feeds, newest first, up to ${HostData.MAX_FEED_ITEMS}, as Kolahal fetched them: no request is made, and nothing is marked read (needs @uses feeds)"
        ),

        ApiDoc(
            "usage",
            "usage",
            "Your screen time, data use and unused apps: today, days, data, unused, summary; each gives nil/null without usage access or with its switch off",
            kind = NS
        ),
        ApiDoc(
            "usage.today",
            "usage.today(n?=10) -> { total, limit, color, apps = [{ app, pkg, minutes }] }",
            "Today's screen time in minutes since midnight, and the n apps used most, biggest first, up to 30. limit is your daily limit in minutes (nil: none), color \"warn\" from it and \"bad\" from one and a half times it (needs @uses usage)"
        ),
        ApiDoc(
            "usage.days",
            "usage.days(n?=7) -> [minutes]",
            "The screen time of each of the last n days (1 to ${HostData.MAX_USAGE_DAYS}), oldest first: one a day up to today, the last, 0 for a day with no use; the days before Android's data starts are left out (needs @uses usage)"
        ),
        ApiDoc(
            "usage.data",
            "usage.data(since?) -> { mobile, wifi }",
            "The bytes of mobile and Wi-Fi data used since a time in seconds (by default, midnight); \"month\" gives your data plan's month instead, adding since, plan, pace and daysLeft; mobile is nil/null on Android 9 (needs @uses usage)"
        ),
        ApiDoc(
            "usage.unused",
            "usage.unused(days?=30) -> [{ app, pkg, days, bytes }]",
            "The apps not opened for days days or more (${HostData.UNUSED_DAYS.first} to ${HostData.UNUSED_DAYS.last}), up to ${HostData.MAX_UNUSED}; days is nil when no use is recorded, bytes the app's size, nil when Android doesn't tell (needs @uses usage)"
        ),
        ApiDoc(
            "usage.summary",
            "usage.summary(period, app?) -> { perDay, rows = [{ from, to, minutes, perDay, unlocks, current }], top }",
            "Screen time over Android's weeks, months or years (\"week\", \"month\", \"year\"), all apps or one package, oldest first, as usage week, month and year show it; times in seconds; top is the 5 apps with the most time, { app, pkg, minutes }, nil/null for one package (needs @uses usage)"
        ),

        ApiDoc("launcher", "launcher", "Drive the launcher: run", kind = NS),
        ApiDoc(
            "launcher.run",
            "launcher.run(command) -> bool",
            "Run a terminal command (needs @uses commands); only when started from the prompt, at most ${HostApi.MAX_COMMANDS_PER_RUN} per run"
        ),

        ApiDoc("termux", "termux", "Termux, the terminal app: run", kind = NS),
        ApiDoc(
            "termux.run",
            "termux.run(line, { timeout }?) -> { stdout, stderr, code }",
            "Run a command line in Termux's shell, in the background, and wait for it; code is the exit code; timeout: seconds to wait, up to ${HostApi.MAX_REQUEST_TIMEOUT_S}, ${Termux.PLUGIN_WAIT_MS / 1000} by default. It stops the run when Termux isn't installed or doesn't take commands from other apps (allow-external-apps), or Kolahal lacks its permission. Never with one of its secrets (needs @uses termux, and the internet: a command reaches any site)",
            LUA
        ),
        ApiDoc(
            "termux.run",
            "await termux.run(line, { timeout }?) -> { stdout, stderr, code }",
            "Run a command line in Termux's shell, in the background, and wait for it (async); code is the exit code; timeout: seconds to wait, up to ${HostApi.MAX_REQUEST_TIMEOUT_S}, ${Termux.PLUGIN_WAIT_MS / 1000} by default. It stops the run when Termux isn't installed or doesn't take commands from other apps (allow-external-apps), or Kolahal lacks its permission. Never with one of its secrets (needs @uses termux, and the internet: a command reaches any site)",
            JS
        ),

        ApiDoc("backup", "backup", "Your full backup: text", kind = NS),
        ApiDoc(
            "backup.text",
            "backup.text() -> string",
            "The whole backup as JSON text, what Settings → Backup → Export everything saves, made now; for a plugin that uploads it (with http.request). Once a run. It stops the run when the switch is off, or when the backup is too big to import again. JavaScript passes no string over 4 MB, so send a large one from Lua (needs @uses backup)"
        ),

        ApiDoc("schedule", "schedule", "This plugin's own next runs: at, list, cancel", kind = NS),
        ApiDoc(
            "schedule.at",
            "schedule.at(time, { id, args }?)",
            "Run this plugin once at time, in seconds as os.time() and Date.now() / 1000 give it. id: text of up to ${PlannedRuns.MAX_ID} characters, \"${PlannedRuns.DEFAULT_ID}\" without one; a waiting run with the same id is replaced. args: the words the run starts with, up to ${HostApi.MAX_ACTION_ARGS} characters. The run's event is { name = \"schedule\", id, at }. To repeat, set the next run in each run. At most ${PlannedRuns.MAX} waiting, 5 minutes apart, up to 366 days ahead; a run missed while the phone was off runs late. It stops the run when the switch is off (needs @uses schedule)"
        ),
        ApiDoc(
            "schedule.list",
            "schedule.list() -> { { id, at, args } }",
            "The runs this plugin set that are still waiting, the earliest first; at is in seconds; empty when the switch is off (needs @uses schedule)"
        ),
        ApiDoc(
            "schedule.cancel",
            "schedule.cancel(id?) -> bool",
            "Cancel the waiting run with this id, or all of them without one; true when there was one (needs @uses schedule)"
        ),

        ApiDoc("web", "web", "Web links: open", kind = NS),
        ApiDoc(
            "web.open",
            "web.open(url) -> bool",
            "Open a web link (http or https, up to ${WebOpen.MAX_LENGTH} characters) in your browser or the app for it; true when it went to open. Only in a run you started (not by another plugin), at most ${WebOpen.MAX_PER_RUN} per run, never with one of its secrets; needs the internet"
        ),

        ApiDoc("json", "json", "JSON: encode, decode", LUA, NS),
        ApiDoc(
            "json.encode",
            "json.encode(value) -> string",
            "Serialize a table/value to JSON",
            LUA
        ),
        ApiDoc("json.decode", "json.decode(text) -> value", "Parse JSON into tables", LUA),

        ApiDoc("console", "console", "console.log / console.error", JS, NS),
        ApiDoc("console.log", "console.log(...values)", "Log the values joined by spaces", JS),
        ApiDoc("console.error", "console.error(...values)", "Log the values as an error line", JS),
    )

    val luaKeywords = listOf(
        "and",
        "break",
        "do",
        "else",
        "elseif",
        "end",
        "false",
        "for",
        "function",
        "goto",
        "if",
        "in",
        "local",
        "nil",
        "not",
        "or",
        "repeat",
        "return",
        "then",
        "true",
        "until",
        "while",
    )

    val jsKeywords = listOf(
        "async",
        "await",
        "break",
        "case",
        "catch",
        "const",
        "continue",
        "default",
        "do",
        "else",
        "false",
        "finally",
        "for",
        "function",
        "if",
        "in",
        "let",
        "new",
        "null",
        "of",
        "return",
        "switch",
        "this",
        "throw",
        "true",
        "try",
        "typeof",
        "undefined",
        "var",
        "while",
    )

    fun keywords(lang: ScriptLang) = if (lang == ScriptLang.LUA) luaKeywords else jsKeywords

    private val byLang: Map<ScriptLang, List<ApiDoc>> = ScriptLang.entries.associateWith { lang ->
        all.filter { lang in it.langs } +
                keywords(lang).map { ApiDoc(it, it, "keyword", setOf(lang), ApiDoc.Kind.KEYWORD) }
    }

    private val byName: Map<ScriptLang, Map<String, ApiDoc>> =
        byLang.mapValues { (_, docs) ->
            docs.filter { it.kind != ApiDoc.Kind.KEYWORD }.associateBy { it.name }
        }

    /** API entries and keywords available in [lang]. */
    fun forLang(lang: ScriptLang): List<ApiDoc> = byLang.getValue(lang)

    /** The API entry called [name] in [lang]. Keywords are not included. */
    fun find(name: String, lang: ScriptLang): ApiDoc? = byName.getValue(lang)[name]

    fun isNamespace(name: String, lang: ScriptLang) =
        find(name, lang)?.kind == ApiDoc.Kind.NAMESPACE

    /**
     * A comment line at the top of a script ([ScriptMeta]). [args] is the text after its name, or
     * empty if there is none. [example] is the line as a script has it, without the comment mark:
     * `@every 30m`.
     */
    data class Directive(val name: String, val args: String, val doc: String, val example: String)

    /** Every `@` line, for the editor's reference. Each line says what the script is, how it runs or what it may use. */
    val directives: List<Directive> = listOf(
        Directive("command", "", "Run it by its name from the prompt", example = "@command"),
        Directive("desc", "<text>", "One-line description, in help, suggestions and Plugins", example = "@desc The weather in one city"),
        Directive("usage", "[<args>]", "Its arguments, like a usage line in help: [<city>]", example = "@usage [<city>]"),
        Directive(
            "widget", "<kind> [<size>]",
            "It has a widget for the widgets page, filled with widget.show. Kinds: " + WidgetKind.forScripts.joinToString(
                " "
            ) { it.id } +
                    ". Sizes: " + WidgetSize.entries.joinToString(" ") { it.id },
            example = "@widget list 4x2",
        ),
        Directive("page", "[<args>]", "It has a page (page.show): gui <name> runs it with these arguments to open it", example = "@page list"),
        Directive(
            "on",
            "<event>, …",
            "Run on these events: " + ScriptMeta.EVENTS.joinToString(" ") +
                    ". After notification, package names limit it to those apps: @on notification com.example.chat org.example.mail, unlock",
            example = "@on charger, unplug",
        ),
        Directive(
            "uses",
            "<what>, …",
            "What it may use, if you allow it: " + ScriptMeta.USES.joinToString(" "),
            example = "@uses todos, reminders",
        ),
        Directive(
            "option",
            "<name> <default> <description>",
            "A setting you change without editing the code, read as options.<name>; a default of a|b|c offers a choice",
            example = "@option city Tokyo The city to show",
        ),
        Directive(
            "secret",
            "<NAME> <site> <description>",
            "A key you set in its sheet, never in the code; read with secrets.get, sent only to that site",
            example = "@secret API_KEY api.example.com Your key",
        ),
        Directive(
            "connects",
            "<host> …",
            "The hosts its requests and pictures go to: api.example.com, *.example.com for its subdomains, or * for any; a request to another one stops the run",
            example = "@connects api.example.com *.example.org",
        ),
        Directive("service", "<name>", "The outside service it talks to, for About this service: Urban Dictionary", example = "@service Example Weather"),
        Directive("terms", "<https URL>", "The service's terms or privacy page, linked in About this service", example = "@terms https://example.com/terms"),
        Directive("content", "ai|people|data", "What the service's answers are: written by an AI, by people on the web, or facts (data, the default)", example = "@content data"),
        Directive("gives", "<name>, …", "The values it gives with shader.give, for shaders' parameters to follow", example = "@gives battery, steps"),
        Directive("every", "<15m|1h|1d>", "The timer it suggests, set when it is added: 15m at the shortest, a week at most, or off", example = "@every 30m"),
        Directive("at", "<HH:mm>, …", "The daily times it suggests", example = "@at 07:30, 21:00"),
        Directive("notify", "", "Suggests allowing notifications", example = "@notify"),
        Directive("title", "<text>", "Display name, shown in Plugins", example = "@title Weather"),
        Directive("icon", "<name>", "An icon name, as a widget's icon: its log lines end with the icon in place of its name", example = "@icon sun"),
        Directive("author", "<name>", "Who wrote it", example = "@author Your name"),
        Directive("version", "<x.y>", "Raise it when sharing an update", example = "@version 1.0"),
        Directive("tags", "<word>, …", "Search keywords", example = "@tags weather, forecast"),
        Directive("requires", "<x.y.z>", "Minimum Kolahal version", example = "@requires 1.12.0"),
    )
}
