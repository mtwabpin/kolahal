// REVIEWED: no
package com.mtwabpin.kolahal.ui.rules

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.TestViewModels
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.gone
import com.mtwabpin.kolahal.rules.Hours
import com.mtwabpin.kolahal.rules.RuleApp
import com.mtwabpin.kolahal.rules.RuleEvent
import com.mtwabpin.kolahal.rules.RuleKind
import com.mtwabpin.kolahal.rules.RuleStore
import com.mtwabpin.kolahal.settingsApp
import com.mtwabpin.kolahal.terminal.RuleCommands
import com.mtwabpin.kolahal.terminal.RuleDraft
import com.mtwabpin.kolahal.terminal.RuleWords
import com.mtwabpin.kolahal.terminal.RulesViewModel
import com.mtwabpin.kolahal.ui.theme.GuiTheme
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.waitUntil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalTime
import com.mtwabpin.kolahal.rules.Rule as KolahalRule

/**
 * Rules (`gui when`): the empty page, adding one by touch alone, what a row says, its switch, Edit, the long-press sheet with
 * Undo of Delete, and the sheet itself: the events, a notification's app, words and chips, the hours, a command that is
 * refused, and what is typed kept over a stopped process. The phone's own rules are put back after.
 */
@RunWith(AndroidJUnit4::class)
class RulesScreenTest {
    @get:Rule(order = 0)
    val vms = TestViewModels()

    @get:Rule(order = 1)
    val compose = createComposeRule()
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val store = RuleStore.get(app)
    private val logs = LogRepository.get(app)
    private val clock24 get() = Config.get(app)[Keys.CLOCK_24H]
    private var logStart = 0L
    private var before = emptyList<RuleStore.Deleted>()
    private lateinit var vm: RulesViewModel

    @Before
    fun setUp() {
        logStart = logs.maxId()
        before = store.all().mapNotNull { store.delete(it.id) }
    }

    @After
    fun tearDown() {
        store.all().forEach { store.delete(it.id) }
        // The last one taken was the last of the list, each at the head when it was taken.
        before.asReversed().forEach(store::putBack)
        logs.recent(200).filter { it.id > logStart }.forEach { logs.delete(it.id) }
    }

    private fun show() {
        vm = vms.rules(app)
        compose.setContent { RulesScreen(vm, onClose = {}) }
    }

    private fun add(kind: RuleKind, run: String, on: Boolean = true): KolahalRule =
        store.add(KolahalRule(on = RuleEvent(kind), run = run, enabled = on))!!

    private fun node(tag: String): SemanticsNodeInteraction = compose.onNodeWithTag(tag, useUnmergedTree = false)

    /** Taps the chip or field tagged [tag] in the sheet, scrolled into view first. */
    private fun tap(tag: String) {
        compose.waitForNode(hasTestTag(tag))
        node(tag).performScrollTo().performClick()
    }

    /** Holds the row of [rule], and taps the button tagged [action] in its sheet. */
    private fun rowMenu(rule: KolahalRule, action: String) {
        compose.waitForNode(hasTestTag("rule-${rule.id}"))
        node("rule-${rule.id}").performTouchInput { longClick() }
        tap(action)
    }

    /** The sheet alone, on [first]. What it changes is in the state returned; what it saves goes to [saved]. */
    private inner class Alone(first: RuleDraft, refused: (String) -> String? = { null }) {
        var draft by mutableStateOf(first)
        val saved = mutableListOf<KolahalRule>()

        init {
            compose.setContent {
                GuiTheme { RuleSheet(draft, onChange = { draft = it }, onDismiss = {}, onSave = { saved += it }, refused = refused) }
            }
            compose.waitForNode(hasTestTag("rule-save"))
        }
    }

    /** By touch alone: Add rule, a chip, Add rule. The button works once there is a command. */
    @Test
    fun addByTouchOnly() {
        show()
        compose.waitForText("No rules yet")
        node("rule-add").performClick()
        compose.waitForNode(hasTestTag("rule-save"))
        node("rule-save").assertIsNotEnabled()
        node("rule-typed").assertTextContains("when headset:")
        tap("rule-chip-torch")
        node("rule-typed").assertTextContains("when headset: torch on")
        node("rule-save").assertIsEnabled().performClick()
        waitUntil("it is stored") { store.all().size == 1 }
        val rule = store.all().single()
        assertEquals(RuleEvent(RuleKind.HEADSET), rule.on)
        assertEquals("torch on", rule.run)
        assertTrue(rule.enabled)
        compose.waitForText("A headset connects")
        compose.waitForText("Not run yet")
        compose.waitForText("1 rule")
        compose.waitFor("the sheet goes") { compose.onAllNodesWithTag("rule-save").fetchSemanticsNodes().isEmpty() }
        assertNull(vm.sheet.value)
        assertTrue(compose.gone("No rules yet"))
    }

    /** A row says when its rule ran, and its switch turns the rule off and on, here and in the store. */
    @Test
    fun aRowsSwitchTurnsItsRuleOff() {
        val ran = add(RuleKind.HEADSET, "torch on")
        val off = add(RuleKind.BATTERY_LOW, "brightness 20", on = false)
        val now = System.currentTimeMillis()
        store.ran(ran.id, now)
        show()
        compose.waitForText("2 rules")
        compose.waitForText("Ran today ", substring = true)
        node("rule-switch-${ran.id}").assertIsOn().performClick()
        waitUntil("it is off") { store.byId(ran.id)?.enabled == false }
        compose.waitForIdle()
        node("rule-switch-${ran.id}").assertIsOff()
        assertNull("a tap on the switch opens nothing", vm.sheet.value)
        node("rule-switch-${off.id}").assertIsOff().performClick()
        waitUntil("it is on") { store.byId(off.id)?.enabled == true }
        assertEquals(now, store.byId(ran.id)?.ranAt)
    }

    /** A tap opens a rule as it is. Save puts the changed one in its place, still off, with when it ran. */
    @Test
    fun aTapEditsARule() {
        val first = add(RuleKind.CHARGER, "dnd on", on = false)
        add(RuleKind.UNLOCK, "torch off")
        store.ran(first.id, 1_000)
        show()
        compose.waitForNode(hasTestTag("rule-${first.id}"))
        node("rule-${first.id}").performClick()
        compose.waitForText("Edit rule")
        node("rule-save").assertTextContains("Save")
        node("rule-run").performTextReplacement("dnd on && brightness 10")
        node("rule-save").performClick()
        waitUntil("it is saved") { store.byId(first.id)?.run == "dnd on && brightness 10" }
        val now = store.all().first()
        assertEquals(first.copy(run = "dnd on && brightness 10", ranAt = 1_000), now)
        assertEquals(2, store.all().size)
    }

    /** A long press offers what a rule can do; Turn off changes to Turn on, and Edit opens the sheet. */
    @Test
    fun aLongPressOffersTheRest() {
        val rule = add(RuleKind.HEADSET, "torch on")
        show()
        rowMenu(rule, "rule-action-turn")
        waitUntil("it is off") { store.byId(rule.id)?.enabled == false }
        compose.waitFor("the sheet goes") { compose.gone("Copy as text") }
        node("rule-${rule.id}").performTouchInput { longClick() }
        for (word in listOf("Edit", "Run now", "Turn on", "Copy as text", "Delete")) compose.waitForText(word)
        tap("rule-action-edit")
        compose.waitForText("Edit rule")
        assertEquals(rule.id, vm.sheet.value?.id)
    }

    /** Delete takes the rule away and says so; Undo puts it back where it was. */
    @Test
    fun deleteHasUndo() {
        val first = add(RuleKind.HEADSET, "torch on")
        val second = add(RuleKind.UNLOCK, "torch off")
        show()
        rowMenu(first, "rule-action-delete")
        waitUntil("it is gone") { store.all().map { it.id } == listOf(second.id) }
        compose.waitForText("Deleted rule: a headset connects")
        compose.onNodeWithText("Undo").performClick()
        waitUntil("it is back, first") { store.all().map { it.id } == listOf(first.id, second.id) }
    }

    /** What is typed in the sheet comes back in a new process, from the saved state. */
    @Test
    fun aStoppedProcessKeepsTheSheet() {
        val saved = SavedStateHandle()
        val draft = RuleDraft(kind = RuleKind.TODO, words = "milk", run = "torch on", hours = Hours(LocalTime.of(9, 30)))
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            RulesViewModel(app, saved).apply {
                open(RuleDraft())
                change(draft)
            }
            assertEquals(draft, RulesViewModel(app, saved).sheet.value)
            RulesViewModel(app, saved).close()
            assertNull(RulesViewModel(app, saved).sheet.value)
        }
    }

    /** The first row lists every event. A notification has an app and words, a headset neither. */
    @Test
    fun anEventIsPickedFromTheList() {
        val sheet = Alone(RuleDraft())
        assertTrue(compose.onAllNodesWithTag("rule-words").fetchSemanticsNodes().isEmpty())
        tap("rule-event")
        for (kind in RuleKind.entries) compose.waitForNode(hasTestTag("rule-event-${kind.name}"))
        tap("rule-event-NOTIFICATION")
        compose.waitFor("it is picked") { sheet.draft.kind == RuleKind.NOTIFICATION }
        compose.waitForText("Any app")
        tap("rule-words")
        node("rule-words").performTextReplacement("arriving")
        node("rule-typed").assertTextContains("when notification has \"arriving\":")
        tap("rule-event")
        tap("rule-event-TODO")
        compose.waitFor("no app for a todo") { compose.gone("Any app") }
        assertEquals("arriving", sheet.draft.words)
    }

    /** Next time… on a notification: its app and words are there, and each chip adds its command. */
    @Test
    fun theChipsOfANotification() {
        val settings = settingsApp()
        val first = RuleDraft(
            kind = RuleKind.NOTIFICATION, app = RuleApp(settings.pkg, settings.label), words = "driver", about = "Your driver is arriving", next = true,
        )
        val sheet = Alone(first)
        compose.waitForText("Next time")
        compose.waitForNode(hasTestTag("rule-chip-open"))
        tap("rule-chip-ring")
        tap("rule-chip-tts")
        tap("rule-chip-remind")
        // A second tap adds nothing.
        tap("rule-chip-ring")
        val line = "ring normal && tts \"Your driver is arriving\" && remind 10m Your driver is arriving"
        assertEquals(line, sheet.draft.run)
        node("rule-run").performTextReplacement("")
        tap("rule-chip-open")
        assertTrue(sheet.draft.run, sheet.draft.run.startsWith("open "))
        node("rule-save").performClick()
        waitUntil("it is handed over") { sheet.saved.size == 1 }
        assertEquals(RuleEvent(RuleKind.NOTIFICATION, first.app, "driver"), sheet.saved.single().on)
    }

    /** After… is until midnight, Between… asks for two times, and Any time takes both away. */
    @Test
    fun theHours() {
        val sheet = Alone(RuleDraft(run = "torch on"))
        node("rule-any-time").performScrollTo().assertIsSelected()
        tap("rule-after")
        compose.waitForNode(hasTestTag("rule-time-ok"))
        node("rule-time-ok").performClick()
        compose.waitForText("Until midnight")
        assertEquals(Hours(LocalTime.of(22, 0)), sheet.draft.hours)
        node("rule-after").assertIsSelected().assertTextContains("After ${RuleWords.clock(LocalTime.of(22, 0), clock24)}")
        tap("rule-between")
        compose.waitForNode(hasTestTag("rule-time-next"))
        node("rule-time-next").performClick()
        compose.waitForNode(hasTestTag("rule-time-ok"))
        node("rule-time-ok").performClick()
        compose.waitFor("both times") { sheet.draft.hours == Hours(LocalTime.of(22, 0), LocalTime.of(6, 0)) }
        compose.waitFor("no more until midnight") { compose.gone("Until midnight") }
        node("rule-between").assertIsSelected()
        tap("rule-any-time")
        assertNull(sheet.draft.hours)
    }

    /** Between two times that are the same is no time at all: the sheet says so, and the hours stay as they were. */
    @Test
    fun twoTimesThatAreTheSame() {
        val sheet = Alone(RuleDraft(run = "torch on", hours = Hours(LocalTime.of(6, 0))))
        tap("rule-between")
        compose.waitForNode(hasTestTag("rule-time-next"))
        node("rule-time-next").performClick()
        compose.waitForNode(hasTestTag("rule-time-ok"))
        node("rule-time-ok").performClick()
        compose.waitForText("The two times are the same")
        assertEquals(Hours(LocalTime.of(6, 0)), sheet.draft.hours)
    }

    /** A command a rule can't run is said under the field, and nothing is saved. The words go once the command changes. */
    @Test
    fun aRefusedCommandSaysWhy() {
        val why = "A rule can't delete"
        val sheet = Alone(RuleDraft(run = "clear")) { if (it == "clear") why else null }
        node("rule-save").performClick()
        compose.waitForText(why)
        assertTrue(sheet.saved.isEmpty())
        tap("rule-chip-torch")
        compose.waitFor("the words go") { compose.gone(why) }
        assertEquals(RuleCommands.with("clear", RuleCommands.TORCH_ON), sheet.draft.run)
        node("rule-save").performClick()
        waitUntil("it is handed over") { sheet.saved.size == 1 }
    }

    /** Over home: a rule in the state shows the sheet, its button hands the rule over and closes it. */
    @Test
    fun theSheetOverHome() {
        val state = mutableStateOf<RuleDraft?>(null)
        val saved = mutableListOf<KolahalRule>()
        compose.setContent { RuleSheetOverHome(state) { saved += it } }
        compose.runOnIdle { state.value = RuleDraft(run = "torch on", next = true) }
        compose.waitForText("Next time")
        node("rule-save").performClick()
        waitUntil("it is handed over") { saved.size == 1 }
        compose.runOnIdle { assertNull(state.value) }
        assertEquals(KolahalRule(on = RuleEvent(RuleKind.HEADSET), run = "torch on"), saved.single())
    }
}
