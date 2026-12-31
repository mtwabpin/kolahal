// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.termux.Termux
import com.mtwabpin.kolahal.widgets.PageParser
import com.mtwabpin.kolahal.widgets.PluginPage
import com.mtwabpin.kolahal.widgets.ShaderPicture
import com.mtwabpin.kolahal.widgets.WidgetField
import com.mtwabpin.kolahal.widgets.WidgetFields
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetParser
import com.mtwabpin.kolahal.widgets.WidgetSize
import com.mtwabpin.kolahal.widgets.wordsOf
import java.util.Locale

/**
 * The script API as data. The editor uses it for completion, inline docs and the reference page.
 * Keep it in sync with the bindings in [LuaEngine] and [JsEngine]. ApiDocsTest checks the names.
 */
data class ApiDoc(
    /** Full dotted name, e.g. `http.get`. */
    val name: String,
    val signature: String,
    /** What it does and what it gives back, in one to three sentences. The editor shows it on one line. */
    val doc: String,
    val langs: Set<ScriptLang> = BOTH,
    val kind: Kind = Kind.FUNCTION,
    /**
     * Its options, the fields of what it takes and of what it gives back, listed under [doc]. A field of
     * a field has its path as its name: `actions.label`.
     */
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

    private fun f(name: String, doc: String) = ApiDoc.Field(name, doc)

    /** The theme's colors, as a script names them: "accent, link, info, muted, text, good, warn or bad". */
    private val ROLES = wordsOf(StyledText.ColorRole.entries.map { it.role })

    /**
     * The fields of a [kind] widget that are its own, for its page in the reference, from their one
     * declaration ([WidgetFields.ownOf]). Only the kinds a script can use are asked for.
     */
    fun widgetFields(kind: WidgetKind): List<ApiDoc.Field> = listed(WidgetFields.ownOf(kind))

    /** The fields a [kind] widget has as the other kinds do ([WidgetFields.commonOf]), for the same page. */
    fun everyKindFields(kind: WidgetKind): List<ApiDoc.Field> = listed(WidgetFields.commonOf(kind))

    /**
     * [fields] as the reference lists them, each followed by those of the table it holds, with [path]
     * before their names: `items`, `items.title`. A field that takes one of a few words names them first.
     */
    private fun listed(fields: List<WidgetField>, path: String = ""): List<ApiDoc.Field> = fields.flatMap { field ->
        val words = field.choices.takeIf { it.isNotEmpty() }?.let(::wordsOf)
        val said = listOfNotNull(words, field.about.ifEmpty { null }).joinToString(". ")
        listOf(f(path + field.name, said)) + listed(field.inner, "$path${field.name}.")
    }

    // The words below are the same for Lua and JavaScript: a call with an entry for each shares them.

    /** What `db.query` and `db.exec` take. */
    private val SQL_FIELDS = listOf(
        f("sql", "One statement, with a ? for each value"),
        f("values", "A list: text, numbers, true and false (1 and 0), and nil/null for NULL. A list or table goes in as JSON text"),
    )

    /** The `save` of the calls that make a file. */
    private const val MADE_SAVE = "A name for the plugin's folder (needs @uses files), or true for a file that this run alone has"

    private const val LEFT = "The names of plugins whose database couldn't be read, so it isn't in the backup. Keep your last copy of databases/<name>.db. Empty when all are there"

    private const val WIDGET_SHOW =
        "Fill this plugin's widget, which needs an @widget line. true when you placed it, false when it was only checked. " +
                "Each kind's own fields are on its page in the Widgets tab. An unknown field is an error"

    /** The fields every kind takes, with every kind's name at `kind`. */
    private val WIDGET_FIELDS: List<ApiDoc.Field> = listed(WidgetFields.COMMON).map { field ->
        if (field.name == "kind") f("kind", wordsOf(WidgetKind.forWidgets.map { it.id }) + ". " + field.doc) else field
    }

    private const val TTY_SCREEN =
        "Open a screen over home, drawn on a grid of cells, once the plugin's code has run. Only when you start it: " +
                "a plugin with @uses tty is a command, with no timer, event or widget (needs @uses tty)"

    private val SCREEN_FIELDS = listOf(
        f("fps", "How often frame runs, in times a second: 0 to ${ScreenSession.MAX_FPS}, ${ScreenSession.DEFAULT_FPS} without it. With 0, only start, key and tap draw"),
        f("title", "What a screen reader says for the screen. Without it, the plugin's name"),
        f("start(g)", "Runs once, when the screen opens. It needs start, frame or both"),
        f("frame(g, t, dt)", "Runs for each frame. t is the time since the screen opened, dt since the last frame, both in seconds with decimals"),
        f("key(k)", "Runs for each key: the character typed, or up, down, left, right, enter, space, escape, tab or delete. Without it, a key closes the screen"),
        f("tap(col, row)", "Runs for each tap, with its cell. Without it, a tap closes the screen"),
        f("resize(g)", "Runs when the size of the grid changes"),
        f("stop()", "Runs when the screen closes"),
        f("return false", "In any of these functions, closes the screen. Back always closes it; otherwise it stays open. Each call has ${ScreenSession.CALL_MS / 1000} second"),
        f("g.cols, g.rows", "The size of the grid in cells. Columns and rows count from 0"),
        f("g.put(col, row, text, style?)", "Writes text from a cell"),
        f("g.fill(col, row, width, height, char?, style?)", "Fills a rectangle with a character, or with blank cells"),
        f("g.clear(style?)", "Blanks every cell"),
        f("g.box(col, row, width, height, style?)", "Draws a frame of lines"),
        f("g.bar(col, row, width, value, style?)", "Draws a bar, filled to value, from 0 to 1"),
        f("style", "A color role ($ROLES), or { ${(listOf("color", "bg") + ScreenFrame.FLAGS.keys).joinToString()} }: two color roles, the others true or false"),
    )

    private const val PAGE_SHOW =
        "Open this plugin's page when the run ends, only in a run you started. true when it opens, false where it can't: then use page.log. " +
                "On a timer or an event it is an error. gui <name> opens the page too"

    private val PAGE_FIELDS = listOf(
        f("title", "Needed. The page's name, up to ${WidgetParser.MAX_TITLE} characters"),
        f("subtitle", "A line under the title, after the plugin's title, up to ${PageParser.MAX_SUBTITLE} characters"),
        f("cards", "Needed. 1 to ${PageParser.MAX_CARDS} cards, top to bottom, each with a kind and its fields, as widget.show takes them. A list keeps ${WidgetParser.MAX_PAGE_ITEMS} rows here, a text ${WidgetParser.MAX_PAGE_TEXT} characters"),
        f("cards.kind", "Any kind of the Widgets tab. web, a card with HTML of the plugin's own, and contents, sections that fold, are for a page alone"),
        f("cards.title", "The card's name, shown over it. Without one, the card has none"),
        f("cards.size", "${wordsOf(PageParser.SIZES.map { it.id })}. A list, a text, a stat and an agenda grow to show all they hold, with the size as their least height. Not on a table, a web or a contents card, which are as tall as what they hold"),
        f("buttons", "Up to ${PageParser.MAX_BUTTONS} in a row at the bottom, or ${PageParser.MAX_BUTTONS_WITH_TURNS} with previous or next. More is an error, as with cards"),
        f("buttons.label", "Needed. The button's text, up to ${WidgetParser.MAX_TAP_LABEL} characters"),
        f("buttons.icon", "An icon's name, or an emoji or a letter"),
        f("buttons.args", "What the plugin runs again with, up to ${WidgetParser.MAX_ARGS} characters"),
        f("buttons.url", "In place of args: a web link to open"),
        f("buttons.page", "plugin, with args: the run's page opens over this one, and Back returns to this one as it was. Up to four at once"),
        f("buttons.form", "With args: a form to fill in before the run. The Forms tab has its fields"),
        f("buttons.danger", "true: it removes something, so its form's button is red"),
        f("buttons.main", "true on one button: it is wide and filled, and the others are round with only their icons. Each of those needs an icon or a url"),
        f("refresh", "{ args }: what the plugin runs with for Refresh in the title row, and for a drag down. args may be empty"),
        f("back", "{ args }: what the plugin runs with to show the page again as Back takes away a page over it. Without it the page shows as it was. Since 1.28.0"),
        f("staleAfter", "How many seconds the page counts as current, ${WidgetParser.MIN_STALE} to ${WidgetParser.MAX_STALE}, an hour without it. An older page says its age, and runs its refresh once when it comes back"),
        f("previous", "{ label, args }: the page before this one, at the start of the bottom row, and a swipe sideways. Both are needed"),
        f("next", "{ label, args }: the page after this one, at the end of the bottom row, and a swipe the other way. Both are needed"),
        f("pager", "How previous and next show beside a button of the page's own. arrows, without it: an arrow at each end of the button's line. names: their labels in a line over the button. Needs Kolahal 1.15.0"),
        f("views", "${PageParser.MIN_VIEWS} to ${PageParser.MAX_VIEWS} choices under the title, such as Today and Weeks"),
        f("views.label", "Needed. Its text, up to ${PageParser.MAX_VIEW_LABEL} characters"),
        f("views.args", "Needed. What the plugin runs with to show it"),
        f("views.on", "true on the one that shows: exactly one"),
        f("event", "A tap on a button, a card, a row, a menu entry, a view, previous or next runs the plugin with its args: event.name is \"${PluginPages.EVENT}\", event.label what was tapped (\"${PluginPage.REFRESH}\" for Refresh). Quick taps count, as on a card"),
        f("event.instance", "A page that a widget's tap opened has that widget's options and instance in its runs"),
        f("page.show", "In the run of a tap, changes the page in place. Without it, the page says the run's first line, or all of its lines with Try again if it was still loading"),
        f("true", "The page opens. If you left Kolahal or another page shows by then, a line in the log opens it"),
        f("false", "The page is switched off on the plugin's sheet, or the run came from a typed command, a line's button or another plugin"),
    )

    private const val PAGE_LOG =
        "Write the page that page.show takes to the log as one line, for where page.show returns false. " +
                "It never opens a page. A page that page.show refuses is an error here too"

    private val PAGE_LOG_FIELDS = listOf(
        f("title, subtitle", "The line's title"),
        f("cards", "One after the other, each under its title in bold. Times are written as Kolahal writes them"),
        f("stat", "Big numbers, as fmt.stats"),
        f("list", "A table of title, detail and trailing"),
        f("table", "As fmt.table writes it"),
        f("chart", "Its summary"),
        f("contents", "Each section's title and how many of its items are done, over a table of its items"),
        f("buttons", "Those with args are the line's buttons"),
    )

    private val LOG_FIELDS = listOf(
        f("ctx.url", "A web link. A tap on the line opens it (needs @uses internet)"),
        f("ctx.copy", "What Copy text copies: a part of what the line shows, or its url. Anything else is dropped"),
        f("ctx.image", "A web link to a picture, shown under the line (needs @uses internet)"),
        f("ctx.actions", "Up to ${HostApi.MAX_ACTIONS} buttons under the line. A tap runs this plugin again. Only on the lines of a saved plugin"),
        f("ctx.actions.label", "Needed. The button's text, up to ${HostApi.MAX_ACTION_LABEL} characters"),
        f("ctx.actions.args", "What the plugin runs with, up to ${HostApi.MAX_ACTION_ARGS} characters"),
        f("ctx.actions.form", "With args: a form to fill in before the run. The Forms tab has its fields"),
        f("ctx.actions.danger", "true: it removes something, so its form's button is red"),
        f("ctx.actions.style", "button or link. Without it, button"),
        f("ctx.gap", "true: a small space above the line, to start a new item of a list"),
        f("ctx.mono", "\"1\": the line keeps the terminal font"),
        f("line.set(title, body?, ctx?)", "Changes the line in place while the plugin runs, up to ${HostApi.MAX_SETS_PER_RUN} times a run. The last change always counts"),
    )

    private val EVENT_FIELDS = listOf(
        f("name", "An @on event, such as charger or vpn (@on lists them), or one of the names in quotes below"),
        f("\"setup\"", "The plugin's setup, with @setup"),
        f("\"every\"", "The plugin's timer"),
        f("\"at\"", "One of its daily times"),
        f("\"schedule\"", "A run it set itself with schedule.at"),
        f("\"action\"", "A tap on its widget or on a button under its line"),
        f("\"page\"", "A tap on its page"),
        f("\"share\"", "You shared something with it from another app, with @share"),
        f("\"notification-action\"", "A tap on a button of its notification"),
        f("\"refresh\"", "The refresh of its status line, pinned at the top"),
        f("\"widget\"", "The widgets page asks for new content"),
        f("first", "setup: true when it was never set up on this phone"),
        f("time", "at: the daily time, such as 07:30. notification: when it came, in seconds"),
        f("times", "at: all its daily times, the earliest first"),
        f("id", "schedule: the id of the run. todo and reminder: its id, a number"),
        f("at", "schedule: the time the run was set for, in seconds. alarm: the time of the next alarm, in seconds, or nothing when none is set. reminder: when it was due, in seconds"),
        f("label", "action, page and notification-action: the label of what was tapped, if it has one"),
        f("widget", "action: true for a tap on its widget"),
        f("values", "A form's values by field name: text, numbers, true or false. An empty optional field is left out, or gets its default"),
        f("instance", "The number of a further widget of this plugin, as text: \"2\", \"3\". The first has none"),
        f("level", "charger, unplug and battery: the battery, in percent"),
        f("plug", "charger and unplug, while plugged in: ac, usb, wireless or other"),
        f("app", "notification: the app's name"),
        f("pkg", "notification: the app's package name"),
        f("kind", "share: text, link or image"),
        f("title", "notification: its title. share: the title the other app gave, if it gave one"),
        f("text", "notification: its text, cut at 2,000 characters. share: the shared text, cut at ${"%,d".format(java.util.Locale.ROOT, PluginShare.MAX_TEXT)}. todo and reminder: its text"),
        f("url", "share, for a link: the first web address in the text"),
        f("file", "share, for an image: the picture, for wallpaper.set or http.request's file. It is there for this run only"),
        f("network", "wifi: \"wifi\""),
        f("on", "vpn, do-not-disturb, power-saver and airplane: true when it went on, false when it went off"),
        f("low", "battery: true when it got low, false when it is fine again"),
        f("mode", "ringer: normal, vibrate or silent"),
        f("dark", "theme: true for the dark theme, false for the light one"),
        f("done, pinned, tags, description, due, allDay", "todo: the other fields todos.list gives"),
        f("repeats", "reminder: how it repeats, in words, if it does"),
        f("type", "headset: its kind: wired, bluetooth or usb"),
        f("device", "headset: its name"),
        f("mic", "headset: whether it has a microphone"),
        f("uptime", "boot: how long the phone has been on, in seconds"),
    )

    private val RESPONSE_FIELDS = listOf(
        f("status", "The HTTP status, such as 200"),
        f("ok", "true for a status of 200 to 299"),
        f("body", "The text of the answer, up to ${HostApi.MAX_BODY / (1024 * 1024)} MB"),
        f("headers", "The headers of the answer, their names in lowercase. As the second argument: headers to send"),
    )

    private val CACHED_FIELDS = listOf(
        f("seconds", "How long a stored response is reused, 600 without it"),
        f("cached", "true for a stored response, which has status 200 and no headers. false for one just fetched"),
    )

    private const val REQUEST =
        "Send a request with any method. The response is the one http.get gives. " +
                "A PUT, PATCH or DELETE isn't followed on a 301, 302 or 303 redirect: that is its answer, with ok false (needs @uses internet)"

    private val REQUEST_FIELDS = listOf(
        f("url", "Needed. An http or https address"),
        f("method", "GET without it"),
        f("body", "Text is sent as it is, a table or an object as JSON"),
        f("contentType", "The type of the body, in place of text or JSON"),
        f("headers", "Headers to send, by name"),
        f("timeout", "How many seconds to wait for the answer, 1 to ${HostApi.MAX_REQUEST_TIMEOUT_S}. Without it, 30; with save or file, what is left of the run"),
        f("auth", "{ user, password }: HTTP Basic auth. Either may be what secrets.get gives. Not with an Authorization header, and no colon (:) in user"),
        f("save", "Puts the answer in a file, up to 64 MB: true for one of this run only, or a name such as \"photo.jpg\" in the plugin's folder (needs @uses files). An answer that isn't ok isn't saved"),
        f("file", "Sends a file as the body: a saved answer's file, or a name in the plugin's folder (needs @uses files). Not with body. Its type is from its name, unless contentType says it"),
        f("response.file, response.size", "With save: the file, for wallpaper.set or another request, and its size in bytes. body is empty then"),
    )

    private val FEED_FIELDS = listOf(
        f("title", "The feed's name"),
        f("link", "The address of its site"),
        f("icon", "The https address of its icon"),
        f("items", "Its items, each with the fields below. One that the feed doesn't give is nil/null"),
        f("items.title", "The item's title"),
        f("items.link", "Its address"),
        f("items.id", "Its id, which stays the same"),
        f("items.date", "Its date, as the feed writes it"),
        f("items.time", "Its date in seconds"),
        f("items.summary", "The start of its text"),
        f("items.image", "The https address of its picture"),
        f("items.author", "Who wrote it"),
        f("items.duration", "The length of an episode or a video, in seconds"),
        f("items.comments", "How many comments it has"),
    )

    private val TERMUX_FIELDS = listOf(
        f("line", "The command line. It can reach any site, so @uses termux declares the internet too. One with a secret of the plugin stops the run"),
        f("timeout", "How many seconds to wait, 1 to ${HostApi.MAX_REQUEST_TIMEOUT_S}, ${Termux.PLUGIN_WAIT_MS / 1000} without it"),
        f("stdout", "What it printed"),
        f("stderr", "What it printed as errors"),
        f("code", "Its exit code, or nil/null when Termux gives none"),
        f("allow-external-apps", "Termux's setting to take commands from other apps. Without it, without Termux or without its permission for Kolahal, the run stops"),
    )

    val all: List<ApiDoc> = listOf(
        ApiDoc(
            "log",
            "log(title, body?, ctx?) -> line",
            "Append a line to the log: the title, bold when there is a body, and the body muted under it. Returns the line. ctx, a table or an object, may come second when there is no body",
            fields = LOG_FIELDS,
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
            "Like log, reading Markdown in the title and the body",
            fields = listOf(
                f("**bold**", "Bold"),
                f("*italic*", "Italic"),
                f("~~strike~~", "Struck through"),
                f("++underline++", "Underlined"),
                f("`code`", "Code"),
                f("[text](https://…)", "A link"),
                f("- item, 1. item", "A list, in the body"),
            ),
        ),
        ApiDoc(
            "md.escape",
            "md.escape(text) -> string",
            "Text with Markdown marks escaped, to show web text literally in md.log"
        ),
        ApiDoc(
            "fmt",
            "fmt",
            "Styles for any log line: bold, italic, underline, strike, mono, code, color, tag, link, list, table, bar, bars, ranges, stats, plain; and times in Kolahal's words: clock, day, ago, duration",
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
            "fmt.mono",
            "fmt.mono(text) -> string",
            "Text in the terminal font, in the log and on cards; join it with fmt.bold and fmt.color. Needs Kolahal 1.15.0"
        ),
        ApiDoc(
            "fmt.code",
            "fmt.code(text) -> string",
            "Text shown as code (a shaded chip) in the log"
        ),
        ApiDoc(
            "fmt.color",
            "fmt.color(role, text) -> string",
            "Text in one of the theme's colors",
            fields = listOf(f("role", ROLES)),
        ),
        ApiDoc(
            "fmt.list",
            "fmt.list(items, numbered?) -> string",
            "A list, one item per line, for a body: bullets, or 1., 2. … with numbered"
        ),
        ApiDoc(
            "fmt.table",
            "fmt.table(rows, {header?, align?}) -> string",
            "A table for a body",
            fields = listOf(
                f("rows", "Lists of cells, up to ${StyledText.TABLE_COLUMNS} columns and ${StyledText.TABLE_ROWS} rows besides the header"),
                f("header", "true: the first row names the columns"),
                f("align", "A letter for each column, l or r, such as lrr"),
            ),
        ),
        ApiDoc(
            "fmt.tag",
            "fmt.tag(role?, text) -> string",
            "A short label on a shaded chip, such as LIVE, NEW or v1.2. A widget's list row draws it in its title, detail and trailing. Other widget texts show only its words",
            fields = listOf(f("role", "$ROLES. Without it, accent")),
        ),
        ApiDoc(
            "fmt.link",
            "fmt.link(text, url) -> string",
            "Text that opens a link when tapped. A line can have several (needs @uses internet)",
            fields = listOf(f("url", "A web link, as log's ctx.url")),
        ),
        ApiDoc(
            "fmt.bar",
            "fmt.bar(value, {max?, color?}) -> string",
            "A bar as wide as the line, for a body",
            fields = listOf(
                f("value", "How far the bar is filled, out of max"),
                f("max", "The full bar, 1 without it"),
                f("color", "A color role: $ROLES"),
            ),
        ),
        ApiDoc(
            "fmt.bars",
            "fmt.bars(rows, {max?, color?, unit?}) -> string",
            "A bar for each row, all on one scale, for a body",
            fields = listOf(
                f("rows", "Each row a list in this order: label, value, text?, as { \"Mon\", 42 } in Lua"),
                f("max", "The full bar. Without it, the largest value"),
                f("color", "A color role: $ROLES"),
                f("unit", "Written after each value"),
            ),
        ),
        ApiDoc(
            "fmt.ranges",
            "fmt.ranges(rows, {min?, max?, color?, unit?}) -> string",
            "A bar from low to high for each row, all on one scale, for a body, such as a forecast's days",
            fields = listOf(
                f("rows", "Each row a list in this order: label, low, high, lowText?, highText?"),
                f("min", "The start of the scale. Without it, the lowest low"),
                f("max", "The end of the scale. Without it, the highest high"),
                f("color", "A color role: $ROLES"),
                f("unit", "Written after each number"),
            ),
        ),
        ApiDoc(
            "fmt.stats",
            "fmt.stats(items) -> string",
            "A line of big numbers for a body, the first big and the rest smaller, each with its label under it",
            fields = listOf(f("items", "Up to ${StyledText.STATS_MAX}, each a list in this order: value, label")),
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
            "A time of day as Kolahal writes it: 15:00, or 3:00 PM with clock.24h off",
            fields = listOf(f("t", "A time in seconds since 1970, as the API gives times")),
        ),
        ApiDoc(
            "fmt.day",
            "fmt.day(t) -> string",
            "A day as the Agenda card heads it: Today, Tomorrow, Yesterday, else Tue 20 Oct, with the year when it isn't this one",
            fields = listOf(f("t", "A time in seconds")),
        ),
        ApiDoc(
            "fmt.ago",
            "fmt.ago(t) -> string",
            "How long ago a time was, as the Feeds page says it: now, 12 min, 2 h, 3 d, then the day (3 Dec)",
            fields = listOf(f("t", "A time in seconds")),
        ),
        ApiDoc(
            "fmt.duration",
            "fmt.duration(s) -> string",
            "A span of s seconds as usage writes screen time: 4h 12m, 3h, 38m"
        ),
        ApiDoc(
            "notify",
            "notify(title, body, ctx?) -> bool",
            "Post a notification if this plugin's notifications are on. true when it was posted. At most ${HostApi.MAX_NOTIFY_PER_RUN} a run",
            fields = listOf(
                f("ctx.url", "A web link that a tap opens (needs @uses internet)"),
                f("ctx.actions", "Up to ${HostApi.MAX_ACTIONS} buttons, each with args or url. Needs Kolahal 1.14.0"),
                f("ctx.actions.label", "Needed. The button's text, up to ${HostApi.MAX_ACTION_LABEL} characters"),
                f("ctx.actions.args", "A tap runs the plugin with these words, up to ${HostApi.MAX_ACTION_ARGS} characters. Only for a saved plugin"),
                f("ctx.actions.url", "A tap opens this web link"),
            ),
        ),
        ApiDoc(
            "status",
            "status(text, opts?)",
            "Set this plugin's status line: in its card, in status, at the top of home while pinned, and in a notification while followed. nil or null clears it. ${HostApi.MAX_STATUS_PER_RUN} changes a run, and the last one always counts",
            fields = listOf(
                f("text", "Its first line is used, up to ${HostApi.STATUS_MAX} characters"),
                f("opts.progress", "0 to 1: a bar under the line at the top"),
                f("opts.color", "The bar's color role: $ROLES. Without it, accent"),
                f("opts.refresh", "Runs the plugin again every so many seconds while the line shows at the top or is followed, ${StatusLines.MIN_REFRESH} to ${StatusLines.MAX_REFRESH}"),
            ),
        ),
        ApiDoc(
            "allowed",
            "allowed(what) -> bool",
            "Whether this plugin may use what you name: one of these, or an @on event such as unlock",
            // Every `@uses` item is named, from the list itself: a new item can't be left out here.
            fields = listOf(
                f(ScriptAccess.HEADER, "Its status line at the top of home, once you pin it"),
                f(ScriptAccess.WIDGET, "Its widget: true once you placed the one this run fills"),
            ) + ScriptMeta.USES.map { f(it, ScriptAccess.label(it)) },
        ),
        ApiDoc(
            "widget",
            "widget",
            "This plugin's widget on the widgets page: show, clear",
            kind = NS
        ),
        ApiDoc(
            "widget.show",
            "widget.show{ kind, title, … } -> bool",
            WIDGET_SHOW,
            LUA,
            fields = WIDGET_FIELDS,
        ),
        ApiDoc(
            "widget.show",
            "widget.show({ kind, title, … }) -> bool",
            WIDGET_SHOW,
            JS,
            fields = WIDGET_FIELDS,
        ),
        ApiDoc(
            "widget.clear",
            "widget.clear()",
            "Remove the widget's content; its card then has nothing to show"
        ),
        ApiDoc("page", "page", "This plugin's page of cards and buttons, opened when you run it: show, log", kind = NS),
        ApiDoc(
            "page.show",
            "page.show{ title, subtitle, cards, buttons } -> bool",
            PAGE_SHOW,
            LUA,
            fields = PAGE_FIELDS,
        ),
        ApiDoc(
            "page.show",
            "page.show({ title, subtitle, cards, buttons }) -> bool",
            PAGE_SHOW,
            JS,
            fields = PAGE_FIELDS,
        ),
        ApiDoc(
            "page.log",
            "page.log{ title, subtitle, cards, buttons }",
            PAGE_LOG,
            LUA,
            fields = PAGE_LOG_FIELDS,
        ),
        ApiDoc(
            "page.log",
            "page.log({ title, subtitle, cards, buttons })",
            PAGE_LOG,
            JS,
            fields = PAGE_LOG_FIELDS,
        ),
        ApiDoc("form", "form", "The run of a form that a widget's action or a line's button opened: error", kind = NS),
        ApiDoc(
            "form.error",
            "form.error(message, field?)",
            "Refuse the values of a form in the run it started: the form stays open with your values and the message. The plugin goes on unless it returns. In any other run, an error line in the log",
            fields = listOf(
                f("message", "What is wrong, up to ${HostApi.MAX_REFUSAL} characters. The last call counts"),
                f("field", "The name of the field it shows under. Without it, under the form's title"),
            ),
        ),
        ApiDoc("shader", "shader", "Values that shaders' parameters can follow, one-off shaders, a new picture of a shader kept still, and a picture of a shader as a file: give, play, redraw, picture", kind = NS),
        ApiDoc(
            "shader.give",
            "shader.give(name, value)",
            "Give a value that a shader's parameter follows when you pick it there",
            fields = listOf(
                f("name", "A name from the plugin's @gives line"),
                f("value", "A number, usually from 0 to 1, or a word. nil/null takes it away"),
            ),
        ),
        ApiDoc(
            "shader.play",
            "shader.play(name, seconds?)",
            "Play a one-off shader, such as hearts, over home once. One a run (needs @uses effects)",
            fields = listOf(f("seconds", "How long it plays, 1 to 10. Without it, the shader's own time")),
        ),
        ApiDoc(
            "shader.redraw",
            "shader.redraw()",
            "Draw the shader on home and the live wallpaper again, at another moment, while Battery optimization mode is on. " +
                "Once a run, and once a minute in runs you didn't start. Needs Kolahal 1.15.0",
        ),
        ApiDoc(
            "shader.picture",
            "shader.picture(opts) -> { file, size }",
            "Draw one frame of a shader as a picture of the screen's size, with a few words over its lower part, for wallpaper.set. " +
                "The file is for this run. Nil/null before Android 13, in Lua with the reason after it. Needs Kolahal 1.15.0",
            fields = listOf(
                f("shader", "Needed. The name of a shader: the plugin's own, or one of the Shaders tab's"),
                f("params", "Values for the shader's parameters, by name: numbers or words, as its @param lines take them"),
                f("data", "Lists of numbers for the shader's @data lines, by name, up to ${WidgetParser.MAX_SHADER_DATA} lists of ${WidgetParser.MAX_SHADER_NUMBERS}"),
                f("value", "The large text, up to ${WidgetParser.MAX_VALUE} characters"),
                f("label", "The line under it, up to ${WidgetParser.MAX_LABEL} characters"),
                f("caption", "A small line under that, up to ${WidgetParser.MAX_CAPTION} characters"),
                f("lines", "Up to ${ShaderPicture.MAX_LINES} more small lines, up to ${WidgetParser.MAX_CAPTION} characters each"),
                f("text", "A passage such as a quote, up to ${ShaderPicture.MAX_TEXT} characters, in serif letters as large as fit. One that is still too long ends at a whole sentence, with …. Needs Kolahal 1.26.0"),
                f("tall", "true lets text take the room from the lock screen's clock down, for a long one. Without it, the lower part. Needs Kolahal 1.26.0"),
                f("dark", "true for the theme's dark colors, false for its light ones. Without it, as the theme is now"),
                f("time", "The moment of the shader's clock, in seconds. Without it, the shader's own"),
                f("file", "What it gives: the picture, a PNG of this run only, for wallpaper.set"),
                f("size", "The picture's size in bytes"),
            ),
        ),
        ApiDoc("tty", "tty", "A full-screen screen of its own over home, drawn on the character grid: screen", kind = NS),
        ApiDoc(
            "tty.screen",
            "tty.screen{ fps, title, start, frame, key, tap, resize, stop }",
            TTY_SCREEN,
            LUA,
            fields = SCREEN_FIELDS,
        ),
        ApiDoc(
            "tty.screen",
            "tty.screen({ fps, title, start, frame, key, tap, resize, stop })",
            TTY_SCREEN,
            JS,
            fields = SCREEN_FIELDS,
        ),
        ApiDoc("sleep", "sleep(seconds)", "Pause up to ${HostApi.SLEEP_MAX_MS / 1000} seconds. A part of a second is a decimal: 0.3", LUA),
        ApiDoc("sleep", "await sleep(seconds)", "Pause up to ${HostApi.SLEEP_MAX_MS / 1000} seconds (async). A part of a second is a decimal: 0.3", JS),
        ApiDoc("print", "print(...)", "Log the values joined by tabs", LUA),
        ApiDoc(
            "require",
            "require(name) -> value",
            "Run one of the plugin's own modules, named in its @modules line, and give what it returns. It runs once: later calls give the same value",
            LUA,
        ),
        ApiDoc(
            "require",
            "require(name) -> value",
            "Run one of the plugin's own modules, named in its @modules line, and give its module.exports. It runs once: later calls give the same value. " +
                    "A module has no await outside its async functions",
            JS,
        ),
        ApiDoc("args", "args", "Arguments when run as a command, or a tap's or button's args (list of strings)", kind = VALUE),
        ApiDoc("argline", "argline", "Arguments joined by spaces", kind = VALUE),
        ApiDoc(
            "event",
            "event",
            "What started this run: an event, a timer or a tap, as its name says. nil/null in any other run, such as one you typed",
            kind = VALUE,
            fields = EVENT_FIELDS,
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
            "HTTP GET. Returns the response (needs @uses internet)",
            LUA,
            fields = RESPONSE_FIELDS,
        ),
        ApiDoc(
            "http.get",
            "await http.get(url, headers?) -> { status, ok, body, headers }",
            "HTTP GET. Returns the response (async, needs @uses internet)",
            JS,
            fields = RESPONSE_FIELDS,
        ),
        ApiDoc(
            "http.cached",
            "http.cached(url, seconds?=600) -> response",
            "GET, reusing this plugin's stored response while it is fresh. The response is the one http.get gives, with cached. Only one with ok true is stored (needs @uses internet)",
            LUA,
            fields = CACHED_FIELDS,
        ),
        ApiDoc(
            "http.cached",
            "await http.cached(url, seconds?=600) -> response",
            "GET (async), reusing this plugin's stored response while it is fresh. The response is the one http.get gives, with cached. Only one with ok true is stored (needs @uses internet)",
            JS,
            fields = CACHED_FIELDS,
        ),
        ApiDoc(
            "http.request",
            "http.request{ url, method, body, contentType, headers, timeout, auth, save, file } -> response",
            REQUEST,
            LUA,
            fields = REQUEST_FIELDS,
        ),
        ApiDoc(
            "http.request",
            "await http.request({ url, method, body, contentType, headers, timeout, auth, save, file }) -> response",
            REQUEST,
            JS,
            fields = REQUEST_FIELDS,
        ),

        ApiDoc(
            "http.base64",
            "http.base64(file) -> string",
            "A placeholder for a request's body, where the file goes as Base64 when the request is sent. For sites that take a file inside JSON. Only in a body",
            fields = listOf(f("file", "The file of an answer saved with http.request, or a name in the plugin's folder (needs @uses files)")),
        ),

        ApiDoc("rss", "rss", "Feeds: fetch, fresh, parse", kind = NS),
        ApiDoc(
            "rss.fetch",
            "rss.fetch(url) -> { title, link, icon, items }",
            "Download and read an RSS or Atom feed (needs @uses internet)",
            LUA,
            fields = FEED_FIELDS,
        ),
        ApiDoc(
            "rss.fetch",
            "await rss.fetch(url) -> { title, link, icon, items }",
            "Download and read an RSS or Atom feed (async, needs @uses internet)",
            JS,
            fields = FEED_FIELDS,
        ),
        ApiDoc(
            "rss.fresh",
            "rss.fresh(url) -> { title, link, icon, items }",
            "Like rss.fetch, with only the items not returned before. They count as seen if the run succeeds (needs @uses internet)",
            LUA,
        ),
        ApiDoc(
            "rss.fresh",
            "await rss.fresh(url) -> { title, link, icon, items }",
            "Like rss.fetch (async), with only the items not returned before. They count as seen if the run succeeds (needs @uses internet)",
            JS,
        ),
        ApiDoc(
            "rss.parse",
            "rss.parse(xml) -> { title, link, icon, items = [{ title, link, id, date, summary, image, author, duration, comments, time }] }",
            "Read the XML of a feed you already have. It gives what rss.fetch gives",
        ),

        ApiDoc("store", "store", "Persistent per-plugin strings: get, set", kind = NS),
        ApiDoc("store.get", "store.get(key) -> string?", "Read a stored string"),
        ApiDoc("store.set", "store.set(key, value)", "Store a string; nil/null deletes it"),
        ApiDoc("db", "db", "This plugin's own SQLite database: query, exec, batch, transaction, load, read, size, export", kind = NS),
        ApiDoc(
            "db.query",
            "db.query(sql, values?) -> { row }",
            "The rows of a SELECT, each with its values by column name. Up to 10,000 rows and 8 MB. Without a database yet, it reads an empty one",
            fields = SQL_FIELDS + f("row", "Such as row.day. A column without a value is nil/null. A blob is an error: select hex(column)"),
        ),
        ApiDoc(
            "db.exec",
            "db.exec(sql, values?) -> { changes, id }",
            "Run one statement that changes something: CREATE TABLE, INSERT, UPDATE, DELETE. The first one makes the database, which holds up to 64 MB",
            fields = SQL_FIELDS + listOf(
                f("changes", "How many rows it changed"),
                f("id", "The rowid of the last row it added, or nil/null"),
            ),
        ),
        ApiDoc(
            "db.batch",
            "db.batch(sql, rows) -> number",
            "Run one INSERT, UPDATE or DELETE for each list of values, all or none. How many rows changed. Much faster than db.exec for each",
            fields = listOf(
                f("sql", "One statement, with a ? for each value"),
                f("rows", "A list of lists of values"),
            ),
        ),
        ApiDoc(
            "db.transaction",
            "db.transaction(function) -> what the function gives",
            "Run a function whose changes are kept together when it returns, and undone when it raises an error. Not one inside another",
            fields = listOf(f("function", "Keep it short, and make requests before it. In JavaScript, not an async one")),
        ),
        ApiDoc(
            "db.load",
            "db.load(file, sql, fields) -> number",
            "In a setup: run one INSERT for each item of a data file, with the values of its fields. How many items it had. Kolahal reads the file bit by bit, so it may be large",
            fields = listOf(
                f("file", "A name on the @data line: a .json file with a list of objects, or a .jsonl file with one object on each line"),
                f("sql", "One INSERT or REPLACE, with a ? for each field: INSERT INTO data.words VALUES (?, ?)"),
                f("fields", "A list of names. A missing field is NULL. A list or an object is stored as JSON text"),
            ),
        ),
        ApiDoc(
            "db.read",
            "db.read(file) -> string",
            "The text of a data file, up to ${PluginDataFiles.MAX_READ / (1024 * 1024)} MB, in any run",
            fields = listOf(f("file", "A name on the @data line")),
        ),
        ApiDoc("setup", "setup", "The plugin's setup, with @setup: step", kind = NS),
        ApiDoc(
            "setup.step",
            "setup.step(text, done?, total?)",
            "In a setup: say what it does now, on the plugin's page",
            fields = listOf(
                f("text", "One short line, such as Reading words"),
                f("done, total", "Numbers, both or none: how much of it is done, such as 3 of 10"),
            ),
        ),
        ApiDoc("db.size", "db.size() -> number", "How much of the phone the database takes, in bytes; 0 without one"),
        ApiDoc(
            "db.export",
            "db.export(save) -> file",
            "Save the database as one file, for http.request, files.zip or your folder. Not in db.transaction",
            fields = listOf(f("save", MADE_SAVE)),
        ),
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
            "The battery",
            fields = listOf(
                f("level", "Percent, or nil/null when unknown"),
                f("charging", "true while the phone is plugged in"),
            ),
        ),
        ApiDoc(
            "device.network",
            "device.network() -> string",
            "What the phone is connected to: \"wifi\", \"cell\", \"eth\", \"vpn\", \"net\" (another network) or \"offline\". With a VPN on, the connection under it; \"vpn\" when Android doesn't say which",
        ),
        ApiDoc(
            "device.vpn",
            "device.vpn() -> bool",
            "true while a VPN is on, whatever the connection under it. Needs Kolahal 1.15.0",
        ),
        ApiDoc(
            "device.unlocks",
            "device.unlocks(days?) -> number | list",
            "How many times you unlocked the phone today, or with days, a list of the last days' counts",
            fields = listOf(f("days", "1 to $MAX_UNLOCK_DAYS. The list has the oldest day first and today last, 0 for a day with none. The days before the first with a count are left out")),
        ),
        ApiDoc(
            "device.unlockLimit",
            "device.unlockLimit() -> number?",
            "Your daily unlock limit (usage.unlock-limit); nil/null without one"
        ),
        ApiDoc(
            "device.dnd",
            "device.dnd() -> string?",
            "The state of Do Not Disturb: \"off\", \"priority\", \"alarms\" or \"none\" (needs @uses dnd)",
        ),
        ApiDoc(
            "device.setDnd",
            "device.setDnd(mode) -> bool",
            "Set Do Not Disturb. false without Do Not Disturb access (needs @uses dnd)",
            fields = listOf(f("mode", "\"off\", \"on\" (or \"priority\"), \"alarms\" or \"none\"")),
        ),
        ApiDoc(
            "device.work",
            "device.work() -> string?",
            "The work profile: \"on\" or \"paused\"; nil/null without one (needs @uses work)"
        ),
        ApiDoc(
            "device.setWork",
            "device.setWork(on) -> bool",
            "Resume or pause the work profile. false if Android refuses (needs @uses work)",
            fields = listOf(f("on", "true or \"on\" resumes it, false or \"off\" pauses it")),
        ),

        ApiDoc("apps", "apps", "Installed apps: list", kind = NS),
        ApiDoc(
            "apps.list",
            "apps.list() -> [{ label, pkg, profile }]",
            "The apps you can open, in every profile, by label. A paused profile and the private space are left out (needs @uses apps)",
            fields = listOf(
                f("label", "The app's name"),
                f("pkg", "Its package name"),
                f("profile", "\"personal\" or \"other\""),
            ),
        ),

        ApiDoc("notifications", "notifications", "Recent notifications: recent", kind = NS),
        ApiDoc(
            "notifications.recent",
            "notifications.recent(n?=20) -> [{ pkg, app, title, text, time }]",
            "Your recent notifications, newest first, dismissed ones too (needs @uses notifications and notification access)",
            fields = listOf(
                f("n", "How many, up to ${HostApi.MAX_NOTIFICATIONS}, ${HostApi.DEFAULT_NOTIFICATIONS} without it"),
                f("pkg", "The app's package name"),
                f("app", "The app's name"),
                f("title", "Its title"),
                f("text", "Its text"),
                f("time", "When it came, in seconds"),
            ),
        ),

        ApiDoc("todos", "todos", "Your todo list: list, setDone, add", kind = NS),
        ApiDoc(
            "todos.list",
            "todos.list() -> [{ id, text, done, pinned, tags, description, due, allDay }]",
            "Your todos as the todo command lists them: the open ones first, pinned on top, then the done ones. Up to ${HostData.MAX_TODOS} (needs @uses todos)",
            fields = listOf(
                f("id", "A number, which todos.setDone takes"),
                f("text", "The todo"),
                f("done", "true or false"),
                f("pinned", "true or false"),
                f("tags", "A list of words: work, not #work. Empty without tags"),
                f("description", "Its description, if it has one"),
                f("due", "When it is due, in seconds, if it has a date"),
                f("allDay", "With due: true for a day alone, false for a day with a time"),
            ),
        ),
        ApiDoc(
            "todos.setDone",
            "todos.setDone(id, done) -> bool",
            "Mark a todo done or open again. true when it changed. At most ${HostData.MAX_TODO_CHANGES} a run (needs @uses todos)",
            fields = listOf(
                f("id", "The todo's id, from todos.list"),
                f("done", "true for done, false for open"),
            ),
        ),
        ApiDoc(
            "todos.add",
            "todos.add(text, { description, due, allDay, pinned, tags }?) -> id",
            "Add a todo. A #tag in the text is a tag. Up to ${PluginItems.MAX} todos, notes and reminders a run. It stops the run when the switch is off (needs @uses add)",
            fields = listOf(
                f("text", "The todo, on one line, up to ${PluginItems.MAX_TEXT} characters"),
                f("description", "More about it, which can have several lines"),
                f("due", "When it is due, in seconds: that day and time, to the minute"),
                f("allDay", "With due: true for the day alone, without a time"),
                f("pinned", "true pins it to the top of the list"),
                f("tags", "A list of words: work, not #work"),
            ),
        ),
        ApiDoc("notes", "notes", "Your notes: list, add", kind = NS),
        ApiDoc(
            "notes.list",
            "notes.list(n?=10) -> [{ id, text, created, pinned }]",
            "Your notes, pinned ones first, then newest first (needs @uses notes)",
            fields = listOf(
                f("n", "How many, up to ${HostData.MAX_NOTES}, ${HostData.DEFAULT_NOTES} without it"),
                f("id", "Its id"),
                f("text", "The note"),
                f("created", "When you wrote it, in seconds"),
                f("pinned", "true when it is pinned to the top of Notes"),
            ),
        ),
        ApiDoc(
            "notes.add",
            "notes.add(text, { title, pinned }?) -> id",
            "Add a note. Up to ${PluginItems.MAX} todos, notes and reminders a run. It stops the run when the switch is off (needs @uses add)",
            fields = listOf(
                f("text", "The note, which can have several lines"),
                f("title", "Its first line, above the text"),
                f("pinned", "true pins it to the top of Notes"),
            ),
        ),
        ApiDoc("reminders", "reminders", "Your reminders: list, add", kind = NS),
        ApiDoc(
            "reminders.list",
            "reminders.list() -> [{ id, text, at, repeats }]",
            "The reminders that are set, soonest first, up to ${HostData.MAX_REMINDERS} (needs @uses reminders)",
            fields = listOf(
                f("id", "Its id"),
                f("text", "The reminder"),
                f("at", "When it goes off, in seconds"),
                f("repeats", "How it repeats, in words, or nil/null when it doesn't"),
            ),
        ),
        ApiDoc(
            "reminders.add",
            "reminders.add(text, time, { repeats }?) -> id",
            "Set a reminder. Up to ${PluginItems.MAX} todos, notes and reminders a run. It stops the run when the switch is off (needs @uses add)",
            fields = listOf(
                f("text", "The reminder, on one line, up to ${PluginItems.MAX_TEXT} characters"),
                f("time", "When it goes off, in seconds. It must be ahead"),
                f("repeats", "\"every day\", \"every weekday\", \"every mon,thu\", \"every month 15\", \"every year 3 dec\". The first is the first such day at or after time, at its hour and minute"),
            ),
        ),
        ApiDoc("calendar", "calendar", "The phone's calendar: events", kind = NS),
        ApiDoc(
            "calendar.events",
            "calendar.events(days?=3) -> [{ id, title, starts, ends, allDay }]",
            "The events of the next days that haven't ended, up to ${HostData.MAX_EVENTS}. An agenda widget takes them as they are. Empty without the calendar permission (needs @uses calendar)",
            fields = listOf(
                f("days", "How many days, 1 to ${HostData.MAX_CALENDAR_DAYS}, ${HostData.DEFAULT_CALENDAR_DAYS} without it"),
                f("id", "Its id"),
                f("title", "The event's name"),
                f("starts", "In seconds"),
                f("ends", "In seconds"),
                f("allDay", "true or false"),
            ),
        ),
        ApiDoc("feeds", "feeds", "The feeds you follow: unread", kind = NS),
        ApiDoc(
            "feeds.unread",
            "feeds.unread(n?=10) -> [{ id, feed, title, link, date, summary, image, author, duration, comments, time }]",
            "The unread items of your feeds, newest first, as Kolahal fetched them. It makes no request and marks nothing read (needs @uses feeds)",
            fields = listOf(
                f("n", "How many, up to ${HostData.MAX_FEED_ITEMS}, ${HostData.DEFAULT_FEED_ITEMS} without it"),
                f("id", "The item's id"),
                f("feed", "The name of its feed"),
                f("title, link, date, summary, image, author, duration, comments, time", "As in the items of rss.fetch. One that an item doesn't have is nil/null"),
            ),
        ),

        ApiDoc(
            "usage",
            "usage",
            "Your screen time, data use and unused apps: today, days, data, unused, summary; each gives nil/null without usage access or with its switch off",
            kind = NS
        ),
        ApiDoc(
            "usage.today",
            "usage.today(n?=10) -> { total, limit, color, apps = [{ app, pkg, seconds }] }",
            "Today's screen time since midnight, and the apps you used most (needs @uses usage)",
            fields = listOf(
                f("n", "How many apps, up to ${HostData.MAX_USAGE_APPS}, ${HostData.DEFAULT_USAGE_APPS} without it"),
                f("total", "The screen time in seconds"),
                f("limit", "Your daily limit in seconds, or nil/null without one"),
                f("color", "\"warn\" from the limit, \"bad\" from one and a half times it, else nil/null"),
                f("apps", "The most used first, each { app, pkg, seconds }"),
            ),
        ),
        ApiDoc(
            "usage.days",
            "usage.days(n?=7) -> [seconds]",
            "The screen time of each of the last days, in seconds (needs @uses usage)",
            fields = listOf(f("n", "How many days, 1 to ${HostData.MAX_USAGE_DAYS}, ${HostData.DEFAULT_USAGE_DAYS} without it. The oldest comes first and today last, 0 for a day with no use. The days before Android's data starts are left out")),
        ),
        ApiDoc(
            "usage.data",
            "usage.data(since?) -> { mobile, wifi }",
            "The mobile and Wi-Fi data used since a time (needs @uses usage)",
            fields = listOf(
                f("since", "A time in seconds, or \"month\" for the month of your data plan. Without it, midnight"),
                f("mobile", "Bytes, or nil/null on Android 9"),
                f("wifi", "Bytes"),
                f("since, plan, pace, daysLeft", "Only with \"month\": when it began, in seconds, your plan in bytes (nil/null without one), the mobile data it comes to at this rate, and the days left, today too"),
            ),
        ),
        ApiDoc(
            "usage.unused",
            "usage.unused(days?=30) -> [{ app, pkg, days, bytes }]",
            "The apps you haven't opened for some days, up to ${HostData.MAX_UNUSED} (needs @uses usage)",
            fields = listOf(
                f("days", "How many days or more, ${HostData.UNUSED_DAYS.first} to ${HostData.UNUSED_DAYS.last}, ${HostData.DEFAULT_UNUSED_DAYS} without it. In a row: the days since you opened the app, nil/null when no use is recorded"),
                f("app", "The app's name"),
                f("pkg", "Its package name"),
                f("bytes", "Its size, or nil/null when Android doesn't tell"),
            ),
        ),
        ApiDoc(
            "usage.summary",
            "usage.summary(period, app?) -> { perDay, rows = [{ from, to, seconds, perDay, unlocks, current }], top }",
            "Screen time over Android's weeks, months or years, as usage week, month and year show it (needs @uses usage)",
            fields = listOf(
                f("period", "\"week\", \"month\" or \"year\""),
                f("app", "The package name of one app. Without it, all apps"),
                f("perDay", "The seconds a day over all the rows that count"),
                f("rows", "The oldest first"),
                f("rows.from, rows.to", "Its dates, in seconds"),
                f("rows.seconds", "Its screen time"),
                f("rows.perDay", "Its seconds a day"),
                f("rows.unlocks", "Its unlocks a day, or nil/null for one app or when Android has no count"),
                f("rows.current", "true for the one still going"),
                f("top", "The ${HostData.MAX_SUMMARY_TOP} apps with the most time, each { app, pkg, seconds }. nil/null for one app"),
            ),
        ),

        ApiDoc("launcher", "launcher", "Drive the launcher: run", kind = NS),
        ApiDoc(
            "launcher.run",
            "launcher.run(command) -> bool",
            "Run a terminal command, only in a run you started, not one another plugin started. At most ${HostApi.MAX_COMMANDS_PER_RUN} a run (needs @uses commands)",
            fields = listOf(f("command", "As you would type it. A sensitive command, such as clear or uninstall, and one with a secret of the plugin don't run")),
        ),

        ApiDoc("termux", "termux", "Termux, the terminal app: run", kind = NS),
        ApiDoc(
            "termux.run",
            "termux.run(line, { timeout }?) -> { stdout, stderr, code }",
            "Run a command line in Termux's shell, in the background, and wait for it (needs @uses termux)",
            LUA,
            fields = TERMUX_FIELDS,
        ),
        ApiDoc(
            "termux.run",
            "await termux.run(line, { timeout }?) -> { stdout, stderr, code }",
            "Run a command line in Termux's shell, in the background, and wait for it (async, needs @uses termux)",
            JS,
            fields = TERMUX_FIELDS,
        ),

        ApiDoc("backup", "backup", "Your full backup: text, zip, files", kind = NS),
        ApiDoc(
            "backup.text",
            "backup.text() -> string",
            "The backup as JSON text, made now, without the plugins' databases: backup.zip has those. One backup call a run. The run stops when the switch is off or the backup is too big to import again (needs @uses backup)",
            fields = listOf(f("http.request", "Uploads it. JavaScript passes no text over 4 MB, so send a larger backup from Lua")),
        ),
        ApiDoc(
            "backup.zip",
            "backup.zip() -> { file, size, left }",
            "The backup as one zip, made now: what Export everything in Settings → Backup saves. One backup call a run. The run stops when the switch is off (needs @uses backup)",
            fields = listOf(
                f("file", "For http.request's file. It is there for this run only, and can be up to 256 MB"),
                f("size", "Its size in bytes"),
                f("left", LEFT),
            ),
        ),
        ApiDoc(
            "backup.files",
            "backup.files() -> { files = { { name, file, size } }, left }",
            "What backup.zip has in it, as one file each, for a site that keeps every version of a file. One backup call a run (needs @uses backup)",
            fields = listOf(
                f("files", "kolahal.json first, then the plugins' databases"),
                f("files.name", "Such as kolahal.json or databases/weight.db"),
                f("files.file", "For http.request's file or http.base64, in this run only"),
                f("files.size", "Its size in bytes"),
                f("left", LEFT),
            ),
        ),

        ApiDoc("schedule", "schedule", "This plugin's own next runs: at, list, cancel", kind = NS),
        ApiDoc(
            "schedule.at",
            "schedule.at(time, { id, args }?)",
            "Run this plugin once at a time. To repeat, set the next run in each run. One missed while the phone was off runs late. With the switch off, the call stops the run (needs @uses schedule)",
            fields = listOf(
                f("time", "In seconds, as os.time() and Date.now() / 1000 give it, up to 366 days ahead. At most ${PlannedRuns.MAX} runs wait, 5 minutes apart"),
                f("id", "Text of up to ${PlannedRuns.MAX_ID} characters, \"${PlannedRuns.DEFAULT_ID}\" without it. It replaces a waiting run with the same id"),
                f("args", "The words the run starts with, up to ${HostApi.MAX_ACTION_ARGS} characters"),
                f("event", "In that run: { name = \"schedule\", id, at }"),
            ),
        ),
        ApiDoc(
            "schedule.list",
            "schedule.list() -> { { id, at, args } }",
            "The runs this plugin set that are still waiting, the earliest first. Empty when the switch is off (needs @uses schedule)",
            fields = listOf(
                f("id", "The run's id"),
                f("at", "When it runs, in seconds"),
                f("args", "The words it starts with, or nil/null without any"),
            ),
        ),
        ApiDoc(
            "schedule.cancel",
            "schedule.cancel(id?) -> bool",
            "Cancel waiting runs of this plugin. true when there was one (needs @uses schedule)",
            fields = listOf(f("id", "The run to cancel. Without it, all of them")),
        ),

        ApiDoc("files", "files", "Files in the folder you picked for this plugin: list, read, write, delete; zip", kind = NS),
        ApiDoc(
            "files.list",
            "files.list() -> { { name, size, changed } }",
            "The files in the plugin's folder, by name, without folders inside it. It stops the run when the switch is off or no folder is picked (needs @uses files)",
            fields = listOf(
                ApiDoc.Field("name", "The file's name, for the other calls"),
                ApiDoc.Field("size", "Its size in bytes"),
                ApiDoc.Field("changed", "When it last changed, in seconds"),
            )
        ),
        ApiDoc(
            "files.read",
            "files.read(name) -> string",
            "The text of a file in the plugin's folder, up to 4 MB. A file that isn't there, or isn't text, is an error (needs @uses files)"
        ),
        ApiDoc(
            "files.write",
            "files.write(name, text)",
            "Write a text file in the plugin's folder, in place of one with the same name (needs @uses files)",
            fields = listOf(
                ApiDoc.Field("name", "Up to ${PluginFiles.MAX_NAME} characters: no folder, no dot at the start, and none of / \\ : * ? \" < > |"),
                ApiDoc.Field("text", "What the file holds. Never one of the plugin's secrets"),
            )
        ),
        ApiDoc(
            "files.delete",
            "files.delete(name) -> bool",
            "Delete a file in the plugin's folder; true when there was one (needs @uses files)"
        ),
        ApiDoc(
            "files.zip",
            "files.zip(save, entries) -> file",
            "Make a zip of files and texts, up to 64 MB. Only names in the plugin's folder need @uses files",
            fields = listOf(
                f("save", MADE_SAVE),
                f("entries", "A list: a file, or a table of name with file or text"),
                f("name", "The name in the zip, with / between folders, such as notes/today.txt"),
                f("file", "The file of an answer saved with http.request, another file of this run, or a name in the plugin's folder"),
                f("text", "What a text file in the zip holds, in place of file"),
            )
        ),

        ApiDoc("wallpaper", "wallpaper", "The phone's wallpaper: set", kind = NS),
        ApiDoc(
            "wallpaper.set",
            "wallpaper.set(file, { where, home }?)",
            "Set a picture as the wallpaper. Android can't undo it. A run you didn't start can do it once every 15 minutes. It stops the run when the switch is off (needs @uses wallpaper)",
            fields = listOf(
                ApiDoc.Field("file", "The file of an answer saved with http.request, or a name in the plugin's folder (needs @uses files)"),
                ApiDoc.Field("where", "\"lock\" (the lock screen, also without it), \"home\" or \"both\""),
                ApiDoc.Field("home", "Another file, for the home screen: file is then the lock screen's, and the two are one change. Needs Kolahal 1.15.0"),
            )
        ),

        ApiDoc("web", "web", "Web links: open", kind = NS),
        ApiDoc(
            "web.open",
            "web.open(url) -> bool",
            "Open a web link in your browser or the app for it. true when it went to open. Only in a run you started, not one another plugin started, and at most ${WebOpen.MAX_PER_RUN} a run (needs @uses internet)",
            fields = listOf(f("url", "http or https, up to ${WebOpen.MAX_LENGTH} characters, never with a secret of the plugin")),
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
     * `@every 30m`. [fields] are the words it takes, listed under [doc], for a line that takes one of a few.
     */
    data class Directive(
        val name: String,
        val args: String,
        val doc: String,
        val example: String,
        val fields: List<ApiDoc.Field> = emptyList(),
    )

    /** What each `@on` event is. One that isn't here has the words the plugin's sheet has ([ScriptAccess.help]). */
    private fun onEvent(event: String): String = when (event) {
        "unlock" -> "You unlock the phone"
        "charger" -> "The charger is plugged in"
        "unplug" -> "The charger is unplugged"
        "wifi" -> "The phone connects to Wi-Fi"
        "offline" -> "The phone loses its network"
        "vpn" -> "A VPN goes on or off; event.on says which. Needs Kolahal 1.15.0"
        "notification" -> "A notification comes. Package names after it limit it to those apps: @on notification com.example.chat org.example.mail, unlock"
        "boot" -> "The phone has restarted"
        "headset" -> "A headset connects"
        "battery" -> "The battery gets low, or is fine again; event.low says which. Needs Kolahal ${EventTable.SINCE}"
        "screen-off" -> "The screen goes off. Needs Kolahal ${EventTable.SINCE}"
        EventTable.DND -> "Do Not Disturb goes on or off; event.on says which. Needs Kolahal ${EventTable.SINCE}"
        EventTable.RINGER -> "The ringer changes; event.mode says to what. Needs Kolahal ${EventTable.SINCE}"
        "power-saver" -> "Power saving goes on or off; event.on says which. Needs Kolahal ${EventTable.SINCE}"
        "airplane" -> "Airplane mode goes on or off; event.on says which. Needs Kolahal ${EventTable.SINCE}"
        "theme" -> "The phone's dark theme goes on or off; event.dark says which. Needs Kolahal ${EventTable.SINCE}"
        "alarm" -> "The next alarm changes; event.at is its time. Needs Kolahal ${EventTable.SINCE}"
        EventTable.TODO -> "A todo is done; event has its fields, as todos.list gives them. Needs @uses todos and Kolahal ${EventTable.SINCE}"
        EventTable.REMINDER -> "A reminder is due; event has its fields, as reminders.list gives them. Needs @uses reminders and Kolahal ${EventTable.SINCE}"
        else -> ScriptAccess.help(event)
    }

    /** Every `@` line, for the editor's reference. Each line says what the script is, how it runs or what it may use. */
    val directives: List<Directive> = listOf(
        Directive("command", "", "Run it by its name from the prompt", example = "@command"),
        Directive("desc", "<text>", "One-line description, in help, suggestions and Plugins", example = "@desc The weather in one city"),
        Directive("usage", "[<args>]", "Its arguments, like a usage line in help: [<city>]", example = "@usage [<city>]"),
        Directive(
            "widget", "<kind> [<size>]",
            "It has a widget for the widgets page, filled with widget.show",
            example = "@widget list 4x2",
            fields = listOf(
                f("<kind>", wordsOf(WidgetKind.forWidgets.map { it.id })),
                f("<size>", wordsOf(WidgetSize.entries.map { it.id }) + ". Without it, the kind's own size"),
            ),
        ),
        Directive("page", "[<args>]", "It has a page (page.show): gui <name> runs it with these arguments to open it", example = "@page list"),
        Directive(
            "share",
            "<kind>, …",
            "It takes what you share with it from another app's share menu. The run gets it in event. Needs Kolahal 1.14.0",
            example = "@share link, image",
            fields = listOf(
                f("text", "Text, with or without a web address"),
                f("link", "Text with a web address, as a browser shares a page"),
                f("image", "A picture"),
            ),
        ),
        Directive(
            "on",
            "<event>, …",
            "Run on these events",
            example = "@on charger, unplug",
            fields = ScriptMeta.EVENTS.map { f(it, onEvent(it)) },
        ),
        Directive(
            "uses",
            "<what>, …",
            "What it may use, if you allow it",
            example = "@uses todos, reminders",
            fields = ScriptMeta.USES.map { f(it, ScriptAccess.help(it)) },
        ),
        Directive(
            "option",
            "<name> <default> <description>",
            "A setting you change without editing the code, read as options.<name>",
            example = "@option city Tokyo The city to show",
            fields = listOf(
                f("<default>", "Its value until you set one. a|b|c offers a choice"),
                f("[number 0..20 kg]", "Before the description: a number, its range and its unit, both optional. 0.00..1.00 takes two decimals. Needs Kolahal 1.18.0"),
                f("[date today..]", "A day, 2026-12-25, picked from the calendar. Its range is optional. Needs Kolahal 1.18.0"),
                f("[time]", "A time, 07:30, from the time picker. Needs Kolahal 1.18.0"),
                f("[app]", "An app picked from yours: options has its package name. Needs Kolahal 1.18.0"),
            ),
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
            "The hosts its requests and pictures go to. A request to another one stops the run",
            example = "@connects api.example.com *.example.org",
            fields = listOf(
                f("api.example.com", "This host"),
                f("*.example.com", "Its subdomains"),
                f("*", "Any host"),
            ),
        ),
        Directive("service", "<name>", "The outside service it talks to, for About this service: Urban Dictionary", example = "@service Example Weather"),
        Directive("terms", "<https URL>", "The service's terms or privacy page, linked in About this service", example = "@terms https://example.com/terms"),
        Directive(
            "content", "ai|people|data", "What the service's answers are", example = "@content data",
            fields = listOf(
                f("ai", "Written by an AI"),
                f("people", "Written by people on the web"),
                f("data", "Facts. The default"),
            ),
        ),
        Directive("gives", "<name>, …", "The values it gives with shader.give, for shaders' parameters to follow", example = "@gives battery, steps"),
        Directive("shaders", "<name>, …", "The shaders it brings, for its own page and pictures. Only a plugin from Get plugins can bring some", example = "@shaders rings, waves"),
        Directive(
            "web", "<file>, …",
            "The web files it brings for the web cards of its page: HTML, CSS, JavaScript and SVG. Only a plugin from Get plugins can bring some. Needs Kolahal 1.15.0",
            example = "@web lesson.html, lesson.css, quiz.js",
        ),
        Directive(
            "modules", "<name>, …",
            "Its other code files, up to ${PluginPack.MAX_MODULES}, which the code takes in with require. Needs Kolahal ${ScriptMeta.MODULES_SINCE}",
            example = "@modules forecast, icons",
        ),
        Directive(
            "data", "<file>, …",
            "The data files it brings, .json or .jsonl, for db.load and db.read. They are downloaded when it is set up. Needs Kolahal ${ScriptMeta.DATA_SINCE}",
            example = "@data words.json, birds.jsonl",
        ),
        Directive(
            "setup", "<number>",
            "It is set up before its first use: it runs with event.name \"setup\", for up to 10 minutes. The number may be left out; a higher one sets it up again. Needs Kolahal ${ScriptMeta.DATA_SINCE}",
            example = "@setup 2",
        ),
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
