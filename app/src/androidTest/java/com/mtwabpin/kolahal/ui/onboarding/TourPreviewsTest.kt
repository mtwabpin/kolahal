// REVIEWED: no
package com.mtwabpin.kolahal.ui.onboarding

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.withoutAnimations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The tour's previews. */
@RunWith(AndroidJUnit4::class)
class TourPreviewsTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext.applicationContext as Application

    /**
     * The text on screen: what typing changes. Pictures are left out, as an app's icon can arrive
     * from its loader after the demo stops, which isn't the demo moving.
     */
    private fun shown() = compose.onRoot(useUnmergedTree = true).printToString().lines()
        .filter { "Text = " in it || "EditableText = " in it }.joinToString("\n")

    /** Right to left too, a log line of the tour follows the finger: swiped left, it moves left. */
    @Test
    fun aLineFollowsTheFingerRightToLeft() {
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                KolahalTheme { Column { LogTryPreview() } }
            }
        }
        val line = compose.onNodeWithTag("tour-try-line 0")
        val before = line.getUnclippedBoundsInRoot().left
        line.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(-10.dp.toPx(), 0f)) }
        }
        compose.waitForIdle()
        val held = line.getUnclippedBoundsInRoot().left
        line.performTouchInput { up() }
        assertTrue("from $before to $held", held < before)
    }

    /** The typing demo plays only while it shows: behind another app it would wake twice a second and search the apps. */
    @Test
    fun theTypingDemoStopsOffScreen() = withAnimations {
        val vm = vms.terminal(app)
        val owner = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
                .apply { currentState = Lifecycle.State.RESUMED }
            override val lifecycle: Lifecycle get() = registry
        }
        compose.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides owner) {
                KolahalTheme {
                    Column {
                        TypingPreview(
                            vm
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        // On screen it types: something changes within a few seconds.
        val first = shown()
        var moved = false
        repeat(40) {
            if (!moved) {
                compose.mainClock.advanceTimeBy(200)
                moved = shown() != first
            }
        }
        assumeTrue("no app here for the demo to type", moved)

        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.mainClock.advanceTimeBy(200)
        val stopped = shown()
        repeat(20) { compose.mainClock.advanceTimeBy(500) }
        assertEquals(stopped, shown())
    }

    /** With Android's animations off (Remove animations) the typing demo shows the lines it leaves, and nothing changes after. */
    @Test
    fun withAnimationsOffTheTypingDemoStandsStill() = withoutAnimations {
        AppRepository.get(app).refresh()
        val vm = vms.terminal(app)
        compose.setContent { KolahalTheme { Column { TypingPreview(vm) } } }
        compose.waitFor("the finished lines", 15_000) { shown().let { "Launched " in it && "OS  Android" in it } }
        val still = shown()
        repeat(20) {
            compose.mainClock.advanceTimeBy(500)
            assertEquals(still, shown())
        }
    }
}
