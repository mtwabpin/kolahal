// LAST_UPDATED: [2026-12-22 Tue 17:58]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.widgets

import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.hasClickLabel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.widgets.WidgetBase
import com.mtwabpin.kolahal.widgets.WidgetSpec
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A `code` card ([CodeBody]): a tap shows the code full screen and bright, and Back or a tap closes it. The network is made up. */
@RunWith(AndroidJUnit4::class)
class CodeCardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    /** How often the card's own tap ran. */
    private var taps = 0

    private val wifi = WidgetSpec.Code(
        WidgetBase(title = "Guest Wi-Fi", icon = "wifi"),
        value = "WIFI:T:WPA;S:Guest;P:morning-tea-42;;",
        label = "Scan to join",
    )

    private fun show(spec: WidgetSpec.Code, live: Boolean = true, page: Boolean = false) {
        compose.setContent {
            KolahalTheme {
                GuiTheme {
                    CompositionLocalProvider(LocalOnPage provides page) {
                        Box(Modifier.width(172.dp)) {
                            WidgetCard(
                                title = "Guest Wi-Fi", height = 184.dp, spec = spec, note = null, description = "",
                                onClick = if (live) ({ taps++ }) else null,
                            )
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun open() {
        compose.onNode(hasClickLabel("show full screen")).performClick()
        compose.waitForNode(hasTestTag(FULL_CODE_TAG))
    }

    private fun waitClosed() =
        compose.waitFor("the code stays full screen") { compose.onAllNodesWithTag(FULL_CODE_TAG).fetchSemanticsNodes().isEmpty() }

    /** The full screen has the code's words, asks for the highest brightness, and is not the card's own tap. Back closes it. */
    @Test
    fun aTapShowsItFullScreenAndBackClosesIt() {
        show(wifi)
        open()
        assertEquals("the card's own tap", 0, taps)
        compose.onNode(hasText("Scan to join") and hasAnyAncestor(hasTestTag(FULL_CODE_TAG)), useUnmergedTree = true).assertIsDisplayed()
        val root = compose.onNodeWithTag(FULL_CODE_TAG).fetchSemanticsNode().root as ViewRootForTest
        val brightness = compose.runOnIdle { (root.view.parent as DialogWindowProvider).window.attributes.screenBrightness }
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_FULL, brightness)
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
        waitClosed()
        // The home window never asked for a brightness of its own.
        assertEquals(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE, compose.activity.window.attributes.screenBrightness)
    }

    /** A tap on the full screen closes it too. */
    @Test
    fun aTapOnTheFullScreenClosesIt() {
        show(wifi)
        open()
        compose.onNodeWithTag(FULL_CODE_TAG).performClick()
        waitClosed()
    }

    /** On a plugin's page a card without a tap of its own opens its code too. */
    @Test
    fun itOpensOnAPluginsPage() {
        show(wifi, live = false, page = true)
        open()
    }

    /** A preview takes no tap: its card has none. */
    @Test
    fun aPreviewTakesNoTap() {
        show(wifi, live = false)
        compose.onNode(hasClickLabel("show full screen")).assertDoesNotExist()
    }

    /** A barcode without a label has its value under it, for a cashier to type. */
    @Test
    fun aBarcodeHasItsValueUnderIt() {
        show(WidgetSpec.Code(WidgetBase(title = "Loyalty card"), value = "4006381333931", format = "ean13"))
        compose.onNodeWithText("4006381333931", useUnmergedTree = true).assertIsDisplayed()
    }
}
