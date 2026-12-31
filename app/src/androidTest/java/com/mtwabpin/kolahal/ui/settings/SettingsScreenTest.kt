// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.app.Application
import android.app.Instrumentation
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.CrashReports
import com.mtwabpin.kolahal.CrashReportsAside
import com.mtwabpin.kolahal.Links
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.CustomThemes
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.openSearch
import com.mtwabpin.kolahal.pressBack
import com.mtwabpin.kolahal.ui.LIST_TOP
import com.mtwabpin.kolahal.withAnimations
import com.mtwabpin.kolahal.withUsageAccess
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TEST_THEME = "tb-test"

/** Settings: home showing through while a look setting changes, and the setting rows. */
@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {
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

    @get:Rule
    val crashReports = CrashReportsAside()

    /** One shader is installed: what leads to the Shaders tab opens Get more while there is none. */
    @get:Rule(order = -1)
    val installedShaders = com.mtwabpin.kolahal.InstalledShaders(listOf("pond"))

    @After
    fun tearDown() {
        CustomThemes.delete(app, TEST_THEME)
    }

    private fun crashReport(id: String, error: String) {
        val dir = java.io.File(app.filesDir, "crash").apply { mkdirs() }
        java.io.File(dir, "$id-crash.txt")
            .writeText("Kolahal crash report\nKolahal\nAndroid\nWhen: x\nWhat: crash in test, thread main\n\n$error\n\tat a.b(c:1)\n")
    }

    /** Settings open on [page] (null: the main page), on a phone-sized frame, as MainActivity shows it. */
    /** The focus of the screen [show] put up, to take it from a field. */
    private lateinit var focusManager: androidx.compose.ui.focus.FocusManager

    private fun show(page: String?) {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.settingsCategory.value = page
        }
        compose.setContent {
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    SettingsOverHome(vm)
                }
            }
        }
    }

    private fun scrollTo(key: ConfigKey<*>) =
        compose.onNode(hasScrollToKeyAction()).performScrollToKey(key.key)

    /** Home's `$`: there only while home is drawn under Settings. */
    private val home get() = compose.onNodeWithTag("prompt-quick")

    @Test
    fun holdingTheEyeShowsHome() {
        show("look")
        home.assertDoesNotExist()
        val eye = compose.onNodeWithContentDescription("Hold to see the home screen")
        eye.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(TerminalViewModel.Peek(null, typing = false), vm.peek.value)
        home.assertExists()
        compose.onNodeWithText("Release to return").assertIsDisplayed()

        // Home fades out as Settings comes back, then is gone: still there halfway through the fade.
        compose.mainClock.autoAdvance = false
        try {
            eye.performTouchInput { up() }
            compose.mainClock.advanceTimeByFrame()
            assertNull(vm.peek.value)
            compose.mainClock.advanceTimeBy(PEEK_FADE_MS / 2L)
            home.assertExists()
            compose.mainClock.advanceTimeBy(PEEK_FADE_MS + 100L)
            home.assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
    }

    /** Back while the eye is held: the page before shows, not home with that page unseen over it. */
    @Test
    fun backWhileTheEyeIsHeldEndsTheLookAtHome() {
        show("look")
        val eye = compose.onNodeWithContentDescription("Hold to see the home screen")
        eye.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(400)
        assertEquals(TerminalViewModel.Peek(null, typing = false), vm.peek.value)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { vm.peek.value == null }
        compose.waitForIdle()
        home.assertDoesNotExist()
    }

    /** Back while a look slider is dragged: as with the eye, and the value isn't saved. */
    @Test
    fun backWhileALookSliderIsDraggedEndsTheLookAtHome() {
        show("log")
        scrollTo(Keys.LOG_SPACING)
        compose.onNodeWithTag("slider ${Keys.LOG_SPACING.key}").performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(TerminalViewModel.Peek(Keys.LOG_SPACING.key, typing = false), vm.peek.value)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(10_000) { vm.peek.value == null }
        assertTrue("the value was saved", config.isDefault(Keys.LOG_SPACING))
    }

    /** The eye floats at the bottom end of a page that has it, within reach of a thumb, and a page without it has no bar. */
    @Test
    fun theEyeIsAtTheBottom() {
        show("look")
        val eye = compose.onNodeWithContentDescription("Hold to see the home screen").fetchSemanticsNode().boundsInRoot
        val (frame, width) = with(compose.density) { 700.dp.toPx() to 360.dp.toPx() }
        assertTrue("the eye is at ${eye.top} of $frame", eye.top > frame * 3 / 4)
        assertTrue("the eye is at ${eye.left} of $width", eye.left > width / 2)
        compose.onNodeWithTag("page-bar").assertDoesNotExist()
    }

    /** Settings → Commands: a switch for each command that can be turned off; a tap writes commands.off. */
    @Test
    fun theCommandsPageTurnsCommandsOffAndOn() {
        show(COMMANDS_CATEGORY)
        val list = compose.onNode(hasScrollToKeyAction())
        list.performScrollToKey("command:yt")
        val yt = compose.onNodeWithTag("command yt")
        yt.assertIsOn()
        yt.performClick()
        compose.waitUntil(5_000) { config[Keys.COMMANDS_OFF] == "yt" }
        yt.assertIsOff()
        yt.performClick()
        compose.waitUntil(5_000) { config[Keys.COMMANDS_OFF] == "" }
        yt.assertIsOn()
        // The ones that turn the others back on have no switch.
        list.performScrollToKey("command:history")
        compose.onNodeWithTag("command help").assertDoesNotExist()
        compose.onNodeWithTag("command config").assertDoesNotExist()
    }

    /** Settings → Commands lists `t` with its switch off: it is off until turned on, and its switch writes commands.on. */
    @Test
    fun theCommandsPageListsTOff() {
        show(COMMANDS_CATEGORY)
        val list = compose.onNode(hasScrollToKeyAction())
        list.performScrollToKey("command:t")
        val t = compose.onNodeWithTag("command t")
        t.assertIsOff()
        t.performClick()
        compose.waitUntil(5_000) { config[Keys.COMMANDS_ON] == "t" }
        t.assertIsOn()
        assertEquals("", config[Keys.COMMANDS_OFF])
        t.performClick()
        compose.waitUntil(5_000) { config[Keys.COMMANDS_ON] == "" }
        t.assertIsOff()
    }

    /**
     * Settings → Commands: the search field keeps the commands it finds, under their sections.
     * The × button shows them all again, and so does Back, before it closes the page.
     */
    @Test
    fun theCommandsPageSearchFindsCommands() {
        show(COMMANDS_CATEGORY)
        val field = compose.onNode(hasSetTextAction())
        compose.onNodeWithText("Apps").assertExists()
        // By another name, in any case: `youtube` is `yt`, in the Web section.
        field.performTextInput(" YouTube")
        val yt = compose.onNodeWithTag("command yt")
        yt.assertIsDisplayed()
        compose.onNodeWithText("Web").assertIsDisplayed()
        compose.onNodeWithText("Apps").assertDoesNotExist()
        compose.onNodeWithTag("command wiki").assertDoesNotExist()
        // A command found still switches.
        yt.performClick()
        compose.waitUntil(5_000) { config[Keys.COMMANDS_OFF] == "yt" }
        yt.assertIsOff()

        field.performTextReplacement("zzzz")
        compose.onNodeWithText("No command matches “zzzz”").assertIsDisplayed()
        yt.assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear the search").performClick()
        compose.onNodeWithText("Apps").assertExists()
        compose.onNodeWithTag("command open").assertExists()

        // The page opens without the last search.
        field.performTextInput("wiki")
        compose.onNodeWithText("Apps").assertDoesNotExist()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { vm.settingsCategory.value = COMMANDS_CATEGORY }
        compose.onNodeWithText("Apps").assertExists()

        // Back empties the search first, then closes the page.
        field.performTextInput("wiki")
        compose.onNodeWithText("Apps").assertDoesNotExist()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Apps").assertExists()
        assertEquals(COMMANDS_CATEGORY, vm.settingsCategory.value)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithContentDescription("Search settings").assertExists()
    }

    @Test
    fun aTapOnTheEyeSaysToHold() {
        show("suggestions")
        compose.onNodeWithContentDescription("Hold to see the home screen").performClick()
        compose.onNodeWithText("Hold the eye to see the home screen").assertIsDisplayed()
        assertNull(vm.peek.value)
        home.assertDoesNotExist()
    }

    /**
     * prompt.height is a typing slider: while it is dragged, home shows under Settings as if typing,
     * at the height under the finger. The value is saved only when the finger lifts.
     */
    @Test
    fun draggingALookSliderShowsHomeAtThatValue() {
        show("keyboard")
        scrollTo(Keys.PROMPT_HEIGHT_TYPING)
        val slider = compose.onNodeWithTag("slider ${Keys.PROMPT_HEIGHT_TYPING.key}")
        slider.performTouchInput {
            down(center)
            // Past the end: the most, 72.
            repeat(8) { moveBy(Offset(width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(
            TerminalViewModel.Peek(Keys.PROMPT_HEIGHT_TYPING.key, typing = true),
            vm.peek.value
        )
        // Shown everywhere, saved nowhere yet.
        assertEquals(72, config[Keys.PROMPT_HEIGHT_TYPING])
        assertTrue(config.isDefault(Keys.PROMPT_HEIGHT_TYPING))
        // As if "s" were typed: in the prompt, with suggestions above it.
        compose.onNodeWithTag("prompt", useUnmergedTree = true).assert(hasText("s"))
        compose.onNodeWithTag("suggestions").assertExists()
        // The prompt line is 72 dp: the `$` fills it but for 2 dp above and below.
        val quick = home.getUnclippedBoundsInRoot()
        assertEquals(68f, (quick.bottom - quick.top).value, 1f)

        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(vm.peek.value)
        assertFalse(config.isDefault(Keys.PROMPT_HEIGHT_TYPING))
        assertEquals(72, config[Keys.PROMPT_HEIGHT_TYPING])
        // The "s" was only drawn: nothing was typed into the real prompt.
        assertEquals("", vm.input.text)
    }

    /**
     * The wallpaper sliders show home at the value under the finger: the log for log.wallpaper, the
     * widgets page for widgets.wallpaper (not the terminal).
     */
    @Test
    fun wallpaperSlidersShowTheirPage() {
        show("log")
        scrollTo(Keys.LOG_WALLPAPER)
        val log = compose.onNodeWithTag("slider ${Keys.LOG_WALLPAPER.key}")
        log.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(TerminalViewModel.Peek(Keys.LOG_WALLPAPER.key, typing = false), vm.peek.value)
        assertEquals(100, config[Keys.LOG_WALLPAPER])
        home.assertExists()
        log.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(vm.peek.value)
        assertEquals(100, config[Keys.LOG_WALLPAPER])

        compose.runOnIdle { vm.settingsCategory.value = "widgets" }
        scrollTo(Keys.WIDGETS_WALLPAPER)
        val widgets = compose.onNodeWithTag("slider ${Keys.WIDGETS_WALLPAPER.key}")
        widgets.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(
            TerminalViewModel.Peek(Keys.WIDGETS_WALLPAPER.key, typing = false),
            vm.peek.value
        )
        assertEquals(100, config[Keys.WIDGETS_WALLPAPER])
        // The widgets page shows instead of the log.
        compose.onNodeWithTag("widgets-page").assertExists()
        home.assertDoesNotExist()
        widgets.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(vm.peek.value)
        assertEquals(100, config[Keys.WIDGETS_WALLPAPER])
    }

    /** A slider found by searching peeks too, and the search results fade around it. */
    @Test
    fun aSliderFoundBySearchShowsHome() {
        show(null)
        compose.openSearch("Search settings").performTextInput(Keys.PROMPT_HEIGHT_TYPING.key)
        val slider = compose.onNodeWithTag("slider ${Keys.PROMPT_HEIGHT_TYPING.key}")
        slider.performTouchInput {
            down(center)
            repeat(8) { moveBy(Offset(-width / 4f, 0f)) }
        }
        compose.waitForIdle()
        assertEquals(
            TerminalViewModel.Peek(Keys.PROMPT_HEIGHT_TYPING.key, typing = true),
            vm.peek.value
        )
        home.assertExists()
        slider.performTouchInput { up() }
        compose.waitForIdle()
        assertNull(vm.peek.value)
        assertEquals(Keys.PROMPT_HEIGHT_TYPING.range.first, config[Keys.PROMPT_HEIGHT_TYPING])
    }

    /** The app selector has a page of its own; its settings show once it is on. */
    @Test
    fun theAppSelectorHasItsOwnPage() {
        assertTrue(allCategories().filter { it.id != "selector" }
            .none { c -> c.keys.any { it.key.startsWith("selector.") } })
        // All of them but the ones only `config set` changes (Keys.CONFIG_ONLY).
        assertTrue(Keys.ALL.filter { it.key.startsWith("selector.") && it !in Keys.CONFIG_ONLY }
            .all { it in allCategories().first { c -> c.id == "selector" }.keys })
        show("selector")
        compose.onNodeWithText(Keys.SELECTOR_RAIL.key, useUnmergedTree = true).assertExists()
        compose.onNodeWithText(Keys.SELECTOR_LETTERS.key, useUnmergedTree = true)
            .assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.SELECTOR_RAIL, "on") }
        scrollTo(Keys.SELECTOR_LETTERS)
        compose.onNodeWithText(Keys.SELECTOR_LETTERS.key, useUnmergedTree = true).assertExists()
    }

    /** A setting another one turns off (the key bar's rows while it is off) shows once it is on. */
    @Test
    fun settingsThatDontApplyStayHidden() {
        show("keyboard")
        scrollTo(Keys.KEYBAR_SHOW)
        compose.onNodeWithText(Keys.KEYBAR.key, useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.KEYBAR_SHOW, "on") }
        scrollTo(Keys.KEYBAR)
        compose.onNodeWithText(Keys.KEYBAR.key, useUnmergedTree = true).assertExists()
    }

    /**
     * With the header on, the page shows the top of home and where the header sits; off, both go,
     * and the 24-hour clock stays, as the log's times use it. The pinned header's timing and the
     * sides' lists are never rows here (`config`, and Arrange the header).
     */
    @Test
    fun headerOffHidesItsItems() {
        config.set(Keys.HEADER_SHOW, "on")
        show("header")
        compose.onNodeWithTag("header-preview").assertExists()
        compose.onNodeWithText(Keys.HEADER_BELOW_BAR.key, useUnmergedTree = true).assertExists()
        compose.runOnIdle { config.set(Keys.HEADER_SHOW, "off") }
        compose.onNodeWithTag("header-preview").assertDoesNotExist()
        compose.onNodeWithText(Keys.HEADER_BELOW_BAR.key, useUnmergedTree = true)
            .assertDoesNotExist()
        scrollTo(Keys.CLOCK_24H)
        compose.onNodeWithText(Keys.CLOCK_24H.key, useUnmergedTree = true).assertExists()
        for (key in listOf(
            Keys.HEADER_PINNED_SECONDS,
            Keys.HEADER_PINNED_DOTS,
            Keys.HEADER_LEFT,
            Keys.HEADER_RIGHT
        )) {
            compose.onNodeWithText(key.key, useUnmergedTree = true).assertDoesNotExist()
        }
    }

    /** The pinned header's switch is there with the header on or off, and the preview has no pinned header while it is off. */
    @Test
    fun thePreviewFollowsThePinnedHeadersSwitch() {
        config.set(Keys.HEADER_SHOW, "on")
        show("header")
        scrollTo(Keys.HEADER_PINNED)
        compose.onNodeWithText(Keys.HEADER_PINNED.key, useUnmergedTree = true).assertExists()
        fun height() = compose.onNodeWithTag("header-preview").fetchSemanticsNode().size.height
        // Its line, or "Nothing playing or pinned" in its place.
        val on = height()
        compose.runOnIdle { config.set(Keys.HEADER_PINNED, "off") }
        compose.waitForIdle()
        assertTrue("${height()} with it off, $on with it on", height() < on)
        compose.runOnIdle { config.set(Keys.HEADER_SHOW, "off") }
        scrollTo(Keys.HEADER_PINNED)
        compose.onNodeWithText(Keys.HEADER_PINNED.key, useUnmergedTree = true).assertExists()
    }

    /** The header's parts are arranged on a screen of their own, from the top of the Header page. */
    @Test
    fun arrangeTheHeaderOpensItsScreen() {
        config.set(Keys.HEADER_SHOW, "on")
        show("header")
        compose.onNodeWithText("Arrange the header").performClick()
        compose.waitUntil(5_000) { vm.screen.value == com.mtwabpin.kolahal.terminal.Screen.HEADER_PARTS }
    }

    /**
     * Without usage access the daily limits are one line and a button that asks for it, in place of their rows.
     * What is set stays.
     */
    @Test
    fun withoutUsageAccessTheDailyLimitsAskForIt() = withUsageAccess("ignore") {
        config.set(Keys.USAGE_UNLOCK_LIMIT, "60")
        show("header")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("access:$HEADER_CATEGORY:Daily limits:${Accesses.USAGE}")
        compose.onNodeWithText("Needs usage access").assertExists()
        compose.onNodeWithText("Allow usage access").assertExists()
        for (key in listOf(Keys.USAGE_SCREEN_TIME_LIMIT, Keys.USAGE_UNLOCK_LIMIT)) {
            compose.onNodeWithText(SettingTitles[key.key] ?: key.key, useUnmergedTree = true).assertDoesNotExist()
        }
        compose.runOnIdle { assertEquals(60, config[Keys.USAGE_UNLOCK_LIMIT]) }
    }

    /** The daily limits are on the Header page, with the header off too: a hold on one's title types it. Its slider says its name and Off for 0. */
    @Test
    fun aDailyLimitIsTypedOnTheHeaderPage() = withUsageAccess("allow") {
        val key = Keys.USAGE_UNLOCK_LIMIT
        show("header")
        scrollTo(key)
        val slider = compose.onNodeWithTag("slider ${key.key}")
        slider.assert(hasContentDescription(SettingTitles[key.key] ?: key.key)).assert(hasStateDescription("Off"))
        compose.onNodeWithText(SettingTitles[key.key] ?: key.key, useUnmergedTree = true)
            .performTouchInput { longClick() }
        val box = compose.onNodeWithTag("type-value")
        box.performTextReplacement("60")
        box.performImeAction()
        compose.waitUntil(5_000) { config[key] == 60 }
        slider.assert(hasStateDescription("60"))
        scrollTo(Keys.USAGE_SCREEN_TIME_LIMIT)
        compose.onNodeWithText(Keys.USAGE_SCREEN_TIME_LIMIT.key, useUnmergedTree = true).assertExists()
    }

    /** Your name, on the Header page: a name with a space turns the field red and isn't saved. */
    @Test
    fun yourNameIsSetInItsField() {
        show("header")
        scrollTo(Keys.USER_NAME)
        val field = hasSetTextAction() and hasText(Keys.USER_NAME.default)
        compose.onNode(field).performTextReplacement("alex k")
        val typed = compose.onNode(hasSetTextAction() and hasText("alex k"))
        typed.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.onNodeWithContentDescription("Apply").assertDoesNotExist()
        typed.performImeAction()
        compose.runOnIdle { assertEquals("kolahal", config[Keys.USER_NAME]) }
        typed.performTextReplacement("alex")
        compose.onNodeWithContentDescription("Apply").performClick()
        compose.runOnIdle { assertEquals("alex", config[Keys.USER_NAME]) }
    }

    @Test
    fun searchSkipsSettingsThatDontApply() {
        show(null)
        compose.openSearch("Search settings").performTextInput(Keys.SEARCH_URL.key)
        val row = hasText(Keys.SEARCH_URL.key) and !hasSetTextAction()
        compose.onNode(row, useUnmergedTree = true).assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.SEARCH_ENGINE, "custom") }
        compose.onNode(row, useUnmergedTree = true).assertExists()
    }

    /**
     * The main page has a row for the shaders' settings, not for the tab. A search for the tab or for what it
     * does offers a row that switches to it; a search for a setting finds the setting alone.
     */
    @Test
    fun shadersIsATabTheSearchFinds() {
        show(null)
        val row = hasText("Shaders") and hasText("Effects over home", substring = true)
        // The categories are one item: once it is there, every row of the list is.
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("categories")
        compose.onNodeWithText("Look & feel").assertExists()
        compose.onNodeWithText("Effects over home", substring = true).assertDoesNotExist()
        compose.onNode(hasScrollToKeyAction()).performScrollToIndex(0)
        compose.openSearch("Search settings").performTextReplacement("crt scanlines")
        compose.onNode(row).assertExists()
        if (com.mtwabpin.kolahal.shader.Shaders.supported) for (q in listOf(Keys.SHADER_TOUCH.key, "react to touch")) {
            compose.openSearch("Search settings").performTextReplacement(q)
            compose.onNode(hasText(Keys.SHADER_TOUCH.key) and !hasSetTextAction()).assertExists()
            compose.onNode(row).assertDoesNotExist()
        }
        compose.openSearch("Search settings").performTextReplacement("shaders")
        compose.onNode(row).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.SHADERS }
    }

    /** Settings → Feeds has the settings for all feeds, and a switch there changes its setting. The search finds one once. */
    @Test
    fun theFeedsPageHasTheFeedSettings() {
        show(null)
        val key = Keys.FEEDS_BACKLOG_READ
        compose.openSearch("Search settings").performTextInput(key.key)
        assertEquals(1, compose.onAllNodes(hasText(key.key) and !hasSetTextAction()).fetchSemanticsNodes().size)
        compose.runOnIdle { vm.settingsCategory.value = FEEDS_CATEGORY }
        for (k in listOf(Keys.FEEDS_LOG, Keys.FEEDS_LOG_LINES, Keys.FEEDS_READ_SHOWN, Keys.FEEDS_WIFI)) scrollTo(k)
        scrollTo(key)
        assertFalse(config[key])
        compose.onNodeWithText(SettingTitles[key.key]!!).performClick()
        compose.waitUntil(5_000) { config[key] }
    }

    /**
     * The search opens at the bottom, where the navigation bar was, and its results fill the list from
     * the top, in reading order: the first one (the Shaders row, for "shaders") right under the title,
     * and a group's title over its rows, all above the field.
     */
    @Test
    fun searchResultsStartAtTheTop() {
        show(null)
        val frame = with(compose.density) { 700.dp.toPx() }
        val field = compose.openSearch("Search settings")
        val box = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the search is at ${box.top}", box.top > frame / 2)
        field.performTextInput("shaders")
        compose.waitForIdle()
        // The title row: Back and the title, on one line.
        val title = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val first = compose.onNode(hasText("Shaders") and hasText("Effects over home", substring = true))
            .fetchSemanticsNode().boundsInRoot
        // A group title has its own room above it.
        val gap = with(compose.density) { 48.dp.toPx() }
        assertTrue("the first result starts at ${first.top}, the title ends at ${title.bottom}", first.top >= title.bottom)
        assertTrue("the first result starts at ${first.top}, far under the title at ${title.bottom}", first.top < title.bottom + gap)

        field.performTextReplacement(Keys.BACKUP_AUTO.key)
        compose.waitForIdle()
        val row = compose.onNode(hasText(Keys.BACKUP_AUTO.key) and !hasSetTextAction(), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        val group = compose.onNode(hasText("Backup") and !hasSetTextAction()).fetchSemanticsNode().boundsInRoot
        assertTrue("the group's title ends at ${group.bottom}, its row starts at ${row.top}", group.bottom <= row.top)
        assertTrue("the group's title starts at ${group.top}, far under the title at ${title.bottom}", group.top < title.bottom + gap)
        val now = field.fetchSemanticsNode().boundsInRoot
        assertTrue("the row ends at ${row.bottom}, the field starts at ${now.top}", row.bottom <= now.top)
    }

    /** Backup has its own page: automatic backups, their folder and Back up now; search finds backup.auto from the main page. */
    @Test
    fun backupsOnTheirOwn() {
        show(null)
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("more")
        compose.onNodeWithText("Backup").performClick()
        compose.onNodeWithText("Automatic backups").assertExists()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("backup")
        compose.onNodeWithText("Backup folder").assertExists()
        compose.onNodeWithText("Back up now").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNode(hasScrollToKeyAction()).performScrollToIndex(0)
        compose.openSearch("Search settings").performTextInput("backup")
        compose.onNode(
            hasText(Keys.BACKUP_AUTO.key) and !hasSetTextAction(),
            useUnmergedTree = true
        ).assertExists()
    }

    /** A backup picked to import asks first: Cancel leaves everything as it is, Restore brings it in. */
    @Test
    fun aPickedBackupAsksBeforeItIsRestored() {
        show(null)
        val file = java.io.File(app.cacheDir, "settings-test-backup.json").apply { writeText("""{"kolahal":3,"config":{"log.spacing":"20"}}""") }
        val before = config[Keys.LOG_SPACING]
        try {
            fun pick() {
                vm.backupActions.importBackup(android.net.Uri.fromFile(file))
                compose.waitForText("Restore this backup?")
            }
            pick()
            compose.onNodeWithText("Cancel").performClick()
            compose.waitUntil(5_000) { compose.onAllNodesWithText("Restore this backup?").fetchSemanticsNodes().isEmpty() }
            assertEquals(before, config[Keys.LOG_SPACING])
            pick()
            compose.onNodeWithText("Restore").performClick()
            compose.waitUntil(10_000) { config.display(Keys.LOG_SPACING) == "20" }
        } finally {
            file.delete()
        }
    }

    /** About lists the crash reports kept on the phone; a tap offers email or delete, and delete takes that one. */
    @Test
    fun aboutCrashReportsCanBeDeletedOneByOne() {
        crashReport("20261022-090000", "IllegalStateException: first sttest")
        crashReport("20261022-100000", "IllegalStateException: second sttest")
        show(ABOUT_PAGE)
        compose.onNodeWithText(VERSION_TEXT, substring = true).assertExists()
        compose.waitForText("2 reports kept on this phone")
        compose.onNode(hasText("Crash reports") and hasText("2 reports kept on this phone"))
            .performScrollTo().performClick()
        compose.waitForText("second sttest", substring = true)

        compose.onNodeWithText("second sttest", substring = true).performClick()
        compose.onNodeWithText("Email us").assertIsDisplayed()
        compose.onNodeWithContentDescription("Delete").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("second sttest", substring = true).fetchSemanticsNodes()
                .isEmpty()
        }
        assertEquals(
            listOf("IllegalStateException: first sttest"),
            CrashReports.list(app).map { it.text().lines()[6] })
        compose.onNodeWithText("first sttest", substring = true).assertExists()
    }

    /** "Delete all" on the crash reports asks first: Cancel keeps them, Delete deletes them all. */
    @Test
    fun deleteAllCrashReportsAsksFirst() {
        crashReport("20261022-090000", "IllegalStateException: first sttest")
        crashReport("20261022-100000", "IllegalStateException: second sttest")
        show(CRASHES_PAGE)
        compose.waitForText("Delete the 2 reports from this phone")
        compose.onNodeWithText("Delete all").performClick()
        compose.onNodeWithText("Delete all crash reports?").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(2, CrashReports.list(app).size)

        compose.onNodeWithText("Delete all").performClick()
        compose.onNodeWithText("Delete").performClick()
        compose.waitUntil(5_000) { CrashReports.list(app).isEmpty() }
    }

    /** The main page leads to About and About to the crash reports; Back returns the same way. */
    @Test
    fun crashReportsGoBackToAbout() {
        show(null)
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("more")
        compose.onNodeWithText("About").performClick()
        compose.onNodeWithText("Source code").assertExists()
        compose.onNodeWithText("Crash reports").performScrollTo().performClick()
        compose.onNodeWithText("Kept on this phone").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithText("Source code").assertExists()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.onNodeWithContentDescription("Search settings").assertExists()
    }

    /** Catches the activities [action] would start, instead of opening them. */
    private class Catch(private val action: String) : Instrumentation.ActivityMonitor() {
        val intents = java.util.concurrent.CopyOnWriteArrayList<Intent>()
        override fun onStartActivity(intent: Intent): Instrumentation.ActivityResult? {
            if (intent.action != action) return null
            intents += intent
            return Instrumentation.ActivityResult(0, null)
        }
    }

    private fun catching(action: String, block: (Catch) -> Unit) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val catch = Catch(action)
        instrumentation.addMonitor(catch)
        try {
            block(catch)
        } finally {
            instrumentation.removeMonitor(catch)
        }
    }

    /** About: Source code opens Kolahal's page on GitHub. */
    @Test
    fun aboutOpensTheSourceCode() = catching(Intent.ACTION_VIEW) { browser ->
        show(ABOUT_PAGE)
        compose.onNodeWithText("Source code").performClick()
        compose.waitUntil(5_000) { browser.intents.isNotEmpty() }
        assertEquals(Links.SOURCE, browser.intents.single().dataString)
    }

    /** About: Privacy policy opens its page on the website. */
    @Test
    fun aboutOpensThePrivacyPolicy() = catching(Intent.ACTION_VIEW) { browser ->
        show(ABOUT_PAGE)
        compose.onNodeWithText("Privacy policy").performScrollTo().performClick()
        compose.waitUntil(5_000) { browser.intents.isNotEmpty() }
        assertEquals(Links.PRIVACY, browser.intents.single().dataString)
    }

    /**
     * About: the home app's row says whether Kolahal is it. While it isn't, a tap asks with Android's
     * dialog and, after a "no", opens Android's page for the home app; while it is, the page at once.
     */
    @Test
    fun aboutSetsOrChangesTheHomeApp() = catching("android.app.role.action.REQUEST_ROLE") { dialog ->
        catching(android.provider.Settings.ACTION_HOME_SETTINGS) { page ->
            val isHome = com.mtwabpin.kolahal.terminal.SetupChecks.isDefaultLauncher(app)
            show(ABOUT_PAGE)
            compose.waitUntil(5_000) { vm.isHome.value == isHome }
            compose.onNode(hasText("Default home app") and hasText(homeAppLine(isHome))).performClick()
            if (asksForHome(isHome, android.os.Build.VERSION.SDK_INT)) {
                compose.waitUntil(5_000) { dialog.intents.isNotEmpty() }
            } else {
                assertTrue(dialog.intents.isEmpty())
            }
            // The caught dialog answers "no", so the page follows; without a dialog it comes first.
            compose.waitUntil(5_000) { page.intents.isNotEmpty() }
        }
    }

    /** About in a profile (work profile, private space, clone): no home app row, as Android chooses the home app in the personal profile. */
    @Test
    fun aboutLeavesOutTheHomeAppInAProfile() {
        com.mtwabpin.kolahal.terminal.SetupChecks.canBeHomeForTest = false
        try {
            show(ABOUT_PAGE)
            compose.waitUntil(5_000) { !vm.canBeHome.value }
            compose.onNodeWithText("Discord").assertIsDisplayed()
            compose.onNodeWithText("Default home app").assertDoesNotExist()
        } finally {
            com.mtwabpin.kolahal.terminal.SetupChecks.canBeHomeForTest = null
        }
    }

    /** A report's sheet: Share comes after Email and hands over the whole report, which stays kept. */
    @Test
    fun aCrashReportCanBeShared() = catching(Intent.ACTION_CHOOSER) { sheet ->
        crashReport("20261022-090000", "IllegalStateException: shared sttest")
        show(ABOUT_PAGE)
        compose.waitForText("1 report kept on this phone")
        compose.onNode(hasText("Crash reports") and hasText("1 report kept on this phone"))
            .performScrollTo().performClick()
        compose.waitForText("shared sttest", substring = true)
        compose.onNodeWithText("shared sttest", substring = true).performClick()

        val email = compose.onNodeWithText("Email us").getUnclippedBoundsInRoot()
        val share = compose.onNodeWithContentDescription("Share").assertIsDisplayed()
            .getUnclippedBoundsInRoot()
        val delete = compose.onNodeWithContentDescription("Delete").getUnclippedBoundsInRoot()
        // Icons alone: the names are for screen readers.
        compose.onNodeWithText("Share").assertDoesNotExist()
        compose.onNodeWithText("Delete").assertDoesNotExist()
        assertTrue("$email, $share", share.left > email.left || share.top > email.top)
        assertTrue("$share, $delete", delete.left > share.left || delete.top > share.top)

        compose.onNodeWithContentDescription("Share").performClick()
        compose.waitUntil(5_000) { sheet.intents.isNotEmpty() }
        @Suppress("DEPRECATION") val send =
            sheet.intents.single().getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val report = send.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        assertTrue(
            report,
            "IllegalStateException: shared sttest" in report && "at a.b(c:1)" in report
        )
        assertEquals(1, CrashReports.list(app).size)
        // The sheet stays, so the report can be deleted once sent.
        compose.onNodeWithContentDescription("Delete").assertExists()
    }

    /** Your themes: made themes join the theme strip and the list, and open in the builder. */
    @Test
    fun yourThemesOpenInTheBuilder() {
        CustomThemes.save(app, TEST_THEME, Palettes.colorsOf(Palettes.amber))
        show("look")
        compose.onNode(hasText(TEST_THEME) and hasText("\$ ls")).assertExists()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("own-themes")
        compose.onNode(hasText(TEST_THEME) and hasText("Tap to change it")).performClick()
        assertEquals(Screen.THEME_BUILDER, vm.screen.value)
        assertEquals(TEST_THEME, vm.themeBuilderName.value)

        compose.runOnIdle { vm.closeScreen() }
        compose.onNodeWithText("Import a theme").assertExists()
        compose.onNodeWithText("Create a theme").performClick()
        assertEquals(Screen.THEME_BUILDER, vm.screen.value)
        assertNull(vm.themeBuilderName.value)
    }

    /** Home must not stay drawn under whatever comes next. */
    @Test
    fun peekEndsWhenSettingsGoesAway() {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.peek(TerminalViewModel.Peek(null, typing = false))
            vm.openScreen(Screen.SCRIPTS)
            assertNull(vm.peek.value)
            vm.peek(TerminalViewModel.Peek(Keys.FONT_SIZE.key, typing = false))
            vm.onPause()
            assertNull(vm.peek.value)
        }
    }

    /** A changed setting shows a reset icon right after its name; a switch has none (switching it resets it). */
    @Test
    fun resetIconFollowsAChangedSettingsName() {
        config.set(Keys.LOG_DIM, "on")
        show("log")
        scrollTo(Keys.LOG_SPACING)
        val reset = compose.onNodeWithContentDescription("Reset to default")
        reset.assertDoesNotExist()

        compose.runOnIdle { config.set(Keys.LOG_SPACING, "20") }
        val icon = reset.assertIsDisplayed().getUnclippedBoundsInRoot()
        val name = compose.onNodeWithText(Keys.LOG_SPACING.key, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        // On the name's line, just after it: the 28 dp icon's center is 4 + 14 dp past the name. Its
        // touch area is 48 dp, centered on the icon.
        val center = (icon.left + icon.right) / 2
        assertTrue(
            "the icon's center is at $center, the name ends at ${name.right}",
            center - name.right in 12.dp..24.dp
        )
        assertTrue(
            "the touch area is ${icon.width} × ${icon.height}",
            icon.width >= 47.dp && icon.height >= 47.dp
        )
        val nameMiddle = (name.top + name.bottom) / 2
        assertTrue(
            "the icon spans ${icon.top}–${icon.bottom}, the name's middle is at $nameMiddle",
            nameMiddle in icon.top..icon.bottom
        )

        reset.performClick()
        compose.waitForIdle()
        assertTrue(config.isDefault(Keys.LOG_SPACING))
        reset.assertDoesNotExist()
    }

    /**
     * Settings → Log has what a swipe each way does, one tap each. With the log first, the rows show the sides
     * the defaults traded (left copies), and a pick keeps the other side as it shows: right still deletes.
     */
    @Test
    fun theSwipesShowWhatEachSideDoes() {
        config.set(Keys.HOME_PAGES, "log,widgets")
        show("log")
        scrollTo(Keys.LOG_SWIPE_LEFT)
        compose.onNodeWithText("Swipe a log line left").assertExists()
        compose.onNodeWithText("Swipe a log line right").assertExists()
        // Scrolled to the left row: the right row is under it, and the left row's chips come first.
        fun chip(label: String, row: Int) = compose.onAllNodesWithText(label)[row]
        chip("Copy", 0).assertIsSelected()
        chip("Delete", 1).assertIsSelected()
        chip("Star", 0).performClick()
        compose.runOnIdle {
            assertEquals("star", config[Keys.LOG_SWIPE_LEFT])
            assertEquals("delete", config[Keys.LOG_SWIPE_RIGHT])
        }
        chip("Star", 0).assertIsSelected()
        chip("Delete", 1).assertIsSelected()
        // Below the frame: brought into view first.
        chip("None", 1).performScrollTo().performClick()
        compose.runOnIdle { assertEquals("none", config[Keys.LOG_SWIPE_RIGHT]) }
        compose.onAllNodesWithText("None").onLast().assertIsSelected()
    }

    /** Reset says what it reset, with Undo, which puts the value back. */
    @Test
    fun resetOffersUndo() {
        config.set(Keys.LOG_SPACING, "20")
        show("log")
        scrollTo(Keys.LOG_SPACING)
        compose.onNodeWithContentDescription("Reset to default").performClick()
        compose.runOnIdle { assertTrue(config.isDefault(Keys.LOG_SPACING)) }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Reset “", substring = true)).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Undo").performClick()
        compose.waitUntil(5_000) { config.display(Keys.LOG_SPACING) == "20" }
    }

    /** A text setting's typed value is applied when the field loses focus, without Done or Apply. */
    @Test
    fun aTypedValueIsAppliedWhenTheFieldLosesFocus() {
        show("header")
        scrollTo(Keys.USER_NAME)
        compose.onNode(hasSetTextAction() and hasText(Keys.USER_NAME.default))
            .performTextReplacement("alex")
        compose.runOnIdle { focusManager.clearFocus() }
        compose.waitUntil(5_000) { config[Keys.USER_NAME] == "alex" }
    }

    /** A value that isn't valid stays in the field, marked, and is not applied when focus leaves. */
    @Test
    fun anInvalidTypedValueStaysMarked() {
        show("header")
        scrollTo(Keys.USER_NAME)
        compose.onNode(hasSetTextAction() and hasText(Keys.USER_NAME.default))
            .performTextReplacement("alex k")
        compose.runOnIdle { focusManager.clearFocus() }
        compose.onNode(hasSetTextAction() and hasText("alex k"))
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.runOnIdle { assertEquals(Keys.USER_NAME.default, config[Keys.USER_NAME]) }
    }

    /**
     * A hold on a number setting's title opens a box with its value, selected, and its range under it. A
     * value outside the range is marked and not set; one in it is set with Done, and the slider follows. A
     * hold on the slider itself still only moves the slider.
     */
    @Test
    fun holdingANumbersTitleTypesItsValue() {
        val key = Keys.LOG_SPACING
        show("log")
        scrollTo(key)
        compose.onNodeWithText(SettingTitles[key.key] ?: key.key, useUnmergedTree = true)
            .performTouchInput { longClick() }
        val box = compose.onNodeWithTag("type-value")
        box.assert(hasText("${key.default}"))
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange(0, "${key.default}".length)))
        compose.onNodeWithText("${key.range.first} to ${key.range.last}").assertExists()

        box.performTextReplacement("${key.range.last + 1}")
        box.performImeAction()
        box.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        compose.runOnIdle { assertTrue(config.isDefault(key)) }

        box.performTextReplacement("12")
        box.performImeAction()
        compose.waitUntil(5_000) { config[key] == 12 }
        box.assertDoesNotExist()
        val slider = compose.onNodeWithTag("slider ${key.key}")
        slider.assert(SemanticsMatcher("at 12") {
            it.config[SemanticsProperties.ProgressBarRangeInfo].current == 12f
        })

        slider.performTouchInput { down(center); advanceEventTime(1_000); up() }
        compose.waitForIdle()
        box.assertDoesNotExist()
    }

    /**
     * The theme and font previews are plain rows, every card composed even off to the right: a lazy
     * row inside a Settings row crashed Compose on a phone while Settings scrolled (22 October 2026,
     * "LayoutNode … not found in RectList").
     */
    @Test
    fun lookPreviewsAreNotLazy() {
        show("look")
        compose.onNodeWithText(ChoiceLabels.theme(Keys.THEME.choices.last())).assertExists()
        scrollTo(Keys.FONT)
        compose.onNodeWithText(FontFiles.label(FontFiles.names.last { it != FontFiles.CUSTOM }))
            .assertExists()
    }

    /**
     * Look & feel has what the wallpaper can become, as `wallpaper` lists it: the theme's color, with why one
     * would want it, a shader, and Android's own list. The theme's color asks first, as the old wallpaper can't
     * be brought back: Cancel leaves the wallpaper as it is. Shader opens the Shaders screen.
     */
    @Test
    fun theWallpaperGroupOffersTheThreeAndAsksFirst() {
        val wallpapers = android.app.WallpaperManager.getInstance(app)
        val system = android.app.WallpaperManager.FLAG_SYSTEM
        com.mtwabpin.kolahal.control.WallpaperMatch.forget(app)
        // A theme with colors of its own is on screen, as home tells it when it applies one.
        com.mtwabpin.kolahal.control.WallpaperMatch.follow(app, android.graphics.Color.rgb(0x29, 0x28, 0x28))
        val before = wallpapers.getWallpaperId(system)
        show("look")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("wallpaper")
        compose.waitForText("So your wallpaper doesn't flash when you swipe home")
        compose.onNodeWithText("Android's live wallpapers").assertExists()
        compose.onNodeWithText("A shader as your live wallpaper: pick one in Shaders").assertExists()
        compose.onNodeWithText("Theme's color").performClick()
        compose.waitForText("Replace your home screen wallpaper?")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Replace your home screen wallpaper?").assertDoesNotExist()
        assertEquals("only asked", before, wallpapers.getWallpaperId(system))
        compose.onNodeWithText("Shader").performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.SHADERS }
    }

    /** With no shader installed there is none to pick in Shaders: its row opens Get more, with the shaders. */
    @Test
    fun withNoShaderTheWallpaperGroupsShaderOpensGetMore() {
        com.mtwabpin.kolahal.shader.Shaders.remove(app, "pond")
        show("look")
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("wallpaper")
        compose.waitForText("Shader")
        compose.onNodeWithText("Shader").performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SHADERS }
    }

    /**
     * Each page has its own scroll place: a category opened from far down the main list opens at its top, and Back
     * finds the main list where it was, with the category's row in the same place.
     */
    @Test
    fun aCategoryOpensAtItsTopAndBackKeepsTheMainListsPlace() {
        show(null)
        val list = compose.onNode(hasScrollToKeyAction())
        fun scrolled() = list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        // Down to the main list's end, then to the row, near the end of the categories.
        list.performScrollToKey("more")
        val row = compose.onNodeWithText("Launching & search").performScrollTo()
        compose.waitForIdle()
        assertTrue("the main list didn't scroll", scrolled() > 0f)
        val where = row.getUnclippedBoundsInRoot().top
        // By its action, not a touch: the row may be under the navigation bar at the bottom.
        row.performSemanticsAction(SemanticsActions.OnClick)
        compose.waitUntil(5_000) { vm.settingsCategory.value == "launch" }
        compose.waitForText("Launching")
        assertEquals("the page's list is scrolled", 0f, scrolled(), 0.5f)
        compose.onNodeWithText("Launching").assertIsDisplayed()

        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitUntil(5_000) { vm.settingsCategory.value == null }
        compose.waitForIdle()
        val back = compose.onNodeWithText("Launching & search").assertIsDisplayed().getUnclippedBoundsInRoot().top
        assertEquals("where the row is", where.value, back.value, 1f)
    }

    /** The top of the first node that says [text]. */
    /** A row that opens another screen is left out while that screen has nothing to change, and comes back with it. */
    @Test
    fun aRowThatLeadsToNothingIsLeftOut() {
        listOf(Keys.WIDGETS_SHOW, Keys.ASSISTANT_PAGE, Keys.APPS_PAGE, Keys.HEADER_SHOW).forEach { config.set(it, "off") }
        show("widgets")
        compose.waitForText("Widgets")
        // The log is home's only page.
        compose.onNodeWithText("Arrange widgets").assertDoesNotExist()
        compose.onNodeWithText("Page order").assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.WIDGETS_SHOW, "on") }
        compose.waitForText("Arrange widgets")
        compose.waitForText("Page order")
        // In view, above the switch that was at the top.
        compose.waitForIdle()
        compose.onNodeWithText("Arrange widgets").assertIsDisplayed()
        assertTrue("the list left its top", topOf("Arrange widgets") >= topOf("Add, resize and arrange widgets"))

        compose.runOnIdle { vm.settingsCategory.value = "header" }
        compose.waitForText("Header")
        compose.onNodeWithText("Arrange the header").assertDoesNotExist()
        compose.runOnIdle { config.set(Keys.HEADER_SHOW, "on") }
        compose.waitForText("Arrange the header")
        compose.waitForIdle()
        compose.onNodeWithText("Arrange the header").assertIsDisplayed()
    }

    private fun topOf(text: String) = compose.onAllNodesWithText(text)[0].fetchSemanticsNode().boundsInRoot.top

    private fun px(dp: androidx.compose.ui.unit.Dp) = with(compose.density) { dp.toPx() }

    /**
     * Drags Settings' list by [dy] pixels, down when more than 0, from [fromY] in the list, slowly, and
     * holds still before lifting so nothing flings. The touch slop is added: the list is dragged by [dy].
     */
    private fun dragList(dy: Float, fromY: Float) {
        compose.onNode(hasScrollToKeyAction()).performTouchInput {
            val way = dy + kotlin.math.sign(dy) * viewConfiguration.touchSlop
            val steps = (kotlin.math.abs(way) / 8.dp.toPx()).toInt().coerceAtLeast(1)
            down(Offset(centerX, fromY))
            repeat(steps) { moveBy(Offset(0f, way / steps)) }
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
    }

    /**
     * At rest the first row is right under the title. A drag down at the top brings the list down until
     * its first row is at the middle of the list's area under the bar, and no further; it stays there.
     * A drag up takes it back.
     */
    @Test
    fun aDragDownBringsTheListToTheMiddle() {
        show(null)
        compose.waitForText("Look & feel")
        val list = compose.onNode(hasScrollToKeyAction()).fetchSemanticsNode().boundsInRoot
        val title = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val rest = topOf("Look & feel")
        assertTrue("the first row at $rest, under the title at ${title.bottom}", rest >= title.bottom && rest < title.bottom + px(48.dp))
        // The bar's height: the first row is LIST_TOP under it. The row itself comes to the middle of what is left.
        val bar = rest - px(LIST_TOP) - list.top
        val middle = list.top + bar + (list.height - bar) / 2
        // Past the middle: the first row stops there.
        dragList(middle - rest + px(60.dp), fromY = rest - list.top + px(20.dp))
        assertEquals("at the middle", middle, topOf("Look & feel"), 2f)
        Thread.sleep(500)
        assertEquals("it stays", middle, topOf("Look & feel"), 2f)
        dragList(-(middle - rest), fromY = list.height * 0.6f)
        assertEquals("back at the top", rest, topOf("Look & feel"), 2f)
    }

    /** Opening a page and going back leave both lists at the top, also when the list was left down. */
    @Test
    fun aPageOpenedOrLeftIsAtTheTop() {
        show(null)
        compose.waitForText("Look & feel")
        val list = compose.onNode(hasScrollToKeyAction()).fetchSemanticsNode().boundsInRoot
        val main = topOf("Look & feel")
        compose.onNodeWithText("Look & feel").performClick()
        compose.waitUntil(5_000) { vm.settingsCategory.value == "look" }
        compose.waitForText("Terminal")
        val look = topOf("Terminal")
        compose.pressBack()
        compose.waitUntil(5_000) { vm.settingsCategory.value == null }
        compose.waitForIdle()
        assertEquals("the main page as it was", main, topOf("Look & feel"), 1f)

        // Down, then the page: the page opens at its top.
        dragList(list.height / 2, fromY = main - list.top + px(20.dp))
        assertTrue("the main list down", topOf("Look & feel") > main + px(100.dp))
        compose.onNodeWithText("Look & feel").performClick()
        compose.waitUntil(5_000) { vm.settingsCategory.value == "look" }
        compose.waitForText("Terminal")
        assertEquals("the page at its top", look, topOf("Terminal"), 1f)

        // Down there too, then Back: the main page is at its top.
        dragList(list.height / 2, fromY = look - list.top + px(20.dp))
        assertTrue("the page's list down", topOf("Terminal") > look + px(100.dp))
        compose.pressBack()
        compose.waitUntil(5_000) { vm.settingsCategory.value == null }
        compose.waitForIdle()
        assertEquals("the main page at its top", main, topOf("Look & feel"), 1f)
    }

    /** With the search open, the list doesn't come down. */
    @Test
    fun withTheSearchOpenTheListStaysUp() {
        show(null)
        compose.waitForText("Look & feel")
        compose.openSearch("Search settings")
        compose.waitForIdle()
        val list = compose.onNode(hasScrollToKeyAction()).fetchSemanticsNode().boundsInRoot
        val rest = topOf("Look & feel")
        compose.onNode(hasScrollToKeyAction()).performTouchInput {
            down(Offset(centerX, rest - list.top + 20.dp.toPx()))
            repeat(15) { moveBy(Offset(0f, 10.dp.toPx())) }
        }
        assertEquals("held, the list stays", rest, topOf("Look & feel"), 1f)
        compose.onNode(hasScrollToKeyAction()).performTouchInput {
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
        assertEquals("let go, the list stays", rest, topOf("Look & feel"), 1f)
    }

    /**
     * The Settings tab open on [page] (null: the main page), as [show] draws it, but in the pages' window
     * ([com.mtwabpin.kolahal.ui.WindowPages]): with the other tabs beside it.
     */
    private fun showTabs(page: String?) {
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.SETTINGS)
            vm.settingsCategory.value = page
        }
        compose.setContent {
            KolahalTheme {
                Box(
                    Modifier
                        .size(360.dp, 700.dp)
                        .consumeWindowInsets(WindowInsets.safeDrawing)
                ) {
                    com.mtwabpin.kolahal.ui.WindowPages(vm, onPickWidget = {}, onFirstPage = { false })
                }
            }
        }
    }

    /**
     * A sideways swipe over the open page's list, across most of its width, toward the start side
     * ([toStart], leftward here) or the end side, at the list's middle height.
     */
    private fun swipeSideways(toStart: Boolean) {
        // The page's list: the first, outermost one, should a row hold a list of its own.
        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performTouchInput {
            val left = Offset(width * 0.2f, centerY)
            val right = Offset(width * 0.8f, centerY)
            if (toStart) swipe(right, left, 300) else swipe(left, right, 300)
        }
        compose.waitForIdle()
    }

    /**
     * A sideways swipe along the title line, from past Back across the title, for a page whose rows'
     * middle may hold something that takes a sideways drag itself (Scripts' cards).
     */
    private fun swipeOverTitle(toStart: Boolean) {
        compose.onNodeWithContentDescription("Back").performTouchInput {
            val near = Offset(centerX + 48.dp.toPx(), centerY)
            val far = Offset(centerX + 220.dp.toPx(), centerY)
            if (toStart) swipe(far, near, 300) else swipe(near, far, 300)
        }
        compose.waitForIdle()
    }

    /** On Settings' main page a swipe toward the start goes to Scripts, and one back from there returns. */
    @Test
    fun aSwipeGoesToTheNextTabAndBack() {
        showTabs(null)
        compose.waitForText("Look & feel")
        swipeSideways(toStart = true)
        compose.waitUntil(5_000) { vm.screen.value == Screen.SCRIPTS }
        // The Scripts tab is drawn: its button's label is a node of its own, unmerged.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Add plugin", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        swipeOverTitle(toStart = false)
        compose.waitUntil(5_000) { vm.screen.value == Screen.SETTINGS }
        compose.waitForText("Look & feel")
    }

    /**
     * A swipe that ends a little lower, rests a moment and goes on a bit before it lifts, as a thumb
     * often does, still goes to the next tab: the list doesn't pick it up while it rests.
     */
    @Test
    fun aSwipeThatRestsBeforeItLiftsStillGoes() {
        showTabs(null)
        compose.waitForText("Look & feel")
        compose.onAllNodes(hasScrollToKeyAction()).onFirst().performTouchInput {
            down(Offset(width * 0.8f, centerY))
            // 120 dp toward the start, straight: a swipe.
            repeat(12) { moveBy(Offset(-10.dp.toPx(), 0f)) }
            // Then down past the touch slop on the way, rests (moves with no change), and a little on.
            moveBy(Offset(-10.dp.toPx(), viewConfiguration.touchSlop + 4.dp.toPx()))
            repeat(2) { move() }
            moveBy(Offset(-2.dp.toPx(), 0f))
            up()
        }
        compose.waitUntil(5_000) { vm.screen.value == Screen.SCRIPTS }
    }

    /** Settings is the first tab: a swipe toward the end does nothing. */
    @Test
    fun aSwipeBeforeTheFirstTabDoesNothing() {
        showTabs(null)
        compose.waitForText("Look & feel")
        swipeSideways(toStart = false)
        Thread.sleep(300)
        assertEquals(Screen.SETTINGS, vm.screen.value)
        assertNull(vm.settingsCategory.value)
        compose.onNodeWithText("Look & feel").assertIsDisplayed()
    }

    /** Inside a category the tabs don't show, and a swipe either way does nothing. */
    @Test
    fun insideACategoryASwipeDoesNothing() {
        showTabs("look")
        compose.waitForText("Terminal")
        compose.onNodeWithTag("feature-tabs").assertDoesNotExist()
        // Along the title line: across the rows, a sideways drag that nothing takes would tap the row under it.
        swipeOverTitle(toStart = true)
        swipeOverTitle(toStart = false)
        Thread.sleep(300)
        assertEquals(Screen.SETTINGS, vm.screen.value)
        assertEquals("look", vm.settingsCategory.value)
    }

    /** A drag down that drifts sideways is the list's: it comes down, and the tab stays. */
    @Test
    fun aVerticalDragStillMovesTheList() {
        showTabs(null)
        compose.waitForText("Look & feel")
        val list = compose.onNode(hasScrollToKeyAction()).fetchSemanticsNode().boundsInRoot
        val rest = topOf("Look & feel")
        compose.onNode(hasScrollToKeyAction()).performTouchInput {
            down(Offset(centerX, rest - list.top + 20.dp.toPx()))
            // 240 dp down, 48 dp toward the start on the way: more than a swipe's distance sideways.
            repeat(30) { moveBy(Offset(-1.6.dp.toPx(), 8.dp.toPx())) }
            advanceEventTime(300)
            up()
        }
        compose.waitForIdle()
        assertTrue("the list came down", topOf("Look & feel") > rest + px(100.dp))
        assertEquals(Screen.SETTINGS, vm.screen.value)
    }

    /**
     * With Android's animations on, a category moves in over the main page and Back moves it out: for a moment
     * both pages are drawn. Each move ends with one page, the right one, and Back finds the main list where it was.
     */
    @Test
    fun aCategoryMovesInAndBackMovesItOut() = withAnimations {
        show(null)
        val lists = hasScrollToKeyAction()
        fun pages() = compose.onAllNodes(lists).fetchSemanticsNodes().size
        compose.onNode(lists).performScrollToKey("more")
        val row = compose.onNodeWithText("Launching & search").performScrollTo()
        compose.waitForIdle()
        val where = row.getUnclippedBoundsInRoot().top

        // By its action, not a touch: the row may be under the navigation bar at the bottom.
        compose.mainClock.autoAdvance = false
        try {
            row.performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(32)
            assertEquals("the pages drawn while the category comes in", 2, pages())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        assertEquals("the pages drawn once it is in", 1, pages())
        assertEquals("launch", vm.settingsCategory.value)
        compose.onNodeWithText("Launching").assertIsDisplayed()
        compose.onNodeWithContentDescription("Search settings").assertDoesNotExist()

        compose.mainClock.autoAdvance = false
        try {
            compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
            compose.mainClock.advanceTimeByFrame()
            compose.mainClock.advanceTimeBy(32)
            assertEquals("the pages drawn while it goes back", 2, pages())
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.waitForIdle()
        assertEquals("the pages drawn once it is back", 1, pages())
        assertNull(vm.settingsCategory.value)
        compose.onNodeWithText("Launching").assertDoesNotExist()
        compose.onNodeWithContentDescription("Search settings").assertExists()
        val back = compose.onNodeWithText("Launching & search").assertIsDisplayed().getUnclippedBoundsInRoot().top
        assertEquals("where the row is", where.value, back.value, 1f)
    }
}
