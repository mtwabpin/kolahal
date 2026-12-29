// REVIEWED: no
package com.mtwabpin.kolahal.data

import kotlin.math.roundToLong

/**
 * Styled text in a log line. Invisible markers surround its styled parts. A script's `fmt.*`
 * functions put them there, or `md.log` does from Markdown.
 * - The markers are private-use characters from Unicode's plane 16.
 * - Text from outside (feeds, other apps' notifications, app names) has them removed as it comes
 *   in ([strip]), so it can't turn styling on.
 * - The log draws them. Everywhere else (notifications, status lines, Copy text, search) they are
 *   removed ([plain]).
 */
object StyledText {
    /** [TAG]: a short label on a shaded chip, in its color (`fmt.tag`). [MONO]: the terminal font alone (`fmt.mono`). New styles go at the end: stored lines keep their markers. */
    enum class Style { BOLD, ITALIC, UNDERLINE, STRIKE, CODE, TAG, MONO }

    /**
     * Colors by role, never by value. The theme picks each one, in its dark and light version,
     * so a script's colors are readable on every theme.
     */
    enum class ColorRole(val role: String) {
        ACCENT("accent"), LINK("link"), INFO("info"), MUTED("muted"), TEXT("text"), GOOD("good"), WARN(
            "warn"
        ),
        BAD("bad");

        companion object {
            fun named(role: String): ColorRole? =
                entries.firstOrNull { it.role == role.trim().lowercase() }
        }
    }

    /** A piece of a line, with its styles, its color (null means the line's own color) and the link it opens ([link]). */
    data class Span(
        val text: String,
        val styles: Set<Style>,
        val color: ColorRole? = null,
        val url: String? = null
    )

    /**
     * One line. [level] is 1 or 2 for a list item (0 for none). [prefix] is its bullet or number as
     * it shows ("•", "◦", "3."). [spans] are its pieces. A table row has [row], a bar has [meter],
     * and then no spans.
     */
    data class Line(
        val level: Int,
        val prefix: String,
        val spans: List<Span>,
        val row: Row? = null,
        val meter: Meter? = null,
        val stats: List<Stat>? = null,
        val columns: Columns? = null
    )

    /**
     * A small column chart ([columns]): each column's height from 0 to 1, or null for a slot still to
     * come (the hours left today), the labels spread along its foot, and [said]: the words for a
     * screen reader and for plain text. The last column drawn is the newest, and stands out.
     */
    data class Columns(
        val heights: List<Float?>,
        val labels: List<List<Span>>,
        val said: List<Span>,
        val newest: Boolean = true
    )

    /** One of a line of big numbers ([stats]): its value, and its label under it. */
    data class Stat(val value: List<Span>, val label: List<Span>)

    /** One cell of a table row: its pieces, and whether it lines up on the right (numbers). */
    data class Cell(val spans: List<Span>, val right: Boolean)

    /** A table row ([table]). [header] is true for a table's first row when it names the columns. */
    data class Row(val header: Boolean, val cells: List<Cell>)

    /**
     * A bar ([bar], [bars], [ranges]). It fills its track from [from] to [to] (0 to 1), in [color]
     * (null: the accent color). Bars on lines that follow each other line up in columns: [label]
     * on the left, then [start], the track, and [end].
     */
    data class Meter(
        val from: Float,
        val to: Float,
        val color: ColorRole?,
        val label: List<Span>,
        val start: List<Span>,
        val end: List<Span>
    )

    internal const val BASE = 0x10FB00
    private const val ITEM = BASE + 0x10

    // A table: a marker at the start of a line makes it a row (or the header row), and one before
    // each cell starts it, lined up on the left or the right.
    private const val ROW = BASE + 0x12
    private const val HEAD = BASE + 0x13
    internal const val CELL = BASE + 0x14
    private const val CELL_RIGHT = BASE + 0x15

    // A link: LINK, the address, LINK_TEXT, the text it shows, LINK_END.
    internal const val LINK = BASE + 0x16
    internal const val LINK_TEXT = BASE + 0x17
    private const val LINK_END = BASE + 0x18

    // A bar: a marker at the start of a line, then its numbers, then three parts before each of which
    // a CELL marker goes: the label, the text before the track and the text after it.
    internal const val METER = BASE + 0x19

    // Big numbers: a marker at the start of a line, then a CELL marker before each value and each label.
    private const val STATS = BASE + 0x1A

    // A column chart: a marker at the start of a line, then its heights, then a CELL marker before
    // its words for a screen reader and before each label.
    internal const val COLUMNS = BASE + 0x1B
    private const val COLOR = BASE + 0x20
    private const val COLOR_END = BASE + 0x2F
    internal const val LAST = COLOR_END

    /** Opens [style]. [close] ends it. */
    fun open(style: Style): String = char(BASE + style.ordinal * 2)
    fun close(style: Style): String = char(BASE + style.ordinal * 2 + 1)

    /** Put at the start of a line, it makes the line a list item of [level] 1 or 2. A numbered item's text starts with "3. ". */
    fun item(level: Int): String = char(ITEM + level.coerceIn(1, 2) - 1)

    fun wrap(style: Style, text: String): String = open(style) + text + close(style)

    fun color(color: ColorRole, text: String): String =
        char(COLOR + color.ordinal) + text + char(COLOR_END)

    /** A tag (`fmt.tag`): [text] on one line, on a chip shaded in [color]. */
    fun tag(color: ColorRole, text: String): String =
        color(color, wrap(Style.TAG, text.replace('\n', ' ')))

    /**
     * [text] as a link to [url] (`fmt.link`). The log draws it in the link color, underlined, and a
     * tap on it opens [url]. Everywhere else only [text] shows. The text is one line, and a link
     * inside it is dropped: links don't nest. [url] is checked when the line is logged ([mapLinks]).
     */
    fun link(url: String, text: String): String =
        char(LINK) + without(url, BASE..LAST).filterNot { it.isWhitespace() } + char(LINK_TEXT) +
                mapLinks(text) { null }.replace('\n', ' ') + char(LINK_END)

    /**
     * The links in [text] as they show: each one's text and address, once for each address, in
     * order. In table cells and the texts of bars too. A line's long-press menu offers them.
     */
    fun linkTexts(text: String): List<Pair<String, String>> {
        if (!has(text)) return emptyList()
        val out = LinkedHashMap<String, StringBuilder>()
        var last: String? = null
        for (line in lines(text)) {
            val spans = line.spans + line.row?.cells.orEmpty().flatMap { it.spans } +
                    line.meter?.let { it.label + it.start + it.end }
                        .orEmpty() + line.stats.orEmpty().flatMap { it.value + it.label }
            for (s in spans) {
                val url = s.url
                if (url == null) {
                    last = null; continue
                }
                val shown = out.getOrPut(url) { StringBuilder() }
                // The pieces of one link (its bold part, then the rest) read as one text.
                if (url == last || shown.isEmpty()) shown.append(s.text)
                last = url
            }
            last = null
        }
        return out.map { (url, shown) -> shown.toString().trim() to url }
    }

    /**
     * [text] with each link's address replaced by what [keep] returns for it. When [keep] returns
     * null, the link goes and its text stays, as plain text. A link with no text part loses its
     * marker, so its address shows as plain text and opens nothing.
     */
    fun mapLinks(text: String, keep: (String) -> String?): String {
        if (!has(text)) return text
        val out = StringBuilder(text.length)
        val sep = char(LINK_TEXT)
        // The open link was taken away: its end marker goes too.
        var dropEnd = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val size = Character.charCount(cp)
            when (cp) {
                LINK -> {
                    val lineEnd = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                    val at = text.indexOf(sep, i + size)
                    if (at in 0 until lineEnd) {
                        val kept = keep(text.substring(i + size, at))
                        if (kept != null) out.append(char(LINK)).append(without(kept, BASE..LAST))
                            .append(sep) else dropEnd = true
                        i = at + sep.length
                        continue
                    }
                }

                LINK_END -> if (dropEnd) dropEnd = false else out.appendCodePoint(cp)
                else -> out.appendCodePoint(cp)
            }
            i += size
        }
        return out.toString()
    }

    /** One line per item, numbered 1., 2., … if [numbered], or else bulleted. */
    fun list(items: List<String>, numbered: Boolean, level: Int = 1): String =
        items.mapIndexed { i, s -> item(level) + (if (numbered) "${i + 1}. " else "") + s }
            .joinToString("\n")

    /** The most columns and rows a table keeps ([table]). More rows end with a "+N more" line. The same row limit holds for [bars] and [ranges]. */
    const val TABLE_COLUMNS = 8
    const val TABLE_ROWS = 50

    /**
     * A table, one line per row, for a body (`fmt.table`).
     * - [header]: the first row names the columns.
     * - [align]: one letter for each column, `l` or `r` (for numbers). Columns after the last letter are on the left.
     * - A cell is one line: a line break in it becomes a space. Markers of other tables and of bars in a cell are dropped.
     * - Up to [TABLE_COLUMNS] columns and [TABLE_ROWS] rows (besides the header).
     */
    fun table(rows: List<List<String>>, header: Boolean, align: String = ""): String {
        if (rows.isEmpty()) return ""
        val columns = rows.maxOf { it.size }.coerceIn(1, TABLE_COLUMNS)
        val kept = rows.take(TABLE_ROWS + if (header) 1 else 0)
        val lines = kept.mapIndexed { i, row ->
            char(if (header && i == 0) HEAD else ROW) + (0 until columns).joinToString("") { c ->
                val right = align.getOrNull(c)?.lowercaseChar() == 'r'
                char(if (right) CELL_RIGHT else CELL) + part(row.getOrNull(c).orEmpty())
            }
        }
        return withMore(lines, rows.size - kept.size)
    }

    private fun withMore(lines: List<String>, more: Int) =
        (if (more > 0) lines + "+$more more" else lines).joinToString("\n")

    /** A piece of a row or a bar: one line, without the markers that start rows, cells or bars. */
    private fun part(text: String): String =
        without(without(withoutBars(text), ROW..CELL_RIGHT), STATS..COLUMNS).replace('\n', ' ')

    /** [text] without bars: each bar marker goes with its numbers (up to its first part or the line's end). */
    private fun withoutBars(text: String): String {
        if (!has(text)) return text
        val meter = char(METER)
        val cell = char(CELL)
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val at = text.indexOf(meter, i)
            if (at < 0) {
                out.append(text, i, text.length)
                break
            }
            out.append(text, i, at)
            val ends = listOf(text.indexOf(cell, at), text.indexOf('\n', at)).filter { it >= 0 }
            i = ends.minOrNull() ?: text.length
        }
        return out.toString()
    }

    private fun without(text: String, markers: IntRange): String {
        if (!has(text)) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp !in markers) out.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    /**
     * A bar line, filled from [from] to [to] (each 0 to 1), with [label], [start] and [end] around
     * its track. Bars on lines that follow each other share their columns.
     */
    fun meter(
        from: Double,
        to: Double,
        color: ColorRole?,
        label: String = "",
        start: String = "",
        end: String = ""
    ): String {
        val a = from.fraction()
        val b = maxOf(a, to.fraction())
        return char(METER) + "${number(a)},${number(b)},${color?.role.orEmpty()}" +
                listOf(label, start, end).joinToString("") { char(CELL) + part(it) }
    }

    /** `fmt.bar(value, { max, color })`: one bar, [value] out of [max], as wide as the line. */
    fun bar(value: Double, max: Double = 1.0, color: ColorRole? = null): String =
        meter(0.0, share(value, 0.0, max), color)

    /** The most numbers a line of big numbers keeps ([stats]). */
    const val STATS_MAX = 5

    /**
     * `fmt.stats(items)`: a line of big numbers for a body, each `value` with its `label` under it.
     * The first is big, the rest smaller. Up to [STATS_MAX]; more are left out. Each value and
     * label is one line.
     */
    fun stats(items: List<Pair<String, String>>): String {
        if (items.isEmpty()) return ""
        return char(STATS) + items.take(STATS_MAX).joinToString("") { (value, label) ->
            char(CELL) + part(value) + char(CELL) + part(capitalized(label))
        }
    }

    /**
     * [text] with its first letter a capital, as a label that stands on its own starts: "unlocks
     * today" is "Unlocks today". Styles and a link's address are skipped. A text whose first visible
     * character is no small letter stays as it is ("3 days ago", "(beta)"), and so does a first word
     * with a capital or a digit inside ("iOS", "macOS", "eSIM", "v1.2"), with a dot inside (a domain,
 * "aqicn.org"), or a unit symbol ("km/h", "kg").
     * A text that starts with a tag's chip (`fmt.tag`) stays as it is too: the chip's words are a
     * name as written ("nightly", "rust"), and the words after it don't start the label.
     */
    fun capitalized(text: String): String {
        var i = 0
        var address = false
        var tag = false
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val n = Character.charCount(cp)
            when {
                cp == LINK -> address = true
                cp == LINK_TEXT -> address = false
                cp == TAG_OPEN -> tag = true
                cp == TAG_CLOSE -> tag = false
                address || cp in BASE..LAST || Character.isWhitespace(cp) -> {}
                tag -> return text
                !Character.isLowerCase(cp) -> return text
                hasCapitalInside(text, i) -> return text
                hasDigit(text, i) -> return text
                hasDotInside(text, i) -> return text
                unitLike(text, i) -> return text
                else -> return text.substring(
                    0,
                    i
                ) + String(Character.toChars(Character.toTitleCase(cp))) + text.substring(i + n)
            }
            i += n
        }
        return text
    }

    /** The markers that open and close a tag's chip ([tag]), which [capitalized] leaves as written. */
    private val TAG_OPEN = BASE + Style.TAG.ordinal * 2
    private val TAG_CLOSE = TAG_OPEN + 1

    /** Whether the word that starts at [from] in [text] has a capital after its first letter: a name written so ("iOS", "macOS", "eBay"). */
    private fun hasCapitalInside(text: String, from: Int): Boolean =
        text.substring(from).takeWhile { it.isLetterOrDigit() }.drop(1).any { it.isUpperCase() }

    /**
     * Whether the word that starts at [from] in [text] has a dot between its letters: a domain or a
     * file name ("aqicn.org", "explainxkcd.com", "init.lua"), written as it is. A dot at its end ends a
     * sentence.
     */
    private fun hasDotInside(text: String, from: Int): Boolean =
        DOTTED.containsMatchIn(text.substring(from).takeWhile { !it.isWhitespace() })

    /** A word's start with a dot between letters or digits: "aqicn.o". */
    private val DOTTED = Regex("""^\p{L}[\p{L}\p{N}-]*\.[\p{L}\p{N}]""")

    /** Whether the word that starts at [from] in [text] has a digit: a version or a code ("v1.2", "x86"). */
    private fun hasDigit(text: String, from: Int): Boolean =
        text.substring(from).takeWhile { it.isLetterOrDigit() }.any { it.isDigit() }

    /**
     * Whether [text] from [from] on is a unit, which keeps its small letters as everywhere else: a
     * unit symbol and nothing more ("kg", "mph"), or a first word with a slash ("km/h", "m/s per day").
     * A label that only starts with such a word is a label: "in 3 days" is "In 3 days".
     */
    private fun unitLike(text: String, from: Int): Boolean {
        val word = text.substring(from).takeWhile { it.isLetter() || it == '/' }
        return '/' in word || word in UNITS && text.substring(from + word.length)
            .none { it.isLetterOrDigit() }
    }

    /** Unit symbols written in small letters. */
    private val UNITS = setOf(
        "mm",
        "cm",
        "m",
        "km",
        "mi",
        "ft",
        "in",
        "mg",
        "g",
        "kg",
        "lb",
        "lbs",
        "oz",
        "ml",
        "l",
        "kcal",
        "cal",
        "kj",
        "mph",
        "kph",
        "kmh",
        "ms",
        "s",
        "min",
        "h",
        "hr",
        "hrs",
        "kb",
        "mb",
        "gb",
        "tb",
        "kbps",
        "mbps",
        "gbps",
        "hz",
        "khz",
        "mhz",
        "ghz",
        "mah",
        "wh",
        "kwh",
        "bpm",
        "rpm",
        "psi",
        "hpa",
        "mbar",
        "ppm",
        "dpi",
        "px",
        "dp",
        "sp",
        "pt",
        "fps",
    )

    /** The most columns a column chart keeps ([columns]): the newest ones. */
    const val COLUMNS_MAX = 62

    /**
     * A small column chart of [values], the oldest first, on one scale from 0 to the largest.
     * - [labels] spread along its foot: for the hours of a day "00", "06", "12", "18", or the first
     *   day and "Today".
     * - [said] is what a screen reader says, and what plain text keeps: the chart has no words.
     * - Up to [COLUMNS_MAX] columns, the newest; the last one stands out, unless [newest] is false
     *   (a day that is over: none of its hours is "now").
     * - [slots]: how many columns the chart has room for. Past [values], the slots stay empty: the
     *   hours still to come today keep their places, so 00 to 24 runs along the whole width.
     */
    fun columns(
        values: List<Double>,
        labels: List<String>,
        said: String,
        slots: Int = values.size,
        newest: Boolean = true
    ): String {
        if (values.isEmpty()) return ""
        val kept = values.takeLast(COLUMNS_MAX)
        val top = kept.maxOf { it.takeIf(Double::isFinite) ?: 0.0 }
        val empty = (slots.coerceAtMost(COLUMNS_MAX) - kept.size).coerceAtLeast(0)
        val heights = kept.map {
            number(
                (share(
                    it,
                    0.0,
                    top
                ) * 1000).roundToLong() / 1000.0
            )
        } + List(empty) { "" }
        // "=" before the heights: no column stands out.
        return char(COLUMNS) + (if (newest) "" else "=") + heights.joinToString(",") +
                char(CELL) + part(said) + labels.joinToString("") { char(CELL) + part(it) }
    }

    /** A row of [bars]: its [label], its [value], and the text after its bar (by default the value with the unit). */
    data class BarRow(val label: String, val value: Double, val text: String? = null)

    /**
     * `fmt.bars(rows, opts)`: one bar for each row, all on one scale from 0 to [max] (by default the
     * largest value), so the rows compare at a glance. Up to [TABLE_ROWS] rows.
     */
    fun bars(
        rows: List<BarRow>,
        max: Double? = null,
        color: ColorRole? = null,
        unit: String = ""
    ): String {
        if (rows.isEmpty()) return ""
        val top = max ?: rows.maxOf { it.value.takeIf(Double::isFinite) ?: 0.0 }
        val kept = rows.take(TABLE_ROWS)
        return withMore(kept.map { r ->
            meter(
                0.0,
                share(r.value, 0.0, top),
                color,
                r.label,
                end = r.text ?: (number(r.value) + unit)
            )
        }, rows.size - kept.size)
    }

    /** A row of [ranges]: its [label], from [low] to [high], and the texts on each side (by default the numbers with the unit). */
    data class RangeRow(
        val label: String,
        val low: Double,
        val high: Double,
        val lowText: String? = null,
        val highText: String? = null
    )

    /**
     * `fmt.ranges(rows, opts)`: for each row, a bar from its low to its high, all on one scale from
     * [min] to [max] (by default the lowest low and the highest high). For a forecast's days, each
     * day's low to high. Up to [TABLE_ROWS] rows.
     */
    fun ranges(
        rows: List<RangeRow>,
        min: Double? = null,
        max: Double? = null,
        color: ColorRole? = null,
        unit: String = ""
    ): String {
        if (rows.isEmpty()) return ""
        val finite = { d: Double -> d.takeIf(Double::isFinite) }
        val bottom = min ?: rows.mapNotNull { finite(minOf(it.low, it.high)) }.minOrNull() ?: 0.0
        val top = max ?: rows.mapNotNull { finite(maxOf(it.low, it.high)) }.maxOrNull() ?: 1.0
        val kept = rows.take(TABLE_ROWS)
        return withMore(kept.map { r ->
            val (lo, hi) = if (r.low <= r.high) r.low to r.high else r.high to r.low
            val (loText, hiText) = if (r.low <= r.high) r.lowText to r.highText else r.highText to r.lowText
            meter(
                share(lo, bottom, top),
                share(hi, bottom, top),
                color,
                r.label,
                loText ?: (number(lo) + unit),
                hiText ?: (number(hi) + unit)
            )
        }, rows.size - kept.size)
    }

    /** Where [value] falls between [low] and [high], from 0 to 1. Nothing to scale (no range, not a number) is 0. */
    private fun share(value: Double, low: Double, high: Double): Double =
        if (!(high > low) || !value.isFinite()) 0.0 else ((value - low) / (high - low)).fraction()

    private fun Double.fraction(): Double = if (isNaN()) 0.0 else coerceIn(0.0, 1.0)

    /** A number as people write it: 42, 3.5, 0.125. At most three decimals. */
    fun number(d: Double): String {
        if (!d.isFinite()) return d.toString()
        if (kotlin.math.abs(d) >= 1e12) return "%.0f".format(java.util.Locale.ROOT, d)
        val rounded = (d * 1000).roundToLong() / 1000.0
        return if (rounded % 1.0 == 0.0 && kotlin.math.abs(rounded) < 9e15) rounded.toLong()
            .toString() else rounded.toString()
    }

    /** Whether [text] holds a table row or a bar: lines the log draws under the text ([splitAtBlocks]). */
    fun hasBlock(text: String): Boolean = has(text) && text.split('\n').any { isBlock(it) }

    private fun isRow(line: String): Boolean =
        line.length >= 2 && line.codePointAt(0).let { it == ROW || it == HEAD }

    private fun isMeter(line: String): Boolean = line.length >= 2 && line.codePointAt(0) == METER

    private fun isStats(line: String): Boolean = line.length >= 2 && line.codePointAt(0) == STATS

    private fun isColumns(line: String): Boolean =
        line.length >= 2 && line.codePointAt(0) == COLUMNS

    private fun isBlock(line: String): Boolean =
        isRow(line) || isMeter(line) || isStats(line) || isColumns(line)

    /**
     * [body] split before its first table row or bar: the text above it, and the rest (the tables,
     * the bars and anything after them), or null with neither. The log draws the first part as text
     * and the rest below it.
     */
    fun splitAtBlocks(body: String): Pair<String, String?> {
        if (!has(body)) return body to null
        val lines = body.split('\n')
        val first = lines.indexOfFirst { isBlock(it) }
        if (first < 0) return body to null
        return lines.take(first).joinToString("\n") to lines.drop(first).joinToString("\n")
    }

    private fun char(codePoint: Int) = String(Character.toChars(codePoint))

    /** Whether [text] may hold a marker. Every marker is a surrogate pair that starts with this character. */
    fun has(text: String): Boolean = text.indexOf(HIGH) >= 0

    private val HIGH = Character.highSurrogate(BASE)

    /** An SQLite GLOB pattern that any text with a marker in it matches. */
    val GLOB: String = "*[${char(BASE)}-${char(LAST)}]*"

    private val NUMBER = Regex("^(\\d{1,4}[.)]) ")

    /**
     * [text] as lines of styled pieces. A style left open (in a string cut short) ends with the text.
     * A stray marker, or half of one, is dropped.
     */
    fun lines(text: String): List<Line> {
        val out = ArrayList<Line>()
        val on = LinkedHashSet<Style>()
        // Colors nest: the innermost one shows, and closing it brings back the one around it.
        val colors = ArrayDeque<ColorRole>()
        for (raw in text.split('\n')) {
            if (isStats(raw)) {
                out += Line(0, "", emptyList(), stats = statsOf(raw))
                continue
            }
            if (isColumns(raw)) {
                out += Line(0, "", emptyList(), columns = columnsOf(raw))
                continue
            }
            if (isMeter(raw)) {
                out += Line(0, "", emptyList(), meter = meterOf(raw))
                continue
            }
            var level = 0
            var spans = ArrayList<Span>()
            val run = StringBuilder()
            // The open link's address, and the address being read (from LINK up to LINK_TEXT).
            var url: String? = null
            var address: StringBuilder? = null
            fun flush() {
                if (run.isNotEmpty()) spans += Span(
                    run.toString(),
                    on.toSet(),
                    colors.lastOrNull(),
                    url
                )
                run.clear()
            }
            // A table row: its cells so far, and whether the open cell is on the right.
            val header = isRow(raw) && raw.codePointAt(0) == HEAD
            val cells = if (isRow(raw)) ArrayList<Cell>() else null
            var right: Boolean? = null
            fun endCell() {
                flush()
                // No more cells than [table] writes: a text from outside can hold any number of cell markers.
                right?.let { if (cells != null && cells.size < TABLE_COLUMNS) cells.add(Cell(spans, it)) }
                spans = ArrayList()
                // A style, color or link doesn't carry from one cell into the next.
                on.clear()
                colors.clear()
                url = null
            }

            var i = 0
            while (i < raw.length) {
                val cp = raw.codePointAt(i)
                val size = Character.charCount(cp)
                val reading = address
                when {
                    reading != null -> if (cp == LINK_TEXT) {
                        url = reading.toString()
                        address = null
                    } else reading.appendCodePoint(cp)

                    cp in BASE..LAST -> {
                        val n = cp - BASE
                        when {
                            n < Style.entries.size * 2 -> {
                                flush()
                                val style = Style.entries[n / 2]
                                if (n % 2 == 0) on += style else on -= style
                            }

                            cp == ITEM || cp == ITEM + 1 -> if (i == 0) level = cp - ITEM + 1
                            cp == CELL || cp == CELL_RIGHT -> if (cells != null) {
                                endCell()
                                right = cp == CELL_RIGHT
                            }

                            cp == LINK -> {
                                flush(); url = null; address = StringBuilder()
                            }

                            cp == LINK_END -> {
                                flush(); url = null
                            }

                            cp == COLOR_END -> {
                                flush(); colors.removeLastOrNull()
                            }

                            cp >= COLOR && cp < COLOR + ColorRole.entries.size -> {
                                flush(); colors.addLast(ColorRole.entries[cp - COLOR])
                            }
                        }
                    }
                    // Half a marker, from a string cut in the middle of one.
                    size == 1 && Character.isSurrogate(raw[i]) -> Unit
                    else -> run.appendCodePoint(cp)
                }
                i += size
            }
            // A row mark with no cell after it (a string cut short, or text from outside) makes no row: its text is an ordinary line.
            if (cells != null && right != null) {
                endCell()
                out += Line(0, "", emptyList(), Row(header, cells))
                continue
            }
            flush()
            if (level == 0) {
                out += Line(0, "", spans)
                continue
            }
            // A numbered item's "3. " becomes its prefix. A bulleted item gets a bullet.
            val first = spans.firstOrNull()
            val number = first?.let { NUMBER.find(it.text) }
            if (first != null && number != null) {
                val rest = first.text.substring(number.range.last + 1)
                out += Line(
                    level,
                    number.groupValues[1],
                    listOfNotNull(
                        first.copy(text = rest).takeIf { rest.isNotEmpty() }) + spans.drop(1)
                )
            } else {
                out += Line(level, if (level == 1) "•" else "◦", spans)
            }
        }
        return out
    }

    /** A line of big numbers ([stats]) read back: each value with its label. */
    private fun statsOf(raw: String): List<Stat> {
        val parts = raw.substring(Character.charCount(STATS)).split(char(CELL)).drop(1)
        fun spans(part: String) =
            if (part.isEmpty()) emptyList() else lines(part).firstOrNull()?.spans ?: emptyList()
        return parts.chunked(2).take(STATS_MAX)
            .map { Stat(spans(it[0]), spans(it.getOrElse(1) { "" })) }
    }

    /** A column chart ([columns]) read back. A height it can't read is 0. */
    private fun columnsOf(raw: String): Columns {
        val parts = raw.substring(Character.charCount(COLUMNS)).split(char(CELL))
        // "=" first: no column stands out. An empty entry is a slot still to come.
        val newest = !parts[0].startsWith("=")
        val heights = parts[0].removePrefix("=").split(',').take(COLUMNS_MAX)
            .map {
                if (it.isEmpty()) null else it.toFloatOrNull()?.takeIf { h -> !h.isNaN() }
                    ?.coerceIn(0f, 1f) ?: 0f
            }

        fun spans(part: String) =
            if (part.isEmpty()) emptyList() else lines(part).firstOrNull()?.spans ?: emptyList()
        return Columns(
            heights,
            parts.drop(2).take(COLUMNS_MAX).map(::spans),
            spans(parts.getOrElse(1) { "" }),
            newest
        )
    }

    /** A bar line ([meter]) read back. Numbers it can't read make an empty bar. */
    private fun meterOf(raw: String): Meter {
        val parts = raw.substring(Character.charCount(METER)).split(char(CELL))
        val numbers = parts[0].split(',')
        val from =
            numbers.getOrNull(0)?.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(0f, 1f) ?: 0f
        val to = numbers.getOrNull(1)?.toFloatOrNull()?.takeIf { !it.isNaN() }?.coerceIn(from, 1f)
            ?: from
        val color = numbers.getOrNull(2)?.takeIf { it.isNotEmpty() }?.let(ColorRole::named)
        fun spans(i: Int) =
            parts.getOrNull(i)?.takeIf { it.isNotEmpty() }?.let { lines(it).firstOrNull()?.spans }
                ?: emptyList()
        return Meter(from, to, color, spans(1), spans(2), spans(3))
    }

    /** [text] with every marker removed and nothing put in its place, and links without their addresses. Used for text from outside. */
    fun strip(text: String): String {
        if (!has(text)) return text
        val out = StringBuilder(text.length)
        var address = false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            when {
                cp == LINK -> address = true
                cp == LINK_TEXT || cp == '\n'.code -> {
                    address = false; if (cp == '\n'.code) out.append('\n')
                }

                address || cp in BASE..LAST -> Unit
                else -> out.appendCodePoint(cp)
            }
            i += Character.charCount(cp)
        }
        return out.toString()
    }

    /**
     * [text] with a `�` for each marker, and everything else as it is: for text that must show whole,
     * such as a plugin's code. A link marker in it would hide the rest of its line, and [strip] would
     * drop what the marker hides.
     */
    fun shown(text: String): String {
        if (!has(text)) return text
        return buildString(text.length) {
            text.codePoints().forEach { cp -> if (cp in BASE..LAST) append('\uFFFD') else appendCodePoint(cp) }
        }
    }

    /**
     * [text] as plain text, as it reads: no styles or link addresses, list items with their bullet
     * or number, and table cells and the texts of a bar separated by tabs. A bar with no text is left out.
     */
    fun plain(text: String): String {
        if (!has(text)) return text
        return lines(text).mapNotNull { line ->
            blockWords(line) ?: (itemStart(line) + words(line.spans)).takeIf { !isBlockLine(line) }
        }.joinToString("\n")
    }

    private fun words(spans: List<Span>) = spans.joinToString("") { it.text }

    private fun isBlockLine(line: Line) =
        line.row != null || line.meter != null || line.stats != null || line.columns != null

    /**
     * The words of a table row, a bar or a line of big numbers, as plain text. Null for any other
     * line, and for a bar or a line of numbers with no text: such a line is left out.
     */
    private fun blockWords(line: Line): String? {
        // A table row: its cells, separated by tabs, so a copied table pastes into a spreadsheet.
        line.row?.let { row -> return row.cells.joinToString("\t") { c -> words(c.spans) } }
        line.meter?.let { m ->
            return listOf(m.label, m.start, m.end).map(::words).filter { it.isNotEmpty() }
                .joinToString("\t").ifEmpty { null }
        }
        line.stats?.let { s ->
            return s.joinToString(" · ") {
                listOf(
                    words(it.value),
                    words(it.label)
                ).filter(String::isNotEmpty).joinToString(" ")
            }.ifEmpty { null }
        }
        line.columns?.let { c -> return words(c.said).ifEmpty { null } }
        return null
    }

    /** What a list item starts with, as plain text: its bullet or number, further in at the second level. Nothing for any other line. */
    private fun itemStart(line: Line): String = when (line.level) {
        0 -> ""
        1 -> "${line.prefix} "
        else -> "  ${line.prefix} "
    }

    // ---- styled text outside the log ---------------------------------------------------------

    /** The styles [inline] keeps, in the order it writes them. A color is kept too. */
    private val INLINE = listOf(Style.BOLD, Style.ITALIC, Style.UNDERLINE, Style.STRIKE, Style.MONO)

    /** The styles [inline] keeps with `tags`: those of [INLINE], and a tag last. */
    private val INLINE_TAGS = INLINE + Style.TAG

    /** A piece of [inline] text: its words, the styles it keeps and its color. */
    private data class Run(val text: String, val styles: List<Style>, val color: ColorRole?) {
        val styled get() = styles.isNotEmpty() || color != null
    }

    /**
     * [text] as runs: what it shows, in order, each piece with the styles [inline] keeps ([kept]).
     * - Pieces that follow each other with the same styles are one run. So two tags of one color
     *   with nothing between them are one tag.
     * - A line break is plain text. So is a list item's bullet or number, and all of a table row,
     *   a bar and a line of big numbers. The words are those of [plain].
     */
    private fun runs(text: String, kept: List<Style> = INLINE): List<Run> {
        val out = ArrayList<Run>()
        fun add(words: String, styles: List<Style> = emptyList(), color: ColorRole? = null) {
            if (words.isEmpty()) return
            val last = out.lastOrNull()
            if (last != null && last.styles == styles && last.color == color) out[out.lastIndex] =
                last.copy(text = last.text + words)
            else out += Run(words, styles, color)
        }

        var first = true
        for (line in lines(text)) {
            val block = if (isBlockLine(line)) blockWords(line) ?: continue else null
            if (!first) add("\n")
            first = false
            if (block != null) {
                add(block)
                continue
            }
            add(itemStart(line))
            for (span in line.spans) add(
                span.text,
                kept.filter { it in span.styles },
                span.color
            )
        }
        return out
    }

    /** [runs] as text with markers. Each styled run opens and closes its own styles, so nothing is left open. */
    private fun marked(runs: List<Run>, maxRuns: Int): String {
        val out = StringBuilder()
        var styled = 0
        for (run in runs) {
            // Past the limit a run keeps its words and loses its styles.
            if (!run.styled || styled >= maxRuns) {
                out.append(run.text)
                continue
            }
            styled++
            run.color?.let { out.append(char(COLOR + it.ordinal)) }
            run.styles.forEach { out.append(open(it)) }
            out.append(run.text)
            run.styles.asReversed().forEach { out.append(close(it)) }
            if (run.color != null) out.append(char(COLOR_END))
        }
        return out.toString()
    }

    /**
     * [text] with only the styles that text outside the log may have: bold, italic, underline,
     * strike, the terminal font and the color roles. A widget's text is kept so.
     * - A link, a tag, a code chip, a table, a bar and a line of big numbers lose their marks and
     *   keep their words. A link's address goes. What the text shows is what [plain] gives.
     * - With [tags], a tag keeps its mark: a list row's texts draw it on its chip (`fmt.tag`).
     * - The first [maxRuns] styled pieces keep their styles. Later ones keep their words only, so
     *   the markers can't make a short text long.
     * - The result is in one fixed form: every styled piece opens and closes its own styles. So
     *   this gives the same text when it is run again on its own result.
     */
    fun inline(text: String, maxRuns: Int = 32, tags: Boolean = false): String =
        if (!has(text)) text else marked(runs(text, if (tags) INLINE_TAGS else INLINE), maxRuns)

    /**
     * The first [max] characters that [text] shows, with its [inline] styles. A longer text ends
     * in "…" in the place of its [max]th character. Markers are not counted.
     * - No style is left open, and the cut never ends in half an emoji.
     * - A text with markers comes back in [inline]'s form, whether it was cut or not: with [tags],
     *   the form that keeps its tags.
     */
    fun take(text: String, max: Int, tags: Boolean = false): String {
        if (!has(text)) return if (text.length <= max) text else text.takeWhole(max - 1) + "…"
        val all = runs(text, if (tags) INLINE_TAGS else INLINE)
        if (all.sumOf { it.text.length } <= max) return marked(all, Int.MAX_VALUE)
        val kept = ArrayList<Run>()
        var left = (max - 1).coerceAtLeast(0)
        for (run in all) {
            if (run.text.length <= left) {
                kept += run
                left -= run.text.length
                continue
            }
            val start = run.text.takeWhole(left)
            // With nothing of this run kept, the "…" goes with the run before it.
            val last = kept.lastOrNull()
            if (start.isEmpty() && last != null) kept[kept.lastIndex] =
                last.copy(text = last.text + "…") else kept += run.copy(text = "$start…")
            break
        }
        return marked(kept, Int.MAX_VALUE)
    }

    /** True when [text] holds a marker of any kind. Plain text that only looks like one ([has]) does not count. */
    fun hasMarker(text: String): Boolean {
        if (!has(text)) return false
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            if (cp in BASE..LAST) return true
            i += Character.charCount(cp)
        }
        return false
    }
}
