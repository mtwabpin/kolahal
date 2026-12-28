// LAST_UPDATED: [2026-12-28 Mon 13:06]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.widgets.asValue
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The empty log's clock, in both home styles. */
internal const val EMPTY_CLOCK_TAG = "empty-clock"

/** The words of the empty log's clock at one [time]. */
internal class EmptyClockWords(time: ZonedDateTime, clock24: Boolean, locale: Locale) {
    /** `22:40`, or `10:40` without the 24-hour setting, as a phone's lock screen has it. */
    val time: String = time.format(DateTimeFormatter.ofPattern(TimeFormats.lineClock(clock24), locale))

    /** `Tuesday 20 October`. */
    val date: String = time.format(DateTimeFormatter.ofPattern(TimeFormats.DAY_IN_FULL, locale))

    /** What a screen reader says: "10:40 PM, Tuesday 20 October". */
    val spoken: String = "${time.format(TimeFormats.clockFormat(clock24, locale))}, $date"
}

/**
 * How large the time is in a room of [width] × [height]: its five digits and signs fit the width, and it has at most
 * [LARGEST]. 0 dp when the room is too low for it, such as over a long list of suggestions: then nothing shows.
 */
internal fun emptyClockSize(width: Dp, height: Dp): Dp {
    val size = minOf(width * 0.27f, height * 0.5f, LARGEST)
    return if (size < SMALLEST) 0.dp else size
}

private val LARGEST = 104.dp
private val SMALLEST = 40.dp

/** The time now, as [HomeClock] has it: it changes once a minute, and with the time zone. */
@Composable
internal fun rememberMinute(): ZonedDateTime {
    val (now, zone) = rememberNow()
    return remember(now, zone) { now.toInstant().atZone(ZoneId.systemDefault()) }
}

/**
 * What an empty log shows, as after `clear`: the time and the date, in the middle of the log's room. It takes no touch, so
 * a tap there still opens the keyboard. The size follows the room, not the phone's font size: it is large already.
 */
@Composable
internal fun LazyItemScope.EmptyLogClock(clock24: Boolean) {
    val now = rememberMinute()
    val locale = LocalConfiguration.current.locales[0]
    val words = remember(now, clock24, locale) { EmptyClockWords(now, clock24, locale) }
    BoxWithConstraints(Modifier.fillParentMaxSize(), contentAlignment = Alignment.Center) {
        val size = emptyClockSize(maxWidth, maxHeight)
        if (size == 0.dp) return@BoxWithConstraints
        val density = LocalDensity.current
        val digits = with(density) { size.toSp() }
        val small = with(density) { (size * 0.2f).coerceAtLeast(16.dp).toSp() }
        val type = MaterialTheme.typography
        Column(
            Modifier
                .testTag(EMPTY_CLOCK_TAG)
                .clearAndSetSemantics { contentDescription = words.spoken },
            verticalArrangement = Arrangement.spacedBy(size * 0.04f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                words.time,
                style = type.displayLarge.copy(fontSize = digits, lineHeight = digits * 1.1f).asValue(),
                color = Term.fg,
                maxLines = 1,
                softWrap = false,
            )
            Text(
                words.date,
                style = type.bodyLarge.copy(fontSize = small, lineHeight = small * 1.3f, letterSpacing = 0.sp),
                color = Term.fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
