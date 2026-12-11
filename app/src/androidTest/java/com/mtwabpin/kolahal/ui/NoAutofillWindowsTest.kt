// LAST_UPDATED: [2026-12-11 Fri 22:33]
// REVIEWED: no
package com.mtwabpin.kolahal.ui

import android.app.Activity
import android.app.ActivityManager
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.autofill.ContentDataType
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.MainActivity
import com.mtwabpin.kolahal.PagesWindowClosed
import com.mtwabpin.kolahal.notFirstStart
import com.mtwabpin.kolahal.terminal.SharedTerminal
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.notes.NotesActivity
import com.mtwabpin.kolahal.waitForValue
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Password managers are never offered anything in Kolahal ([noAutofill], [com.mtwabpin.kolahal.AutofillOff]):
 * home's, the pages' and a work window's windows are excluded from autofill, all they hold included,
 * and home's prompt says it holds nothing to fill. NoAutofillSheetTest has a sheet's and a dialog's fields.
 */
@RunWith(AndroidJUnit4::class)
class NoAutofillWindowsTest {
    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val pagesClosed = PagesWindowClosed()

    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    @Before
    fun setUp() {
        notFirstStart(context)
        closeNotes()
    }

    @After
    fun tearDown() = closeNotes()

    private fun closeNotes() = context.getSystemService(ActivityManager::class.java).appTasks
        .filter { runCatching { it.taskInfo?.baseIntent?.component?.className == NotesActivity::class.java.name }.getOrDefault(false) }
        .forEach { runCatching { it.finishAndRemoveTask() } }

    /** The resumed activity of class [type], once there is one. */
    private fun <T : Activity> resumed(type: Class<T>): T = waitForValue("${type.simpleName} in front") {
        var found: T? = null
        instrumentation.runOnMainSync {
            found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance(type).firstOrNull()
        }
        found
    }

    /** [activity]'s window and what it holds: the window says none of it is for autofill. */
    private fun assertExcluded(activity: Activity) {
        instrumentation.runOnMainSync {
            val decor = activity.window.decorView
            assertEquals(
                "${activity.javaClass.simpleName}'s window",
                View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS,
                decor.importantForAutofill,
            )
            // The Compose view, which marks itself important, is left out by the window above it.
            val content = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
            assertFalse("${activity.javaClass.simpleName}'s content", content.isImportantForAutofill)
        }
    }

    /**
     * Every text field showing, at least one: none has anything to fill. The prompt may still carry a
     * password hint (its Password keyboard turns the keyboard's suggestions off): with nothing to fill,
     * Compose never tells Android it was entered, so the hint reaches no service.
     */
    private fun assertFieldsHoldNothingToFill() {
        compose.waitForIdle()
        val fields = compose.onAllNodes(hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes()
        assertTrue("a text field shows", fields.isNotEmpty())
        fields.forEach {
            assertEquals(ContentDataType.None, it.config.getOrNull(SemanticsProperties.ContentDataType))
        }
    }

    private fun home(block: (TerminalViewModel) -> Unit) =
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            lateinit var vm: TerminalViewModel
            scenario.onActivity { vm = SharedTerminal.of(it) }
            block(vm)
        }

    @Test
    fun homesWindowAndPromptAreKeptFromAutofill() {
        home {
            assertExcluded(resumed(MainActivity::class.java))
            assertFieldsHoldNothingToFill()
        }
    }

    @Test
    fun thePagesWindowIsKeptFromAutofill() {
        home { vm ->
            vm.runCommand("settings")
            assertExcluded(resumed(PagesActivity::class.java))
        }
    }

    @Test
    fun aWorkWindowIsKeptFromAutofill() {
        home { vm ->
            vm.runCommand("gui notes")
            assertExcluded(resumed(NotesActivity::class.java))
        }
    }
}
