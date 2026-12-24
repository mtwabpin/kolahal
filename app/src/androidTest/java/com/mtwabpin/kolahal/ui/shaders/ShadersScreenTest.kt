// LAST_UPDATED: [2026-12-25 Fri 00:34]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.shaders

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.ListedShader
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.NotificationAccess
import com.mtwabpin.kolahal.SharedShaderLists
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.openSearch
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.shader.ShaderBox
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderClock
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderParams
import com.mtwabpin.kolahal.shader.ShaderPlay
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStore
import com.mtwabpin.kolahal.shader.ShaderWords
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.shell
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.SHEET_FOOT_TAG
import com.mtwabpin.kolahal.ui.editor.ShaderEditor
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.ui.settings.SHADERS_CATEGORY
import com.mtwabpin.kolahal.ui.settings.SettingsOverHome
import com.mtwabpin.kolahal.ui.settings.ShadersOverHome
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.tty.ActiveShaders
import com.mtwabpin.kolahal.ui.tty.LocalShaderSources
import com.mtwabpin.kolahal.ui.tty.ShaderSources
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withUsageAccess
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Shaders tab: the list, a tap that opens a shader's sheet, turning one on and off there, and removing one. */
@RunWith(AndroidJUnit4::class)
class ShadersScreenTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    @get:Rule
    val lines = LogLinesSince()

    @get:Rule
    val lists = SharedShaderLists()

    @get:Rule
    val access = NotificationAccess()

    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    // Not @animated: a moving preview never lets Compose's test clock come to rest.
    private val fine =
        "// @name Mine\n// @description As it was\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    private val broken = "uniform shader content;\nhalf4 main(float2 p) { return nope; }"

    // Still too, and after Mine in the sheet's order.
    private val neighbour =
        "// @name Mine too\n// @description Its neighbour\nuniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }"
    private val mine = listOf("zz-fine", "zz-fine2", "zz-broken")

    @Before
    fun setUp() {
        ShaderSafety.get(app).turnedOn()
        mine.forEach { Shaders.remove(app, it) }
    }

    @After
    fun tearDown() {
        mine.forEach { Shaders.remove(app, it) }
        ShaderSafety.get(app).turnedOn()
    }

    private fun needsAndroid13() = assumeTrue("shaders need Android 13", Shaders.supported)

    /**
     * The Shaders tab. [plays]: on a phone that plays one-offs, for the tests that play one. The test
     * device has animations off, and there a tap on a one-off says why it doesn't play. [realHome]: with home itself as the
     * sheet's picture, as in the app. The sample home of the others draws no one-off.
     */
    private fun show(plays: Boolean = false, realHome: Boolean = false): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            if (plays) {
                CompositionLocalProvider(LocalShaderSources provides ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) })) {
                    if (realHome) KolahalTheme { ShadersOverHome(vm) }
                    else ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
                }
            } else ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
        }
        compose.waitForNode(listUp)
        return vm
    }

    /** The chips: there once the shaders are read, whatever the search and the chips keep. */
    private val listUp = hasTestTag("shader-filter DARK")

    private fun row(name: String) = compose.onNodeWithTag("shader $name")

    private fun scrollTo(name: String) =
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("shader $name"))

    /** Opens the sheet of shader [name] with a tap on its row, and pulls its panel up unless [pulledUp] is false. */
    private fun openSheet(name: String, pulledUp: Boolean = true) {
        scrollTo(name)
        // Not a touch: the row can be under the Add button.
        row(name).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasTestTag("shader-panel"))
        if (!pulledUp) return
        compose.onNodeWithTag("shader-panel-handle").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasText("From: ", substring = true))
    }

    private fun pressBack() = InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_BACK)

    /** Closes the sheet as Back at the top does. Under it the list says nothing. */
    private fun closeSheet() {
        compose.onNode(hasContentDescription("Back") and hasClickAction()).performClick()
        compose.waitFor("the sheet stays") { compose.onAllNodesWithTag("shader-sheet").fetchSemanticsNodes().isEmpty() }
    }

    /** The Shaders tab with the shader that the sheet's picture shows home with, in [pictured]. */
    private fun showPicture(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen, home = { pictured = it?.name; SampleHome(it) })
        }
        compose.waitForNode(listUp)
        return vm
    }

    private var pictured by mutableStateOf<String?>("not asked")

    /** Whether the row of [name] says it is in use. */
    private fun inUse(name: String) = hasTestTag("shader $name") and hasText("In use", substring = true)

    /**
     * A button of the sheet, by its word: where four don't fit with their words, each is an icon that says it. The
     * foot's (Use, Turn off, Play, Edit) are pinned in view; the rest are scrolled to. The row under the sheet may say
     * the same.
     */
    private fun tapOnSheet(label: String) {
        val row = SemanticsMatcher("a shader's row") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("shader ") == true }
        val button = (hasText(label) or hasContentDescription(label)) and hasClickAction() and row.not()
        if (!inFoot(button)) compose.onNode(button).performScrollTo()
        compose.onNode(button).performClick()
    }

    /** Whether [button] is in the sheet's foot, pinned under what scrolls. */
    private fun inFoot(button: SemanticsMatcher) =
        compose.onAllNodes(button and hasAnyAncestor(hasTestTag(SHEET_FOOT_TAG))).fetchSemanticsNodes().isNotEmpty()

    /**
     * The installed ones and the user's own, each with what it says of itself. None is in use at first, and
     * no row says so. There is no None row: the sheet's Turn off turns shaders off.
     */
    @Test
    fun itListsThemAll() {
        Shaders.save(app, "zz-fine", fine)
        show()
        compose.onNodeWithTag("shader off").assertDoesNotExist()
        // The user's own come first, so they are in sight at once.
        row("zz-fine").assertExists()
        for (name in ShaderBox.NAMES) {
            scrollTo(name)
            compose.onNode(inUse(name)).assertDoesNotExist()
        }
        scrollTo("rain")
        compose.onNode(hasTestTag("shader rain") and hasText("Animated", substring = true)).assertExists()
        scrollTo("foil")
        compose.onNode(hasTestTag("shader foil") and hasText("Uses tilt", substring = true)).assertExists()
        scrollTo("zz-fine")
        compose.onNode(
            hasTestTag("shader zz-fine") and hasText("Mine") and hasText("As it was") and hasText("Yours") and
                    hasText("zz-fine.agsl")
        ).assertExists()
    }

    /** The search and the chips keep what they say; Show all brings the others back. */
    @Test
    fun theSearchAndTheChipsFindThem() {
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("pond")
        compose.waitFor("others still show") { compose.onAllNodesWithTag("shader crt").fetchSemanticsNodes().isEmpty() }
        row("pond").assertExists()
        // The pond hides a wallpaper.
        compose.onNodeWithTag("shader-filter WALLPAPER").performScrollTo().performClick()
        compose.waitForText("No shader matches “pond” and the filters")
        compose.onNodeWithText("Show all").performClick()
        // By name, Aura is the first.
        compose.waitForNode(hasTestTag("shader aura"))
    }

    /**
     * A tap on a shader's row opens its sheet and turns nothing on: the one in use stays. A screen reader says what the
     * tap does.
     */
    @Test
    fun aRowTapOpensItsSheetAndLeavesTheOneInUse() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        show()
        scrollTo("crt")
        assertEquals(
            "Show details",
            row("crt").fetchSemanticsNode().config[SemanticsActions.OnClick].label,
        )
        openSheet("crt")
        compose.onNodeWithTag("shader-pager").assertExists()
        compose.waitForNode(hasText("Use") and hasClickAction())
        compose.waitForIdle()
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
    }

    /**
     * A tap on a one-off's row opens its sheet and plays nothing; the sheet's Play plays it over the home there, and
     * the panel is away while it does: the page stays, and it isn't turned on.
     */
    @Test
    fun aOneOffsRowOpensItsSheetAndItsPlayPlaysIt() {
        needsAndroid13()
        val vm = show(plays = true, realHome = true)
        // As in the app, the Shaders screen is open: a tap that went home would change it.
        vm.openScreen(Screen.SHADERS)
        compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
        compose.waitForNode(hasTestTag("shader hearts"))
        scrollTo("hearts")
        try {
            // Here shaders move, and so does the preview on its sheet, for good: the clock goes by hand, or each
            // look at the screen would wait for it to stop.
            compose.mainClock.autoAdvance = false
            row("hearts").performSemanticsAction(SemanticsActions.OnClick)
            compose.mainClock.advanceTimeBy(2_000)
            compose.onNodeWithTag("shader-panel").assertExists()
            compose.onNodeWithTag("home-picture").assertExists()
            assertNull(ShaderPlay.current.value)
            assertFalse("hearts" in ActiveShaders.names.value)
            tapOnSheet("Play")
            // The panel goes and it plays over home here: both go by the clock.
            compose.waitFor("not played") {
                compose.mainClock.advanceTimeBy(100)
                "hearts" in ActiveShaders.names.value
            }
            compose.mainClock.advanceTimeBy(500)
            compose.onNodeWithTag("shader-panel").assertDoesNotExist()
            compose.onNodeWithTag("shader-pager").assertExists()
            // Once it ends, the panel is back.
            ShaderPlay.current.value?.let(ShaderPlay::done)
            compose.waitFor("the panel stays away") {
                compose.mainClock.advanceTimeBy(100)
                compose.onAllNodesWithTag("shader-panel").fetchSemanticsNodes().isNotEmpty()
            }
            assertEquals(Screen.SHADERS, vm.screen.value)
            assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
        } finally {
            compose.mainClock.autoAdvance = true
            ShaderPlay.current.value?.let(ShaderPlay::done)
        }
    }

    /** Play is on a one-off's row, and not on a shader that is turned on. No row has a Details button: a tap opens it. */
    @Test
    fun aOneOffHasPlay() {
        needsAndroid13()
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
        compose.waitForNode(hasTestTag("shader hearts"))
        compose.onNodeWithContentDescription("Play Hearts").assertExists()
        compose.openSearch("Search shaders", "shader-search").performTextReplacement("crt")
        compose.waitForNode(hasTestTag("shader crt"))
        compose.onAllNodes(hasContentDescription("Play", substring = true)).assertCountEquals(0)
        compose.onAllNodes(hasContentDescription("Details", substring = true)).assertCountEquals(0)
    }

    /** Play plays the one-off over this page, which stays, and it goes by itself; nothing is turned on. */
    @Test
    fun playPlaysItOverThisPage() {
        needsAndroid13()
        val vm = vms.terminal(app)
        compose.setContent {
            CompositionLocalProvider(LocalShaderSources provides ShaderSources(phone = { ShaderClock.Phone(false, false, false, true, 100) })) {
                ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
            }
        }
        compose.waitForNode(listUp)
        val screen = vm.screen.value
        compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
        compose.waitForNode(hasTestTag("shader hearts"))
        try {
            compose.onNodeWithContentDescription("Play Hearts").performClick()
            compose.waitFor("hearts isn't played") { "hearts" in ActiveShaders.names.value }
            row("hearts").assertExists()
            assertEquals(screen, vm.screen.value)
            assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
            compose.waitFor("it doesn't end", 30_000) { ShaderPlay.current.value == null && "hearts" !in ActiveShaders.names.value }
            row("hearts").assertExists()
            // Pressed while another plays, it plays at once in its place, and nothing is said.
            // The clock stands still, or waiting for the page to be idle would play the other to its end.
            compose.mainClock.autoAdvance = false
            assertTrue(ShaderPlay.play("pulse", ShaderPlay.MAX_SECONDS))
            val pulse = ShaderPlay.current.value!!
            compose.onNodeWithContentDescription("Play Hearts").performClick()
            compose.waitFor("it doesn't take the place of pulse") { ShaderPlay.current.value?.name == "hearts" }
            val hearts = ShaderPlay.current.value!!
            // The end of the one it replaced doesn't end it.
            ShaderPlay.done(pulse)
            assertEquals(hearts, ShaderPlay.current.value)
            // A tap on the one that plays starts it again.
            compose.onNodeWithContentDescription("Play Hearts").performClick()
            compose.waitFor("it doesn't start again") { ShaderPlay.current.value.let { it != null && it != hearts } }
            assertEquals("hearts", ShaderPlay.current.value?.name)
            val logs = com.mtwabpin.kolahal.data.LogRepository.get(app)
            assertFalse(logs.recent(20).any { it.id > lines.start && it.text == ShaderPlay.PLAYING })
            compose.onNodeWithText(ShaderPlay.PLAYING).assertDoesNotExist()
            // `shader play` still leaves another out while one plays, and says so.
            val said = CommandRunner(app, vm).run("shader play pulse")
            assertTrue("$said", ShaderPlay.PLAYING in said)
            assertEquals("hearts", ShaderPlay.current.value?.name)
        } finally {
            compose.mainClock.autoAdvance = true
            ShaderPlay.current.value?.let(ShaderPlay::done)
        }
    }

    /** The page says when a hot phone pauses the moving shaders, when a warm one slows them down, and nothing once it is cool. */
    @Test
    fun aLineSaysThatShadersArePausedOrSlowedDown() {
        needsAndroid13()
        val vm = vms.terminal(app)
        var phone by mutableStateOf(ShaderClock.Phone(false, false, hot = true, charging = true, batteryPercent = 100))
        compose.setContent {
            CompositionLocalProvider(LocalShaderSources provides remember { ShaderSources(phone = { phone }) }) {
                ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
            }
        }
        compose.waitForText("Moving shaders are paused while the phone is hot")
        phone = phone.copy(hot = false, warm = true)
        compose.waitForText("Moving shaders use a lower frame rate while the phone is warm", ms = 10_000)
        phone = phone.copy(warm = false)
        compose.waitFor("the line stays", 10_000) { compose.onAllNodesWithTag("shaders-slowed").fetchSemanticsNodes().isEmpty() }
    }

    /** The line about a hot phone comes in over a list longer than the screen, and is in view, not behind the top bar. */
    @Test
    fun theLineAboutAHotPhoneIsInView() {
        needsAndroid13()
        val vm = vms.terminal(app)
        var phone by mutableStateOf(ShaderClock.Phone(false, false, hot = false, charging = true, batteryPercent = 100))
        compose.setContent {
            CompositionLocalProvider(LocalShaderSources provides remember { ShaderSources(phone = { phone }) }) {
                ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
            }
        }
        compose.waitForNode(listUp)
        phone = phone.copy(hot = true)
        compose.waitForText("Moving shaders are paused while the phone is hot", ms = 10_000)
        val bar = compose.onNodeWithContentDescription("Back").fetchSemanticsNode().boundsInRoot
        val line = compose.onNodeWithTag("shaders-slowed").fetchSemanticsNode().positionInRoot.y
        assertTrue("the line starts at $line, the top bar's Back ends at ${bar.bottom}", line >= bar.bottom)
    }

    /** In battery saver a one-off doesn't play: its Play, on its row or in its sheet, says why, and nothing plays. */
    @Test
    fun inBatterySaverATapSaysWhyItDoesntPlay() {
        needsAndroid13()
        val vm = vms.terminal(app)
        compose.setContent {
            CompositionLocalProvider(LocalShaderSources provides ShaderSources(phone = { ShaderClock.Phone(true, false, false, true, 100) })) {
                ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
            }
        }
        compose.waitForNode(listUp)
        compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
        compose.waitForNode(hasTestTag("shader hearts"))
        try {
            compose.onNodeWithContentDescription("Play Hearts").performClick()
            compose.waitForText("One-off shaders don't play in battery saver")
            assertNull(ShaderPlay.current.value)
            compose.waitFor("the message stays", 10_000) { compose.onAllNodesWithText("One-off shaders don't play in battery saver").fetchSemanticsNodes().isEmpty() }
            openSheet("hearts")
            // The sheet stays, and says why itself.
            tapOnSheet("Play")
            compose.waitForText("One-off shaders don't play in battery saver")
            compose.onNodeWithTag("shader-panel").assertExists()
            assertNull(ShaderPlay.current.value)
            assertFalse("hearts" in ActiveShaders.names.value)
        } finally {
            ShaderPlay.current.value?.let(ShaderPlay::done)
        }
    }

    /** A one-off shader's words are kept as they are typed, and its row says them. */
    @Test
    fun itsWordsAreKept() {
        needsAndroid13()
        access.set(true)
        try {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
            compose.waitForNode(hasTestTag("shader hearts"))
            openSheet("hearts")
            compose.onNodeWithTag("shader-words").performScrollTo().performTextInput("Alex, picnic")
            compose.waitFor("not kept") { ShaderWords.words.value["hearts"] == "Alex, picnic" }
            compose.runOnIdle { ShaderWords.load(app) }
            assertEquals("Alex, picnic", ShaderWords.words.value["hearts"])
            ShaderWords.onNotification("alex", "Running late")
            assertEquals("hearts", ShaderPlay.current.value?.name)
        } finally {
            ShaderPlay.current.value?.let(ShaderPlay::done)
            ShaderWords.set(app, "hearts", "")
        }
    }

    /** Without notification access, the words' field is a line and a button that asks for it. The words are kept. */
    @Test
    fun itsWordsNeedNotificationAccess() {
        needsAndroid13()
        ShaderWords.set(app, "hearts", "Alex")
        access.set(false)
        try {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
            compose.waitForNode(hasTestTag("shader hearts"))
            openSheet("hearts")
            // On the sheet, not on the page under it.
            val onSheet = hasAnyAncestor(hasTestTag("shader-panel"))
            compose.onNode(hasTestTag("needs-access ${Accesses.READ_NOTIFICATIONS}") and onSheet).performScrollTo()
            compose.onNode(hasText("Needs notification access") and onSheet).assertExists()
            compose.onNode(hasText("Allow notification access") and onSheet).assertExists()
            compose.onNodeWithTag("shader-words").assertDoesNotExist()
            assertEquals("Alex", ShaderWords.words.value["hearts"])
        } finally {
            ShaderWords.set(app, "hearts", "")
        }
    }

    /** Runs [block] with Android's Display over other apps access [mode] (allow, ignore), and puts it back as it was after. */
    private fun withOverlayAccess(mode: String, block: () -> Unit) {
        val before = Regex("SYSTEM_ALERT_WINDOW: (\\w+)")
            .find(shell("appops get ${app.packageName} SYSTEM_ALERT_WINDOW"))?.groupValues?.get(1) ?: "default"
        try {
            shell("appops set ${app.packageName} SYSTEM_ALERT_WINDOW $mode")
            block()
        } finally {
            shell("appops set ${app.packageName} SYSTEM_ALERT_WINDOW $before")
        }
    }

    /** Settings → Shaders, with the questions its window asks (com.mtwabpin.kolahal.ui.PagesActivity). */
    private fun showSettings(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.runOnUiThread { vm.settingsCategory.value = SHADERS_CATEGORY }
        compose.setContent {
            KolahalTheme {
                SettingsOverHome(vm)
                WindowQuestions(vm, overHome = false)
            }
        }
        compose.waitForNode(hasScrollToKeyAction())
        return vm
    }

    /** The switch of [key] on Settings → Shaders. */
    private fun switch(key: ConfigKey.Bool) = hasText(key.key) and isToggleable()

    /**
     * Settings → Shaders has what is for every shader: how far down it fades, React to touch, on at first, the maximum
     * frame rate, 60 at first and one tap to change, and Battery optimization mode, off at first. A change is kept.
     */
    @Test
    fun theSettingsPageHasTheShadersSettings() {
        needsAndroid13()
        showSettings()
        val list = compose.onNode(hasScrollToKeyAction())
        list.performScrollToKey(Keys.SHADER_FADE.key)
        compose.onNodeWithText("Fade toward the newest lines").assertExists()
        compose.onNodeWithTag("slider ${Keys.SHADER_FADE.key}").performSemanticsAction(SemanticsActions.SetProgress) { it(40f) }
        compose.waitFor("the fade isn't kept") { config[Keys.SHADER_FADE] == 40 }
        list.performScrollToKey(Keys.SHADER_FPS.key)
        compose.onNodeWithText("Maximum frame rate").assertExists()
        assertEquals("60", config[Keys.SHADER_FPS])
        compose.onNodeWithText("120 fps").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitFor("the maximum isn't kept") { config[Keys.SHADER_FPS] == "120" }
        for ((key, on) in listOf(Keys.SHADER_TOUCH to true, Keys.SHADER_STILL to false)) {
            list.performScrollToKey(key.key)
            assertEquals(key.key, on, config[key])
            compose.onNode(switch(key)).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitFor("${key.key} didn't change") { config[key] == !on }
            if (on) compose.onNode(switch(key)).assertIsOff() else compose.onNode(switch(key)).assertIsOn()
        }
    }

    /** The tab is the list alone: no switch on it, and the gear is there, also with none installed. */
    @Test
    fun theTabHasNoSettings() {
        show()
        compose.onNodeWithContentDescription("Shader settings").assertExists()
        compose.onAllNodes(isToggleable() and hasText("screen.shader", substring = true)).assertCountEquals(0)
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("If a shader makes home hard to read", substring = true))
        compose.onAllNodes(isToggleable() and hasText("screen.shader", substring = true)).assertCountEquals(0)
        compose.onNodeWithText("Play over other apps").assertDoesNotExist()
    }

    private fun overApps() = switch(Keys.SHADER_OVER_APPS)

    /** Scrolls Settings → Shaders to Play over other apps, or to what it needs in its place. */
    private fun showOverApps(): TerminalViewModel {
        val vm = showSettings()
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("h:$SHADERS_CATEGORY:Over other apps")
        return vm
    }

    /** Scrolls to the line and button for the access [word]. */
    private fun scrollToAccess(word: String) =
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("access:$SHADERS_CATEGORY:Over other apps:$word")

    /**
     * Play over other apps needs Display over other apps. Without it there is no switch: its group's title stands over one
     * line and one button that asks for the access, as an option that needs an access has them everywhere.
     */
    @Test
    fun playOverOtherAppsNeedsDisplayOverOtherApps() {
        needsAndroid13()
        assumeTrue("this build plays nothing over other apps", BuildConfig.SHADER_OVER_APPS)
        access.set(true)
        withOverlayAccess("ignore") {
            showOverApps()
            compose.onNode(overApps()).assertDoesNotExist()
            compose.onNodeWithText("Over other apps").assertExists()
            scrollToAccess(Accesses.OVERLAY)
            compose.onNodeWithTag("needs-access ${Accesses.OVERLAY}").assertExists()
            compose.onNodeWithText("Needs display over other apps").assertExists()
            compose.onNode(hasText("Allow display over other apps") and hasClickAction()).assertExists()
            // Notification access is there: nothing asks for it.
            compose.onNodeWithTag("needs-access ${Accesses.READ_NOTIFICATIONS}").assertDoesNotExist()
        }
    }

    /** Without notification access too, no word plays a shader at all: a line and a button for each, that one first. */
    @Test
    fun playOverOtherAppsNeedsNotificationAccessToo() {
        needsAndroid13()
        assumeTrue("this build plays nothing over other apps", BuildConfig.SHADER_OVER_APPS)
        access.set(false)
        withOverlayAccess("ignore") {
            showOverApps()
            compose.onNode(overApps()).assertDoesNotExist()
            scrollToAccess(Accesses.OVERLAY)
            val asked = compose.onAllNodes(SemanticsMatcher("needs an access") { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("needs-access ") == true })
                .fetchSemanticsNodes().sortedBy { it.positionInRoot.y }.map { it.config[SemanticsProperties.TestTag] }
            assertEquals(listOf("needs-access ${Accesses.READ_NOTIFICATIONS}", "needs-access ${Accesses.OVERLAY}"), asked)
            compose.onNode(hasText("Allow notification access") and hasClickAction()).assertExists()
            compose.onNode(hasText("Allow display over other apps") and hasClickAction()).assertExists()
        }
    }

    /** With both accesses the switch is there, off at first, and a tap keeps the setting; nothing asks for an access. */
    @Test
    fun playOverOtherAppsIsASwitchWithItsAccesses() {
        needsAndroid13()
        assumeTrue("this build plays nothing over other apps", BuildConfig.SHADER_OVER_APPS)
        access.set(true)
        withOverlayAccess("allow") {
            showOverApps()
            compose.onNodeWithTag("needs-access ${Accesses.OVERLAY}").assertDoesNotExist()
            compose.onNodeWithTag("needs-access ${Accesses.READ_NOTIFICATIONS}").assertDoesNotExist()
            compose.onNode(hasScrollToKeyAction()).performScrollToKey(Keys.SHADER_OVER_APPS.key)
            compose.onNode(overApps()).assertIsOff().performClick()
            compose.waitFor("the setting isn't on") { config[Keys.SHADER_OVER_APPS] }
            compose.onNode(overApps()).assertIsOn().performClick()
            compose.waitFor("the setting isn't off") { !config[Keys.SHADER_OVER_APPS] }
        }
    }

    /**
     * Allow display over other apps first says what is drawn, when and for how long, that touches go through and
     * that nothing of the app is read, and asks. Not now closes it and leaves the line and button as they were.
     */
    @Test
    fun allowDisplayOverOtherAppsExplainsFirst() {
        needsAndroid13()
        assumeTrue("this build plays nothing over other apps", BuildConfig.SHADER_OVER_APPS)
        access.set(true)
        withOverlayAccess("ignore") {
            val vm = showOverApps()
            scrollToAccess(Accesses.OVERLAY)
            compose.onNode(hasText("Allow display over other apps") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
            compose.waitFor("nothing asked") { vm.overlayAccessAsk.value }
            compose.waitForNode(hasTestTag("overlay-access-dialog"))
            compose.onNodeWithText("Let Kolahal display over other apps?").assertExists()
            compose.onNodeWithText("10 at most", substring = true).assertExists()
            compose.onNodeWithText("Touches go through it to the app", substring = true).assertExists()
            compose.onNodeWithText("Kolahal reads nothing of that app", substring = true).assertExists()
            compose.onNodeWithText("Allow").assertExists()
            compose.onNodeWithText("Not now").performClick()
            compose.onNodeWithTag("overlay-access-dialog").assertDoesNotExist()
            compose.onNodeWithTag("needs-access ${Accesses.OVERLAY}").assertExists()
            assertFalse(config[Keys.SHADER_OVER_APPS])
        }
    }

    /** `allow overlay` without the access asks before anything opens; Not now leaves a line to ask again. */
    @Test
    fun allowOverlayAsksFirst() {
        needsAndroid13()
        assumeTrue("this build plays nothing over other apps", BuildConfig.SHADER_OVER_APPS)
        withOverlayAccess("ignore") {
            val vm = vms.terminal(app)
            compose.runOnUiThread { vm.runCommand("allow overlay") }
            compose.waitFor("allow overlay didn't ask") { vm.overlayAccessAsk.value }
            compose.runOnUiThread { vm.answerOverlayAccess(false) }
            assertFalse(vm.overlayAccessAsk.value)
            val logs = com.mtwabpin.kolahal.data.LogRepository.get(app)
            compose.waitFor("no line to ask again") {
                logs.recent(50).any { it.id > lines.start && it.text.startsWith("Display over other apps is off") }
            }
        }
    }

    /**
     * Without usage access, a scene of the phone's use stays in the list and says that it needs it, in its row and
     * on its sheet, with the button that asks for it. With it, neither says so.
     */
    @Test
    fun aSceneOfThePhonesUseNeedsUsageAccess() {
        needsAndroid13()
        withUsageAccess("ignore") {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("candle")
            compose.waitForNode(hasTestTag("shader candle") and hasText("Needs usage access", substring = true))
            openSheet("candle")
            compose.onNodeWithTag("needs-access ${Accesses.USAGE}").performScrollTo()
            compose.onNodeWithText("Allow usage access").assertExists()
        }
    }

    /** With usage access, the scene's row and sheet are as they were. */
    @Test
    fun aSceneOfThePhonesUseWithUsageAccess() {
        needsAndroid13()
        withUsageAccess("allow") {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("candle")
            compose.waitForNode(hasTestTag("shader candle"))
            compose.onNode(hasTestTag("shader candle") and hasText("Needs usage access", substring = true)).assertDoesNotExist()
            openSheet("candle")
            compose.onNodeWithTag("needs-access ${Accesses.USAGE}").assertDoesNotExist()
        }
    }

    /**
     * A formula for what a parameter follows counts once it can be worked out. Without one, its field is in the
     * Follow menu, and the row is one line.
     */
    @Test
    fun aFormulaForAParameter() {
        needsAndroid13()
        val camels = Shaders.params(app, "dunes").first { it.name == "camels" }
        ShaderParams.setFollow(app, "dunes", camels, "battery")
        try {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("dunes")
            compose.waitForNode(hasTestTag("shader dunes"))
            openSheet("dunes")
            assertTrue(compose.onAllNodesWithTag("formula camels", useUnmergedTree = true).fetchSemanticsNodes().isEmpty())
            compose.onNodeWithTag("follow camels", useUnmergedTree = true).performScrollTo().performClick()
            compose.waitForNode(hasTestTag("add-formula camels"))
            // Add formula comes after every value to follow: in a menu taller than its room, a scroll away.
            compose.onNodeWithTag("add-formula camels").performScrollTo().performClick()
            val field = compose.onNodeWithTag("formula camels", useUnmergedTree = true)
            field.performScrollTo().performTextInput("battery /")
            compose.waitForText("Can't be worked out", substring = true)
            assertNull(ShaderParams.formula("dunes", camels))
            field.performTextInput(" 20")
            compose.waitFor("not kept") { ShaderParams.formula("dunes", camels) == "battery / 20" }
            compose.runOnIdle { ShaderParams.load(app) }
            assertEquals("battery / 20", ShaderParams.formula("dunes", camels))
        } finally {
            ShaderParams.reset(app, "dunes")
        }
        assertNull(ShaderParams.formula("dunes", camels))
    }

    /**
     * A scene can be the wallpaper: the switch shows it as that, with Set as wallpaper where Use was, and sets nothing by
     * itself. One that works on text, or plays once, has no switch.
     */
    @Test
    fun aSceneCanBeTheWallpaper() {
        needsAndroid13()
        show()
        for ((name, can) in listOf("dunes" to true, "crt" to false, "hearts" to false)) {
            compose.openSearch("Search shaders", "shader-search").performTextClearance()
            compose.openSearch("Search shaders", "shader-search").performTextInput(name)
            compose.waitForNode(hasTestTag("shader $name"))
            openSheet(name, pulledUp = false)
            assertEquals(name, if (can) 1 else 0, compose.onAllNodesWithTag("shader-place WALLPAPER").fetchSemanticsNodes().size)
            compose.onNodeWithTag("set-wallpaper").assertDoesNotExist()
            if (can) {
                compose.onNodeWithTag("shader-place WALLPAPER").performClick()
                compose.waitForNode(hasTestTag("set-wallpaper"))
                compose.onNode(hasText("Use") and hasClickAction()).assertDoesNotExist()
                compose.onNodeWithTag("wallpaper-picture").assertExists()
                compose.onNodeWithTag("shader-preview").assertDoesNotExist()
                compose.onNodeWithTag("shader-place HOME").performClick()
                compose.waitForNode(hasText("Use") and hasClickAction())
                assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
            }
            pressBack()
            compose.waitFor("the sheet stays") { compose.onAllNodesWithTag("shader-sheet").fetchSemanticsNodes().isEmpty() }
        }
    }

    /**
     * Its details say what it works well over, and warn while too much of a wallpaper shows. CRT works on
     * the text and is poor over a wallpaper. A scene such as Pond hides the wallpaper while it is on, so it
     * gets no warning (ShaderPageTest.theWallpaperWarning).
     */
    @Test
    fun theDetailsRateItAndWarn() {
        needsAndroid13()
        config.set(Keys.LOG_WALLPAPER, "40")
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("crt")
        compose.waitForNode(hasTestTag("shader crt"))
        openSheet("crt")
        for (surface in listOf("dark", "light", "wallpaper")) compose.onNodeWithTag("suits $surface").assertExists()
        compose.waitForText("Yours shows at 40%", substring = true)
    }

    /** Use in a shader's sheet turns it on, and its row says so; Turn off there turns it off. */
    @Test
    fun useInItsSheetTurnsItOnAndTurnOffTurnsItOff() {
        needsAndroid13()
        show()
        // By name, Pocket LCD is far down the list.
        openSheet("lcd")
        tapOnSheet("Use")
        compose.waitFor("lcd isn't on") { config[Keys.SCREEN_SHADER] == "lcd" }
        closeSheet()
        compose.waitForNode(inUse("lcd"))
        openSheet("lcd", pulledUp = false)
        tapOnSheet("Turn off")
        compose.waitFor("it is still on") { config[Keys.SCREEN_SHADER] == ShaderCatalog.OFF }
        compose.waitForNode(hasText("Use") and hasClickAction())
        closeSheet()
        compose.waitFor("its row still says it is in use") { compose.onAllNodes(inUse("lcd")).fetchSemanticsNodes().isEmpty() }
    }

    /** One that doesn't compile isn't turned on: the one that is on stays, and its panel and its row say why. */
    @Test
    fun oneThatDoesntCompileSaysWhy() {
        needsAndroid13()
        Shaders.save(app, "zz-broken", broken)
        config.set(Keys.SCREEN_SHADER, "lcd")
        show()
        openSheet("zz-broken")
        tapOnSheet("Use")
        compose.waitForText("Can't be used: line 2", substring = true)
        closeSheet()
        compose.waitForNode(
            hasTestTag("shader zz-broken") and hasText("Can't be used: line 2", substring = true)
        )
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
    }

    /** Nor is it the wallpaper, which would be empty: the one chosen before stays, and the panel says why. */
    @Test
    fun oneThatDoesntCompileIsNoWallpaper() {
        needsAndroid13()
        Shaders.save(app, "zz-broken", broken)
        val before = WallpaperChoice.name.value
        show()
        openSheet("zz-broken", pulledUp = false)
        compose.onNodeWithTag("shader-place WALLPAPER").performClick()
        compose.waitForNode(hasTestTag("set-wallpaper"))
        compose.onNodeWithTag("set-wallpaper").performClick()
        compose.waitForText("Can't be used: line 2", substring = true)
        assertEquals(before, WallpaperChoice.name.value)
    }

    /** One that was turned off by itself says why, and Use in its sheet turns it on again. */
    @Test
    fun oneThatWasTurnedOffSaysWhyAndTurnsOnAgain() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        ShaderSafety.get(app)
            .trip(ShaderSafety.id("lcd", InstalledShaders.shaderCode("lcd")), "the GPU takes 60 ms")
        show()
        scrollTo("lcd")
        compose.waitForNode(
            hasTestTag("shader lcd") and hasText("Turned off: the GPU takes 60 ms", substring = true)
        )
        openSheet("lcd", pulledUp = false)
        compose.waitForText("Turned off: the GPU takes 60 ms")
        tapOnSheet("Use")
        compose.waitFor("it is still turned off") { ShaderSafety.get(app).tripped() == null }
        closeSheet()
        compose.waitForNode(inUse("lcd"))
    }

    /** A one-off that was turned off says why, and Play in its sheet plays it and turns it on again, over this page. */
    @Test
    fun aOneOffThatWasTurnedOffTurnsOnAgain() {
        needsAndroid13()
        val id = ShaderSafety.id("hearts", InstalledShaders.shaderCode("hearts"))
        ShaderSafety.get(app).trip(id, "Kolahal stopped while it played over an app")
        val vm = show(plays = true)
        vm.openScreen(Screen.SHADERS)
        compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
        compose.waitForNode(
            hasTestTag("shader hearts") and hasText("Turned off: Kolahal stopped while it played over an app", substring = true)
        )
        try {
            openSheet("hearts")
            tapOnSheet("Play")
            compose.waitFor("hearts is still turned off") { ShaderSafety.get(app).tripped() == null }
            assertEquals(Screen.SHADERS, vm.screen.value)
            compose.waitFor("the sheet still says so") {
                compose.onAllNodes(hasText("Turned off", substring = true)).fetchSemanticsNodes().isEmpty()
            }
        } finally {
            ShaderPlay.current.value?.let(ShaderPlay::done)
        }
    }

    /** The sheet shows what the shader is and checks it; Use turns it on. Its code isn't there: Edit opens it. */
    @Test
    fun theSheetShowsChecksAndUsesIt() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        show()
        openSheet("zz-fine")
        compose.onNodeWithText("From: you").assertExists()
        compose.onNodeWithText("Moves: no").assertExists()
        compose.onAllNodesWithText(fine).assertCountEquals(0)
        compose.waitFor("no preview") {
            compose.onAllNodesWithTag("shader-preview").fetchSemanticsNodes().isNotEmpty()
        }
        tapOnSheet("Check")
        compose.waitForText("Compiles")
        tapOnSheet("Use")
        compose.waitFor("it isn't on") { config[Keys.SCREEN_SHADER] == "zz-fine" }
        compose.waitForNode(hasText("Turn off") and hasClickAction())
    }

    /** Use and Edit are pinned at the sheet's foot: still in view, under the rest, once the details are scrolled to their end. */
    @Test
    fun useAndEditArePinnedAtTheFoot() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        show()
        openSheet("zz-fine")
        assertTrue(inFoot(hasText("Use") and hasClickAction()))
        assertTrue(inFoot(hasText("Edit") and hasClickAction()))
        compose.onNodeWithText("From: you").performScrollTo()
        compose.onNode(hasText("Use") and hasClickAction()).assertIsDisplayed()
        compose.onNode(hasText("Edit") and hasClickAction()).assertIsDisplayed()
        val foot = compose.onNodeWithTag(SHEET_FOOT_TAG).fetchSemanticsNode().boundsInRoot
        assertTrue(compose.onNodeWithText("From: you").fetchSemanticsNode().boundsInRoot.bottom <= foot.top + 1f)
    }

    /** Looking at a preview marks nothing:the shader in use can't be blamed for it, and none is trusted for it. */
    @Test
    fun aPreviewLeavesTheWatchdogAlone() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        val prefs = app.getSharedPreferences("crash", android.content.Context.MODE_PRIVATE)
        fun marks() = listOf("shader.armed", "shader.tripped", "shader.proven").map { prefs.getString(it, null) }
        val before = marks()
        show()
        openSheet("zz-fine")
        compose.waitFor("no preview") {
            compose.onAllNodesWithTag("shader-preview").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
        assertEquals(before, marks())
    }

    /** The user's own is removed at once, and Undo brings it back, on as it was. */
    @Test
    fun removeHasUndo() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        config.set(Keys.SCREEN_SHADER, "zz-fine")
        show()
        openSheet("zz-fine")
        tapOnSheet("Remove")
        compose.waitForText("Removed zz-fine")
        assertFalse("zz-fine" in Shaders.names)
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("it isn't back") { "zz-fine" in Shaders.names && config[Keys.SCREEN_SHADER] == "zz-fine" }
        assertEquals(fine, Shaders.source(app, "zz-fine"))
    }

    /** A swipe on the sheet goes to the next shader, and back, in the page's order: by name, where Aura is the first. */
    @Test
    fun aSwipeShowsTheNextOne() {
        show()
        openSheet("aura")
        compose.onNodeWithText("1 of ${ShaderBox.NAMES.size}").assertExists()
        compose.onNodeWithTag("shader-pager").performTouchInput { swipeLeft() }
        compose.waitForText("2 of ${ShaderBox.NAMES.size}")
        compose.onNodeWithTag("shader-pager").performTouchInput { swipeRight() }
        compose.waitForText("1 of ${ShaderBox.NAMES.size}")
    }

    /**
     * In a right-to-left layout a swipe left on the sheet still goes to the next shader and a swipe right back, as the
     * feed preview's do: left and right are the screen's. The page is still laid out right to left: its place starts on
     * the right.
     */
    @Test
    fun aSwipeShowsTheNextOneRightToLeft() {
        val vm = vms.terminal(app)
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
            }
        }
        compose.waitForNode(listUp)
        openSheet("aura")
        val first = "1 of ${ShaderBox.NAMES.size}"
        compose.onNodeWithText(first).assertExists()
        val pager = compose.onNodeWithTag("shader-pager").fetchSemanticsNode().boundsInRoot
        val place = compose.onNodeWithText(first).fetchSemanticsNode().boundsInRoot
        assertTrue("the place starts on the right", place.left > pager.center.x)
        compose.onNodeWithTag("shader-pager").performTouchInput { swipeLeft() }
        compose.waitForText("2 of ${ShaderBox.NAMES.size}")
        compose.onNodeWithTag("shader-pager").performTouchInput { swipeRight() }
        compose.waitForText(first)
    }

    /** Each group is in alphabetical order, by title. */
    @Test
    fun theyAreInAlphabeticalOrder() {
        show()
        fun top(name: String) = row(name).fetchSemanticsNode().boundsInRoot.top
        assertTrue(top("aura") < top("aurora"))
    }

    /** Uninstall asks nothing: the one in use is turned off and gone, and Undo puts it back in use. */
    @Test
    fun uninstallHasUndo() {
        needsAndroid13()
        config.set(Keys.SCREEN_SHADER, "lcd")
        show()
        openSheet("lcd")
        tapOnSheet("Uninstall")
        compose.waitFor("it is still installed") { !Shaders.exists("lcd") }
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
        compose.waitForText("Undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("it isn't back") { Shaders.exists("lcd") && config[Keys.SCREEN_SHADER] == "lcd" }
        assertEquals(InstalledShaders.shaderCode("lcd"), Shaders.source(app, "lcd"))
        // From the list still, not the user's own.
        assertTrue(ShaderStore(app).origin("lcd")?.isCode(InstalledShaders.shaderCode("lcd")) == true)
    }

    /** One the user edited asks first: Cancel leaves it. */
    @Test
    fun uninstallingAnEditedOneAsks() {
        Shaders.save(app, "lcd", "${InstalledShaders.shaderCode("lcd")}\n// mine")
        show()
        openSheet("lcd")
        tapOnSheet("Uninstall")
        compose.waitForNode(hasText("Uninstall ", substring = true) and hasText("?", substring = true))
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertTrue(Shaders.exists("lcd"))
    }

    /** One the user edited is uninstalled without its photo, which stays for the next install. Undo brings the edited code back. */
    @Test
    fun uninstallingAnEditedOneKeepsItsPhoto() {
        val mine = "${InstalledShaders.shaderCode("lcd")}\n// mine"
        Shaders.save(app, "lcd", mine)
        val photo = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        com.mtwabpin.kolahal.shader.ShaderImages.save(app, "lcd", "photo", photo)
        try {
            val vm = show()
            compose.runOnUiThread { vm.shaderActions.remove("lcd") }
            compose.waitForText("Uninstalled lcd")
            assertFalse(Shaders.exists("lcd"))
            assertTrue(com.mtwabpin.kolahal.shader.ShaderImages.has(app, "lcd", "photo"))
            compose.onNodeWithText("Undo").performClick()
            compose.waitFor("it isn't back") { Shaders.source(app, "lcd") == mine }
        } finally {
            com.mtwabpin.kolahal.shader.ShaderImages.removeAll(app, "lcd")
        }
    }

    /** Uninstall all asks once, with the number, and leaves the one in use, the edited one and the user's own. */
    @Test
    fun uninstallAllLeavesWhatIsInUse() {
        Shaders.save(app, "zz-fine", fine)
        Shaders.save(app, "crt", "${InstalledShaders.shaderCode("crt")}\n// mine")
        config.set(Keys.SCREEN_SHADER, "lcd")
        val going = runBlocking { vms.terminal(app).shaderActions.uninstallable() }
        assertTrue(going.toString(), "rain" in going && going.none { it in listOf("lcd", "crt", "zz-fine") })
        show()
        compose.waitForNode(hasContentDescription("More options") and hasClickAction())
        compose.onNodeWithContentDescription("More options").performClick()
        compose.onNodeWithText("Uninstall all").performClick()
        compose.waitForText("Uninstall ${going.size} shaders?")
        compose.onNode(hasText("Uninstall") and hasClickAction()).performClick()
        compose.waitFor("they are still installed") { Shaders.names.none { it in going } }
        assertTrue(Shaders.names.containsAll(listOf("lcd", "crt", "zz-fine")))
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
    }

    /** With none installed the page says so, and Add shader has Get shaders. */
    @Test
    fun withNoneInstalledItLeadsToGetShaders() {
        Shaders.names.toList().forEach { Shaders.remove(app, it) }
        lists.listed()
        val vm = vms.terminal(app)
        compose.setContent { ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen) }
        compose.waitForText("No shaders yet")
        compose.onNode(listUp).assertDoesNotExist()
        compose.onNodeWithContentDescription("Shader settings").assertExists()
        compose.onNodeWithText("Get shaders").assertDoesNotExist()
        compose.onNodeWithText("Add shader", useUnmergedTree = true).performClick()
        compose.waitForText("Import a file")
        compose.onNode(hasText("Get shaders") and hasClickAction()).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SHADERS }
    }

    /** A shader the live wallpaper or a setting names that isn't installed is named, and leads to Get shaders. */
    @Test
    fun aShaderInUseThatIsntInstalledIsNamed() {
        needsAndroid13()
        config.keep(Keys.SCREEN_SHADER, "lcd")
        java.io.File(app.filesDir, "${Shaders.DIR}/lcd.agsl").delete()
        Shaders.load(app)
        lists.listed()
        val vm = show()
        compose.waitForNode(hasTestTag("shaders-missing"))
        compose.waitForNode(hasText("lcd", substring = true) and hasText("Your settings, widgets or plugins use it", substring = true))
        compose.onNodeWithText("Shaders that aren't installed").performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SHADERS }
    }

    /** A slider changes what is set at once and keeps it, also through a new read; Reset puts it back. */
    @Test
    fun aParameterIsKeptAndReset() {
        needsAndroid13()
        val param = Shaders.params(app, "snowfall").first { it.name == "amount" }
        try {
            show()
            openSheet("snowfall")
            compose.onNodeWithTag("param amount", useUnmergedTree = true).performScrollTo()
                .performSemanticsAction(SemanticsActions.SetProgress) { it(2f) }
            compose.waitFor("not set") { ShaderParams.of("snowfall", param) == 2f }
            // Its value for a screen reader, as the row shows it.
            compose.onNodeWithTag("param amount", useUnmergedTree = true).assert(hasStateDescription("2"))
            compose.runOnIdle { ShaderParams.load(app) }
            assertEquals(2f, ShaderParams.of("snowfall", param))
            tapOnSheet("Reset")
            compose.waitFor("not reset") { ShaderParams.of("snowfall", param) == param.default }
            compose.onNodeWithText("Reset").assertDoesNotExist()
            compose.runOnIdle { ShaderParams.load(app) }
            assertEquals(param.default, ShaderParams.of("snowfall", param))
        } finally {
            ShaderParams.reset(app, "snowfall")
        }
    }

    /**
     * The hearts' eight styles are two rows of four buttons, each row as wide as the other; a tap on one picks it, and
     * Reset puts it back.
     */
    @Test
    fun aChoiceOfEightWordsIsTwoRows() {
        needsAndroid13()
        val param = Shaders.params(app, "hearts").first { it.name == "style" }
        fun bounds(word: String) = compose.onNodeWithTag("param style $word", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        try {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("hearts")
            compose.waitForNode(hasTestTag("shader hearts"))
            openSheet("hearts")
            compose.onNodeWithTag("param style halftone", useUnmergedTree = true).performScrollTo()
            val (upper, lower) = param.choices.map(::bounds).chunked(4)
            assertEquals(listOf(4, 4), listOf(upper.size, lower.size))
            for (row in listOf(upper, lower)) assertEquals(1, row.map { it.top }.distinct().size)
            assertTrue(lower.first().top >= upper.first().bottom)
            assertEquals(upper.first().left, lower.first().left, 1f)
            assertEquals(upper.last().right, lower.last().right, 1f)
            compose.onNodeWithTag("param style neon", useUnmergedTree = true).performClick()
            compose.waitFor("not set") { ShaderParams.of("hearts", param) == 5f }
            tapOnSheet("Reset")
            compose.waitFor("not reset") { ShaderParams.of("hearts", param) == param.default }
        } finally {
            ShaderParams.reset(app, "hearts")
        }
    }

    /** While a parameter follows a value it has no slider; picking Nothing in its Follow menu brings the slider back. */
    @Test
    fun aFollowingParameterHasNoSlider() {
        needsAndroid13()
        val param = Shaders.params(app, "snowfall").first { it.name == "amount" }
        ShaderParams.setFollow(app, "snowfall", param, "battery")
        fun sliders() = compose.onAllNodesWithTag("param amount", useUnmergedTree = true).fetchSemanticsNodes().size
        try {
            show()
            openSheet("snowfall")
            compose.onNodeWithTag("follow amount", useUnmergedTree = true).performScrollTo()
            assertEquals(0, sliders())
            compose.onNodeWithTag("follow amount", useUnmergedTree = true).performClick()
            compose.waitForText("Nothing")
            compose.onNodeWithText("Nothing").performScrollTo().performClick()
            compose.waitFor("no slider") { sliders() == 1 }
            assertNull(ShaderParams.follow("snowfall", param))
        } finally {
            ShaderParams.reset(app, "snowfall")
        }
    }

    /**
     * Seismograph's eight blocks of today are one row, closed at first; a tap shows their own rows and a second one
     * hides them. A screen reader hears whether it is open.
     */
    @Test
    fun aSeriesIsOneRowThatOpens() {
        needsAndroid13()
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("seismograph")
        compose.waitForNode(hasTestTag("shader seismograph"))
        openSheet("seismograph")
        val series = compose.onNodeWithTag("series h1")
        fun rows() = (1..8).count { compose.onAllNodesWithTag("follow h$it", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        fun state() = series.fetchSemanticsNode().config.getOrNull(SemanticsProperties.StateDescription)
        series.performScrollTo()
        assertEquals(0, rows())
        assertEquals("Collapsed", state())
        series.performClick()
        compose.waitFor("the series stays closed") { rows() == 8 }
        assertEquals("Expanded", state())
        series.performScrollTo().performClick()
        compose.waitFor("the series stays open") { rows() == 0 }
    }

    /**
     * In Seismograph's opened series each parameter is one line inside its row: its name, its Follow button and its
     * value side by side. The button is the link icon, which says what it follows to a screen reader.
     */
    @Test
    fun aSeriesParameterIsOneLine() {
        needsAndroid13()
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("seismograph")
        compose.waitForNode(hasTestTag("shader seismograph"))
        openSheet("seismograph")
        compose.onNodeWithTag("series h1").performScrollTo().performClick()
        compose.waitFor("the series stays closed") {
            compose.onAllNodesWithTag("follow h8", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNode(hasTestTag("follow h3") and hasContentDescription("Follows Screen time from 06:00 to 09:00", substring = true))
            .assertExists()
        // How much it gives way to the newest lines is a setting for all shaders, and has no row here.
        compose.onNodeWithTag("follow fade", useUnmergedTree = true).assertDoesNotExist()
        val series = Shaders.params(app, "seismograph").filter { it.name.matches(Regex("h[1-8]")) }
        assertEquals(8, series.size)
        for (param in series) {
            // The eight rows are longer than the sheet: each is brought into view first. A row under the sheet's
            // edge has no bounds on the screen, and one cut by the edge has only a part of them.
            compose.onNodeWithTag("follow ${param.name}").performScrollTo()
            compose.waitForIdle()
            val button = compose.onNodeWithTag("follow ${param.name}", useUnmergedTree = true).fetchSemanticsNode()
            val merged = compose.onNodeWithTag("follow ${param.name}").fetchSemanticsNode()
            assertNull("${param.name}: its button has words", merged.config.getOrNull(SemanticsProperties.Text))
            val name = compose.onNode(hasText(param.title), useUnmergedTree = true).fetchSemanticsNode()
            // The row holds the name and the value, its only other text.
            val row = name.parent!!
            val value = row.children.single { it.id != name.id && it.config.getOrNull(SemanticsProperties.Text) != null }
            val line = row.boundsInRoot
            val parts = listOf(name.boundsInRoot, button.boundsInRoot, value.boundsInRoot)
            for (part in parts) {
                assertTrue("${param.name}: $part isn't on the screen", part.width > 0f && part.height > 0f)
                assertEquals("${param.name}: not on one line", parts[0].center.y, part.center.y, 2f)
                assertTrue("${param.name}: $part is outside its row $line", part.left >= line.left - 1f && part.right <= line.right + 1f)
            }
            assertTrue("${param.name}: its name runs into its button", parts[0].right <= parts[1].left + 1f)
            assertTrue("${param.name}: its button runs into its value", parts[1].right <= parts[2].left + 1f)
        }
    }

    /** The last parameter's bar is as far over the buttons at the panel's foot as they are from the panel's side. */
    @Test
    fun theLastParameterIsClearOfTheButtons() {
        needsAndroid13()
        withUsageAccess("allow") {
            show()
            compose.openSearch("Search shaders", "shader-search").performTextInput("candle")
            compose.waitForNode(hasTestTag("shader candle"))
            openSheet("candle", pulledUp = false)
            compose.onNodeWithTag("follow level").performScrollTo()
            compose.onNodeWithTag("shader-controls").performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 5_000f) }
            compose.waitForIdle()
            fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            val panel = bounds("shader-panel")
            val foot = bounds(SHEET_FOOT_TAG)
            val bar = bounds("value level")
            val side = foot.left - panel.left
            assertEquals("the buttons' side", 16 * app.resources.displayMetrics.density, side, 2f)
            assertTrue("$bar isn't $side over $foot", bar.height > 0f && foot.top - bar.bottom >= side - 2f)
        }
    }

    /** The picture is the whole window, and stays while the panel scrolls to its end. */
    @Test
    fun thePictureIsTheWindow() {
        needsAndroid13()
        show()
        compose.openSearch("Search shaders", "shader-search").performTextInput("seismograph")
        compose.waitForNode(hasTestTag("shader seismograph"))
        openSheet("seismograph")
        fun picture() = compose.onNodeWithTag("shader-preview").fetchSemanticsNode().boundsInRoot
        val before = picture()
        assertEquals(compose.onNodeWithTag("shader-sheet").fetchSemanticsNode().boundsInRoot, before)
        compose.onNode(hasText("From: ", substring = true)).performScrollTo()
        compose.waitForIdle()
        assertEquals(before, picture())
    }

    /**
     * A parameter's value can be typed, with a comma for the decimal point: a hold on its title opens the box, and so does
     * the screen reader action of its slider, which says the title. A value outside its range is not kept.
     */
    @Test
    fun aParameterCanBeTyped() {
        needsAndroid13()
        val param = Shaders.params(app, "snowfall").first { it.name == "amount" }
        try {
            show()
            openSheet("snowfall")
            compose.onNodeWithText(param.title, useUnmergedTree = true).performScrollTo().performTouchInput { longClick() }
            val box = compose.onNodeWithTag("type-value")
            compose.onNodeWithText("0.0 to 2.0").assertExists()

            box.performTextReplacement("2,5")
            box.performImeAction()
            box.assertExists()
            assertEquals(param.default, ShaderParams.of("snowfall", param))

            box.performTextReplacement("1,5")
            box.performImeAction()
            compose.waitFor("not set") { ShaderParams.of("snowfall", param) == 1.5f }
            box.assertDoesNotExist()

            val slider = compose.onNodeWithTag("param amount", useUnmergedTree = true).assert(hasContentDescription(param.title))
            val type = slider.fetchSemanticsNode().config[SemanticsActions.CustomActions].single { it.label == "Type a value" }
            compose.runOnUiThread { type.action() }
            box.assertExists()
        } finally {
            ShaderParams.reset(app, "snowfall")
        }
    }

    /** The sheet's picture is home with that shader, which isn't turned on for it; a swipe shows home with the next one. */
    @Test
    fun thePictureIsHomeWithTheShader() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        Shaders.save(app, "zz-fine2", neighbour)
        config.set(Keys.SCREEN_SHADER, "lcd")
        showPicture()
        openSheet("zz-fine", pulledUp = false)
        compose.waitFor("home isn't shown with it") { pictured == "zz-fine" }
        compose.onNodeWithTag("shader-pager").performTouchInput { swipeLeft() }
        compose.waitFor("home isn't shown with the next one") { pictured == "zz-fine2" }
        compose.onNodeWithTag("shader-panel").assertExists()
        assertEquals("lcd", config[Keys.SCREEN_SHADER])
    }

    /** A tap on the picture hides the panel and Back; another tap or Back brings them back, and Back then closes the sheet. */
    @Test
    fun aTapHidesThePanel() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        show()
        openSheet("zz-fine", pulledUp = false)
        fun panel() = compose.onAllNodesWithTag("shader-panel").fetchSemanticsNodes().isNotEmpty()
        fun tap() = compose.onNodeWithTag("shader-pager").performTouchInput { click(Offset(width * 0.5f, height * 0.3f)) }
        tap()
        compose.waitFor("the panel stays") { !panel() }
        compose.onAllNodes(hasContentDescription("Back") and hasClickAction()).assertCountEquals(0)
        tap()
        compose.waitFor("the panel stays away") { panel() }
        tap()
        compose.waitFor("the panel stays") { !panel() }
        pressBack()
        compose.waitFor("Back doesn't bring the panel back") { panel() }
        compose.onNodeWithTag("shader-sheet").assertExists()
        pressBack()
        compose.waitFor("the sheet stays") { compose.onAllNodesWithTag("shader-sheet").fetchSemanticsNodes().isEmpty() }
    }

    /** At rest the panel has what one changes; pulled up it has the rest, and Back lets it down before it closes the sheet. */
    @Test
    fun thePanelIsPulledUp() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        show()
        openSheet("zz-fine", pulledUp = false)
        fun rest() = compose.onAllNodesWithText("From: you").fetchSemanticsNodes().isNotEmpty()
        assertFalse(rest())
        compose.onNodeWithTag("shader-panel-handle").performTouchInput { swipeUp(startY = centerY, endY = centerY - 300f) }
        compose.waitFor("the rest isn't there") { rest() }
        pressBack()
        compose.waitFor("it stays pulled up") { !rest() }
        compose.onNodeWithTag("shader-sheet").assertExists()
    }

    /** While a finger drags a slider, the picture follows and that slider stays under it; when it lifts, the panel is whole. */
    @Test
    fun aDraggedSliderStaysWhereItIs() {
        needsAndroid13()
        val param = Shaders.params(app, "snowfall").first { it.name == "amount" }
        try {
            show()
            openSheet("snowfall", pulledUp = false)
            val slider = compose.onNodeWithTag("param amount", useUnmergedTree = true).performScrollTo()
            val before = slider.fetchSemanticsNode().boundsInRoot
            slider.performTouchInput { down(center); moveBy(Offset(width * 0.2f, 0f)); advanceEventTime(400) }
            compose.waitForIdle()
            assertEquals(before, slider.fetchSemanticsNode().boundsInRoot)
            slider.performTouchInput { up() }
            compose.waitFor("not set") { ShaderParams.of("snowfall", param) != param.default }
            compose.onNode(hasText("Use") and hasClickAction()).assertIsDisplayed()
        } finally {
            ShaderParams.reset(app, "snowfall")
        }
    }

    /** One that was turned off isn't drawn: home is shown without it, and there is no switch. */
    @Test
    fun oneThatWasTurnedOffIsntDrawn() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        ShaderSafety.get(app).trip(ShaderSafety.id("zz-fine", fine), "the GPU takes 60 ms")
        showPicture()
        openSheet("zz-fine", pulledUp = false)
        compose.waitFor("it is drawn") { pictured == null }
        compose.waitForText("Turned off: the GPU takes 60 ms")
        compose.onNodeWithTag("shader-place HOME").assertDoesNotExist()
    }

    @Test
    fun anInstalledOneHasUninstall() {
        show()
        openSheet("lcd")
        compose.onNodeWithText("From: ${ScriptCatalog.SOURCE}").assertExists()
        compose.onNodeWithText("Remove").assertDoesNotExist()
        compose.onNode(hasContentDescription("Remove") and hasClickAction()).assertDoesNotExist()
        // Its four buttons, as words or as icons that say them; Edit is at the foot.
        for (word in listOf("Check", "Share", "Save to folder", "Uninstall")) {
            compose.onNode((hasText(word) or hasContentDescription(word)) and hasClickAction()).performScrollTo().assertExists()
        }
        assertTrue(inFoot(hasText("Edit") and hasClickAction()))
    }

    /**
     * The words of four buttons don't fit on a phone's line: each is then its icon, which says its word to
     * a screen reader and on a long-press.
     */
    @Test
    fun fourButtonsAreIconsWhereTheirWordsDontFit() {
        Shaders.save(app, "zz-fine", fine)
        show()
        openSheet("zz-fine")
        for (word in listOf("Check", "Share", "Save to folder", "Remove")) {
            compose.onNode(hasContentDescription(word) and hasClickAction()).performScrollTo().assertExists()
        }
        compose.onNodeWithText("Check").assertDoesNotExist()
        compose.onNodeWithText("Remove").assertDoesNotExist()
        // The four share the line's width, as the buttons with words do: the first starts where the last ends, mirrored.
        fun button(word: String) = compose.onNode(hasContentDescription(word) and hasClickAction()).fetchSemanticsNode().boundsInRoot
        val first = button("Check")
        val last = button("Remove")
        val screen = app.resources.displayMetrics.widthPixels.toFloat()
        assertEquals(first.left, screen - last.right, 2f)
        assertTrue("an icon button is ${first.width} px of $screen", first.width > screen * 0.12f)
        assertEquals(first.width, last.width, 2f)
    }

    /** The shader editor's view model while one is open, as its window has it; null once it closed. */
    private var editor by androidx.compose.runtime.mutableStateOf<com.mtwabpin.kolahal.terminal.ShaderEditorViewModel?>(null)

    /**
     * Shows the Shaders screen, or the shader editor while one is open, as home and the editor's window
     * do: home asks for the window ([com.mtwabpin.kolahal.terminal.UiEvent.OpenShaderEditor]), and the
     * window shows the editor on a view model of its own.
     */
    private fun showWithEditor(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent {
            androidx.compose.runtime.LaunchedEffect(vm) {
                vm.events.collect { e ->
                    if (e is com.mtwabpin.kolahal.terminal.UiEvent.OpenShaderEditor) {
                        editor = vms.shaderEditor(app).also { it.open(e.name) }
                    }
                }
            }
            val window = editor
            val opened = window?.opened?.collectAsState()?.value
            val stored = window?.stored?.collectAsState()?.value
            if (window != null && opened != null) KolahalTheme {
                ShaderEditor(
                    name = opened.name,
                    code = opened.code,
                    onSave = window::save,
                    onClose = { saved, check ->
                        window.closed(saved, check)
                        editor = null
                    },
                    stored = stored,
                )
            } else ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen, onEdit = vm::openShaderEditor)
        }
        compose.waitForNode(listUp)
        return vm
    }

    /** The message line of the editor. */
    private fun editorMessage() = runCatching {
        compose.onNodeWithTag("message").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString()
    }.getOrDefault("")

    /**
     * Edit in a shader's sheet opens its code in the editor. Save writes the user's file, which the list reads again,
     * and the message says what the check found; Close comes back to the list.
     */
    @Test
    fun editSavesYourShader() {
        Shaders.save(app, "zz-fine", fine)
        val vm = showWithEditor()
        openSheet("zz-fine")
        tapOnSheet("Edit")
        compose.waitForNode(hasTestTag("editor"))
        compose.onNodeWithText("zz-fine.agsl", substring = true).assertExists()
        val changed = fine.replace("As it was", "Changed in the editor")
        compose.onNodeWithTag("editor").performTextReplacement(changed)
        compose.onNodeWithContentDescription("Save").performClick()
        compose.waitFor("it isn't saved") { Shaders.source(app, "zz-fine") == changed }
        compose.waitFor("no check") { editorMessage().startsWith("Saved · ") }
        if (Shaders.supported) assertEquals("Saved · compiles", editorMessage())
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitFor("the editor stays") { editor == null }
        compose.waitForNode(hasTestTag("shader zz-fine") and hasText("Changed in the editor"))
    }

    /** A shader that doesn't compile is saved all the same, and the editor says why, at its line. */
    @Test
    fun aBrokenEditIsSavedAndSaysWhy() {
        needsAndroid13()
        Shaders.save(app, "zz-fine", fine)
        showWithEditor()
        openSheet("zz-fine")
        tapOnSheet("Edit")
        compose.waitForNode(hasTestTag("editor"))
        compose.onNodeWithTag("editor").performTextReplacement(broken)
        compose.onNodeWithContentDescription("Save").performClick()
        compose.waitFor("it isn't saved") { Shaders.source(app, "zz-fine") == broken }
        compose.waitFor("no check") { editorMessage().startsWith("Saved · ") }
        assertTrue(editorMessage(), editorMessage().startsWith("Saved · can't be used: line 2: "))
    }

    /** `shader edit <name>` opens it in the editor; a name that is no shader says so, and opens nothing. */
    @Test
    fun shaderEditOpensTheEditor() {
        Shaders.save(app, "zz-fine", fine)
        val vm = showWithEditor()
        val commands = CommandRunner(app, vm)
        assertTrue(commands.run("shader edit zz-none").any { "No shader 'zz-none'" in it })
        assertNull(editor)
        commands.run("shader edit zz-fine")
        compose.waitForNode(hasTestTag("editor"))
        assertEquals(fine, editor?.opened?.value?.code)
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitFor("the editor stays") { editor == null }
        assertEquals(fine, Shaders.source(app, "zz-fine"))
    }

    /** Edit on an installed one opens its code. Closing with a change saves it in place, and its row says Edited. */
    @Test
    fun editingAnInstalledOneMarksItEdited() {
        showWithEditor()
        val installed = InstalledShaders.shaderCode("lcd")
        openSheet("lcd")
        tapOnSheet("Edit")
        compose.waitForNode(hasTestTag("editor"))
        // Nothing is saved until there is a change.
        assertEquals(installed, Shaders.source(app, "lcd"))
        compose.onNodeWithTag("editor").performTextReplacement("$installed\n// mine")
        compose.onNodeWithContentDescription("Close").performClick()
        compose.waitFor("it isn't saved") { Shaders.source(app, "lcd") == "$installed\n// mine" }
        // The window closed: the log says so.
        compose.waitFor("the log says so") {
            com.mtwabpin.kolahal.data.LogRepository.get(app).recent(20).any { it.text.startsWith("Saved lcd.agsl") }
        }
        assertTrue(ShaderStore(app).origin("lcd")?.isCode("$installed\n// mine") == false)
    }

    /** One from a list says which, and a newer version there can be installed from its sheet. */
    @Test
    fun oneFromAListHasItsUpdate() {
        val glow = ListedShader("zz-glow", "Glow", "A glow", "ann", "1.0", fine)
        val next = glow.copy(version = "1.1", code = "$fine\n// next")
        lists.installed(glow)
        lists.listed(next)
        val vm = vms.terminal(app)
        compose.runOnUiThread { vm.scriptActions.sharedCode[next.sha] = next.code }
        compose.setContent {
            ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen)
        }
        compose.waitForNode(listUp)
        scrollTo("zz-glow")
        compose.waitForNode(
            hasTestTag("shader zz-glow") and hasText("Update to 1.1")
        )
        openSheet("zz-glow")
        tapOnSheet("Update to 1.1")
        compose.waitFor("it isn't updated") { Shaders.source(app, "zz-glow") == next.code }
        // Undo holds: the daily check doesn't install that version again. By hand it can come again.
        compose.waitForText("Undo")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("it isn't undone") { Shaders.source(app, "zz-glow") == glow.code }
        assertEquals(next.sha, ShaderStore(app).origin("zz-glow")?.undone)
        assertEquals(ScriptCatalog.State.UPDATE_AVAILABLE, lists.store.state(lists.store.cached().first { it.name == "zz-glow" }))
    }

    /** Add shader offers the list of shared ones, a file and the folder; the first opens its screen. */
    @Test
    fun addShaderOpensGetShaders() {
        val vm = show()
        compose.onNodeWithText("Add shader", useUnmergedTree = true).performClick()
        compose.waitForText("Read the plugin folder again")
        compose.onNodeWithText("Import a file").assertExists()
        // Its list is kept, so opening it reads nothing online.
        lists.listed()
        compose.onNode(hasText("Get shaders") and hasClickAction()).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SHADERS }
    }

    /**
     * Start from a template lists the templates by their names and descriptions, each row with a small
     * picture of its template where shaders can be drawn (a box taller than wide, inside the row's one touch
     * target); one becomes a shader of the user's under a free name, with the template's code, and the
     * templates themselves aren't listed.
     */
    @Test
    fun aTemplateBecomesOneOfYours() {
        val before = Shaders.names.toSet()
        try {
            show()
            compose.onNodeWithText("Add shader", useUnmergedTree = true).performClick()
            compose.onNode(hasText("Start from a template") and hasClickAction()).performClick()
            // Two sheets open and six templates are read first: under the coverage run that takes longer than most waits.
            compose.waitForText("Burst", ms = 20_000)
            for (title in listOf("Tint", "Hills", "Sea", "Ripple", "Gauge")) compose.onNodeWithText(title).assertExists()
            for (template in ShaderCatalog.TEMPLATES) {
                val meta = ShaderMeta.parse(Shaders.template(app, template))
                // The row says what it said before the pictures: its name and its description, and nothing more.
                val title = meta.title ?: template
                val said = compose.onNode(hasText(title) and hasClickAction()).fetchSemanticsNode().config
                assertEquals(setOf(title, meta.description.orEmpty()), said[SemanticsProperties.Text].map { it.text }.toSet())
                assertEquals(2, said[SemanticsProperties.Text].size)
                assertNull(said.getOrNull(SemanticsProperties.ContentDescription))
                val previews = compose.onAllNodesWithTag("template-preview $template", useUnmergedTree = true).fetchSemanticsNodes()
                if (!Shaders.supported) assertTrue(previews.isEmpty())
                else {
                    assertEquals(template, 1, previews.size)
                    val size = previews.single().size
                    assertTrue("$template: $size", size.width > 0 && size.height > size.width)
                }
            }
            compose.onNode(hasText("Tint") and hasClickAction()).performClick()
            compose.waitFor("no shader was made from it") { (Shaders.names - before).isNotEmpty() }
            val made = (Shaders.names - before).single()
            assertTrue(made, made == "my-tint" || made.startsWith("my-tint-"))
            assertEquals(Shaders.template(app, "template-tint"), Shaders.source(app, made))
            // The list reads the files again off the main thread: its row comes a moment after the file.
            compose.waitFor("$made isn't listed") { runCatching { scrollTo(made) }.isSuccess }
            row(made).assertExists()
            for (template in ShaderCatalog.TEMPLATES) row(template).assertDoesNotExist()
        } finally {
            (Shaders.names - before).forEach { Shaders.remove(app, it) }
        }
    }

    /**
     * On Android 12 and older the shaders are listed, and the screen says why none can be used. A tap still opens a
     * shader's sheet, which has no Use, and says why.
     */
    @Test
    fun onOldAndroidTheyAreListedOnly() {
        assumeTrue("this phone has shaders", !Shaders.supported)
        show()
        compose.onNodeWithText(Shaders.NEEDS, substring = true).assertExists()
        for (name in ShaderBox.NAMES) row(name).assertExists()
        openSheet("crt")
        compose.onNode(hasText("Use") and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText(Shaders.NEEDS) and hasAnyAncestor(hasTestTag("shader-panel"))).assertExists()
        compose.waitForIdle()
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
    }
}
