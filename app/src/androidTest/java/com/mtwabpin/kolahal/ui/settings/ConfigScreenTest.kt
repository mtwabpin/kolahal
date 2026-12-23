// LAST_UPDATED: [2026-12-23 Wed 18:45]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.withAnimations
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `gui config`: every setting with its controls, the search, Show changed only, and home under it while a slider moves. */
@RunWith(AndroidJUnit4::class)
class ConfigScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    // With its activity, so a test can press Back.
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private lateinit var vm: TerminalViewModel

    @get:Rule
    val configReset = ConfigReset()

    /** The page as MainActivity shows it while the screen is Config, on a phone-sized frame; nothing otherwise. */
    private fun show(open: Boolean = true) {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            if (open) vm.openScreen(Screen.CONFIG)
        }
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    val screen by vm.screen.collectAsStateWithLifecycle()
                    if (screen == Screen.CONFIG) ConfigOverHome(vm)
                }
            }
        }
    }

    private val list get() = compose.onNode(hasScrollToKeyAction())
    private fun scrollTo(key: ConfigKey<*>) = list.performScrollToKey(key.key)
    private val search get() = compose.onNodeWithTag("config-search")

    /** A setting's key name, as its row shows it under its description (not the search field's text). */
    private fun keyName(key: ConfigKey<*>) = compose.onNode(hasText(key.key) and !hasSetTextAction(), useUnmergedTree = true)

    private fun keyShown(key: ConfigKey<*>) =
        compose.onAllNodes(hasText(key.key) and !hasSetTextAction(), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }

    /** Home's `$`: there only while home is drawn under the page. */
    private val home get() = compose.onNodeWithTag("prompt-quick")

    @Test
    fun guiConfigOpensThePage() {
        show(open = false)
        search.assertDoesNotExist()
        vm.runCommand("gui config")
        compose.waitUntil(5_000) { vm.screen.value == Screen.CONFIG }
        search.assertIsDisplayed()
        waitForText("Config")
    }

    /** log.tables is off the Settings pages (Keys.CONFIG_ONLY), but listed here, with its key name. */
    @Test
    fun aConfigOnlySettingIsListed() {
        assertTrue(Keys.LOG_TABLES in Keys.CONFIG_ONLY)
        show()
        scrollTo(Keys.LOG_TABLES)
        keyName(Keys.LOG_TABLES).assertIsDisplayed()
        compose.onNodeWithText(SettingTitles[Keys.LOG_TABLES.key]!!).assertIsDisplayed()
    }

    /** The search finds a setting by its key name, and by a word of its description. */
    @Test
    fun theSearchFindsByKeyAndDescription() {
        show()
        search.performTextInput(Keys.LOG_TABLES.key)
        compose.waitForIdle()
        keyName(Keys.LOG_TABLES).assertIsDisplayed()
        assertFalse(keyShown(Keys.NOTIFS_DISMISS_ON_DELETE))
        assertFalse(keyShown(Keys.LOG_SPACING))

        // "Ongoing ones, such as music or a call, stay": only in notifs.dismiss-on-delete's description.
        search.performTextReplacement("ongoing")
        compose.waitForIdle()
        keyName(Keys.NOTIFS_DISMISS_ON_DELETE).assertIsDisplayed()
        assertFalse(keyShown(Keys.LOG_TABLES))

        search.performTextReplacement("zzqx")
        waitForText("No setting matches “zzqx”")
    }

    /** A switch changes the stored value; a changed choice's reset icon puts the default back, and Undo the value before. */
    @Test
    fun aSwitchSetsItsValueAndResetOffersUndo() {
        show()
        scrollTo(Keys.NOTIFS_DISMISS_ON_DELETE)
        val title = SettingTitles[Keys.NOTIFS_DISMISS_ON_DELETE.key]!!
        val row = compose.onNode(isToggleable() and hasText(title))
        row.assertIsOn()
        // A screen reader hears a switch, not the checkbox Material's list item says.
        row.assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        row.performClick()
        compose.waitUntil(5_000) { !config[Keys.NOTIFS_DISMISS_ON_DELETE] }
        row.assertIsOff()
        row.performClick()
        compose.waitUntil(5_000) { config[Keys.NOTIFS_DISMISS_ON_DELETE] }
        row.assertIsOn()

        compose.runOnIdle { config.set(Keys.LOG_TABLES, "plain") }
        scrollTo(Keys.LOG_TABLES)
        compose.onNodeWithTag("reset ${Keys.LOG_TABLES.key}").performClick()
        compose.waitUntil(5_000) { config.isDefault(Keys.LOG_TABLES) }
        waitForText("Reset “${SettingTitles[Keys.LOG_TABLES.key]}”")
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { config[Keys.LOG_TABLES] == "plain" }
    }

    /**
     * With animations on, a second tap on the reset icon while it fades out (a double tap) does nothing:
     * Undo still puts back the value from before the reset.
     */
    @Test
    fun aSecondTapOnTheLeavingResetIconKeepsTheUndo() = withAnimations {
        show()
        compose.runOnIdle { config.set(Keys.LOG_TABLES, "plain") }
        scrollTo(Keys.LOG_TABLES)
        val reset = compose.onNodeWithTag("reset ${Keys.LOG_TABLES.key}")
        compose.mainClock.autoAdvance = false
        try {
            reset.performClick()
            compose.mainClock.advanceTimeBy(48)
            // Still there, on its way out.
            reset.assertExists()
            reset.performClick()
            compose.mainClock.advanceTimeBy(1_000)
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitUntil(5_000) { config.isDefault(Keys.LOG_TABLES) }
        waitForText("Reset “${SettingTitles[Keys.LOG_TABLES.key]}”")
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { config[Keys.LOG_TABLES] == "plain" }
    }

    /** Show changed only keeps the settings that aren't at their default, and the subtitle counts them. */
    @Test
    fun showChangedOnlyKeepsTheChanged() {
        config.set(Keys.LOG_TABLES, "plain")
        config.set(Keys.NOTIFS_DISMISS_ON_DELETE, "off")
        show()
        // Counted as the page counts: the settings this home style lists.
        val changed = compose.runOnIdle {
            val tty = HomeStyles.ttyNow(config)
            val lab = Lab.on(config)
            Keys.ALL.count { HomeStyles.applies(it, tty) && Lab.shows(it, lab) && !config.isDefault(it) }
        }
        assertTrue(changed >= 2)
        waitForText("$changed changed")

        compose.onNodeWithContentDescription("Show changed only").performClick()
        waitForText("Showing $changed changed")
        compose.onNodeWithContentDescription("Show all").assertExists()
        // Of the log's settings, only the changed one: log.spacing is at its default.
        search.performTextInput("log.")
        compose.waitForIdle()
        keyName(Keys.LOG_TABLES).assertIsDisplayed()
        assertFalse(keyShown(Keys.LOG_SPACING))
        search.performTextReplacement("")
        compose.waitForIdle()
        scrollTo(Keys.NOTIFS_DISMISS_ON_DELETE)
        keyName(Keys.NOTIFS_DISMISS_ON_DELETE).assertIsDisplayed()

        // Back to every setting.
        compose.onNodeWithTag("config-changed").performClick()
        waitForText("$changed changed")
        search.performTextInput("log.spacing")
        compose.waitForIdle()
        keyName(Keys.LOG_SPACING).assertIsDisplayed()
    }

    @Test
    fun noneChangedSaysSo() {
        Keys.ALL.forEach(config::reset)
        show()
        waitForText("None changed")
        compose.onNodeWithTag("config-changed").performClick()
        waitForText("No settings changed")
    }

    @Test
    fun backClosesIt() {
        show()
        search.assertIsDisplayed()
        compose.pressBack()
        compose.waitUntil(5_000) { vm.screen.value == Screen.TERMINAL }
        search.assertDoesNotExist()
    }

    /** While a look slider (PEEK_SLIDERS) is dragged, home is drawn under the page; on release it goes. */
    @Test
    fun draggingALookSliderShowsHomeUnder() {
        assertEquals(false, PEEK_SLIDERS[Keys.LOG_SPACING.key])
        show()
        home.assertDoesNotExist()
        scrollTo(Keys.LOG_SPACING)
        val slider = compose.onNodeWithTag("slider ${Keys.LOG_SPACING.key}")
        slider.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(TerminalViewModel.Peek(Keys.LOG_SPACING.key, typing = false), vm.peek.value)
        home.assertExists()
        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(vm.peek.value)
        assertFalse(config.isDefault(Keys.LOG_SPACING))
        compose.mainClock.advanceTimeBy(PEEK_FADE_MS + 100L)
        compose.waitForIdle()
        home.assertDoesNotExist()
    }
}
