// LAST_UPDATED: [2026-12-24 Thu 12:14]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.commands.LogFilter
import com.mtwabpin.kolahal.commands.LogQuery
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogEntry
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.shownText
import com.mtwabpin.kolahal.terminal.LineSwipe
import com.mtwabpin.kolahal.terminal.LineSwipes
import com.mtwabpin.kolahal.terminal.LineModel
import com.mtwabpin.kolahal.terminal.gapAbove
import com.mtwabpin.kolahal.terminal.LogRow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.TimeMode
import com.mtwabpin.kolahal.ui.announced
import com.mtwabpin.kolahal.ui.theme.Term
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A log search (`/words` at the prompt), shown in place of the log.
 * - It lists the matching lines, newest at the bottom, each day's under its name, as in the log.
 * - The search words are marked, and each line shows its time.
 * - Tapping a line shows it in the log.
 * - Long press and swipes work as they do in the log.
 * - Lines are spaced as in the log: [groupGap] (`log.spacing`) above a group's first line, [itemGap]
 *   (`log.item-spacing`) above an item of a list, such as a story of a news plugin. Without them, lines
 *   that wrap run into the next.
 */
@Composable
fun LogSearchResults(
    search: TerminalViewModel.LogSearch,
    timeFormat: SimpleDateFormat,
    gutter: Boolean,
    indents: LineIndents,
    menuEntryId: Long?,
    groupGap: Dp,
    itemGap: Dp,
    apps: (LogEntry) -> List<AppEntry>,
    onOpen: (LogEntry) -> Unit,
    onLongPress: (LogEntry) -> Unit,
    onAppTap: (AppEntry) -> Unit,
    onAppLongPress: (AppEntry) -> Unit,
    /** What a swipe each way does, as in the log ([LogLine]'s swipes). */
    swipes: LineSwipes = LineSwipes.DEFAULT,
    onSwipe: (LogEntry, LineSwipe) -> Unit = { _, _ -> },
    swipeDoes: (LogEntry, LineSwipe) -> Boolean = { e, does -> does.doesOn(e) },
    modifier: Modifier = Modifier,
) {
    val reversed = remember(search.rows) { search.rows.asReversed() }
    val today = rememberToday()
    val state = rememberLazyListState()
    // When what is asked for changes, scroll back to the newest match, next to the prompt.
    LaunchedEffect(search.scrollsFor) { state.scrollToItem(0) }
    LazyColumn(
        state = state,
        reverseLayout = true,
        modifier = modifier.testTag("log-search"),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    ) {
        items(
            reversed,
            key = { it.key },
            contentType = { if (it is LogRow.Entry) it.entry.kind else it.javaClass }) { row ->
            when (row) {
                is LogRow.Day -> DayDivider(row, today)
                is LogRow.Unread -> Unit
                is LogRow.Entry -> Column {
                    LogLine(
                        row = row,
                        timeMode = TimeMode.ALL,
                        timeFormat = timeFormat,
                        dim = false,
                        topGap = if (gapAbove(row) == LineModel.Gap.GROUP) groupGap else 0.dp,
                        itemGap = if (gapAbove(row) == LineModel.Gap.ITEM) itemGap else 0.dp,
                        gutter = gutter,
                        indents = indents,
                        highlighted = menuEntryId == row.entry.id,
                        apps = apps,
                        onTap = onOpen,
                        onLongPress = onLongPress,
                        onAppTap = onAppTap,
                        onAppLongPress = onAppLongPress,
                        swipes = swipes,
                        onSwipe = onSwipe,
                        swipeDoes = swipeDoes,
                        marks = search.words,
                    )
                    FoundIn(
                        row.entry,
                        search.words,
                        Modifier
                            .fillMaxWidth()
                            .then(if (!gutter) Modifier else Modifier.drawBehind {
                                drawRect(
                                    gutterColor(row.gutter),
                                    topLeft = Offset.Zero,
                                    size = Size(2.dp.toPx(), size.height)
                                )
                            })
                            .padding(start = if (gutter) 10.dp else 0.dp, bottom = 3.dp),
                    )
                }
            }
        }
    }
}

/**
 * Shows where the search words that the line's text doesn't contain were found: its link or its
 * source. Without this, a line found only by its link would not show why it matched.
 */
@Composable
private fun FoundIn(entry: LogEntry, words: List<String>, modifier: Modifier) {
    val text = remember(entry, words) { foundIn(entry, words) } ?: return
    LogText(
        markMatches(AnnotatedString(text), words),
        style = Term.text.copy(color = Term.dim, fontSize = (Term.fontSize - 2).sp),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/**
 * Where the search [words] that [entry]'s text doesn't show were found: its link, its source or
 * its script (`from weather`), joined by " · ". Null when the text shows every word.
 */
internal fun foundIn(entry: LogEntry, words: List<String>): String? {
    val shown = listOfNotNull(
        entry.shownText,
        entry.source.takeIf { entry.kind == LogKind.SCRIPT },
        entry.ctx.values[LogContext.DESC]
    )
    val unseen = words.filter { w -> shown.none { it.contains(w, ignoreCase = true) } }
    return if (unseen.isEmpty()) null
    else listOfNotNull(
        entry.ctx.url?.let { it to it },
        entry.source?.let { it to "from $it" },
        entry.ctx.script?.let { it to "from $it" })
        .filter { (place, _) -> unseen.any { place.contains(it, ignoreCase = true) } }
        .map { it.second }.distinct()
        .joinToString(" · ").ifEmpty { null }
}

/**
 * What the search's summary says, seen from [today]: how many lines match, that nothing does and what was
 * asked for ("Nothing on Friday 18 December"), or how to search if nothing is typed yet. Both home styles show it.
 */
internal fun searchSummary(
    search: TerminalViewModel.LogSearch,
    today: LocalDate,
    locale: Locale = Locale.getDefault(),
): String {
    if (!Lab.has(Lab.Feature.LOG_SEARCH)) return plainSummary(search)
    val shown = search.rows.count { it is LogRow.Entry }
    val query = search.query
    val starred = if (query.marks.any { it.kind == LogFilter.Kind.STARRED }) " starred" else ""
    val link = if (query.marks.any { it.kind == LogFilter.Kind.LINKS }) " with a link" else ""
    val from = if (query.sources.isEmpty()) "" else " from " + query.sources.joinToString(" or ") { it.label }
    val day = if (query.days.isEmpty()) "" else " " + query.days.joinToString(" or ") { dayWords(it.day, today, locale) }
    val words = if (query.words.isEmpty()) "" else " for “${query.words.joinToString(" ")}”"
    val total = search.total
    return when {
        search.isEmpty -> "Search the log: type words after / to find lines, commands, sources and links · @ and a source or a day narrows it, such as @yesterday"
        total == 0 -> "Nothing$starred$link$words$from$day"
        // Without words, every line of the source or the day is found: "2 of 2" would say nothing more.
        else -> (if (query.words.isEmpty()) "$total" else "$total of ${search.searched}") +
                "$starred line" + (if (query.words.isEmpty() && total == 1) "" else "s") + "$link$from$day" +
                (if (shown < total) " · showing the newest $shown" else "") +
                " · tap one to see it in the log"
    }
}

/** [searchSummary] without Lab's search by day and kind. */
private fun plainSummary(search: TerminalViewModel.LogSearch): String {
    val shown = search.rows.count { it is LogRow.Entry }
    val sources = search.query.sources
    val from = if (sources.isEmpty()) "" else " from " + sources.joinToString(" or ") { it.label }
    return when {
        search.isEmpty -> "Search the log: type words after / to find lines, commands, sources and links · @ and a name searches one source's lines"
        search.total == 0 -> "No line$from" + (if (search.words.isEmpty()) "" else " has “${search.words.joinToString(" ")}”") + " · Esc or back to close"
        else -> "${search.total} of ${search.searched} lines$from" +
                (if (shown < search.total) " · showing the newest $shown" else "") +
                " · tap one to see it in the log"
    }
}

/** [day] in a sentence, seen from [today]: `today`, `yesterday`, `on Friday 18 December`, with the year when it isn't [today]'s. */
private fun dayWords(day: LocalDate, today: LocalDate, locale: Locale): String = when (day) {
    today -> "today"
    today.minusDays(1) -> "yesterday"
    else -> "on " + day.format(DateTimeFormatter.ofPattern(if (day.year == today.year) "EEEE d MMMM" else "EEEE d MMMM yyyy", locale))
}

/**
 * The chips over the prompt while searching ([LogQuery.CHIPS]), in one line that scrolls sideways: a tap adds
 * the chip's word to the search, and another takes it away. A chip is on while a typed word means the same.
 */
@Composable
internal fun LogSearchChips(chips: List<Pair<LogQuery.Chip, Boolean>>, onTap: (LogQuery.Chip) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("search-chips"),
    ) {
        items(chips, key = { (chip, _) -> chip.word }) { (chip, on) ->
            // 32 dp to see and 48 dp to touch, as Material makes them: the row is as tall as the touch.
            FilterChip(
                selected = on,
                onClick = { onTap(chip) },
                shapes = FilterChipDefaults.shapes(),
                label = { Text(chip.label, maxLines = 1) },
                colors = FilterChipDefaults.filterChipColors(),
                modifier = Modifier.testTag("search-chip-${chip.word}"),
            )
        }
    }
}

/** Shown under the log while searching: how many lines match, or how to search if nothing is typed yet. */
@Composable
fun LogSearchSummary(search: TerminalViewModel.LogSearch, modifier: Modifier = Modifier) {
    val today = rememberToday()
    val text = remember(search, today) { searchSummary(search, today) }
    Text(
        text,
        style = Term.small,
        modifier = modifier
            .fillMaxWidth()
            .testTag("log-search-summary")
            .then(if (search.foundNothing) Modifier.announced() else Modifier)
            .padding(horizontal = 12.dp, vertical = 4.dp),
    )
}

/** Shown above the prompt while `log only …` is on: what the log shows, and ✕ to show every line again. */
@Composable
fun LogFilterBar(
    filter: LogFilter,
    count: Int,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    // While home is scrambled, so is the name of what the log shows only.
    val label = scrambledFilter(filter.label, LocalScramble.current)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .background(Term.surface)
            .testTag("log-filter")
            .padding(start = 12.dp),
    ) {
        Text(
            buildAnnotatedString {
                append("only ")
                withStyle(SpanStyle(color = Term.prompt, fontWeight = FontWeight.Bold)) {
                    append(
                        label
                    )
                }
                append(" · $count line" + if (count == 1) "" else "s")
            },
            style = Term.small,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        // The drawn ✕ the prompt's clear button uses: as text, ✕ comes from a fallback symbol font.
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .clickable(role = Role.Button, onClick = onClear)
                .semantics { contentDescription = "Show every line" }
                .heightIn(min = 48.dp)
                .padding(horizontal = 16.dp),
        ) {
            Image(
                painterResource(R.drawable.ic_close),
                contentDescription = null,
                colorFilter = ColorFilter.tint(Term.dim),
                modifier = Modifier.size((Term.fontSize + 6).dp),
            )
        }
    }
}
