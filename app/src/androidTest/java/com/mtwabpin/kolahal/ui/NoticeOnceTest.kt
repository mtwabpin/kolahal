// LAST_UPDATED: [2026-12-20 Sun 10:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.terminal.TodoViewModel
import com.mtwabpin.kolahal.ui.todo.TodoActivity
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger

/**
 * A page's notice shows once ([rememberNoticeSnackbar]): gone from the Todo window, it doesn't come back,
 * nor its Undo, when the window is built again (as after a rotation or a theme change) from the same
 * view model. One still showing then shows again. Notes, Reminders and the pages share the snackbar.
 */
@RunWith(AndroidJUnit4::class)
class NoticeOnceTest {
    @get:Rule
    val compose = createAndroidComposeRule<TodoActivity>()

    private val logs = LogRepository.get(InstrumentationRegistry.getInstrumentation().targetContext)
    private var logStart = 0L

    @Before
    fun setUp() {
        logStart = logs.maxId()
    }

    @After
    fun tearDown() {
        logs.recent(50).filter { it.id > logStart }.forEach { logs.delete(it.id) }
    }

    private fun vm(): TodoViewModel {
        lateinit var vm: TodoViewModel
        compose.activityRule.scenario.onActivity { vm = ViewModelProvider(it)[TodoViewModel::class.java] }
        return vm
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

    /** Rebuilds the window, as a rotation does: a new activity, the same view model. */
    private fun rebuild() {
        val before = vm()
        compose.activityRule.scenario.recreate()
        assertEquals("the same view model", before, vm())
    }

    /** No longer there after the rebuild, and stays so. */
    private fun staysGone(text: String) {
        compose.waitForIdle()
        repeat(20) {
            Thread.sleep(50)
            compose.waitForIdle()
            assertFalse("“$text” came back", shown(text))
        }
    }

    @Test
    fun aNoticeGoneDoesNotComeBack() {
        val text = "$MARK timed out"
        val notices = vm().notices
        compose.runOnUiThread { notices.show(text) }
        compose.waitForText(text)
        compose.waitFor("“$text” goes", ms = 15_000) { !shown(text) }
        rebuild()
        staysGone(text)
    }

    @Test
    fun anUndoTakenIsNotOfferedAgain() {
        val text = "$MARK deleted"
        val undos = AtomicInteger()
        val notices = vm().notices
        compose.runOnUiThread { notices.show(text, undo = { undos.incrementAndGet() }) }
        compose.waitForText("Undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo runs") { undos.get() == 1 }
        compose.waitFor("“$text” goes") { !shown(text) }
        rebuild()
        staysGone(text)
        staysGone("Undo")
        assertEquals(1, undos.get())
    }

    @Test
    fun aNoticeStillShowingShowsAgain() {
        val text = "$MARK showing"
        val notices = vm().notices
        compose.runOnUiThread { notices.show(text, undo = {}) }
        compose.waitForText(text)
        rebuild()
        compose.waitForText(text)
    }

    companion object {
        const val MARK = "notice-once-test"
    }
}
