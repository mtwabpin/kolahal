// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.takeSeen
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.script.Json
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParam
import java.time.LocalDate
import kotlin.math.abs

/**
 * Reads the description a script hands to `widget.show` (a Lua table or a JavaScript object) into
 * a checked [WidgetSpec]. The rules are in docs/widgets-design.org:
 * - Typed. Each field has one type. A number where text is expected becomes text. Anything else
 *   is an error that names the field and says what to pass.
 * - Closed. An unknown field is an error that lists the known ones, so a typo (`colour`) doesn't
 *   pass unseen.
 * - Bounded. Text is cut with "…" at its limit, an icon without one. A list keeps its first items. Buttons and switches
 *   are the exception: more than their limit is an error, because one that is cut is a tap the
 *   user can't make. So are tiles, a choice's options, a deck's cards, a contents card's sections and items, a share's
 *   parts, whose sum is the whole, and stages, whose last one is the goal.
 * - A field with no value (`nil`, `null`, `undefined`) counts as left out.
 * - Plain, with a few exceptions. A text loses its styles (`fmt.bold`, `fmt.color`, …). Only the
 *   fields read with `styled = true` keep them: a text's text and caption, a list row's title,
 *   detail and trailing, the title and detail of a contents card's sections and items, a stat's label, an
 *   image's and a versus card's caption, a table's cells, a terminal's lines, and a shader's texts. They
 *   keep bold, italic, underline, strike, mono and the color roles; a row's three, and a contents card's
 *   two, keep their tags too (`fmt.tag`), drawn as chips. A link, a code chip, a table, a bar and any other tag
 *   are for the log: there too they lose their marks and keep their words.
 *
 * Every error is an IllegalArgumentException that starts with "widget: ". The script gets it as
 * its own error, with the line number.
 *
 * The same lines read the stored form ([read], for [WidgetJson.decode]): each reader then takes a
 * field as `widget.show` wrote it ([Table.stored]). A rule added to a field that older versions
 * already stored fails with [Table.failOnShow], so what they stored still reads back.
 *
 * This object is pure: it has no Android in it, so JVM tests cover it.
 */
object WidgetParser {
    const val MAX_TITLE = 40

    /** A note on a large card's last line ([WidgetBase.note]): a few words, such as "Done today". */
    const val MAX_NOTE = 16
    /** An icon that is no name: at most this many characters as they are seen, an emoji of several counting as one. */
    const val MAX_ICON = 4

    /** And at most this many UTF-16 units: room for the longest emoji, such as a kiss with two skin tones (15). */
    const val MAX_ICON_UNITS = 16

    /** The longest text read for an icon: room for a name ([WidgetIcons]). */
    private const val MAX_ICON_NAME = 24
    const val MAX_TEXT = 500
    const val MAX_CAPTION = 60

    /** A row's `app`: the longest package name Android installs. */
    const val MAX_PACKAGE = 255
    const val MAX_TAP_LABEL = 24
    const val MAX_ARGS = 200

    /** A stat's big value, and a chart's headline. */
    const val MAX_VALUE = 40

    /** A label, a list's or a chart's `empty` text and a countdown's `reached` text. */
    const val MAX_LABEL = 60
    const val MAX_UNIT = 12
    const val MAX_DELTA = 16

    /** A smaller value of a stat (`more`) and its label; a row's `trailing`; a progress widget's `text`. */
    const val MAX_SHORT = 24
    const val MAX_ROW_TITLE = 80
    const val MAX_DETAIL = 120

    const val MAX_BAR_LABEL = 40

    /** A chart's `labels`, one under a point, and its `texts`, a point's value in words. */
    const val MAX_POINT_LABEL = 16

    /** A chart keeps its first [MAX_MARKS] marks. A mark's label has [MAX_MARK_LABEL] characters, a goal's [MAX_GOAL_LABEL]. */
    const val MAX_MARKS = 3
    const val MAX_MARK_LABEL = 12
    const val MAX_GOAL_LABEL = 16

    /** A chart's `series`: [MIN_SERIES] to [MAX_SERIES], each with a label of [MAX_SERIES_LABEL] characters for the legend. */
    const val MIN_SERIES = 2
    const val MAX_SERIES = 3
    const val MAX_SERIES_LABEL = 16

    /** A chart's `summary`, the words a screen reader says for it. */
    const val MAX_SUMMARY = 200

    /** A picture's `alt`, the words a screen reader says for it. The card shows them when it has no picture. */
    const val MAX_ALT = 200

    /** A versus card has exactly this many sides. */
    const val SIDES = 2

    /** A side's mark: a letter or two, as they are seen. */
    const val MAX_MARK = 2

    /** A card's badge at the top: "67'", "LIVE", "3". */
    const val MAX_BADGE = 8

    /** A card's footer, the quiet words on its foot line: "Source: city sensors". */
    const val MAX_FOOTER = 60

    /** A stat's target, the number its value is measured against: "8,000". */
    const val MAX_TARGET = 16

    /** A button's or a switch's value: "21°", "40%". */
    const val MAX_ITEM_VALUE = 12

    /** A line under a stage's name: "Mon 09:12". */
    const val MAX_STAGE_DETAIL = 16

    /** A line under a versus side's name: "3rd · 41 pts". */
    const val MAX_SIDE_DETAIL = 24

    /** A versus side's own score: "187/4", "3", "½". */
    const val MAX_SIDE_SCORE = 12

    /** A versus side's clock, in seconds: under 100 hours, so it is drawn "99:59:59" at most. */
    const val MAX_CLOCK = 359_999L

    /** A versus side has up to this many lines under its name: scorers, batters. */
    const val MAX_SIDE_LINES = 3

    /** One of a versus side's lines: "Moss 23', 61'". */
    const val MAX_SIDE_LINE = 24

    /** A stat's progress goes up to this with a target: past it, to twice the target. */
    const val MAX_OVER = 2.0

    /** A sky card keeps the moon's next [MAX_PHASES] phases. */
    const val MAX_PHASES = 4

    /** One day of the sun, in seconds: from one sunrise to the next. */
    const val SUN_DAY = 86_400L

    /** One day of the moon, in seconds: it rises about 50 minutes later each day (24 h 50 min 28 s). */
    const val MOON_DAY = 89_428L

    /** The day of the sun or of the [moon]: a sky's `sets` is less than this after its `rises`. */
    fun dayOf(moon: Boolean): Long = if (moon) MOON_DAY else SUN_DAY

    /** A list keeps its first [MAX_ITEMS] items, and a stat its first [MAX_MORE] smaller values. */
    const val MAX_ITEMS = 12
    const val MAX_MORE = 3

    /**
     * A list on a plugin's page keeps its first [MAX_PAGE_ITEMS] items ([PageParser]): the page shows
     * every row and scrolls. A chart keeps as many points.
     */
    const val MAX_PAGE_ITEMS = 60

    /** A text on a plugin's page keeps [MAX_PAGE_TEXT] characters, where a widget's keeps [MAX_TEXT]: the page shows every line. */
    const val MAX_PAGE_TEXT = 2_000

    /** A progress widget keeps its first [MAX_BARS] bars. A chart keeps its last [MAX_POINTS] points: the newest. */
    const val MAX_BARS = 4
    const val MAX_POINTS = 60

    /** A gauge keeps its first [MAX_GAUGE_ZONES] zones. Stages have 2 to [MAX_STAGES] names: more is an error, as the last is the goal. */
    const val MAX_GAUGE_ZONES = 5
    const val MAX_STAGES = 6

    /** A buttons widget has 1 to [MAX_BUTTONS] buttons, and a toggles widget 1 to [MAX_TOGGLES] switches. More is an error: nothing is cut. */
    const val MAX_BUTTONS = 8
    const val MAX_TOGGLES = 6

    /** A tiles widget has 1 to [MAX_TILES] tiles. More is an error: nothing is cut. */
    const val MAX_TILES = 8

    /** A columns widget keeps its first [MAX_MOMENTS] columns. The texts in one have [MAX_MOMENT_TEXT] characters: a column is narrow. */
    const val MAX_MOMENTS = 12
    const val MAX_MOMENT_TEXT = 12

    /** A terminal keeps its newest [MAX_LINES] lines, each cut at [MAX_LINE] characters. */
    const val MAX_LINES = 60
    const val MAX_LINE = 200

    /** A choice has [MIN_OPTIONS] to [MAX_OPTIONS] options, and a share 1 to [MAX_PARTS] parts. More is an error: nothing is cut. */
    const val MIN_OPTIONS = 2
    const val MAX_OPTIONS = 6
    const val MAX_PARTS = 6

    /** A counter's numbers are below [COUNTER_BELOW], and its step is at least [COUNTER_STEP], the last decimal its card writes. */
    const val COUNTER_BELOW = 1e12
    const val COUNTER_STEP = 0.0001

    /** A trip keeps its first [MAX_FACTS] facts. A stop's code has [MAX_STOP_CODE] characters: "LIS". */
    const val MAX_FACTS = 4
    const val MAX_STOP_CODE = 8

    /** A deck has 1 to [MAX_DECK] cards. More is an error: nothing is cut. */
    const val MAX_DECK = 10

    /** A shader card's `data`: up to [MAX_SHADER_DATA] lists of up to [MAX_SHADER_NUMBERS] numbers, as many as a shader's header can name. */
    const val MAX_SHADER_DATA = ShaderMeta.Data.MAX
    const val MAX_SHADER_NUMBERS = ShaderMeta.Data.MAX_LENGTH

    /** A web card's `html`, and its `data` as JSON. Longer is an error: neither is ever cut. */
    const val MAX_HTML = 32_000
    const val MAX_WEB_DATA = 32_000

    /** How deep the tables of its `data` may go. */
    private const val MAX_DATA_DEPTH = 16

    /** Its `params`, as many as a shader can have, and its `sliders`. More is an error: nothing is cut. */
    const val MAX_SHADER_PARAMS = ShaderParam.MAX
    const val MAX_SLIDERS = 3

    /** A contents card's sections, the items of one, and the items of all of them. More is an error: nothing is cut. */
    const val MAX_SECTIONS = 60
    const val MAX_SECTION_ITEMS = 60
    const val MAX_CONTENTS_ITEMS = 600

    /** A clock keeps its first [MAX_ZONES] places, and an agenda its first [MAX_EVENTS] events. */
    const val MAX_ZONES = 4
    const val MAX_EVENTS = 20

    /** An agenda shows [DEFAULT_DAYS] days from today, or `days` of them: [MIN_DAYS] to [MAX_DAYS]. */
    const val MIN_DAYS = 1
    const val MAX_DAYS = 14
    const val DEFAULT_DAYS = 3

    /** A toggles widget without `staleAfter` is old after this many seconds: the thing it switches can change elsewhere. */
    const val TOGGLES_STALE = 60

    /**
     * The largest time a countdown takes, in seconds: the end of the year 9999, so any date a
     * script can write passes. A larger number is a time in milliseconds, as JavaScript's
     * `Date.now()` gives it: an error that says to divide it.
     */
    const val MAX_TIME = 253_402_300_799L

    const val MIN_STALE = 60
    const val MAX_STALE = 604_800
    const val MIN_REFRESH = 10
    const val MAX_REFRESH = 3_600

    // The fields of each level, from their one declaration ([WidgetFields]).
    private val TAP = WidgetFields.namesOf(WidgetFields.TAP)
    private val SMALL = WidgetFields.namesOf(WidgetFields.SMALL)
    private val LEAD = WidgetFields.namesOf(WidgetFields.LEAD)
    private val ROW = WidgetFields.namesOf(WidgetFields.ROW)
    private val RANGE = WidgetFields.namesOf(WidgetFields.RANGE)
    private val BAR = WidgetFields.namesOf(WidgetFields.BAR)
    private val GAUGE_ZONE = WidgetFields.namesOf(WidgetFields.GAUGE_ZONE)
    private val MARK = WidgetFields.namesOf(WidgetFields.MARK)
    private val GOAL = WidgetFields.namesOf(WidgetFields.GOAL)
    private val SERIES = WidgetFields.namesOf(WidgetFields.SERIES)
    private val BUTTON = WidgetFields.namesOf(WidgetFields.BUTTON)
    private val TOGGLE = WidgetFields.namesOf(WidgetFields.TOGGLE)
    private val ZONE = WidgetFields.namesOf(WidgetFields.ZONE)

    /** An event may carry `id`. It is taken and not kept ([WidgetFields.EVENT]). */
    private val EVENT = WidgetFields.namesOf(WidgetFields.EVENT)
    private val SIDE = WidgetFields.namesOf(WidgetFields.SIDE)
    private val PHASE = WidgetFields.namesOf(WidgetFields.PHASE)
    private val TILE = WidgetFields.namesOf(WidgetFields.TILE)
    private val MOMENT = WidgetFields.namesOf(WidgetFields.MOMENT)
    private val OPTION = WidgetFields.namesOf(WidgetFields.OPTION)
    private val PART = WidgetFields.namesOf(WidgetFields.PART)
    private val STOP = WidgetFields.namesOf(WidgetFields.STOP)
    private val FACT = WidgetFields.namesOf(WidgetFields.FACT)
    private val DECK_CARD = WidgetFields.namesOf(WidgetFields.DECK_CARD)
    private val SHADER_SLIDER = WidgetFields.namesOf(WidgetFields.SHADER_SLIDER)
    private val SECTION = WidgetFields.namesOf(WidgetFields.SECTION)
    private val SECTION_ITEM = WidgetFields.namesOf(WidgetFields.SECTION_ITEM)

    // An action's: a menu's actions, the card's button, a form, its fields and a choice's.
    private val MENU = WidgetFields.namesOf(WidgetFields.MENU)
    private val CARD_BUTTON = WidgetFields.namesOf(WidgetFields.CARD_BUTTON)
    private val FORM = WidgetFields.namesOf(WidgetFields.FORM)
    private val FORM_FIELD = WidgetFields.namesOf(WidgetFields.FORM_FIELD)
    private val CHOICE = WidgetFields.namesOf(WidgetFields.CHOICE)

    /**
     * The kinds whose card draws its title in a title row (the card's name over its rows or its
     * text, in a large box).
     * Only these take the card's `button` ([WidgetBase.button]), at the end of that row. Any other
     * kind uses its `tap` for its main input.
     */
    val TITLED: List<WidgetKind> = listOf(WidgetKind.LIST, WidgetKind.TEXT)

    /** A day for the checks of a field's own value: a date's bounds that are "today" are not checked then. */
    private val ANY_DAY = LocalDate.of(1970, 1, 1)

    /** The words of the field [name] of a [kind] widget ([WidgetField.choices]). */
    private fun words(kind: WidgetKind, name: String): List<String> =
        WidgetFields.ownOf(kind).first { it.name == name }.choices

    private val TRENDS = words(WidgetKind.STAT, "trend")
    private val PROGRESS_STYLES = words(WidgetKind.PROGRESS, "style")
    private val CHART_STYLES = words(WidgetKind.CHART, "style")
    private val COUNTDOWN_STYLES = words(WidgetKind.COUNTDOWN, "style")
    private val FITS = words(WidgetKind.IMAGE, "fit")
    private val CODE_FORMATS = words(WidgetKind.CODE, "format")

    /** The styles of a countdown that counts up (`since`): the others draw the days that are left. */
    private val SINCE_STYLES = listOf("days", "clock")

    /** The fields every kind takes. The editor's reference names each one: ApiDocsTest checks it. */
    val COMMON_FIELDS: List<String> = WidgetFields.namesOf(WidgetFields.COMMON)

    /** The fields of a `tap`, which every kind and some items take. */
    val TAP_FIELDS: List<String> = TAP

    /** The fields every [kind] widget takes, before its own. */
    private fun common(kind: WidgetKind): List<String> = WidgetFields.namesOf(WidgetFields.commonOf(kind))

    /**
     * The fields of a [kind] widget after the common ones, at every level: its own, then those of its
     * items, sides, zones, phases or events. Only a kind a script can use has them. The editor's
     * reference names each one with the kind (ApiDocsTest), and shows each that changes what the card
     * draws in an example (ReferenceExamplesTest).
     */
    fun fieldsOf(kind: WidgetKind): List<String> =
        own(kind) + WidgetFields.namesOf(WidgetFields.innerOf(WidgetFields.ownOf(kind)))

    /**
     * The fields of a [kind] widget that take one of a few words, with the words: `shape` on every
     * kind, and a kind's `style`, `trend` or `fit`. The parser reads them from these lists.
     */
    fun choicesOf(kind: WidgetKind): Map<String, List<String>> =
        (WidgetFields.commonOf(kind) + WidgetFields.ownOf(kind)).filter { it.choices.isNotEmpty() }
            .associate { it.name to it.choices }

    /**
     * Every field name a description can have, at any level. No name may be a Lua keyword (a script
     * writes `{ title = … }`), and none may be `notify`: that word in a script's code switches on an
     * access item ([com.mtwabpin.kolahal.script.ScriptMeta.postsNotifications]). `status`, a trip's, is
     * such a word too, but not as a field's name ([com.mtwabpin.kolahal.script.ScriptMeta.setsStatus]).
     * A test checks this. A form's names are among them: its own, its fields' and a choice's.
     */
    val FIELDS: Set<String> =
        (COMMON_FIELDS + TAP + WidgetKind.forScripts.flatMap { fieldsOf(it) } + MENU + CARD_BUTTON + FORM + FORM_FIELD + CHOICE).toSet()

    /** The fields of a [kind] widget, after the common ones. */
    private fun own(kind: WidgetKind): List<String> = when (kind) {
        WidgetKind.MEDIA -> notForScripts(kind)
        else -> WidgetFields.namesOf(WidgetFields.ownOf(kind))
    }

    /** A kind only Kolahal fills has no description a script can write. */
    private fun notForScripts(kind: WidgetKind): Nothing =
        throw IllegalArgumentException("widget: a plugin can't fill a ${kind.id} widget")

    /**
     * [raw] as a checked description.
     * - [default] is the kind of the script's `@widget` line. The description's own `kind` wins.
     * - [text] is called for every text before it is cut. It masks secrets. The styles are removed
     *   here, before it is called: a style mark in the middle of a secret would hide it from the mask.
     * - [link] is called for every link, also a picture's. It returns the link as it may be stored,
     *   or throws for a link that is refused.
     * - [picture] is called after [link] for a picture's link alone, which home fetches without a
     *   tap. It returns the link, or throws for one that is refused.
     * - [page]: the description is a card of a plugin's page ([PageParser]), where a list keeps
     *   [MAX_PAGE_ITEMS] rows and a text [MAX_PAGE_TEXT] characters.
     */
    fun parse(
        raw: Map<*, *>,
        default: WidgetKind,
        text: (String) -> String,
        link: (String) -> String,
        picture: (String) -> String = { it },
        page: Boolean = false,
    ): WidgetSpec {
        val kind = raw["kind"]?.let {
            WidgetKind.named(it as? String)
                ?: throw IllegalArgumentException("widget: no kind ${shown(it)}; use ${(if (page) WidgetKind.forScripts else WidgetKind.forWidgets).joinToString { k -> k.id }}")
        } ?: default
        if (kind.pageOnly && !page) throw IllegalArgumentException("widget: ${kind.id} is a card of a page: show it with page.show")
        if (raw["tap"] != null) when (kind) {
            WidgetKind.CODE ->
                throw IllegalArgumentException("widget: a code takes no tap: a tap shows it full screen. Give this plugin's own actions in menu")
            WidgetKind.DECK ->
                throw IllegalArgumentException("widget: a deck takes no tap: a tap turns to the next card. Give a card a button, or the actions in menu")
            else -> Unit
        }
        // "an image widget", "an agenda widget".
        val a = if (kind.id.first() in "aeiou") "an" else "a"
        return spec(Table(raw, "", "$a ${kind.id} widget has no field", common(kind) + own(kind), text, link, pictureLink = picture), kind, page)
    }

    /**
     * A description of [kind] as the stored form holds it ([WidgetJson]), read with the lines that
     * read a script's, in the stored form's way ([Table.stored]). Throws for one that isn't. With
     * [page], a card of a plugin's page ([PageJson]), which keeps what [parse] keeps there.
     */
    internal fun read(stored: Map<*, *>, kind: WidgetKind, page: Boolean = false): WidgetSpec =
        spec(Table(stored, "", "", emptyList(), { it }, { it }, stored = true), kind, page)

    /**
     * The `form` of a log line's button (`ctx.actions`), read with the lines that read a widget's
     * ([Table.form]). Null when [raw] is null. An error starts with "ctx.actions: " and then [at]
     * ("button 2: "). [text] masks secrets, as `widget.show`'s does.
     */
    fun lineForm(raw: Any?, at: String, text: (String) -> String): WidgetForm? {
        if (raw == null) return null
        return Table(mapOf("form" to raw), at, "", listOf("form"), text, { it }, prefix = "ctx.actions: ").form()
    }

    /** A form as the stored form holds it ([WidgetJson.formMap]), read in the stored form's way. Throws for one that isn't. */
    internal fun readForm(stored: Map<*, *>): WidgetForm =
        Table(mapOf("form" to stored), "", "", emptyList(), { it }, { it }, stored = true).form()
            ?: throw IllegalArgumentException("widget: no form")

    /** The description [t] holds, of [kind]; with [page], as a card on a plugin's page keeps it ([parse]). */
    private fun spec(t: Table, kind: WidgetKind, page: Boolean = false): WidgetSpec {
        val base = WidgetBase(
            title = t.text("title", MAX_TITLE),
            icon = t.icon(),
            color = t.color(),
            shape = t.choice("shape", WidgetShape.ids)?.let(WidgetShape::named),
            tap = t.tap(),
            staleAfter = t.seconds("staleAfter", MIN_STALE, MAX_STALE),
            refresh = t.seconds("refresh", MIN_REFRESH, MAX_REFRESH),
            note = t.text("note", MAX_NOTE),
            // Buttons and switches take none. A script can't give one; one stored is read, and dropped.
            badge = t.text("badge", MAX_BADGE).takeIf { kind != WidgetKind.BUTTONS && kind != WidgetKind.TOGGLES },
            footer = t.label("footer", MAX_FOOTER),
            button = t.cardButton(kind),
            menu = t.menu(),
        )
        return when (kind) {
            WidgetKind.STAT -> stat(t, base)
            WidgetKind.TEXT -> WidgetSpec.Text(
                base,
                text = t.need("text", if (page) MAX_PAGE_TEXT else MAX_TEXT, "the text to show", lines = true, styled = true),
                caption = t.label("caption", MAX_CAPTION, styled = true),
            )

            WidgetKind.LIST -> rows(t, base, if (page) MAX_PAGE_ITEMS else MAX_ITEMS)
            WidgetKind.PROGRESS -> progress(t, base)
            WidgetKind.CHART -> chart(t, base)
            WidgetKind.COUNTDOWN -> countdown(t, base)
            WidgetKind.BUTTONS -> buttons(t, base)
            WidgetKind.TOGGLES -> toggles(t, base)
            WidgetKind.CLOCK -> clock(t, base)
            WidgetKind.AGENDA -> agenda(t, base)
            WidgetKind.IMAGE -> image(t, base)
            // A versus card has had its badge since before every kind had one: it keeps it as its own.
            WidgetKind.VERSUS -> versus(t, base.copy(badge = null), base.badge)
            WidgetKind.SKY -> sky(t, base)
            WidgetKind.TILES -> tiles(t, base)
            WidgetKind.COLUMNS -> columns(t, base)
            WidgetKind.TABLE -> table(t, base)
            WidgetKind.CODE -> code(t, base)
            WidgetKind.TERMINAL -> terminal(t, base)
            WidgetKind.CHOICE -> choice(t, base)
            WidgetKind.COUNTER -> counter(t, base)
            WidgetKind.SHARE -> share(t, base)
            WidgetKind.TRIP -> trip(t, base)
            WidgetKind.DECK -> deck(t, base)
            WidgetKind.SHADER -> shader(t, base)
            WidgetKind.WEB -> if (page) web(t, base) else t.fail("${kind.id} is a card of a page")
            WidgetKind.CONTENTS -> if (page) contents(t, base) else t.fail("${kind.id} is a card of a page")
            WidgetKind.MEDIA -> notForScripts(kind)
        }
    }

    /** A table's cell ([WidgetSpec.Table]): as long as a row's title. */
    const val MAX_CELL = MAX_ROW_TITLE

    /**
     * A table, by the rules of `fmt.table` ([StyledText.table]), so the rows a plugin writes to the log
     * serve its widget and its page too.
     * - `rows` is needed: a list of rows, each a list of cells. The first [StyledText.TABLE_ROWS] rows
     *   are kept, and the header besides; of each row, its first [StyledText.TABLE_COLUMNS] cells.
     *   No rows is a table with nothing to show.
     * - A cell is a text or a number, and nothing (`nil`, `null`) is an empty cell. It is one line:
     *   a line break becomes a space. It keeps the styles a list row's texts keep, and is cut at [MAX_CELL].
     * - `header`: the first row names the columns.
     * - `align`: a letter for each column, `l` or `r`, up to [StyledText.TABLE_COLUMNS] kept. Any
     *   other letter is an error, where `fmt.table` takes it as `l`: a typo shouldn't pass unseen.
     * - `mark` and `strong`: a row and a column to stand out, each from 1; a row counts after the
     *   header. One past the rows or the columns kept marks nothing.
     */
    private fun table(t: Table, base: WidgetBase): WidgetSpec.Table {
        val header = t.flag("header")
        val all = t.list("rows", "rows, each a list of cells")
            ?: t.fail("rows is needed: a list of rows, each a list of cells, as fmt.table takes them")
        val rows = all.take(StyledText.TABLE_ROWS + if (header) 1 else 0)
            .mapIndexed { i, row -> t.cells(row, i + 1, StyledText.TABLE_COLUMNS, MAX_CELL) }
        val align = t.text("align", MAX_SHORT)?.let { if (t.stored) it else it.lowercase() }?.also { a ->
            if (a.any { it != 'l' && it != 'r' }) t.fail("align must be a letter for each column, l or r, such as \"lrr\", not ${shown(a)}")
        }?.take(StyledText.TABLE_COLUMNS)?.takeIf { it.isNotEmpty() }
        return WidgetSpec.Table(
            base, rows, header, align,
            mark = t.place("mark", "the row to mark", last = rows.size - if (header) 1 else 0),
            strong = t.place("strong", "the column to draw bold", last = rows.maxOfOrNull { it.size } ?: 0),
        )
    }

    /** 1 to [MAX_TILES] tiles, each with a label and a value. */
    private fun tiles(t: Table, base: WidgetBase): WidgetSpec.Tiles {
        val shape = "{ ${TILE.joinToString()} }"
        count(t, "items", MAX_TILES, "tiles", shape)
        return WidgetSpec.Tiles(
            base,
            items = t.items("items", MAX_TILES, shape, TILE).map { i ->
                WidgetSpec.Tile(
                    label = StyledText.capitalized(i.need("label", MAX_SHORT, "what the value is")),
                    value = i.need("value", MAX_ITEM_VALUE, "the value, as text or a number"),
                    unit = i.text("unit", MAX_UNIT),
                    icon = i.icon(),
                    color = i.color(),
                    trend = i.choice("trend", TRENDS),
                    tap = i.tap(),
                )
            },
        )
    }

    /** Moments side by side: the first [MAX_MOMENTS]. Each needs its `top`. A `level` is held between 0 and 1. */
    private fun columns(t: Table, base: WidgetBase): WidgetSpec.Columns {
        val shape = "{ ${MOMENT.joinToString()} }"
        val items = t.items("items", MAX_MOMENTS, shape, MOMENT).map { m ->
            WidgetSpec.Moment(
                top = m.need("top", MAX_MOMENT_TEXT, "what names the column, such as \"14:00\""),
                icon = m.icon(),
                value = m.text("value", MAX_MOMENT_TEXT),
                detail = m.text("detail", MAX_MOMENT_TEXT),
                level = m.number("level", "a number from 0 to 1")?.coerceIn(0.0, 1.0)?.let(::float),
                color = m.color(),
                now = m.flag("now"),
            )
        }
        if (items.isEmpty()) t.fail("items is needed: 1 to $MAX_MOMENTS columns, each $shape")
        return WidgetSpec.Columns(base, items)
    }

    /**
     * A code to scan. Its `value` is never cut and keeps its line breaks: a code of another text is
     * another code. One that makes no code in its `format` is an error that says why ([codeProblem]),
     * and so is one with a secret in it, which would be masked: the code would not work.
     */
    private fun code(t: Table, base: WidgetBase): WidgetSpec.Code {
        val format = t.choice("format", CODE_FORMATS) ?: "qr"
        val value = t.need("value", Int.MAX_VALUE, "the text the code holds", lines = true)
        if (t.masks("value")) t.fail("value has a secret in it: a code would show it to anyone who scans the card")
        codeProblem(format, value)?.let { t.fail("value $it") }
        return WidgetSpec.Code(base, value, format, label = t.label("label", MAX_LABEL))
    }

    /** The newest [MAX_LINES] lines, each with the styles a card draws and its blanks at the start ([Table.linesOf]). */
    private fun terminal(t: Table, base: WidgetBase): WidgetSpec.Terminal {
        val all = t.list("lines", "texts") ?: t.fail("lines is needed: a list of texts, the newest last")
        return WidgetSpec.Terminal(base, lines = t.linesOf("lines", all, MAX_LINES, MAX_LINE), running = t.flag("running"))
    }

    /**
     * [MIN_OPTIONS] to [MAX_OPTIONS] options, each with a label and a tap that runs the script again, as
     * a switch's does: the script reports which is chosen. `selected` is its place, from 1.
     */
    private fun choice(t: Table, base: WidgetBase): WidgetSpec.Choice {
        val shape = "{ ${OPTION.joinToString()} }"
        count(t, "items", MAX_OPTIONS, "options", shape, min = MIN_OPTIONS)
        val items = t.items("items", MAX_OPTIONS, shape, OPTION).map { o ->
            val label = StyledText.capitalized(o.need("label", MAX_SHORT, "the option's text"))
            val tap = o.tap() ?: o.fail("tap is needed: { args }, the arguments that choose it")
            if (tap.args == null) o.fail("tap must be { args }, not { url }: an option runs this plugin again")
            if (tap.form != null) o.fail("tap takes no form on an option: an option runs this plugin at once")
            WidgetSpec.Option(label, tap, icon = o.icon(), value = o.text("value", MAX_ITEM_VALUE))
        }
        val selected = t.place("selected", "the option chosen")
        if (selected != null && selected > items.size) t.fail("selected must be from 1 to ${items.size}, not $selected")
        return WidgetSpec.Choice(base, items, selected)
    }

    /**
     * A number and what its two buttons do to it: `step` above 0, `min` below `max`, and a `goal` above
     * 0. The value is held between `min` and `max`. The card's `tap` is what a press runs, with the
     * new number after its args, so it has args and no form. A number the card can't count with is an
     * error ([COUNTER_BELOW], [COUNTER_STEP]).
     */
    private fun counter(t: Table, base: WidgetBase): WidgetSpec.Counter {
        val value = t.exact("value", "a number") ?: t.fail("value is needed: the number to show")
        val step = t.exactAbove0("step") ?: 1.0
        val min = t.exact("min", "a number")
        val max = t.exact("max", "a number")
        val goal = t.exactAbove0("goal")
        if (min != null && max != null && min >= max) t.fail("min must be below max")
        val held = value.coerceIn(min ?: -Double.MAX_VALUE, max ?: Double.MAX_VALUE)
        for ((key, n) in listOf("value" to held, "step" to step, "min" to min, "max" to max, "goal" to goal)) {
            if (n != null && abs(n) >= COUNTER_BELOW) t.failOnShow("$key is too large for a counter: give a number of up to 12 digits")
        }
        if (step < COUNTER_STEP) t.failOnShow("step must be 0.0001 or more")
        base.tap?.let {
            if (it.args == null) t.fail("tap must be { args }, not { url }: − and + run this plugin with the new number")
            if (it.form != null) t.fail("tap takes no form on a counter: − and + run this plugin with the new number")
        }
        return WidgetSpec.Counter(
            base,
            value = held,
            step = step,
            min = min,
            max = max,
            goal = goal,
            unit = t.text("unit", MAX_UNIT),
            label = t.label("label", MAX_LABEL),
        )
    }

    /** 1 to [MAX_PARTS] parts of a whole, each with a label and a value of 0 or more. */
    private fun share(t: Table, base: WidgetBase): WidgetSpec.Share {
        val shape = "{ ${PART.joinToString()} }"
        count(t, "items", MAX_PARTS, "parts", shape)
        return WidgetSpec.Share(
            base,
            items = t.items("items", MAX_PARTS, shape, PART).map { p ->
                val value = p.number("value", "a number, 0 or more") ?: p.fail("value is needed: how large the part is, a number")
                if (value < 0) p.fail("value must be 0 or more, not ${shown(value)}")
                WidgetSpec.Part(
                    label = StyledText.capitalized(p.need("label", MAX_SHORT, "what the part is")),
                    value = float(value),
                    text = p.text("text", MAX_SHORT),
                    color = p.color(),
                )
            },
            value = t.text("value", MAX_VALUE),
            unit = t.text("unit", MAX_UNIT),
            label = t.label("label", MAX_LABEL),
        )
    }

    /** A trip from one stop to another ([stop]). `progress` is held between 0 and 1. The first [MAX_FACTS] facts are kept. */
    private fun trip(t: Table, base: WidgetBase): WidgetSpec.Trip {
        val from = stop(t, "from")
        val to = stop(t, "to")
        if (from.at != null && to.at != null && to.at <= from.at) t.fail("to's at must be after from's at")
        return WidgetSpec.Trip(
            base,
            from = from,
            to = to,
            progress = t.number("progress", "a number from 0 to 1")?.coerceIn(0.0, 1.0)?.let(::float),
            left = t.text("left", MAX_SHORT),
            status = t.label("status", MAX_SHORT),
            statusColor = t.color("statusColor"),
            facts = t.items("facts", MAX_FACTS, "{ ${FACT.joinToString()} }", FACT).map { f ->
                WidgetSpec.Fact(
                    label = StyledText.capitalized(f.need("label", MAX_SHORT, "what the fact is, such as \"Gate\"")),
                    value = f.need("value", MAX_SHORT, "the fact, as text or a number"),
                )
            },
        )
    }

    /** 1 to [MAX_DECK] cards, each with a title. A card's button runs the script or opens a link ([Table.itemButton]). */
    private fun deck(t: Table, base: WidgetBase): WidgetSpec.Deck {
        val shape = "{ ${DECK_CARD.joinToString()} }"
        count(t, "items", MAX_DECK, "cards", shape)
        return WidgetSpec.Deck(
            base,
            items = t.items("items", MAX_DECK, shape, DECK_CARD).map { c ->
                WidgetSpec.DeckCard(
                    title = c.need("title", MAX_ROW_TITLE, "the card's text"),
                    text = c.label("text", MAX_DETAIL),
                    back = c.text("back", MAX_DETAIL),
                    icon = c.icon(),
                    color = c.color(),
                    button = c.itemButton(),
                )
            },
        )
    }

    /** A shader's name: as its file's, without the ending. */
    private val SHADER_NAME = Regex("[a-z0-9][a-z0-9-]{0,39}")

    /** The name of a shader's parameter or list: a uniform's. */
    private val UNIFORM_NAME = Regex("[A-Za-z_][A-Za-z0-9_]{0,39}")

    /**
     * A shader's scene. Its code isn't here to check against: a parameter or a list the shader hasn't got is
     * left out as it is drawn ([ShaderCard]). `value` and `label` stay as they are written: a formula starts with a
     * small letter.
     */
    private fun shader(t: Table, base: WidgetBase) = WidgetSpec.Shader(
        base,
        shader = t.shaderName(),
        alt = t.need("alt", MAX_ALT, SCENE_IS).ifBlank { t.fail("alt is needed: $SCENE_IS") },
        params = t.shaderParams(),
        data = t.shaderData(),
        value = t.text("value", MAX_VALUE, styled = true),
        label = t.text("label", MAX_LABEL, styled = true),
        caption = t.label("caption", MAX_CAPTION, styled = true),
        moves = t.flagOrNull("moves") ?: true,
        sliders = sliders(t),
    )

    /** The name of a web card's page: a plugin's web file, as its `@web` line has it. */
    private val WEB_PAGE = Regex("[a-z0-9][a-z0-9-]{0,39}\\.html")

    /** A web card. Whether the plugin brings its file is checked with the plugin ([com.mtwabpin.kolahal.script.HostApi]). */
    private fun web(t: Table, base: WidgetBase): WidgetSpec.Web {
        if (t.has("file") == t.has("html")) t.fail("give file, one of the plugin's web files, or html, one of the two")
        return WidgetSpec.Web(
            base,
            alt = t.need("alt", MAX_ALT, WEB_IS).ifBlank { t.fail("alt is needed: $WEB_IS") },
            file = t.text("file", MAX_TITLE)?.also {
                if (!WEB_PAGE.matches(it)) t.fail("file must be the name of an HTML file on the plugin's @web line, such as lesson.html, not ${shown(it)}")
            },
            html = t.html(),
            data = t.webData(),
        )
    }

    /**
     * A table of contents: 1 to [MAX_SECTIONS] sections of 1 to [MAX_SECTION_ITEMS] items each, [MAX_CONTENTS_ITEMS] in
     * all, and one `now` at most. More is an error: a lesson that is cut can't be opened. Its texts are a list row's.
     */
    private fun contents(t: Table, base: WidgetBase): WidgetSpec.Contents {
        val section = "{ ${SECTION.joinToString()} }"
        val item = "{ ${SECTION_ITEM.joinToString()} }"
        count(t, "sections", MAX_SECTIONS, "sections", section)
        val sections = t.items("sections", MAX_SECTIONS, section, SECTION).map { s ->
            count(s, "items", MAX_SECTION_ITEMS, "items", item)
            WidgetSpec.Section(
                title = s.need("title", MAX_ROW_TITLE, "the section's name", styled = true, tags = true),
                detail = s.text("detail", MAX_DETAIL, styled = true, tags = true),
                open = s.flag("open"),
                items = s.items("items", MAX_SECTION_ITEMS, item, SECTION_ITEM).map { i ->
                    WidgetSpec.SectionItem(
                        title = i.need("title", MAX_ROW_TITLE, "the item's text", styled = true, tags = true),
                        detail = i.text("detail", MAX_DETAIL, styled = true, tags = true),
                        done = i.done(),
                        now = i.flag("now"),
                        tap = i.tap(),
                    )
                },
            )
        }
        val items = sections.sumOf { it.items.size }
        if (items > MAX_CONTENTS_ITEMS) t.fail("sections has $items items: give $MAX_CONTENTS_ITEMS at most")
        val here = sections.sumOf { s -> s.items.count { it.now } }
        if (here > 1) t.fail("now is true on $here items: give it to one at most")
        return WidgetSpec.Contents(base, sections)
    }

    /**
     * What a plugin gives `shader.picture`, read as a shader card's fields are. [text] masks secrets. Every error starts
     * with "shader.picture: ".
     */
    fun picture(raw: Map<*, *>, text: (String) -> String): ShaderPicture {
        val t = Table(raw, "", "no field", ShaderPicture.FIELDS, text, { it }, prefix = "shader.picture: ")
        val lines = t.list("lines", "texts").orEmpty()
        if (lines.size > ShaderPicture.MAX_LINES) t.fail("lines has ${lines.size} lines: give ${ShaderPicture.MAX_LINES} at most")
        val passage = t.text("text", ShaderPicture.MAX_TEXT, lines = true, styled = true)
        val tall = t.flag("tall")
        if (tall && passage == null) t.fail("tall is for a text: give text too")
        return ShaderPicture(
            shader = t.shaderName(),
            params = t.shaderParams(),
            data = t.shaderData(),
            value = t.text("value", MAX_VALUE, styled = true),
            label = t.text("label", MAX_LABEL, styled = true),
            caption = t.label("caption", MAX_CAPTION, styled = true),
            lines = t.linesOf("lines", lines, ShaderPicture.MAX_LINES, MAX_CAPTION).filter { StyledText.plain(it).isNotBlank() },
            dark = t.flagOrNull("dark"),
            time = t.number("time", "a number of seconds")?.toFloat()?.coerceIn(0f, ShaderPicture.MAX_TIME),
            text = passage,
            tall = tall,
        )
    }

    private const val SCENE_IS = "what the scene shows, in words, for a screen reader"
    private const val WEB_IS = "what it shows, in words, for a screen reader and for a phone that can't show it"

    /** Up to [MAX_SLIDERS] sliders, one for a parameter each. */
    private fun sliders(t: Table): List<WidgetSpec.ShaderSlider> {
        val shape = "{ ${SHADER_SLIDER.joinToString()} }"
        val given = t.list("sliders", shape)?.size ?: 0
        if (given > MAX_SLIDERS) t.fail("sliders has $given sliders: give $MAX_SLIDERS at most")
        val sliders = t.items("sliders", MAX_SLIDERS, shape, SHADER_SLIDER).map { s ->
            fun needed(key: String, what: String) = s.number(key, "a number")?.toFloat() ?: s.fail("$key is needed: $what")
            val min = needed("min", "the number at the slider's start")
            val max = needed("max", "the number at the slider's end")
            if (!min.isFinite() || !max.isFinite() || !(max - min).isFinite() || min >= max) s.fail("min must be under max")
            WidgetSpec.ShaderSlider(
                param = s.need("param", MAX_BAR_LABEL, "the name of the shader's parameter").also {
                    if (!UNIFORM_NAME.matches(it)) s.fail("param must be the name of the shader's parameter, not ${shown(it)}")
                },
                // As it is written: a formula's ω is no Ω.
                label = s.need("label", MAX_SHORT, "what the slider changes"),
                min = min,
                max = max,
                step = s.above0("step")?.toFloat()?.takeIf { it > 0f && it < max - min },
                value = s.number("value", "a number")?.toFloat()?.coerceIn(min, max),
                unit = s.text("unit", MAX_UNIT),
                color = s.color(),
            )
        }
        sliders.groupBy { it.param }.values.firstOrNull { it.size > 1 }?.let { t.fail("sliders has two for ${it.first().param}: give one") }
        return sliders
    }

    /** One end of a trip, the table [key]: a `name`, a `code` or both, and when it is, `at`. */
    private fun stop(t: Table, key: String): WidgetSpec.Stop {
        val shape = "{ ${STOP.joinToString()} }"
        val s = t.table(key, shape, STOP) ?: t.fail("$key is needed: $shape, with a name, a code or both")
        val stop = WidgetSpec.Stop(name = s.text("name", MAX_SHORT), code = s.text("code", MAX_STOP_CODE), at = s.time("at"))
        if (stop.name.isNullOrBlank() && stop.code.isNullOrBlank()) s.fail("name or code is needed: the place, such as \"Lisbon\" or \"LIS\"")
        return stop
    }

    /**
     * Two sides and the score between them. `sides` has exactly [SIDES]: one more or one fewer is
     * an error, as a card with one side is no match. Each side needs its `name`.
     * - A side's `value` is its part of the bar between the sides. It is 0 or more.
     * - A side's `score` is its own score, `clock` its seconds left (0 or more, under 100 hours),
     *   and `lines` up to [MAX_SIDE_LINES] short texts under its name.
     * - `score` is needed unless every side has its own score or clock.
     * - `turn` is 1 or 2: the side to move, or with the ball.
     */
    private fun versus(t: Table, base: WidgetBase, badge: String?): WidgetSpec.Versus {
        val shape = "{ ${SIDE.joinToString()} }"
        val all = t.list("sides", shape) ?: t.fail("sides is needed: the two sides, each $shape")
        if (all.size != SIDES) t.fail("sides has ${all.size} ${if (all.size == 1) "side" else "sides"}: give $SIDES")
        val sides = t.items("sides", SIDES, shape, SIDE).map { s ->
            s.list("lines", "texts")?.let {
                if (it.size > MAX_SIDE_LINES) s.failOnShow("lines has ${it.size} texts: give $MAX_SIDE_LINES at most")
            }
            WidgetSpec.Side(
                name = s.need("name", MAX_SHORT, SIDE_NAME_IS).also { if (it.isEmpty()) s.failOnShow("name is needed: $SIDE_NAME_IS") },
                mark = s.text("mark", MAX_ICON_NAME)?.let { if (s.stored) it else it.takeSeen(MAX_MARK, MAX_ICON_UNITS).ifEmpty { null } },
                color = s.color(),
                value = s.number("value", "a number, 0 or more")?.also {
                    if (it < 0) s.failOnShow("value must be 0 or more, not ${shown(it)}")
                }?.coerceAtLeast(0.0)?.let(::float),
                text = s.text("text", MAX_UNIT),
                detail = s.label("detail", MAX_SIDE_DETAIL),
                score = s.text("score", MAX_SIDE_SCORE),
                // The stored form holds a clock as it holds a time, then brings it into its range.
                clock = if (s.stored) s.time("clock")?.coerceIn(0L, MAX_CLOCK) else
                    s.number("clock", "a number of seconds left, 0 or more")?.also {
                        if (it < 0) s.fail("clock must be 0 or more seconds left, not ${shown(it)}")
                        if (it > MAX_CLOCK) s.fail("clock must be under 100 hours ($MAX_CLOCK seconds at most), not ${shown(it)}")
                    }?.let { kotlin.math.floor(it).toLong() },
                // A blank line is no line: the others close up.
                lines = s.texts("lines", MAX_SIDE_LINES, MAX_SIDE_LINE).filter { s.stored || it.isNotBlank() }
                    .map(StyledText::capitalized),
            )
        }
        val turn = t.number("turn", "1 or 2, the side to move")?.also {
            if (it != 1.0 && it != 2.0) t.failOnShow("turn must be 1 or 2, the side to move, not ${shown(it)}")
        }?.toInt()?.also { if (it !in 1..SIDES) t.fail("turn must be 1 or 2, the side to move") }
        val own = sides.all { it.score != null || it.clock != null }
        val score = if (own) t.text("score", MAX_SHORT) else
            t.need("score", MAX_SHORT, SCORE_IS).also { if (it.isEmpty()) t.failOnShow("score is needed: $SCORE_IS") }
        return WidgetSpec.Versus(
            base,
            sides = sides,
            score = score,
            turn = turn,
            moving = t.flag("moving"),
            line = t.label("caption", MAX_CAPTION, styled = true),
            badge = badge,
        )
    }

    /**
     * The sun's path, or with `phase` the moon's. The script gives the times once, and Kolahal moves
     * the sun or the moon as time passes.
     * - `rises` and `sets` are needed: `sets` after `rises`, less than a day later ([dayOf]).
     * - `phase` is the lit part of the moon, held between 0 and 1. `phases` go with it: up to
     *   [MAX_PHASES] of the next phases, each with its time.
     */
    private fun sky(t: Table, base: WidgetBase): WidgetSpec.Sky {
        val rises = t.time("rises")
            ?: t.fail("rises is needed: when the sun or the moon rises, as a time in seconds (os.time() in Lua, Date.now() / 1000 in JavaScript)")
        val sets = t.time("sets")
            ?: t.fail("sets is needed: when it sets, as a time in seconds")
        if (sets <= rises) t.fail("sets must be after rises")
        val phase = t.number("phase", "a number from 0 to 1, the lit part of the moon")
            ?.coerceIn(0.0, 1.0)?.let(::float)
        if (sets - rises >= dayOf(moon = phase != null)) t.fail("sets must be less than a day after rises")
        val shape = "{ ${PHASE.joinToString()} }"
        val phases = t.items("phases", MAX_PHASES, shape, PHASE).map { p ->
            WidgetSpec.Phase(
                phase = float(
                    (p.number("phase", "a number from 0 to 1")
                        ?: p.fail("phase is needed: the lit part of the moon, from 0 to 1")).coerceIn(0.0, 1.0)
                ),
                waxing = p.flag("waxing"),
                at = p.time("at")
                    ?: p.fail("at is needed: when the phase comes, as a time in seconds"),
            )
        }
        if (phases.isNotEmpty() && phase == null) t.failOnShow("phases go with phase: give the moon's phase now too")
        return WidgetSpec.Sky(
            base,
            rises = rises,
            sets = sets,
            phase = phase,
            waxing = t.flag("waxing"),
            phases = phases,
        )
    }

    private const val ALT_IS = "what the picture shows, in words, for a screen reader"
    private const val PICTURE_IS = "a link to a picture that starts with https://"
    private const val SIDE_NAME_IS = "the side's name, such as a player or a team"
    private const val CHOICE_IS = "{ value, label, icon }"
    private const val SCORE_IS ="the score between the sides, as text, such as \"2–1\", or each side's own score or clock"

    /**
     * A picture from the web. The script gives its link, and home fetches it.
     * - `image` is needed. It must be an https link. It is never cut: one that is too long is an error.
     * - `alt` is needed, and it can't be empty. A screen reader says it, and the card shows it when it has no picture.
     */
    private fun image(t: Table, base: WidgetBase) = WidgetSpec.Image(
        base,
        image = t.picture("image"),
        alt = t.need("alt", MAX_ALT, ALT_IS).ifBlank { t.fail("alt is needed: $ALT_IS") },
        caption = t.label("caption", MAX_CAPTION, styled = true),
        fit = t.choice("fit", FITS),
    )

    /**
     * One big value. With a `target` (text, such as "8,000"), `progress` may go up to [MAX_OVER]: past
     * the target. Kolahal never reads a number out of a text, so the script gives both.
     */
    private fun stat(t: Table, base: WidgetBase): WidgetSpec.Stat {
        val target = t.text("target", MAX_TARGET)
        val top = if (target != null) MAX_OVER else 1.0
        return stat(t, base, target, top)
    }

    private fun stat(t: Table, base: WidgetBase, target: String?, top: Double) = WidgetSpec.Stat(
        base,
        value = t.need("value", MAX_VALUE, "the big value, as text or a number"),
        label = t.label("label", MAX_LABEL, styled = true),
        unit = t.text("unit", MAX_UNIT),
        delta = t.text("delta", MAX_DELTA),
        trend = t.choice("trend", TRENDS),
        more = t.items("more", MAX_MORE, "{ value, label }", SMALL).map { m ->
            WidgetSpec.Small(
                m.need("value", MAX_SHORT, "the smaller value, as text or a number"),
                m.text("label", MAX_SHORT)
            )
        },
        progress = t.number("progress", if (top > 1.0) "a number from 0 to 2" else "a number from 0 to 1")
            ?.coerceIn(0.0, top)?.toFloat(),
        moving = t.flag("moving"),
        points = statPoints(t),
        scene = t.text("scene", StatScenes.MAX_NAME)?.let { if (t.stored) it else it.lowercase() }?.also { name ->
            StatScenes.problem(name)?.let { t.fail("scene $it") }
        },
        target = target,
    )

    /**
     * A stat's `points`: its recent numbers, the oldest first, as a chart's. The last [MAX_POINTS]
     * are kept. Empty when it is left out.
     */
    private fun statPoints(t: Table): List<Float> {
        val all = t.list("points", "numbers") ?: return emptyList()
        return all.takeLast(MAX_POINTS).map(t::point)
    }

    /**
     * A list's rows: its first [keep]. A row's `image` is a picture's link, as an `image` card's is
     * ([Table.picture]), but it may be left out. The list's `avatars` makes the pictures round. A
     * row's `app` is a package name as Android writes it ([ScriptMeta.PACKAGE]), [MAX_PACKAGE] at
     * most: anything else is an error, never a cut. Its `emptyDetail` is a smaller line under `empty`,
     * as long ([MAX_LABEL]).
     */
    private fun rows(t: Table, base: WidgetBase, keep: Int): WidgetSpec.Rows {
        if (!t.has("items")) t.fail("items is needed: a list of rows, each { ${ROW.joinToString()} }")
        return WidgetSpec.Rows(
            base,
            items = t.items("items", keep, "{ ${ROW.joinToString()} }", ROW).map { r ->
                WidgetSpec.Row(
                    // A row's texts keep their tags, drawn as chips, and stay as written: they are what the list
                    // holds (a text, a file's name, a word), not labels.
                    title = r.need("title", MAX_ROW_TITLE, "the row's text", styled = true, tags = true),
                    detail = r.text("detail", MAX_DETAIL, styled = true, tags = true),
                    trailing = r.text("trailing", MAX_SHORT, styled = true, tags = true),
                    icon = r.icon(),
                    color = r.color(),
                    tap = r.tap(),
                    done = r.flagOrNull("done"),
                    range = r.table("range", "{ ${RANGE.joinToString()} }", RANGE)?.let(::range),
                    image = r.pictureOrNull("image"),
                    menu = r.menu(),
                    app = r.text("app", MAX_PACKAGE)?.also {
                        if (!ScriptMeta.PACKAGE.matches(it)) r.fail("app \"$it\" is no package name: words of letters, digits and _ joined by dots, such as com.example.chat")
                    },
                )
            },
            empty = t.label("empty", MAX_LABEL),
            lead = t.table("lead", "{ value, unit, label }", LEAD)?.let { l ->
                WidgetSpec.Lead(
                    value = l.need("value", MAX_SHORT, "the big value, as text or a number"),
                    unit = l.text("unit", MAX_UNIT),
                    label = l.label("label", MAX_LABEL),
                )
            },
            avatars = t.flag("avatars"),
            emptyDetail = t.label("emptyDetail", MAX_LABEL),
        )
    }

    /**
     * A row's range: from `low` to `high`, both needed, and `value`, a number between them that the
     * bar marks. A low above the high is an error. A value outside the range is held at its nearer end.
     */
    private fun range(r: Table): WidgetSpec.Range {
        val low =
            r.number("low", "a number") ?: r.fail("low is needed: the lowest number of the range")
        val high = r.number("high", "a number")
            ?: r.fail("high is needed: the highest number of the range")
        if (low > high) r.fail("low must not be above high")
        return WidgetSpec.Range(
            float(low),
            float(high),
            r.number("value", "a number")?.coerceIn(low, high)?.let(::float)
        )
    }

    /**
     * The number of items in the list [key], which must have [min] to [max]. More is an error, not a cut:
     * a button that silently went missing would be a tap the user can't make. [things] names the
     * items ("buttons"), and [shape] shows one.
     */
    private fun count(t: Table, key: String, max: Int, things: String, shape: String, min: Int = 1) {
        val all = t.list(key, shape) ?: t.fail("$key is needed: a list of $things, each $shape")
        if (all.isEmpty()) t.fail("$key is empty: give $min to $max $things")
        if (all.size < min) t.fail("$key has ${all.size} ${things.removeSuffix("s")}: give $min at least")
        if (all.size > max) t.fail("$key has ${all.size} $things: give $max at most")
    }

    /** 1 to [MAX_BUTTONS] buttons. Each has a label and a tap. */
    private fun buttons(t: Table, base: WidgetBase): WidgetSpec.Buttons {
        val shape = "{ ${BUTTON.joinToString()} }"
        count(t, "items", MAX_BUTTONS, "buttons", shape)
        return WidgetSpec.Buttons(
            base,
            items = t.items("items", MAX_BUTTONS, shape, BUTTON).map { b ->
                WidgetSpec.Button(
                    label = StyledText.capitalized(b.need("label", MAX_SHORT, "the button's text")),
                    tap = b.tap()
                        ?: b.fail("tap is needed: what the button does, { args } or { url }"),
                    icon = b.icon(),
                    color = b.color(),
                    value = b.text("value", MAX_ITEM_VALUE),
                )
            },
        )
    }

    /**
     * 1 to [MAX_TOGGLES] switches. Each has a label, its state (`on`) and a tap that runs the script
     * again: Kolahal never guesses the new state, the script reports it. Without `staleAfter`, the
     * content is old after [TOGGLES_STALE] seconds.
     */
    private fun toggles(t: Table, base: WidgetBase): WidgetSpec.Toggles {
        val shape = "{ ${TOGGLE.joinToString()} }"
        count(t, "items", MAX_TOGGLES, "switches", shape)
        return WidgetSpec.Toggles(
            if (t.stored) base else base.copy(staleAfter = base.staleAfter ?: TOGGLES_STALE),
            items = t.items("items", MAX_TOGGLES, shape, TOGGLE).map { s ->
                val label = StyledText.capitalized(s.need("label", MAX_SHORT, "the switch's text"))
                val on = s.flagOrNull("on") ?: s.fail("on is needed: true or false, the state now")
                val tap = s.tap() ?: s.fail("tap is needed: { args }, the arguments that switch it")
                if (tap.args == null) s.fail("tap must be { args }, not { url }: a switch runs this plugin again")
                if (tap.form != null) s.fail("tap takes no form on a switch: a switch runs this plugin at once")
                WidgetSpec.Toggle(label, on, tap, icon = s.icon(), value = s.text("value", MAX_ITEM_VALUE))
            },
        )
    }

    /** The time in up to [MAX_ZONES] places. The script gives the places once, and Kolahal ticks. */
    private fun clock(t: Table, base: WidgetBase): WidgetSpec.Clock {
        val shape = "{ ${ZONE.joinToString()} }"
        val zones = t.items("zones", MAX_ZONES, shape, ZONE)
            .map { z -> WidgetSpec.Zone(zone = z.zone("zone"), label = z.text("label", MAX_SHORT)) }
        if (zones.isEmpty()) t.fail("zones is needed: a list of places, each $shape")
        return WidgetSpec.Clock(base, zones, seconds = t.flag("seconds"))
    }

    /** Events by day. The first [MAX_EVENTS] are kept. Kolahal writes the times and drops events that have ended. */
    private fun agenda(t: Table, base: WidgetBase): WidgetSpec.Agenda {
        val shape = "{ ${EVENT.joinToString()} }"
        if (!t.has("events")) t.fail("events is needed: a list of events, each $shape")
        return WidgetSpec.Agenda(
            base,
            events = t.items("events", MAX_EVENTS, shape, EVENT).map { e ->
                val title = e.need("title", MAX_ROW_TITLE, "the event's name")
                val starts = e.time("starts")
                    ?: e.fail("starts is needed: when it starts, as a time in seconds (os.time() in Lua, Date.now() / 1000 in JavaScript)")
                val ends = e.time("ends")
                if (ends != null && ends < starts) e.failOnShow("ends must not be before starts")
                WidgetSpec.Event(
                    title,
                    starts,
                    ends,
                    allDay = e.flag("allDay"),
                    where = e.text("where", MAX_LABEL),
                    color = e.color(),
                    tap = e.tap(),
                    menu = e.menu(),
                )
            },
            days = t.number("days", "a number of days, from $MIN_DAYS to $MAX_DAYS")?.toInt()
                ?.coerceIn(MIN_DAYS, MAX_DAYS) ?: DEFAULT_DAYS,
            empty = t.label("empty", MAX_LABEL),
        )
    }

    /**
     * A ring or one bar (`value` out of `max`), up to [MAX_BARS] bars or rings (`items`), or
     * `stages`. One of the three is needed. A value is held between 0 and its max.
     * - `style = "gauge"`: an arc from `min` to `max`, with up to [MAX_GAUGE_ZONES] `zones`, each
     *   `{ from, color }`. Zones go up: each starts above the one before. The value is held between
     *   `min` and `max`. Only a gauge takes `min`, `unit` and `zones`.
     * - `style = "rings"`: the bars of `items` as rings, so it needs them. Only rings take an item's
     *   `unit` and `moving`. `ring` takes no items: one letter from `rings`, it would draw bars.
     * - `stages`: 2 to [MAX_STAGES] names, and `stage`, the one it is at (1 to their number). `value`
     *   of `max` is then how far along the way to the next one. They take no `items` and no `style`.
     *   More names is an error, not a cut: the last stage is the goal.
     * A field that only another style draws is an error, so it doesn't pass unseen.
     */
    private fun progress(t: Table, base: WidgetBase): WidgetSpec.Progress {
        val max = t.above0("max")
        val bars = t.items("items", MAX_BARS, "{ ${BAR.joinToString()} }", BAR).map { b ->
            Triple(
                b,
                b.number("value", "a number")
                    ?: b.fail("value is needed: how far along this bar is"),
                b.above0("max")
            )
        }
        t.list("stages", "texts")?.let { if (it.size > MAX_STAGES) t.failOnShow("stages has ${it.size} names: give $MAX_STAGES at most") }
        val stages = t.texts("stages", MAX_STAGES, MAX_SHORT).map(StyledText::capitalized)
        val style = t.choice("style", PROGRESS_STYLES)
        val gauge = style == "gauge"
        if (t.has("stages")) {
            // The stored form takes an empty list as no stages.
            if (stages.size == 1) t.fail(STAGES_NEED)
            if (stages.isEmpty()) t.failOnShow(STAGES_NEED)
            if (bars.isNotEmpty()) t.failOnShow("give items or stages, not both")
            if (style != null) t.failOnShow("style goes with value or items, not with stages")
        }
        if (!t.has("value") && bars.isEmpty() && stages.isEmpty()) t.failOnShow("value, items or stages is needed: a value from 0 to max, up to $MAX_BARS bars or rings, or 2 to $MAX_STAGES stages with stage")
        if (style == "rings" && bars.isEmpty()) t.failOnShow("style 'rings' needs items: up to $MAX_BARS rings, each { ${BAR.joinToString()} }")
        if (gauge && bars.isNotEmpty()) t.failOnShow("style 'gauge' goes with value, not with items")
        if (style == "ring" && bars.isNotEmpty()) t.failOnShow("style 'ring' goes with value, not with items: 'rings' draws items as rings")
        if (style != "rings") bars.forEach { (b) ->
            if (b.has("unit")) b.failOnShow("unit goes with style 'rings'")
            if (b.has("moving")) b.failOnShow("moving goes with style 'rings'")
        }
        // Bars are on one scale: the widget's max, or else the largest value among them. A bar stored
        // without its own max had 1.
        val scale = if (t.stored) 1.0 else max ?: bars.maxOfOrNull { it.second }?.takeIf { it > 0 } ?: 1.0
        val top = max ?: 1.0
        val low = t.number("min", "a number")?.also {
            if (!gauge) t.failOnShow("min goes with style 'gauge'")
            // As floats, as they are kept: two numbers that are one float would make a scale of no length.
            if (float(it) >= float(top)) t.fail("min must be below max")
        } ?: 0.0
        if (t.has("unit") && !gauge) t.failOnShow("unit goes with style 'gauge'")
        if (t.has("details") && stages.isEmpty()) t.failOnShow("details go with stages: a line under each stage's name")
        // A line under each stage's name, as many as the stages at most: the first ones are kept.
        val details = t.texts("details", stages.size, MAX_STAGE_DETAIL).map(StyledText::capitalized)
        // The stored form needs the value. It keeps values as they were stored: `widget.show` held them to their scale.
        val value = t.number("value", "a number") ?: if (t.stored) t.fail("value is needed") else 0.0
        return WidgetSpec.Progress(
            base,
            value = float(if (t.stored) value else value.coerceIn(low, top)),
            max = float(top),
            text = t.text("text", MAX_SHORT),
            label = t.label("label", MAX_LABEL),
            style = style,
            items = bars.map { (b, value, own) ->
                val barTop = own ?: scale
                WidgetSpec.Bar(
                    b.label("label", MAX_BAR_LABEL),
                    float(if (t.stored) value else value.coerceIn(0.0, barTop)),
                    float(barTop),
                    b.text("text", MAX_SHORT),
                    b.color(),
                    b.text("unit", MAX_UNIT),
                    b.flag("moving"),
                )
            },
            moving = t.flag("moving"),
            min = float(low),
            unit = t.text("unit", MAX_UNIT),
            zones = zones(t, gauge, low, top),
            stages = stages,
            stage = stage(t, stages.size),
            details = details,
        )
    }

    private const val STAGES_NEED = "stages needs 2 names at least, the first stage first"

    /**
     * A gauge's zones, each `{ from, color }`, both needed. Each starts above the one before; a
     * start outside the scale is held at its nearer end. Only a gauge takes them.
     */
    private fun zones(t: Table, gauge: Boolean, low: Double, top: Double): List<WidgetSpec.GaugeZone> {
        if (!t.has("zones")) return emptyList()
        if (!gauge) t.failOnShow("zones go with style 'gauge'")
        return zoneList(t) { from -> if (t.stored) from else from.coerceIn(low, top) }
    }

    /**
     * The `zones` of [t], each `{ from, color }`, both needed, the color a role. Each starts above
     * the one before. [place] is where a start is kept: a gauge holds it on its scale.
     */
    private fun zoneList(t: Table, place: (Double) -> Double): List<WidgetSpec.GaugeZone> {
        var before: Double? = null
        return t.items("zones", MAX_GAUGE_ZONES, "{ ${GAUGE_ZONE.joinToString()} }", GAUGE_ZONE).map { z ->
            val from = z.number("from", "a number")
                ?: z.fail("from is needed: the number where this zone starts")
            before?.let { if (from <= it) z.failOnShow("from must be above ${shown(it)}, where the zone before starts") }
            before = from
            val color = z.color()
                ?: z.fail("color is needed: the zone's role, such as good, warn or bad")
            WidgetSpec.GaugeZone(float(place(from)), color)
        }
    }

    /**
     * A chart's `zones`, as a gauge's but on no fixed scale: a start is kept as given. Dots and bars
     * of one series take them; with a line or series they are an error.
     */
    private fun chartZones(t: Table, style: String, series: Boolean): List<WidgetSpec.GaugeZone> {
        if (!t.has("zones")) return emptyList()
        if (style == "line") t.failOnShow("zones go with style 'bars' or 'dots'")
        if (series) t.failOnShow("zones go with points, not with series")
        return zoneList(t) { it }
    }

    /** A chart's `last`: the day of the last dot, "YYYY-MM-DD", a real day. Only dots take it. */
    private fun lastDay(t: Table, style: String): String? {
        val given = t.text("last", MAX_DAY_TEXT) ?: return null
        if (style != "dots") t.failOnShow("last goes with style 'dots'")
        if (!ISO_DAY.matches(given) || runCatching { LocalDate.parse(given) }.isFailure) {
            t.fail("last must be a day as YYYY-MM-DD, such as 2026-11-30, not ${shown(given)}")
        }
        return given
    }

    /** The words of a tap's `page`: the page that shows after the tap ([WidgetFields.TAP]). */
    private val TAP_PAGES = WidgetFields.TAP.first { it.name == "page" }.choices

    /**
     * A plugin page's button ([PageParser]), [raw] as the plugin gave it, or its previous, next or a
     * view, whose fields ([known]) have no `url`. An error starts with "page: " and then [at]
     * ("button 2: "). [text] masks secrets and [link] checks a link, as `widget.show`'s do.
     */
    internal fun pageButton(
        raw: Map<*, *>,
        at: String,
        known: List<String>,
        text: (String) -> String,
        link: (String) -> String = { it },
    ): WidgetSpec.Button =
        Table(raw, at, "no field", known, text, link, prefix = "page: ").pageButton(links = "url" in known)

    /**
     * A plugin page's `refresh` ([PageParser]): `{ args }`, read as a button's args are; they may be
     * empty. An error starts with "page: " and then [at] ("refresh: ").
     */
    internal fun pageArgs(raw: Map<*, *>, at: String, text: (String) -> String): String =
        Table(raw, at, "no field", listOf("args"), text, { it }, prefix = "page: ").pageArgs()

    /** A day as `last` gives it. */
    private val ISO_DAY = Regex("\\d{4}-\\d{2}-\\d{2}")

    /** The longest `last` read: a day is 10 characters, so a longer text is cut and then refused. */
    private const val MAX_DAY_TEXT = 40

    /**
     * The stage it is at, from 1 to [count]: needed with stages, and refused without them. The stored
     * form reads it only with stages, and takes a fraction as the whole stage under it.
     */
    private fun stage(t: Table, count: Int): Int {
        if (t.stored && count == 0) return 0
        val given = t.number("stage", "a whole number")
        if (count == 0) {
            if (given != null) t.fail("stage goes with stages: the names of the stages")
            return 0
        }
        val at = given ?: t.fail("stage is needed: the one it is at, from 1 to $count")
        if (t.stored) return at.toInt().takeIf { it in 1..count } ?: t.fail("stage must be from 1 to $count")
        if (at != kotlin.math.floor(at) || at < 1 || at > count) t.fail("stage must be a whole number from 1 to $count, not ${shown(at)}")
        return at.toInt()
    }

    /**
     * Numbers over time. The last [MAX_POINTS] points are kept: the newest.
     * - `marks`: its first [MAX_MARKS], each `{ at, label }`. `at` is the point's place in `points`
     *   as given, from 1; a mark on a point the cut dropped is left out, and the others are moved to
     *   their place among the points kept.
     * - `goal`: `{ value, label }`, a level the scale takes in.
     * Dots draw neither (they have no height scale), but they are taken all the same.
     * - `series`: in place of `points`, [MIN_SERIES] to [MAX_SERIES] `{ points, label, color }`, each
     *   cut to its last [MAX_POINTS]. The label is needed: the legend names each. The chart's points
     *   are then the first series' points, and a mark's `at` counts them. Dots take no series: a dot
     *   a day holds one number.
     * - `zones`: up to [MAX_GAUGE_ZONES] `{ from, color }`, as a gauge's, for dots and bars of one
     *   series: each point in its zone's role ([chartZones]).
     * - `last`: dots only, the day of the last dot ([lastDay]).
     * - `empty`: up to [MAX_LABEL], the words the card shows in the plot's place while it has
     *   nothing to draw, as a list's `empty`.
     * - `highlight`: bars only, false where the last one isn't the news ([barHighlight]).
     * - `labels`: two, or one for each point ([chartLabels]). `texts`: a point's value in words, one
     *   for each point, or with series one for each point of its own series ([pointTexts]).
     */
    private fun chart(t: Table, base: WidgetBase): WidgetSpec.Chart {
        val style = t.choice("style", CHART_STYLES) ?: "line"
        val series = chartSeries(t, style)
        val all = series?.first()?.first
            ?: t.list("points", "numbers")
            ?: t.fail("points is needed: a list of numbers, the oldest first")
        val points = series?.first()?.second?.points ?: chartPoints(t, all)
        val min = t.number("min", "a number")?.let(::float)
        val max = t.number("max", "a number")?.let(::float)
        if (min != null && max != null && min >= max) t.failOnShow("min must be below max")
        // A stored mark counts the points kept: `widget.show` moved it past the cut.
        val given = if (t.stored) points.size else all.size
        val dropped = given - points.size
        val marks = t.items("marks", MAX_MARKS, "{ ${MARK.joinToString()} }", MARK).mapNotNull { m ->
            val at = m.number("at", "a whole number")
                ?: m.fail("at is needed: the point's place in points, from 1")
            if (given == 0) m.fail("at has no point to mark: points is empty")
            if (at != kotlin.math.floor(at) || at < 1 || at > given) m.fail("at must be a whole number from 1 to $given, not ${shown(at)}")
            val label = m.label("label", MAX_MARK_LABEL)
            (at.toInt() - dropped).takeIf { it >= 1 }?.let { WidgetSpec.ChartMark(it, label) }
        }
        val goal = t.table("goal", "{ ${GOAL.joinToString()} }", GOAL)?.let { g ->
            val value = g.number("value", "a number")
                ?: g.fail("value is needed: the level to reach or to stay under")
            WidgetSpec.ChartGoal(float(value), g.label("label", MAX_GOAL_LABEL))
        }
        return WidgetSpec.Chart(
            base,
            points = points,
            style = style,
            min = min,
            max = max,
            value = t.text("value", MAX_VALUE),
            label = t.label("label", MAX_LABEL),
            labels = chartLabels(t, given = series?.maxOf { it.first.size } ?: all.size, kept = series?.maxOf { it.second.points.size } ?: points.size),
            summary = t.text("summary", MAX_SUMMARY),
            marks = marks,
            goal = goal,
            series = series?.map { it.second }.orEmpty(),
            zones = chartZones(t, style, series != null),
            last = lastDay(t, style),
            texts = if (series == null) pointTexts(t, all.size) else noTexts(t),
            empty = t.label("empty", MAX_LABEL),
            highlight = barHighlight(t, style),
        )
    }

    /** A chart's `highlight`: whether its last bar stands out, true without it. Only bars take it. */
    private fun barHighlight(t: Table, style: String): Boolean {
        val given = t.flagOrNull("highlight") ?: return true
        if (style != "bars") t.failOnShow("highlight goes with style 'bars'")
        return given
    }

    /** The last [MAX_POINTS] of [all], a chart's or a series' `points` as given, each a finite number. */
    private fun chartPoints(t: Table, all: List<Any?>): List<Float> = all.takeLast(MAX_POINTS).map(t::point)

    /**
     * A chart's `labels`, each up to [MAX_POINT_LABEL], starting with a capital.
     * - One for each of the [given] points of its longest series (of its points, without series):
     *   a name for each point, cut with the points to the last [MAX_POINTS].
     * - Any other number: the first two, under the first and the last point. A longer list keeps
     *   its first two, as it always did.
     * A stored chart has one for each of its [kept] points, or two.
     */
    private fun chartLabels(t: Table, given: Int, kept: Int): List<String> {
        val raw = t.list("labels", "texts") ?: return emptyList()
        val each = raw.size == (if (t.stored) kept else given)
        return t.textsOf("labels", if (each) raw.takeLast(MAX_POINTS) else raw.take(2), MAX_POINT_LABEL)
            .map(StyledText::capitalized)
    }

    /**
     * The `texts` of a chart's points or of one series' ([t]): each point's value in words, as
     * written, up to [MAX_POINT_LABEL] each. One for each of its [given] points as given, cut with them
     * to the last [MAX_POINTS]; another number is an error, as the words would belong to other
     * points. A stored one is read as it was written.
     */
    private fun pointTexts(t: Table, given: Int): List<String> {
        val raw = t.list("texts", "texts") ?: return emptyList()
        if (!t.stored && raw.size != given) t.fail("texts must have one text for each point: $given, not ${raw.size}")
        return t.textsOf("texts", raw.takeLast(MAX_POINTS), MAX_POINT_LABEL)
    }

    /** A chart with series has no `texts` of its own: each series has its own, beside its points. */
    private fun noTexts(t: Table): List<String> {
        if (t.has("texts")) t.failOnShow("texts go in each series, beside its points")
        return emptyList()
    }

    /**
     * A chart's `series`, each with its points as given (for the marks, which count the first one's)
     * and as kept. Null when it has none.
     */
    private fun chartSeries(t: Table, style: String): List<Pair<List<Any?>, WidgetSpec.ChartSeries>>? {
        val shape = "{ ${SERIES.joinToString()} }"
        val what = "$MIN_SERIES or $MAX_SERIES $shape"
        val raw = t.list("series", what) ?: return null
        if (t.has("points")) t.fail("give points or series, not both")
        if (raw.size !in MIN_SERIES..MAX_SERIES) t.fail("series must be a list of $what; this one has ${raw.size}")
        if (style == "dots") t.fail("style dots can't draw series: a dot a day holds one number")
        return t.items("series", MAX_SERIES, shape, SERIES).map { s ->
            val all = s.list("points", "numbers")
                ?: s.fail("points is needed: a list of numbers, the oldest first")
            val label = s.label("label", MAX_SERIES_LABEL)
                ?: s.fail("label is needed: a chart's series needs a label for the legend")
            all to WidgetSpec.ChartSeries(chartPoints(s, all), label, s.color(), pointTexts(s, all.size))
        }
    }

    /**
     * The time to a moment, or with `since` in place of `to`, the time since one: `from`, `reached` and
     * the styles that draw the days left go with `to` alone. The script gives the moment once, and
     * Kolahal counts.
     */
    private fun countdown(t: Table, base: WidgetBase): WidgetSpec.Countdown {
        val style = t.choice("style", COUNTDOWN_STYLES)
        val label = t.label("label", MAX_LABEL)
        t.time("since")?.let { since ->
            listOf("to", "from", "reached").firstOrNull(t::has)?.let { t.fail("$it goes with a countdown to a moment, not with since") }
            if (style != null && style !in SINCE_STYLES) t.fail("style must be ${wordsOf(SINCE_STYLES)} with since, not '$style'")
            return WidgetSpec.Countdown(base, to = since, label = label, style = style, up = true)
        }
        val to = t.time("to")
            ?: t.fail("to is needed: the moment, as a time in seconds (os.time() in Lua, Date.now() / 1000 in JavaScript); or since, to count up from one")
        val from = t.time("from")
        if (from != null && from >= to) t.failOnShow("from must be before to")
        return WidgetSpec.Countdown(base, to = to, from = from, label = label, style = style, reached = t.label("reached", MAX_LABEL))
    }

    /**
     * One table of a description, with its fields read by type.
     * - [at] says where it is, in front of an error: nothing for the description itself,
     *   "item 2 of items: " for a row.
     * - [known] are its field names. Any other name is an error.
     * - [stored]: the table is the stored form's ([WidgetJson]), which `widget.show` wrote. Each reader
     *   then takes a field as it was written and refuses what `widget.show` never writes: a text is
     *   not cleaned, cut or trimmed but refused for a number, a style mark in a plain field, or
     *   more than [WidgetJson.MAX_TEXT] units; a word must be one of its words as it is; a list must
     *   be a list; a number must be finite as the card's float. Unknown names are skipped, for a
     *   later version's. The rules `widget.show` added later are not held again ([failOnShow]).
     * - [prefix] starts every error: "widget: ", or "ctx.actions: " for a log line's button's form.
     */
    private class Table(
        raw: Map<*, *>,
        private val at: String,
        noField: String,
        known: List<String>,
        private val clean: (String) -> String,
        private val link: (String) -> String,
        val stored: Boolean = false,
        private val prefix: String = "widget: ",
        /** Called for a picture's link after [link] ([parse]). */
        private val pictureLink: (String) -> String = { it },
    ) {
        private val values: Map<String, Any?> =
            raw.entries.associate { (k, v) -> k.toString() to v }

        init {
            // A name with no value is still checked: `color = nil` in JavaScript's form is a typo too.
            val unknown = if (stored) emptyList() else values.keys.filter { it !in known }
            if (unknown.isNotEmpty()) fail("$noField ${unknown.joinToString { "'${it.takeWhole(MAX_SHORT)}'" }}; use ${known.joinToString()}")
        }

        fun fail(message: String): Nothing = throw IllegalArgumentException("$prefix$at$message")

        /**
         * Fails as [fail] does for a script's description. The stored form passes: what an older
         * version stored, before the rule came, reads back as it did.
         */
        fun failOnShow(message: String) {
            if (!stored) fail(message)
        }

        fun has(key: String) = values[key] != null

        /** The table [v] as a table of its own, [where] in this one, with the fields [known]. */
        private fun nested(v: Map<*, *>, where: String, known: List<String>) =
            Table(v, where, "no field", known, clean, link, stored, prefix, pictureLink)

        /**
         * A text field, or null when it is left out or empty. A number becomes text. Styles go
         * first, then secrets ([clean]), and the cut comes last, so a cut never splits either.
         * - With [lines] the text keeps its line breaks; without, they become spaces.
         * - With [styled] the text keeps the styles a card draws ([styledClean]). The
         *   limit [max] then counts what shows, not the marks.
         * - With [tags] too, it keeps its tags (`fmt.tag`): a list row's texts draw them as chips.
         * In the stored form an empty text is kept.
         */
        fun text(key: String, max: Int, lines: Boolean = false, styled: Boolean = false, tags: Boolean = false): String? =
            textOrEmpty(key, max, lines, styled, tags)?.takeIf { stored || it.isNotEmpty() }

        /**
         * A text that stands on its own on the card: a label, a caption, a line under a side's name. It starts
         * with a capital, as all of Kolahal's text does ([StyledText.capitalized]), whatever the script wrote.
         */
        fun label(key: String, max: Int, styled: Boolean = false): String? =
            text(key, max, styled = styled)?.let(StyledText::capitalized)

        /**
         * The `icon` field: a name from [WidgetIcons] ("sun"), or a text cut to [MAX_ICON]
         * characters as they are seen (an emoji or a letter), within [MAX_ICON_UNITS]. An emoji made
         * of several is kept whole or left out, and the cut adds no "…". A lower-case word over 4
         * letters that is no name is an error: most likely a typo, such as "sunn".
         */
        fun icon(): String? {
            val given = text("icon", WidgetIcons.maxName(MAX_ICON_NAME)) ?: return null
            if (stored || WidgetIcons.isName(given)) return given
            if (WidgetIcons.looksLikeName(given)) fail("icon \"$given\" is no icon name: the scripting guide lists them, or give an emoji")
            return given.takeSeen(MAX_ICON, MAX_ICON_UNITS).ifEmpty { null }
        }

        /** A text field that must be there. [what] says what it is for, in the error. It may be empty. */
        fun need(
            key: String,
            max: Int,
            what: String,
            lines: Boolean = false,
            styled: Boolean = false,
            tags: Boolean = false,
        ): String =
            textOrEmpty(key, max, lines, styled, tags) ?: fail("$key is needed: $what")

        private fun textOrEmpty(key: String, max: Int, lines: Boolean, styled: Boolean, tags: Boolean = false): String? =
            values[key]?.let { textOf(key, it, max, lines, styled, tags) }

        /** [v] as the text of [key]. [key] is named in the error. */
        private fun textOf(
            key: String,
            v: Any?,
            max: Int,
            lines: Boolean = false,
            styled: Boolean = false,
            tags: Boolean = false,
        ): String {
            if (stored) return storedText(key, v, styled, tags)
            val given = when (v) {
                is String -> v
                is Number -> numberText(v)
                else -> fail("$key must be text, not ${shown(v)}")
            }
            val cleaned = (if (styled) styledClean(given, tags) else clean(StyledText.plain(given)))
                .let {
                    if (lines) it.replace("\r\n", "\n").trim() else it.replace(BREAKS, " ").trim()
                }
            // The trim does not reach blanks inside a styled piece. A text that shows nothing but
            // blanks is an empty text all the same, as a plain one is: a field that can be left out is left out.
            if (styled && StyledText.has(cleaned) && StyledText.plain(cleaned).isBlank()) return ""
            // For a plain text this is the cut it always was. For a styled one it also closes every style.
            return StyledText.take(cleaned, max, tags = styled && tags)
        }

        /**
         * [v] as a stored text of [key]: as it was written. A styled one passes through
         * [StyledText.inline] again, so only the styles a card draws come out, never a link or a
         * table, and a tag only with [tags] (a list row's texts); what `widget.show` wrote is in that
         * form already. A plain one with a style mark was not written by `widget.show`, and is refused.
         */
        private fun storedText(key: String, v: Any?, styled: Boolean, tags: Boolean): String = when {
            v !is String -> fail("$key must be text, not ${shown(v)}")
            v.length > WidgetJson.MAX_TEXT -> fail("$key is over ${WidgetJson.MAX_TEXT} units")
            styled -> StyledText.inline(v, tags = tags)
            StyledText.hasMarker(v) -> fail("$key has a style mark")
            else -> v
        }

        /**
         * [given] with the styles a card draws ([StyledText.inline]), its tags with [tags], and its
         * secrets masked.
         * - The mask ([clean]) runs on the styled text. It looks for a secret as it is written, so
         *   it does not find one that has a style mark in its middle.
         * - So the mask runs again on the plain form, which is what the card shows. If it finds a
         *   secret there, the styles are dropped: the text is kept plain, and masked.
         */
        private fun styledClean(given: String, tags: Boolean): String {
            if (!StyledText.has(given)) return clean(given)
            // A line break is "\n" before the styles are read: a style that ends a line would hide the "\r" of "\r\n".
            val masked = StyledText.inline(clean(StyledText.inline(given.replace("\r\n", "\n"), tags = tags)), tags = tags)
            val shown = StyledText.plain(masked)
            val again = clean(shown)
            return if (again == shown) masked else again
        }

        /** [v] as a list, or null. A script's empty Lua table is an empty list; the stored form has only lists. */
        private fun asList(v: Any): List<*>? = if (stored) v as? List<*> else Json.listOrNull(v)

        /** A list of plain values, whole. Null when it is left out. [what] names its items, in the error. */
        fun list(key: String, what: String): List<Any?>? {
            val v = values[key] ?: return null
            return asList(v) ?: fail("$key must be a list of $what, not ${shown(v)}")
        }

        /** A list of texts: its first [keep], each cut at [max]. An empty text stays, so the others keep their places. */
        fun texts(key: String, keep: Int, max: Int): List<String> =
            list(key, "texts").orEmpty().take(keep).map { textOf(key, it, max) }

        /**
         * A table's row [row], the [at]th of `rows`: its first [keep] cells, each a text or a number on
         * one line, with the styles a card draws, cut at [max]. Nothing is an empty cell, which keeps
         * its place, as an empty text does.
         */
        fun cells(row: Any?, at: Int, keep: Int, max: Int): List<String> {
            val cells = row?.let { if (stored) it as? List<*> else Json.rowOrNull(it, keep) } ?: fail("rows must be a list of rows, each a list of cells; row $at is ${shown(row)}")
            return cells.take(keep).mapIndexed { i, cell ->
                if (cell == null) "" else textOf("cell ${i + 1} of row $at", cell, max, styled = true)
            }
        }

        /**
         * The last [keep] lines of [items], taken from the list [key], for a terminal: each cut at [max],
         * with the styles a card draws.
         * - A text with line breaks is several lines. One at its end only ends its last line.
         * - The blanks a line starts with stay, as output is lined up with them; those at its end go. An
         *   empty line stays. A tab is four blanks.
         */
        fun linesOf(key: String, items: List<Any?>, keep: Int, max: Int): List<String> {
            // Each item is one line at least, so the items before the last [keep] can't show.
            val last = items.takeLast(keep)
            if (stored) return last.map { textOf(key, it, max, styled = true) }
            return last.flatMap { item ->
                val given = when (item) {
                    is String -> item
                    is Number -> numberText(item)
                    else -> fail("$key must be a list of texts; one of them is ${shown(item)}")
                }
                // Masked whole, before it is split: a secret may have a line break in it.
                val text = styledClean(given, tags = false).replace("\r\n", "\n").replace('\r', '\n').replace("\t", "    ")
                StyledText.lines(text.removeSuffix("\n")).map { StyledText.take(lineOf(it.spans), max) }
            }.takeLast(keep)
        }

        /** [spans] as text with their styles, without the blanks at the end. */
        private fun lineOf(spans: List<StyledText.Span>): String {
            val kept = spans.dropLastWhile { it.text.isBlank() }
            return kept.mapIndexed { i, span ->
                val words = if (i == kept.lastIndex) span.text.trimEnd() else span.text
                val styled = span.styles.fold(words) { s, style -> StyledText.wrap(style, s) }
                span.color?.let { StyledText.color(it, styled) } ?: styled
            }.joinToString("")
        }

        /**
         * Whether [key]'s text has a secret in it, which [clean] masks. For a text that is of no use
         * masked: a code's value.
         */
        fun masks(key: String): Boolean {
            val given = values[key] as? String ?: return false
            return !stored && StyledText.plain(given).let { clean(it) != it }
        }

        /**
         * A place in a list, a whole number from 1: a table's `mark`, a choice's `selected`. [what] says
         * what is there. Null for one past [last]: nothing is there.
         */
        fun place(key: String, what: String, last: Int = Int.MAX_VALUE): Int? {
            val n = number(key, "a whole number from 1, $what") ?: return null
            if (n != kotlin.math.floor(n) || n < 1) fail("$key must be a whole number from 1, $what, not ${shown(n)}")
            return n.toInt().takeIf { it <= last }
        }

        /** [items], taken from the list [key], each as a text cut at [max]. An empty text stays, so the others keep their places. */
        fun textsOf(key: String, items: List<Any?>, max: Int): List<String> = items.map { textOf(key, it, max) }

        /** A finite number. One stored must be finite as the float a card holds, and is read as that float. */
        fun number(key: String, what: String): Double? {
            val v = values[key] ?: return null
            return (v as? Number)?.let { n ->
                if (stored) n.toFloat().takeIf { it.isFinite() }?.toDouble() else n.toDouble().takeIf { it.isFinite() }
            } ?: fail("$key must be $what, not ${shown(v)}")
        }

        /** One of a chart's or a stat's `points`. */
        fun point(p: Any?): Float {
            val n = (p as? Number)?.let { if (stored) it.toFloat().takeIf { f -> f.isFinite() } else it.toDouble().takeIf { d -> d.isFinite() }?.let(::float) }
            return n ?: fail("points must be a list of numbers; one of them is ${shown(p)}")
        }

        /** A number that must be above 0: the top of a scale. */
        fun above0(key: String): Double? = number(
            key,
            "a number above 0"
        )?.also { if (it <= 0) fail("$key must be a number above 0, not ${shown(it)}") }

        /**
         * A moment, in seconds since 1970. A fraction is dropped: JavaScript's `Date.now() / 1000` has one.
         * A number as large as milliseconds is an error that says to divide it. A stored one is cut
         * toward 0, as it always was read.
         */
        fun time(key: String): Long? {
            if (stored) {
                val v = values[key] ?: return null
                return (v as? Number)?.toDouble()?.takeIf { it.isFinite() && it >= -MAX_TIME && it <= MAX_TIME }?.toLong()
                    ?: fail("$key must be a time in seconds, not ${shown(v)}")
            }
            val s = number(key, "a time in seconds") ?: return null
            if (s > MAX_TIME || s < -MAX_TIME) fail("$key must be a time in seconds, not in milliseconds: divide it by 1000")
            return kotlin.math.floor(s).toLong()
        }

        /** A number of seconds, held between [min] and [max]. Zero or less counts as left out; stored, it is [min]. */
        fun seconds(key: String, min: Int, max: Int): Int? {
            val s = number(key, "a number of seconds") ?: return null
            if (stored) return s.toInt().coerceIn(min, max)
            return if (s <= 0) null else s.coerceIn(min.toDouble(), max.toDouble()).toInt()
        }

        fun flag(key: String): Boolean {
            val v = values[key] ?: return false
            return v as? Boolean ?: fail("$key must be true or false, not ${shown(v)}")
        }

        /** A true-or-false field that has no value when it is left out: a row's `done`, a switch's `on`. */
        fun flagOrNull(key: String): Boolean? {
            val v = values[key] ?: return null
            return v as? Boolean ?: fail("$key must be true or false, not ${shown(v)}")
        }

        /** `done` of a contents card's item: true and false, or a number, held from 0 to 1. */
        fun done(): Float? {
            val v = values["done"] ?: return null
            if (v is Boolean) return if (v) 1f else 0f
            return number("done", "a number from 0 to 1, or true")?.toFloat()?.coerceIn(0f, 1f)
        }

        /**
         * A time zone by its name, such as `Asia/Tokyo` or `UTC`. It is needed, and it is never
         * cut: a name `java.time.ZoneId.of` does not know is an error. Styles go first and then
         * secrets ([clean]), as for any text.
         */
        fun zone(key: String): String {
            val v = values[key] ?: fail("$key is needed: a time zone name, such as Asia/Tokyo")
            val name = if (stored) textOf(key, v, 0) else (v as? String)?.let { clean(StyledText.plain(it)).trim() }
                ?: fail("$key must be a time zone name, such as Asia/Tokyo, not ${shown(v)}")
            runCatching { java.time.ZoneId.of(name) }.getOrNull()
                ?: fail("no time zone ${shown(name)}; use a name such as Asia/Tokyo or UTC")
            return name
        }

        /** `shader`: a shader's name. Whether there is one of that name is known only as it is drawn. */
        fun shaderName(): String {
            val v = values["shader"] ?: fail("shader is needed: a shader's name, such as pond")
            return (v as? String)?.trim()?.takeIf(SHADER_NAME::matches)
                ?: fail("shader must be a shader's name, small letters, digits and -, not ${shown(v)}")
        }

        /** `html`: as it is written, with secrets masked. */
        fun html(): String? {
            val v = values["html"] ?: return null
            val given = v as? String ?: fail("html must be text, not ${shown(v)}")
            val html = if (stored) given else clean(StyledText.plain(given))
            if (html.isBlank()) fail("html is empty")
            if (html.length > MAX_HTML) fail("html is over $MAX_HTML characters: put it in a web file")
            return html
        }

        /** `data`: any value, as JSON text, with the secrets in each of its texts and names masked. */
        fun webData(): String? {
            val v = values["data"] ?: return null
            val json = if (stored) v as? String ?: fail("data must be text") else Json.stringify(masked(v, 0))
            if (json.length > MAX_WEB_DATA) fail("data is over $MAX_WEB_DATA characters of JSON")
            return json
        }

        private fun masked(v: Any?, depth: Int): Any? = when {
            depth > MAX_DATA_DEPTH -> fail("data has over $MAX_DATA_DEPTH tables inside each other")
            v is String -> clean(StyledText.plain(v))
            v is Map<*, *> -> v.entries.associate { (k, x) -> clean(k.toString()) to masked(x, depth + 1) }
            v is List<*> -> v.map { masked(it, depth + 1) }
            v == null || v is Number || v is Boolean -> v
            else -> fail("data takes texts, numbers, true and false, lists and tables, not ${shown(v)}")
        }

        /** The table [key], whose names are a shader's own: each a uniform's. Empty when it is left out; more than [max] is an error. */
        private fun named(key: String, what: String, max: Int): Map<String, Any> {
            val v = values[key] ?: return emptyMap()
            // Lua's {} may come as an empty list.
            val map = v as? Map<*, *> ?: (v as? List<*>)?.takeIf { it.isEmpty() }?.let { emptyMap<Any, Any>() } ?: fail("$key must be $what, not ${shown(v)}")
            if (map.size > max) fail("$key has ${map.size} names: give $max at most")
            val out = LinkedHashMap<String, Any>()
            for ((name, value) in map) {
                val named = name.toString()
                if (!UNIFORM_NAME.matches(named)) fail("$key must be $what; ${shown(named)} is no name")
                if (value != null) out[named] = value
            }
            return out
        }

        /** `params`: numbers and words by a parameter's name, each kept as text, as a shader's `@param` line reads it. */
        fun shaderParams(): Map<String, String> =
            named("params", "values by a parameter's name, such as { count = 4 }", MAX_SHADER_PARAMS).mapValues { (name, v) ->
                if (v is Number && !v.toDouble().isFinite()) fail("params: $name must be a number or a word, not ${shown(v)}")
                if (v !is String && v !is Number) fail("params: $name must be a number or a word, not ${shown(v)}")
                textOf(name, v, MAX_SHORT)
            }

        /** `data`: lists of numbers by a list's name. A longer list is an error: a number that went missing would draw another thing. */
        fun shaderData(): Map<String, List<Float>> =
            named("data", "lists of numbers by name, such as { electrons = { 2, 8 } }", MAX_SHADER_DATA).mapValues { (name, v) ->
                val list = asList(v) ?: fail("data: $name must be a list of numbers, not ${shown(v)}")
                if (list.size > MAX_SHADER_NUMBERS) fail("data: $name has ${list.size} numbers: give $MAX_SHADER_NUMBERS at most")
                list.map { n ->
                    (n as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: fail("data: $name must be a list of numbers; one of them is ${shown(n)}")
                }
            }

        /** A field that takes one of a few words. A stored one is the word as it is. */
        fun choice(key: String, words: List<String>): String? {
            val v = values[key] ?: return null
            val word = if (stored) textOf(key, v, 0) else (v as? String)?.trim()?.lowercase()
            return word?.takeIf { it in words }
                ?: fail(
                    "$key must be ${
                        words.dropLast(1).joinToString()
                    } or ${words.last()}, not ${shown(v)}"
                )
        }

        /** `color`, or the field [key]: a color by its role. A script never gives a color value. A stored one is the role as it is. */
        fun color(key: String = "color"): StyledText.ColorRole? {
            val v = values[key] ?: return null
            val role = if (stored) textOf(key, v, 0).let { r -> StyledText.ColorRole.entries.firstOrNull { it.role == r } }
            else (v as? String)?.let(StyledText.ColorRole::named)
            return role ?: fail("no color ${shown(v)}; use ${StyledText.ColorRole.entries.joinToString { it.role }}")
        }

        /** The object [key] as a table of its own, with the fields [known]. Null when it is not there. */
        fun table(key: String, shape: String, known: List<String>): Table? {
            val v = values[key] ?: return null
            val map = v as? Map<*, *> ?: fail("$key must be $shape, not ${shown(v)}")
            return nested(map, "$at$key: ", known)
        }

        /**
         * A list of tables: its first [keep] items, each with the fields [known]. [shape] shows one
         * item, in an error. An empty Lua table is an empty list: it has no keys to tell.
         */
        fun items(key: String, keep: Int, shape: String, known: List<String>): List<Table> {
            val v = values[key] ?: return emptyList()
            val all = asList(v) ?: fail("$key must be a list of $shape, not ${shown(v)}")
            // Only the items that are kept are checked.
            return all.take(keep).mapIndexed { i, item ->
                val where = "${at}item ${i + 1} of $key: "
                val map = item as? Map<*, *> ?: throw IllegalArgumentException(
                    "$prefix${where}must be $shape, not ${
                        shown(
                            item
                        )
                    }"
                )
                nested(map, where, known)
            }
        }

        /**
         * A picture's link. It is needed.
         * - It must pass [link], as a tap's link does.
         * - It must start with `https://`. Home fetches a picture without a tap, so never over plain http.
         * - It is never cut. One over [WidgetJson.MAX_LINK] characters is an error, as for a tap's link.
         * An error never quotes the link: it could hold a secret.
         */
        fun picture(key: String): String {
            val v = values[key] ?: fail("$key is needed: $PICTURE_IS")
            return picture(key, v)
        }

        /** A picture's link that may be left out, with the same rules: a list row's `image`. */
        fun pictureOrNull(key: String): String? = values[key]?.let { picture(key, it) }

        private fun picture(key: String, v: Any): String {
            val checked = if (stored) textOf(key, v, 0) else pictureLink(link(
                (v as? String)?.trim()?.takeIf { it.isNotEmpty() }
                    ?: fail("$key must be $PICTURE_IS, not ${if (v is String) "an empty text" else shown(v)}")
            ))
            if (!WidgetJson.isHttps(checked)) fail("$key must start with https://: a widget's picture is not fetched over plain http")
            if (checked.length > WidgetJson.MAX_LINK) fail("$key is over ${WidgetJson.MAX_LINK} characters")
            return checked
        }

        /**
         * `tap`: what a tap does. Exactly one of:
         * - `args`: the script runs again with these arguments. They may be empty. With `page = "log"`,
         *   home turns to the log after the tap; with `page = "plugin"`, the plugin's page opens at
         *   once, loading, and the run fills it.
         * - `url`: a web link opens. It must pass [link], and have at most [WidgetJson.MAX_LINK]
         *   characters: it is never cut, as a cut link opens another page.
         * `label` is what a screen reader says for it. With args, `form` ([form]) opens a sheet first;
         * `danger` (true or false) says the action removes something.
         */
        fun tap(): WidgetTap? {
            val v = values["tap"] ?: return null
            val map = v as? Map<*, *> ?: fail("tap must be { args } or { url }, not ${shown(v)}")
            val t = nested(map, "${at}tap: ", TAP)
            if (stored) return t.storedTap()
            val label = t.text("label", MAX_TAP_LABEL)
            val page = t.values["page"]?.let { page ->
                page.takeIf { it in TAP_PAGES } ?: t.fail("page must be 'log' or 'plugin', not ${shown(page)}")
            }
            return t.action(label, toLog = page == "log", toPage = page == "plugin")
        }

        /**
         * A plugin page's button ([PageParser]): `{ label, icon, args, url, page, form, danger }`.
         * `label` is needed, and exactly one of `args`, which runs the plugin again, and `url`, a link
         * it opens ([action]). With `page = "plugin"` (only with args) the run's page opens over this
         * one, as a row's tap with it does. With no [links] (previous, next, a view), `args` is needed.
         */
        fun pageButton(links: Boolean): WidgetSpec.Button {
            val label = label("label", MAX_TAP_LABEL) ?: fail("label is needed: the button's words")
            if (!links && !has("args")) fail("args is needed: the words the plugin runs with, such as \"month 2026-11\"")
            val page = values["page"]?.let { page ->
                page.takeIf { it == "plugin" } ?: fail("page must be 'plugin', not ${shown(page)}: the page the button opens")
            }
            return WidgetSpec.Button(label, action(label, toLog = false, toPage = page != null), icon())
        }

        /** A plugin page's `refresh` ([PageParser]): `{ args }`, which may be empty. */
        fun pageArgs(): String {
            if (!has("args")) fail("args is needed: the words that show the page again, such as \"front\"")
            return action(null, toLog = false).args.orEmpty()
        }

        /**
         * What this table does, a tap's or a menu action's: exactly one of `args` and `url`, as [tap]
         * says, with its `form` (only with args) and `danger`.
         */
        private fun action(label: String?, toLog: Boolean, toPage: Boolean = false): WidgetTap {
            val danger = flag("danger")
            return when {
                has("args") && has("url") -> fail("give args or url, not both")
                has("args") -> {
                    // Never cut, as a link isn't: a cut "open <link>" would run with other args.
                    val args = need("args", Int.MAX_VALUE, "the arguments")
                    if (args.length > MAX_ARGS) fail("args is over $MAX_ARGS characters: keep the long part in store and pass its key")
                    WidgetTap(args = args, label = label, toLog = toLog, form = form(), danger = danger, toPage = toPage)
                }

                has("url") -> {
                    if (toLog || toPage) fail("page goes with args, not with url")
                    if (has("form")) fail("form goes with args, not with url: a link opens no form")
                    val given = values["url"]
                    val url = link(
                        (given as? String
                            ?: fail("url must be a web link, not ${shown(given)}")).trim()
                    )
                    if (url.length > WidgetJson.MAX_LINK) fail("url is over ${WidgetJson.MAX_LINK} characters")
                    WidgetTap(url = url, label = label, danger = danger)
                }

                else -> fail("give args or url")
            }
        }

        /** A stored tap: exactly one of `args` and `url`, which must be a web link (https or http). A form goes only with args. */
        private fun storedTap(): WidgetTap {
            val args = text("args", 0)
            val url = text("url", 0)
            if ((args == null) == (url == null)) fail("give args or url")
            if (url != null && (!WidgetJson.isHttps(url) && !url.startsWith("http://", ignoreCase = true) || url.length > WidgetJson.MAX_LINK)) {
                fail("url must be a web link")
            }
            val form = form()
            if (form != null && args == null) fail("form goes with args")
            val page = choice("page", TAP_PAGES)
            return WidgetTap(
                args, url, text("label", 0), toLog = page == "log",
                form = form, danger = flag("danger"), toPage = page == "plugin",
            )
        }

        /**
         * `menu`: 1 to [WidgetBase.MAX_MENU] actions, a card's, a row's or an event's, each
         * `{ label, args | url, page, form, danger }` ([action]). Each needs its label, the words in
         * the menu, up to [MAX_TAP_LABEL] characters. Its `page` is a tap's ([tap]): with "plugin" the
         * plugin's page opens at once, loading, as the menu closes. More actions is an error, not a
         * cut: an action that went missing can't be taken. Empty when it is left out.
         */
        fun menu(): List<WidgetTap> {
            val shape = "{ ${MENU.joinToString()} }"
            val all = list("menu", "actions, each $shape") ?: return emptyList()
            if (all.isEmpty()) failOnShow("menu is empty: give 1 to ${WidgetBase.MAX_MENU} actions, each $shape")
            if (all.size > WidgetBase.MAX_MENU) failOnShow("menu has ${all.size} actions: give ${WidgetBase.MAX_MENU} at most")
            return items("menu", WidgetBase.MAX_MENU, shape, MENU).map { m ->
                if (m.stored) return@map m.storedTap()
                val label = m.label("label", MAX_TAP_LABEL) ?: m.fail("label is needed: the action's words in the menu")
                val page = m.values["page"]?.let { page ->
                    page.takeIf { it in TAP_PAGES } ?: m.fail("page must be 'log' or 'plugin', not ${shown(page)}")
                }
                m.action(label, toLog = page == "log", toPage = page == "plugin")
            }
        }

        /**
         * The card's `button` ([WidgetButton]): `{ icon, tap }`, both needed. Its tap runs this script
         * (args, with or without a form), and its label is what a screen reader says, so it is needed.
         * Only a [kind] in [TITLED] has the title row it goes in: on another it is an error.
         */
        fun cardButton(kind: WidgetKind): WidgetButton? {
            if (!has("button")) return null
            if (kind !in TITLED) {
                val instead = when (kind) {
                    WidgetKind.CODE -> "use menu"
                    WidgetKind.DECK -> "give one of its cards a button"
                    else -> "use tap"
                }
                failOnShow("button needs a card with a title row (${wordsOf(TITLED.map { it.id })}); $instead")
                return null
            }
            return buttonOf(links = false)
        }

        /** The `button` of one card of a deck: as [cardButton]'s, and its tap may open a link too. */
        fun itemButton(): WidgetButton? = buttonOf(links = true)

        /** The field `button`, `{ icon, tap }`. With [links] its tap may be `{ url }`. */
        private fun buttonOf(links: Boolean): WidgetButton? {
            val b = table("button", "{ ${CARD_BUTTON.joinToString()} }", CARD_BUTTON) ?: return null
            val icon = b.icon() ?: b.fail("icon is needed: an icon name, such as add, or an emoji")
            val tap = b.tap() ?: b.fail("tap is needed: { args, label }, what the button does")
            if (!stored) {
                if (tap.args == null && !links) b.fail("tap must be { args }, not { url }: the button runs this plugin")
                if (tap.label == null) b.fail("tap needs a label: what a screen reader says for the button, such as \"Add a thing\"")
            }
            return WidgetButton(icon, tap)
        }

        /**
         * `form`: `{ title, button, fields }` ([WidgetForm]), or null when it is left out.
         * - `title` and `button` are cut at their limits, as other texts are.
         * - `fields`: none to [WidgetForm.MAX_FIELDS], each with a `name` of its own ([formField]).
         *   More is an error, not a cut: a field that went missing is a value the script needs.
         */
        fun form(): WidgetForm? {
            val f = table("form", "{ ${FORM.joinToString()} }", FORM) ?: return null
            val shape = "{ name, kind, label, value, … }"
            val all = f.list("fields", "fields, each $shape").orEmpty()
            if (all.size > WidgetForm.MAX_FIELDS) f.failOnShow("fields has ${all.size} fields: give ${WidgetForm.MAX_FIELDS} at most")
            val fields = f.items("fields", WidgetForm.MAX_FIELDS, shape, FORM_FIELD).map { it.formField() }
            fields.groupBy { it.name }.values.firstOrNull { it.size > 1 }?.let {
                f.failOnShow("fields has the name '${it[0].name}' twice: each field needs a name of its own")
            }
            return WidgetForm(
                title = f.label("title", WidgetForm.MAX_TITLE),
                button = f.label("button", WidgetForm.MAX_BUTTON),
                fields = fields,
            )
        }

        /**
         * One field of a form. `name` and `kind` are needed and never cut. Each kind takes its own
         * settings ([WidgetFields.formFieldOf]); another is an error that lists them. A setting out of
         * its range is an error, and so is a `value` that its own checks refuse ([FormChecks.error]),
         * but for a date's bound that is "today", which is only known when the sheet opens. A
         * `default` is checked as `value` is, and goes only with `optional`: a needed field is never
         * left empty.
         */
        private fun formField(): FormField {
            val name = formName()
            if (!has("kind")) fail("kind is needed: ${wordsOf(FormField.KINDS)}")
            val kind = choice("kind", FormField.KINDS) ?: fail("kind is needed: ${wordsOf(FormField.KINDS)}")
            if (!stored) {
                val known = WidgetFields.formFieldOf(kind)
                val unknown = values.keys.filter { it !in known }
                if (unknown.isNotEmpty()) fail("a $kind field has no field ${unknown.joinToString { "'${it.takeWhole(MAX_SHORT)}'" }}; use ${known.joinToString()}")
            }
            val label = label("label", FormField.MAX_LABEL)
            val optional = flag("optional")
            if (!stored && has("default") && !optional) {
                fail("default needs optional = true: the plugin gets it when the field is left empty")
            }
            val field = when (kind) {
                "text" -> {
                    val notIn = list("notIn", "texts")?.let { all ->
                        if (all.size > FormField.MAX_NOT_IN) failOnShow("notIn has ${all.size} texts: give ${FormField.MAX_NOT_IN} at most")
                        texts("notIn", FormField.MAX_NOT_IN, FormField.MAX_TEXT).filter { stored || it.isNotBlank() }
                    }.orEmpty()
                    FormField.Text(
                        name, label,
                        value = text("value", WidgetJson.MAX_TEXT),
                        hint = text("hint", FormField.MAX_HINT),
                        max = whole("max", 1, FormField.MAX_TEXT) ?: FormField.DEFAULT_TEXT,
                        notIn = notIn,
                        optional = optional,
                        default = text("default", WidgetJson.MAX_TEXT),
                    )
                }

                "number" -> {
                    val min = exact("min", "a number")
                    val max = exact("max", "a number")
                    if (min != null && max != null && min > max) failOnShow("min must not be above max")
                    FormField.Number(
                        name, label,
                        value = exact("value", "a number"),
                        min = min,
                        max = max,
                        decimals = whole("decimals", 0, FormField.MAX_DECIMALS) ?: 0,
                        unit = text("unit", FormField.MAX_UNIT),
                        optional = optional,
                        default = exact("default", "a number"),
                    )
                }

                "date" -> {
                    val min = day("min")
                    val max = day("max")
                    val low = min?.let { FormChecks.day(it, ANY_DAY) }?.takeIf { min != FormChecks.TODAY }
                    val high = max?.let { FormChecks.day(it, ANY_DAY) }?.takeIf { max != FormChecks.TODAY }
                    if (low != null && high != null && low > high) failOnShow("min must not be after max")
                    FormField.Date(name, label, value = day("value"), min = min, max = max, optional = optional, default = day("default"))
                }

                "time" -> FormField.Time(name, label, value = text("value", MAX_SHORT), optional = optional, default = text("default", MAX_SHORT))
                "choice" -> FormField.Choice(
                    name, label,
                    choices = choices(),
                    value = text("value", FormField.MAX_TEXT),
                    optional = optional,
                    default = text("default", FormField.MAX_TEXT),
                )

                "switch" -> FormField.Switch(name, label, value = flag("value"))
                else -> FormField.App(
                    name, label,
                    value = text("value", WidgetJson.MAX_TEXT),
                    optional = optional,
                    default = text("default", WidgetJson.MAX_TEXT),
                )
            }
            if (!stored) {
                val date = field as? FormField.Date
                val value = FormChecks.initial(WidgetForm(fields = listOf(field)), ANY_DAY)[field.name]
                ownCheck(field, "value", value, today = date?.value == FormChecks.TODAY)
                ownCheck(field, "default", FormChecks.defaultOf(field, ANY_DAY), today = date?.default == FormChecks.TODAY)
            }
            return field
        }

        /**
         * A field's `name`: what `event.values` calls it ([FormField.NAME]). It is never cut: a name
         * that isn't one is an error.
         */
        private fun formName(): String {
            val v = values["name"] ?: fail("name is needed: what event.values calls the field, in letters, digits and _")
            val name = if (stored) textOf("name", v, 0) else (v as? String)?.trim()
                ?: fail("name must be text, not ${shown(v)}")
            if (!FormField.NAME.matches(name)) {
                fail("name must be letters, digits and _, up to ${FormField.MAX_NAME} characters, not starting with a digit, not ${shown(name)}")
            }
            return name
        }

        /**
         * Fails when [field]'s own [key], `value` or `default`, raw as [raw], doesn't pass its checks
         * ([FormChecks.error]). An empty one passes: the field starts empty, or has no default. A day
         * that is "today" ([today]) is only checked when the sheet opens. A text's `notIn` isn't checked
         * here: a script compares names in its own way (Lua's lower() leaves "Ä" as it is), and a match
         * shouldn't take the card away. The sheet says "Already in the list" under the field instead.
         */
        private fun ownCheck(field: FormField, key: String, raw: String?, today: Boolean) {
            if (raw.isNullOrBlank()) return
            val checked = when (field) {
                // "today" is the day the sheet opens: only then is a day checked against it.
                is FormField.Date -> if (today) return else field.copy(
                    min = field.min?.takeUnless { it == FormChecks.TODAY },
                    max = field.max?.takeUnless { it == FormChecks.TODAY },
                )

                is FormField.Text -> field.copy(notIn = emptyList())
                else -> field
            }
            FormChecks.error(checked, raw, ANY_DAY)?.let { fail("$key ${shown(raw)} doesn't pass the field's own check: $it") }
        }

        /**
         * A date field's day: "today" in any capitals (kept as "today"), or a real day written
         * "2026-12-05". Anything else is an error.
         */
        private fun day(key: String): String? {
            val v = values[key] ?: return null
            if (stored) return textOf(key, v, 0)
            val given = (v as? String)?.trim()
            if (given != null && given.equals(FormChecks.TODAY, ignoreCase = true)) return FormChecks.TODAY
            return given?.takeIf { FormChecks.day(it, ANY_DAY) != null }
                ?: fail("$key must be a day such as \"2026-12-05\", or \"today\", not ${shown(v)}")
        }

        /**
         * A choice field's `choices`: 1 to [FormField.MAX_CHOICES], each a word (its value, and its
         * label with a capital) or `{ value, label, icon }`. More is an error, not a cut. Each value
         * once.
         */
        private fun choices(): List<FormField.Choice.Option> {
            val shape = "{ ${CHOICE.joinToString()} }"
            val all = list("choices", "words or $shape")
                ?: fail("choices is needed: 1 to ${FormField.MAX_CHOICES} choices, each a word or $shape")
            if (all.isEmpty()) fail("choices is empty: give 1 to ${FormField.MAX_CHOICES} choices")
            if (all.size > FormField.MAX_CHOICES) failOnShow("choices has ${all.size} choices: give ${FormField.MAX_CHOICES} at most")
            val options = all.take(FormField.MAX_CHOICES).mapIndexed { i, c ->
                if (c is Map<*, *>) nested(c, "${at}item ${i + 1} of choices: ", CHOICE).option()
                else choiceValue("choices", c).let { FormField.Choice.Option(it, StyledText.capitalized(StyledText.take(it, FormField.MAX_LABEL))) }
            }
            options.groupBy { it.value }.values.firstOrNull { it.size > 1 }?.let {
                failOnShow("choices has the value ${shown(it[0].value)} twice: each choice needs a value of its own")
            }
            return options
        }

        /** One choice written as a table: `value` is needed; `label` (cut at [FormField.MAX_LABEL]) is the value without one. */
        private fun option(): FormField.Choice.Option {
            val v = values["value"] ?: fail("value is needed: the word the plugin gets")
            val value = choiceValue("value", v)
            val label = label("label", FormField.MAX_LABEL)
                ?: StyledText.capitalized(StyledText.take(value, FormField.MAX_LABEL))
            return FormField.Choice.Option(value, label, icon())
        }

        /** A choice's value: a word or a number as text, never cut, up to [FormField.MAX_TEXT] characters. */
        private fun choiceValue(key: String, v: Any?): String {
            if (stored) return textOf(key, v, 0)
            val given = when (v) {
                is String -> clean(StyledText.plain(v)).trim()
                is Number -> numberText(v)
                else -> fail("$key must be a word or $CHOICE_IS, not ${shown(v)}")
            }
            if (given.isEmpty()) fail("$key has an empty choice: give each choice a word")
            if (given.length > FormField.MAX_TEXT) fail("$key has a choice over ${FormField.MAX_TEXT} characters")
            return given
        }

        /** A number as it is given, not as a card's float: a form's bound or value, a counter's numbers. */
        fun exact(key: String, what: String): Double? {
            val v = values[key] ?: return null
            return (v as? Number)?.toDouble()?.takeIf { it.isFinite() } ?: fail("$key must be $what, not ${shown(v)}")
        }

        /** A number above 0 as it is given ([exact]): a counter's step and goal. */
        fun exactAbove0(key: String): Double? =
            exact(key, "a number above 0")?.also { if (it <= 0) fail("$key must be a number above 0, not ${shown(it)}") }

        /** A whole number from [min] to [max]. */
        private fun whole(key: String, min: Int, max: Int): Int? {
            val n = exact(key, "a whole number from $min to $max") ?: return null
            if (n != kotlin.math.floor(n) || n < min || n > max) fail("$key must be a whole number from $min to $max, not ${shown(n)}")
            return n.toInt()
        }
    }

    private val BREAKS = Regex("""\s*[\r\n]+\s*""")


    /** [d] as the cards hold numbers. One too large for that is held at the largest there is. */
    private fun float(d: Double): Float =
        d.coerceIn(-Float.MAX_VALUE.toDouble(), Float.MAX_VALUE.toDouble()).toFloat()

    /** A number as a script shows it: a whole one without ".0". */
    private fun numberText(n: Number): String =
        if (n is Double || n is Float) Json.numberText(n.toDouble()) else n.toString()

    /** [v] as an error names it. A text is quoted, and cut short. */
    private fun shown(v: Any?): String = when (v) {
        null -> "nothing"
        is String -> "'${v.takeWhole(MAX_SHORT)}'"
        is Number -> numberText(v)
        is Boolean -> v.toString()
        is List<*> -> "a list"
        is Map<*, *> -> "a table"
        else -> "that"
    }
}
