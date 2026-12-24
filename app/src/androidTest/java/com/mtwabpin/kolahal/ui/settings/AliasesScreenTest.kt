// LAST_UPDATED: [2026-12-24 Thu 16:20]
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
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** `gui alias`: the aliases A–Z, the Eager switch, and the box that adds, edits and removes one. */
@RunWith(AndroidJUnit4::class)
class AliasesScreenTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()

    // With its activity, so a test can press Back.
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val prefs = AppPrefs.get(app)
    private lateinit var vm: TerminalViewModel

    @get:Rule
    val configReset = ConfigReset()

    /** The aliases the phone had, with their eager flags, put back after each test. */
    private val saved = prefs.aliases()
    private val savedEager = prefs.eagerAliases()

    @Before
    fun setUp() {
        // Only the test's aliases are listed.
        saved.keys.forEach { prefs.setAlias(it, null) }
    }

    @After
    fun tearDown() {
        prefs.aliases().keys.forEach { prefs.setAlias(it, null) }
        saved.forEach { (name, expansion) -> prefs.setAlias(name, expansion, name in savedEager) }
    }

    /** The page as MainActivity shows it while the screen is Aliases, on a phone-sized frame; nothing otherwise. */
    private fun show(open: Boolean = true) {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            if (open) vm.openScreen(Screen.ALIASES)
        }
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    val screen by vm.screen.collectAsStateWithLifecycle()
                    if (screen == Screen.ALIASES) AliasesScreen(vm)
                }
            }
        }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) {
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    private fun shown(text: String) =
        compose.onAllNodes(hasText(text), useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    private val add get() = compose.onNodeWithTag("alias-add")
    private val name get() = compose.onNodeWithTag("alias-name")
    private val expansion get() = compose.onNodeWithTag("alias-expansion")
    private val save get() = compose.onNodeWithText("Save")

    @Test
    fun guiAliasOpensThePage() {
        show(open = false)
        add.assertDoesNotExist()
        vm.runCommand("gui alias")
        compose.waitUntil(5_000) { vm.screen.value == Screen.ALIASES }
        add.assertIsDisplayed()
        waitForText("Aliases")
    }

    /** With no alias the page says so, without the hint about the rows' switch: there are no rows. */
    @Test
    fun withNoneThereIsNoHintAboutRows() {
        show()
        waitForText("No aliases yet")
        assertFalse(compose.onAllNodes(hasText("The switch makes an alias eager", substring = true)).fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun theRowsAreAToZ() {
        prefs.setAlias("zt-b", "echo b")
        prefs.setAlias("zt-c", "echo c")
        prefs.setAlias("zt-a", "echo a")
        show()
        val tops = listOf("zt-a", "zt-b", "zt-c").map { compose.onNodeWithTag("alias-$it").getUnclippedBoundsInRoot().top }
        assertEquals(tops.sorted(), tops)
        assertTrue(tops.toString(), tops.distinct().size == 3)
    }

    /** An alias may have any name, also one the page uses as a key for a row of its own. */
    @Test
    fun anAliasNamedAboutShowsBesideTheHint() {
        prefs.setAlias("about", "open settings")
        prefs.setAlias("empty", "echo e")
        show()
        compose.onNodeWithTag("alias-about").assertIsDisplayed()
        compose.onNodeWithTag("alias-empty").assertIsDisplayed()
        compose.onNode(hasText("The switch makes an alias eager", substring = true)).assertExists()
    }

    /** An eager alias's closing RET is drawn as the Enter key, not the word; a normal one's stays text. */
    @Test
    fun anEagerRetShowsAsTheEnterKey() {
        prefs.setAlias("zt-r", "echo hi RET", eager = true)
        prefs.setAlias("zt-n", "echo RET")
        show()
        compose.onNodeWithTag("alias-enter-zt-r", useUnmergedTree = true).assertExists()
        assertTrue(shown("echo hi"))
        assertFalse(shown("echo hi RET"))
        compose.onNodeWithTag("alias-enter-zt-n", useUnmergedTree = true).assertDoesNotExist()
        assertTrue(shown("echo RET"))
    }

    @Test
    fun theRowsSwitchFlipsTheFlag() {
        prefs.setAlias("zt-s", "echo s")
        show()
        val switch = compose.onNodeWithTag("alias-eager-zt-s")
        switch.assertIsOff()
        switch.performClick()
        compose.waitUntil(5_000) { prefs.isEager("zt-s") }
        switch.assertIsOn()
        switch.performClick()
        compose.waitUntil(5_000) { !prefs.isEager("zt-s") }
        switch.assertIsOff()
        assertEquals("echo s", prefs.alias("zt-s"))
    }

    /** Add alias with the Eager box on stores an eager alias, its trailing space kept. */
    @Test
    fun addingWithEagerOnStoresIt() {
        show()
        add.performClick()
        name.performTextInput("zt-new")
        expansion.performTextInput("gui ")
        compose.onNodeWithTag("alias-dialog-eager").assertIsOff()
        compose.onNodeWithTag("alias-dialog-eager").performClick()
        compose.onNodeWithTag("alias-dialog-eager").assertIsOn()
        save.performClick()
        compose.waitUntil(5_000) { prefs.alias("zt-new") != null }
        assertEquals("gui ", prefs.alias("zt-new"))
        assertTrue(prefs.isEager("zt-new"))
        compose.onNodeWithTag("alias-zt-new").assertIsDisplayed()
    }

    @Test
    fun editingRenames() {
        prefs.setAlias("zt-old", "echo e", eager = true)
        show()
        compose.onNodeWithTag("alias-zt-old").performClick()
        name.performTextReplacement("zt-renamed")
        save.performClick()
        compose.waitUntil(5_000) { prefs.alias("zt-renamed") != null }
        assertNull(prefs.alias("zt-old"))
        assertFalse(prefs.isEager("zt-old"))
        assertEquals("echo e", prefs.alias("zt-renamed"))
        assertTrue(prefs.isEager("zt-renamed"))
        compose.onNodeWithTag("alias-zt-renamed").assertIsDisplayed()
        compose.onNodeWithTag("alias-zt-old").assertDoesNotExist()
    }

    @Test
    fun removeRemovesAndUndoBringsItBack() {
        prefs.setAlias("zt-rm", "echo rm", eager = true)
        show()
        compose.onNodeWithTag("alias-zt-rm").performClick()
        compose.onNodeWithTag("alias-remove").performClick()
        compose.waitUntil(5_000) { prefs.alias("zt-rm") == null }
        assertFalse(prefs.isEager("zt-rm"))
        waitForText("Removed zt-rm")
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { prefs.alias("zt-rm") == "echo rm" }
        assertTrue(prefs.isEager("zt-rm"))
        compose.onNodeWithTag("alias-zt-rm").assertIsDisplayed()
    }

    /** The box refuses what `alias` refuses, and says why: a built-in name, a misspelt --eager. */
    @Test
    fun theBoxRefusesABuiltInNameAndAMisspeltFlag() {
        show()
        add.performClick()
        name.performTextInput("help")
        expansion.performTextInput("echo x")
        waitForText("'help' is a built-in command. It can't be an alias")
        save.assertIsNotEnabled()

        name.performTextReplacement("zt-x")
        save.assertIsEnabled()
        expansion.performTextReplacement("ls --eagr")
        waitForText("alias: unknown option --eagr. Did you mean --eager?")
        save.assertIsNotEnabled()
        assertNull(prefs.alias("help"))
        assertNull(prefs.alias("zt-x"))
    }

    @Test
    fun backClosesIt() {
        show()
        add.assertIsDisplayed()
        compose.pressBack()
        compose.waitUntil(5_000) { vm.screen.value == Screen.TERMINAL }
        add.assertDoesNotExist()
    }
}
