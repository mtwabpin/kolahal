// LAST_UPDATED: [2026-12-10 Thu 19:04]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import android.content.Context
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.onboarding.OnboardingScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * With three-button navigation, as MainActivity draws (edge to edge, the bar see-through): what a
 * page keeps at its bottom sits above the buttons, and a list scrolling under them doesn't show
 * between them. The emulator is switched to three buttons for these, and back after.
 */
@RunWith(AndroidJUnit4::class)
class NavigationButtonsTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    @get:Rule
    val configReset = ConfigReset()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private lateinit var vm: TerminalViewModel

    /** Where home notes that its first run's tour was shown: set, so no tour takes a page's place. */
    private val launcher = app.getSharedPreferences("launcher", Context.MODE_PRIVATE)
    private val toured = launcher.contains("intro_shown")

    @After
    fun tearDown() {
        if (!toured) launcher.edit().remove("intro_shown").commit()
    }

    companion object {
        private const val THREE_BUTTONS = "com.android.internal.systemui.navbar.threebutton"

        /** The navigation overlay and mode the emulator had, put back after. */
        private var overlay: String? = null
        private var mode = ""

        private fun navigationMode() = shell("settings get secure navigation_mode").trim()

        /** Switches to [to] and waits for it: activities started while it applies are started again, under a test. */
        private fun switchTo(to: String, modeAfter: String) {
            shell("cmd overlay enable-exclusive --category $to")
            val until = System.currentTimeMillis() + 10_000
            while (navigationMode() != modeAfter && System.currentTimeMillis() < until) Thread.sleep(
                200
            )
            Thread.sleep(2_000)
        }

        @BeforeClass
        @JvmStatic
        fun threeButtons() {
            mode = navigationMode()
            overlay =
                shell("cmd overlay list").lines().firstOrNull { "[x]" in it && ".navbar." in it }
                    ?.substringAfter("]")?.trim()
            if (overlay != THREE_BUTTONS) switchTo(THREE_BUTTONS, "0")
        }

        @AfterClass
        @JvmStatic
        fun putBack() {
            overlay?.takeIf { it != THREE_BUTTONS }?.let { switchTo(it, mode) }
        }
    }

    /** [screen] filling the window as MainActivity shows it, once the window has the buttons' inset. */
    private fun show(screen: Screen, content: @Composable () -> Unit) {
        launcher.edit().putBoolean("intro_shown", true).commit()
        compose.runOnUiThread {
            compose.activity.enableEdgeToEdge(
                SystemBarStyle.dark(Color.TRANSPARENT),
                SystemBarStyle.dark(Color.TRANSPARENT)
            )
            vm = vms.terminal(app)
            vm.openScreen(screen)
        }
        compose.setContent { KolahalTheme { content() } }
        val buttons = runCatching { compose.waitUntil(10_000) { buttonsHeight() > 0.dp } }.isSuccess
        assumeTrue("no three-button navigation on this device", buttons)
    }

    /** How tall the navigation buttons are: 0 with gesture navigation, whose handle takes no taps. */
    private fun buttonsHeight(): Dp = compose.runOnIdle {
        val insets = ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
            ?: return@runOnIdle 0.dp
        (insets.getInsets(WindowInsetsCompat.Type.tappableElement()).bottom / compose.activity.resources.displayMetrics.density).dp
    }

    /** Where the buttons start, from the top of the window. */
    private fun buttonsTop(): Dp =
        compose.onRoot().getUnclippedBoundsInRoot().bottom - buttonsHeight()

    private fun assertAboveTheButtons(what: String, bottom: Dp) =
        assertTrue(
            "$what ends at $bottom, the buttons start at ${buttonsTop()}",
            bottom <= buttonsTop()
        )

    @Test
    fun setupsButtonIsAboveTheButtons() {
        show(Screen.SETUP) { SetupScreen(vm) }
        val button = compose.onNode(hasText("Continue to terminal") or hasText("Done"))
            .getUnclippedBoundsInRoot()
        assertAboveTheButtons("Continue to terminal", button.bottom)
    }

    @Test
    fun theToursDotsSkipAndNextAreAboveTheButtons() {
        show(Screen.ONBOARDING) { OnboardingScreen(vm) }
        assertAboveTheButtons(
            "Next",
            compose.onNodeWithTag("tour-next").getUnclippedBoundsInRoot().bottom
        )
        assertAboveTheButtons(
            "Skip",
            compose.onNodeWithTag("tour-skip").getUnclippedBoundsInRoot().bottom
        )
        assertAboveTheButtons(
            "the page dots",
            compose.onNodeWithContentDescription("Page 1 of", substring = true)
                .getUnclippedBoundsInRoot().bottom
        )
    }

    /** Settings' navigation bar: its four items and the search button over it are above the buttons. */
    @Test
    fun theNavigationBarIsAboveTheButtons() {
        show(Screen.SETTINGS) { SettingsOverHome(vm) }
        for (label in listOf("Settings", "Plugins", "Shaders", "Feeds")) assertAboveTheButtons(
            label,
            compose.onNode(hasText(label) and hasClickAction() and hasAnyAncestor(hasTestTag("feature-tabs")))
                .getUnclippedBoundsInRoot().bottom
        )
        assertAboveTheButtons(
            "Search settings",
            compose.onNodeWithContentDescription("Search settings").getUnclippedBoundsInRoot().bottom
        )
    }

    /** Settings' rows run on under the buttons, and only the page's color shows between them. */
    @Test
    fun aListShowsNothingBetweenTheButtons() {
        show(Screen.SETTINGS) { SettingsOverHome(vm) }
        val density = compose.activity.resources.displayMetrics.density
        val top = (buttonsTop().value * density).toInt() + 1
        val under = compose.onAllNodes(hasClickAction()).fetchSemanticsNodes()
            .count { it.boundsInRoot.bottom > top }
        assertTrue("no row reaches the buttons", under > 0)
        val image = compose.onRoot().captureToImage().toPixelMap()
        val page = Term.palette.bg.toArgb()
        val other =
            (top until image.height).sumOf { y -> (0 until image.width).count { x -> image[x, y].toArgb() != page } }
        assertEquals("pixels not the page's color between the buttons", 0, other)
    }

    /**
     * A Settings page with nothing at its bottom but the eye (Look & feel): scrolled to its end, the last row is above the
     * eye and the buttons, where it can be tapped.
     */
    @Test
    fun aPagesLastRowScrollsClearOfTheEyeAndTheButtons() {
        show(Screen.SETTINGS) { SettingsOverHome(vm) }
        compose.runOnUiThread { vm.settingsCategory.value = "look" }
        val eye = compose.onNodeWithContentDescription("Hold to see the home screen")
        compose.waitUntil(5_000) { runCatching { eye.fetchSemanticsNode() }.isSuccess }
        val list = compose.onNode(hasScrollToIndexAction())
        fun atEnd() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            .let { it.value() >= it.maxValue() }
        repeat(30) {
            if (!atEnd()) {
                list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 2_000f) }
                compose.waitForIdle()
            }
        }
        assertTrue("the list didn't reach its end", atEnd())
        val density = compose.activity.resources.displayMetrics.density
        val last = (list.fetchSemanticsNode().children.map { it.boundsInRoot }.filter { it.height > 0f }
            .maxOf { it.bottom } / density).dp
        val eyeTop = eye.getUnclippedBoundsInRoot().top
        assertTrue("the last row ends at $last, the eye starts at $eyeTop", last <= eyeTop)
        assertAboveTheButtons("the last row", last)
    }

    /** A Settings page with nothing at its bottom but the eye (Look & feel): the whole eye is above the buttons. */
    @Test
    fun theEyeIsAboveTheButtons() {
        show(Screen.SETTINGS) { SettingsOverHome(vm) }
        compose.runOnUiThread { vm.settingsCategory.value = "look" }
        val eye = compose.onNodeWithContentDescription("Hold to see the home screen")
        compose.waitUntil(5_000) { runCatching { eye.fetchSemanticsNode() }.isSuccess }
        assertAboveTheButtons("the eye", eye.getUnclippedBoundsInRoot().bottom)
    }

    /** A Settings page with nothing at its bottom (Gestures): "Reset …" and its Undo show above the buttons. */
    @Test
    fun aSnackbarOnAPageWithoutABarIsAboveTheButtons() {
        Config.get(app).set(Keys.GESTURE_SWIPE_DOWN, "none")
        show(Screen.SETTINGS) { SettingsOverHome(vm) }
        compose.runOnUiThread { vm.settingsCategory.value = "gestures" }
        val reset = compose.onNodeWithContentDescription("Reset to default")
        compose.waitUntil(5_000) { runCatching { reset.fetchSemanticsNode() }.isSuccess }
        reset.performClick()
        compose.waitForText("Reset “", substring = true)
        assertAboveTheButtons(
            "the message",
            compose.onNode(hasText("Reset “", substring = true)).getUnclippedBoundsInRoot().bottom
        )
        assertAboveTheButtons("Undo", compose.onNode(hasText("Undo")).getUnclippedBoundsInRoot().bottom)
    }
}
