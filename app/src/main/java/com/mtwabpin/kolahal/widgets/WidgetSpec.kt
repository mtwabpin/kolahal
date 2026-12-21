// LAST_UPDATED: [2026-12-21 Mon 20:22]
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
 * - A kind with [pageOnly] is a card of a plugin's page alone (`page.show`): no `@widget` line names
 *   it, and `widget.show` refuses it. It is stored only within a page ([WidgetJson.decode]).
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

    /** Rows and columns, as `fmt.table` writes them in the log. Only a plugin's page has it: it needs the page's width. */
    TABLE("table", WidgetSize.S4X2, pageOnly = true),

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
            // A page's width; it is as tall as its rows there.
            TABLE -> listOf(WidgetSize.S4X2)
            MEDIA -> listOf(WidgetSize.S2X1, WidgetSize.S4X1, WidgetSize.S4X2)
        }

    companion object {
        /** The kinds a script's widget can have, in the order the docs list them. */
        val forScripts: List<WidgetKind> = entries.filter { it.script && !it.pageOnly }

        /** The kinds a card of a plugin's page can have: a widget's, and those only a page has ([pageOnly]). */
        val forPages: List<WidgetKind> = entries.filter { it.script }

        /**
         * The kind a script can use with this name, in any case: one of [forScripts], or on a [page]
         * one of [forPages]. Null for anything else, and for a kind only Kolahal fills.
         */
        fun named(id: String?, page: Boolean = false): WidgetKind? {
            val wanted = id?.trim()?.lowercase() ?: return null
            return (if (page) forPages else forScripts).firstOrNull { it.id == wanted }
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
    ) : WidgetSpec

    /**
     * Kind `countdown`: the time to or since a moment. [to] and [from] are in seconds since 1970.
     * [style] is `days`, `clock`, `dots` (a dot a day) or `page` (a calendar page). [reached] is what
     * to say on the day.
     */
    data class Countdown(
        override val base: WidgetBase,
        val to: Long,
        val from: Long? = null,
        val label: String? = null,
        val style: String? = null,
        val reached: String? = null,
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
    )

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
     * Kind `table`, a card of a plugin's page alone: [rows] of cells, as `fmt.table` takes them
     * ([StyledText.table]), and the parser has kept them by its rules: up to [StyledText.TABLE_ROWS]
     * rows besides the header, up to [StyledText.TABLE_COLUMNS] cells in a row.
     * - A cell is one line, with the styles a card draws ([StyledText.inline]). A row may have fewer
     *   cells than the table's columns: the rest are empty.
     * - With [header], the first row names the columns.
     * - [align] has a letter for each column, `l` or `r` (numbers, which line up at the right). A
     *   column after its last letter is on the left. Null for none.
     */
    data class Table(
        override val base: WidgetBase,
        val rows: List<List<String>>,
        val header: Boolean = false,
        val align: String? = null,
    ) : WidgetSpec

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
 *   tap is not `{ args }`, no zones, a zone that `java.time.ZoneId.of` does not know, a row's range
 *   whose low is above its high.
 * - A rule `widget.show` added later is not held again: a description an older version stored
 *   reads back as it did.
 * - A kind only Kolahal fills (`media`) is never written and never read: [encode] gives "" for it,
 *   and [decode] gives null. So the :script process can't hand one to the main process.
 * - A kind only a page has (`table`, [WidgetKind.pageOnly]) is read back only as a card of a page
 *   ([PageJson]), never as a widget's.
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

    /**
     * The description stored as [text]. Null for anything that isn't one: it never throws. With [page],
     * a card of a plugin's page ([PageJson]): a list keeps [WidgetParser.MAX_PAGE_ITEMS] rows there, and
     * a kind only a page has is read ([WidgetKind.forPages]).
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
        is WidgetSpec.Table -> WidgetKind.TABLE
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
            val value = json(field.stored?.invoke(table) ?: continue, field.inner) ?: continue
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
        // A form's number, kept as the script gave it.
        is Double -> value.takeIf { it.isFinite() }
        is StyledText.ColorRole -> value.role
        is WidgetShape -> value.id
        is WidgetTap -> write(value, WidgetFields.TAP)
        is WidgetForm -> formMap(value)
        is WidgetButton -> write(value, WidgetFields.CARD_BUTTON)
        is List<*> -> value.map { json(it, inner) }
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
        // Only a kind a script can fill is ever stored, and one only a page has only in a page.
        val kind = (if (page) WidgetKind.forPages else WidgetKind.forScripts).firstOrNull { it.id == m["kind"] } ?: return null
        return WidgetParser.read(m, kind, page)
    }
}
