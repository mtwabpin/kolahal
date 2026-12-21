// LAST_UPDATED: [2026-12-21 Mon 16:37]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.commands.AllowCommands
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.ReminderStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.agenda.AgendaActivity
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.ui.reminders.RemindersActivity
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.WidgetLook
import com.mtwabpin.kolahal.widgets.WidgetSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CopyOnWriteArrayList

/**
 * A tap on the Todos, Reminders, Notes or Agenda card opens its window, as `gui todo`, `gui reminders`, `gui notes` and
 * `gui agenda` do: home asks for it ([UiEvent.OpenWindow]) and the window's activity starts, and nothing runs in the log. A tap on a todo's row still ticks it,
 * and opens nothing. In the Stack look, Notes' + opens the Notes window on a new note. The cards are drawn with
 * home's own view model, its actions and its data.
 */
@RunWith(AndroidJUnit4::class)
class OwnCardWindowsTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application
    private val todos = TodoStore.get(app)
    private val notes = NoteStore.get(app)
    private val reminders = ReminderStore.get(app)
    private val token = "cardwin${System.nanoTime() % 1_000_000}"
    private val collectors = CoroutineScope(Dispatchers.Default + Job())
    private val monitors = mutableListOf<Instrumentation.ActivityMonitor>()

    /** The todos there before the test: put aside, so the card shows the test's alone, and put back after. */
    private var kept: List<TodoStore.Kept> = emptyList()

    @Before
    fun setUp() {
        kept = todos.all().mapNotNull { todos.take(it.id) }
    }

    @After
    fun tearDown() {
        collectors.cancel()
        monitors.forEach { m ->
            instrumentation.removeMonitor(m)
            m.lastActivity?.finish()
        }
        todos.all().filter { token in it.text }.forEach { todos.remove(it.id) }
        todos.restore(kept)
        notes.all().filter { token in it.text }.forEach { notes.remove(it.id) }
        reminders.all().filter { token in it.text }.forEach { reminders.remove(it.id) }
    }

    /** Draws the built-in card [id] in [look] with [vm]'s actions and data, as the widgets page does. */
    private fun show(id: String, vm: TerminalViewModel, look: WidgetLook = WidgetLook.PLAIN) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true, LocalWidgetLook provides look) {
                    Box(Modifier.width(395.dp)) { OwnWidget(id, 192.dp, vm.widgetActions, vm.widgetFeed.own) }
                }
            }
        }
    }

    /** What [vm] asks home for. The windows it asks for are opened as home opens them ([GuiWindows.open]). */
    private fun asked(vm: TerminalViewModel): List<UiEvent> {
        val seen = CopyOnWriteArrayList<UiEvent>()
        collectors.launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { e ->
                seen += e
                if (e is UiEvent.OpenWindow) GuiWindows.open(app, e.window, e.note, newNote = e.newNote)
            }
        }
        return seen
    }

    /** Watches for [activity] to start; it starts for real, and is closed after the test. */
    private fun watch(activity: Class<out Activity>): Instrumentation.ActivityMonitor =
        instrumentation.addMonitor(activity.name, null, false).also { monitors += it }

    private fun card(id: String) = hasTestTag("widget:${WidgetSource.builtin(id)}")
    private fun inCard(id: String) = card(id) or hasAnyAncestor(card(id))

    @Test
    fun aTapOnTheTodosCardOpensTheTodoWindow() {
        val id = todos.add("Water the plants $token")
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(TodoActivity::class.java)
        show(WidgetSource.TODOS, vm)
        val row = inCard(WidgetSource.TODOS) and hasText("Water the plants $token") and hasClickAction()
        compose.waitForNode(row)

        // A tap on the row's dot, at its start, ticks the todo, and opens nothing (its words open the todo).
        compose.onNode(row).performTouchInput { click(Offset(20.dp.toPx(), centerY)) }
        waitUntil("the todo ticked") { todos.all().single { it.id == id }.done }
        assertEquals(0, opened.hits)
        assertTrue(events.none { it is UiEvent.OpenWindow })

        // A tap on the card's foot, under the row, opens the Todo window.
        compose.onNode(inCard(WidgetSource.TODOS) and hasClickLabel("open todos"))
            .performTouchInput { click(Offset(centerX, height - 2f)) }
        assertNotNull("the Todo window started", opened.waitForActivityWithTimeout(10_000))
        assertEquals(listOf(UiEvent.OpenWindow(GuiWindow.TODO)), events.filterIsInstance<UiEvent.OpenWindow>())
    }

    @Test
    fun aTapOnTheNotesCardOpensTheNotesWindow() {
        notes.add("Gate code 4417 $token")
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(NotesActivity::class.java)
        show(WidgetSource.NOTES, vm)
        compose.waitForNode(inCard(WidgetSource.NOTES) and hasText("Gate code 4417 $token", substring = true))
        compose.onNode(inCard(WidgetSource.NOTES) and hasClickLabel("open notes")).performClick()
        assertNotNull("the Notes window started", opened.waitForActivityWithTimeout(10_000))
        waitUntil("Notes asked for") { UiEvent.OpenWindow(GuiWindow.NOTES) in events }
    }

    /** In the Stack look, + opens the Notes window on a new note, as its New note does: never the prompt or the log. */
    @Test
    fun theStackLooksPlusOpensTheNotesWindowOnANewNote() {
        notes.add("Gate code 4417 $token")
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(NotesActivity::class.java)
        show(WidgetSource.NOTES, vm, WidgetLook.STACK)
        compose.waitForNode(hasTestTag("note-new"))
        compose.onNode(hasTestTag("note-new")).performClick()
        val window = opened.waitForActivityWithTimeout(10_000)
        assertNotNull("the Notes window started", window)
        assertTrue("on a new note", window!!.intent.getBooleanExtra(GuiWindows.EXTRA_NEW_NOTE, false))
        waitUntil("a new note asked for") { UiEvent.OpenWindow(GuiWindow.NOTES, newNote = true) in events }
        assertTrue(events.toString(), events.none { it is UiEvent.FocusPrompt })
    }

    @Test
    fun aTapOnTheRemindersCardOpensTheRemindersWindow() {
        // Not scheduled: no alarm goes off for it. The phone's own may come first on the card.
        reminders.add(System.currentTimeMillis() + 3_600_000L, "Call the bank $token")
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(RemindersActivity::class.java)
        show(WidgetSource.REMINDERS, vm)
        compose.waitForNode(inCard(WidgetSource.REMINDERS) and hasClickLabel("open reminders"))
        compose.onNode(inCard(WidgetSource.REMINDERS) and hasClickLabel("open reminders")).performClick()
        assertNotNull("the Reminders window started", opened.waitForActivityWithTimeout(10_000))
        waitUntil("Reminders asked for") { UiEvent.OpenWindow(GuiWindow.REMINDERS) in events }
    }

    /** The Agenda card's tap opens the Agenda window, as `gui agenda` does: never `agenda` in the log. */
    @Test
    fun aTapOnTheAgendaCardOpensTheAgendaWindow() = tapTheAgendaCard(WidgetLook.PLAIN)

    /** The same in the Now look. */
    @Test
    fun aTapOnTheAgendaCardInTheNowLookOpensTheAgendaWindow() = tapTheAgendaCard(WidgetLook.NOW)

    private fun tapTheAgendaCard(look: WidgetLook) {
        // As the app asks for it. Not taken back after: Android stops an app whose permission is revoked.
        shell("pm grant ${app.packageName} android.permission.READ_CALENDAR")
        AllowCommands.answered(Accesses.CALENDAR, granted = true)
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(AgendaActivity::class.java)
        show(WidgetSource.AGENDA, vm, look)
        val card = inCard(WidgetSource.AGENDA) and hasClickLabel("open the agenda")
        compose.waitForNode(card, ms = 10_000)
        compose.onNode(card).performClick()
        assertNotNull("the Agenda window started", opened.waitForActivityWithTimeout(10_000))
        waitUntil("Agenda asked for") { UiEvent.OpenWindow(GuiWindow.AGENDA) in events }
        // Home stays on the widgets page: nothing turns it to the log.
        assertTrue(events.toString(), events.none { it is UiEvent.ScrollToBottom || it is UiEvent.FocusPrompt })
    }
}
