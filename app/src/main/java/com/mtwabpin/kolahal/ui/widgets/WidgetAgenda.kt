// LAST_UPDATED: [2026-12-24 Thu 12:24]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.CardMenu
import com.mtwabpin.kolahal.ui.home.colorOf
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.rememberStartPress
import com.mtwabpin.kolahal.ui.startPress
import com.mtwabpin.kolahal.ui.withText
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSizes
import com.mtwabpin.kolahal.widgets.WidgetSpec
import com.mtwabpin.kolahal.widgets.WidgetTap
import com.mtwabpin.kolahal.widgets.cardBadge
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import androidx.compose.ui.platform.LocalLocale

// ---- agenda ---------------------------------------------------------------------------------

/**
 * Whether Kolahal writes a time of day in 24-hour form: its own setting, which the header and the
 * log follow too. It is read again when a setting changes.
 */
@Composable
internal fun rememberClock24(): Boolean {
    val context = LocalContext.current.applicationContext
    val config = remember(context) { Config.get(context) }
    val version by config.version.collectAsStateWithLifecycle()
    return remember(config, version) { config[Keys.CLOCK_24H] }
}

/** Height of a day's heading and of the "+3 more" line, in dp. A larger font makes the heading taller ([WidgetWords.textRowDp]). */
private const val AGENDA_HEAD_DP = 16
private const val AGENDA_MORE_DP = 20

/**
 * The least height of an event's own line under a heading, in dp: one line of text, or two in a
 * narrow box. A larger font makes it as tall as its text, when that is taller.
 */
private const val AGENDA_LINE_DP = 28
private const val AGENDA_NARROW_LINE_DP = 32

/** Under this width an event has its time under its title, not beside it. */
private val AGENDA_NARROW = 120.dp

/** From this width an event has its place at its end. In a tall card it is under the title, where every event still fits so ([AgendaBody]). */
private val AGENDA_PLACES = 200.dp

/**
 * `agenda`: events under "Today", "Tomorrow" and dates, as many as fit, then "+3 more". On a plugin's
 * page ([LocalOnPage]), every event, and the card as tall as they need ([pageAgendaDp]).
 * - Kolahal writes the times, in the form the setting says, and drops an event when it has ended.
 *   That happens on the minute's tick ([rememberNow]), with no run of the script and no tick of
 *   its own.
 * - An event is one line: its time, a dot in its color if it has one, its title, and its place at its end in a
 *   box that has room. An event that can be tapped is 44 dp tall ([TAP_ROW_DP]), others 32 dp.
 *   With a larger font, rows and headings are as tall as their text ([WidgetWords.textRowDp]).
 * - A day's heading ("TODAY") is at the top of its first event's row, in the card's color, darker
 *   where that would be faint ([smallInk]). That row is as tall as a tap row needs, or as the
 *   heading and the event's line need, whichever is more: 44 dp. So a 4x2 card has two events
 *   of today and one of tomorrow, as the mockup has them, and every event keeps a 44 dp tap. A
 *   tap on the heading is a tap on that event.
 * - "+3 more" is the line under the events, or with [cardLayouts] ends the first day's heading where that
 *   line would cost an event or has no room, as on a 4x1 card ([AgendaMore]).
 * - With nothing to show it says the description's `empty` text, under the card's icon ([EmptyCard]).
 * - The Now look draws what is on now, the free time and what is next ([NowAgenda]), for [box].
 * - The card's badge ([cardBadge]) is at the end of the first day's heading; in the dated looks
 *   ([DatedAgenda]) at the top end. It goes where it would meet an event ([BadgedLine]). A small
 *   card, a card that is one shape and the Now look, which has no name line, have none.
 */
@Composable
internal fun AgendaBody(spec: WidgetSpec.Agenda, onTap: ((WidgetTap) -> Unit)?, box: WidgetSizes.Box) {
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val clock24 = rememberClock24()
    val days = remember(spec, minute, zone, clock24) {
        WidgetWords.agenda(
            spec,
            minute.time / 1000,
            zone,
            clock24
        )
    }
    // Undo for a todo ticked on Kolahal's Agenda card, which has no name line to hold it. The last one
    // ticked leaves the card empty, and its Undo is there too.
    UndoCornerIf(LocalAgendaPlans.current, roleColor(spec.base)) {
        when {
            days.isNotEmpty() -> DrawnAgenda(spec, days, minute.time, zone, clock24, onTap, box)
            // On the widgets page, the card's icon and its words ([EmptyCard]); on a plugin's page, its words.
            LocalOnPage.current -> QuietLine(spec.empty ?: WidgetWords.NO_EVENTS, small = box == WidgetSizes.Box.SMALL)
            else -> EmptyCard(spec.empty ?: WidgetWords.NO_EVENTS, null, spec.base.icon, box, roleColor(spec.base), shownBadge(spec, box))
        }
    }
}

/** Whether the agenda is Kolahal's Agenda card with reminders and todos among its events, so a tick needs its Undo ([LocalListUndo]). */
internal val LocalAgendaPlans = compositionLocalOf { false }

/** The [days] of an agenda with something to show ([AgendaBody]), at [nowMs], in the card's look. */
@Composable
private fun DrawnAgenda(
    spec: WidgetSpec.Agenda,
    days: List<WidgetWords.AgendaDay>,
    nowMs: Long,
    zone: ZoneId,
    clock24: Boolean,
    onTap: ((WidgetTap) -> Unit)?,
    box: WidgetSizes.Box,
) {
    val look = LocalWidgetLook.current
    if (look == WidgetLook.NOW) {
        NowAgenda(spec, nowMs / 1000, zone, clock24, box, onTap)
        return
    }
    val badge = spec.cardBadge.takeUnless { box == WidgetSizes.Box.SMALL || LocalCardShaped.current }
    if (look == WidgetLook.BOLD || look == WidgetLook.SPLIT || look == WidgetLook.SHAPE) {
        DatedAgenda(look, days, nowMs, zone, clock24, roleColor(spec.base), onTap, badge)
        return
    }
    val color = roleColor(spec.base)
    val muted = lookColors().muted
    val onPage = LocalOnPage.current
    // The events are in the one card, as a list's rows are: no tile each, no line between them.
    // A day's heading is small text: in the card's color, darker where it would be faint on the card ([smallInk]).
    val card = lookColors(look, color).card
    val heading = smallInk(color, card)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (!onPage && NarrowCard.isNarrow(maxWidth, maxHeight)) {
            NarrowAgenda(days, badge, color, heading, maxWidth.value, onTap)
            return@BoxWithConstraints
        }
        val narrow = maxWidth < AGENDA_NARROW
        val places = maxWidth >= AGENDA_PLACES
        val heightDp = maxHeight.value.toInt()
        val total = days.sumOf { it.lines.size }
        val moreDp = AGENDA_MORE_DP
        // A tall card two cells wide has the places under the titles, where every event still fits with them.
        // Their titles take two lines, where every event fits with those too.
        val tall = listForm(maxWidth, maxHeight, onPage) == ListForm.TALL
        val wheres = days.any { day -> day.lines.any { it.event.where != null } }
        fun fits(rows: AgendaRows) = tall && days.sumOf { rows.headedDp + (it.lines.size - 1) * rows.rowDp } <= heightDp
        val roomy = agendaRows(days, narrow, places = wheres, titleLines = 2)
        val placed = agendaRows(days, narrow, places = true)
        val titleLines = if (fits(roomy)) 2 else 1
        val under = wheres && (titleLines == 2 || fits(placed))
        val (rowDp, headedDp, headDp) = if (titleLines == 2) roomy else if (under) placed else agendaRows(days, narrow)
        // Room for the first heading and "+3 more" on one line, 8 dp apart.
        val headingDp = if (!cardLayouts) 0.dp else widestText(listOf(days.first().label.uppercase()), dayHeadingStyle()) +
            widestText(listOf("+$total more"), MaterialTheme.typography.labelMedium) + 8.dp
        // On a plugin's page, every event: the card is as tall as they need ([pageAgendaDp]).
        val (shown, inHeading) = if (LocalOnPage.current) AgendaMore.Shown(total, false) else AgendaMore.shown(
            days.map { it.lines.size },
            heightDp,
            headedDp - rowDp,
            rowDp,
            moreDp,
            headingFits = cardLayouts && headingDp <= maxWidth
        )
        // The time column is as wide as the longest time in this form, so the titles line up.
        val timeWidth = if (saysPlace(days)) 68.dp.withText() else if (clock24) 48.dp else 68.dp
        Column(Modifier.fillMaxSize()) {
            var left = shown
            var usedDp = 0
            for ((d, day) in days.withIndex()) {
                if (left <= 0) break
                val lines = day.lines.take(left)
                left -= lines.size
                usedDp += headedDp + (lines.size - 1) * rowDp
                // Each day by its name and each event by its title and start, so events that come,
                // go or move slide to their places.
                val keys = rowKeys(lines.map { it.event.title to it.event.starts })
                key(day.label) {
                    lines.forEachIndexed { i, line ->
                        key(keys[i]) {
                            MovingRow() {
                                if (i == 0) AgendaRow(
                                    line,
                                    headedDp.dp,
                                    places,
                                    narrow,
                                    timeWidth,
                                    onTap,
                                    under,
                                    titleLines,
                                ) {
                                    // The badge is at the end of the first day's heading, before "+3 more" where that is there.
                                    if (d == 0 && inHeading && shown < total) Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.weight(1f)) { BadgedLine(badge, color) { DayHeading(day.label, heading, headDp) } }
                                        MoreWords(total - shown, muted)
                                    }
                                    else BadgedLine(badge.takeIf { d == 0 }, color) { DayHeading(day.label, heading, headDp) }
                                }
                                else AgendaRow(line, rowDp.dp, places, narrow, timeWidth, onTap, under, titleLines)
                            }
                        }
                    }
                }
            }
            if (shown < total && !inHeading && usedDp + AGENDA_MORE_DP <= heightDp) {
                Text(
                    "+${total - shown} more",
                    style = MaterialTheme.typography.labelMedium,
                    color = muted,
                    maxLines = 1,
                    modifier = Modifier
                        .height(AGENDA_MORE_DP.dp)
                        .wrapContentHeight()
                )
            }
        }
    }
}

/**
 * A Plain or Tonal agenda in a tall card one cell wide ([NarrowCard]): the first day's heading, with the
 * [badge] at its end where it fits, then the events as the rows of a narrow list ([datedRow]), as the
 * other looks have them. An event of a later day says its day after its title.
 */
@Composable
private fun NarrowAgenda(
    days: List<WidgetWords.AgendaDay>,
    badge: String?,
    role: Color,
    heading: Color,
    widthDp: Float,
    onTap: ((WidgetTap) -> Unit)?,
) {
    val type = MaterialTheme.typography
    val rows = remember(days) {
        val first = days.first()
        // "Tomorrow" is the one heading that is a word inside a line too ([dayWord]).
        val tomorrow = first.date.plusDays(1)
        days.flatMap { day -> day.lines.map { datedRow(DatedLine(it, day.label, today = day === first, tomorrow = day.date == tomorrow && day.label.none(Char::isDigit))) } }
    }
    Column(Modifier.fillMaxSize()) {
        NarrowTitle(days.first().label, badge, role, type.labelMediumEmphasized, heading, widthDp, lines = 2, modifier = Modifier.padding(bottom = 6.dp))
        NarrowRows(
            rows,
            onTap,
            role,
            type.bodyMedium,
            type.labelLarge,
            RowPictures.shape(false),
            lookColors(role = role).card,
            Modifier.weight(1f),
            growDp = 0f,
        )
    }
}

/** How tall an agenda's rows are, in dp ([agendaRows]): an event's [rowDp], a day's first row [headedDp], and the day's heading [headDp] at its top. */
internal data class AgendaRows(val rowDp: Int, val headedDp: Int, val headDp: Int)

/**
 * How tall the rows of [days] are in an agenda, [narrow] or not ([AgendaBody]), at the phone's font
 * size: an event's text (its title over its time when narrow, else one line) in a tap row's 44 dp
 * ([TAP_ROW_DP]) where an event can be tapped or has a menu, else 32 dp; a day's first row with its
 * heading at its top. With [places], an event has its place on a line under its title, which has [titleLines].
 */
@Composable
private fun agendaRows(days: List<WidgetWords.AgendaDay>, narrow: Boolean, places: Boolean = false, titleLines: Int = 1): AgendaRows {
    val type = MaterialTheme.typography
    val textDp = if (narrow) linesDp(type.bodySmall, type.labelSmall)
    else if (places || titleLines > 1) {
        linesDp(type.bodyMedium) * titleLines + (if (places) linesDp(type.bodySmall) else 0) + 6
    }
    else maxOf(linesDp(type.labelLarge), linesDp(type.bodyMedium))
    val headDp = WidgetWords.textRowDp(AGENDA_HEAD_DP, linesDp(type.labelMedium))
    val rowDp = WidgetWords.textRowDp(
        if (days.any { day -> day.lines.any { it.event.tap != null || it.event.menu.isNotEmpty() } }) TAP_ROW_DP else 32,
        textDp
    )
    val headedDp = maxOf(
        rowDp,
        headDp + WidgetWords.textRowDp(
            if (narrow) AGENDA_NARROW_LINE_DP else AGENDA_LINE_DP,
            textDp
        )
    )
    return AgendaRows(rowDp, headedDp, headDp)
}

/**
 * The height of agenda card [spec] on a plugin's page, [widthDp] wide, in dp: as tall as every event
 * of its days at this minute, which [AgendaBody] shows there, in the large layout that [WidgetCard]
 * gives it at any height ([growsOnPage]), and at least [sizeDp], its size's height. A page's Plain
 * card has no gap between two events. An agenda with nothing to show is as tall as its `empty` words.
 */
@Composable
internal fun pageAgendaDp(spec: WidgetSpec.Agenda, widthDp: Int, sizeDp: Int): Int {
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val clock24 = rememberClock24()
    val days = remember(spec, minute, zone, clock24) { WidgetWords.agenda(spec, minute.time / 1000, zone, clock24) }
    // The events are as wide as the card less its 16 dp sides.
    val innerDp = widthDp - PAGE_SIDES_DP
    val rows = agendaRows(days, narrow = innerDp < AGENDA_NARROW.value)
    val content = if (days.isEmpty()) {
        textDp(AnnotatedString(spec.empty ?: WidgetWords.NO_EVENTS), MaterialTheme.typography.bodyMedium, innerDp, maxLines = 3)
    } else {
        days.sumOf { rows.headedDp + (it.lines.size - 1) * rows.rowDp }
    }
    return maxOf(sizeDp, PAGE_EDGES_DP + content + pageFootDp(spec.base) + PAGE_SPARE_DP)
}

/** A day's heading in an agenda: "TODAY", "TOMORROW", "TUE 20 OCT", in bold capitals in the card's [color], [heightDp] tall. */
@Composable
private fun DayHeading(label: String, color: Color, heightDp: Int) {
    Text(
        label.uppercase(),
        style = dayHeadingStyle(),
        color = color,
        maxLines = 1,
        modifier = Modifier
            .height(heightDp.dp)
            .wrapContentHeight(),
    )
}

/** The type of a day's heading ([DayHeading]). */
@Composable
private fun dayHeadingStyle(): TextStyle =
    MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.08.em
    )

/** Whether a todo of [days] says "any time" or "overdue" where the others have their time: wider than a 24-hour time. */
internal fun saysPlace(days: List<WidgetWords.AgendaDay>): Boolean = days.any { day -> day.lines.any { saysPlace(it.event) } }

internal fun saysPlace(event: WidgetSpec.Event): Boolean = event.plan?.kind == WidgetSpec.Plan.Kind.TODO && event.allDay

/** How wide a [PlanMark] is, and the room between it and the title. */
internal val PLAN_MARK = 18.dp
internal val PLAN_GAP = 8.dp

/**
 * What an entry of Kolahal's Agenda card has before its title when it is no event ([WidgetSpec.Plan]): a todo's
 * box ([RowCheck]), a reminder's bell, or the calendar the card asks for. A screen reader hears the first two in
 * a word on the entry's row too, as in the card's description ([WidgetWords.description]).
 */
@Composable
internal fun PlanMark(plan: WidgetSpec.Plan, modifier: Modifier = Modifier) {
    val muted = lookColors().muted
    when (plan.kind) {
        // Always open: a ticked todo leaves the card.
        WidgetSpec.Plan.Kind.TODO -> RowCheck(false, muted, modifier.semantics { contentDescription = "todo" }.testTag(PLAN_BOX_TAG))
        WidgetSpec.Plan.Kind.REMINDER -> Icon(painterResource(R.drawable.wi_bell), "reminder", modifier.size(PLAN_MARK), tint = muted)
        WidgetSpec.Plan.Kind.ASK -> Icon(painterResource(R.drawable.wi_calendar), null, modifier.size(PLAN_MARK), tint = muted)
    }
}

/** The test tag of a todo's box on the Agenda card ([PlanMark]). */
internal const val PLAN_BOX_TAG = "agenda-box"

/**
 * One event: its time, a dot in its color (none without one), its title, and its place at its end
 * when [places], or [under] its title, which has up to [titleLines]. A day's first event has the day's [heading] at its top, inside its row.
 * A reminder and a todo have their mark in the dot's place ([PlanMark]), and a tap up to a todo's title is its box's.
 * A [narrow] row has the time under the title and no dot or mark. An event with a tap takes the press
 * before the card does, so it hands a long-press on to the card, as a list's row does.
 * In Plain and Tonal alike the events are in the one card, with no line between them.
 */
@Composable
private fun AgendaRow(
    line: WidgetWords.AgendaLine,
    height: Dp,
    places: Boolean,
    narrow: Boolean,
    timeWidth: Dp,
    onTap: ((WidgetTap) -> Unit)?,
    under: Boolean = false,
    titleLines: Int = 1,
    heading: (@Composable () -> Unit)? = null,
) {
    val type = MaterialTheme.typography
    val scheme = MaterialTheme.colorScheme
    val event = line.event
    val color = event.color?.let { colorOf(it) }
    val press = Modifier.eventPress(event, onTap, boxReach = if (narrow) 0.dp else timeWidth + PLAN_MARK + PLAN_GAP)
    // Small corners: a larger one would cut the first letter of a heading at the row's top. A day's
    // first row has a little room over its heading.
    val back = Modifier
        .clip(RoundedCornerShape(6.dp))
        .then(press)
        .padding(top = if (heading != null) 3.dp else 0.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .height(height)
            .then(back)
    ) {
        heading?.invoke()
        Row(
            Modifier
                .fillMaxWidth()
                .weight(1f), verticalAlignment = Alignment.CenterVertically
        ) {
            if (narrow) {
                Column(Modifier.weight(1f)) {
                    Text(
                        event.title,
                        style = type.bodySmall,
                        color = scheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        line.time,
                        style = type.labelSmall,
                        color = color ?: lookColors().muted,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            } else {
                Text(
                    line.time,
                    style = type.labelLarge,
                    color = lookColors().muted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .widthIn(min = timeWidth)
                        .padding(end = 8.dp)
                )
                if (color != null) Box(
                    Modifier
                        .padding(end = 8.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(color)
                )
                event.plan?.let { PlanMark(it, Modifier.padding(end = PLAN_GAP)) }
                val title: @Composable (Modifier) -> Unit = { modifier ->
                    Text(
                        event.title,
                        style = type.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = scheme.onSurface,
                        maxLines = titleLines,
                        overflow = TextOverflow.Ellipsis,
                        modifier = modifier
                    )
                }
                if (under) Column(Modifier.weight(1f)) {
                    title(Modifier)
                    event.where?.let {
                        Text(it, style = type.bodySmall, color = lookColors().muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                } else title(Modifier.weight(1f))
                if (places) event.where?.let {
                    Text(
                        it,
                        style = type.bodySmall,
                        color = lookColors().muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .padding(start = 8.dp)
                            .widthIn(max = 120.dp)
                    )
                }
            }
        }
    }
}

/**
 * The press of an [event] with an action or a menu of its own ([partPress]): it takes the press
 * before the card does. A long-press opens its menu, under its title and place; without one it
 * hands the long-press on to the card, as a list's row does. Nothing without either, or without an [onTap].
 *
 * A todo on Kolahal's Agenda card has two taps, as a row of the Todos card has ([rowPress]): one within
 * [boxReach] of the start, up to its title, is its box's and ticks it; one anywhere else opens it. With
 * no box drawn there (0) every tap opens it. A screen reader has the tick as an action either way.
 */
@Composable
internal fun Modifier.eventPress(event: WidgetSpec.Event?, onTap: ((WidgetTap) -> Unit)?, boxReach: Dp = 0.dp): Modifier {
    val menu = event?.takeIf { it.menu.isNotEmpty() }?.let { CardMenu(it.title, it.where, it.menu) }
    val tap = event?.tap
    val markTap = event?.plan?.markTap
    if (markTap == null || tap == null || onTap == null) return partPress(tap, menu, onTap)
    val press = rememberStartPress()
    return this
        .startPress(press, boxReach)
        .partPress(tap, menu, { t -> onTap(if (press.take() && t == tap) markTap else t) })
        .semantics {
            customActions = listOf(CustomAccessibilityAction(markTap.label ?: "") {
                onTap(markTap)
                true
            })
        }
}

/** One event of a dated agenda ([DatedAgenda]), with its day: [today] or the day's [label] ("Tomorrow"). */
private class DatedLine(val line: WidgetWords.AgendaLine, val label: String, val today: Boolean, val tomorrow: Boolean)

/** The height of a dated agenda's event, in dp: a row that keeps its tap. */
private const val DATED_ROW_DP = 42

/** From this width a dated agenda has today's date at the start, beside the events; a narrower one has it on top. */
internal val DATED_SIDE = 240.dp

/**
 * The agenda of the Bold, Split and Shape looks: today's date takes a place of its own, and the
 * events are rows of 42 dp beside it (or under it in a narrow box), with no day headings.
 * - Bold: the date in a block of the card's [role] color, the weekday and the month in capitals
 *   around the day at display size. Today's times are in the role color.
 * - Shape: the date in a sunny shape of the role color.
 * - Split: the date in a tile of its own, and each event in a tile with its time in a chip.
 * - An event of another day says so: "Gym · tomorrow", dim, or the day under the title where the
 *   line would cut it (Split: "Tomorrow" at its end, or under its title in a narrow box).
 * - As many events as fit are shown, never under 42 dp, and "+3 more" under them, or at the end of
 *   the last one ([AgendaMore.place]). Split has it in the date's tile at the start. Each keeps its tap.
 * - Without [cardLayouts] the day is always after the title, and "+3 more" is left out.
 * - A [badge] is at the end of the date's row on top of a narrow box. Beside the date it is at the
 *   top end of the events, or of Split's date tile, where the room over them holds it ([TopEndBadge]).
 * - One cell wide ([NarrowCard]): the date's parts are under each other, and an event is a row of a narrow
 *   list ([datedRow]): its title, then its time, with its place where all events fit so, then "+3 more".
 */
@Composable
private fun DatedAgenda(
    look: WidgetLook,
    days: List<WidgetWords.AgendaDay>,
    nowMs: Long,
    zone: ZoneId,
    clock24: Boolean,
    role: Color,
    onTap: ((WidgetTap) -> Unit)?,
    badge: String? = null
) {
    val today = remember(nowMs, zone) { Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate() }
    val lines = remember(days, today) {
        days.flatMap { day ->
            day.lines.map {
                DatedLine(
                    it,
                    day.label,
                    today = day.date == today,
                    tomorrow = day.date == today.plusDays(1),
                )
            }
        }
    }
    val locale = LocalLocale.current.platformLocale
    val weekday = remember(today) { today.format(DateTimeFormatter.ofPattern("EEE", locale)) }
    val month = remember(today) { today.format(DateTimeFormatter.ofPattern("MMM", locale)) }
    val dayNumber = today.dayOfMonth.toString()
    val looks = lookColors(look, role)
    val timeWidth = if (saysPlace(days)) 72.dp.withText() else if (clock24) 44.dp else 64.dp
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        val side = maxWidth >= DATED_SIDE
        val tall = listForm(maxWidth, maxHeight, LocalOnPage.current) == ListForm.TALL
        val heightDp = maxHeight.value.toInt()
        if (!LocalOnPage.current && NarrowCard.isNarrow(maxWidth, maxHeight)) {
            val rows = remember(lines) { lines.map { datedRow(it) } }
            val ink: (Int) -> Color = { i -> if (lines.getOrNull(i)?.today == true) looks.accent else looks.muted }
            val pictures = RowPictures.shape(false)
            if (look == WidgetLook.SPLIT) {
                val dateDp = linesDp(MaterialTheme.typography.titleLarge, MaterialTheme.typography.labelMedium) + 16
                val date = NarrowHead(dateDp) {
                    Column(
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(horizontal = NARROW_TILE_SIDE_DP.dp)
                    ) {
                        Text(dayNumber, style = MaterialTheme.typography.titleLarge.asValue(), color = looks.content, maxLines = 1)
                        Text(
                            "$weekday $month",
                            style = MaterialTheme.typography.labelMediumEmphasized,
                            color = looks.muted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                NarrowTiles(listOf(date), rows, onTap, role, pictures, endInk = { looks.content })
            } else Column(Modifier.fillMaxSize()) {
                val caps = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold, letterSpacing = 0.08.em)
                if (look == WidgetLook.BOLD) Text(
                    dayNumber,
                    style = MaterialTheme.typography.displaySmall.asBold(),
                    color = looks.accent,
                    maxLines = 1
                ) else SunnyDate(null, dayNumber, looks, 52.dp)
                Text(weekday.uppercase(), style = caps, color = looks.content, maxLines = 1)
                Text(month.uppercase(), style = caps, color = looks.muted, maxLines = 1, modifier = Modifier.padding(bottom = 6.dp))
                NarrowRows(
                    rows,
                    onTap,
                    role,
                    if (look == WidgetLook.BOLD) MaterialTheme.typography.titleSmallEmphasized
                    else MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    (if (look == WidgetLook.BOLD) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelLarge).asValue(),
                    pictures,
                    looks.card,
                    Modifier.weight(1f),
                    growDp = 0f,
                    endInk = ink,
                )
            }
            return@BoxWithConstraints
        }
        if (look == WidgetLook.SPLIT) {
            SplitAgenda(lines, weekday, dayNumber, month, side, heightDp, looks, onTap, badge, role, tall)
            return@BoxWithConstraints
        }
        if (side) {
            Row(
                Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (look == WidgetLook.BOLD) {
                    BoldDate(
                        weekday,
                        dayNumber,
                        month.takeIf { heightDp >= 120 },
                        looks,
                        Modifier
                            .width(minOf(96.dp, boxWidth / 4))
                            .fillMaxHeight()
                    )
                } else {
                    SunnyDate(
                        weekday.takeIf { heightDp >= 88 },
                        dayNumber,
                        looks,
                        minOf(boxHeight, 120.dp, boxWidth / 3)
                    )
                }
                // The badge is at the top end of the events, in the room over them.
                if (badge == null) DatedRows(
                    lines,
                    (heightDp / DATED_ROW_DP).coerceAtLeast(1),
                    timeWidth,
                    looks,
                    look == WidgetLook.BOLD,
                    onTap,
                    Modifier.weight(1f),
                    heightDp
                ) else TopEndBadge(badge, role, Modifier.weight(1f).fillMaxHeight()) {
                    DatedRows(
                        lines,
                        (heightDp / DATED_ROW_DP).coerceAtLeast(1),
                        timeWidth,
                        looks,
                        look == WidgetLook.BOLD,
                        onTap,
                        Modifier.fillMaxWidth(),
                        // The room over and under the events is the badge's: "+3 more" ends the last of them.
                        roomDp = 0
                    )
                }
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                // The badge is at the end of the date's row.
                BadgedLine(badge, role) {
                    Row(Modifier.height(56.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (look == WidgetLook.BOLD) {
                            Text(
                                dayNumber,
                                style = MaterialTheme.typography.displaySmall.asBold(),
                                color = looks.accent,
                                maxLines = 1
                            )
                        } else {
                            SunnyDate(null, dayNumber, looks, 52.dp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                weekday.uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.08.em
                                ),
                                color = looks.content,
                                maxLines = 1
                            )
                            Text(
                                month.uppercase(),
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.08.em
                                ),
                                color = looks.muted,
                                maxLines = 1
                            )
                        }
                    }
                }
                // In a tall card a title takes two lines, where every event fits so.
                val style = if (look == WidgetLook.BOLD) MaterialTheme.typography.titleSmallEmphasized else MaterialTheme.typography.bodyMedium
                val roomyDp = maxOf(DATED_ROW_DP, linesDp(style, style) + 2)
                val roomy = tall && lines.size * roomyDp <= heightDp - 56
                val rowDp = if (roomy) roomyDp else DATED_ROW_DP
                DatedRows(
                    lines,
                    ((heightDp - 56) / rowDp).coerceAtLeast(1),
                    timeWidth,
                    looks,
                    look == WidgetLook.BOLD,
                    onTap,
                    Modifier.fillMaxWidth(),
                    heightDp - 56,
                    rowDp,
                    titleLines = if (roomy) 2 else 1,
                    wide = false
                )
            }
        }
    }
}

/** Bold's date: a block of the role color, "FRI" over the day at display size over "NOV" ([month], left out when low). */
@Composable
private fun BoldDate(
    weekday: String,
    day: String,
    month: String?,
    looks: LookColors,
    modifier: Modifier
) {
    val caps = MaterialTheme.typography.labelLarge.copy(
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.08.em
    )
    BoxWithConstraints(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(looks.accent),
        contentAlignment = Alignment.Center
    ) {
        // The day is as big as the block allows: up to 76 dp, as the mockup has it.
        val sizeDp = minOf(
            76f,
            maxWidth.value * 0.62f,
            (maxHeight.value - if (month != null) 48 else 28) * 0.9f
        )
        val size = with(LocalDensity.current) { sizeDp.dp.toSp() }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(weekday.uppercase(), style = caps, color = looks.onAccent, maxLines = 1)
            Text(
                day,
                style = MaterialTheme.typography.displayLarge.copy(
                    fontSize = size,
                    lineHeight = size
                ).asBold(),
                color = looks.onAccent,
                maxLines = 1
            )
            if (month != null) Text(
                month.uppercase(),
                style = caps,
                color = looks.onAccent,
                maxLines = 1
            )
        }
    }
}

/** Shape's date: the day in a sunny shape of the role color, [side] across, under the weekday where there is room. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SunnyDate(weekday: String?, day: String, looks: LookColors, side: Dp) {
    val size = with(LocalDensity.current) { (side * 0.4f).toSp() }
    Box(
        Modifier
            .size(side)
            .background(looks.accent, MaterialShapes.Sunny.toShape()),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (weekday != null) {
                Text(
                    weekday.uppercase(),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 0.08.em
                    ),
                    color = looks.onAccent,
                    maxLines = 1
                )
            }
            Text(
                day,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontSize = size,
                    lineHeight = size
                ).asBold(),
                color = looks.onAccent,
                maxLines = 1
            )
        }
    }
}

/**
 * The events of a dated agenda: the first [count] of [lines], [rowDp] each, centered in their room, their titles on up to [titleLines].
 * Today's time is in the role color and bold; an event of another day is dim, with its day after
 * its title ([TitleAndDay]). "+3 more" is under them where [roomDp] has a line for it, else at the end of
 * the last one of a [wide] card ([AgendaMore.place]).
 */
@Composable
private fun DatedRows(
    lines: List<DatedLine>,
    count: Int,
    timeWidth: Dp,
    looks: LookColors,
    bold: Boolean,
    onTap: ((WidgetTap) -> Unit)?,
    modifier: Modifier,
    roomDp: Int,
    rowDp: Int = DATED_ROW_DP,
    titleLines: Int = 1,
    wide: Boolean = true
) {
    val type = MaterialTheme.typography
    val titleStyle =
        if (bold) type.titleSmallEmphasized else type.bodyMedium.copy(
            fontWeight = FontWeight.SemiBold
        )
    val timeStyle = (if (bold) type.titleSmall else type.labelLarge).asValue()
    val shown = minOf(count, lines.size)
    val more = lines.size - shown
    val moreDp = linesDp(type.labelMedium) + 2
    val place = AgendaMore.place(if (cardLayouts) more else 0, roomDp - shown * rowDp, moreDp, wide)
    val stacks = linesDp(titleStyle, type.labelMedium) <= rowDp
    Column(modifier, verticalArrangement = Arrangement.Center) {
        val keys = rowKeys(lines.take(count).map { it.line.event.title to it.line.event.starts })
        lines.take(count).forEachIndexed { i, d ->
            key(keys[i]) {
                val ink = if (d.today) looks.content else looks.muted
                Row(
                    Modifier
                        .moving()
                        .fillMaxWidth()
                        .height(rowDp.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .eventPress(d.line.event, onTap, boxReach = timeWidth + PLAN_MARK + PLAN_GAP),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        d.line.time,
                        style = timeStyle,
                        color = if (d.today) looks.accent else looks.muted,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .widthIn(min = timeWidth)
                            .padding(end = 10.dp)
                    )
                    d.line.event.plan?.let { PlanMark(it, Modifier.padding(end = PLAN_GAP)) }
                    TitleAndDay(
                        d.line.event.title,
                        if (d.today) null else dayWord(d),
                        titleStyle,
                        ink,
                        titleLines,
                        stacks,
                        Modifier.weight(1f)
                    )
                    if (place == AgendaMore.Place.END && i == shown - 1) MoreWords(more, looks.muted)
                }
            }
        }
        if (place == AgendaMore.Place.LINE) Text(
            "+$more more",
            style = type.labelMedium,
            color = looks.muted,
            maxLines = 1,
            modifier = Modifier
                .height(moreDp.dp)
                .wrapContentHeight()
        )
    }
}

/**
 * An event's [title] and its [day] ("tomorrow"; null for today): "Gym · tomorrow" where that fits whole on [lines] lines,
 * else the day on a line of its own under the title, which is cut first. Without the height for that ([stacks]) it is the
 * one text, cut at its end.
 */
@Composable
private fun TitleAndDay(title: String, day: String?, style: TextStyle, color: Color, lines: Int, stacks: Boolean, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val joined = if (day == null) title else "$title${DotJoin.DOT}$day"
        val room = constraints.maxWidth
        val apart = cardLayouts && day != null && stacks && remember(joined, style, room, lines, measurer) {
            measurer.measure(joined, style, TextOverflow.Ellipsis, maxLines = lines, constraints = Constraints(maxWidth = room)).hasVisualOverflow
        }
        if (day == null || !apart) Text(joined, style = style, color = color, maxLines = lines, overflow = TextOverflow.Ellipsis)
        else Column {
            Text(title, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(day, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * [content] in the middle of the room it gets, with the card's [badge] in [role] at the room's top
 * end ([CardBadge]) where the room over the content holds it whole. Where it doesn't, the badge
 * goes: it never covers the content, which is placed as it would be alone.
 */
@Composable
private fun TopEndBadge(badge: String, role: Color, modifier: Modifier, content: @Composable () -> Unit) {
    BadgeLayout(badge, role, modifier, content) { inner, pill, constraints, pills ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val placed = inner.map { it.measure(loose) }
        val wide = placed.maxOfOrNull { it.width } ?: 0
        val high = placed.maxOfOrNull { it.height } ?: 0
        val width = (if (constraints.hasBoundedWidth) constraints.maxWidth else wide)
            .coerceAtLeast(constraints.minWidth)
        val height = (if (constraints.hasBoundedHeight) constraints.maxHeight else high)
            .coerceAtLeast(constraints.minHeight)
        val fits = pill.width <= width && pill.height <= (height - high) / 2
        val badges = if (fits) pills() else emptyList()
        layout(width, height) {
            placed.forEach { it.placeRelative((width - it.width) / 2, (height - it.height) / 2) }
            if (fits) badges.forEach { it.placeRelative(width - it.width, 0) }
        }
    }
}

/** Event [d] as a row of a narrow list ([NarrowRows]): its title, with its day when that is not today, its place and its time. */
private fun datedRow(d: DatedLine): WidgetSpec.Row = WidgetSpec.Row(
    title = if (d.today) d.line.event.title else "${d.line.event.title} · ${dayWord(d)}",
    detail = d.line.event.where,
    trailing = d.line.time.ifEmpty { null },
    color = d.line.event.color,
    tap = d.line.event.tap,
    // No box is drawn there, so a tap opens a todo; a screen reader can tick it.
    markTap = d.line.event.plan?.markTap,
    menu = d.line.event.menu,
)

/** The day of [d] as a word inside a line: "tomorrow", or a date as it is ("Tue 20 Oct"). */
private fun dayWord(d: DatedLine): String =
    if (d.tomorrow) d.label.lowercase() else d.label

/**
 * Split's agenda: today's date in a tile at the start ("Fri" over "20" over "Nov"), or along the top
 * of a narrow box, and each event in a tile of its own with its time in a chip. Today's chips are in
 * the role's container; another day's are gray, with the day at the tile's end, or under the title
 * in a narrow box. "+3 more" is in the date's tile at the start, where it has the height. A [badge] in
 * [role] is at the top end of the date's tile: at the end of its row along the top, or over the
 * date at the start where the tile has the room ([TopEndBadge]). In a [tall] card a title takes two
 * lines where its tile has the height.
 */
@Composable
private fun SplitAgenda(
    lines: List<DatedLine>,
    weekday: String,
    day: String,
    month: String,
    side: Boolean,
    heightDp: Int,
    looks: LookColors,
    onTap: ((WidgetTap) -> Unit)?,
    badge: String? = null,
    role: Color = Color.Unspecified,
    tall: Boolean = false
) {
    val gap = SplitCorners.GAP
    val type = MaterialTheme.typography
    val dim = type.labelMediumEmphasized
    if (side) {
        val count = ((heightDp + 4) / (DATED_ROW_DP + 4)).coerceIn(1, maxOf(1, lines.size))
        val more = lines.size - count
        // The weekday and the day, the month from 120 dp, and a line for "+3 more" where the tile has the height.
        val dateDp = linesDp(dim, type.headlineLarge) + (if (heightDp >= 120) linesDp(dim) else 0)
        val sayMore = cardLayouts && more > 0 && dateDp + linesDp(type.labelMedium) + 8 <= heightDp
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
            val dateTile = Modifier
                .width(84.dp)
                .fillMaxHeight()
                .clip(
                    SplitCorners.tile(
                        topStart = true,
                        topEnd = false,
                        bottomEnd = false,
                        bottomStart = true
                    )
                )
                .background(looks.tile)
            val date: @Composable () -> Unit = {
                Text(weekday, style = dim, color = looks.muted, maxLines = 1)
                Text(day, style = type.headlineLarge.asValue(), color = looks.content, maxLines = 1)
                if (heightDp >= 120) Text(month, style = dim, color = looks.muted, maxLines = 1)
                if (sayMore) Text("+$more more", style = type.labelMedium, color = looks.muted, maxLines = 1)
            }
            if (badge == null) Column(
                dateTile,
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { date() }
            else TopEndBadge(badge, role, dateTile.padding(6.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { date() }
            }
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                val keys = rowKeys((0 until count).map { i -> lines.getOrNull(i)?.let { it.line.event.title to it.line.event.starts } })
                for (i in 0 until count) key(keys[i]) {
                    val shape = SplitCorners.tile(
                        topStart = false,
                        topEnd = i == 0,
                        bottomEnd = i == count - 1,
                        bottomStart = false
                    )
                    SplitEvent(lines.getOrNull(i), shape, looks, onTap, Modifier.moving().weight(1f))
                }
            }
        }
    } else {
        val count = ((heightDp - 48 + 4) / (DATED_ROW_DP + 4)).coerceIn(1, maxOf(1, lines.size))
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(
                        SplitCorners.tile(
                            topStart = true,
                            topEnd = true,
                            bottomEnd = false,
                            bottomStart = false
                        )
                    )
                    .background(looks.tile)
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val date: @Composable () -> Unit = {
                    Text(day, style = type.titleLarge.asValue(), color = looks.content, maxLines = 1)
                    Spacer(Modifier.width(8.dp))
                    Text("$weekday $month", style = dim, color = looks.muted, maxLines = 1)
                }
                // The badge is at the end of the date's row.
                if (badge == null) date()
                else BadgedLine(badge, role) {
                    Row(verticalAlignment = Alignment.CenterVertically) { date() }
                }
            }
            val keys = rowKeys((0 until count).map { i -> lines.getOrNull(i)?.let { it.line.event.title to it.line.event.starts } })
            val tileDp = (heightDp - 44) / count - gap.value
            val titleLines = if (tall && tileDp >= linesDp(type.bodyMedium, type.bodyMedium) + 4) 2 else 1
            val dayUnder = cardLayouts && titleLines == 1 && tileDp >= linesDp(type.bodyMedium, type.labelSmall) + 2
            for (i in 0 until count) key(keys[i]) {
                val shape = SplitCorners.tile(
                    topStart = false,
                    topEnd = false,
                    bottomEnd = i == count - 1,
                    bottomStart = i == count - 1
                )
                SplitEvent(
                    lines.getOrNull(i),
                    shape,
                    looks,
                    onTap,
                    Modifier
                        .moving()
                        .weight(1f),
                    dayAtEnd = false,
                    titleLines = titleLines,
                    dayUnder = dayUnder
                )
            }
        }
    }
}

/**
 * One event's tile in Split's agenda: its time in a chip, its title, and its day at the end when
 * it is not today. A narrow box has no room for the day at the end: [dayAtEnd] false leaves it out there,
 * and [dayUnder] has it under the title. Without either, the gray chip says the event is not today.
 */
@Composable
private fun SplitEvent(
    d: DatedLine?,
    shape: Shape,
    looks: LookColors,
    onTap: ((WidgetTap) -> Unit)?,
    modifier: Modifier,
    dayAtEnd: Boolean = true,
    titleLines: Int = 1,
    dayUnder: Boolean = false
) {
    val type = MaterialTheme.typography
    // A todo's box is after the chip, which is as wide as its words: a tap up to the title is the box's.
    var chipPx by remember { mutableIntStateOf(0) }
    val chipDp = with(LocalDensity.current) { chipPx.toDp() }
    Row(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(looks.tile)
            .eventPress(d?.line?.event, onTap, boxReach = 20.dp + chipDp + PLAN_MARK + PLAN_GAP)
            .padding(start = 10.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (d == null) return@Row
        val chip =
            if (d.today) roleContainer(looks.accent) else MaterialTheme.colorScheme.surfaceContainerHighest
        Text(
            d.line.time,
            style = type.labelMedium.copy(fontWeight = FontWeight.ExtraBold).asValue(),
            color = looks.content,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .onSizeChanged { chipPx = it.width }
                .clip(RoundedCornerShape(14.dp))
                .background(chip)
                .padding(horizontal = 10.dp, vertical = 5.dp),
        )
        Spacer(Modifier.width(10.dp))
        d.line.event.plan?.let { PlanMark(it, Modifier.padding(end = PLAN_GAP)) }
        Column(Modifier.weight(1f)) {
            Text(
                d.line.event.title,
                style = type.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = looks.content,
                maxLines = titleLines,
                overflow = TextOverflow.Ellipsis
            )
            if (!d.today && dayUnder) Text(
                d.label,
                style = type.labelSmall,
                color = looks.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (!d.today && dayAtEnd) Text(
            d.label,
            style = type.labelSmall,
            color = looks.muted,
            maxLines = 1,
            modifier = Modifier.padding(start = 8.dp)
        )
    }
}
