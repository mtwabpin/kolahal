// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText

/**
 * One field of a widget's description, as a script writes it.
 * - [about] is what the editor's reference says of it in a line or two, after its [choices]. The words
 *   of [choices] aren't repeated in it. Empty for a field the reference's widget pages don't list
 *   (a menu's and a form's, which the Forms tab explains).
 * - [choices] are the words it takes, for a field that takes one of a few ([WidgetParser.choicesOf]).
 * - [inner] are the fields of the table it holds: of each item when [many] (`items`, `sides`), else
 *   of the one table (`lead`, `range`, `tap`).
 * - [stored] is its value in a spec, as the stored form writes it ([WidgetJson]): the spec's own
 *   value, which the stored form turns into JSON. Null for a field that is taken and not kept
 *   (`kind`, which the stored form writes itself; an event's `id`).
 * - [always]: the stored form writes it when it is false or empty too: a switch's `on`, a row's
 *   `done`, a list that is needed. Any other field is left out then.
 */
class WidgetField(
    val name: String,
    val about: String = "",
    val choices: List<String> = emptyList(),
    val inner: List<WidgetField> = emptyList(),
    val many: Boolean = true,
    val stored: ((Any) -> Any?)? = null,
    val always: Boolean = false,
)

/** "a, b or c". */
internal fun wordsOf(words: List<String>): String =
    if (words.size < 2) words.joinToString() else words.dropLast(1).joinToString() + " or " + words.last()

/**
 * The fields of each kind of widget, declared once. The parser takes these and no others: its
 * "has no field 'x'; use …" lists them ([WidgetParser]). The stored form ([WidgetJson]) writes each
 * with the value its entry takes from the spec, and reads it with the parser's own line. The editor's
 * reference lists them on the kind's page, a line each ([com.mtwabpin.kolahal.script.ApiDocs.widgetFields]). The tests compare the stored
 * form, the reference's examples and the guides for an assistant with them. A field a kind gains is
 * one entry here, the line that reads it, and its drawing.
 */
object WidgetFields {
    /** The fields of a table that is a [T] in a spec: each entry takes its value from one ([WidgetField.stored]). */
    private class Of<T : Any> {
        fun f(
            name: String,
            about: String = "",
            choices: List<String> = emptyList(),
            inner: List<WidgetField> = emptyList(),
            many: Boolean = true,
            always: Boolean = false,
            stored: ((T) -> Any?)? = null,
        ) = WidgetField(
            name, about, choices, inner, many,
            stored?.let { get -> { v: Any -> @Suppress("UNCHECKED_CAST") get(v as T) } },
            always,
        )
    }

    private fun <T : Any> of(fields: Of<T>.() -> List<WidgetField>): List<WidgetField> = Of<T>().fields()

    /**
     * The fields of a `tap`, which every kind and some items take. Its `form` is a [WidgetForm]
     * ([FORM]); the stored form writes it with those fields.
     */
    val TAP: List<WidgetField> = of<WidgetTap> {
        listOf(
            f("args", "What the plugin runs again with, up to ${WidgetParser.MAX_ARGS} characters. It may be empty") { it.args },
            f("url", "In place of args: a web link to open, up to ${WidgetJson.MAX_LINK} characters") { it.url },
            f("label", "What a screen reader says for it, up to ${WidgetParser.MAX_TAP_LABEL} characters") { it.label },
            f("page", "With args: log turns home to the log, plugin opens the plugin's page, which the run fills", choices = listOf("log", "plugin")) { t -> if (t.toLog) "log" else "plugin".takeIf { t.toPage } },
            f("form", "With args: a form to fill in before the run. The Forms tab has its fields") { it.form },
            f("danger", "true: it removes something, so its menu entry and its form's button are red") { it.danger },
        )
    }

    /**
     * One action of a menu ([WidgetBase.menu]): a tap with a label it needs. Its `page` is a tap's:
     * with "plugin" the plugin's page opens at once, loading, as the menu closes.
     */
    val MENU: List<WidgetField> = of<WidgetTap> {
        listOf(
            f("label") { it.label },
            f("args") { it.args },
            f("url") { it.url },
            f("page", choices = listOf("log", "plugin")) { t -> if (t.toLog) "log" else "plugin".takeIf { t.toPage } },
            f("form") { it.form },
            f("danger") { it.danger },
        )
    }

    /** The card's button at the end of its title row ([WidgetButton]). */
    val CARD_BUTTON: List<WidgetField> = of<WidgetButton> {
        listOf(
            f("icon", "Needed. An icon's name, or an emoji or a letter") { it.icon },
            f("tap", "Needed. What the button does, as in the card's tap. Its label is needed too") { it.tap },
        )
    }

    /** A choice of a form's `choice` field ([FormField.Choice.Option]). */
    val CHOICE: List<WidgetField> = of<FormField.Choice.Option> {
        listOf(f("value") { it.value }, f("label") { it.label }, f("icon") { it.icon })
    }

    /**
     * A field of a form ([FormField]): every setting of every kind. Each kind takes `name`, `kind`,
     * `label`, `value` and (but a switch) `optional` and `default`, and its own ([WidgetParser]): a text `hint`,
     * `max` and `notIn`; a number `min`, `max`, `decimals` and `unit`; a date `min` and `max`; a
     * choice `choices`. The stored form writes a field with the settings its kind has.
     */
    val FORM_FIELD: List<WidgetField> = of<FormField> {
        listOf(
            f("name") { it.name },
            f("kind") { formKind(it) },
            f("label") { it.label },
            f("value") { field ->
                when (field) {
                    is FormField.Text -> field.value
                    is FormField.Number -> field.value
                    is FormField.Date -> field.value
                    is FormField.Time -> field.value
                    is FormField.Choice -> field.value
                    is FormField.Switch -> field.value
                    is FormField.App -> field.value
                }
            },
            f("optional") { field -> field.optional.takeIf { field !is FormField.Switch } },
            f("default") { field ->
                when (field) {
                    is FormField.Text -> field.default
                    is FormField.Number -> field.default
                    is FormField.Date -> field.default
                    is FormField.Time -> field.default
                    is FormField.Choice -> field.default
                    is FormField.Switch -> null
                    is FormField.App -> field.default
                }
            },
            f("hint") { (it as? FormField.Text)?.hint },
            f("min") { field ->
                when (field) {
                    is FormField.Number -> field.min
                    is FormField.Date -> field.min
                    else -> null
                }
            },
            f("max") { field ->
                when (field) {
                    is FormField.Text -> field.max
                    is FormField.Number -> field.max
                    is FormField.Date -> field.max
                    else -> null
                }
            },
            f("decimals") { (it as? FormField.Number)?.decimals?.takeIf { d -> d != 0 } },
            f("unit") { (it as? FormField.Number)?.unit },
            f("notIn") { (it as? FormField.Text)?.notIn },
            f("choices", inner = CHOICE) { (it as? FormField.Choice)?.choices },
        )
    }

    /** A form ([WidgetForm]), on a tap, a menu's action or a log line's button. */
    val FORM: List<WidgetField> = of<WidgetForm> {
        listOf(f("title") { it.title }, f("button") { it.button }, f("fields", inner = FORM_FIELD) { it.fields })
    }

    /** The settings of a form's field of [kind] ([FormField.KINDS]), in the order of [FORM_FIELD]. */
    fun formFieldOf(kind: String): List<String> {
        val own = when (kind) {
            "text" -> listOf("hint", "max", "notIn")
            "number" -> listOf("min", "max", "decimals", "unit")
            "date" -> listOf("min", "max")
            "choice" -> listOf("choices")
            else -> emptyList()
        }
        val common = if (kind == "switch") listOf("name", "kind", "label", "value") else listOf("name", "kind", "label", "value", "optional", "default")
        val all = common + own
        return namesOf(FORM_FIELD).filter { it in all }
    }

    /** The kind word of [field], as a script writes it ([FormField.KINDS]). */
    fun formKind(field: FormField): String = when (field) {
        is FormField.Text -> "text"
        is FormField.Number -> "number"
        is FormField.Date -> "date"
        is FormField.Time -> "time"
        is FormField.Choice -> "choice"
        is FormField.Switch -> "switch"
        is FormField.App -> "app"
    }

    /** The fields every kind takes. `kind` is first: `widget.show` lists its words with it. */
    val COMMON: List<WidgetField> = of<WidgetBase> {
        listOf(
            f("kind", "The card to draw. Without it, the @widget line's kind"),
            f("title", "The card's name, up to ${WidgetParser.MAX_TITLE} characters. Without it, the plugin's @title or its name") { it.title },
            f("icon", "An icon's name, such as sun, or an emoji or letters, up to ${WidgetParser.MAX_ICON} characters") { it.icon },
            f("color", "The card's color, by role: accent (without one), link, info, muted, text, good, warn or bad") { it.color },
            f("shape", "The card's shape in the Shape look", choices = WidgetShape.ids) { it.shape },
            f("tap", "What a tap on the card does. Without it, a tap refreshes the card. Not on code or deck", inner = TAP, many = false) { it.tap },
            f("staleAfter", "How many seconds the content counts as current, ${WidgetParser.MIN_STALE} to ${WidgetParser.MAX_STALE}. Without it, an hour; on toggles, a minute") { it.staleAfter },
            f("refresh", "Runs the plugin again every so many seconds while the card is on screen, ${WidgetParser.MIN_REFRESH} to ${WidgetParser.MAX_REFRESH}") { it.refresh },
            f("note", "A few words on a large card's last line, up to ${WidgetParser.MAX_NOTE} characters") { it.note },
            f("badge", "A pill at the top, up to ${WidgetParser.MAX_BADGE} characters, such as live. Not on buttons or toggles") { it.badge },
            f("footer", "A quiet line at the foot of a large card, such as a source, up to ${WidgetParser.MAX_FOOTER} characters") { it.footer },
            f("button", "{ icon, tap }: an icon button at the end of the title row, on list and text. Its tap needs args and a label") { it.button },
            f("menu", "Up to ${WidgetBase.MAX_MENU} actions that a long-press shows, each { label, args or url, page, form, danger } as in tap. label is needed") { it.menu },
        )
    }

    /** A stat's smaller values (`more`). */
    val SMALL: List<WidgetField> = of<WidgetSpec.Small> {
        listOf(
            f("value", "Needed. Text or a number, up to ${WidgetParser.MAX_SHORT} characters") { it.value },
            f("label", "What it is, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
        )
    }

    val STAT: List<WidgetField> = of<WidgetSpec.Stat> {
        listOf(
            f("value", "Needed. The big value, text or a number, up to ${WidgetParser.MAX_VALUE} characters") { it.value },
            f("label", "What the value is, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
            f("unit", "Its unit, such as km, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("delta", "A change, such as +2.4%, up to ${WidgetParser.MAX_DELTA} characters") { it.delta },
            f("trend", "An arrow for the change", choices = listOf("up", "down", "flat")) { it.trend },
            f("more", "Up to ${WidgetParser.MAX_MORE} smaller values", inner = SMALL) { it.more },
            f("progress", "A bar under the value, 0 to 1. With target, up to 2") { it.progress },
            f("moving", "true: the bar is a moving wave, for something in progress") { it.moving },
            f("points", "Numbers, the oldest first: a line behind the value. The last ${WidgetParser.MAX_POINTS} are kept") { it.points },
            f("scene", "A still of an installed shader as the card's ground, such as pond") { it.scene },
            f("target", "What the value is measured against, such as 8,000, shown as \"of 8,000\". Up to ${WidgetParser.MAX_TARGET} characters") { it.target },
        )
    }

    val TEXT: List<WidgetField> = of<WidgetSpec.Text> {
        listOf(
            f("text", "Needed. Up to ${WidgetParser.MAX_TEXT} characters, ${WidgetParser.MAX_PAGE_TEXT} on a page. It keeps its line breaks") { it.text },
            f("caption", "A line under it, such as an author, up to ${WidgetParser.MAX_CAPTION} characters") { it.caption },
        )
    }

    /** A row's range: a bar from its low to its high. */
    val RANGE: List<WidgetField> = of<WidgetSpec.Range> {
        listOf(
            f("low", "Needed. The low end, a number") { it.low },
            f("high", "Needed. The high end, a number, not below low") { it.high },
            f("value", "A dot on the bar, from low to high") { it.value },
        )
    }

    /** A list's row. */
    val ROW: List<WidgetField> = of<WidgetSpec.Row> {
        listOf(
            f("title", "Needed. The row's text, up to ${WidgetParser.MAX_ROW_TITLE} characters") { it.title },
            f("detail", "A second line, up to ${WidgetParser.MAX_DETAIL} characters") { it.detail },
            f("trailing", "A short text at the row's end, such as a price, up to ${WidgetParser.MAX_SHORT} characters") { it.trailing },
            f("icon", "An icon's name, an emoji or a letter in front of the row") { it.icon },
            f("color", "The color role of its icon, or of a dot in front when it has none") { it.color },
            f("tap", "What a tap on the row does, as the card's tap") { it.tap },
            // Ticked, not ticked, or no checkbox: false says something.
            f("done", "A checkbox in front: true is ticked, false is not. Without it, no checkbox", always = true) { it.done },
            f("range", "A bar from its low to its high", inner = RANGE, many = false) { it.range },
            f("image", "An https link to a small picture at the row's start, on a large card") { it.image },
            f("app", "An app's package name: its icon at the row's start, when there is no image") { it.app },
            f("menu", "The row's actions on a long-press, as the card's menu") { it.menu },
        )
    }

    /** The big line over a list's rows. */
    val LEAD: List<WidgetField> = of<WidgetSpec.Lead> {
        listOf(
            f("value", "Needed. The big text or number, up to ${WidgetParser.MAX_SHORT} characters") { it.value },
            f("unit", "Its unit, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("label", "What it is, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
        )
    }

    val LIST: List<WidgetField> = of<WidgetSpec.Rows> {
        listOf(
            f("items", "Needed, but may be empty. The rows: the first ${WidgetParser.MAX_ITEMS} are kept, ${WidgetParser.MAX_PAGE_ITEMS} on a page", inner = ROW, always = true) { it.items },
            f("empty", "What the card says with no rows, up to ${WidgetParser.MAX_LABEL} characters") { it.empty },
            f("lead", "A big line over the rows, such as their total", inner = LEAD, many = false) { it.lead },
            f("avatars", "true: the rows' pictures are round") { it.avatars },
            f("emptyDetail", "A smaller line under empty, up to ${WidgetParser.MAX_LABEL} characters") { it.emptyDetail },
        )
    }

    /** A progress widget's bar or ring. */
    val BAR: List<WidgetField> = of<WidgetSpec.Bar> {
        listOf(
            f("label", "What it is, up to ${WidgetParser.MAX_BAR_LABEL} characters") { it.label },
            f("value", "Needed. How far along it is, from 0 to max") { it.value },
            f("max", "The top of its scale, above 0. Without it, the card's max, or the largest value of the bars") { it.max },
            f("text", "Its value in words, up to ${WidgetParser.MAX_SHORT} characters") { it.text },
            f("color", "Its color role") { it.color },
            f("unit", "Its unit, only with rings, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("moving", "true: a moving wave, only with rings") { it.moving },
        )
    }

    /** A gauge's zone. */
    val GAUGE_ZONE: List<WidgetField> = of<WidgetSpec.GaugeZone> {
        listOf(
            f("from", "Needed. The value it starts at, above the zone before it") { it.from },
            f("color", "Needed. Its color role") { it.color },
        )
    }

    val PROGRESS: List<WidgetField> = of<WidgetSpec.Progress> {
        listOf(
            f("value", "How far along it is, from 0 to max. Needed without items and stages; with stages, how far to the next one") { it.value },
            f("max", "The top of the scale, above 0. Without it, 1") { it.max },
            f("text", "The value in words, up to ${WidgetParser.MAX_SHORT} characters. Without it, the percent, or a gauge's value") { it.text },
            f("label", "What it is, or a gauge's word for its value, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
            f("style", "Without it, a ring or a bar, whichever fits the card. ring doesn't go with items, and none goes with stages", choices = listOf("ring", "bar", "gauge", "rings")) { it.style },
            f("items", "Up to ${WidgetParser.MAX_BARS} bars, or rings with style rings, which needs them", inner = BAR) { it.items },
            f("moving", "true: drawn as a moving wave, for something in progress") { it.moving },
            // 0 is no min: only a gauge has another.
            f("min", "The lowest value of a gauge, only with style gauge. Without it, 0") { p -> p.min.takeIf { it != 0f } },
            f("unit", "A gauge's unit, only with style gauge, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("zones", "Up to ${WidgetParser.MAX_GAUGE_ZONES} colored parts of a gauge, only with style gauge", inner = GAUGE_ZONE) { it.zones },
            f("stages", "2 to ${WidgetParser.MAX_STAGES} names of up to ${WidgetParser.MAX_SHORT} characters, the first stage first, in place of items") { it.stages },
            // The stage and the details go with stages, and without them say nothing.
            f("stage", "Needed with stages: the one it is at, from 1") { p -> p.stage.takeIf { p.stages.isNotEmpty() } },
            f("details", "A line under each stage's name, up to ${WidgetParser.MAX_STAGE_DETAIL} characters each. Only with stages") { p -> p.details.takeIf { p.stages.isNotEmpty() } },
        )
    }

    /** A chart's mark: a point called out. */
    val MARK: List<WidgetField> = of<WidgetSpec.ChartMark> {
        listOf(
            f("at", "Needed. The point's place in points, from 1") { it.at },
            f("label", "Its name, up to ${WidgetParser.MAX_MARK_LABEL} characters") { it.label },
        )
    }

    /** A chart's goal: a level drawn as a dashed line. */
    val GOAL: List<WidgetField> = of<WidgetSpec.ChartGoal> {
        listOf(
            f("value", "Needed. The level, a number") { it.value },
            f("label", "Its name, up to ${WidgetParser.MAX_GOAL_LABEL} characters") { it.label },
        )
    }

    /** A chart's series: a line or a set of bars of its own, on the chart's one scale. */
    val SERIES: List<WidgetField> = of<WidgetSpec.ChartSeries> {
        listOf(
            f("points", "Needed. Its numbers, as the chart's points", always = true) { it.points },
            f("label", "Needed. Its name in the legend, up to ${WidgetParser.MAX_SERIES_LABEL} characters") { it.label },
            f("color", "Its color role") { it.color },
            f("texts", "Its points' values in words, one for each point") { it.texts },
        )
    }

    val CHART: List<WidgetField> = of<WidgetSpec.Chart> {
        listOf(
            // With series, the points are the first one's: they are stored once, in it.
            f("points", "Needed without series. The numbers, the oldest first. The last ${WidgetParser.MAX_POINTS} are kept", always = true) { c -> c.points.takeIf { c.series.isEmpty() } },
            f("style", "Without it, line. dots draws a dot for each day", choices = listOf("line", "bars", "dots")) { it.style },
            f("min", "The bottom of the scale. Without it, it comes from the points") { it.min },
            f("max", "The top of the scale. Without it, it comes from the points") { it.max },
            f("value", "The headline over the chart, text or a number, up to ${WidgetParser.MAX_VALUE} characters") { it.value },
            f("label", "What the headline is, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
            f("labels", "2 texts, for the first and the last point, or one for each point, up to ${WidgetParser.MAX_POINT_LABEL} characters each") { it.labels },
            f("texts", "Each point's value in words, one for each point, up to ${WidgetParser.MAX_POINT_LABEL} characters each. With series, they go in each series") { it.texts },
            f("summary", "What a screen reader says for the chart, up to ${WidgetParser.MAX_SUMMARY} characters") { it.summary },
            f("marks", "Up to ${WidgetParser.MAX_MARKS} points to call out. With series, points of the first one. Style dots draws none", inner = MARK) { it.marks },
            f("goal", "A dashed line at a level, which the scale takes in. Style dots draws none", inner = GOAL, many = false) { it.goal },
            f("series", "${WidgetParser.MIN_SERIES} or ${WidgetParser.MAX_SERIES} lines or sets of bars on one scale, in place of points. Not with style dots", inner = SERIES) { it.series },
            f("zones", "Up to ${WidgetParser.MAX_GAUGE_ZONES} colors by value, for each bar or dot. Not with style line or series", inner = GAUGE_ZONE) { it.zones },
            f("last", "The day of the last dot, as YYYY-MM-DD, only with style dots. Without it, the day of the run") { it.last },
            f("empty", "What the card says with fewer than 2 points, or with no dots, up to ${WidgetParser.MAX_LABEL} characters") { it.empty },
            // Stored only where it is false: without it, the last bar stands out.
            f("highlight", "false: the last bar looks like the others, only with style bars. Without it, the last bar stands out", always = true) { c -> false.takeIf { !c.highlight } },
        )
    }

    val COUNTDOWN: List<WidgetField> = of<WidgetSpec.Countdown> {
        listOf(
            f("to", "Needed without since. The moment, a time in seconds") { c -> c.to.takeIf { !c.up } },
            f("from", "When the wait started, a time in seconds before to. The card then has a bar") { it.from },
            f("since", "A time in seconds to count up from, in place of to, from and reached. style is then days or clock") { c -> c.to.takeIf { c.up } },
            f("label", "What the moment is, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
            f("style", "dots draws a dot a day, page a calendar page. Without it, days, then a clock for the last 48 hours", choices = listOf("days", "clock", "dots", "page")) { it.style },
            f("reached", "What the card says once the moment has passed, up to ${WidgetParser.MAX_LABEL} characters. Without it, Today") { it.reached },
        )
    }

    val BUTTON: List<WidgetField> = of<WidgetSpec.Button> {
        listOf(
            f("label", "Needed. The button's text, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("icon", "An icon's name, an emoji or a letter") { it.icon },
            f("color", "The button's color role") { it.color },
            f("tap", "Needed. What the button does, as in the card's tap") { it.tap },
            f("value", "A short text under the label, such as 21°, up to ${WidgetParser.MAX_ITEM_VALUE} characters") { it.value },
        )
    }

    val BUTTONS: List<WidgetField> = of<WidgetSpec.Buttons> {
        listOf(f("items", "Needed. 1 to ${WidgetParser.MAX_BUTTONS} buttons", inner = BUTTON, always = true) { it.items })
    }

    val TOGGLE: List<WidgetField> = of<WidgetSpec.Toggle> {
        listOf(
            f("label", "Needed. The switch's text, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("icon", "An icon's name, an emoji or a letter") { it.icon },
            // A switch always has a state: off is stored too.
            f("on", "Needed. true or false: its state now", always = true) { it.on },
            f("tap", "Needed. { args } that switch it. No url and no form. The run then shows the new state") { it.tap },
            f("value", "A short text in place of On or Off, up to ${WidgetParser.MAX_ITEM_VALUE} characters") { it.value },
        )
    }

    val TOGGLES: List<WidgetField> = of<WidgetSpec.Toggles> {
        listOf(
            f("items", "Needed. 1 to ${WidgetParser.MAX_TOGGLES} switches",
                inner = TOGGLE,
                always = true,
            ) { it.items }
        )
    }

    val ZONE: List<WidgetField> = of<WidgetSpec.Zone> {
        listOf(
            f("zone", "Needed. A time zone's name, such as Europe/Lisbon") { it.zone },
            f("label", "What to call the place, up to ${WidgetParser.MAX_SHORT} characters. Without it, the city in the zone's name") { it.label },
        )
    }

    val CLOCK: List<WidgetField> = of<WidgetSpec.Clock> {
        listOf(
            f("zones", "Needed. 1 to ${WidgetParser.MAX_ZONES} places", inner = ZONE, always = true) { it.zones },
            f("seconds", "true: shows the seconds too") { it.seconds },
        )
    }

    /**
     * An agenda's event. It may carry `id`, which is taken and not kept: `calendar.events()` gives
     * its rows one, and those rows go straight into `events`.
     */
    val EVENT: List<WidgetField> = of<WidgetSpec.Event> {
        listOf(
            f("title", "Needed. The event's name, up to ${WidgetParser.MAX_ROW_TITLE} characters") { it.title },
            f("starts", "Needed. A time in seconds. For an all-day event, midnight on the phone") { it.starts },
            f("ends", "A time in seconds, not before starts") { it.ends },
            f("allDay", "true: it takes the whole day") { it.allDay },
            f("where", "The place, up to ${WidgetParser.MAX_LABEL} characters") { it.where },
            f("color", "The color role of a dot in front. Without it, no dot") { it.color },
            f("tap", "What a tap on the event does, as the card's tap") { it.tap },
            f("menu", "The event's actions on a long-press, as the card's menu") { it.menu },
            f("id", "Ignored. The events of calendar.events() have one, so they go in as they are"),
        )
    }

    val AGENDA: List<WidgetField> = of<WidgetSpec.Agenda> {
        listOf(
            f("events", "Needed, but may be empty. The first ${WidgetParser.MAX_EVENTS} are kept", inner = EVENT, always = true) { it.events },
            f("days", "How many days to show from today, ${WidgetParser.MIN_DAYS} to ${WidgetParser.MAX_DAYS}. Without it, ${WidgetParser.DEFAULT_DAYS}") { it.days },
            f("empty", "What the card says with no events, up to ${WidgetParser.MAX_LABEL} characters") { it.empty },
        )
    }

    val IMAGE: List<WidgetField> = of<WidgetSpec.Image> {
        listOf(
            f("image", "Needed. An https link to a picture") { it.image },
            f("alt", "Needed. What the picture shows, in words, up to ${WidgetParser.MAX_ALT} characters") { it.alt },
            f("caption", "A line with the picture, up to ${WidgetParser.MAX_CAPTION} characters") { it.caption },
            f("fit", "crop fills the card, fit shows the whole picture. Without it, crop", choices = listOf("crop", "fit")) { it.fit },
        )
    }

    /** A versus card's side. */
    val SIDE: List<WidgetField> = of<WidgetSpec.Side> {
        listOf(
            f("name", "Needed. The player or the team, up to ${WidgetParser.MAX_SHORT} characters") { it.name },
            f("mark", "A letter or two on its shape. Without it, the name's first letter") { it.mark },
            f("color", "The side's color role") { it.color },
            f("value", "Its part of a bar between the sides, 0 or more") { it.value },
            f("text", "A small figure before its score, up to ${WidgetParser.MAX_ITEM_VALUE} characters") { it.text },
            f("detail", "A small line under the name, up to ${WidgetParser.MAX_SIDE_DETAIL} characters") { it.detail },
            f("score", "Its own score, such as 187/4, up to ${WidgetParser.MAX_SIDE_SCORE} characters") { it.score },
            f("clock", "Seconds left on its clock, drawn 4:12. With moving, the clock of the side in turn counts down") { it.clock },
            f("lines", "Up to ${WidgetParser.MAX_SIDE_LINES} short texts under the name on a large card, up to ${WidgetParser.MAX_SIDE_LINE} characters each") { it.lines },
        )
    }

    /** A versus card's fields. Its `badge` is a common field, kept as the card's own ([WidgetSpec.Versus.badge]). */
    val VERSUS: List<WidgetField> = of<WidgetSpec.Versus> {
        listOf(
            f("sides", "Needed. The two sides", inner = SIDE, always = true) { it.sides },
            f("score", "The score, such as 2–1, split between the sides. Needed unless each side has its score or clock") { it.score },
            f("turn", "1 or 2: the side to move, or with the ball") { it.turn },
            f("moving", "true: the bar of the side in turn moves as a wave") { it.moving },
            f("caption", "A last line, such as the last goal, up to ${WidgetParser.MAX_CAPTION} characters") { it.line },
        )
    }

    /** One of the moon's next phases. */
    val PHASE: List<WidgetField> = of<WidgetSpec.Phase> {
        listOf(
            f("phase", "Needed. How much of the moon is lit then, 0 to 1") { it.phase },
            f("waxing", "true: it grows then") { it.waxing },
            f("at", "Needed. When the phase comes, a time in seconds") { it.at },
        )
    }

    val SKY: List<WidgetField> = of<WidgetSpec.Sky> {
        listOf(
            f("rises", "Needed. When the sun rises, or with phase the moon, a time in seconds") { it.rises },
            f("sets", "Needed. When it sets, a time in seconds: after rises, by less than a day (the moon, 24 h 50 min)") { it.sets },
            f("phase", "How much of the moon is lit, 0 to 1. With it, the card is the moon's") { it.phase },
            f("waxing", "true: the lit part grows") { it.waxing },
            f("phases", "Up to ${WidgetParser.MAX_PHASES} of the moon's next phases, only with phase", inner = PHASE) { it.phases },
        )
    }

    /**
     * A table: what `fmt.table` takes, its rows and its options, and what a card marks in it. A row is
     * a list of cells, each a text or a number.
     */
    val TABLE: List<WidgetField> = of<WidgetSpec.Table> {
        listOf(
            f("rows", "Needed. Lists of cells, as fmt.table takes them, each text or a number of up to ${WidgetParser.MAX_CELL} characters. Up to ${StyledText.TABLE_COLUMNS} columns, and ${StyledText.TABLE_ROWS} rows besides the header",
                always = true,
            ) { it.rows },
            f("header", "true: the first row names the columns") { it.header },
            f("align", "A letter for each column, l or r, such as lrr. r lines numbers up at the right") { it.align },
            f("mark", "The row to mark, from 1 after the header") { it.mark },
            f("strong", "The column to draw in bold, from 1") { it.strong },
        )
    }

    /** One tile. */
    val TILE: List<WidgetField> = of<WidgetSpec.Tile> {
        listOf(
            f("label", "Needed. What the value is, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("value", "Needed. Text or a number, up to ${WidgetParser.MAX_ITEM_VALUE} characters") { it.value },
            f("unit", "Its unit, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("icon", "An icon's name, an emoji or a letter, before the label") { it.icon },
            f("color", "The tile's color role") { it.color },
            f("trend", "An arrow after the value, for up and down", choices = listOf("up", "down", "flat")) { it.trend },
            f("tap", "What a tap on the tile does. Without it, the card's tap") { it.tap },
        )
    }

    val TILES: List<WidgetField> = of<WidgetSpec.Tiles> {
        listOf(f("items", "Needed. 1 to ${WidgetParser.MAX_TILES} tiles", inner = TILE, always = true) { it.items })
    }

    /** One column of a columns widget. */
    val MOMENT: List<WidgetField> = of<WidgetSpec.Moment> {
        listOf(
            f("top", "Needed. What names the column, such as 14:00, up to ${WidgetParser.MAX_MOMENT_TEXT} characters") { it.top },
            f("icon", "An icon's name, an emoji or a letter, under the name") { it.icon },
            f("value", "Text or a number, such as 9°, up to ${WidgetParser.MAX_MOMENT_TEXT} characters") { it.value },
            f("detail", "A small line under the value on a large card, up to ${WidgetParser.MAX_MOMENT_TEXT} characters") { it.detail },
            f("level", "How high its bar stands on a large card, 0 to 1") { it.level },
            f("color", "The color role of its icon and bar") { it.color },
            f("now", "true: the column of this moment") { it.now },
        )
    }

    val COLUMNS: List<WidgetField> = of<WidgetSpec.Columns> {
        listOf(
            f("items", "Needed. The columns, the earliest first. The first ${WidgetParser.MAX_MOMENTS} are kept", inner = MOMENT, always = true) { it.items },
        )
    }

    val CODE: List<WidgetField> = of<WidgetSpec.Code> {
        listOf(
            f("value", "Needed. What the code holds: up to 213 bytes for qr, 12 or 13 digits for ean13, 40 characters for code128. Never a secret") { it.value },
            f("format", "Without it, qr", choices = listOf("qr", "ean13", "code128")) { it.format },
            f("label", "A line with the code, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
        )
    }

    val TERMINAL: List<WidgetField> = of<WidgetSpec.Terminal> {
        listOf(
            f("lines", "Needed, but may be empty. Texts, the newest last, up to ${WidgetParser.MAX_LINE} characters each. The newest ${WidgetParser.MAX_LINES} are kept", always = true) { it.lines },
            f("running", "true: a cursor after the last line") { it.running },
        )
    }

    /** One option of a choice widget. */
    val OPTION: List<WidgetField> = of<WidgetSpec.Option> {
        listOf(
            f("label", "Needed. The option's name, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("tap", "Needed. { args } that choose it. No url and no form. The run then shows the new choice") { it.tap },
            f("icon", "An icon's name, an emoji or a letter") { it.icon },
            f("value", "A short text with the label, such as 21°, up to ${WidgetParser.MAX_ITEM_VALUE} characters") { it.value },
        )
    }

    /** A choice widget's fields. A form's `choice` field has its own ([CHOICE]). */
    val OPTIONS: List<WidgetField> = of<WidgetSpec.Choice> {
        listOf(
            f("items", "Needed. ${WidgetParser.MIN_OPTIONS} to ${WidgetParser.MAX_OPTIONS} options",
                inner = OPTION,
                always = true,
            ) { it.items },
            f("selected", "The one chosen, from 1. Without it, none is") { it.selected },
        )
    }

    val COUNTER: List<WidgetField> = of<WidgetSpec.Counter> {
        listOf(
            f("value", "Needed. The number now. − and + run the plugin with the args of the card's tap, a space and the new number") { it.value },
            // 1 is no step of its own.
            f("step", "What one tap adds or takes away, above 0. Without it, 1") { c -> c.step.takeIf { it != 1.0 } },
            f("min", "The lowest it goes, below max") { it.min },
            f("max", "The highest it goes") { it.max },
            f("goal", "The number to reach, above 0") { it.goal },
            f("unit", "Its unit, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("label", "What the number is, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
        )
    }

    /** One part of a share widget. */
    val PART: List<WidgetField> = of<WidgetSpec.Part> {
        listOf(
            f("label", "Needed. The part's name, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("value", "Needed. Its size, a number, 0 or more") { it.value },
            f("text", "The value in words, such as € 420, up to ${WidgetParser.MAX_SHORT} characters") { it.text },
            f("color", "Its color role. Without it, one that no other part has") { it.color },
        )
    }

    val SHARE: List<WidgetField> = of<WidgetSpec.Share> {
        listOf(
            f("items", "Needed. 1 to ${WidgetParser.MAX_PARTS} parts", inner = PART, always = true) { it.items },
            f("value", "The whole, or what is left, such as € 1,240, up to ${WidgetParser.MAX_VALUE} characters") { it.value },
            f("unit", "Its unit, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("label", "A few words about the whole, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
        )
    }

    /** One end of a trip. */
    val STOP: List<WidgetField> = of<WidgetSpec.Stop> {
        listOf(
            f("name", "The place, up to ${WidgetParser.MAX_SHORT} characters. Needed without a code") { it.name },
            f("code", "A short name, such as LIS, up to ${WidgetParser.MAX_STOP_CODE} characters") { it.code },
            f("at", "Its time there, in seconds. The end's is later than the start's") { it.at },
        )
    }

    /** A small figure under a trip. */
    val FACT: List<WidgetField> = of<WidgetSpec.Fact> {
        listOf(
            f("label", "Needed. What it is, such as Gate, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("value", "Needed. Text or a number, up to ${WidgetParser.MAX_SHORT} characters") { it.value },
        )
    }

    val TRIP: List<WidgetField> = of<WidgetSpec.Trip> {
        listOf(
            f("from", "Needed. Where it starts", inner = STOP, many = false) { it.from },
            f("to", "Needed. Where it ends", inner = STOP, many = false) { it.to },
            f("progress", "How far along it is, 0 to 1. Without it, the clock moves the trip from one time to the other") { it.progress },
            f("left", "What is left, in words, up to ${WidgetParser.MAX_SHORT} characters. Without it, the time left") { it.left },
            f("status", "A word or two, such as On time, up to ${WidgetParser.MAX_SHORT} characters") { it.status },
            f("statusColor", "The color role of the status") { it.statusColor },
            f("facts", "Up to ${WidgetParser.MAX_FACTS} small figures, such as the gate and the seat", inner = FACT) { it.facts },
        )
    }

    /** One card of a deck. */
    val DECK_CARD: List<WidgetField> = of<WidgetSpec.DeckCard> {
        listOf(
            f("title", "Needed. What the card says, up to ${WidgetParser.MAX_ROW_TITLE} characters") { it.title },
            f("text", "A small line under it, up to ${WidgetParser.MAX_DETAIL} characters") { it.text },
            f("back", "The words on its other side, such as an answer, up to ${WidgetParser.MAX_DETAIL} characters. A tap turns to it first") { it.back },
            f("icon", "An icon's name, an emoji or a letter, before the words") { it.icon },
            f("color", "The color role of its icon") { it.color },
            f("button", "A button that acts on this card", inner = CARD_BUTTON, many = false) { it.button },
        )
    }

    val DECK: List<WidgetField> = of<WidgetSpec.Deck> {
        listOf(f("items", "Needed. 1 to ${WidgetParser.MAX_DECK} cards. A tap turns to the next", inner = DECK_CARD, always = true) { it.items })
    }

    /** A slider under a shader. */
    val SHADER_SLIDER: List<WidgetField> = of<WidgetSpec.ShaderSlider> {
        listOf(
            f("param", "Needed. The name of the shader's parameter it sets") { it.param },
            f("label", "Needed. What it changes, up to ${WidgetParser.MAX_SHORT} characters") { it.label },
            f("min", "Needed. The number at its start") { it.min },
            f("max", "Needed. The number at its end, over min") { it.max },
            f("step", "How far apart its values are. Without it, any value") { it.step },
            f("value", "Where it starts. Without it, the parameter's value") { it.value },
            f("unit", "After the value, up to ${WidgetParser.MAX_UNIT} characters") { it.unit },
            f("color", "Its color role") { it.color },
        )
    }

    val SHADER: List<WidgetField> = of<WidgetSpec.Shader> {
        listOf(
            f("shader", "Needed. The name of a shader: the plugin's own, or one of the Shaders tab's") { it.shader },
            f("alt", "Needed. What the scene shows, in words, up to ${WidgetParser.MAX_ALT} characters. A screen reader says it") { it.alt },
            f("params", "Values for the shader's parameters, by name: numbers or words, as its @param lines take them") { it.params },
            f("data", "Lists of numbers for the shader's @data lines, by name, up to ${WidgetParser.MAX_SHADER_DATA} lists of ${WidgetParser.MAX_SHADER_NUMBERS}") { it.data },
            f("value", "The large text over the scene, such as Fe or a formula, up to ${WidgetParser.MAX_VALUE} characters") { it.value },
            f("label", "The line under it, up to ${WidgetParser.MAX_LABEL} characters") { it.label },
            f("caption", "A small line under that, up to ${WidgetParser.MAX_CAPTION} characters") { it.caption },
            // Written only when it is false: true is what it is without it.
            f("moves", "On a page, false for a still scene. Without it, true. A widget is always still", always = true) { s -> false.takeIf { !s.moves } },
            f("sliders", "On a page, up to ${WidgetParser.MAX_SLIDERS} sliders under the scene. A drag changes it at once, with no run", inner = SHADER_SLIDER) { it.sliders },
        )
    }

    val WEB: List<WidgetField> = of<WidgetSpec.Web> {
        listOf(
            f("file", "The name of an HTML file the plugin brings, named on its @web line, such as lesson.html") { it.file },
            f("html", "In place of file: the HTML itself, up to ${WidgetParser.MAX_HTML} characters") { it.html },
            f("data", "What its code reads as kolahal.data: any table or value, up to ${WidgetParser.MAX_WEB_DATA} characters of JSON") { it.data },
            f("alt", "Needed. What it shows, in words, up to ${WidgetParser.MAX_ALT} characters. A phone that can't show it has them in its place") { it.alt },
        )
    }

    /** An item of a contents card's section. */
    val SECTION_ITEM: List<WidgetField> = of<WidgetSpec.SectionItem> {
        listOf(
            f("title", "Needed. The item's text, up to ${WidgetParser.MAX_ROW_TITLE} characters") { it.title },
            f("detail", "A second line, up to ${WidgetParser.MAX_DETAIL} characters") { it.detail },
            f("done", "How much of it is done, from 0 to 1, or true. Without done on any item, the card has no rings") { it.done },
            f("now", "true: the user is here. On one item at most, which is drawn in color") { it.now },
            f("tap", "What a tap on the item does, as in a list's row") { it.tap },
        )
    }

    /** A section of a contents card. */
    val SECTION: List<WidgetField> = of<WidgetSpec.Section> {
        listOf(
            f("title", "Needed. The section's name, up to ${WidgetParser.MAX_ROW_TITLE} characters") { it.title },
            f("detail", "A line under its name, up to ${WidgetParser.MAX_DETAIL} characters") { it.detail },
            f("open", "true: it starts open. Without it on any, the section with now does, else the first") { it.open },
            f("items", "Needed. Its items, 1 to ${WidgetParser.MAX_SECTION_ITEMS}", inner = SECTION_ITEM, always = true) { it.items },
        )
    }

    val CONTENTS: List<WidgetField> = of<WidgetSpec.Contents> {
        listOf(
            f("sections", "Needed. 1 to ${WidgetParser.MAX_SECTIONS} sections, with ${WidgetParser.MAX_CONTENTS_ITEMS} items at most in all of them", inner = SECTION, always = true) { it.sections },
        )
    }

    /**
     * The fields every [kind] widget takes: [COMMON], but a badge on buttons and switches, whose every
     * cell is a tap, and a tap on a code, which a tap shows full screen, and on a deck, which it turns.
     * A web card is all its own page's, and a contents card is its sections: they take none of them but `kind`.
     */
    fun commonOf(kind: WidgetKind): List<WidgetField> = when (kind) {
        WidgetKind.BUTTONS, WidgetKind.TOGGLES -> COMMON.filter { it.name != "badge" }
        WidgetKind.CODE, WidgetKind.DECK -> COMMON.filter { it.name != "tap" }
        WidgetKind.WEB, WidgetKind.CONTENTS -> COMMON.filter { it.name == "kind" }
        else -> COMMON
    }

    /** The fields of a [kind] widget after the common ones. Only a kind a script can use has them. */
    fun ownOf(kind: WidgetKind): List<WidgetField> = when (kind) {
        WidgetKind.STAT -> STAT
        WidgetKind.TEXT -> TEXT
        WidgetKind.LIST -> LIST
        WidgetKind.PROGRESS -> PROGRESS
        WidgetKind.CHART -> CHART
        WidgetKind.COUNTDOWN -> COUNTDOWN
        WidgetKind.BUTTONS -> BUTTONS
        WidgetKind.TOGGLES -> TOGGLES
        WidgetKind.CLOCK -> CLOCK
        WidgetKind.AGENDA -> AGENDA
        WidgetKind.IMAGE -> IMAGE
        WidgetKind.VERSUS -> VERSUS
        WidgetKind.SKY -> SKY
        WidgetKind.TILES -> TILES
        WidgetKind.COLUMNS -> COLUMNS
        WidgetKind.TABLE -> TABLE
        WidgetKind.CODE -> CODE
        WidgetKind.TERMINAL -> TERMINAL
        WidgetKind.CHOICE -> OPTIONS
        WidgetKind.COUNTER -> COUNTER
        WidgetKind.SHARE -> SHARE
        WidgetKind.TRIP -> TRIP
        WidgetKind.DECK -> DECK
        WidgetKind.SHADER -> SHADER
        WidgetKind.WEB -> WEB
        WidgetKind.CONTENTS -> CONTENTS
        WidgetKind.MEDIA -> throw IllegalArgumentException("widget: a plugin can't fill a ${kind.id} widget")
    }

    /** The fields of the tables inside [fields], at every level, in order: a list's rows, then a row's range. */
    fun innerOf(fields: List<WidgetField>): List<WidgetField> =
        fields.flatMap { it.inner + innerOf(it.inner) }

    /** The names of [fields]. */
    fun namesOf(fields: List<WidgetField>): List<String> = fields.map { it.name }
}
