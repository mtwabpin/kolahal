// LAST_UPDATED: [2026-12-11 Fri 14:27]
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
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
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
import com.mtwabpin.kolahal.productivity.NoteStore
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.terminal.GuiWindow
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.GuiWindows
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitUntil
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
 * A tap on the Todos or Notes card opens its window, as `gui todo` and `gui notes` do: home asks for
 * it ([UiEvent.OpenWindow]) and the window's activity starts. A tap on a todo's row still ticks it,
 * and opens nothing. The cards are drawn with home's own view model, its actions and its data.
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
    }

    /** Draws the built-in card [id] with [vm]'s actions and data, as the widgets page does. */
    private fun show(id: String, vm: TerminalViewModel) = compose.setContent {
        KolahalTheme {
            GuiTheme {
                CompositionLocalProvider(LocalWidgetsShown provides true) {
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
                if (e is UiEvent.OpenWindow) GuiWindows.open(app, e.window, e.note)
            }
        }
        return seen
    }

    /** Watches for [activity] to start; it starts for real, and is closed after the test. */
    private fun watch(activity: Class<out Activity>): Instrumentation.ActivityMonitor =
        instrumentation.addMonitor(activity.name, null, false).also { monitors += it }

    private fun card(id: String) = hasTestTag("widget:${WidgetSource.builtin(id)}")
    private fun inCard(id: String) = card(id) or hasAnyAncestor(card(id))
    private fun hasClickLabel(label: String) =
        SemanticsMatcher("click label \"$label\"") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }

    @Test
    fun aTapOnTheTodosCardOpensTheTodoWindow() {
        val id = todos.add("Water the plants $token")
        val vm = vms.terminal(app)
        val events = asked(vm)
        val opened = watch(TodoActivity::class.java)
        show(WidgetSource.TODOS, vm)
        val row = inCard(WidgetSource.TODOS) and hasText("Water the plants $token") and hasClickAction()
        compose.waitForNode(row)

        // A tap on the row ticks the todo, and opens nothing.
        compose.onNode(row).performClick()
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
}
