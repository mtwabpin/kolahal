// LAST_UPDATED: [2026-12-22 Tue 22:25]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.reference

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.CommandRunner
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.TerminalUiStub
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A log example's view draws its lines in either home style: GUI or TTY, one tap apart. It starts
 * on home's style, a tap changes only the reference, and the choice holds from example to example.
 * Widget examples have no such choice. Also the reference's Material Symbols, and `api`, which opens
 * the reference over home.
 */
@RunWith(AndroidJUnit4::class)
class ReferenceStyleTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    private val config =
        Config.get(InstrumentationRegistry.getInstrumentation().targetContext)

    private val page: @Composable () -> Unit = {
        KolahalTheme {
            ReferencePage(
                ScriptLang.LUA,
                onBack = {},
                onPick = {},
                onDirective = {},
                onIcon = {},
                onExample = {},
            )
        }
    }

    /** The reference page, in home's [style]. With [restoration], it can be torn down and restored as after a rotation. */
    private fun show(style: String, restoration: StateRestorationTester? = null) {
        config.set(Keys.HOME_STYLE, style)
        if (restoration != null) restoration.setContent(page) else compose.setContent(page)
    }

    private fun tab(label: String) = compose.onNodeWithTag("tab $label").performScrollTo().performClick()

    /** Opens the Log lines tab and [name]'s view. */
    private fun openLog(name: String) {
        tab("Log lines")
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("log-row $name"))
        compose.onNodeWithTag("log-row $name").performClick()
        compose.onNodeWithTag("log-view $name").assertExists()
    }

    private fun back() = compose.onNodeWithContentDescription("Back").performClick()

    /** [text] as a text node in the example's view: the GUI draws its words as text, the grid draws them itself. */
    private fun inPreview(text: String) = compose.onNode(
        hasText(text) and hasAnyAncestor(hasTestTag("example-preview")),
        useUnmergedTree = true
    )

    /** The lines on the grid, in the example's view. */
    private fun gridInPreview() = compose.onNode(
        hasTestTag("tty-lines") and hasAnyAncestor(hasTestTag("example-preview")),
        useUnmergedTree = true
    )

    /** The node reads [text] (TalkBack, and tests, find it by its words). */
    private fun reads(text: String) = SemanticsMatcher("reads “$text”") { node ->
        node.config.getOrElse(SemanticsProperties.ContentDescription) { emptyList() }
            .any { it.contains(text) }
    }

    private val title = StyledText.plain(ReferenceExamples.logs.single { it.name == "buttons" }.lines.first().text)

    /** A log example has the choice, a widget example doesn't; it starts on gui when home is gui. */
    @Test
    fun aLogExampleHasTheChoiceAndAWidgetExampleDoesnt() {
        show("gui")
        openLog("buttons")
        compose.onNodeWithTag("style buttons GUI").assertIsOn()
        compose.onNodeWithTag("style buttons TTY").assertIsOff()
        inPreview("Snooze 30 min").assertExists()
        gridInPreview().assertDoesNotExist()
        back()
        tab("Widgets")
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("widget-row buttons"))
        compose.onNodeWithTag("widget-row buttons").performClick()
        compose.onNodeWithTag("widget-view buttons").assertExists()
        compose.onNodeWithTag("style buttons GUI").assertDoesNotExist()
        compose.onNodeWithTag("style buttons TTY").assertDoesNotExist()
    }

    /** Under its code, a widget's page lists its kind's fields, then those every kind takes. */
    @Test
    fun aWidgetsPageListsItsFields() {
        show("gui")
        tab("Widgets")
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("widget-row buttons"))
        compose.onNodeWithTag("widget-row buttons").performClick()
        fun field(list: String, name: String) =
            compose.onNode(hasText(name, substring = true) and hasAnyAncestor(hasTestTag(list)), useUnmergedTree = true)
        field("fields", "items.label").performScrollTo().assertExists()
        field("every-kind-fields", "staleAfter").performScrollTo().assertExists()
        // Buttons take no badge.
        field("every-kind-fields", "badge").assertDoesNotExist()
    }

    /** When home is on the grid, a log example starts on TTY, its lines drawn on the grid. */
    @Test
    fun itStartsOnHomesStyle() {
        show("tty")
        openLog("buttons")
        compose.onNodeWithTag("style buttons TTY").assertIsOn()
        gridInPreview().assert(reads(title))
        inPreview("Snooze 30 min").assertDoesNotExist()
    }

    /**
     * TTY draws the example's lines on the grid: no text nodes, the same words read once. The
     * setting stays as it was, and GUI brings the text back.
     */
    @Test
    fun ttyDrawsTheLinesOnTheGrid() {
        show("gui")
        openLog("buttons")
        compose.onNodeWithTag("style buttons TTY").performClick()
        compose.onNodeWithTag("style buttons TTY").assertIsOn()
        gridInPreview().assert(reads(title))
        // The grid draws the words and the buttons itself.
        inPreview("Snooze 30 min").assertDoesNotExist()
        inPreview(title).assertDoesNotExist()
        assertEquals("gui", config[Keys.HOME_STYLE])
        compose.onNodeWithTag("style buttons GUI").performClick()
        inPreview("Snooze 30 min").assertExists()
        gridInPreview().assertDoesNotExist()
    }

    /** The choice holds when another example opens, in the list's small previews, and after a rotation. */
    @Test
    fun theChoiceStaysForTheNextExample() {
        val restoration = StateRestorationTester(compose)
        show("gui", restoration)
        openLog("buttons")
        compose.onNodeWithTag("style buttons TTY").performClick()
        back()
        // The list's small previews follow it.
        compose.onNode(
            hasTestTag("tty-lines") and hasAnyAncestor(hasTestTag("log-row buttons")),
            useUnmergedTree = true
        ).assertExists()
        openLog("links")
        compose.onNodeWithTag("style links TTY").assertIsOn()
        gridInPreview().assertExists()
        restoration.emulateSavedInstanceStateRestore()
        openLog("links")
        compose.onNodeWithTag("style links TTY").assertIsOn()
        gridInPreview().assertExists()
    }

    /**
     * `api` opens the reference over home: Lua with no word or `lua`, JavaScript with `js`, and any
     * other word is a usage error that opens nothing. There a tap copies what the editor would insert.
     */
    @Test
    fun theApiCommandOpensTheReferenceInItsLanguage() {
        val opened = mutableListOf<ScriptLang>()
        val commands = CommandRunner(
            InstrumentationRegistry.getInstrumentation().targetContext,
            object : TerminalUiStub() {
                override fun openReference(lang: ScriptLang) {
                    opened += lang
                }
            })
        commands.run("api")
        commands.run("api lua")
        commands.run("api js")
        assertEquals(listOf(ScriptLang.LUA, ScriptLang.LUA, ScriptLang.JS), opened)
        val bad = commands.run("api python")
        assertEquals(3, opened.size)
        assertTrue(bad.toString(), bad.any { it.startsWith("Usage: api [lua|js]") })

        var copied: String? = null
        compose.setContent {
            KolahalTheme {
                ReferenceOverHome(opened.last(), remember { ReferenceState() }, onClose = {}, onCopy = { copied = it })
            }
        }
        tab("Directives")
        compose.onNodeWithText("// @command", substring = true).assertExists()
        compose.onNodeWithText("-- @command", substring = true).assertDoesNotExist()
        compose.onNodeWithText("A tap copies one.", substring = true).assertExists()
        tab("Icons")
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("icon sun"))
        compose.onNodeWithTag("icon sun").performClick()
        compose.runOnIdle { assertEquals("\"sun\"", copied) }
    }

    /**
     * After Kolahal's own icons the Icons tab lists every Material Symbols name, the built-in ones
     * left out: a tap gives the name, a long press its filled form. The search finds them too.
     */
    @Test
    fun materialSymbolsAreListedAfterTheBuiltInIcons() {
        val picked = mutableListOf<String>()
        compose.setContent {
            KolahalTheme {
                ReferencePage(
                    ScriptLang.LUA,
                    onBack = {},
                    onPick = {},
                    onDirective = {},
                    onIcon = { picked += it },
                    onExample = {},
                )
            }
        }
        tab("Icons")
        // `home` is Kolahal's: the font's is not listed again.
        compose.onAllNodesWithTag("icon home").assertCountEquals(1)
        compose.onNodeWithTag("reference-list").performScrollToNode(hasTestTag("icon rocket_launch"))
        compose.onNodeWithTag("icon rocket_launch").performClick()
        compose.onNodeWithTag("icon rocket_launch").performTouchInput { longClick() }
        compose.runOnIdle { assertEquals(listOf("rocket_launch", "rocket_launch.fill"), picked) }
        compose.onNodeWithTag("reference-search").performTextInput("rocket_la")
        compose.onNodeWithTag("reference-results").performScrollToNode(hasTestTag("icon rocket_launch"))
        compose.onNodeWithTag("icon rocket_launch").performClick()
        compose.runOnIdle { assertEquals("rocket_launch", picked.last()) }
    }
}
