// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.widgets

import com.mtwabpin.kolahal.data.StyledText

/**
 * One field of a widget's description, as a script writes it.
 * - [about] is what the editor's reference says of it after its name, or nothing.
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
) {
    /** The field as the editor's reference names it: "trend (up, down or flat)", "items (each { label, tap })". */
    val described: String
        get() {
            val parts = listOfNotNull(
                choices.takeIf { it.isNotEmpty() }?.let(::wordsOf),
                inner.takeIf { it.isNotEmpty() }
                    ?.let { (if (many) "each " else "") + "{ " + it.joinToString { f -> f.described } + " }" },
                about.ifEmpty { null },
            )
            return if (parts.isEmpty()) name else "$name (${parts.joinToString("; ")})"
        }
}

/** "a, b or c". */
internal fun wordsOf(words: List<String>): String =
    if (words.size < 2) words.joinToString() else words.dropLast(1).joinToString() + " or " + words.last()

/**
 * The fields of each kind of widget, declared once. The parser takes these and no others: its
 * "has no field 'x'; use …" lists them ([WidgetParser]). The stored form ([WidgetJson]) writes each
 * with the value its entry takes from the spec, and reads it with the parser's own line. The editor's
 * reference writes them out ([com.mtwabpin.kolahal.script.ApiDocs]). The tests compare the stored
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
            f("args") { it.args }, f("url") { it.url }, f("label") { it.label }, f("page", choices = listOf("log", "plugin")) { t -> if (t.toLog) "log" else "plugin".takeIf { t.toPage } },
            f("form") { it.form }, f("danger") { it.danger },
        )
    }

    /**
     * One action of a menu ([WidgetBase.menu]): a tap with a label it needs. Its `page` is a tap's:
     * with "plugin" the plugin's page opens at once, loading, as the menu closes.
     */
    val MENU: List<WidgetField> = of<WidgetTap> {
        listOf(
            f("label") { it.label }, f("args") { it.args }, f("url") { it.url },
            f("page", choices = listOf("log", "plugin")) { t -> if (t.toLog) "log" else "plugin".takeIf { t.toPage } },
            f("form") { it.form }, f("danger") { it.danger },
        )
    }

    /** The card's button at the end of its title row ([WidgetButton]). */
    val CARD_BUTTON: List<WidgetField> = of<WidgetButton> { listOf(f("icon") { it.icon }, f("tap") { it.tap }) }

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

    /** The fields every kind takes. `kind` is first: the reference says it apart from the others. */
    val COMMON: List<WidgetField> = of<WidgetBase> {
        listOf(
            f("kind"),
            f("title") { it.title },
            f("icon") { it.icon },
            f("color") { it.color },
            f("shape", "the Shape look's", choices = WidgetShape.ids) { it.shape },
            f(
                "tap",
                "{ args } runs this plugin again, { url } opens a link; label is what a screen reader says, " +
                        "page = \"log\" turns home to the log after the run, page = \"plugin\" opens the plugin's page; not on code or deck",
                inner = TAP, many = false
            ) { it.tap },
            f("staleAfter", "seconds") { it.staleAfter },
            f("refresh", "seconds") { it.refresh },
            f("note", "a few words on a large card's last line") { it.note },
            f("badge", "up to ${WidgetParser.MAX_BADGE} characters in a pill at the top; not on buttons or toggles") { it.badge },
            f("footer", "a quiet line at the foot of a large card, such as a source") { it.footer },
            f("button", "{ icon, tap }: an icon button at the end of the title row, on list and text; its tap needs args and a label") { it.button },
            f("menu", "up to ${WidgetBase.MAX_MENU} actions, each { label, args or url, page, form, danger }, a long-press shows them") { it.menu },
        )
    }

    /** A stat's smaller values (`more`). */
    val SMALL: List<WidgetField> = of<WidgetSpec.Small> { listOf(f("value") { it.value }, f("label") { it.label }) }

    val STAT: List<WidgetField> = of<WidgetSpec.Stat> {
        listOf(
            f("value") { it.value }, f("label") { it.label }, f("unit") { it.unit }, f("delta") { it.delta },
            f("trend", choices = listOf("up", "down", "flat")) { it.trend },
            f("more", "up to ${WidgetParser.MAX_MORE}", inner = SMALL) { it.more },
            f("progress") { it.progress }, f("moving") { it.moving },
            f("points", "numbers, a line behind the value") { it.points },
            f("scene", "a shader for the ground, such as pond") { it.scene },
            f("target", "text such as 8,000, shown \"of 8,000\"; progress may then go up to 2") { it.target },
        )
    }

    val TEXT: List<WidgetField> = of<WidgetSpec.Text> { listOf(f("text") { it.text }, f("caption") { it.caption }) }

    /** A row's range: a bar from its low to its high. */
    val RANGE: List<WidgetField> = of<WidgetSpec.Range> {
        listOf(f("low") { it.low }, f("high") { it.high }, f("value") { it.value })
    }

    /** A list's row. */
    val ROW: List<WidgetField> = of<WidgetSpec.Row> {
        listOf(
            f("title") { it.title }, f("detail") { it.detail }, f("trailing") { it.trailing }, f("icon") { it.icon },
            f("color") { it.color }, f("tap") { it.tap },
            // Ticked, not ticked, or no checkbox: false says something.
            f("done", always = true) { it.done },
            f("range", "drawn as a bar", inner = RANGE, many = false) { it.range },
            f("image", "an https link to a small picture at the row's start, on a large card") { it.image },
            f("app", "an app's package name: its icon in the picture's place, where there is no image") { it.app },
            f("menu", "the row's actions, as the card's menu") { it.menu },
        )
    }

    /** The big line over a list's rows. */
    val LEAD: List<WidgetField> = of<WidgetSpec.Lead> {
        listOf(f("value") { it.value }, f("unit") { it.unit }, f("label") { it.label })
    }

    val LIST: List<WidgetField> = of<WidgetSpec.Rows> {
        listOf(
            f("items", inner = ROW, always = true) { it.items },
            f("empty") { it.empty },
            f("lead", "a big line over the rows", inner = LEAD, many = false) { it.lead },
            f("avatars", "true: the rows' pictures are round") { it.avatars },
            f("emptyDetail", "a smaller line under empty, with no rows") { it.emptyDetail },
        )
    }

    /** A progress widget's bar or ring. */
    val BAR: List<WidgetField> = of<WidgetSpec.Bar> {
        listOf(
            f("label") { it.label }, f("value") { it.value }, f("max") { it.max }, f("text") { it.text },
            f("color") { it.color }, f("unit") { it.unit }, f("moving") { it.moving },
        )
    }

    /** A gauge's zone. */
    val GAUGE_ZONE: List<WidgetField> = of<WidgetSpec.GaugeZone> { listOf(f("from") { it.from }, f("color") { it.color }) }

    val PROGRESS: List<WidgetField> = of<WidgetSpec.Progress> {
        listOf(
            f("value") { it.value }, f("max") { it.max }, f("text") { it.text }, f("label") { it.label },
            f("style", choices = listOf("ring", "bar", "gauge", "rings")) { it.style },
            f("items", "bars or rings, up to ${WidgetParser.MAX_BARS}; unit and moving only with rings", inner = BAR) { it.items },
            f("moving") { it.moving },
            // 0 is no min: only a gauge has another.
            f("min", "only a gauge's") { p -> p.min.takeIf { it != 0f } },
            f("unit", "only a gauge's") { it.unit },
            f("zones", "only a gauge's", inner = GAUGE_ZONE) { it.zones },
            f("stages", "2 to ${WidgetParser.MAX_STAGES} names, in place of items") { it.stages },
            // The stage and the details go with stages, and without them say nothing.
            f("stage", "the one it is at, from 1") { p -> p.stage.takeIf { p.stages.isNotEmpty() } },
            f("details", "a line under each stage's name") { p -> p.details.takeIf { p.stages.isNotEmpty() } },
        )
    }

    /** A chart's mark: a point called out. */
    val MARK: List<WidgetField> = of<WidgetSpec.ChartMark> {
        listOf(f("at", "the point's place in points, from 1") { it.at }, f("label") { it.label })
    }

    /** A chart's goal: a level drawn as a dashed line. */
    val GOAL: List<WidgetField> = of<WidgetSpec.ChartGoal> { listOf(f("value") { it.value }, f("label") { it.label }) }

    /** A chart's series: a line or a set of bars of its own, on the chart's one scale. */
    val SERIES: List<WidgetField> = of<WidgetSpec.ChartSeries> {
        listOf(
            f("points", always = true) { it.points },
            f("label", "needed: the legend names it") { it.label },
            f("color") { it.color },
            f("texts", "its points' values in words, one for each") { it.texts },
        )
    }

    val CHART: List<WidgetField> = of<WidgetSpec.Chart> {
        listOf(
            // With series, the points are the first one's: they are stored once, in it.
            f("points", always = true) { c -> c.points.takeIf { c.series.isEmpty() } },
            f("style", choices = listOf("line", "bars", "dots")) { it.style }, f("min") { it.min }, f("max") { it.max },
            f("value") { it.value }, f("label") { it.label }, f("labels", "2, the first and the last point's; or one for each point") { it.labels },
            f("texts", "each point's value in words, one for each; with series, in each") { it.texts }, f("summary") { it.summary },
            f("marks", "up to ${WidgetParser.MAX_MARKS} points called out; dots draw none", inner = MARK) { it.marks },
            f("goal", "a level the scale takes in, drawn dashed; dots draw none", inner = GOAL, many = false) { it.goal },
            f(
                "series",
                "${WidgetParser.MIN_SERIES} or ${WidgetParser.MAX_SERIES} on one scale, in place of points; marks count the first one's; not with dots",
                inner = SERIES,
            ) { it.series },
            f("zones", "up to ${WidgetParser.MAX_GAUGE_ZONES}, as a gauge's; each dot or bar in its value's zone's color; not with line or series", inner = GAUGE_ZONE) { it.zones },
            f("last", "the day of the last dot, as YYYY-MM-DD; only dots") { it.last },
            f("empty", "words in the plot's place while it has fewer than 2 points, or no dots") { it.empty },
        )
    }

    val COUNTDOWN: List<WidgetField> = of<WidgetSpec.Countdown> {
        listOf(
            f("to", "a time in seconds") { c -> c.to.takeIf { !c.up } }, f("from", "a time in seconds") { it.from },
            f("since", "a time in seconds, in place of to, from and reached: the card counts up from it, in days or as a clock") { c -> c.to.takeIf { c.up } },
            f("label") { it.label },
            f("style", "dots: a dot a day, page: a calendar page", choices = listOf("days", "clock", "dots", "page")) { it.style },
            f("reached") { it.reached },
        )
    }

    val BUTTON: List<WidgetField> = of<WidgetSpec.Button> {
        listOf(
            f("label") { it.label }, f("icon") { it.icon }, f("color") { it.color }, f("tap") { it.tap },
            f("value", "a short text under the label, such as 21°") { it.value },
        )
    }

    val BUTTONS: List<WidgetField> = of<WidgetSpec.Buttons> {
        listOf(f("items", "1 to ${WidgetParser.MAX_BUTTONS}", inner = BUTTON, always = true) { it.items })
    }

    val TOGGLE: List<WidgetField> = of<WidgetSpec.Toggle> {
        listOf(
            f("label") { it.label }, f("icon") { it.icon },
            // A switch always has a state: off is stored too.
            f("on", always = true) { it.on },
            f("tap") { it.tap }, f("value", "a short text in place of On or Off") { it.value },
        )
    }

    val TOGGLES: List<WidgetField> = of<WidgetSpec.Toggles> {
        listOf(
            f(
                "items",
                "1 to ${WidgetParser.MAX_TOGGLES}; the tap is { args }, and the run shows the new state",
                inner = TOGGLE,
                always = true,
            ) { it.items }
        )
    }

    val ZONE: List<WidgetField> = of<WidgetSpec.Zone> {
        listOf(f("zone", "a name such as Europe/Lisbon") { it.zone }, f("label") { it.label })
    }

    val CLOCK: List<WidgetField> = of<WidgetSpec.Clock> {
        listOf(f("zones", inner = ZONE, always = true) { it.zones }, f("seconds") { it.seconds })
    }

    /**
     * An agenda's event. It may carry `id`, which is taken and not kept: `calendar.events()` gives
     * its rows one, and those rows go straight into `events`.
     */
    val EVENT: List<WidgetField> = of<WidgetSpec.Event> {
        listOf(
            f("title") { it.title }, f("starts", "a time in seconds") { it.starts },
            f("ends", "a time in seconds") { it.ends }, f("allDay") { it.allDay }, f("where") { it.where },
            f("color") { it.color }, f("tap") { it.tap }, f("menu", "the event's actions, as the card's menu") { it.menu },
            f("id", "ignored: calendar.events() rows have it"),
        )
    }

    val AGENDA: List<WidgetField> = of<WidgetSpec.Agenda> {
        listOf(f("events", inner = EVENT, always = true) { it.events }, f("days") { it.days }, f("empty") { it.empty })
    }

    val IMAGE: List<WidgetField> = of<WidgetSpec.Image> {
        listOf(
            f("image", "an https link to a picture") { it.image }, f("alt", "what it shows, in words") { it.alt },
            f("caption") { it.caption }, f("fit", choices = listOf("crop", "fit")) { it.fit },
        )
    }

    /** A versus card's side. */
    val SIDE: List<WidgetField> = of<WidgetSpec.Side> {
        listOf(
            f("name") { it.name }, f("mark") { it.mark }, f("color") { it.color }, f("value") { it.value },
            f("text") { it.text }, f("detail", "a small line under the name") { it.detail },
            f("score", "its own score, such as 187/4") { it.score },
            f("clock", "seconds left, drawn 4:12; the side to move's counts down while moving") { it.clock },
            f("lines", "up to ${WidgetParser.MAX_SIDE_LINES} short texts under the name on a large card") { it.lines },
        )
    }

    /** A versus card's fields. Its `badge` is a common field, kept as the card's own ([WidgetSpec.Versus.badge]). */
    val VERSUS: List<WidgetField> = of<WidgetSpec.Versus> {
        listOf(
            f("sides", "two; the values make a bar between the sides", inner = SIDE, always = true) { it.sides },
            f("score", "such as 2–1, split between the sides; not needed when each side has its score or clock") { it.score },
            f("turn", "1 or 2") { it.turn }, f("moving") { it.moving }, f("caption") { it.line },
        )
    }

    /** One of the moon's next phases. */
    val PHASE: List<WidgetField> = of<WidgetSpec.Phase> {
        listOf(f("phase") { it.phase }, f("waxing") { it.waxing }, f("at") { it.at })
    }

    val SKY: List<WidgetField> = of<WidgetSpec.Sky> {
        listOf(
            f("rises", "a time in seconds") { it.rises }, f("sets", "a time in seconds") { it.sets },
            f("phase", "0 to 1: the moon, lit this much") { it.phase }, f("waxing") { it.waxing },
            f("phases", "up to ${WidgetParser.MAX_PHASES}", inner = PHASE) { it.phases },
        )
    }

    /**
     * A table: what `fmt.table` takes, its rows and its options, and what a card marks in it. A row is
     * a list of cells, each a text or a number.
     */
    val TABLE: List<WidgetField> = of<WidgetSpec.Table> {
        listOf(
            f(
                "rows",
                "lists of cells, as fmt.table takes them: up to ${StyledText.TABLE_ROWS} rows besides the header, " +
                        "${StyledText.TABLE_COLUMNS} cells a row",
                always = true,
            ) { it.rows },
            f("header", "true: the first row names the columns") { it.header },
            f("align", "a letter for each column, l or r; r lines numbers up at the right") { it.align },
            f("mark", "the row to mark, from 1 after the header") { it.mark },
            f("strong", "the column drawn bold, from 1") { it.strong },
        )
    }

    /** One tile. */
    val TILE: List<WidgetField> = of<WidgetSpec.Tile> {
        listOf(
            f("label") { it.label }, f("value") { it.value }, f("unit") { it.unit }, f("icon") { it.icon }, f("color") { it.color },
            f("trend", choices = listOf("up", "down", "flat")) { it.trend }, f("tap") { it.tap },
        )
    }

    val TILES: List<WidgetField> = of<WidgetSpec.Tiles> {
        listOf(f("items", "1 to ${WidgetParser.MAX_TILES}", inner = TILE, always = true) { it.items })
    }

    /** One column of a columns widget. */
    val MOMENT: List<WidgetField> = of<WidgetSpec.Moment> {
        listOf(
            f("top", "what names the column, such as 14:00") { it.top }, f("icon") { it.icon }, f("value") { it.value },
            f("detail") { it.detail }, f("level", "0 to 1: how high its bar stands") { it.level }, f("color") { it.color },
            f("now", "true: the column of this moment") { it.now },
        )
    }

    val COLUMNS: List<WidgetField> = of<WidgetSpec.Columns> {
        listOf(f("items", "1 to ${WidgetParser.MAX_MOMENTS}", inner = MOMENT, always = true) { it.items })
    }

    val CODE: List<WidgetField> = of<WidgetSpec.Code> {
        listOf(
            f("value", "what the code holds; never a secret") { it.value },
            f("format", "qr without one", choices = listOf("qr", "ean13", "code128")) { it.format },
            f("label", "a line under the code") { it.label },
        )
    }

    val TERMINAL: List<WidgetField> = of<WidgetSpec.Terminal> {
        listOf(
            f("lines", "texts, the newest last; the newest ${WidgetParser.MAX_LINES} are kept", always = true) { it.lines },
            f("running", "true: a cursor after the last line") { it.running },
        )
    }

    /** One option of a choice widget. */
    val OPTION: List<WidgetField> = of<WidgetSpec.Option> {
        listOf(
            f("label") { it.label }, f("tap") { it.tap }, f("icon") { it.icon },
            f("value", "a short text under the label, such as 21°") { it.value },
        )
    }

    /** A choice widget's fields. A form's `choice` field has its own ([CHOICE]). */
    val OPTIONS: List<WidgetField> = of<WidgetSpec.Choice> {
        listOf(
            f(
                "items",
                "${WidgetParser.MIN_OPTIONS} to ${WidgetParser.MAX_OPTIONS}; the tap is { args }, and the run shows the new choice",
                inner = OPTION,
                always = true,
            ) { it.items },
            f("selected", "the one chosen, from 1") { it.selected },
        )
    }

    val COUNTER: List<WidgetField> = of<WidgetSpec.Counter> {
        listOf(
            f("value", "a number; − and + run this plugin with the tap's args, a space and the new number") { it.value },
            // 1 is no step of its own.
            f("step", "1 without one") { c -> c.step.takeIf { it != 1.0 } },
            f("min") { it.min }, f("max") { it.max }, f("goal") { it.goal }, f("unit") { it.unit }, f("label") { it.label },
        )
    }

    /** One part of a share widget. */
    val PART: List<WidgetField> = of<WidgetSpec.Part> {
        listOf(
            f("label") { it.label }, f("value", "a number, 0 or more") { it.value },
            f("text", "the value in words, such as € 420") { it.text }, f("color") { it.color },
        )
    }

    val SHARE: List<WidgetField> = of<WidgetSpec.Share> {
        listOf(
            f("items", "the parts, 1 to ${WidgetParser.MAX_PARTS}", inner = PART, always = true) { it.items },
            f("value", "a few words for all of it, such as € 1,240") { it.value }, f("unit") { it.unit }, f("label") { it.label },
        )
    }

    /** One end of a trip. */
    val STOP: List<WidgetField> = of<WidgetSpec.Stop> {
        listOf(f("name") { it.name }, f("code", "a short one, such as LIS") { it.code }, f("at", "a time in seconds") { it.at })
    }

    /** A small figure under a trip. */
    val FACT: List<WidgetField> = of<WidgetSpec.Fact> { listOf(f("label") { it.label }, f("value") { it.value }) }

    val TRIP: List<WidgetField> = of<WidgetSpec.Trip> {
        listOf(
            f("from", "a name, a code or both", inner = STOP, many = false) { it.from },
            f("to", "a name, a code or both", inner = STOP, many = false) { it.to },
            f("progress", "0 to 1; without it the clock moves the trip from one time to the other") { it.progress },
            f("left", "what remains, in words") { it.left }, f("status") { it.status }, f("statusColor", "a color role") { it.statusColor },
            f("facts", "up to ${WidgetParser.MAX_FACTS}", inner = FACT) { it.facts },
        )
    }

    /** One card of a deck. */
    val DECK_CARD: List<WidgetField> = of<WidgetSpec.DeckCard> {
        listOf(
            f("title") { it.title }, f("text") { it.text }, f("back", "the words on its other side, such as an answer") { it.back },
            f("icon") { it.icon }, f("color") { it.color },
            f("button", "acts on this card; its tap needs a label", inner = CARD_BUTTON, many = false) { it.button },
        )
    }

    val DECK: List<WidgetField> = of<WidgetSpec.Deck> {
        listOf(f("items", "the cards, 1 to ${WidgetParser.MAX_DECK}; a tap turns to the next", inner = DECK_CARD, always = true) { it.items })
    }

    /**
     * The fields every [kind] widget takes: [COMMON], but a badge on buttons and switches, whose every
     * cell is a tap, and a tap on a code, which a tap shows full screen, and on a deck, which it turns.
     */
    fun commonOf(kind: WidgetKind): List<WidgetField> = when (kind) {
        WidgetKind.BUTTONS, WidgetKind.TOGGLES -> COMMON.filter { it.name != "badge" }
        WidgetKind.CODE, WidgetKind.DECK -> COMMON.filter { it.name != "tap" }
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
        WidgetKind.MEDIA -> throw IllegalArgumentException("widget: a plugin can't fill a ${kind.id} widget")
    }

    /** The fields of the tables inside [fields], at every level, in order: a list's rows, then a row's range. */
    fun innerOf(fields: List<WidgetField>): List<WidgetField> =
        fields.flatMap { it.inner + innerOf(it.inner) }

    /** The names of [fields]. */
    fun namesOf(fields: List<WidgetField>): List<String> = fields.map { it.name }
}
