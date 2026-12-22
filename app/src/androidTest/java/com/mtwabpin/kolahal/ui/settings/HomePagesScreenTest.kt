// LAST_UPDATED: [2026-12-22 Tue 13:46]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitUntil
import com.mtwabpin.kolahal.widgets.TestWidgets
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Page order with more pages than fit on the screen: a page dragged by its handle. */
@RunWith(AndroidJUnit4::class)
class HomePagesScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private lateinit var vm: TerminalViewModel

    /**
     * The first page, held near the bottom of the list, scrolls it ([com.mtwabpin.kolahal.ui.DragEdgeScroll])
     * and goes past the pages that were on screen. The clock is moved by hand while the page is held: the
     * scroll runs a frame at a time.
     */
    @Test
    fun aPageHeldAtTheEdgeGoesPastThePagesOnScreen() {
        config.set(Keys.WIDGETS_SHOW, "on")
        val widgets = TestWidgets()
        try {
            while (widgets.host.addPage() != null) Unit
            val ids = listOf("log") + widgets.host.pages.value.map { HomeOrder.idOf(it.location) }
            config.set(Keys.HOME_PAGES, ids.joinToString(","))
            compose.runOnUiThread { vm = vms.terminal(app) }
            compose.setContent {
                KolahalTheme {
                    Box(
                        Modifier
                            .size(360.dp, 480.dp)
                            .consumeWindowInsets(WindowInsets.safeDrawing)
                    ) { HomePagesScreen(vm) }
                }
            }
            compose.waitForIdle()
            val onScreen = ids.filter { compose.onAllNodesWithTag("page-$it").fetchSemanticsNodes().isNotEmpty() }
            assertTrue("all the pages fit", onScreen.size < ids.size)
            val scroller = compose.onNode(hasScrollToKeyAction())
            val list = scroller.fetchSemanticsNode().boundsInRoot
            val start = compose.onNodeWithTag("page-log").fetchSemanticsNode().boundsInRoot
            val x = start.right - list.left - with(compose.density) { 24.dp.toPx() }
            val from = start.center.y - list.top
            // Held 20 dp above the list's bottom edge.
            val edge = list.height - with(compose.density) { 20.dp.toPx() }
            compose.mainClock.autoAdvance = false
            try {
                scroller.performTouchInput {
                    down(Offset(x, from))
                    val steps = 20
                    repeat(steps) {
                        advanceEventTime(16)
                        moveBy(Offset(0f, (edge - from) / steps))
                    }
                }
                repeat(90) { i ->
                    compose.mainClock.advanceTimeByFrame()
                    scroller.performTouchInput {
                        advanceEventTime(16)
                        moveBy(Offset(0f, if (i % 2 == 0) 1f else -1f))
                    }
                }
                scroller.performTouchInput { up() }
            } finally {
                compose.mainClock.autoAdvance = true
            }
            waitUntil("it went past the pages on screen") {
                HomeOrder.listed(config[Keys.HOME_PAGES]).indexOf("log") > ids.indexOf(onScreen.last())
            }
        } finally {
            widgets.close()
        }
    }
}
