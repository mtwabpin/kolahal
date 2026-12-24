// LAST_UPDATED: [2026-12-24 Thu 16:56]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.agenda

import android.app.Application
import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.CalendarContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.productivity.Agenda
import com.mtwabpin.kolahal.productivity.AgendaEvent
import com.mtwabpin.kolahal.productivity.AgendaList
import com.mtwabpin.kolahal.productivity.DayPlan
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.Todo
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.AgendaViewModel
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.WidgetActions
import com.mtwabpin.kolahal.ui.AccessNeeded
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.onFirstLine
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.rememberStartPress
import com.mtwabpin.kolahal.ui.startPress
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segColors
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.todo.CHECK_REACH
import com.mtwabpin.kolahal.ui.todo.checkWords
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.Instant
import java.time.ZoneId

/**
 * Agenda (`gui agenda`), in its window of its own ([AgendaActivity]): the phone's calendar, the
 * reminders and the todos with a due day for the next 14 days in one list ([AgendaList]), under Today,
 * Tomorrow and the dates. Back closes the window ([onClose]). The reminders and todos, and the menu, are Lab's
 * ([Lab.Feature.AGENDA]): without it the window has the calendar alone.
 * - Each event is a row: its time ("10:00–11:00", "All day"), its title, and its place under it.
 *   One that is on now says "Now · " before its time. A tap opens it in the calendar app, at that
 *   time of a repeating event, as an `agenda` line does.
 * - A reminder has a bell, and a tap opens its Edit in the Reminders window ([onReminder]). A todo has
 *   its checkbox, which ticks it with Undo as the Todo window's does ([vm]), and a tap on the rest of
 *   its row opens its page there ([onTodo]).
 * - The menu's Hide reminders and todos leaves the calendar alone (`agenda.todos`).
 * - Days with nothing are left out; with no event at all it says so ([AgendaList.EMPTY]).
 * - Without the calendar permission the reminders and todos still show, under one row that asks for it
 *   ([onAllow]). With them hidden, one line says so, with Allow.
 * - It reads the calendar again each time the window comes to the front, at each change the
 *   calendar reports, and on a new day; the rows move on with the minute: an event that ends leaves.
 *   Reminders and todos follow each write, made anywhere.
 * - The personal profile's calendar alone, as `agenda` reads it.
 *
 * [onOpen] opens an event, [onReminder] a reminder and [onTodo] a todo; a test hands its own.
 */
@Composable
internal fun AgendaScreen(
    onClose: () -> Unit,
    onAllow: () -> Unit,
    onOpen: (Context, AgendaEvent) -> Unit = ::openInCalendar,
    onReminder: (Context, Long) -> Unit = { c, id -> GuiWindows.open(c, GuiWindow.REMINDERS, reminder = id) },
    onTodo: (Context, Long) -> Unit = { c, id -> GuiWindows.open(c, GuiWindow.TODO, todo = id) },
    vm: AgendaViewModel = rememberAgendaViewModel(),
) {
    val context = LocalContext.current
    val config = remember(context) { Config.get(context) }
    val version by config.version.collectAsStateWithLifecycle()
    // Whether reminders and todos show among the events.
    val offered = Lab.has(Lab.Feature.AGENDA)
    val plans = remember(config, version, offered) { offered && config[Keys.AGENDA_PLANS] }
    var menu by remember { mutableStateOf(false) }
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
        when {
            resumes == 0 -> null
            // Nothing to read: the reminders and todos show alone.
            !allowed -> emptyList()
            else -> Agenda.query(context, today, AgendaList.DAYS, zone)
        }
    }
    val reminderStore = remember(context) { ReminderStore.get(context) }
    val todoStore = remember(context) { TodoStore.get(context) }
    val reminderChanges by reminderStore.changes.collectAsStateWithLifecycle()
    val todoChanges by todoStore.changes.collectAsStateWithLifecycle()
    val reminders by produceIo<List<Reminder>?>(if (plans) null else emptyList(), plans, reminderChanges, what = "Reminders") {
        if (plans) reminderStore.all() else emptyList()
    }
    val todos by produceIo<List<Todo>?>(if (plans) null else emptyList(), plans, todoChanges, what = "Todos") {
        if (plans) todoStore.open() else emptyList()
    }
    // All three at once, so nothing moves down as another list comes in.
    val days = remember(events, reminders, todos, now, zone, clock24) {
        val e = events ?: return@remember null
        val r = reminders ?: return@remember null
        val t = todos ?: return@remember null
        AgendaList.days(e, zone, now, clock24, reminders = r, todos = t)
    }

    CommandScreen(
        title = { Text("Agenda") },
        onBack = onClose,
        snackbar = rememberNoticeSnackbar(vm.notices.current),
        titleActions = {
            if (offered) Box {
                LabeledIconButton(R.drawable.ic_more_vert, "More options", onClick = { menu = true }, modifier = Modifier.testTag("agenda-menu"))
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text(if (plans) "Hide reminders and todos" else "Show reminders and todos") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_checklist), null) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            onClick = {
                                menu = false
                                config.set(Keys.AGENDA_PLANS, if (plans) "off" else "on")
                            },
                            modifier = Modifier.testTag("agenda-plans"),
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            contentPadding = pageSides().padding(
                top = padding.calculateTopPadding() + LIST_TOP,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
            modifier = Modifier
                .fillMaxSize()
                .navigationBarScrim()
                .testTag("agenda-list"),
        ) {
            // With reminders and todos to show, the ask is one row over them.
            if (!allowed && resumes > 0 && plans) item(key = "access") { AllowRow(Modifier.animateItem(), onAllow) }
            when {
                !allowed && resumes > 0 && !plans -> item(key = "access") {
                    AccessNeeded(Accesses.CALENDAR, { onAllow() }, Modifier.padding(horizontal = 16.dp))
                }
                days == null -> Unit // the first read; the rows come within a frame or two
                days.isEmpty() -> animatedItem(key = "empty") {
                    EmptyPage(EmptyPicture.AGENDA, AgendaList.EMPTY, AgendaList.emptyLine(allowed, plans))
                }
                else -> days.forEachIndexed { d, day ->
                    item(key = "day-${day.date}") { Box(Modifier.animateItem()) { GroupHeader(day.label, first = d == 0 && (allowed || resumes == 0 || !plans)) } }
                    // An all-day event of several days is under each of them: its key has the day.
                    itemsIndexed(day.rows, key = { _, r -> rowKey(day, r) }) { i, row ->
                        val at = Modifier.animateItem()
                        when (val item = row.item) {
                            is DayPlan.Event -> AgendaRow(row, i, day.rows.size, at.testTag("agenda-event-${item.event.id}"), if (plans) R.drawable.ic_calendar else null) {
                                onOpen(context, item.event)
                            }
                            is DayPlan.Remind -> AgendaRow(row, i, day.rows.size, at.testTag("agenda-reminder-${item.reminder.id}"), R.drawable.ic_notifications) {
                                onReminder(context, item.reminder.id)
                            }
                            is DayPlan.Task -> TodoRow(row, item, i, day.rows.size, at, onOpen = { onTodo(context, item.todo.id) }) {
                                vm.todos.toggle(item.todo)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The view model of a screen shown without the window (a test): kept while the screen shows. */
@Composable
private fun rememberAgendaViewModel(): AgendaViewModel {
    val app = LocalContext.current.applicationContext as Application
    return remember(app) { AgendaViewModel(app) }
}

/** What tells [row] of [day] apart: a repeating thing is under several days, a todo under one. */
private fun rowKey(day: AgendaList.Day, row: AgendaList.Row): String = when (val item = row.item) {
    is DayPlan.Event -> "${day.date}-${item.event.id}-${item.event.begin}"
    is DayPlan.Remind -> "${day.date}-reminder-${item.reminder.id}"
    is DayPlan.Task -> "todo-${item.todo.id}"
}

/** The ask for the calendar over the reminders and todos: one row, whose tap asks ([onAllow]). */
@Composable
private fun AllowRow(modifier: Modifier, onAllow: () -> Unit) {
    SegmentedListItem(
        onClick = onAllow,
        shapes = segShapes(0, 1),
        colors = segColors(),
        leadingContent = { Icon(painterResource(R.drawable.ic_calendar), null, Modifier.onFirstLine()) },
        supportingContent = { Text("Tap to allow calendar access") },
        modifier = modifier
            .fillMaxWidth()
            .testTag("agenda-allow"),
    ) { Text("Show calendar events too") }
}

/**
 * One event or reminder: its time over its title, and its place, or what it is, under it, after its
 * [icon] if it has one. An event that is on now has its time in the primary color. A screen reader
 * hears it as one line ([AgendaList.Row.spoken]).
 */
@Composable
private fun AgendaRow(row: AgendaList.Row, index: Int, count: Int, modifier: Modifier, icon: Int?, onOpen: () -> Unit) {
    SegmentedListItem(
        onClick = onOpen,
        shapes = segShapes(index, count),
        colors = segColors(),
        leadingContent = icon?.let { { Icon(painterResource(it), null) } },
        overlineContent = { RowTime(row) },
        supportingContent = row.detail?.let { { RowDetail(it) } },
        modifier = modifier.fillMaxWidth(),
    ) { RowTitle(row) }
}

/**
 * One todo: as [AgendaRow], after its checkbox. The checkbox ticks it ([onToggle]) and is an item of
 * its own for a screen reader; so does a tap anywhere left of the text ([CHECK_REACH]), as on the Todo
 * page. A tap on the rest opens the todo ([onOpen]).
 */
@Composable
private fun TodoRow(
    row: AgendaList.Row,
    task: DayPlan.Task,
    index: Int,
    count: Int,
    modifier: Modifier,
    onOpen: () -> Unit,
    onToggle: () -> Unit,
) {
    val press = rememberStartPress()
    SegmentedListItem(
        onClick = { if (press.take()) onToggle() else onOpen() },
        shapes = segShapes(index, count),
        colors = segColors(),
        leadingContent = {
            Checkbox(
                checked = false,
                onCheckedChange = { onToggle() },
                modifier = Modifier
                    .semantics { contentDescription = checkWords(task.todo) }
                    .testTag("agenda-check-${task.todo.id}"),
            )
        },
        overlineContent = { RowTime(row, overdue = task.overdue) },
        supportingContent = row.detail?.let { { RowDetail(it) } },
        modifier = modifier
            .startPress(press, CHECK_REACH)
            .fillMaxWidth()
            .semantics {
                onClick(label = "Open") {
                    onOpen()
                    true
                }
            }
            .testTag("agenda-todo-${task.todo.id}"),
    ) { RowTitle(row) }
}

/** The line over a row's title: primary while it is on now, the error color once it is [overdue], as a todo's chip is. */
@Composable
private fun RowTime(row: AgendaList.Row, overdue: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Text(
        row.shownTime,
        color = when {
            overdue -> colors.error
            row.now -> colors.primary
            else -> colors.onSurfaceVariant
        },
        modifier = Modifier.clearAndSetSemantics {},
    )
}

@Composable
private fun RowDetail(detail: String) =
    Text(detail, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {})

@Composable
private fun RowTitle(row: AgendaList.Row) = Text(
    row.title,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
    modifier = Modifier.clearAndSetSemantics { contentDescription = row.spoken },
)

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
