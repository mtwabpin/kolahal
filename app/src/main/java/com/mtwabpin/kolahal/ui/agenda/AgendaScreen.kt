// LAST_UPDATED: [2026-12-20 Sun 11:03]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.agenda

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.AgendaList
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyNote
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.Instant
import java.time.ZoneId

/**
 * Agenda (`gui agenda`), in its window of its own ([AgendaActivity]): the phone's calendar for the
 * next 14 days ([AgendaList]), under Today, Tomorrow and the dates. Back closes the window ([onClose]).
 * - Each event is a row: its time ("10:00–11:00", "All day"), its title, and its place under it.
 *   One that is on now says "Now · " before its time. A tap opens it in the calendar app, at that
 *   time of a repeating event, as an `agenda` line does.
 * - Days with nothing are left out; with no event at all it says so ([AgendaList.EMPTY]).
 * - Without the calendar permission one line says so, with Allow ([onAllow]).
 * - It reads the calendar again each time the window comes to the front, at each change the
 *   calendar reports, and on a new day; the rows move on with the minute: an event that ends leaves.
 * - The personal profile's calendar alone, as `agenda` reads it.
 *
 * [onOpen] opens an event; a test hands its own.
 */
@Composable
internal fun AgendaScreen(
    onClose: () -> Unit,
    onAllow: () -> Unit,
    onOpen: (Context, AgendaEvent) -> Unit = ::openInCalendar,
) {
    val context = LocalContext.current
    // Counts the window's returns to the front, also from the permission's question: each reads again.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumes++ }
    val allowed = remember(resumes) { Agenda.hasPermission(context) }
    val changes = rememberCalendarChanges(context, allowed)
    val clock24 = rememberClock24()
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val now = minute.time
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    // Nothing until the window is in front: then the first read.
    val events by produceIo<List<AgendaEvent>?>(null, allowed, resumes, changes, today, zone, what = "Agenda") {
        if (!allowed || resumes == 0) null else Agenda.query(context, today, AgendaList.DAYS, zone)
    }
    val days = remember(events, now, zone, clock24) { events?.let { AgendaList.days(it, zone, now, clock24) } }

    CommandScreen(title = { Text("Agenda") }, onBack = onClose) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding(),
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("agenda-list"),
        ) {
            when {
                !allowed && resumes > 0 -> item(key = "access") {
                    AccessNeeded(Accesses.CALENDAR, { onAllow() }, Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                }
                days == null -> Unit // the first read; the rows come within a frame or two
                days.isEmpty() -> animatedItem(key = "empty") { EmptyNote(AgendaList.EMPTY) }
                else -> days.forEach { day ->
                    item(key = "day-${day.date}") { Box(Modifier.animateItem()) { GroupHeader(day.label) } }
                    // An all-day event of several days is under each of them: its key has the day.
                    itemsIndexed(day.rows, key = { _, r -> "${day.date}-${r.event.id}-${r.event.begin}" }) { i, row ->
                        AgendaRow(row, i, day.rows.size, Modifier.animateItem()) { onOpen(context, row.event) }
                    }
                }
            }
        }
    }
}

/**
 * One event: its time over its title, and its place under it. One that is on now has its time in
 * the primary color. A screen reader hears it as one line ([AgendaList.Row.spoken]).
 */
@Composable
private fun AgendaRow(row: AgendaList.Row, index: Int, count: Int, modifier: Modifier, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SegmentedListItem(
        onClick = onOpen,
        shapes = segShapes(index, count),
        colors = segColors(),
        overlineContent = {
            Text(
                row.shownTime,
                color = if (row.now) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        supportingContent = row.event.where?.let { where ->
            { Text(where, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {}) }
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("agenda-event-${row.event.id}"),
    ) {
        Text(
            row.event.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics { contentDescription = row.spoken },
        )
    }
}

/** Opens [e] in the calendar app, at its time, as the card's and the log's taps do. Nothing happens with no calendar app. */
private fun openInCalendar(context: Context, e: AgendaEvent) {
    runCatching { context.startActivity(WidgetActions.eventIntent(e.id, e)) }
}

/**
 * A count that rises at each change the calendar reports, while Kolahal may read it ([allowed]).
 * The provider tells of every change to its events, from any app or a sync.
 */
@Composable
private fun rememberCalendarChanges(context: Context, allowed: Boolean): Int {
    var changes by remember { mutableIntStateOf(0) }
    DisposableEffect(context, allowed) {
        val resolver = context.contentResolver
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                changes++
            }
        }
        val watching = allowed && runCatching {
            resolver.registerContentObserver(CalendarContract.Events.CONTENT_URI, true, observer)
        }.isSuccess
        onDispose { if (watching) resolver.unregisterContentObserver(observer) }
    }
    return changes
}
