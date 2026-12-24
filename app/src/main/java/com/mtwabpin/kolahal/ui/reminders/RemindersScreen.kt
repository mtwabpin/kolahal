// LAST_UPDATED: [2026-12-24 Thu 16:56]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reminders

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.PastReminder
import com.mtwabpin.kolahal.productivity.Reminder
import com.mtwabpin.kolahal.productivity.ReminderGroups
import com.mtwabpin.kolahal.productivity.ReminderPhrase
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.Repeat
import com.mtwabpin.kolahal.terminal.ReminderActions
import com.mtwabpin.kolahal.terminal.RemindersViewModel
import com.mtwabpin.kolahal.ui.CommandScreen
import com.mtwabpin.kolahal.ui.EmptyPage
import com.mtwabpin.kolahal.ui.EmptyPicture
import com.mtwabpin.kolahal.ui.FocusWhenAsked
import com.mtwabpin.kolahal.ui.FoldHeader
import com.mtwabpin.kolahal.ui.GroupHeader
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.ui.LabeledIconButton
import com.mtwabpin.kolahal.ui.MenuPopup
import com.mtwabpin.kolahal.ui.animatedItem
import com.mtwabpin.kolahal.ui.home.rememberNow
import com.mtwabpin.kolahal.ui.pageSides
import com.mtwabpin.kolahal.ui.produceIo
import com.mtwabpin.kolahal.ui.rememberNoticeSnackbar
import com.mtwabpin.kolahal.ui.theme.navigationBarScrim
import com.mtwabpin.kolahal.ui.theme.segShapes
import com.mtwabpin.kolahal.ui.widgets.rememberClock24
import java.time.ZoneId

/**
 * Reminders (`gui reminders`), in its window of its own ([RemindersActivity]): the reminders,
 * soonest first, under Today, Tomorrow, Later and Repeating ([ReminderGroups]), with a field to add
 * one docked at the bottom. Back closes the window ([onClose]).
 * - The composer ([ReminderComposer]): the words, When and Repeat chips, and Add. A time typed
 *   among the words is read as `remind` reads it ([ReminderPhrase]), first or last: `in 20 min call
 *   mom`, `call mom in 20 min`.
 * - Each row has the reminder's text, and its time and how it repeats under it ([ReminderRow]). A
 *   tap opens Edit; a swipe snoozes it or deletes it; a long press offers Snooze 10 min, Snooze 1 hour,
 *   Edit and Delete ([ReminderActionsSheet]). Delete shows Undo ([ReminderActions]).
 * - Past, last: the reminders that went off once ([ReminderStore.past]), the last one first, under
 *   "Past · 5", folded until a tap opens it ([FoldHeader]), as the Todo page's Done is; it stays
 *   open or folded while the page is open, as Done does. Each row has the text and when it went
 *   off ("Today 09:00"), dimmed once handled ([PastReminderRow]). A tap opens Remind again, the
 *   same sheet as Edit, on its words ([RemindAgainSheet]); a swipe right reminds again in 10 min,
 *   a swipe left removes it with Undo; a long press offers Remind in 10 min, Remind in 1 hour,
 *   Remind again… and Remove ([PastActionsSheet]). Setting it again marks it handled. With no
 *   history there is no Past at all.
 * - The ? beside the title shows what you can type ([ReminderHelpSheet]); while there is history,
 *   a ⋮ beside it offers Clear history, which removes it all, with one Undo.
 * - The list follows writes made anywhere: the prompt, a reminder that fires, a plugin
 *   ([ReminderStore.changes]), and the groups move on with the clock.
 */
@Composable
internal fun RemindersScreen(vm: RemindersViewModel, onClose: () -> Unit) {
    val actions = vm.actions
    val context = LocalContext.current
    val store = remember { ReminderStore.get(context) }
    val changes by store.changes.collectAsStateWithLifecycle()
    val reminders by produceIo<List<Reminder>?>(null, changes, what = "Reminders") { store.all() }
    val past by produceIo<List<PastReminder>>(emptyList(), changes, what = "Past reminders") { store.past() }
    val snackbar = rememberNoticeSnackbar(vm.notices.current)
    val clock24 = rememberClock24()
    val (minute, zoneChanges) = rememberNow()
    val zone = remember(zoneChanges) { ZoneId.systemDefault() }
    val nowMs = minute.time
    val groups = remember(reminders, nowMs, zone) { reminders?.let { ReminderGroups.of(it, nowMs, zone) } }
    val draft = rememberAddDraft()
    val at = rememberMoment()
    var editing by remember { mutableStateOf<Reminder?>(null) }
    var holding by remember { mutableStateOf<Reminder?>(null) }
    var again by remember { mutableStateOf<PastReminder?>(null) }
    var holdingPast by remember { mutableStateOf<PastReminder?>(null) }
    var help by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var pastOpen by rememberSaveable { mutableStateOf(false) }
    // An empty Reminders card's Add reminder ([RemindersViewModel.compose]): the composer takes the focus.
    val addFocus = remember { FocusRequester() }
    val composing by vm.composing.collectAsStateWithLifecycle()
    FocusWhenAsked(composing, addFocus, vm::composed)
    // A tap on a reminder in the agenda ([RemindersViewModel.edit]): its Edit opens once the list is read.
    // One that is gone by then shows the list alone.
    val asked by vm.asked.collectAsStateWithLifecycle()
    LaunchedEffect(asked, reminders) {
        val id = asked ?: return@LaunchedEffect
        val list = reminders ?: return@LaunchedEffect
        list.firstOrNull { it.id == id }?.let { editing = it }
        vm.askedDone()
    }

    CommandScreen(
        title = { Text("Reminders") },
        onBack = onClose,
        snackbar = snackbar,
        titleActions = {
            LabeledIconButton(R.drawable.ic_help, "What you can type", onClick = { help = true }, modifier = Modifier.testTag("reminder-help"))
            // Only while there is history to clear.
            if (past.isNotEmpty()) Box {
                LabeledIconButton(
                    R.drawable.ic_more_vert,
                    "More options",
                    onClick = { menu = true },
                    modifier = Modifier.testTag("reminder-menu"),
                )
                MenuPopup(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuGroup(shapes = MenuDefaults.groupShape(0, 1)) {
                        DropdownMenuItem(
                            text = { Text("Clear history") },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_clear_all), null) },
                            shape = MenuDefaults.itemShape(0, 1).shape,
                            onClick = {
                                menu = false
                                actions.clearPast()
                            },
                            modifier = Modifier.testTag("reminder-clear-history"),
                        )
                    }
                }
            }
        },
        // Docked at the bottom like a chat box: Enter or Add sets the reminder and keeps the keyboard
        // up, with the field right on it, for the next one.
        bottomBar = { ReminderComposer(draft, at, clock24, onAdd = { read, lost -> actions.add(read, lost) }, focus = addFocus) },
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
                .testTag("reminder-list"),
        ) {
            when {
                groups == null -> Unit // the first read; the rows come within a frame or two
                // It fades out as the first reminder comes.
                groups.isEmpty() -> animatedItem(key = "empty") {
                    EmptyPage(EmptyPicture.REMINDERS, "No reminders", "Add one below: what, then when")
                }
                else -> groups.forEach { (group, list) ->
                    item(key = "group-${group.name}") { Box(Modifier.animateItem()) { GroupHeader(group.title, first = group == groups.first().first) } }
                    itemsIndexed(list, key = { _, r -> r.id }) { i, r ->
                        ReminderRow(
                            r,
                            ReminderGroups.timeLabel(r, group, nowMs, zone, clock24),
                            i,
                            list.size,
                            Modifier.animateItem(),
                            onEdit = { editing = r },
                            onHold = { holding = r },
                            onSnooze = { actions.snooze(r, 10) },
                            onDelete = { actions.cancel(r) },
                        )
                    }
                }
            }
            if (groups != null && past.isNotEmpty()) {
                val count = if (pastOpen) past.size + 1 else 1
                item(key = "past-gap") { Spacer(Modifier.height(8.dp)) }
                item(key = "past-head") {
                    FoldHeader("Past · ${past.size}", pastOpen, segShapes(0, count), tag = "reminder-past-head", modifier = Modifier.animateItem()) {
                        pastOpen = !pastOpen
                    }
                }
                // Keys of their own: a past one's id may be a pending reminder's too.
                if (pastOpen) itemsIndexed(past, key = { _, p -> "past-${p.id}" }) { i, p ->
                    PastReminderRow(
                        p,
                        ReminderGroups.pastLabel(p.at, nowMs, zone, clock24),
                        segShapes(i + 1, count),
                        Modifier.animateItem(),
                        onAgain = { again = p },
                        onHold = { holdingPast = p },
                        onRemind = { actions.remindIn(p, 10) },
                        onRemove = { actions.removePast(p) },
                    )
                }
            }
        }
    }

    if (help) ReminderHelpSheet(at, clock24, onDismiss = { help = false })
    holding?.let { r ->
        val repeat = r.repeat?.let { runCatching { Repeat.label(it) }.getOrNull() } ?: "once"
        ReminderActionsSheet(
            r,
            "${TimeFormats.whenLabel(r.at, System.currentTimeMillis(), zone, clock24, capital = true)} · $repeat",
            onDismiss = { holding = null },
            onSnooze = { minutes -> actions.snooze(r, minutes) },
            onEdit = { editing = r },
            onDelete = { actions.cancel(r) },
        )
    }
    editing?.let { r ->
        EditReminderSheet(
            r,
            at,
            clock24,
            onDismiss = { editing = null },
            onSave = { due, text -> actions.edit(r, due, text) },
            onDelete = { actions.cancel(r) },
        )
    }
    holdingPast?.let { p ->
        PastActionsSheet(
            p,
            ReminderGroups.pastLabel(p.at, System.currentTimeMillis(), zone, clock24),
            onDismiss = { holdingPast = null },
            onRemind = { minutes -> actions.remindIn(p, minutes) },
            onAgain = { again = p },
            onRemove = { actions.removePast(p) },
        )
    }
    again?.let { p ->
        RemindAgainSheet(
            p,
            at,
            clock24,
            onDismiss = { again = null },
            onSave = { due, text -> actions.remindAgain(p, due, text) },
        )
    }
}
