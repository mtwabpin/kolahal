// REVIEWED: no
package com.mtwabpin.kolahal.ui.scripts

import android.app.Application
import android.os.Build
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isOff
import androidx.compose.ui.test.isOn
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.apps.AppNames
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.script.PlannedRun
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.terminal.PluginSheetRequest
import com.mtwabpin.kolahal.terminal.TerminalViewModel
import com.mtwabpin.kolahal.terminal.UiEvent
import com.mtwabpin.kolahal.ui.SHEET_FOOT_TAG
import com.mtwabpin.kolahal.ui.SentEvents
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.tty.TtySecretSheet
import com.mtwabpin.kolahal.eventually
import com.mtwabpin.kolahal.keyboardDown
import com.mtwabpin.kolahal.keyboardUp
import com.mtwabpin.kolahal.openSearch
import com.mtwabpin.kolahal.stays
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A script's sheet in the Scripts tab: what it says about the script, its switches, timers, secrets,
 * options, rename and delete, and the dialogs those open; its swipes to the other plugins of the list;
 * and Add script → New script.
 */
@RunWith(AndroidJUnit4::class)
class ScriptSheetTest {
    @get:Rule
    val vms = com.mtwabpin.kolahal.TestViewModels()
    @get:Rule
    val compose = createComposeRule()
    @get:Rule
    val library = com.mtwabpin.kolahal.SharedPlugins()
    private val app =
        InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val scripts = ScriptRepository.get(app)
    private val logs = LogRepository.get(app)
    private var logStart = 0L
    private var started = false
    private val sent = SentEvents()
    private lateinit var vm: TerminalViewModel

    @Before
    fun setUp() {
        // The test's own names: a script of the phone's own by one of them is left alone.
        assumeTrue(
            "a script by a test's name exists already",
            NAMES.none { scripts.byName(it) != null })
        logStart = logs.maxId()
        started = true
    }

    @After
    fun tearDown() {
        if (!started) return
        NAMES.forEach { n ->
            scripts.byName(n)?.let { PluginFolders.clear(app, it.id); PlannedRuns.cancel(app, it.id); ScriptScheduler.cancel(app, it.id); scripts.delete(it.id) }
        }
        logs.recent(200)
            .filter { it.id > logStart && (it.source in NAMES || NAMES.any { n -> n in it.text }) }
            .forEach { logs.delete(it.id) }
    }

    private fun create(code: String, name: String = "sstest", enabled: Boolean = true) =
        scripts.create(name, ScriptLang.LUA, code, enabled)

    /** The Scripts tab, as it opens, its search set to [query] when given. */
    private fun showScripts(query: String? = null) {
        vm = vms.terminal(app)
        compose.setContent {
            view = androidx.compose.ui.platform.LocalView.current
            sent.Collect(vm)
            ScriptsScreen(vm)
        }
        query?.let {
            compose.waitUntil(5_000) { vm.scriptList.value.isNotEmpty() }
            compose.openSearch("Search plugins", "script-search").performTextInput(it)
            compose.keyboardDown(view)
        }
    }

    /** The page's view, to put the keyboard away ([keyboardDown]). */
    private var view: android.view.View? = null

    /** The Scripts tab with [name]'s sheet open, its search set to [query] when given. */
    private fun openSheet(name: String = "sstest", query: String? = null) {
        showScripts(query)
        val card = hasTestTag("script-card") and hasText("$name.lua")
        compose.waitUntil(5_000) { compose.onAllNodes(card).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(card)
        compose.onNode(card).performClick()
        compose.waitForText("Runs every")
    }

    /**
     * Waits for [name]'s switch, as its card in the list shows it, to be [on]. The sheet's Enabled row
     * shows the same script, but the card is what the test reads; a tap on the row before it shows the
     * change would switch from what it showed before.
     */
    private fun waitForSwitch(on: Boolean, name: String = "sstest") {
        val switch =
            isToggleable() and hasAnyAncestor(hasTestTag("script-card") and hasText("$name.lua")) and if (on) isOn() else isOff()
        compose.waitUntil(5_000) { compose.onAllNodes(switch).fetchSemanticsNodes().isNotEmpty() }
    }

    /** The dialog titled [title]: the sheet under it is a dialog too. */
    private fun dialog(title: String) = isDialog() and hasAnyDescendant(hasText(title))

    /** [text] in a dialog, or in the one titled [title] where the sheet has the same text. */
    private fun inDialog(text: String, title: String? = null) =
        compose.onNode(
            hasText(text) and hasAnyAncestor(
                if (title == null) isDialog() else dialog(
                    title
                )
            )
        )

    private fun script(name: String = "sstest") = scripts.byName(name)!!

    /**
     * One of the sheet's actions (Run, Run with…, Edit, Export): a button with its word, or its icon
     * alone where the words don't fit on the line, which says the word to a screen reader.
     */
    private fun action(label: String) =
        compose.onNode(hasText(label) or hasContentDescription(label))

    /** The sheet names the script, its language, version, author, kind and description, and that it never ran. */
    @Test
    fun theSheetSaysWhatTheScriptIs() {
        create("-- @command\n-- @title Sheet test\n-- @desc Says hello\n-- @version 1.2\n-- @author Tester\nlocal x = 1")
        openSheet()
        compose.onNodeWithText("Lua · v1.2 · By Tester · Command · Says hello").assertExists()
        compose.onNodeWithText("Never run").assertExists()
        compose.onNodeWithText("Runs on its timers and events, and from the prompt").assertExists()
    }

    /** Enabled switches the script off, and on again. */
    @Test
    fun enabledSwitchesItOffAndOn() {
        create("local x = 1")
        openSheet()
        compose.onNodeWithText("Runs on its timers and events").assertExists()
        compose.onNodeWithText("Enabled").performClick()
        compose.waitFor("off") { !script().enabled }
        waitForSwitch(on = false)
        compose.onNodeWithText("Enabled").performClick()
        compose.waitFor("on again") { script().enabled }
        waitForSwitch(on = true)
    }

    /** Switching on a script that asks for something asks first, each item with a switch: what you switch off stays off. */
    @Test
    fun switchingOnAsksForWhatItUses() {
        create("-- @uses clipboard\nclipboard.get()", enabled = false)
        openSheet()
        compose.onNodeWithText("Enabled").performClick()
        compose.onNodeWithText("Turn on sstest.lua?").assertExists()
        inDialog("It requests:").assertExists()
        inDialog("Cancel").performClick()
        compose.onNodeWithText("Turn on sstest.lua?").assertDoesNotExist()
        stays("off after Cancel") { !script().enabled }

        compose.onNodeWithText("Enabled").performClick()
        inDialog("Clipboard", title = "Turn on sstest.lua?").performClick()
        inDialog("Turn on").performClick()
        compose.waitFor("on") { script().enabled }
        assertEquals(false, script().access["clipboard"])
        assertFalse(script().grants.allows("clipboard"))
    }

    /** The Access and Events switches change what the script may do and what it runs on. */
    @Test
    fun theAccessSwitchesChangeWhatItMayDo() {
        create("-- @uses internet, clipboard\n-- @on unlock\nif false then notify(\"a\", http.get(\"https://example.com\").body) end")
        openSheet()
        compose.onNodeWithText("Internet").performScrollTo().performClick()
        compose.waitFor("internet off") { !script().grants.allows("internet") }
        compose.onNodeWithText("Clipboard").performScrollTo().performClick()
        compose.waitFor("clipboard off") { !script().grants.allows("clipboard") }
        compose.onNodeWithText("Post notifications").performScrollTo().performClick()
        compose.waitFor("notifications on") { script().notify }
        compose.onNodeWithText("Runs on unlock").performScrollTo().performClick()
        compose.waitFor("unlock off") { !script().grants.allows("unlock") }
    }

    /**
     * A plugin with a widget and a page has a switch for each under Enabled ([PluginParts]), with Lab
     * off. Each switches its part off and on again.
     */
    @Test
    fun theWidgetAndPageSwitchesTurnThemOffAndOn() {
        create("-- @widget stat\n-- @page\nwidget.show{ value = 1 }\npage.show{ title = 'Sheet' }")
        openSheet()
        val widget = PluginParts.WIDGET_HELP
        val page = PluginParts.pageHelp("sstest")
        compose.onNodeWithText(widget).assertExists()
        compose.onNodeWithText(page).assertExists()

        compose.onNodeWithText(widget).performScrollTo().performClick()
        compose.waitFor("widget off") { !script().widgetOn }
        compose.onNodeWithText(page).performScrollTo().performClick()
        compose.waitFor("page off") { !script().pageOn }
        assertTrue("the plugin stays on", script().enabled)
        compose.onNodeWithText(widget).performScrollTo().performClick()
        compose.waitFor("widget on") { script().widgetOn }
        compose.onNodeWithText(page).performScrollTo().performClick()
        compose.waitFor("page on") { script().pageOn }
        assertEquals("on leaves nothing stored", emptySet<String>(), script().access.keys intersect PluginParts.KEYS)
    }

    /** A plugin with neither a widget nor a page has neither switch. */
    @Test
    fun aPluginWithoutThemHasNoSwitches() {
        create("local x = 1")
        openSheet()
        compose.onNodeWithText(PluginParts.WIDGET_HELP).assertDoesNotExist()
        compose.onNodeWithText(PluginParts.pageHelp("sstest")).assertDoesNotExist()
    }

    /**
     * The internet together with private data: a line under the switches names what the script can
     * read, and goes at once when either side is switched off. It blocks nothing: the script stays on.
     */
    @Test
    fun theSheetWarnsOfTheInternetWithPrivateData() {
        create("-- @uses internet, notifications, effects\nif false then log(http.get(\"https://example.com\").body) end")
        openSheet()
        val line =
            "This plugin can read your notifications and use the internet. Only allow both for a plugin you trust."
        fun gone() = compose.waitFor("the line is gone") {
            compose.onAllNodesWithText(line).fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(line).performScrollTo().assertExists()
        compose.onNodeWithText("Internet").performScrollTo().performClick()
        compose.waitFor("internet off") { !script().grants.allows("internet") }
        gone()
        compose.onNodeWithText("Internet").performScrollTo().performClick()
        compose.waitForText(line)
        compose.onNodeWithText("Your notifications").performScrollTo().performClick()
        compose.waitFor("notifications off") { !script().grants.allows("notifications") }
        gone()
        assertTrue(script().enabled)
    }

    /** The internet alone, or private data alone, has no line. */
    @Test
    fun noLineWithoutBothSides() {
        create("-- @uses clipboard\nclipboard.get()")
        create("-- @uses internet\nif false then http.get(\"https://example.com\") end", name = "sstother")
        openSheet()
        compose.onNodeWithText("Clipboard").performScrollTo().assertExists()
        compose.onNodeWithTag("private-online").assertDoesNotExist()
    }

    /** Nodes on the notification event's switch tagged [tag] (an app's line or icon): [pkg]'s, or any app's when null. */
    private fun tagged(tag: String, pkg: String? = null) = compose.onAllNodes(
        SemanticsMatcher("${pkg ?: "an app"}'s $tag") {
            val t = it.config.getOrNull(SemanticsProperties.TestTag).orEmpty()
            if (pkg == null) t.startsWith("$tag ") else t == "$tag $pkg"
        },
        useUnmergedTree = true,
    )

    private fun appLines(pkg: String? = null) = tagged(EVENT_APP_LINE_TAG, pkg)
    private fun appIcons(pkg: String? = null) = tagged(EVENT_APP_ICON_TAG, pkg)

    /**
     * The apps an `@on notification` line names, each on a line of its own under a first line, in the
     * header's order: an installed one (Settings) with its icon and its name, and one that isn't by its
     * package alone. The row is still one switch, read as one statement.
     */
    @Test
    fun theNotificationEventShowsALineForEachApp() {
        val settings = "com.android.settings"
        val chat = "com.example.chat"
        val apps = AppRepository.get(app)
        apps.awaitLoaded(10_000)
        assertTrue(
            "Settings is in the app list",
            apps.apps.value.any { it.pkg == settings && it.profile.kind == ProfileKind.PERSONAL })
        val name = AppNames.label(app, settings) ?: settings
        create("-- @uses notifications\n-- @on notification $settings $chat\nlog(1)")
        openSheet()
        compose.waitFor("Settings' icon shows") { appIcons(settings).fetchSemanticsNodes().size == 1 }
        // One switch, its first line and then the names.
        compose.onNode(
            isToggleable() and
                    hasText(ScriptAccess.NOTIFICATIONS_FROM_APPS, substring = true) and
                    hasText(name, substring = true) and
                    hasText(chat, substring = true)
        ).performScrollTo().assertExists()
        appLines().assertCountEquals(2)
        appLines(settings).assertCountEquals(1)
        appLines(chat).assertCountEquals(1)
        val settingsLine = appLines(settings).onFirst()
        settingsLine.assert(hasAnyDescendant(hasText(name)))
        settingsLine.assert(hasAnyDescendant(hasTestTag("$EVENT_APP_ICON_TAG $settings")))
        val chatLine = appLines(chat).onFirst()
        chatLine.assert(hasAnyDescendant(hasText(chat)))
        chatLine.assert(!hasAnyDescendant(hasTestTag("$EVENT_APP_ICON_TAG $chat")))
        appIcons(chat).assertCountEquals(0)
        appIcons().assertCountEquals(1)
        // In the header's order, one under the other, the names at the same left edge.
        val first = settingsLine.fetchSemanticsNode().boundsInRoot
        val second = chatLine.fetchSemanticsNode().boundsInRoot
        assertTrue("Settings' line is above the chat's", first.bottom <= second.top)
        assertEquals(first.left, second.left, 0.5f)
        val nameLeft = compose.onNode(hasText(name) and hasAnyAncestor(hasTestTag("$EVENT_APP_LINE_TAG $settings")), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        val packageLeft = compose.onNode(hasText(chat) and hasAnyAncestor(hasTestTag("$EVENT_APP_LINE_TAG $chat")), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left
        assertEquals(nameLeft, packageLeft, 0.5f)
    }

    /** A notification event that names no app is the plain row: no lines and no icon. */
    @Test
    fun theNotificationEventWithoutAppsHasNoLines() {
        create("-- @uses notifications\n-- @on notification\nlog(1)")
        openSheet()
        compose.onNodeWithText("Runs when this happens (@on notification)").performScrollTo().assertExists()
        stays("no lines and no icon") {
            appLines().fetchSemanticsNodes().isEmpty() && appIcons().fetchSemanticsNodes().isEmpty()
        }
        compose.onNodeWithText(ScriptAccess.NOTIFICATIONS_FROM_APPS, substring = true).assertDoesNotExist()
    }

    /**
     * Switching on a script that asks for private data, while it has the internet, says so in the
     * dialog. Switching the item off there takes the line away, and Turn on still works.
     */
    @Test
    fun switchingOnSaysWhatThePairMeans() {
        create("-- @uses internet, clipboard\nif false then http.get(\"https://example.com\") end", enabled = false)
        openSheet()
        compose.onNodeWithText("Enabled").performClick()
        val title = "Turn on sstest.lua?"
        val line =
            "This plugin can read your clipboard and use the internet. Only allow both for a plugin you trust."
        inDialog(line, title = title).assertExists()
        inDialog("Clipboard", title = title).performClick()
        compose.waitFor("the line is gone") {
            compose.onAllNodes(hasText(line) and hasAnyAncestor(dialog(title))).fetchSemanticsNodes().isEmpty()
        }
        inDialog("Turn on").performClick()
        compose.waitFor("on") { script().enabled }
        assertFalse(script().grants.allows("clipboard"))
    }

    /** Runs every sets the script's timer. */
    @Test
    fun runsEverySetsTheTimer() {
        create("local x = 1")
        openSheet()
        compose.onNodeWithText("Runs every").performScrollTo().performClick()
        compose.onNodeWithText("1 hour").performClick()
        compose.waitFor("every hour") { script().intervalMin == 60 }
    }

    /** Daily at takes times as typed, sorted, and says what is wrong with one it can't read. */
    @Test
    fun dailyAtTakesTimesAndRefusesBadOnes() {
        create("local x = 1")
        openSheet()
        val box = compose.onNode(hasSetTextAction() and hasText("Daily at"))
        box.performScrollTo().performTextReplacement("25:00")
        compose.onNodeWithContentDescription("Set times").performClick()
        compose.onNodeWithText("Use HH:mm, separated by commas").assertExists()
        assertEquals(emptyList<String>(), script().atTimes)

        box.performTextReplacement("18:30, 08:00")
        compose.onNodeWithText("Use HH:mm, separated by commas").assertDoesNotExist()
        box.performImeAction()
        compose.waitFor("two daily times") { script().atTimes == listOf("08:00", "18:30") }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasSetTextAction() and hasText("08:00, 18:30")).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithContentDescription("Set times").assertDoesNotExist()
    }

    /** Times typed in Daily at are set when the sheet closes, without Done or the check mark. */
    @Test
    fun dailyAtIsSetWhenTheSheetCloses() {
        create("local x = 1")
        openSheet()
        val field = hasSetTextAction() and hasText("Daily at")
        val box = compose.onNode(field)
        // The times go in once the keyboard has the field: as it comes up it sends back the text it
        // was given, an empty field, which would clear times set before it.
        box.performScrollTo().performClick()
        val keyboard = app.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
        compose.waitUntil(5_000) { keyboard.isAcceptingText }
        compose.keyboardUp(view, field)
        box.performTextReplacement("07:30, 19:00")
        compose.waitForNode(field and hasText("07:30, 19:00"))
        val device =
            androidx.test.uiautomator.UiDevice.getInstance(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation())
        // A Back closes the keyboard, if it is up, and the next one the sheet. One can be lost in a full run.
        for (i in 1..4) {
            if (compose.onAllNodes(field).fetchSemanticsNodes().isEmpty()) break
            device.pressBack()
            compose.waitForIdle()
            eventually(1_000) { compose.onAllNodes(field).fetchSemanticsNodes().isEmpty() }
        }
        compose.waitFor("two daily times") { script().atTimes == listOf("07:30", "19:00") }
    }

    /**
     * The clock beside Daily at adds the time picked to the times the box holds, saved or not, in
     * order: 18:30 saved and 21:00 typed, 08:00 picked, all three are set.
     */
    @Test
    fun theClockAddsATime() {
        val s = create("local x = 1")
        scripts.setAtTimes(s.id, listOf("18:30"))
        openSheet()
        val box = compose.onNode(hasSetTextAction() and hasText("Daily at"))
        box.performScrollTo().assert(hasText("18:30"))
        box.performTextReplacement("18:30, 21:00")
        // The picker is a window of its own: in a full run it can take a while to show. And a tap while the
        // keyboard still moves the sheet can be lost (seen in a full run), so it taps again if none shows.
        val picker = hasText("Add") and hasAnyAncestor(isDialog())
        repeat(3) {
            if (compose.onAllNodes(picker).fetchSemanticsNodes().isNotEmpty()) return@repeat
            compose.onNodeWithContentDescription("Add a time").performScrollTo().performClick()
            runCatching { compose.waitForNode(picker, 8_000) }
        }
        compose.waitForNode(picker)
        inDialog("Add").performClick()
        compose.waitFor("three daily times") {
            script().atTimes == listOf(
                "08:00",
                "18:30",
                "21:00"
            )
        }
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasSetTextAction() and hasText("08:00, 18:30, 21:00"))
                .fetchSemanticsNodes().isNotEmpty()
        }
    }

    /** The runs the plugin set for itself, as the sheet shows them, from the top. */
    private fun plannedRuns() = compose.onAllNodes(
        SemanticsMatcher("a run it set") {
            it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().startsWith("$PLANNED_RUN_TAG ")
        }
    )

    /** A plugin that has set no runs has no list of them. */
    @Test
    fun noListWithoutRunsItSet() {
        create("-- @uses schedule\nlocal x = 1")
        openSheet()
        compose.onNode(hasSetTextAction() and hasText("Daily at")).performScrollTo().assertExists()
        compose.waitForIdle()
        compose.onNodeWithText("Runs it set").assertDoesNotExist()
        plannedRuns().assertCountEquals(0)
    }

    /** The runs a plugin set are listed earliest first, with id and arguments, and ✕ cancels one alone. */
    @Test
    fun theRunsItSetAreListedAndCancelled() {
        val id = create("-- @uses schedule\nlocal x = 1").id
        scripts.setAccess(id, "schedule", true)
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        val sooner = now + 2 * day
        PlannedRuns.set(app, script(), PlannedRun("later", now + 3 * day))
        PlannedRuns.set(app, script(), PlannedRun("match", sooner, "remind me"))
        openSheet()
        compose.waitForText("Runs it set")
        plannedRuns().assertCountEquals(2)
        plannedRuns()[0].performScrollTo().assert(hasTestTag("$PLANNED_RUN_TAG match"))
        plannedRuns()[1].assert(hasTestTag("$PLANNED_RUN_TAG later"))
        val clock24 = vm.config[com.mtwabpin.kolahal.data.Keys.CLOCK_24H]
        compose.onNodeWithText(plannedRunTime(sooner, now, java.time.ZoneId.systemDefault(), clock24)).assertExists()
        compose.onNodeWithText("match · remind me").assertExists()

        compose.onNode(hasContentDescription("Cancel this run") and hasAnyAncestor(hasTestTag("$PLANNED_RUN_TAG match")))
            .performScrollTo().performClick()
        compose.waitFor("one run left") { PlannedRuns.of(app, id).map { it.id } == listOf("later") }
        compose.waitUntil(5_000) { plannedRuns().fetchSemanticsNodes().size == 1 }

        compose.onNodeWithContentDescription("Cancel this run").performScrollTo().performClick()
        compose.waitFor("no run left") { PlannedRuns.of(app, id).isEmpty() }
        compose.waitUntil(5_000) { compose.onAllNodesWithText("Runs it set").fetchSemanticsNodes().isEmpty() }
    }

    private val filesSwitch get() = compose.onNode(isToggleable() and hasText(ScriptAccess.label(PluginFolders.USES)))

    private fun asksForFolder(id: Long) = sent.all.count { it == UiEvent.PickPluginFolder(id) }

    /** Allowed or not, a plugin without a folder has the switch off, and turning it on asks for one and leaves it off. */
    @Test
    fun filesWithoutAFolderAskForOne() {
        val id = create("-- @uses files\nlocal x = 1").id
        openSheet()
        val off = isToggleable() and hasText(ScriptAccess.label(PluginFolders.USES)) and isOff()
        compose.waitUntil(5_000) { compose.onAllNodes(off).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag(FOLDER_BUTTON_TAG).assertDoesNotExist()
        filesSwitch.performScrollTo().performClick()
        compose.waitFor("asked for a folder") { asksForFolder(id) == 1 }
        filesSwitch.assert(isOff())
    }

    /** Before a plugin is switched on, its files are asked about, off, and the rest is on. Left so, no folder is asked for. */
    @Test
    fun switchingOnLeavesFilesOff() {
        val id = create("-- @uses files, clipboard\nlocal x = 1", enabled = false).id
        openSheet()
        compose.onNodeWithText("Enabled").performClick()
        val inQuestion = hasAnyAncestor(dialog("Turn on sstest.lua?"))
        compose.onNode(isToggleable() and hasText(FOLDER_NEEDED) and inQuestion).assert(isOff())
        compose.onNode(isToggleable() and hasText("Clipboard") and inQuestion).assert(isOn())
        inDialog("Turn on").performClick()
        compose.waitFor("on") { script().enabled }
        assertTrue(script().grants.allows("clipboard"))
        assertFalse(script().grants.allows(PluginFolders.USES))
        assertEquals(0, asksForFolder(id))
    }

    /** Files turned on in that question ask for a folder, and stay off until one is picked. */
    @Test
    fun filesTurnedOnInTheQuestionAskForAFolder() {
        val id = create("-- @uses files\nlocal x = 1", enabled = false).id
        openSheet()
        compose.onNodeWithText("Enabled").performClick()
        inDialog(FOLDER_NEEDED).performClick()
        inDialog("Turn on").performClick()
        compose.waitFor("asked for a folder") { asksForFolder(id) == 1 }
        assertTrue(script().enabled)
        assertFalse(script().grants.allows(PluginFolders.USES))
    }

    /** A folder that can't be opened any more: the row says so, its button asks for another, and the switch still turns off. */
    @Test
    fun aLostFolderSaysSoAndIsPickedAgain() {
        val id = create("-- @uses files\nlocal x = 1").id
        PluginFolders.remember(app, id, LOST_FOLDER)
        scripts.setAccess(id, PluginFolders.USES, true)
        openSheet()
        compose.waitForText(FOLDER_LOST)
        filesSwitch.performScrollTo().assert(isOn())
        compose.onNodeWithTag(FOLDER_BUTTON_TAG).performScrollTo().assert(hasText(PICK_FOLDER)).performClick()
        compose.waitFor("asked for a folder") { asksForFolder(id) == 1 }
        filesSwitch.performScrollTo().performClick()
        compose.waitFor("files off") { !script().grants.allows(PluginFolders.USES) }
        compose.waitUntil(5_000) { compose.onAllNodesWithText(FOLDER_LOST).fetchSemanticsNodes().isEmpty() }
    }

    /** A picked folder that is refused: the sheet says why, over the page behind it, and it has no folder. */
    @Test
    fun aRefusedFolderSaysWhyOnTheSheet() {
        val id = create("-- @uses files\nlocal x = 1").id
        openSheet()
        // Nobody gave Kolahal this folder, so its grant can't be taken.
        vm.scriptActions.onPluginFolderPicked(id, LOST_FOLDER)
        compose.waitFor("refused") { vm.scriptActions.folderRefused != null }
        val why = vm.scriptActions.folderRefused!!
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText(why) and hasAnyAncestor(hasTestTag(SHEET_FOOT_TAG))).fetchSemanticsNodes().isNotEmpty()
        }
        assertNull(PluginFolders.of(app, id))
    }

    /** `gui plugins <name>` opens the tab with that plugin's sheet. */
    @Test
    fun theTabOpensWithTheSheetAskedFor() {
        PluginSheetRequest.ask(create("local x = 1").id)
        showScripts()
        compose.waitForText("Runs every")
        compose.onNodeWithTag(scriptPageTag("sstest")).assertExists()
        compose.waitFor("taken") { PluginSheetRequest.plugin.value == null }
    }

    /** Delete asks first: Cancel keeps the script, Delete removes it and closes the sheet. */
    @Test
    fun deleteAsksFirst() {
        create("local x = 1")
        openSheet()
        compose.onNodeWithText("Delete").performScrollTo().performClick()
        compose.onNodeWithText("Delete sstest.lua?").assertExists()
        compose.onNodeWithText("Its timers, stored data and status line are removed too. Export it first to keep a copy.")
            .assertExists()
        inDialog("Cancel").performClick()
        compose.onNodeWithText("Delete sstest.lua?").assertDoesNotExist()
        assertNotNull(scripts.byName("sstest"))

        compose.onNodeWithText("Delete").performScrollTo().performClick()
        inDialog("Delete", title = "Delete sstest.lua?").performClick()
        compose.waitFor("deleted") { scripts.byName("sstest") == null }
        compose.waitForText("Deleted sstest")
        compose.onNodeWithText("Runs every").assertDoesNotExist()
    }

    /** Rename checks the new name as it is typed, then renames the script. */
    @Test
    fun renameChecksTheNameThenRenames() {
        create("local x = 1")
        create("local y = 2", name = "sstother")
        openSheet()
        compose.onNodeWithContentDescription("Rename").performClick()
        compose.onNodeWithText("Rename sstest.lua").assertExists()
        val box = compose.onNode(hasSetTextAction() and hasAnyAncestor(dialog("Rename sstest.lua")))
        box.performTextReplacement("echo")
        inDialog("'echo' is a built-in command\nPick another name").assertExists()
        inDialog("Rename").assertIsNotEnabled()
        box.performTextReplacement("sstother")
        inDialog("Plugin 'sstother' already exists").assertExists()
        inDialog("Rename").assertIsNotEnabled()
        box.performTextReplacement("sstnew")
        inDialog("Rename").assertIsEnabled().performClick()
        compose.waitFor("renamed") { scripts.byName("sstnew") != null }
        assertNull(scripts.byName("sstest"))
        compose.waitForText("Renamed sstest.lua to sstnew.lua")
    }

    /** A secret it declares is set in a masked box, then shows as set; Clear forgets it. */
    @Test
    fun aSecretIsSetAndCleared() {
        create("-- @secret SST_KEY example.com Your key for the test\nlocal k = secrets.get(\"SST_KEY\")")
        val secret = ScriptMeta.secrets(script().code).single()
        openSheet()
        val row = hasText("SST_KEY") and hasText("Your key for the test · sent only to example.com")
        compose.onNode(row and hasText("Not set")).performScrollTo().performClick()
        compose.onNodeWithText("SST_KEY for sstest").assertExists()
        inDialog("Save").assertIsNotEnabled()
        inDialog("At least 4 characters").assertDoesNotExist()
        compose.onNodeWithTag("secret-value").performTextInput("abc")
        inDialog("Save").assertIsNotEnabled()
        // The dialog says why it can't be saved yet.
        inDialog("At least 4 characters").assertExists()
        compose.onNodeWithTag("secret-value").performTextInput("d1234")
        inDialog("At least 4 characters").assertDoesNotExist()
        compose.onNodeWithContentDescription("Show it").performClick()
        compose.onNodeWithContentDescription("Hide it").assertExists()
        inDialog("Save").assertIsEnabled().performClick()
        compose.waitFor("set") { SecretStore(app).isSet("sstest", secret) }
        compose.waitUntil(5_000) {
            compose.onAllNodes(row and hasText("Set")).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNode(row).performClick()
        inDialog("Set · type a new one to replace it").assertExists()
        inDialog("Clear").performClick()
        compose.waitFor("cleared") { !SecretStore(app).isSet("sstest", secret) }
        compose.waitUntil(5_000) {
            compose.onAllNodes(row and hasText("Not set")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * The secret's dialog is a secure window (FLAG_SECURE): a value the eye made readable is in no
     * screenshot, nor in the window's picture in Recents. The window list is read from Android 10 on.
     */
    @Test
    fun aSecretsDialogIsSecure() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        create("-- @secret SST_KEY example.com Your key for the test\nlocal k = secrets.get(\"SST_KEY\")")
        openSheet()
        assertFalse("nothing secure before", secureWindowShows())
        compose.onNode(hasText("SST_KEY") and hasText("Not set")).performScrollTo().performClick()
        compose.onNodeWithText("SST_KEY for sstest").assertExists()
        assertTrue("the dialog is secure", secureWindowShows())
    }

    /** The box `plugin secret` opens in the TTY style is a secure window too. */
    @Test
    fun theTtySecretBoxIsSecure() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
        assertFalse("nothing secure before", secureWindowShows())
        compose.setContent {
            KolahalTheme {
                TtySecretSheet(
                    "sstest",
                    ScriptMeta.Secret("SST_KEY", listOf("example.com"), "Your key for the test"),
                    isSet = false,
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        compose.onNodeWithTag("secret-value").assertExists()
        assertTrue("the box is secure", secureWindowShows())
    }

    /** The TTY style's box says it too, where its hint was. */
    @Test
    fun theTtySecretBoxSaysWhatIsTooShort() {
        compose.setContent {
            KolahalTheme {
                TtySecretSheet(
                    "sstest",
                    ScriptMeta.Secret("SST_KEY", listOf("example.com"), "Your key for the test"),
                    isSet = false,
                    onDismiss = {},
                    onSave = {},
                )
            }
        }
        compose.waitForText("Paste the value")
        compose.onNodeWithTag("secret-value").performTextInput("abc")
        compose.waitForText("At least 4 characters")
        compose.onNodeWithText("Paste the value").assertDoesNotExist()
        compose.onNodeWithTag("secret-value").performTextInput("d")
        compose.waitForText("Paste the value")
    }

    /** Whether one of this process's windows is secure (FLAG_SECURE). Android 10 and later. */
    private fun secureWindowShows(): Boolean {
        var secure = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            secure = WindowInspector.getGlobalWindowViews().any { view ->
                val flags = (view.layoutParams as? WindowManager.LayoutParams)?.flags ?: 0
                (flags and WindowManager.LayoutParams.FLAG_SECURE) != 0
            }
        }
        return secure
    }

    /** An option shows its value; a new one is kept, Reset puts the default back, and a choice is picked from its chips. */
    @Test
    fun anOptionIsChangedAndReset() {
        create("-- @option count 5 How many to show\n-- @option units metric|imperial Units to use\nlocal n = options.count")
        val declared = ScriptMeta.options(script().code)
        fun value(name: String) = ScriptOptions(app).values("sstest", declared)[name]
        openSheet()
        val count = hasText("count") and hasText("How many to show")
        compose.onNode(count and hasText("5")).performScrollTo().performClick()
        compose.onNodeWithText("count for sstest").assertExists()
        inDialog("Default: 5").assertExists()
        inDialog("Reset").assertDoesNotExist()
        compose.onNodeWithTag("option-value").performTextReplacement("9")
        inDialog("Save").performClick()
        compose.waitFor("count 9") { value("count") == "9" }
        compose.waitUntil(5_000) {
            compose.onAllNodes(count and hasText("9")).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onNode(count).performScrollTo().performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodes(hasText("Reset") and hasAnyAncestor(isDialog()))
                .fetchSemanticsNodes().isNotEmpty()
        }
        inDialog("Reset").performClick()
        compose.waitFor("count back to 5") {
            value("count") == "5" && "count" !in ScriptOptions(app).changed(
                "sstest",
                declared
            )
        }

        val units = hasText("units") and hasText("Units to use")
        compose.onNode(units and hasText("metric")).performScrollTo().performClick()
        inDialog("imperial").performClick()
        inDialog("Save").performClick()
        compose.waitFor("imperial") { value("units") == "imperial" }
        compose.waitUntil(5_000) {
            compose.onAllNodes(units and hasText("imperial")).fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * An `icon` option offers the icon names under its box: all while it is empty, those with the text
     * as you type; a tap fills the box. An emoji, which no name has, is still saved.
     */
    @Test
    fun anIconOptionOffersTheIconNames() {
        create("-- @option icon drop The card's icon\nlocal i = options.icon")
        val declared = ScriptMeta.options(script().code)
        fun value() = ScriptOptions(app).values("sstest", declared)["icon"]
        fun pick(name: String) = compose.onNodeWithTag("icon-picks $name", useUnmergedTree = true)
        openSheet()
        val row = hasText("icon") and hasText("The card's icon")
        compose.onNode(row and hasText("drop")).performScrollTo().performClick()
        compose.onNodeWithText("icon for sstest").assertExists()
        // The whole name is typed: nothing to offer.
        compose.onNodeWithTag("icon-picks").assertDoesNotExist()
        compose.onNodeWithTag("option-value").performTextReplacement("")
        compose.onNodeWithTag("icon-picks").assertExists()
        pick("alarm").assertExists()
        compose.onNodeWithTag("option-value").performTextReplacement("co")
        pick("coffee").assertExists()
        pick("code").assertExists()
        pick("sun").assertDoesNotExist()
        pick("coffee").performClick()
        compose.onNodeWithTag("option-value").assert(hasText("coffee"))
        compose.onNodeWithTag("icon-picks").assertDoesNotExist()
        inDialog("Save").performClick()
        compose.waitFor("coffee") { value() == "coffee" }

        compose.waitUntil(5_000) { compose.onAllNodes(row and hasText("coffee")).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(row).performScrollTo().performClick()
        compose.onNodeWithTag("option-value").performTextReplacement("☕")
        compose.onNodeWithTag("icon-picks").assertDoesNotExist()
        inDialog("Save").performClick()
        compose.waitFor("the emoji") { value() == "☕" }
    }

    /** An edited shared copy offers the shared version back, and asks first, as your edits go. */
    @Test
    fun anEditedSharedCopyResetsAfterAsking() {
        val entry = library.named("countdown")
        library.listed("countdown")
        val s = library.install(entry)
        scripts.saveCode(s.id, library.code(entry) + "\n-- mine", byUser = true)
        openSheet("countdown")
        // Whether it differs from the shared version is worked out after the sheet opens.
        compose.waitForText("Compare")
        compose.onNodeWithText("Compare").performScrollTo().assertExists()
        compose.onNodeWithText("Reset to shared version").performScrollTo().performClick()
        compose.onNodeWithText("Reset countdown.lua?").assertExists()
        stays("your edits kept while it asks") { script("countdown").code.endsWith("-- mine") }
        inDialog("Reset").performClick()
        compose.waitFor("the shared version") { script("countdown").code == library.code(entry) }
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Reset to shared version").fetchSemanticsNodes().isEmpty()
        }
    }

    /**
     * Run, Edit and Export are pinned at the sheet's foot, under its name and facts: in view when the sheet
     * opens, and still in view once the rest is scrolled to its end, where Delete is, above them.
     */
    @Test
    fun theActionsArePinnedAtTheFoot() {
        create((1..20).joinToString("\n") { "-- @option llopt$it $it Option $it" } + "\nlocal x = 1")
        openSheet()
        val foot = compose.onNodeWithTag(SHEET_FOOT_TAG)
        foot.assertIsDisplayed()
        fun footTop() = foot.fetchSemanticsNode().boundsInRoot.top
        fun top(label: String) = action(label).fetchSemanticsNode().boundsInRoot.top
        for (label in listOf("Run", "Edit", "Export")) {
            action(label).assertIsDisplayed()
            assertTrue(label, top(label) >= footTop())
        }
        assertTrue(compose.onNodeWithText("Never run").fetchSemanticsNode().boundsInRoot.bottom <= footTop())
        compose.onNodeWithText("Delete").performScrollTo()
        action("Run").assertIsDisplayed()
        assertTrue(compose.onNodeWithText("Delete").fetchSemanticsNode().boundsInRoot.bottom <= footTop() + 1f)
    }

    /** Export hands the script to the file picker, and Edit opens it in the editor's window. */
    @Test
    fun exportAndEditHandTheScriptOn() {
        val s = create("local x = 1")
        openSheet()
        action("Export").performClick()
        compose.waitFor("the script handed to the export") { sent.all.any { it is UiEvent.ExportScript && it.script.id == s.id } }
        action("Edit").performClick()
        compose.waitFor("the script handed to the editor") { sent.all.any { it is UiEvent.OpenScriptEditor && it.id == s.id } }
        compose.onNodeWithText("Runs every").assertDoesNotExist()
    }

    /**
     * Run starts the script at once and says so; the sheet then says when it last ran. A script that
     * takes no arguments and runs on no event has no Run with….
     */
    @Test
    fun runStartsItAndTheSheetSaysWhen() {
        create("local x = 1")
        openSheet()
        action("Run with…").assertDoesNotExist()
        action("Run").performClick()
        compose.waitForText("Running sstest…")
        compose.waitFor("a run", ms = 30_000) { script().lastRun != null }
        compose.waitForText("Last run just now · ok", substring = true)
    }

    /**
     * A command's sheet has Run with…, the editor's dialog: the words typed reach the script as its
     * arguments. A script that takes no arguments and runs on no event has none.
     */
    @Test
    fun runWithPassesArguments() {
        create("-- @command\nlog('got ' .. argline)")
        openSheet()
        action("Run with…").performClick()
        compose.onNodeWithTag("run-args").performTextInput("one two")
        compose.onNodeWithTag("run-with-run").performClick()
        compose.waitFor("the run's line", ms = 30_000) {
            logs.recent(50).any { it.id > logStart && it.text.contains("got one two") }
        }
        compose.onNodeWithTag("run-args").assertDoesNotExist()
    }

    /** Three plugins only the search finds, so the sheet pages through these alone, in the list's order (by name). */
    private fun createSwipeThree() = SWIPE.map { create("local x = 1", name = it) }

    /** Inside plugin [name]'s page of the sheet: the pager keeps the pages beside the one shown. */
    private fun inPage(name: String) = hasAnyAncestor(hasTestTag(scriptPageTag(name)))

    /** Swipes the sheet to the left (to the next plugin) or to the right (to the one before). */
    private fun swipeSheet(left: Boolean) {
        compose.onNode(hasTestTag(SCRIPT_PAGER_TAG)).performTouchInput { if (left) swipeLeft() else swipeRight() }
        compose.waitForIdle()
    }

    /** Waits for plugin [name]'s page to show, with its name and its [place] in the list. */
    private fun waitForPage(name: String, place: String) {
        compose.waitForNode(hasText(place) and inPage(name))
        compose.onNode(hasText("$name.lua") and inPage(name)).assertIsDisplayed()
        compose.onNode(hasText(place) and inPage(name)).assertIsDisplayed()
    }

    /**
     * Opened on the middle one of three, the sheet says "2 of 3". A swipe left shows the
     * next plugin in the list's order, a swipe right the one before; nothing comes before the first.
     */
    @Test
    fun aSwipeOnTheSheetShowsTheNextPlugin() {
        createSwipeThree()
        openSheet(SWIPE[1], query = SWIPE_QUERY)
        waitForPage(SWIPE[1], "2 of 3")
        swipeSheet(left = true)
        waitForPage(SWIPE[2], "3 of 3")
        swipeSheet(left = false)
        waitForPage(SWIPE[1], "2 of 3")
        swipeSheet(left = false)
        waitForPage(SWIPE[0], "1 of 3")
        // Nothing comes before the first.
        swipeSheet(left = false)
        stays("a swipe right moved off the first") {
            runCatching { compose.onNode(hasText("1 of 3") and inPage(SWIPE[0])).assertIsDisplayed() }.isSuccess
        }
        waitForPage(SWIPE[0], "1 of 3")
    }

    /** The place in the list is at the end of the plugin's facts, on their first line, not on a line of its own under the name. */
    @Test
    fun thePlaceIsAtTheEndOfTheFacts() {
        createSwipeThree()
        openSheet(SWIPE[1], query = SWIPE_QUERY)
        waitForPage(SWIPE[1], "2 of 3")
        val place = compose.onNode(hasText("2 of 3") and inPage(SWIPE[1])).getUnclippedBoundsInRoot()
        val facts = compose.onNode(hasText("Lua") and inPage(SWIPE[1])).getUnclippedBoundsInRoot()
        assertTrue("$place isn't after $facts", place.left >= facts.right)
        assertTrue("$place isn't on the first line of $facts", place.top < facts.top + 4.dp && place.top > facts.top - 4.dp)
    }

    /** A search that finds one plugin: its sheet has no place in the list, as there is nothing to swipe to. */
    @Test
    fun theOnlyPluginHasNoPlace() {
        create("local x = 1")
        openSheet(query = "sstest")
        compose.onNode(hasText("Lua") and inPage("sstest")).assertIsDisplayed()
        compose.onNode(hasText("1 of", substring = true) and inPage("sstest")).assertDoesNotExist()
    }

    /** After a swipe, the foot's Run runs the plugin shown, not the one the sheet was opened on. */
    @Test
    fun theFootRunsThePluginShown() {
        createSwipeThree()
        openSheet(SWIPE[1], query = SWIPE_QUERY)
        waitForPage(SWIPE[1], "2 of 3")
        swipeSheet(left = true)
        waitForPage(SWIPE[2], "3 of 3")
        action("Run").performClick()
        compose.waitForText("Running ${SWIPE[2]}…")
        compose.waitFor("a run", ms = 30_000) { script(SWIPE[2]).lastRun != null }
        assertNull("the one opened on didn't run", script(SWIPE[1]).lastRun)
    }

    /** New script checks the name as it is typed, and creates the script in the language chosen, from the template chosen. */
    @Test
    fun newScriptChecksTheNameThenCreates() {
        create("local y = 2", name = "sstother")
        showScripts()
        // The button's label is a node of its own, unmerged.
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("Add plugin", useUnmergedTree = true).fetchSemanticsNodes()
                .isNotEmpty()
        }
        compose.onNodeWithText("Add plugin", useUnmergedTree = true).performClick()
        compose.waitForText("New plugin")
        compose.onNodeWithText("New plugin").performClick()
        val box = compose.onNode(hasSetTextAction() and hasAnyAncestor(isDialog()))
        box.performTextInput("echo")
        inDialog("'echo' is a built-in command\nPick another name").assertExists()
        inDialog("Create").assertIsNotEnabled()
        box.performTextReplacement("sstother")
        inDialog("Plugin 'sstother' already exists").assertExists()
        inDialog("Create").assertIsNotEnabled()
        box.performTextReplacement("sstnew")
        compose.onNodeWithTag("choice JavaScript").performClick()
        // The line under the templates says what the one chosen is.
        inDialog("Shows the latest items of a feed in the log").assertExists()
        inDialog("Command").performScrollTo().performClick()
        compose.waitForNode(hasText("A starting point for a command you type", substring = true) and hasAnyAncestor(isDialog()))
        inDialog("Create").assertIsEnabled().performClick()
        compose.waitFor("created") { scripts.byName("sstnew") != null }
        val made = script("sstnew")
        assertEquals(ScriptLang.JS, made.lang)
        assertTrue(made.code, ScriptMeta.isCommand(made.code))
        // Opened in the editor once it's made, a moment after.
        compose.waitFor("open in the editor") { sent.all.any { it is UiEvent.OpenScriptEditor && it.id == made.id } }
    }

    private companion object {
        /** A folder of an app that isn't there. */
        val LOST_FOLDER: android.net.Uri = android.net.Uri.parse("content://com.mtwabpin.kolahal.gone/tree/files")

        /** Every script a test may leave: removed after each. */
        val NAMES = listOf("sstest", "sstnew", "sstother", "countdown", "sstswipea", "sstswipeb", "sstswipec")

        /** The plugins a swipe goes through, in the list's order, and the search that finds them alone. */
        val SWIPE = NAMES.takeLast(3)
        const val SWIPE_QUERY = "sstswipe"
    }
}
