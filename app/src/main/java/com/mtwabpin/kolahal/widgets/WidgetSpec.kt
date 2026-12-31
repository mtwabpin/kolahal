// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.script.Json

/**
 * The size a script widget starts with, in cells of a 4-column grid, as home screens count them.
 * One cell is 3 of the page's 12 columns ([WidgetLayout.COLUMNS]). After it is placed, a widget is
 * resized like any other.
 */
enum class WidgetSize(val id: String, val cells: Int, val rows: Int) {
    S1X1("1x1", 1, 1), S2X1("2x1", 2, 1), S2X2("2x2", 2, 2), S4X1("4x1", 4, 1), S4X2(
        "4x2",
        4,
        2
    ),
    S4X4("4x4", 4, 4);

    /** Its width in the page's columns. */
    val span get() = cells * 3

    /** How the screens write it: "2×1". */
    val label: String get() = id.replace('x', '×')

    companion object {
        /** The size written as "2x1", in any case; "2×1" works too. Null for anything else. */
        fun named(id: String?): WidgetSize? {
            val wanted = id?.trim()?.lowercase()?.replace('×', 'x') ?: return null
            return entries.firstOrNull { it.id == wanted }
        }
    }
}

/**
 * The kinds of card Kolahal draws. [size] is the size a kind gets when its `@widget` line names none.
 * - A kind with [script] can be a script's widget: its `@widget` line names it and `widget.show` fills it.
 * - A kind without it is filled by Kolahal only. A script can't name it, and it is never stored.
 * - A kind with [pageOnly] is a card of a plugin's page (`page.show`) alone, never a widget.
 */
enum class WidgetKind(val id: String, val size: WidgetSize, val script: Boolean = true, val pageOnly: Boolean = false) {
    STAT("stat", WidgetSize.S2X1),
    TEXT("text", WidgetSize.S2X2),
    LIST("list", WidgetSize.S4X2),
    PROGRESS("progress", WidgetSize.S2X1),
    CHART("chart", WidgetSize.S2X2),
    COUNTDOWN("countdown", WidgetSize.S2X1),
    BUTTONS("buttons", WidgetSize.S4X1),
    TOGGLES("toggles", WidgetSize.S4X1),
    CLOCK("clock", WidgetSize.S2X1),
    AGENDA("agenda", WidgetSize.S4X2),

    /** A picture from the web. Home fetches it, not the script. */
    IMAGE("image", WidgetSize.S2X2),

    /** Two sides and the score between them: a match, a game of chess. */
    VERSUS("versus", WidgetSize.S4X1),

    /** The sun's path across the sky from its rise to its set, or the moon's. Kolahal moves it as time passes. */
    SKY("sky", WidgetSize.S2X2),

    /** A few values side by side, each on its own small tile: today's steps, water and sleep. */
    TILES("tiles", WidgetSize.S4X2),

    /** One column for each moment, side by side: the hours ahead with their weather. */
    COLUMNS("columns", WidgetSize.S4X2),

    /** Rows and columns, as `fmt.table` writes them in the log. */
    TABLE("table", WidgetSize.S4X2),

    /** A QR code or a barcode, for a scanner to read. */
    CODE("code", WidgetSize.S2X2),

    /** The last lines a program wrote, in the log's own type. */
    TERMINAL("terminal", WidgetSize.S4X2),

    /** One of a few options: a tap picks another. */
    CHOICE("choice", WidgetSize.S4X1),

    /** A number with a button to lower it and one to raise it. */
    COUNTER("counter", WidgetSize.S2X2),

    /** The parts of a whole: a budget by what it went on. */
    SHARE("share", WidgetSize.S4X2),

    /** A journey from one place to another, and how far along it is. */
    TRIP("trip", WidgetSize.S4X2),

    /** Several cards in one, one at a time: a tap turns to the next. */
    DECK("deck", WidgetSize.S4X1),

    /** A shader's scene with a few words over it: an element's shells, a wave. It moves on a plugin's page, and is one still frame as a widget. */
    SHADER("shader", WidgetSize.S4X4),

    /** HTML, CSS and JavaScript the plugin brings: a lesson, a diagram, a quiz. It is as tall as its content. */
    WEB("web", WidgetSize.S4X4, pageOnly = true),

    /** A table of contents: sections that fold, each with its items and how much of them is done. It is as tall as its rows. */
    CONTENTS("contents", WidgetSize.S4X4, pageOnly = true),

    /** What is playing. A script can't see that and may not send media commands, so only Kolahal fills it. */
    MEDIA("media", WidgetSize.S4X1, script = false);

    /**
     * The sizes this kind is drawn well at (docs/widgets-design.org, the catalog). A card draws for any
     * box it gets; these are the ones each kind is made for, and the ones the editor's reference offers.
     */
    val sizes: List<WidgetSize>
        get() = when (this) {
            STAT -> listOf(WidgetSize.S1X1, WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1)
            TEXT -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2)
            LIST -> listOf(WidgetSize.S2X2, WidgetSize.S4X2, WidgetSize.S4X4)
            // A 4×1 is for stages with their names, a 4×2 for rings with theirs.
            PROGRESS -> listOf(WidgetSize.S1X1, WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2)
            COUNTDOWN -> listOf(WidgetSize.S1X1, WidgetSize.S2X1, WidgetSize.S2X2)
            CHART -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X2)
            BUTTONS -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2)
            TOGGLES, CLOCK -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1)
            AGENDA -> listOf(WidgetSize.S2X2, WidgetSize.S4X2, WidgetSize.S4X4)
            IMAGE -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X2, WidgetSize.S4X4)
            VERSUS -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2)
            SKY -> listOf(WidgetSize.S2X1, WidgetSize.S2X2)
            // On a page it has the page's width, and is as tall as its rows.
            TABLE -> listOf(WidgetSize.S4X2, WidgetSize.S2X2, WidgetSize.S4X4)
            TILES, COLUMNS, TERMINAL, SHARE -> listOf(WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2, WidgetSize.S4X4)
            CODE, TRIP, DECK -> listOf(WidgetSize.S2X2, WidgetSize.S4X1, WidgetSize.S4X2)
            SHADER -> listOf(WidgetSize.S2X2, WidgetSize.S4X2, WidgetSize.S4X4)
            // On a page it has the page's width, and is as tall as its content.
            WEB, CONTENTS -> listOf(WidgetSize.S4X4)
            CHOICE, COUNTER -> listOf(WidgetSize.S2X1, WidgetSize.S2X2, WidgetSize.S4X1)
            MEDIA -> listOf(WidgetSize.S2X1, WidgetSize.S4X1, WidgetSize.S4X2)
        }

    companion object {
        /** The kinds a script's widget, or a card of its page, can have, in the order the docs list them. */
        val forScripts: List<WidgetKind> = entries.filter { it.script }

        /** The kinds a script's widget can have: [forScripts] but those of a page alone. */
        val forWidgets: List<WidgetKind> = forScripts.filter { !it.pageOnly }

        /** The kind a script can use with this name, in any case: one of [forScripts]. Null for anything else, and for a kind only Kolahal fills. */
        fun named(id: String?): WidgetKind? {
            val wanted = id?.trim()?.lowercase() ?: return null
            return forScripts.firstOrNull { it.id == wanted }
        }
    }
}

/**
 * What a tap does. It has exactly one of:
 * - [args]: the script runs again with these arguments.
 * - [url]: the web link opens.
 * [label] is what a screen reader says. With [toLog], home turns to the log after a tap that runs the script;
 * with [toPage], the script's page opens at once, loading, and the run fills it (`page.show`).
 * With [form] (only with [args]), the tap opens the form's sheet first, and the script runs on Save with
 * the values ([WidgetForm]). [danger]: the action removes something; its menu entry and its form's button
 * are red.
 */
data class WidgetTap(
    val args: String? = null,
    val url: String? = null,
    val label: String? = null,
    val toLog: Boolean = false,
    val form: WidgetForm? = null,
    val danger: Boolean = false,
    val toPage: Boolean = false,
)

/**
 * The fields every kind has. All are optional. [staleAfter] and [refresh] are in seconds.
 * [note] is a short text on a large card's last line, in the card's color: "Done today".
 * [badge] is a few characters in a pill at the top ("3", "live"), on every kind but buttons and
 * switches; a versus card keeps its own ([WidgetSpec.Versus.badge]), so its base has none. [footer]
 * is a quiet line on the card's foot line, after the note and before the content's age: "City sensors".
 * [shape] is the card's own shape in the Shape look, where it has one shape ([WidgetShape]), until
 * the user chooses another.
 */
data class WidgetBase(
    val title: String? = null,
    val icon: String? = null,
    val color: StyledText.ColorRole? = null,
    val shape: WidgetShape? = null,
    val tap: WidgetTap? = null,
    val staleAfter: Int? = null,
    val refresh: Int? = null,
    val note: String? = null,
    val badge: String? = null,
    val footer: String? = null,
    /** The card's button at the end of its title row ([WidgetButton]). */
    val button: WidgetButton? = null,
    /** The card's menu: up to [MAX_MENU] actions, each with a label, shown by a long-press with Arrange widgets last. */
    val menu: List<WidgetTap> = emptyList(),
) {
    companion object {
        /** The most actions a menu holds: a card's, a row's or an event's. */
        const val MAX_MENU = 6
    }
}

/** The badge a card shows ([WidgetBase.badge]): a versus card's own, else its base's. */
val WidgetSpec.cardBadge: String?
    get() = if (this is WidgetSpec.Versus) badge else base.badge

/**
 * A script's widget description after it was checked: one class for each kind. Texts are already
 * cut to their limits, and colors are roles of the theme.
 * - WidgetParser makes one from what a script passes to `widget.show`.
 * - [WidgetJson] stores it and reads it back.
 * - A text is plain. Only the fields [WidgetParser] reads as styled may hold styles: bold, italic,
 *   underline, strike and color roles, in the form of [StyledText.inline]; a [Row]'s texts hold
 *   tags too, which a list draws as chips. A card draws them, and a screen reader hears the plain words.
 */
@Immutable
sealed interface WidgetSpec {
    val base: WidgetBase

    /** One of a [Stat]'s smaller values. */
    data class Small(val value: String, val label: String?)

    /**
     * Kind `stat`: one big value. [trend] is `up`, `down` or `flat`. [progress] is 0 to 1.
     * [points] are the value's recent numbers, the oldest first, drawn as a soft line behind it.
     * [scene] names a shader whose still picture is the card's ground ([StatScenes]).
     * [target] is the number the value is measured against, as text ("8,000"): shown "of 8,000". With
     * a target, [progress] may go up to 2, past it.
     */
    data class Stat(
        override val base: WidgetBase,
        val value: String,
        val label: String? = null,
        val unit: String? = null,
        val delta: String? = null,
        val trend: String? = null,
        val more: List<Small> = emptyList(),
        val progress: Float? = null,
        val moving: Boolean = false,
        val points: List<Float> = emptyList(),
        val scene: String? = null,
        val target: String? = null,
    ) : WidgetSpec

    /** Kind `text`: a few lines and a caption. */
    data class Text(override val base: WidgetBase, val text: String, val caption: String? = null) :
        WidgetSpec

    /**
     * One row of [Rows]. With [done] (true or false) the row has a checkbox, ticked or not, for a todo
     * or a habit. With null it has none. With a [range], the row has a bar from its low to its high,
     * on one scale with the other rows' bars. [image] is a picture's https link, drawn small at the
     * row's start on a large card (RowPicture); home fetches it. [app] is an app's package name, whose
     * icon is drawn in the picture's place where the row has no [image].
     */
    data class Row(
        val title: String,
        val detail: String? = null,
        val trailing: String? = null,
        val icon: String? = null,
        val color: StyledText.ColorRole? = null,
        val tap: WidgetTap? = null,
        val done: Boolean? = null,
        val range: Range? = null,
        val image: String? = null,
        /** The row's menu ([WidgetBase.menu]): a long-press on the row shows it. */
        val menu: List<WidgetTap> = emptyList(),
        /** An app's package name: its icon at the row's start, in a picture's place ([image]). */
        val app: String? = null,
        /**
         * What a tap on the row's start does, its done mark there, where the rest of the row does [tap]:
         * the Todos card's dot ticks a todo, and its words open it. Kolahal's own cards only: a
         * plugin's description has no such field, so a plugin's row has one tap.
         */
        val markTap: WidgetTap? = null,
    ) {
        /** Whether the row has a picture at its start on a large card: its [image], or its [app]'s icon. */
        val hasPicture: Boolean get() = image != null || app != null
    }

    /**
     * A row's range: from [low] to [high], such as a day's lowest and highest temperature. [value]
     * is a number between them that the bar marks with a dot, such as a price now. The parser keeps
     * [low] at most [high], and [value] between them.
     */
    data class Range(val low: Float, val high: Float, val value: Float? = null)

    /**
     * The big line over a list's rows: a [value] with a small [unit] and a [label] under it, such as
     * the next reminder ("42 min", "Call the bank · 22:22").
     */
    data class Lead(val value: String, val unit: String? = null, val label: String? = null)

    /**
     * Kind `list`: rows, and perhaps a [lead] over them. [empty] is what to say with no rows, and
     * [emptyDetail] a smaller line under it ("Next: India v Australia · Sat 14:00"). With [avatars],
     * the rows' pictures ([Row.image]) are round, as people's are.
     */
    data class Rows(
        override val base: WidgetBase,
        val items: List<Row>,
        val empty: String? = null,
        val lead: Lead? = null,
        val avatars: Boolean = false,
        val emptyDetail: String? = null,
    ) : WidgetSpec

    /**
     * One bar of a [Progress] with several, or one of its rings. [unit] follows a ring's scale
     * ("of 8 glasses"). A [moving] ring is a wave on its own, for the one still in progress. Only
     * rings take the two: `widget.show` refuses them on bars.
     */
    data class Bar(
        val label: String?,
        val value: Float,
        val max: Float,
        val text: String?,
        val color: StyledText.ColorRole?,
        val unit: String? = null,
        val moving: Boolean = false,
    )

    /**
     * One zone of a gauge or a chart: it starts at [from] and runs to the next zone, or to the
     * scale's top, in [color], a role the current theme colors when the card is drawn.
     */
    data class GaugeZone(val from: Float, val color: StyledText.ColorRole)

    /**
     * Kind `progress`: a ring, bars, a gauge, rings or stages.
     * - [style] is `ring`, `bar`, `gauge` or `rings`; without it the box decides between a ring
     *   and a bar. With [items], `rings` draws them as rings inside each other, and no style or
     *   `bar` as bars. `widget.show` refuses `ring` and `gauge` with items.
     * - A gauge is an arc from [min] to [max], in its [zones]' colors, filled to [value]. Its
     *   [unit] is written with the value. Only a gauge has a [min] other than 0, and [zones].
     * - With [stages], it is a path of named steps: [stage] (1 to their number) is the one it is
     *   at, and [value] of [max] is how far along the way to the next one. [details] are a line
     *   under each stage's name, in order ("Mon 09:12"); fewer than the stages leave the later ones blank.
     * [labelIcon] is a drawable before the ring's label: the Battery card's network. Only Kolahal's
     * own cards set it. A script can't, and it is never stored ([WidgetJson]).
     */
    data class Progress(
        override val base: WidgetBase,
        val value: Float,
        val max: Float = 1f,
        val text: String? = null,
        val label: String? = null,
        val style: String? = null,
        val items: List<Bar> = emptyList(),
        val moving: Boolean = false,
        val labelIcon: Int? = null,
        val min: Float = 0f,
        val unit: String? = null,
        val zones: List<GaugeZone> = emptyList(),
        val stages: List<String> = emptyList(),
        val stage: Int = 0,
        val details: List<String> = emptyList(),
    ) : WidgetSpec

    /**
     * One of a [Chart]'s marks: a point called out, such as a release day. [at] is the point's place
     * in the chart's [Chart.points] as kept, from 1. The parser has moved it from the place in the
     * points as given, past the ones the cut dropped.
     */
    data class ChartMark(val at: Int, val label: String? = null)

    /** A [Chart]'s goal: a level to reach or to stay under, such as a budget, drawn as a dashed line. */
    data class ChartGoal(val value: Float, val label: String? = null)

    /**
     * One of a [Chart]'s [Chart.series]: a line or a set of bars of its own, on the chart's one
     * scale. [label] names it in the legend. [color] is its role; null for the default, which the
     * card's color decides (ChartLines.roles).
     * [texts] are its points' values in words, one for each, as a chart's [Chart.texts]; empty: none.
     */
    data class ChartSeries(
        val points: List<Float>,
        val label: String,
        val color: StyledText.ColorRole? = null,
        val texts: List<String> = emptyList(),
    )

    /**
     * Kind `chart`: numbers over time. [style] is `line`, `bars` or `dots`: a dot for each day, the
     * last point today, laid out as a calendar (DotCalendar). [labels] name the first and the last
     * point, or each point: one for each slot (ChartPoints.named); dots have the days of the week
     * instead. [texts] are the points' values in words, one for each point, such as "3h 41m": what a
     * screen reader says of a point, and what a plugin's page shows of the point a finger picks. With
     * [series] each has its own ([ChartSeries.texts]), and these are empty. [marks] call out up to 3
     * points, and [goal] draws a level the scale takes in. Dots have neither: they have no height
     * scale.
     * - [series]: 2 or 3 lines or bar groups on one scale, given in place of the points. Then
     *   [points] are the first series' points, so what draws one series (Bold, Shape, a 1×1 card)
     *   draws the first, and [marks] count its points. Dots have none. Empty: one series, [points].
     * - [zones]: up to 5 bands of values, each with a color role, as a gauge's. A dot or a bar is in
     *   the role of its value's zone; one below the first zone keeps the card's color. Only dots and
     *   bars of one series have them.
     * - [last]: the day of the last dot, as "YYYY-MM-DD", so a past month can be drawn. Null: the
     *   day the content was set, which is today for a card that ran today. Only dots have it.
     * - [empty]: the words in the plot's place while it has nothing to draw: fewer than two points
     *   for a line or bars, none for dots (ChartPoints.emptyWords). Null: the plot draws what it has.
     * - [highlight]: whether the last bar stands out from the others, as today's does (ChartMarks.full).
     *   Without it all bars are alike but those marked: the hours of a day, weeks that are over.
     */
    data class Chart(
        override val base: WidgetBase,
        val points: List<Float>,
        val style: String = "line",
        val min: Float? = null,
        val max: Float? = null,
        val value: String? = null,
        val label: String? = null,
        val labels: List<String> = emptyList(),
        val summary: String? = null,
        val marks: List<ChartMark> = emptyList(),
        val goal: ChartGoal? = null,
        val series: List<ChartSeries> = emptyList(),
        val zones: List<GaugeZone> = emptyList(),
        val last: String? = null,
        val texts: List<String> = emptyList(),
        val empty: String? = null,
        val highlight: Boolean = true,
    ) : WidgetSpec

    /**
     * Kind `countdown`: the time to or since a moment. [to] and [from] are in seconds since 1970.
     * [style] is `days`, `clock`, `dots` (a dot a day) or `page` (a calendar page). [reached] is what
     * to say on the day. With [up], [to] is the moment it counts from (the script's `since`): the card
     * shows the time that has passed, in days or as a clock, and has no [from] and no [reached].
     */
    data class Countdown(
        override val base: WidgetBase,
        val to: Long,
        val from: Long? = null,
        val label: String? = null,
        val style: String? = null,
        val reached: String? = null,
        val up: Boolean = false,
    ) : WidgetSpec

    /** One button of [Buttons]. [value] is a short text under its label: a reading such as "21°". */
    data class Button(
        val label: String,
        val tap: WidgetTap,
        val icon: String? = null,
        val color: StyledText.ColorRole? = null,
        val value: String? = null,
    )

    /** Kind `buttons`: a grid of 1 to 8 buttons. A small card draws fewer buttons, never smaller ones. */
    data class Buttons(override val base: WidgetBase, val items: List<Button>) : WidgetSpec

    /**
     * One switch of [Toggles]. [on] is its state as the script last reported it. Its [tap] always has
     * `args`. [value] is a short text that takes the place of "On" or "Off": "21°", "40%".
     */
    data class Toggle(
        val label: String,
        val on: Boolean,
        val tap: WidgetTap,
        val icon: String? = null,
        val value: String? = null,
    )

    /** Kind `toggles`: 1 to 6 switches. A tap runs the script, and the script reports the new state. */
    data class Toggles(override val base: WidgetBase, val items: List<Toggle>) : WidgetSpec

    /** One place of a [Clock]. [zone] is a time zone name that `java.time.ZoneId.of` knows, such as `Asia/Tokyo`. */
    data class Zone(val zone: String, val label: String? = null)

    /** Kind `clock`: the time in up to 4 places. Kolahal ticks. With [seconds], it shows seconds. */
    data class Clock(
        override val base: WidgetBase,
        val zones: List<Zone>,
        val seconds: Boolean = false
    ) : WidgetSpec

    /**
     * One event of an [Agenda]. [starts] and [ends] are in seconds since 1970.
     * - The card puts an event on the phone's own day of [starts], and drops it once [ends] has
     *   passed. With no [ends], it drops the event when that day is over.
     * - An [allDay] event shows no time. Its [starts] and [ends] must be midnights of the phone's
     *   time zone. A calendar that keeps all-day events at midnight UTC must be shifted first, or
     *   the event shows on the wrong day.
     */
    data class Event(
        val title: String,
        val starts: Long,
        val ends: Long? = null,
        val allDay: Boolean = false,
        val where: String? = null,
        val color: StyledText.ColorRole? = null,
        val tap: WidgetTap? = null,
        /** The event's menu ([WidgetBase.menu]): a long-press on the event shows it. */
        val menu: List<WidgetTap> = emptyList(),
        /** What it is on Kolahal's Agenda card when it is no event ([Plan]). A plugin's description has no such field. */
        val plan: Plan? = null,
    )

    /**
     * What an entry of Kolahal's own Agenda card is when it is no calendar event, and where it is in its day.
     * - A [Kind.TODO] has a box, and [markTap] is what a tap on it does: it ticks the todo. A
     *   [Kind.REMINDER] has a bell. [Kind.ASK] asks for calendar access, under the others.
     * - [Place.OVERDUE] is before everything else of today, and [Place.ANY_TIME] after everything else of
     *   its day. Both are [Event.allDay], so no free time is counted to or from them.
     */
    data class Plan(val kind: Kind, val place: Place = Place.TIMED, val markTap: WidgetTap? = null) {
        enum class Kind { REMINDER, TODO, ASK }
        enum class Place { OVERDUE, TIMED, ANY_TIME }
    }

    /** Kind `agenda`: up to 20 events by day, for [days] days from today (1 to 14). [empty] is what to say with no events. */
    data class Agenda(
        override val base: WidgetBase,
        val events: List<Event>,
        val days: Int = 3,
        val empty: String? = null
    ) : WidgetSpec

    /**
     * Kind `image`: a picture from the web, with a caption.
     * - [image] is an https link. Home fetches the picture when the widgets page is in view.
     * - [alt] says what the picture shows. A screen reader says it, and the card shows it when it has no picture.
     * - [fit] is `crop` or `fit`. Null means `crop`: the picture fills the card and loses its edges.
     *   With `fit`, the whole picture shows.
     */
    data class Image(
        override val base: WidgetBase,
        val image: String,
        val alt: String,
        val caption: String? = null,
        val fit: String? = null,
    ) : WidgetSpec

    /**
     * One side of a [Versus]: a player or a team.
     * - [mark] is a letter or two that the card draws on a Material shape, in the side's [color].
     *   Without it, the first letter of [name].
     * - [value] is the side's part of the thin bar under the two sides: its share of the ball.
     * - [text] is a small figure beside its score ("18.2 ov", "58%").
     * - [detail] is a small line under its name: a place in a table, a record ("3rd · 41 pts").
     * - [score] is its own score ("187/4"), in place of its part of the card's score.
     * - [clock] is its clock, in seconds left: drawn "4:12" or "1:04:12". With no score it is the
     *   side's big figure (chess); else it takes the place of [text]. The side to move's clock
     *   counts down on the phone while the card's [Versus.moving] is on.
     * - [lines] are up to 3 short texts under its name on a large card: scorers, batters.
     */
    data class Side(
        val name: String,
        val mark: String? = null,
        val color: StyledText.ColorRole? = null,
        val value: Float? = null,
        val text: String? = null,
        val detail: String? = null,
        val score: String? = null,
        val clock: Long? = null,
        val lines: List<String> = emptyList(),
    )

    /**
     * Kind `versus`: two [sides] and the [score] between them, for a match or a game.
     * - [score] is split between the sides where it is two parts ("2–1"); one that doesn't split
     *   ("W/O") is drawn whole. It may be left out when every side has its own score or clock.
     * - [turn] is 1 or 2: the side to move, or the side with the ball. A dot marks it.
     * - With [moving], the turn's part of the bar is a wave that moves, and its clock counts down.
     * - [line] is a last line, such as the last move ("17. b3 · Berlin"): the script's `caption`.
     *   [badge] is a small text at the top ("67'", "LIVE").
     * - The bar shows only when both sides have a [Side.value], and they are not both 0.
     */
    data class Versus(
        override val base: WidgetBase,
        val sides: List<Side>,
        val score: String? = null,
        val turn: Int? = null,
        val moving: Boolean = false,
        val line: String? = null,
        val badge: String? = null,
    ) : WidgetSpec

    /**
     * One of the moon's next phases on a [Sky]: its [phase] (the lit part, 0 to 1), whether it is
     * [waxing], and when it comes, [at], in seconds since 1970.
     */
    data class Phase(val phase: Float, val waxing: Boolean, val at: Long)

    /**
     * Kind `sky`: the sun on its path from [rises] to [sets], in seconds since 1970. Kolahal moves it
     * as time passes, with no run: the script gives the times, never a place on the path.
     * - With a [phase] (the lit part, 0 to 1) the card is the moon's, and [rises] and [sets] are
     *   the moon's. [waxing] says whether the lit part grows. [phases] are its next phases, up to 4.
     * - [sets] is after [rises], less than a day later.
     */
    data class Sky(
        override val base: WidgetBase,
        val rises: Long,
        val sets: Long,
        val phase: Float? = null,
        val waxing: Boolean = false,
        val phases: List<Phase> = emptyList(),
    ) : WidgetSpec

    /**
     * Kind `table`: [rows] of cells, as `fmt.table` takes them
     * ([StyledText.table]), and the parser has kept them by its rules: up to [StyledText.TABLE_ROWS]
     * rows besides the header, up to [StyledText.TABLE_COLUMNS] cells in a row.
     * - A cell is one line, with the styles a card draws ([StyledText.inline]). A row may have fewer
     *   cells than the table's columns: the rest are empty.
     * - With [header], the first row names the columns.
     * - [align] has a letter for each column, `l` or `r` (numbers, which line up at the right). A
     *   column after its last letter is on the left. Null for none.
     * - [mark] is the row the card draws as the chosen one, such as the user's own team: from 1, the
     *   first row after the header. [strong] is the column drawn bold, from 1.
     */
    data class Table(
        override val base: WidgetBase,
        val rows: List<List<String>>,
        val header: Boolean = false,
        val align: String? = null,
        val mark: Int? = null,
        val strong: Int? = null,
    ) : WidgetSpec

    /**
     * One tile of [Tiles]: a [value] with its small [unit], and a [label]. [trend] is a stat's: `up`,
     * `down` or `flat`. A tile with a [tap] is a button of its own; elsewhere the card's own tap counts.
     */
    data class Tile(
        val label: String,
        val value: String,
        val unit: String? = null,
        val icon: String? = null,
        val color: StyledText.ColorRole? = null,
        val trend: String? = null,
        val tap: WidgetTap? = null,
    )

    /** Kind `tiles`: 1 to 8 values, each on a tile. A small card draws fewer tiles, never smaller ones. */
    data class Tiles(override val base: WidgetBase, val items: List<Tile>) : WidgetSpec

    /**
     * One column of [Columns]: [top] names it ("14:00"), then its [icon], its [value] ("21°") and a
     * [detail] ("40%"). [level], 0 to 1, is how high its bar stands. [now] marks the column of this moment.
     */
    data class Moment(
        val top: String,
        val icon: String? = null,
        val value: String? = null,
        val detail: String? = null,
        val level: Float? = null,
        val color: StyledText.ColorRole? = null,
        val now: Boolean = false,
    )

    /** Kind `columns`: 1 to 12 moments side by side. A narrow card draws fewer, from the one before the current one. */
    data class Columns(override val base: WidgetBase, val items: List<Moment>) : WidgetSpec

    /**
     * Kind `code`: [value] as a code to scan. [format] is `qr`, `ean13` or `code128`, and the parser has
     * checked that the value makes one ([codePicture]). [label] is the line under it. The card has no tap
     * of its own: a tap shows the code full screen.
     */
    data class Code(
        override val base: WidgetBase,
        val value: String,
        val format: String = "qr",
        val label: String? = null,
    ) : WidgetSpec

    /**
     * Kind `terminal`: the newest [lines] a program wrote, the oldest first, each with the styles a
     * card draws ([StyledText.inline]). While it is [running], a cursor is after the last one.
     */
    data class Terminal(override val base: WidgetBase, val lines: List<String>, val running: Boolean = false) : WidgetSpec

    /** One option of a [Choice]. Its [tap] always has `args`. [value] is a short text under its label: "24 min". */
    data class Option(val label: String, val tap: WidgetTap, val icon: String? = null, val value: String? = null)

    /**
     * Kind `choice`: 2 to 6 options, one of them chosen. [selected] is its place, from 1; null for none.
     * A tap on another runs the script, and the script reports which is chosen.
     */
    data class Choice(override val base: WidgetBase, val items: List<Option>, val selected: Int? = null) : WidgetSpec

    /**
     * Kind `counter`: a number with a button to lower it and one to raise it by [step], held between
     * [min] and [max]. With a [goal], how far along it is. A press runs the script with the card's tap
     * arguments, a space and the new number. Without a tap the card only shows the number.
     */
    data class Counter(
        override val base: WidgetBase,
        val value: Double,
        val step: Double = 1.0,
        val min: Double? = null,
        val max: Double? = null,
        val goal: Double? = null,
        val unit: String? = null,
        val label: String? = null,
    ) : WidgetSpec

    /** One part of a [Share]: [value] is its size, 0 or more, and [text] the same in words ("€ 420"). */
    data class Part(
        val label: String,
        val value: Float,
        val text: String? = null,
        val color: StyledText.ColorRole? = null,
    )

    /**
     * Kind `share`: 1 to 6 parts of a whole, each as large as its part of their sum. [value] is a
     * few words for all of it, such as the whole ("€ 1,240") or what is left, with its [unit] and a [label].
     */
    data class Share(
        override val base: WidgetBase,
        val items: List<Part>,
        val value: String? = null,
        val unit: String? = null,
        val label: String? = null,
    ) : WidgetSpec

    /** One end of a [Trip]: a [name] ("Lisbon"), a short [code] ("LIS") or both, and its time [at], in seconds since 1970. */
    data class Stop(val name: String? = null, val code: String? = null, val at: Long? = null)

    /** A small figure under a [Trip], with its name: "Gate", "B22". */
    data class Fact(val label: String, val value: String)

    /**
     * Kind `trip`: a journey [from] one stop [to] another.
     * - [progress], 0 to 1, is how far along it is. Without it, the clock moves the trip from the first
     *   stop's time to the last one's, with no run.
     * - [left] is what remains, in words ("1h 20m"). [status] is a word or two ("On time"), in [statusColor].
     * - [facts] are up to 4 small figures: a gate, a seat.
     */
    data class Trip(
        override val base: WidgetBase,
        val from: Stop,
        val to: Stop,
        val progress: Float? = null,
        val left: String? = null,
        val status: String? = null,
        val statusColor: StyledText.ColorRole? = null,
        val facts: List<Fact> = emptyList(),
    ) : WidgetSpec

    /**
     * One card of a [Deck]: its [title] and a [text] under it. [back] is what is on its other side: an
     * answer. [button] acts on this card alone; its tap has `args` or a `url`, and a label.
     */
    data class DeckCard(
        val title: String,
        val text: String? = null,
        val back: String? = null,
        val icon: String? = null,
        val color: StyledText.ColorRole? = null,
        val button: WidgetButton? = null,
    )

    /**
     * Kind `deck`: 1 to 10 cards in one, one at a time. A tap turns the card in place, with no run: to
     * its back where it has one, else to the next card, and after the last to the first. So the widget
     * has no tap of its own.
     */
    data class Deck(override val base: WidgetBase, val items: List<DeckCard>) : WidgetSpec

    /**
     * A slider under a [Shader] on a page: a drag sets the shader's parameter [param] at once, with no run. It goes from
     * [min] to [max], in steps of [step] (any value without one), and starts at [value], or at the parameter's own.
     */
    data class ShaderSlider(
        val param: String,
        val label: String,
        val min: Float,
        val max: Float,
        val step: Float? = null,
        val value: Float? = null,
        val unit: String? = null,
        val color: StyledText.ColorRole? = null,
    )

    /**
     * Kind `shader`: the scene of the shader named [shader] (the plugin's own, or one of the Shaders tab's), with
     * [value], [label] and [caption] over its lower part. [alt] is what a screen reader says for it.
     * - [params] are values for its parameters, by name, each as text: a number or a word. [data] are lists of numbers
     *   for its `@data` lists. Home checks both against the shader's header as it draws ([ShaderCard]).
     * - [moves] and [sliders] count on a plugin's page. A widget is one still frame, without sliders.
     * - On a page a tap opens the scene over the whole screen, unless the card has a tap of its own.
     */
    data class Shader(
        override val base: WidgetBase,
        val shader: String,
        val alt: String,
        val params: Map<String, String> = emptyMap(),
        val data: Map<String, List<Float>> = emptyMap(),
        val value: String? = null,
        val label: String? = null,
        val caption: String? = null,
        val moves: Boolean = true,
        val sliders: List<ShaderSlider> = emptyList(),
    ) : WidgetSpec

    /**
     * Kind `web`, only on a plugin's page: the plugin's own HTML, with its CSS and JavaScript, in a process that has
     * no internet ([com.mtwabpin.kolahal.web]).
     * - [file] is one of the web files it brings (`@web`), or [html] is the page itself. Exactly one is there.
     * - [data] is what its code reads as `kolahal.data`, as JSON text.
     * - [alt] stands in its place on a phone that can't show it, and is what a screen reader says first.
     */
    data class Web(
        override val base: WidgetBase,
        val alt: String,
        val file: String? = null,
        val html: String? = null,
        val data: String? = null,
    ) : WidgetSpec

    /**
     * Kind `contents`, only on a plugin's page: a table of contents. It has at least one section, and at most one item
     * is [SectionItem.now] ([ContentsWords] says which sections start open, and how much is done).
     */
    data class Contents(override val base: WidgetBase, val sections: List<Section>) : WidgetSpec

    /** A section of a [Contents]: a course's chapter, with its lessons. [open]: it starts unfolded. It has at least one item. */
    data class Section(val title: String, val detail: String? = null, val open: Boolean = false, val items: List<SectionItem>)

    /** An item of a [Section]. [done] is from 0 to 1, or null where the plugin says nothing of it. [now]: the user is here. */
    data class SectionItem(
        val title: String,
        val detail: String? = null,
        val done: Float? = null,
        val now: Boolean = false,
        val tap: WidgetTap? = null,
    )

    /**
     * Kind `media`: what is playing, with its controls. Made by Kolahal only; never parsed, never stored.
     * Times are in milliseconds. [position] was right at the moment [positionAt] (on the phone's clock,
     * `System.currentTimeMillis`), and moves at [speed] while [playing]. A [duration] of 0 or less
     * means it is not known.
     * - [canSeek]: the player can move to a place in the track, so the bar takes a drag.
     * - [cover]: the track's album art, small ([com.mtwabpin.kolahal.control.Covers]). It is never
     *   changed once made, and the same picture is the same object.
     * - [ground]: the same art larger, for album art as background, while some placed card has it on.
     *   Null until it is made, and then the card's ground is [cover].
     * - [lastPlayed]: nothing plays. This is the player that played last, with its last track when
     *   known, and Play starts it again.
     */
    data class Media(
        override val base: WidgetBase,
        val title: String?,
        val artist: String?,
        val app: String,
        val playing: Boolean,
        val position: Long,
        val positionAt: Long,
        val speed: Float,
        val duration: Long,
        val canSeek: Boolean = false,
        val cover: Bitmap? = null,
        val lastPlayed: Boolean = false,
        val ground: Bitmap? = null,
    ) : WidgetSpec
}

/**
 * The stored form of a [WidgetSpec]: JSON whose keys are the script's field names, plus `v`
 * ([FORMAT]) and `kind`. A tap is `{ args | url, label, page, form, danger }`, where `page` is `"log"`
 * or absent and `form` is `{ title, button, fields }` ([formMap]).
 * - [encode] writes each field of [WidgetFields] with the value its entry takes from the spec
 *   ([WidgetField.stored]), in the order they are declared.
 * - [decode] reads each with the parser's own line, in the stored form's way ([WidgetParser.read]).
 *
 * [decode] never trusts the stored text. The main process reads what the :script process wrote, so
 * it checks every field again:
 * - Null for anything odd: text that isn't JSON, another format number, an unknown kind, a field of
 *   the wrong type, a needed field that is missing, a number that isn't finite, a color that isn't
 *   a role, a style that isn't one of its words, a tap without exactly one of `args` and `url`, a
 *   link that isn't a web link, a text or a description far longer than `widget.show` allows.
 * - A picture's link (an `image` card's, a list row's) must start with `https://` and have at
 *   most [MAX_LINK] characters, and an `image` card's `alt` text must not be blank. `widget.show` refuses the same ([isHttps]). A tap's link has
 *   the same limit.
 * - A text with a style marker in it is refused, except in the few fields that may have styles
 *   (read with `styled = true`). Such a field passes through [StyledText.inline] again, so no stored
 *   text can make a card draw a link or a table, nor a tag outside a list row's texts.
 * - A list longer than its limit is cut as `widget.show` cuts it, and a number outside its range
 *   is brought into it. The parser has done both already, so this changes nothing it wrote.
 * - Where `widget.show` refuses and does not cut, this refuses too: no buttons or more than
 *   [WidgetParser.MAX_BUTTONS], no switches or more than [WidgetParser.MAX_TOGGLES], a switch whose
 *   tap is not `{ args }`, a choice with fewer than 2 options or more than
 *   [WidgetParser.MAX_OPTIONS], a code whose value makes none, no zones, a zone that `java.time.ZoneId.of` does not know, a row's range
 *   whose low is above its high.
 * - A rule `widget.show` added later is not held again: a description an older version stored
 *   reads back as it did.
 * - A kind only Kolahal fills (`media`) is never written and never read: [encode] gives "" for it,
 *   and [decode] gives null. So the :script process can't hand one to the main process.
 * - Unknown keys are skipped.
 */
object WidgetJson {
    const val FORMAT = 1

    /** The longest stored description that is read back, in characters. `widget.show` allows 32 KB. */
    const val MAX_JSON = 131_072

    /**
     * The longest text in one field, in UTF-16 units. The longest limit a field has is 2000 units, a
     * text on a plugin's page ([WidgetParser.MAX_PAGE_TEXT]), with the style marks of at most 32 styled
     * pieces on top. So this never refuses what the parser cut.
     */
    const val MAX_TEXT = 4_000

    // An agenda's limit is the parser's own ([WidgetParser]): a card it shows reads back the same.
    const val MAX_EVENTS = WidgetParser.MAX_EVENTS

    /**
     * The longest link of a picture or a tap, in characters. `widget.show` refuses a longer one, and
     * never cuts it: a cut link opens another page.
     */
    const val MAX_LINK = 2_000

    /**
     * The JSON for [spec]. Fields that are null, false or empty are left out. A true-or-false field
     * that says something when it is false (a switch's `on`, a row's `done`) is written then too.
     * "" for a kind that is never stored ([WidgetKind.script] is false).
     */
    fun encode(spec: WidgetSpec): String {
        if (!kindOf(spec).script) return ""
        return runCatching { Json.stringify(toMap(spec)) }.getOrDefault("")
    }

    /** [spec] as [encode] writes it, for JSON that holds more than one: as text inside other JSON each quote would take two bytes. "" where that gives "". */
    fun stored(spec: WidgetSpec): Any = if (kindOf(spec).script) runCatching { toMap(spec) }.getOrDefault("") else ""

    /** What [stored] gave, read back as [decode] reads it. Also a text of [encode]'s, which a page kept over an update from before 1.28.0 holds. */
    fun read(stored: Any?, page: Boolean = false): WidgetSpec? = when (stored) {
        is String -> decode(stored, page)
        is Map<*, *> -> try {
            fromMap(stored, page)
        } catch (_: Throwable) {
            null
        }
        else -> null
    }

    /**
     * The description stored as [text]. Null for anything that isn't one: it never throws. With [page],
     * a card of a plugin's page ([PageJson]): a list keeps [WidgetParser.MAX_PAGE_ITEMS] rows there.
     */
    fun decode(text: String?, page: Boolean = false): WidgetSpec? {
        if (text.isNullOrEmpty() || text.length > MAX_JSON) return null
        // Throwable, not Exception: deeply nested rubbish ends the reader with a StackOverflowError.
        return try {
            (Json.decode(text) as? Map<*, *>)?.let { fromMap(it, page) }
        } catch (_: Throwable) {
            null
        }
    }

    // ---- writing ----------------------------------------------------------------------------

    /** The kind of [spec]: what `kind` says in its description. */
    fun kindOf(spec: WidgetSpec): WidgetKind = when (spec) {
        is WidgetSpec.Stat -> WidgetKind.STAT
        is WidgetSpec.Text -> WidgetKind.TEXT
        is WidgetSpec.Rows -> WidgetKind.LIST
        is WidgetSpec.Progress -> WidgetKind.PROGRESS
        is WidgetSpec.Chart -> WidgetKind.CHART
        is WidgetSpec.Countdown -> WidgetKind.COUNTDOWN
        is WidgetSpec.Buttons -> WidgetKind.BUTTONS
        is WidgetSpec.Toggles -> WidgetKind.TOGGLES
        is WidgetSpec.Clock -> WidgetKind.CLOCK
        is WidgetSpec.Agenda -> WidgetKind.AGENDA
        is WidgetSpec.Image -> WidgetKind.IMAGE
        is WidgetSpec.Versus -> WidgetKind.VERSUS
        is WidgetSpec.Sky -> WidgetKind.SKY
        is WidgetSpec.Tiles -> WidgetKind.TILES
        is WidgetSpec.Columns -> WidgetKind.COLUMNS
        is WidgetSpec.Table -> WidgetKind.TABLE
        is WidgetSpec.Code -> WidgetKind.CODE
        is WidgetSpec.Terminal -> WidgetKind.TERMINAL
        is WidgetSpec.Choice -> WidgetKind.CHOICE
        is WidgetSpec.Counter -> WidgetKind.COUNTER
        is WidgetSpec.Share -> WidgetKind.SHARE
        is WidgetSpec.Trip -> WidgetKind.TRIP
        is WidgetSpec.Deck -> WidgetKind.DECK
        is WidgetSpec.Shader -> WidgetKind.SHADER
        is WidgetSpec.Web -> WidgetKind.WEB
        is WidgetSpec.Contents -> WidgetKind.CONTENTS
        is WidgetSpec.Media -> WidgetKind.MEDIA
    }

    /** A number as JSON holds it: 0.68, not the float's long form 0.6800000071525574. Null when it isn't finite. */
    private fun number(f: Float): Double? = f.takeIf { it.isFinite() }?.toString()?.toDouble()

    /**
     * What [encode] writes for [spec]: `v`, `kind`, the fields every kind has, then the kind's own,
     * in the order [WidgetFields] declares them. Internal for a test: Android's JSON keeps the order
     * of the keys and the JVM's does not, so the test reads the map.
     */
    internal fun toMap(spec: WidgetSpec): Map<String, Any?> {
        val kind = kindOf(spec)
        val common = linkedMapOf<String, Any?>("v" to FORMAT, "kind" to kind.id) + write(spec.base, WidgetFields.COMMON)
        val own = when (spec) {
            // Not reached: [encode] stops before it.
            is WidgetSpec.Media -> emptyMap()
            // A versus card's badge is its own, after its fields. A base's badge, which only Kolahal's
            // code can set, keeps its place among the common fields, with the card's value.
            is WidgetSpec.Versus -> write(spec, WidgetFields.VERSUS) + listOfNotNull(spec.badge?.let { "badge" to it })
            else -> write(spec, WidgetFields.ownOf(kind))
        }
        return common + own
    }

    /**
     * The fields of [table] (a spec, or a table in one) that [fields] keep, each with its value
     * ([WidgetField.stored]) as JSON holds it. Null is left out, and so are false and empty but for
     * a field that is [WidgetField.always] written.
     */
    private fun write(table: Any, fields: List<WidgetField>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for (field in fields) {
            val stored = field.stored?.invoke(table) ?: continue
            // A shader's empty `params` or `data`. A tap that is empty is a table, and stays written.
            if (stored is Map<*, *> && stored.isEmpty()) continue
            val value = json(stored, field.inner) ?: continue
            if (!field.always && (value == false || value is List<*> && value.isEmpty())) continue
            out[field.name] = value
        }
        return out
    }

    /**
     * [value] as JSON holds it: a number as it is written ([number]), a color by its role, a shape by
     * its id, a tap or a table of [inner] fields as a map, a list item by item. A point that isn't
     * finite has no JSON form: it goes as null, and the whole description reads back as nothing.
     */
    private fun json(value: Any?, inner: List<WidgetField>): Any? = when (value) {
        null, is String, is Boolean, is Int, is Long -> value
        is Float -> number(value)
        // A form's number or a counter's, kept as the script gave it.
        is Double -> value.takeIf { it.isFinite() }
        is StyledText.ColorRole -> value.role
        is WidgetShape -> value.id
        is WidgetTap -> write(value, WidgetFields.TAP)
        is WidgetForm -> formMap(value)
        is WidgetButton -> write(value, WidgetFields.CARD_BUTTON)
        is List<*> -> value.map { json(it, inner) }
        // A shader's values by their names.
        is Map<*, *> -> value.entries.associate { (k, v) -> k.toString() to json(v, inner) }
        else -> if (inner.isNotEmpty()) write(value, inner) else error("no stored form for ${value::class.simpleName}")
    }

    /**
     * [form] as the stored form writes it: `{ title, button, fields }`, each field with the settings
     * of its kind ([WidgetFields.FORM_FIELD]). A log line's button keeps its form so too
     * ([com.mtwabpin.kolahal.data.LogContext.ACTIONS]); [readForm] reads it back.
     */
    fun formMap(form: WidgetForm): Map<String, Any?> = write(form, WidgetFields.FORM)

    /** A form [formMap] wrote, read with the parser's own lines ([WidgetParser.readForm]). Null for anything that isn't one: it never throws. */
    fun readForm(stored: Any?): WidgetForm? {
        val map = stored as? Map<*, *> ?: return null
        return try {
            WidgetParser.readForm(map)
        } catch (_: Throwable) {
            null
        }
    }

    // ---- reading ----------------------------------------------------------------------------

    /**
     * True for a link that starts with `https://`. A picture's link must: home fetches it without
     * a tap, so it never goes over plain http. The parser and [decode] both ask here, so they agree.
     */
    fun isHttps(url: String): Boolean = url.startsWith("https://", ignoreCase = true)

    private fun fromMap(m: Map<*, *>, page: Boolean): WidgetSpec? {
        if ((m["v"] as? Number)?.toDouble() != FORMAT.toDouble()) return null
        // Only a kind a script can fill is ever stored.
        val kind = WidgetKind.forScripts.firstOrNull { it.id == m["kind"] } ?: return null
        return WidgetParser.read(m, kind, page)
    }
}
