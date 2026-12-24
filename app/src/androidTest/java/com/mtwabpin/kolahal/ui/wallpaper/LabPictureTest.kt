// LAST_UPDATED: [2026-12-24 Thu 21:41]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.wallpaper

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorSpace
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.openSearch
import com.mtwabpin.kolahal.productivity.TodoStore
import com.mtwabpin.kolahal.shader.ShaderMeta
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.ShaderStill
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.shader.WallpaperChoice
import com.mtwabpin.kolahal.terminal.PictureRequest
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.settings.ABOUT_PAGE
import com.mtwabpin.kolahal.ui.settings.LAB_INTRO
import com.mtwabpin.kolahal.ui.settings.LAB_NOTE_MS
import com.mtwabpin.kolahal.ui.settings.LabTaps
import com.mtwabpin.kolahal.ui.settings.SettingsOverHome
import com.mtwabpin.kolahal.ui.shaders.ShadersScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Palettes
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import java.time.LocalDate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Lab ([com.mtwabpin.kolahal.data.Lab]) and its first feature, a picture from a shader: 8 taps on the version turn
 * it on, a scene's sheet then has Make a picture (a one-off has none), and saving writes a picture to the gallery
 * that Undo deletes.
 */
@RunWith(AndroidJUnit4::class)
class LabPictureTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders()

    @get:Rule
    val vms = TestViewModels()

    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)

    /** The pictures of Pond this test may have saved, by their file names. */
    private fun saved(): Int = app.contentResolver.query(
        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        arrayOf(MediaStore.Images.Media._ID),
        "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?",
        arrayOf("kolahal-pond-%"),
        null,
    )?.use { it.count } ?: 0

    private var before = 0

    @Before
    fun setUp() {
        ShaderSafety.get(app).turnedOn()
        before = saved()
    }

    @After
    fun tearDown() {
        // A picture a failed test left behind: only those of this test's names, newer than it.
        if (saved() > before) app.contentResolver.delete(
            MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
            "${MediaStore.Images.Media.DISPLAY_NAME} LIKE ? AND ${MediaStore.Images.Media.DATE_ADDED} >= ?",
            arrayOf("kolahal-pond-%", (System.currentTimeMillis() / 1000 - 600).toString()),
        )
    }

    private fun needsAndroid13() = assumeTrue("shaders need Android 13", Shaders.supported)

    private fun settings(page: String?): TerminalViewModel {
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.settingsCategory.value = page
        }
        compose.setContent {
            KolahalTheme {
                Box(Modifier.size(360.dp, 700.dp).consumeWindowInsets(WindowInsets.safeDrawing)) { SettingsOverHome(vm) }
            }
        }
        return vm
    }

    private fun shaders(): TerminalViewModel {
        val vm = vms.terminal(app)
        compose.setContent { ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen) }
        // The filters: there once the shaders are read.
        compose.waitForNode(hasTestTag("shader-filter DARK"))
        return vm
    }

    /** Opens the sheet of shader [name] with a tap on its row: not a touch, as the row can be under the Add button. */
    private fun openSheet(name: String) {
        compose.openSearch("Search shaders", "shader-search").performTextInput(name)
        compose.waitForNode(hasTestTag("shader $name"))
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(hasTestTag("shader $name"))
        compose.onNodeWithTag("shader $name").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasTestTag("shader-panel-handle"))
        // Make a picture is in the rest of the panel.
        compose.onNodeWithTag("shader-panel-handle").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasText("From: ", substring = true))
    }

    /**
     * Scrolls the list on until [row] is above the navigation bar at the bottom: a scroll to a row stops
     * once it is in the list, which runs on under the bar, where a tap lands on the bar.
     */
    private fun aboveTheBar(row: SemanticsNodeInteraction): SemanticsNodeInteraction {
        val barTop = compose.onNodeWithTag("feature-tabs").fetchSemanticsNode().boundsInRoot.top
        val over = row.fetchSemanticsNode().boundsInRoot.bottom - barTop
        if (over > 0f) compose.onNode(hasScrollToKeyAction())
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, over) }
        compose.waitForIdle()
        return row
    }

    private fun pictureRows() =compose.onAllNodesWithTag("make-picture").fetchSemanticsNodes().size

    /**
     * 8 taps on Version turn Lab on, and the row says so as they go; Settings then has a Lab page, last. Every tap
     * reaches the row: the countdown is in the row, where a snackbar over the bottom of the page took the 6th to 8th.
     */
    @Test
    fun eightTapsTurnLabOnAndTheCategoryAppears() {
        assertFalse(config[Keys.LAB_ON])
        val vm = settings(ABOUT_PAGE)
        // The last row of About: below the frame until the page is scrolled to it.
        val version = compose.onNodeWithText("Version").performScrollTo()
        // What a tap says of Lab (LabTapsTest has its words) shows in the row itself, for a while: the clock is held
        // to read it. Each tap lands on the row, though the message shows.
        compose.mainClock.autoAdvance = false
        try {
            repeat(7) { version.performClick() }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText(LabTaps.more(1)).assertExists()
            assertFalse(config[Keys.LAB_ON])
            version.performClick()
            compose.waitFor("Lab isn't on") { config[Keys.LAB_ON] }
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText(LabTaps.TURNED_ON).assertExists()
            version.performClick()
            compose.mainClock.advanceTimeByFrame()
            compose.onNodeWithText(LabTaps.ALREADY_ON).assertExists()
            assertTrue(config[Keys.LAB_ON])
            // Then the version again.
            compose.mainClock.advanceTimeBy(LAB_NOTE_MS + 100)
            compose.onNodeWithText("tap to copy", substring = true).assertExists()
            compose.onNodeWithText(LabTaps.ALREADY_ON).assertDoesNotExist()
        } finally {
            compose.mainClock.autoAdvance = true
        }
        compose.runOnUiThread { vm.settingsCategory.value = null }
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("categories")
        aboveTheBar(compose.onNodeWithText("Lab").performScrollTo()).performClick()
        compose.waitForText(LAB_INTRO)
        compose.waitForIdle()
        // The feature rows are under Lab's switches: below the frame on a small screen.
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("lab-features")
        compose.waitForText("Make a picture from a shader")
        // Off again: the page closes and Lab is hidden.
        compose.runOnUiThread { config.set(Keys.LAB_ON, "off") }
        compose.waitFor("the Lab page stays") { compose.onAllNodesWithText("Make a picture from a shader").fetchSemanticsNodes().isEmpty() }
        compose.onNode(hasScrollToKeyAction()).performScrollToKey("categories")
        assertTrue(compose.onAllNodesWithText("Lab").fetchSemanticsNodes().isEmpty())
    }

    /** With Lab on, Make a picture in a scene's sheet opens the composer for it. */
    @Test
    fun theComposerOpensFromAScenesSheet() {
        needsAndroid13()
        config.set(Keys.LAB_ON, "on")
        val vm = shaders()
        openSheet("dunes")
        compose.onNodeWithTag("make-picture").performScrollTo().performClick()
        compose.waitFor("the composer isn't open") { vm.screen.value == Screen.PICTURE }
        assertEquals("dunes", PictureRequest.shader.value)
    }

    /** A one-off has no Make a picture, nor one that works on text; with Lab off a scene has none either. */
    @Test
    fun aOneOffHasNoRow() {
        needsAndroid13()
        config.set(Keys.LAB_ON, "on")
        shaders()
        openSheet("hearts")
        assertEquals(0, pictureRows())
    }

    @Test
    fun withLabOffASceneHasNoRow() {
        needsAndroid13()
        shaders()
        openSheet("dunes")
        assertEquals(0, pictureRows())
    }

    /**
     * The composer, open for the scene [name], in the whole window or in one of [window]. [tester]: for a test that has the
     * page's state saved and given back.
     */
    private fun composer(name: String, window: DpSize? = null, tester: StateRestorationTester? = null) {
        config.set(Keys.LAB_ON, "on")
        PictureRequest.ask(name)
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            // As the pages' window: the picture is under Android's bars, so the window has the screen's shape.
            compose.activity.enableEdgeToEdge()
        }
        val page = @Composable {
            KolahalTheme {
                if (window == null) PictureScreen(vm)
                else Box(Modifier.size(window).consumeWindowInsets(WindowInsets.safeDrawing)) { PictureScreen(vm) }
            }
        }
        if (tester != null) tester.setContent(page) else compose.setContent(page)
        compose.waitForNode(hasTestTag("picture-preview"), ms = 10_000)
        compose.waitForNode(hasTestTag("picture-controls"))
    }

    private fun count(tag: String) = compose.onAllNodesWithTag(tag).fetchSemanticsNodes().size

    private fun bounds(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** Makes the parameter [param] follow the value called [label], in its Follow menu. Not with touches: a row can be under the panel's edge. */
    private fun follow(param: String, label: String) {
        compose.onNodeWithTag("follow $param").performSemanticsAction(SemanticsActions.OnClick)
        val row = hasText("$label ·", substring = true) and hasClickAction()
        compose.waitForNode(row, ms = 10_000)
        compose.onNode(row).performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForIdle()
    }

    /** The part of the picture that nothing is over: between Back and the panel. */
    private fun preview(): Bitmap {
        val whole = compose.onNodeWithTag("picture-preview").captureToImage().asAndroidBitmap()
        val top = bounds("picture-back").bottom.toInt() + 8
        return Bitmap.createBitmap(whole, 0, top, whole.width, bounds("picture-panel").top.toInt() - 8 - top)
    }

    /** A tap on the picture, clear of what is over it. */
    private fun tapThePicture() = compose.onNodeWithTag("picture-preview").performTouchInput { click(percentOffset(0.5f, 0.3f)) }

    /** The color of Save to gallery over its words, or of the picture where the panel is away. */
    private fun saveButton(): Int = compose.onNodeWithTag("picture-save").captureToImage().asAndroidBitmap().let { it.getPixel(it.width / 2, 8) }

    /** While a finger drags a slider the rest goes and that slider stays where it is; when it lifts, the rest is back. */
    @Test
    fun thePanelStepsAsideWhileASliderIsDragged() {
        needsAndroid13()
        composer("pond")
        compose.onNodeWithTag("picture-hour").performScrollTo()
        compose.waitForIdle()
        val button = saveButton()
        val slider = bounds("picture-hour")
        compose.onNodeWithTag("picture-hour").performTouchInput {
            down(center)
            repeat(5) { moveBy(Offset(width / 20f, 0f)) }
        }
        compose.waitFor("the panel stays") { saveButton() != button }
        assertEquals(slider, bounds("picture-hour"))
        compose.onNodeWithTag("picture-hour").performTouchInput { up() }
        compose.waitFor("the panel stays away") { saveButton() == button }
        assertEquals(slider, bounds("picture-hour"))
    }

    /** A tap on the picture hides everything over it. Another brings it back, and so does Back, which leaves only after that. */
    @Test
    fun aTapHidesTheControlsAndATapOrBackBringsThemBack() {
        needsAndroid13()
        composer("pond")
        fun shown() = count("picture-panel") + count("picture-back") + count("picture-share")
        for (back in listOf(false, true)) {
            compose.waitFor("the controls aren't there") { shown() == 3 }
            tapThePicture()
            compose.waitFor("the controls stay") { shown() == 0 }
            if (back) compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } else tapThePicture()
        }
        compose.waitFor("Back didn't bring them back") { shown() == 3 }
    }

    /** What was picked is there after Android stopped Kolahal: the look, the size, the arrangement, the hour and a parameter. */
    @Test
    fun theChoicesAreKept() {
        needsAndroid13()
        val tester = StateRestorationTester(compose)
        composer("pond", tester = tester)
        compose.onNodeWithTag("picture-look light").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("picture-size 2k").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("picture-shuffle").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("picture-hour").performSemanticsAction(SemanticsActions.SetProgress) { it(6 * 60f) }
        val param = ShaderMeta.parse(Shaders.source(app, "pond")!!).ownParams.first { it.choices.isEmpty() && it.follow == null }
        compose.onNodeWithTag("param ${param.name}").performSemanticsAction(SemanticsActions.SetProgress) { it(param.max) }
        compose.waitForIdle()
        fun arrangement() = compose.onNodeWithText("Arrangement ", substring = true).fetchSemanticsNode().config[SemanticsProperties.Text]
        val picked = arrangement()
        tester.emulateSavedInstanceStateRestore()
        compose.waitForNode(hasTestTag("picture-controls"), ms = 10_000)
        compose.onNodeWithTag("picture-look light").assertIsOn()
        compose.onNodeWithTag("picture-size 2k").assertIsOn()
        assertEquals(picked, arrangement())
        compose.onNodeWithTag("picture-hour").assert(hasStateDescription("06:00"))
        compose.onNodeWithTag("param ${param.name}").assert(hasStateDescription(param.text(param.max)))
    }

    /** In split screen the whole picture is beside the controls, in the screen's shape, and nothing is over it but Back and Share. */
    @Test
    fun inASplitScreenThePictureIsBesideTheControls() {
        needsAndroid13()
        composer("pond", window = DpSize(360.dp, 400.dp))
        val screen = compose.activity.windowManager.maximumWindowMetrics.bounds
        val picture = bounds("picture-preview")
        assertEquals(screen.width().toFloat() / screen.height(), picture.width / picture.height, 0.02f)
        assertTrue("the controls are over it", bounds("picture-panel").left >= picture.right)
        assertTrue("the buttons are over it", bounds("picture-save").top >= picture.bottom)
    }

    /** The sizes are in one row, also where the text is large. */
    @Test
    fun theSizesAreInOneRow() {
        needsAndroid13()
        composer("pond")
        val rows = compose.onAllNodes(SemanticsMatcher("a size") { it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().startsWith("picture-size ") })
            .fetchSemanticsNodes().map { it.positionInRoot.y to it.size.height }.toSet()
        assertEquals("$rows", 1, rows.size)
    }

    /** Waits for a parameter's row that has exactly [value]. */
    private fun waitForValue(value: String) = compose.waitFor("no row has $value") {
        compose.onAllNodesWithText(value, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
    }

    /** A parameter that follows the time of day only here: Time of day comes, and moves its row's value and the picture. */
    @Test
    fun theTimeOfDayMovesTheRowAndThePicture() {
        needsAndroid13()
        composer("snowfall")
        follow("amount", "Time of day")
        fun hour(hour: Int) {
            compose.onNodeWithTag("picture-hour").performSemanticsAction(SemanticsActions.SetProgress) { it(hour * 60f) }
        }
        // The amount is 0 to 2: a quarter of the day is a quarter of that.
        hour(6)
        waitForValue("0.5")
        val morning = preview()
        hour(18)
        waitForValue("1.5")
        // Snowfall doesn't read the hour itself, so only the parameter can have changed it.
        compose.waitFor("the picture is the same") { !preview().sameAs(morning) }
    }

    /** The open to-dos, followed by nothing in use: the picture reads them itself, and nothing else is told. */
    @Test
    fun aValueOnlyThePictureFollowsIsRead() {
        needsAndroid13()
        val todos = TodoStore.get(app)
        val added = ArrayList<Long>()
        val use = ShaderValues.use()
        try {
            while (todos.openCount() < 2) added += todos.add("Picture test")
            ShaderValues.setUse(emptyMap())
            composer("snowfall")
            val before = preview()
            follow("amount", "Open to-dos")
            // The count itself, in the parameter's range of 0 to 2. It is 1 on its own.
            waitForValue("2")
            compose.waitFor("the picture is the same") { !preview().sameAs(before) }
            assertFalse("home follows it too", ShaderValues.TODOS in ShaderValues.given.value)
        } finally {
            added.forEach { todos.remove(it) }
            ShaderValues.setUse(use)
        }
    }

    /** Reset is beside the arrangement only while it isn't the scene's own, and brings that back. */
    @Test
    fun resetBringsBackTheScenesArrangement() {
        needsAndroid13()
        composer("pond")
        compose.waitForText("The scene's own arrangement")
        assertEquals(0, count("picture-seed-reset"))
        compose.onNodeWithTag("picture-shuffle").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForNode(hasTestTag("picture-seed-reset"))
        compose.onNodeWithTag("picture-seed-reset").performSemanticsAction(SemanticsActions.OnClick)
        compose.waitForText("The scene's own arrangement")
        compose.waitFor("Reset stays") { count("picture-seed-reset") == 0 }
    }

    /** An hour, a look and maybe a photo to draw a scene with ([everySceneFollowsItsOptions]), [later] seconds after its first moment. */
    private class State(val hour: Int, val dark: Boolean, val photo: Bitmap? = null, val minute: Int = 0, val later: Float = 0f)

    /**
     * Every shared scene that suits a wallpaper compiles as a picture and shows something at its first moment, and each
     * option the page has for it changes the picture. A parameter may do nothing in one state, as stars do by day or a
     * photo's fade without a photo: it has to in one of four. In the last a flock of birds is crossing Mountains and Pond,
     * and the caravan of Dunes is on its way, which starts anew each hour. All that change nothing are named at once.
     */
    @Test
    fun everySceneFollowsItsOptions() {
        needsAndroid13()
        val photo = Bitmap.createBitmap(90, 120, Bitmap.Config.ARGB_8888)
        for (y in 0 until photo.height) for (x in 0 until photo.width) photo.setPixel(x, y, Color.rgb(x * 2, y * 2, if ((x / 15 + y / 15) % 2 == 0) 200 else 40))
        val states = listOf(State(23, dark = true), State(11, dark = false), State(11, dark = true, photo), State(11, dark = false, minute = 20, later = 18f))
        val colors = listOf(true, false).associateWith { WallpaperWriter.colors(Palettes.named("rose-pine", it)) }
        val names = InstrumentationRegistry.getInstrumentation().context.assets.list("shaders").orEmpty()
            .filter { it.endsWith(".agsl") }.map { it.removeSuffix(".agsl") }.sorted()
        val faults = ArrayList<String>()
        var scenes = 0
        for (name in names) {
            val code = InstalledShaders.shaderCode(name)
            val meta = ShaderMeta.parse(code)
            if (!WallpaperChoice.suits(meta)) continue
            scenes++
            val compiled = PictureShader.compile(code)
            val shader = compiled.getOrNull()
            if (shader == null) {
                faults += "$name doesn't compile: ${compiled.exceptionOrNull()?.message}"
                continue
            }
            val defaults = meta.params.map { it.default }
            // A small picture of a usual screen.
            fun look(state: State) = PictureLook(
                colors.getValue(state.dark), state.dark, defaults, PictureMath.startTime(meta) + state.later,
                PictureMath.date(LocalDate.of(2026, 12, 23), state.hour * 60 + state.minute),
                0f, 1080, 25f, 52f, photo = state.photo, screenH = 2400,
            )
            fun drawn(look: PictureLook): Bitmap {
                val result = PictureRender.draw(shader, look, 270, 600)
                assertTrue("$name: ${(result as? PictureResult.Failed)?.why ?: result}", result is PictureResult.Drawn)
                return (result as PictureResult.Drawn).bitmap
            }
            fun same(a: PictureLook, b: PictureLook): Boolean {
                val first = drawn(a)
                val second = drawn(b)
                return first.sameAs(second).also {
                    first.recycle()
                    second.recycle()
                }
            }
            // The option [what] does nothing in any of the states, from what [a] makes of the look to what [b] does.
            fun check(what: String, a: (PictureLook) -> PictureLook, b: (PictureLook) -> PictureLook) {
                if (states.all { state -> look(state).let { same(a(it), b(it)) } }) faults += "$name: $what changes nothing"
            }
            // One that only a touch moves, such as Ink drop, is the plain page until then.
            if (!ShaderStill.needsTouch(meta)) {
                val first = drawn(look(states[0]))
                val pixels = IntArray(first.width * first.height)
                first.getPixels(pixels, 0, first.width, 0, 0, first.width, first.height)
                first.recycle()
                if (pixels.all { it == pixels[0] }) faults += "$name: one flat color"
            }
            meta.params.forEachIndexed { i, p ->
                fun with(value: Float): (PictureLook) -> PictureLook = { l -> l.copy(params = defaults.toMutableList().also { it[i] = value }) }
                if (!p.isFade) check(p.name, with(p.min), with(p.max))
            }
            check("Look", { it.copy(dark = true, colors = colors.getValue(true)) }, { it.copy(dark = false, colors = colors.getValue(false)) })
            if (PictureMath.hasFrame(meta)) check("Frame", { it }, { it.copy(time = it.time + ShaderStill.STEP) })
            if (PictureMath.hasHour(meta, emptyList())) {
                // Other minutes too: a scene can follow the minute of the hour alone, as Cell division does.
                fun at(minute: Int) = PictureMath.date(LocalDate.of(2026, 12, 23), minute)
                check("Time of day", { it.copy(date = at(7 * 60)) }, { it.copy(date = at(20 * 60 + 25)) })
            }
            if (PictureMath.hasSeed(meta)) check("Arrangement", { it }, { it.copy(seed = 17f) })
        }
        assertTrue("only $scenes scenes", scenes > 30)
        assertEquals("", faults.joinToString("\n"))
    }

    /** The composer of Pond shows its controls; Save to gallery writes a picture, and Undo deletes it. */
    @Test
    fun savingWritesAPictureAndUndoRemovesIt() {
        needsAndroid13()
        composer("pond")
        // Pond has parameters: one heading over them, the rows' own, with Reset beside it.
        assertEquals(1, compose.onAllNodesWithText("Parameters").fetchSemanticsNodes().size)
        // Pond moves, follows the hour and declares seed.
        for (tag in listOf("picture-frame", "picture-hour", "picture-shuffle", "picture-size screen")) compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("picture-save").performClick()
        compose.waitForText("Saved to Pictures/Kolahal", ms = 20_000)
        assertEquals(before + 1, saved())
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("Undo left the picture") { saved() == before }
        compose.waitForText("Picture deleted")
    }

    /** A frame drawn at full size off the screen: as large as asked, in sRGB; one larger than the GPU draws is refused. */
    @Test
    fun aPictureIsDrawnAtFullSize() {
        needsAndroid13()
        val code = Shaders.source(app, "pond")!!
        val meta = ShaderMeta.parse(code)
        val look = PictureLook(
            colors = WallpaperWriter.colors(com.mtwabpin.kolahal.ui.theme.Palettes.named("rose-pine", true)), dark = true,
            params = meta.params.map { it.default }, time = 41.5f, date = null, seed = 0f, screenW = 540, cellW = 10f, cellH = 21f,
        )
        val drawn = PictureRender.draw(code, look, 1080, 2400)
        assertTrue(drawn.toString(), drawn is PictureResult.Drawn)
        val bitmap = (drawn as PictureResult.Drawn).bitmap
        try {
            assertEquals(1080, bitmap.width)
            assertEquals(2400, bitmap.height)
            assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
            assertEquals(ColorSpace.get(ColorSpace.Named.SRGB), bitmap.colorSpace)
        } finally {
            bitmap.recycle()
        }
        val max = PictureRender.maxSide()
        if (max != null) assertEquals(PictureResult.TooLarge, PictureRender.draw(code, look, 100, max + 1))
        // Both scenes with seed compile here and draw at each size; how long each took is in the log.
        for (name in listOf("pond", "dunes")) for ((w, h) in listOf(1080 to 2400, 1440 to 3200, 2160 to 4800)) {
            val source = Shaders.source(app, name)!!
            val start = android.os.SystemClock.elapsedRealtime()
            val result = PictureRender.draw(source, look.copy(params = ShaderMeta.parse(source).params.map { it.default }, seed = 7f), w, h)
            android.util.Log.i("LabPictureTest", "$name ${w}x$h: $result in ${android.os.SystemClock.elapsedRealtime() - start} ms, GPU max side $max")
            assertTrue("$name $w x $h: $result", result is PictureResult.Drawn)
            (result as PictureResult.Drawn).bitmap.recycle()
        }
    }
}
