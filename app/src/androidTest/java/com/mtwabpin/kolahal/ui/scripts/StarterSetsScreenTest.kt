// LAST_UPDATED: [2026-12-24 Thu 14:18]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.InstalledShaders
import com.mtwabpin.kolahal.LabOn
import com.mtwabpin.kolahal.ListedShader
import com.mtwabpin.kolahal.LogLinesSince
import com.mtwabpin.kolahal.SharedShaderLists
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.SaveRequest
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScriptEdits
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.ui.home.WindowQuestions
import com.mtwabpin.kolahal.ui.onboarding.OnboardingScreen
import com.mtwabpin.kolahal.ui.shaders.ShadersScreen
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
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

/** The starter sets on Get more: their sheet, installing one whole, one that fails, Undo, and what leads to them. Nothing goes online. */
@RunWith(AndroidJUnit4::class)
class StarterSetsScreenTest {
    @get:Rule(order = -2)
    val installedShaders = InstalledShaders(emptyList())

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

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val catalog = ScriptCatalog(app)
    private val config = Config.get(app)

    /** A plugin in the list, with the code its checksum is for. [modules]: its other code files, text by file name. */
    private class Plugin(
        val name: String, val title: String, val code: String, val uses: List<String> = emptyList(), val modules: Map<String, String> = emptyMap(),
    ) {
        val sha: String = shaOf(code)

        /** Each text it is made of, by its checksum, as a download leaves it. */
        val texts: Map<String, String> get() = modules.values.associateBy(::shaOf) + (sha to code)

        private fun shaOf(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

        fun json(): JSONObject = JSONObject().put("name", name).put("lang", "lua").put("path", "scripts/$name/$name.lua")
            .put("title", title).put("desc", "What $title does").put("author", "ann").put("version", "1.0")
            .put("uses", JSONArray(uses)).put("command", true).put("sha256", sha)
            .put("modules", JSONArray(modules.map { (file, text) ->
                JSONObject().put("name", file).put("path", "scripts/$name/modules/$file").put("size", text.toByteArray().size).put("sha256", shaOf(text))
            }))
    }

    private val tide = Plugin("ststide", "Tide times", "-- @command\nlog('high tide at 14:02')\n")
    private val clip = Plugin("stsclip", "Clipboard cleaner", "-- @command\n-- @uses clipboard\n-- @modules words\nlocal s = clipboard.get()\n", listOf("clipboard"), mapOf("words.lua" to "return 1"))
    private val plugins = listOf(tide, clip)
    private val pond = ListedShader(
        "sts-pond", "Pond", "A still pond", "ann", "1.0", "uniform shader content;\nhalf4 main(float2 p) { return content.eval(p); }\n// pond"
    )

    /** One that the list has, but that can't be used: installing it fails, after the plugins. */
    private val broken = pond.copy(code = "half4 main(float2 p) { return half4(0); }")

    @get:Rule
    val lab = LabOn(Lab.Feature.STARTER_SETS)

    @Before
    fun theyAreShaders() = assumeTrue(Shaders.NEEDS, Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)

    @After
    fun tearDown() = plugins.forEach { p ->
        scripts.byName(p.name)?.let { scripts.delete(it.id) }
        catalog.forget(p.name)
    }

    /** The list with one set, of both plugins and [shader], as if read a moment ago. */
    private fun listed(shader: ListedShader = pond) {
        lists.serve(shader)
        val set = JSONObject().put("name", "calm").put("title", "A calm home").put("desc", "Water, near and far")
            .put("shader", shader.name).put("plugins", JSONArray(plugins.map { it.name })).put("lines", JSONArray(listOf("$ ststide", "high tide")))
        catalog.keep(
            ScriptSources.DEFAULT,
            JSONObject().put("format", 1).put("scripts", JSONArray(plugins.map { it.json() })).put("shaders", JSONArray(listOf(shader.json())))
                .put("sets", JSONArray(listOf(set))).toString(),
        )
    }

    /** Get more with that list. The files are here as if downloaded, but for those of the plugins named in [missing]. */
    private fun show(shader: ListedShader = pond, missing: Set<String> = emptySet()): TerminalViewModel {
        listed(shader)
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            val code = vm.scriptActions.sharedCode
            plugins.filter { it.name !in missing }.forEach { code.putAll(it.texts) }
            code[shader.sha] = shader.code
            vm.openScreen(Screen.GET_SCRIPTS)
        }
        compose.setContent {
            GetMoreScreen(vm, SharedKind.PLUGIN)
            WindowQuestions(vm, overHome = false)
        }
        return vm
    }

    private val card = hasText("A calm home") and hasClickAction() and hasAnyAncestor(hasTestTag(SET_SHELF_TAG))
    private fun onSheet(text: String) = hasText(text, substring = true) and hasAnyAncestor(hasTestTag(SET_SHEET_TAG))

    private fun openSheet() {
        compose.waitForNode(card, 15_000)
        compose.onNode(card).performClick()
        compose.waitForNode(onSheet("Water, near and far"))
    }

    private fun agree() {
        val button = hasTestTag(INSTALL_AGREE_TAG) and isEnabled()
        compose.waitForNode(button, 15_000)
        compose.onNode(button).performClick()
    }

    private fun nothingInstalled() {
        for (p in plugins) assertNull(p.name, scripts.byName(p.name))
        assertFalse(Shaders.exists(pond.name))
        assertEquals(ShaderCatalog.OFF, config[Keys.SCREEN_SHADER])
    }

    /** The sheet says what each may do before anything is installed. Installing brings all of it, on; Undo takes all of it back. */
    @Test
    fun aSetInstallsWholeAndUndoTakesItBack() {
        show()
        openSheet()
        compose.waitForNode(onSheet(ScriptAccess.label("clipboard")))
        compose.onNode(onSheet("It uses nothing private.")).assertExists()
        compose.onNode(onSheet("Turned on over home")).assertExists()
        compose.onNode(hasTestTag(INSTALL_AGREE_TAG) and hasText("Allow and install")).assertExists()
        nothingInstalled()

        agree()
        compose.waitForText("Installed A calm home", substring = true)
        for (p in plugins) {
            val s = scripts.byName(p.name)!!
            assertTrue(p.name, s.enabled)
            for (item in p.uses) assertTrue(item, s.grants.allows(item))
        }
        assertEquals(pond.name, config[Keys.SCREEN_SHADER])
        compose.waitFor("nothing of it is left to install, so it isn't offered") { compose.onAllNodes(card).fetchSemanticsNodes().isEmpty() }

        compose.onNodeWithText("Undo").performClick()
        compose.waitForText("Removed A calm home", substring = true)
        nothingInstalled()
        compose.waitForNode(card)
    }

    /** A screen reader hears a set as a button, and jumps to the title of its sheet and to each plugin on it. */
    @Test
    fun aScreenReaderFindsItsWay() {
        show()
        compose.waitForNode(card and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button), 15_000)
        openSheet()
        for (title in listOf("A calm home") + plugins.map { it.title }) compose.onNode(onSheet(title) and isHeading()).assertExists()
    }

    /** What is there already stays, and so does the shader that is in use. Undo leaves both, and what was changed since. */
    @Test
    fun whatIsThereStays() {
        val own = "-- @command\nlog('mine')\n"
        scripts.create(tide.name, ScriptLang.LUA, own, enabled = false)
        Shaders.save(app, "sts-mine", pond.code)
        try {
            assertNull(Shaders.use(app, "sts-mine"))
            show()
            openSheet()
            compose.waitForNode(onSheet("Not installed: its name is taken"))
            compose.onNode(onSheet("Not turned on, as sts-mine is in use")).assertExists()
            agree()
            compose.waitForText("Installed A calm home", substring = true)
            assertEquals(own, scripts.byName(tide.name)!!.code)
            assertTrue(Shaders.exists(pond.name))
            assertEquals("sts-mine", config[Keys.SCREEN_SHADER])

            scripts.saveCode(scripts.byName(clip.name)!!.id, clip.code + "-- mine\n")
            compose.onNodeWithText("Undo").performClick()
            compose.waitForText("You changed ${clip.name}, so it stays", substring = true)
            assertEquals(own, scripts.byName(tide.name)!!.code)
            assertFalse(Shaders.exists(pond.name))
            assertEquals("sts-mine", config[Keys.SCREEN_SHADER])
        } finally {
            Shaders.remove(app, "sts-mine")
        }
    }

    /** A plugin's modules come with it. One changed since is a change to the plugin, so Undo leaves it. */
    @Test
    fun aModuleYouChangedStays() {
        show()
        openSheet()
        agree()
        compose.waitForText("Installed A calm home", substring = true)
        assertEquals(mapOf("words" to "return 1"), scripts.byName(clip.name)!!.modules)

        ScriptEdits(app).saveModule(scripts.byName(clip.name)!!.id, "words", SaveRequest("return 2", "return 1"))
        compose.onNodeWithText("Undo").performClick()
        compose.waitForText("You changed ${clip.name}, so it stays", substring = true)
        assertEquals(mapOf("words" to "return 2"), scripts.byName(clip.name)!!.modules)
        assertNull(scripts.byName(tide.name))
    }

    /** The shader can't be used, which shows only as it is installed: the plugins put in before it are gone again. */
    @Test
    fun oneThatFailsHalfwayLeavesNothing() {
        show(broken)
        openSheet()
        agree()
        compose.waitForText("Nothing of A calm home was installed", substring = true)
        nothingInstalled()
        compose.waitForNode(card)
    }

    /** With a file that can't be downloaded, the sheet says so, and nothing can be installed. */
    @Test
    fun oneThatCantBeDownloadedCantBeInstalled() {
        show(missing = setOf(clip.name))
        openSheet()
        compose.waitForNode(onSheet("Can't download it"))
        compose.onNode(hasTestTag(INSTALL_AGREE_TAG)).assertIsNotEnabled()
        nothingInstalled()
    }

    /** With Lab off Get more has its list alone, and nothing leads to a set. */
    @Test
    fun withoutLabThereAreNone() {
        config.set(Keys.LAB_ON, "off")
        val vm = show()
        compose.waitForText(tide.title)
        compose.onNodeWithTag(SET_SHELF_TAG).assertDoesNotExist()
        assertFalse(runBlocking { vm.setActions.leadsToSets() })
    }

    /** The sets are over the whole list, of plugins and of shaders. A search looks for one thing, and hides them. */
    @Test
    fun aSearchHidesThem() {
        show()
        compose.waitForNode(card, 15_000)
        compose.onNode(hasText("Shaders · 1") and hasClickAction()).performClick()
        compose.waitForNode(hasText("Shaders · 1") and isSelected())
        compose.onNode(card).assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("pond")
        compose.waitFor("the sets still show") { compose.onAllNodes(card).fetchSemanticsNodes().isEmpty() }
    }

    /** The row that leads to the sets, in an empty tab. */
    private val row = hasText(STARTER_SETS) and hasClickAction()

    /** With nothing installed, both tabs lead to them. Once a plugin is there, neither does. */
    @Test
    fun theEmptyTabsLeadToThem() {
        assumeTrue("the phone has plugins of its own", scripts.all().isEmpty())
        listed()
        val vm = vms.terminal(app)
        var tab by mutableStateOf(Screen.SCRIPTS)
        compose.setContent {
            if (tab == Screen.SCRIPTS) ScriptsScreen(vm)
            else ShadersScreen(vm.shaderActions, vm.notice, vm::openScreen, vm::closeScreen, leadsToSets = vm.setActions::leadsToSets)
        }
        compose.waitForNode(row, 15_000)
        compose.onNode(row).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SCRIPTS }

        compose.runOnUiThread { tab = Screen.SHADERS }
        compose.waitForText("No shaders installed")
        compose.waitForNode(row)
        compose.onNode(row).performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SHADERS }

        scripts.create(tide.name, ScriptLang.LUA, tide.code, enabled = false)
        assertFalse(runBlocking { vm.setActions.leadsToSets() })
    }

    /** So does the last page of the tour. */
    @Test
    fun theToursEndLeadsToThem() {
        assumeTrue("the phone has plugins of its own", scripts.all().isEmpty())
        listed()
        lateinit var vm: TerminalViewModel
        compose.runOnUiThread {
            vm = vms.terminal(app)
            vm.openScreen(Screen.ONBOARDING)
        }
        compose.setContent { KolahalTheme { OnboardingScreen(vm) } }
        repeat(8) {
            compose.onNodeWithTag("tour-next").performClick()
            compose.waitForIdle()
        }
        compose.waitForNode(hasTestTag("tour-sets"))
        compose.onNodeWithTag("tour-sets").performScrollTo().performClick()
        compose.waitUntil(5_000) { vm.screen.value == Screen.GET_SCRIPTS }
    }

    /** With a list that has no sets, nothing leads to them. */
    @Test
    fun aListWithoutSetsLeadsNowhere() {
        assumeTrue("the phone has plugins of its own", scripts.all().isEmpty())
        lists.listed(pond)
        val vm = vms.terminal(app)
        assertFalse(runBlocking { vm.setActions.leadsToSets() })
        listed()
        assertTrue(runBlocking { vm.setActions.leadsToSets() })
    }
}
