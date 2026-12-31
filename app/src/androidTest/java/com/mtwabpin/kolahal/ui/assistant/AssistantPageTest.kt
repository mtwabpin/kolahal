// REVIEWED: no
package com.mtwabpin.kolahal.ui.assistant

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mtwabpin.kolahal.ConfigReset
import com.mtwabpin.kolahal.assistant.AnswerTexts
import com.mtwabpin.kolahal.assistant.Anthropic
import com.mtwabpin.kolahal.assistant.AssistantKeys
import com.mtwabpin.kolahal.assistant.Conversation
import com.mtwabpin.kolahal.assistant.ConversationStore
import com.mtwabpin.kolahal.assistant.Entry
import com.mtwabpin.kolahal.assistant.Google
import com.mtwabpin.kolahal.assistant.Kind
import com.mtwabpin.kolahal.assistant.KvShelf
import com.mtwabpin.kolahal.assistant.OpenAi
import com.mtwabpin.kolahal.assistant.Problem
import com.mtwabpin.kolahal.assistant.Role
import com.mtwabpin.kolahal.assistant.Services
import com.mtwabpin.kolahal.assistant.Shelf
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.ui.theme.KolahalTheme
import com.mtwabpin.kolahal.ui.theme.Term
import com.mtwabpin.kolahal.ui.theme.schemeFrom
import com.mtwabpin.kolahal.waitFor
import com.mtwabpin.kolahal.waitForNode
import com.mtwabpin.kolahal.waitForText
import com.mtwabpin.kolahal.withAnimations
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** The Assistant's page with a fake service: the thread, rich and plain answers, rejected ones, history and keys. */
@RunWith(AndroidJUnit4::class)
class AssistantPageTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val configReset = ConfigReset()

    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as Application
    private val config = Config.get(app)
    private val keys = AssistantKeys(app)
    private val store = ConversationStore(KvShelf(app))
    private var settingsOpened = 0

    /** The reports' drafts the page opened: subject and text. */
    private val mailed = mutableListOf<Pair<String, String>>()
    private lateinit var focusManager: androidx.compose.ui.focus.FocusManager

    @Before
    fun setUp() {
        store.deleteAll()
        Services.ALL.forEach { keys.set(it, null) }
        keys.set(Anthropic, "test-key-anthropic")
    }

    @After
    fun tearDown() {
        store.deleteAll()
        Services.ALL.forEach { keys.set(it, null) }
    }

    // Without the keyboard's inset: the keyboard comes up in an animation, which moves the key card's Save
    // as a click lands, and the click is missed.
    // [visible] false takes the page away, as leaving it does. [width] and [fontScale]: a wider phone, a
    // larger font.
    private fun show(asker: FakeAsker, width: Dp = 360.dp, fontScale: Float? = null, visible: () -> Boolean = { true }) {
        compose.setContent {
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            KolahalTheme {
                val density = LocalDensity.current
                CompositionLocalProvider(LocalDensity provides if (fontScale == null) density else Density(density.density, fontScale)) {
                    Box(Modifier.size(width, 720.dp).consumeWindowInsets(WindowInsets.ime)) {
                        if (visible()) AssistantPage(config, onSettings = { settingsOpened++ }, asker = asker, mail = { subject, body ->
                            mailed += subject to body
                            true
                        })
                    }
                }
            }
        }
    }

    private val picker get() = compose.onNodeWithTag("assistant-picker")

    private val thread get() = compose.onNodeWithTag("assistant-thread")

    private fun ask(text: String) {
        compose.onNodeWithTag("assistant-ask").performTextInput(text)
        compose.onNodeWithTag("assistant-send").performClick()
        // The keyboard away, so the thread has the page's height and the answer shows on it.
        compose.runOnUiThread { focusManager.clearFocus() }
    }

    /** What the clipboard holds, read on the main thread. */
    private fun clipboard(): String? {
        var copied: String? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            copied = app.getSystemService(android.content.ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString()
        }
        return copied
    }

    private fun waitIdle(asker: FakeAsker, n: Int) {
        compose.waitFor("asked $n times") { asker.asked.size == n }
        compose.waitFor("not answered $n times", ms = 10_000) { asker.answered == n }
        // The answer is drawn on the main thread after it comes back.
        compose.waitForIdle()
    }

    /** A question, its drawn answer; a follow-up that changes it shows it once, changed, where it was. */
    @Test
    fun aRichAnswerIsDrawnAndChangedInPlace() {
        val asker = FakeAsker({ Answers.DASHBOARD }, { Answers.DASHBOARD_TITLE })
        show(asker)
        compose.onNodeWithText(sentLine(Anthropic)).assertIsDisplayed()
        ask("How much energy did we use?")
        waitIdle(asker, 1)
        compose.waitForText("Home energy this week")
        thread.performScrollToIndex(0)
        compose.onNodeWithText("How much energy did we use?").assertExists()
        compose.onNodeWithTag("surface s1").assertExists()
        compose.onNodeWithText("Heat pump").assertExists()
        val first = asker.asked[0]
        assertEquals(Anthropic, first.service)
        assertEquals(Anthropic.default, first.model)
        assertTrue(first.json)
        assertTrue("A2UI" in first.system)
        assertEquals(listOf(Role.USER), first.turns.map { it.role })

        ask("Change the title")
        waitIdle(asker, 2)
        compose.waitForText("Home energy, updated")
        compose.onNodeWithText("Changed the answer above").assertExists()
        assertEquals(1, compose.onAllNodesWithTag("surface s1").fetchSemanticsNodes().size)
        // The whole conversation went with the follow-up, the answer as it came.
        assertEquals(listOf(Role.USER, Role.ASSISTANT, Role.USER), asker.asked[1].turns.map { it.role })
        assertEquals(Answers.DASHBOARD, asker.asked[1].turns[1].text)
    }

    /** With rich answers off, the model is asked for text, and its Markdown shows as text. */
    @Test
    fun aPlainAnswerIsText() {
        config.set(Keys.ASSISTANT_RICH, "off")
        config.set(Keys.ASSISTANT_INSTRUCTIONS, "Answer like a pirate")
        val asker = FakeAsker({ "Here are **two** ideas:\n- a walk\n- a book" })
        show(asker)
        ask("Ideas for Sunday?")
        waitIdle(asker, 1)
        thread.performScrollToKey("item1")
        compose.waitForNode(hasTestTag("assistant-text") and hasText("two", substring = true), ms = 10_000)
        compose.onNodeWithText("a walk", substring = true).assertExists()
        assertFalse(asker.asked[0].json)
        assertFalse("A2UI" in asker.asked[0].system)
        assertTrue(asker.asked[0].system.endsWith("Answer like a pirate"))
    }

    /** Copy under a rich answer gives its words; a long-press on a question gives Copy for the question. */
    @Test
    fun copyGivesARichAnswersWordsAndTheQuestion() {
        val asker = FakeAsker({ Answers.COMPARISON })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitForText("Train or car to the coast")
        compose.onNodeWithContentDescription("Copy").performClick()
        compose.waitFor("the answer isn't copied") { clipboard() == AnswerTexts.of(Answers.COMPARISON) }
        assertTrue(clipboard().orEmpty().startsWith("Train or car to the coast\nTrain\n2 h 10 m"))

        thread.performScrollToIndex(0)
        compose.onNodeWithText("Train or car?").performTouchInput { longClick() }
        compose.waitForText("Copy")
        compose.onNodeWithText("Copy").performClick()
        compose.waitFor("the question isn't copied") { clipboard() == "Train or car?" }
    }

    /** Copy under a plain answer gives its Markdown as it came. */
    @Test
    fun copyGivesAPlainAnswerAsItCame() {
        config.set(Keys.ASSISTANT_RICH, "off")
        val asker = FakeAsker({ "Here are **two** ideas:\n- a walk\n- a book" })
        show(asker)
        ask("Ideas for Sunday?")
        waitIdle(asker, 1)
        compose.waitForNode(hasTestTag("assistant-text"), ms = 10_000)
        compose.onNodeWithContentDescription("Copy").performClick()
        compose.waitFor("the answer isn't copied") { clipboard() == "Here are **two** ideas:\n- a walk\n- a book" }
    }

    /**
     * Report under an answer is done in the app (Play's AI-Generated Content policy): a reason, a note, and Report
     * marks the answer Reported and keeps the report with it in the conversation, with no draft opened. The email is
     * an extra: with its switch on, Report opens a draft with the reason, the note, the question and the answer.
     * Cancel does neither.
     */
    @Test
    fun reportIsKeptInTheAppAndEmailedOnlyWhenAsked() {
        val asker = FakeAsker({ Answers.COMPARISON })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitForText("Train or car to the coast")
        compose.waitFor("not kept") { store.list().size == 1 }
        val id = store.list().single().id
        compose.onNodeWithContentDescription("Report").performClick()
        compose.waitForText("Report this answer")
        compose.onNodeWithText(AnswerReport.KEPT).assertExists()
        compose.onNodeWithText(AnswerReport.EMAIL).assertIsOff()
        compose.onNodeWithText("Wrong or misleading").performClick()
        compose.onNodeWithTag("report-note").performTextInput("The prices are old")
        compose.onNodeWithText("Report").performClick()
        compose.waitForText("Reported")
        compose.waitFor("the report isn't kept") {
            store.load(id)?.entries?.lastOrNull()?.reported == "Wrong or misleading: The prices are old"
        }
        assertTrue("no email without the switch", mailed.isEmpty())

        compose.onNodeWithContentDescription("Report").performClick()
        compose.waitForText("Report this answer")
        compose.onNodeWithText("Cancel").performClick()
        compose.waitFor("the dialog stays") { compose.onAllNodesWithText("Report this answer").fetchSemanticsNodes().isEmpty() }
        assertTrue(mailed.isEmpty())

        compose.onNodeWithContentDescription("Report").performClick()
        compose.waitForText("Report this answer")
        compose.onNodeWithText(AnswerReport.SENT).assertExists()
        compose.onNodeWithText(AnswerReport.EMAIL).performClick()
        compose.onNodeWithText(AnswerReport.EMAIL).assertIsOn()
        compose.onNodeWithTag("report-note").performTextInput("Old prices")
        compose.onNodeWithText("Report").performClick()
        compose.waitFor("no draft") { mailed.size == 1 }
        val (subject, body) = mailed.single()
        assertEquals(AnswerReport.SUBJECT, subject)
        assertTrue(body, body.startsWith("Reason: Offensive or harmful\nNote: Old prices\nService: Claude\nModel: Sonnet (${Anthropic.default})"))
        assertTrue(body, "Question:\nTrain or car?\n\nAnswer:\nTrain or car to the coast\n" in body)
        assertFalse("test-key-anthropic" in body)
    }

    /** Keeps what the page would start, as the page's own window. */
    private class Starting(base: Context) : ContextWrapper(base) {
        val started = mutableListOf<Intent>()
        override fun startActivity(intent: Intent) {
            started += intent
        }
    }

    /** The report's draft opens from the page's window: Android refuses one from the application's context. */
    @Test
    fun theReportsDraftOpensFromThePagesWindow() {
        val asker = FakeAsker({ Answers.COMPARISON })
        lateinit var window: Starting
        compose.setContent {
            focusManager = androidx.compose.ui.platform.LocalFocusManager.current
            val here = LocalContext.current
            window = remember(here) { Starting(here) }
            KolahalTheme {
                CompositionLocalProvider(LocalContext provides window) {
                    Box(Modifier.size(360.dp, 720.dp).consumeWindowInsets(WindowInsets.ime)) {
                        AssistantPage(config, onSettings = {}, asker = asker)
                    }
                }
            }
        }
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitForText("Train or car to the coast")
        compose.onNodeWithContentDescription("Report").performClick()
        compose.waitForText("Report this answer")
        compose.onNodeWithText(AnswerReport.EMAIL).performClick()
        compose.onNodeWithText("Report").performClick()
        compose.waitFor("no draft") { window.started.size == 1 }
        assertEquals(Intent.ACTION_SENDTO, window.started.single().action)
    }

    /** A reported answer still says Reported when its conversation is opened again from the history. */
    @Test
    fun aReportComesBackWithItsConversation() {
        val asker = FakeAsker({ Answers.COMPARISON })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitFor("not kept") { store.list().size == 1 }
        val id = store.list().single().id
        compose.onNodeWithContentDescription("Report").performClick()
        compose.waitForText("Report this answer")
        compose.onNodeWithText("Report").performClick()
        compose.waitFor("the report isn't kept") { store.load(id)?.entries?.lastOrNull()?.reported == "Offensive or harmful" }

        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.waitFor("Reported stays") { compose.onAllNodesWithText("Reported").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("conversation $id"))
        compose.onNodeWithTag("conversation $id").performClick()
        compose.waitForText("Train or car to the coast")
        compose.waitForText("Reported")
        assertTrue(mailed.isEmpty())
    }

    /** In a plain answer, a fenced block shows as code with its own Copy, and a table's columns line up. */
    @Test
    fun codeBlocksAndTablesInAPlainAnswer() {
        config.set(Keys.ASSISTANT_RICH, "off")
        val asker = FakeAsker({ "Use:\n\n```bash\ngit reset --soft HEAD~1\n```\n\n| Command | Keeps |\n|---|---|\n| --soft | yes |" })
        show(asker)
        ask("Undo a commit?")
        waitIdle(asker, 1)
        compose.waitForNode(hasTestTag("assistant-code"), ms = 10_000)
        compose.onNodeWithText("git reset --soft HEAD~1").assertExists()
        compose.onNodeWithText("```", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Copy code").performClick()
        compose.waitFor("the code isn't copied") { clipboard() == "git reset --soft HEAD~1" }
        compose.onNodeWithTag("assistant-table").assertTextEquals("Command  Keeps\n──────────────\n--soft   yes")
    }

    /** An answer that isn't A2UI, and one the renderer rejects: each is said, with the answer as it came, and the page goes on. */
    @Test
    fun aRejectedAnswerIsShownNotACrash() {
        val asker = FakeAsker({ "Sorry, I can only answer in words." }, { Answers.UNKNOWN_COMPONENT }, { Answers.LIST })
        show(asker)
        ask("First")
        waitIdle(asker, 1)
        compose.waitForText("The answer isn't one the app can draw")
        compose.onNodeWithText("Sorry, I can only answer in words.").assertExists()
        ask("Second")
        waitIdle(asker, 2)
        compose.waitForText("The answer couldn't be drawn", substring = true)
        // What the renderer said goes to the model with the next question.
        ask("Third")
        waitIdle(asker, 3)
        assertTrue(asker.asked[2].turns.last().text.contains("\"error\""))
        // A list of cards with a list inside: drawn whole, inside the scrolling thread.
        compose.waitForText("Three easy dinners")
        compose.onNodeWithText("Zest the lemon first").assertExists()
    }

    /** A service's error reads plainly; a wrong key offers to enter another. */
    @Test
    fun aWrongKeyAsksForAnother() {
        val asker = FakeAsker({ throw Anthropic.fail(Problem.BAD_KEY) })
        show(asker)
        ask("Hello")
        waitIdle(asker, 1)
        compose.waitForText("Anthropic didn't accept the API key")
        compose.onNodeWithText("Enter another key").performClick()
        compose.waitForNode(hasTestTag("assistant-key"))
        // The question that failed isn't part of the conversation: the next one goes alone.
        asker.add { Answers.DASHBOARD }
        ask("Again")
        waitIdle(asker, 2)
        assertEquals(1, asker.asked[1].turns.size)
    }

    /**
     * A failed question says "Not sent", and Try again sends it again: a second failure takes the first
     * card's place, and the answer takes the last one's. The question goes alone each time.
     */
    @Test
    fun tryAgainSendsTheQuestionAgain() {
        val asker = FakeAsker({ throw Anthropic.fail(Problem.OFFLINE) }, { throw Anthropic.fail(Problem.OFFLINE) }, { Answers.DASHBOARD })
        show(asker)
        ask("How much energy did we use?")
        waitIdle(asker, 1)
        compose.waitForText("Couldn't reach Claude")
        compose.onNodeWithText("Not sent").assertExists()
        compose.onNodeWithText("Try again").performClick()
        waitIdle(asker, 2)
        compose.waitForText("Couldn't reach Claude")
        assertEquals(1, compose.onAllNodesWithText("Couldn't reach Claude").fetchSemanticsNodes().size)
        compose.onNodeWithText("Try again").performClick()
        waitIdle(asker, 3)
        compose.waitForText("Home energy this week")
        assertTrue(compose.onAllNodesWithText("Couldn't reach Claude").fetchSemanticsNodes().isEmpty())
        assertTrue(compose.onAllNodesWithText("Not sent").fetchSemanticsNodes().isEmpty())
        assertEquals(1, compose.onAllNodesWithText("How much energy did we use?").fetchSemanticsNodes().size)
        assertEquals(listOf(1, 1, 1), asker.asked.map { it.turns.size })
    }

    /** An answer that can't be drawn has Try again too: it is taken back, and its question goes again alone. */
    @Test
    fun tryAgainAsksAgainForAnAnswerThatCantBeDrawn() {
        val asker = FakeAsker({ "Sorry, I can only answer in words." }, { Answers.DASHBOARD })
        show(asker)
        ask("How much energy did we use?")
        waitIdle(asker, 1)
        compose.waitForText("The answer isn't one the app can draw")
        compose.onNodeWithText("Try again").performClick()
        waitIdle(asker, 2)
        compose.waitForText("Home energy this week")
        assertEquals(listOf(Role.USER), asker.asked[1].turns.map { it.role })
        assertTrue(compose.onAllNodesWithText("The answer isn't one the app can draw").fetchSemanticsNodes().isEmpty())
    }

    /** A wrong key isn't something Try again fixes: the card has no such button. */
    @Test
    fun noTryAgainForAWrongKey() {
        show(FakeAsker({ throw Anthropic.fail(Problem.BAD_KEY) }))
        ask("Hello")
        compose.waitForText("Anthropic didn't accept the API key")
        compose.onNodeWithText("Not sent").assertExists()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }

    /**
     * Without a key, the page asks for one, says where to get it, and Ask waits for it: saving it is all
     * it takes.
     */
    @Test
    fun withoutAKeyThePageAsksForOne() {
        keys.set(Anthropic, null)
        show(FakeAsker())
        compose.waitForNode(hasTestTag("assistant-key"))
        compose.onNodeWithText("Anthropic API key").assertExists()
        compose.onNodeWithTag("assistant-key-page").assertTextEquals("Get a key at platform.claude.com")
        compose.onNodeWithTag("assistant-ask").performTextInput("Hello")
        compose.onNodeWithTag("assistant-send").assertIsNotEnabled()
        compose.onNodeWithTag("assistant-key").performTextInput("sk-test-0000")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("the key isn't saved", ms = 10_000) { keys.has(Anthropic) }
        compose.waitFor("the key field stays", ms = 10_000) { compose.onAllNodesWithTag("assistant-key").fetchSemanticsNodes().isEmpty() }
        assertTrue(keys.has(Anthropic))
        assertEquals(listOf(Anthropic.host), keys.saved(Anthropic)?.hosts)
        compose.waitFor("Ask waits still") { runCatching { compose.onNodeWithTag("assistant-send").assertIsEnabled() }.isSuccess }
    }

    /**
     * A key saved or removed in Settings, a window of its own over home, where the page stays: the page asks
     * for a key, or lets Ask go, without being opened again.
     */
    @Test
    fun aKeyWrittenInSettingsIsNoticed() {
        fun keyCards() = compose.onAllNodesWithTag("assistant-key").fetchSemanticsNodes().size
        show(FakeAsker())
        compose.onNodeWithTag("assistant-ask").performTextInput("Hello")
        compose.waitFor("Ask waits with a key saved") { runCatching { compose.onNodeWithTag("assistant-send").assertIsEnabled() }.isSuccess }
        // As the bin in Settings' API keys removes it, and its dialog saves it.
        kotlinx.coroutines.runBlocking { keys.write(Anthropic, null) }
        compose.waitFor("no key asked for", ms = 10_000) { keyCards() == 1 }
        compose.onNodeWithTag("assistant-send").assertIsNotEnabled()
        kotlinx.coroutines.runBlocking { keys.write(Anthropic, "test-key-another") }
        compose.waitFor("the key field stays", ms = 10_000) { keyCards() == 0 }
        compose.waitFor("Ask waits still") { runCatching { compose.onNodeWithTag("assistant-send").assertIsEnabled() }.isSuccess }
    }

    /**
     * Enter another key asks for the key of the service that refused it, also once another service is chosen,
     * and choosing another puts the card away: a key typed there never takes the place of a good one.
     */
    @Test
    fun enterAnotherKeyIsForTheServiceThatFailed() {
        fun keyCards() = compose.onAllNodesWithTag("assistant-key").fetchSemanticsNodes().size
        fun choose(service: String, model: String) {
            picker.performClick()
            compose.waitForNode(hasTestTag("model $service $model"))
            compose.onNodeWithTag("model $service $model").performClick()
            compose.waitFor("not switched") { config[Keys.ASSISTANT_SERVICE] == service }
            compose.waitFor("the picker stays open") { compose.onAllNodesWithTag("model $service $model").fetchSemanticsNodes().isEmpty() }
        }
        keys.set(Google, "test-key-google")
        config.set(Keys.ASSISTANT_SERVICE, "google")
        show(FakeAsker({ throw Google.fail(Problem.BAD_KEY) }))
        ask("Hello")
        compose.waitForText("Enter another key")
        compose.onNodeWithText("Enter another key").performClick()
        compose.waitForText("Google API key")
        // Claude has its key: no card for it.
        choose("anthropic", Anthropic.default)
        compose.waitFor("the card stays", ms = 10_000) { keyCards() == 0 }
        // The failure above is still Gemini's.
        compose.onNodeWithText("Enter another key").performClick()
        compose.waitFor("no key card", ms = 10_000) { keyCards() == 1 }
        compose.onNodeWithText("Google API key").assertExists()
        compose.onNodeWithTag("assistant-key").performTextInput("test-key-google-2")
        compose.onNodeWithText("Save").performClick()
        compose.waitFor("the key isn't saved", ms = 10_000) { keys.saved(Google)?.value == "test-key-google-2" }
        compose.waitFor("the key field stays", ms = 10_000) { keyCards() == 0 }
        assertEquals("test-key-anthropic", keys.saved(Anthropic)?.value)
    }

    /**
     * The keyboard down and the title row back: while the keyboard comes up the title row closes and the bar
     * moves, in the keyboard's own time, so a measure or a picture then is of a bar in motion.
     */
    private fun keyboardDown() {
        compose.runOnUiThread { focusManager.clearFocus() }
        compose.waitFor("the title row isn't back", ms = 10_000) {
            compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    /**
     * The Ask bar is one container, as Todo's composer is: the text and the round Ask at its right end
     * inside it, the text as high as the container at one line, the two on one center line.
     */
    @Test
    fun theTextAndAskAreOneContainer() {
        show(FakeAsker())
        compose.waitForNode(hasTestTag("assistant-ask-bar"))
        compose.onNodeWithTag("assistant-ask").performTextInput("Train or car?")
        keyboardDown()
        val box =compose.onNodeWithTag("assistant-ask-bar").fetchSemanticsNode().boundsInRoot
        val field = compose.onNodeWithTag("assistant-ask").fetchSemanticsNode().boundsInRoot
        val ask = compose.onNodeWithTag("assistant-send").fetchSemanticsNode().boundsInRoot
        val min = with(compose.density) { 56.dp.toPx() }
        assertTrue("the bar is ${box.height} high, under 56 dp", box.height >= min - 1f)
        listOf("the text" to field, "Ask" to ask).forEach { (what, b) ->
            assertTrue(
                "$what ($b) isn't inside the bar ($box)",
                b.left >= box.left - 1f && b.right <= box.right + 1f && b.top >= box.top - 1f && b.bottom <= box.bottom + 1f,
            )
        }
        assertEquals("the text isn't the bar's height", box.height, field.height, 1f)
        assertTrue("Ask isn't right of the text", ask.left >= field.right - 1f)
        assertTrue("Ask isn't at the bar's right end", box.right - ask.right < with(compose.density) { 8.dp.toPx() })
        assertEquals("Ask isn't round", ask.width, ask.height, 1f)
        assertEquals("the parts aren't on one line", box.center.y, field.center.y, 2f)
        assertEquals("the parts aren't on one line", box.center.y, ask.center.y, 2f)
    }

    /**
     * Ask, ready (words and a key), draws its send icon in the theme's on-color for the accent
     * (`onPrimary`), not in the text color around it.
     */
    @Test
    fun askDrawsItsIconInTheAccentsOnColor() {
        show(FakeAsker())
        compose.waitForNode(hasTestTag("assistant-ask-bar"))
        compose.onNodeWithTag("assistant-ask").performTextInput("Train or car?")
        keyboardDown()
        val ask = compose.onNodeWithTag("assistant-send")
        ask.assertIsEnabled()
        val scheme = schemeFrom(Term.palette)
        val image = ask.captureToImage().toPixelMap()
        fun count(color: Color) = (0 until image.height).sumOf { y ->
            (0 until image.width).count { x -> near(image[x, y], color) }
        }
        val icon = count(scheme.onPrimary)
        assertTrue("no icon pixels in onPrimary ${scheme.onPrimary}", icon > 20)
        if (!near(scheme.onPrimary, Term.palette.fg)) {
            assertEquals("icon pixels in the text color", 0, count(Term.palette.fg))
        }
    }

    private fun near(a: Color, b: Color) =
        abs(a.red - b.red) < 0.03f && abs(a.green - b.green) < 0.03f && abs(a.blue - b.blue) < 0.03f

    /** The title row's button names the service and model in use, in full where there is room. */
    @Test
    fun theButtonNamesTheServiceAndModel() {
        config.set(Keys.ASSISTANT_MODEL, "claude-opus-5-5")
        show(FakeAsker(), width = 600.dp)
        picker.assertTextEquals("Claude · Opus")
        picker.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Claude · Opus"))
        picker.assert(hasContentDescription(PICKER_LABEL))
        assertTitleWhole()
    }

    /**
     * At 360 dp, with the three icons beside it, the button names the model alone: the full words
     * would crowd the title. A screen reader hears both still.
     */
    @Test
    fun atThreeSixtyTheButtonNamesTheModel() {
        config.set(Keys.ASSISTANT_MODEL, "claude-opus-5-5")
        show(FakeAsker())
        compose.onNodeWithContentDescription("Earlier conversations").assertExists()
        picker.assertTextEquals("Opus")
        picker.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Claude · Opus"))
        assertTitleWhole()
    }

    /** The title on one line, whole. */
    private fun assertTitleWhole() {
        val layouts = mutableListOf<TextLayoutResult>()
        compose.onNodeWithText("Assistant").performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
        assertFalse(layouts.single().hasVisualOverflow)
    }

    /**
     * The title row's button opens one card with every service's models at once, in columns, the one
     * in use selected; a model of another service switches both, and the next question goes to it.
     */
    @Test
    fun thePickerSwitchesServiceAndModel() {
        keys.set(Google, "test-key-google")
        val asker = FakeAsker({ Answers.DASHBOARD })
        config.set(Keys.ASSISTANT_MODEL, "claude-opus-5-5")
        show(asker)
        picker.performClick()
        // Every service's models are shown, side by side, without scrolling; the one in use selected.
        compose.waitForNode(hasTestTag("assistant-models"))
        for (s in Services.ALL) {
            compose.onNodeWithText(s.name).assertIsDisplayed()
            for (m in s.models) compose.onNodeWithTag("model ${s.id} ${m.id}").assertIsDisplayed()
        }
        compose.onAllNodesWithTag("service anthropic").assertCountEquals(0)
        val claude = compose.onNodeWithTag("model anthropic claude-opus-5-5").fetchSemanticsNode().boundsInRoot
        val gemini = compose.onNodeWithTag("model google ${Google.models[0].id}").fetchSemanticsNode().boundsInRoot
        assertTrue("not in columns: $claude, $gemini", gemini.left >= claude.right - 1f)
        compose.onNodeWithTag("model anthropic claude-opus-5-5").assertIsSelected()
        val flash = Google.models[1]
        compose.onNodeWithTag("model google ${flash.id}").performClick()
        compose.waitFor("not switched") { config[Keys.ASSISTANT_SERVICE] == "google" }
        assertEquals(flash.id, config[Keys.ASSISTANT_MODEL])
        compose.waitFor("the picker stays open") { compose.onAllNodesWithTag("model google ${flash.id}").fetchSemanticsNodes().isEmpty() }
        picker.performClick()
        compose.waitForNode(hasTestTag("model google ${flash.id}"))
        compose.onNodeWithTag("model google ${flash.id}").assertIsSelected()
        compose.onNodeWithTag("model anthropic claude-opus-5-5").assertIsNotSelected()
        compose.onNodeWithTag("model google ${flash.id}").performClick()
        compose.waitFor("the picker stays open") { compose.onAllNodesWithTag("model google ${flash.id}").fetchSemanticsNodes().isEmpty() }
        ask("Hi")
        waitIdle(asker, 1)
        assertEquals(Google, asker.asked[0].service)
        assertEquals(flash.id, asker.asked[0].model)
        compose.onNodeWithContentDescription("Assistant settings").performClick()
        assertEquals(1, settingsOpened)
    }

    /**
     * After a switch, the answer says which service and model wrote it, once: the next answer from the
     * same one doesn't. Each answer is kept with its own, so the conversation opens the same way.
     */
    @Test
    fun anAnswerSaysWhoWroteItWhenThatChanges() {
        keys.set(Google, "test-key-google")
        config.set(Keys.ASSISTANT_RICH, "off")
        val asker = FakeAsker({ "One" }, { "Two" }, { "Three" })
        show(asker)
        ask("First")
        waitIdle(asker, 1)
        compose.waitForText("One", ms = 10_000)
        compose.onNodeWithTag("assistant-by").assertDoesNotExist()

        picker.performClick()
        val flash = Google.models[1]
        compose.waitForNode(hasTestTag("model google ${flash.id}"))
        compose.onNodeWithTag("model google ${flash.id}").performClick()
        compose.waitFor("not switched") { config[Keys.ASSISTANT_SERVICE] == "google" }
        ask("Second")
        waitIdle(asker, 2)
        compose.waitForText("Two", ms = 10_000)
        compose.onNodeWithTag("assistant-by").assertTextEquals("Gemini · ${flash.name}")
        ask("Third")
        waitIdle(asker, 3)
        compose.waitForText("Three", ms = 10_000)
        compose.onAllNodesWithTag("assistant-by").assertCountEquals(1)

        compose.waitFor("not kept") { store.list().singleOrNull()?.let { store.load(it.id)?.entries?.size } == 6 }
        val kept = store.load(store.list().single().id)!!
        assertEquals(
            listOf(Anthropic.id, null, Google.id, null, Google.id),
            kept.entries.drop(1).map { it.service },
        )
        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("conversation ${kept.id}"))
        compose.onNodeWithTag("conversation ${kept.id}").performClick()
        compose.waitForText("Three", ms = 10_000)
        thread.performScrollToIndex(0)
        compose.onAllNodesWithTag("assistant-by").assertCountEquals(1)
    }

    /** A service with no key is in the picker too: picking it asks for its key, as its chip did. */
    @Test
    fun aServiceWithoutAKeyIsPickedAndAsksForOne() {
        show(FakeAsker())
        picker.performClick()
        compose.waitForNode(hasTestTag("model openai ${OpenAi.default}"))
        compose.onNodeWithTag("model openai ${OpenAi.default}").performClick()
        compose.waitFor("not switched") { config[Keys.ASSISTANT_SERVICE] == "openai" }
        compose.waitForNode(hasTestTag("assistant-key"))
        compose.onNodeWithText("OpenAI API key").assertExists()
    }

    /** A model typed in Settings is one more choice of its service, checked. */
    @Test
    fun aTypedModelIsOneMoreChoice() {
        config.set(Keys.ASSISTANT_MODEL, "claude-newer-9")
        show(FakeAsker())
        picker.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Claude · claude-newer-9"))
        picker.performClick()
        compose.waitForNode(hasTestTag("model anthropic claude-newer-9"))
        compose.onNodeWithTag("model anthropic claude-newer-9").assertIsSelected().assertIsDisplayed()
        // Under Claude's own models, in its column: the card is not the short menu.
        compose.waitForNode(hasTestTag("assistant-models"))
        val typed = compose.onNodeWithTag("model anthropic claude-newer-9").fetchSemanticsNode().boundsInRoot
        val haiku = compose.onNodeWithTag("model anthropic claude-haiku-5-5").fetchSemanticsNode().boundsInRoot
        assertTrue("not under Haiku: $typed, $haiku", typed.top >= haiku.bottom - 1f && typed.left == haiku.left)
    }

    /**
     * When the columns won't fit, here at a larger font (1.5), the button opens the short menu: the
     * services as a connected row, the one in use on, and only its models.
     */
    @Test
    fun aLargerFontGetsTheShortMenu() {
        config.set(Keys.ASSISTANT_MODEL, "claude-opus-5-5")
        show(FakeAsker(), fontScale = 1.5f)
        picker.performClick()
        compose.waitForNode(hasTestTag("assistant-services"))
        compose.onAllNodesWithTag("assistant-models").assertCountEquals(0)
        compose.onNodeWithTag("service anthropic").assertIsOn()
        compose.onNodeWithTag("service google").assertIsOff()
        compose.onNodeWithTag("service openai").assertIsOff()
        for (m in Anthropic.models) compose.onNodeWithTag("model anthropic ${m.id}").assertIsDisplayed()
        compose.onNodeWithTag("model anthropic claude-opus-5-5").assertIsSelected()
        for (m in Google.models) compose.onNodeWithTag("model google ${m.id}").assertDoesNotExist()
    }

    /**
     * In the short menu a service tap only changes the list, and the menu stays; a model tap picks it,
     * switching both, and closes it. Opened again, it is on the service in use.
     */
    @Test
    fun inTheShortMenuAServiceShowsItsModelsAndAModelPicks() {
        keys.set(Google, "test-key-google")
        config.set(Keys.ASSISTANT_MODEL, "claude-opus-5-5")
        show(FakeAsker(), fontScale = 1.5f)
        picker.performClick()
        compose.waitForNode(hasTestTag("service google"))
        compose.onNodeWithTag("service google").performClick()
        val flash = Google.models[1]
        compose.waitForNode(hasTestTag("model google ${flash.id}"))
        compose.onNodeWithTag("service google").assertIsOn()
        compose.onNodeWithTag("service anthropic").assertIsOff()
        for (m in Anthropic.models) compose.onNodeWithTag("model anthropic ${m.id}").assertDoesNotExist()
        for (m in Google.models) compose.onNodeWithTag("model google ${m.id}").assertIsNotSelected()
        assertEquals("anthropic", config[Keys.ASSISTANT_SERVICE])
        assertEquals("claude-opus-5-5", config[Keys.ASSISTANT_MODEL])

        compose.onNodeWithTag("model google ${flash.id}").performClick()
        compose.waitFor("not switched") { config[Keys.ASSISTANT_SERVICE] == "google" }
        assertEquals(flash.id, config[Keys.ASSISTANT_MODEL])
        compose.waitFor("the menu stays open") { compose.onAllNodesWithTag("assistant-services").fetchSemanticsNodes().isEmpty() }

        picker.performClick()
        compose.waitForNode(hasTestTag("model google ${flash.id}"))
        compose.onNodeWithTag("service google").assertIsOn()
        compose.onNodeWithTag("model google ${flash.id}").assertIsSelected()
    }

    /**
     * A long answer shows from its start, its question at the top, with Scroll to the end, which goes
     * there. Opened again from the list, the conversation starts at its last question.
     */
    @Test
    fun aLongAnswerShowsFromItsStart() {
        config.set(Keys.ASSISTANT_RICH, "off")
        val long = (1..120).joinToString("\n") { "Line $it of the answer" }
        val asker = FakeAsker({ long })
        show(asker)
        ask("Tell me everything")
        waitIdle(asker, 1)
        compose.waitForNode(hasContentDescription("Scroll to the end"), ms = 10_000)
        compose.waitFor("the question isn't in view") {
            runCatching { compose.onNodeWithText("Tell me everything").assertIsDisplayed() }.isSuccess
        }
        compose.onNodeWithContentDescription("Scroll to the end").performClick()
        compose.waitFor("not at the end") { compose.onAllNodesWithContentDescription("Scroll to the end").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Copy").assertIsDisplayed()

        compose.waitFor("not kept") { store.list().size == 1 }
        val id = store.list().single().id
        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("conversation $id"))
        compose.onNodeWithTag("conversation $id").performClick()
        compose.waitFor("the list stays") { compose.onAllNodesWithTag("conversation $id").fetchSemanticsNodes().isEmpty() }
        compose.waitForNode(hasContentDescription("Scroll to the end"), ms = 10_000)
        compose.onNodeWithText("Tell me everything").assertIsDisplayed()
    }

    /**
     * With animations on, a question asked at the end of a thread longer than the page, the keyboard up:
     * when the keyboard goes down during the wait, the title row comes back and the thread gets shorter,
     * and it stays at its end, the wait whole above the Ask field, without Scroll to the end.
     */
    @Test
    fun theWaitStaysInViewWhenTheKeyboardGoesDown() = withAnimations {
        config.set(Keys.ASSISTANT_RICH, "off")
        val long = (1..120).joinToString("\n") { "Line $it of the answer" }
        val gate = CountDownLatch(1)
        val asker = FakeAsker({ long }, {
            gate.await(20, TimeUnit.SECONDS)
            "Nothing more"
        })
        show(asker)
        // The wait, all of it in the thread's frame, and nothing more below it.
        fun waitAtTheEnd(): Boolean {
            val wait = compose.onAllNodesWithTag("assistant-busy").fetchSemanticsNodes().singleOrNull()?.boundsInRoot ?: return false
            val shown = thread.fetchSemanticsNode().boundsInRoot
            return wait.height > 0f && wait.top >= shown.top - 1f && wait.bottom <= shown.bottom + 1f &&
                compose.onAllNodesWithContentDescription("Scroll to the end").fetchSemanticsNodes().isEmpty()
        }
        try {
            ask("Tell me everything")
            waitIdle(asker, 1)
            compose.waitForNode(hasContentDescription("Scroll to the end"), ms = 10_000)
            compose.onNodeWithContentDescription("Scroll to the end").performClick()
            compose.waitFor("not at the end") { compose.onAllNodesWithContentDescription("Scroll to the end").fetchSemanticsNodes().isEmpty() }

            // The next question typed with the keyboard up, and asked: the keyboard stays, the title row away.
            compose.onNodeWithTag("assistant-ask").performClick()
            compose.waitFor("the title row stays", ms = 10_000) {
                compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isEmpty()
            }
            compose.onNodeWithTag("assistant-ask").performTextInput("And then?")
            compose.onNodeWithTag("assistant-send").performClick()
            compose.waitFor("not asked") { asker.asked.size == 2 }
            compose.waitForText("Waiting for Claude", ms = 10_000)
            compose.waitFor("the wait isn't in view at the end, with the keyboard up") { waitAtTheEnd() }

            // The keyboard goes down: the title row comes back over the thread.
            compose.runOnUiThread { focusManager.clearFocus() }
            compose.waitFor("the title row isn't back", ms = 10_000) {
                compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isNotEmpty()
            }
            compose.waitForIdle()
            compose.waitFor("the wait went below the edge as the title row came back") { waitAtTheEnd() }
        } finally {
            gate.countDown()
        }
        waitIdle(asker, 2)
    }

    /**
     * While a question is typed, with the keyboard up, the title row makes room for the thread, the
     * service and model button with it. It comes back when the field lets go of the keyboard.
     */
    @Test
    fun theTitleRowMakesRoomWhileTyping() {
        show(FakeAsker())
        compose.onNodeWithContentDescription("New conversation").assertExists()
        compose.onNodeWithTag("assistant-ask").performClick()
        compose.waitFor("the title row stays", ms = 10_000) {
            compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isEmpty()
        }
        picker.assertDoesNotExist()
        compose.runOnUiThread { focusManager.clearFocus() }
        compose.waitFor("the title row isn't back", ms = 10_000) {
            compose.onAllNodesWithContentDescription("New conversation").fetchSemanticsNodes().isNotEmpty()
        }
    }

    /**
     * A screen reader hears which is which: "You asked: ..." for a question, "Answer from Claude" for an
     * answer, and "Answer from Claude" announced when it arrives.
     */
    @Test
    fun aScreenReaderHearsWhoSaidWhat() {
        config.set(Keys.ASSISTANT_RICH, "off")
        val asker = FakeAsker({ "Hello there" })
        show(asker)
        val arrived = compose.onNodeWithTag("assistant-arrived")
        arrived.assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
        arrived.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        ask("Hi")
        waitIdle(asker, 1)
        compose.waitForText("Hello there", ms = 10_000)
        compose.onNodeWithContentDescription("You asked: Hi").assertExists()
        arrived.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("Answer from Claude")))
        // The answer's text, and the announcement.
        compose.onAllNodesWithContentDescription("Answer from Claude").assertCountEquals(2)
    }

    /** A tap on an answer's button says the button's label in the thread, not its event's name. */
    @Test
    fun aTapSaysTheButtonsLabel() {
        val asker = FakeAsker({ Answers.MORE }, { Answers.DASHBOARD })
        show(asker)
        ask("Dinner ideas?")
        waitIdle(asker, 1)
        compose.waitForText("Show three more", ms = 10_000)
        compose.onNodeWithText("Show three more").performClick()
        waitIdle(asker, 2)
        compose.waitForText("You tapped Show three more", ms = 10_000)
        compose.onNodeWithText("You tapped more_dinners").assertDoesNotExist()
    }

    /** A conversation opened again calls each tap by the label its button had then, also when a later answer changed it. */
    @Test
    fun anOpenedConversationNamesItsTapsAsTheyWere() {
        val tap = Entry(Kind.ACTION, """{"action":{"name":"more_dinners","surfaceId":"s4","sourceComponentId":"more"}}""")
        val relabel = """[{"version":"v0.9","updateComponents":{"surfaceId":"s4","components":[{"id":"more_t","component":"Text","text":"Show the rest"}]}}]"""
        val c = Conversation(
            "opened", 1, 2, Anthropic.id, "m",
            listOf(Entry(Kind.QUESTION, "Dinner ideas?"), Entry(Kind.RICH, Answers.MORE), tap, Entry(Kind.RICH, relabel), tap, Entry(Kind.PLAIN, "That's all")),
        )
        var items = emptyList<Item>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val session = AssistantSession(app, FakeAsker(), store)
            session.open(c)
            items = session.items.toList()
            session.close()
        }
        assertEquals(listOf("Show three more", "Show the rest"), items.filterIsInstance<Item.Tapped>().map { it.name })
        // What a report says each answer was to.
        assertEquals(
            listOf("Dinner ideas?", "You tapped Show three more", "You tapped Show the rest"),
            items.filterIsInstance<Item.Answer>().map { it.question },
        )
    }

    /** Conversations are kept: a new one starts empty, an earlier one opens where it was, and one can be deleted. */
    @Test
    fun historyKeepsOpensAndDeletes() {
        val asker = FakeAsker({ Answers.COMPARISON }, { Answers.DASHBOARD })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitFor("not kept") { store.list().size == 1 }
        val kept = store.list().single()
        assertEquals("Train or car?", kept.title)
        assertEquals(Anthropic.id, kept.service)

        compose.onNodeWithContentDescription("New conversation").performClick()
        compose.waitFor("the thread isn't empty") { compose.onAllNodesWithTag("surface s3").fetchSemanticsNodes().isEmpty() }

        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("conversation ${kept.id}"))
        compose.onNodeWithTag("conversation ${kept.id}").performClick()
        compose.waitForText("Train or car to the coast")
        thread.performScrollToIndex(0)
        compose.onNodeWithText("Train or car?").assertExists()
        // It goes on: the next question carries it.
        ask("And by bus?")
        waitIdle(asker, 2)
        assertEquals(3, asker.asked[1].turns.size)
        compose.waitFor("not saved again") { store.load(kept.id)?.entries?.size == 4 }
        // Each entry a value of its own, beside the conversation's header and the index.
        assertEquals(
            setOf("index", "h:${kept.id}") + (0..3).map { ConversationStore.entryKey(kept.id, it) },
            KvShelf(app).keys(),
        )

        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("delete ${kept.id}"))
        compose.onNodeWithTag("delete ${kept.id}").performClick()
        compose.waitFor("not deleted") { store.list().isEmpty() }
        assertNull(store.load(kept.id))
        assertEquals(setOf("index"), KvShelf(app).keys())
        compose.waitForText("No conversations kept yet")
    }

    /** Undo after a delete keeps the conversation as it was, in its place; the one open opens again. */
    @Test
    fun undoBringsBackADeletedConversation() {
        val asker = FakeAsker({ Answers.COMPARISON })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitFor("not kept") { store.list().size == 1 }
        val kept = store.load(store.list().single().id)!!

        compose.onNodeWithContentDescription("Earlier conversations").performClick()
        compose.waitForNode(hasTestTag("delete ${kept.id}"))
        compose.onNodeWithTag("delete ${kept.id}").performClick()
        compose.waitFor("not deleted") { store.list().isEmpty() }
        compose.waitForText("Deleted conversation")
        compose.onNodeWithText("Undo").performClick()
        compose.waitFor("not back") { store.list().size == 1 }
        assertEquals(kept.toJson(), store.load(kept.id)?.toJson())
        compose.waitForNode(hasTestTag("conversation ${kept.id}"))
        compose.onNodeWithText("open now", substring = true).assertExists()
    }

    /** A tap on an answer's button while a question waits asks nothing and doesn't say it was tapped; after the answer it goes. */
    @Test
    fun aTapWhileAQuestionWaitsGoesNowhere() {
        val gate = CountDownLatch(1)
        val asker = FakeAsker({ Answers.MORE }, {
            gate.await(20, TimeUnit.SECONDS)
            Answers.COMPARISON
        }, { Answers.DASHBOARD })
        show(asker)
        ask("Dinner ideas?")
        waitIdle(asker, 1)
        compose.waitForText("Show three more", ms = 10_000)
        ask("Train or car?")
        compose.waitFor("not asked") { asker.asked.size == 2 }
        compose.onNodeWithText("Show three more").performScrollTo().performClick()
        compose.waitForIdle()
        compose.onNodeWithText("You tapped Show three more").assertDoesNotExist()
        gate.countDown()
        waitIdle(asker, 2)
        compose.waitFor("still waiting") { compose.onAllNodesWithText("Waiting for Claude").fetchSemanticsNodes().isEmpty() }
        assertEquals(2, asker.asked.size)
        thread.performScrollToIndex(2)
        compose.onNodeWithText("Show three more").performScrollTo().performClick()
        waitIdle(asker, 3)
        assertEquals("Waiting for Claude. Tap again after its answer", tapWaits("Claude"))
    }

    /** Leaving the page and coming back finds the conversation as it was, its answer drawn again. */
    @Test
    fun theConversationOutlivesThePage() {
        val asker = FakeAsker({ Answers.DASHBOARD })
        var visible by mutableStateOf(true)
        show(asker) { visible }
        ask("How much energy did we use?")
        waitIdle(asker, 1)
        compose.waitForText("Home energy this week")

        compose.runOnUiThread { visible = false }
        compose.waitFor("the page is still there") { compose.onAllNodesWithTag("assistant-thread").fetchSemanticsNodes().isEmpty() }
        compose.runOnUiThread { visible = true }
        compose.waitForText("Home energy this week", ms = 10_000)
        thread.performScrollToIndex(0)
        compose.onNodeWithText("How much energy did we use?").assertExists()
    }

    /** While a question waits, no earlier conversation can be opened and no new one started: the answer belongs to this one. */
    @Test
    fun nothingElseOpensWhileAQuestionWaits() {
        val gate = CountDownLatch(1)
        val asker = FakeAsker({ Answers.COMPARISON }, {
            gate.await(20, TimeUnit.SECONDS)
            Answers.DASHBOARD
        })
        show(asker)
        ask("Train or car?")
        waitIdle(asker, 1)
        compose.waitFor("not kept") { store.list().size == 1 }

        ask("And by bus?")
        compose.waitFor("not asked") { asker.asked.size == 2 }
        compose.waitForText("Waiting for Claude", ms = 10_000)
        compose.onNodeWithContentDescription("Earlier conversations").assertIsNotEnabled()
        compose.onNodeWithContentDescription("New conversation").assertIsNotEnabled()

        gate.countDown()
        waitIdle(asker, 2)
        compose.waitFor("still waiting") { compose.onAllNodesWithText("Waiting for Claude").fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithContentDescription("Earlier conversations").assertIsEnabled()
        // Kept as one conversation: both questions and both answers, under the first one's id.
        compose.waitFor("not saved with the answer") { store.list().singleOrNull()?.let { store.load(it.id)?.entries?.size } == 4 }
    }

    /**
     * Ask needs words in the field. While a question waits, the button is Stop: it ends the wait, the
     * card says Stopped and the question Not sent, and Try again sends it.
     */
    @Test
    fun stopEndsAWaitingQuestion() {
        val gate = CountDownLatch(1)
        val asker = FakeAsker({
            gate.await(20, TimeUnit.SECONDS)
            Answers.COMPARISON
        }, { Answers.DASHBOARD })
        show(asker)
        compose.onNodeWithTag("assistant-send").assertIsNotEnabled()
        compose.onNodeWithTag("assistant-ask").performTextInput("   ")
        compose.onNodeWithTag("assistant-send").assertIsNotEnabled()
        compose.onNodeWithTag("assistant-ask").performTextInput("Train or car?")
        compose.onNodeWithTag("assistant-send").assertIsEnabled().performClick()
        compose.runOnUiThread { focusManager.clearFocus() }
        compose.waitFor("not asked") { asker.asked.size == 1 }
        compose.waitForText("Waiting for Claude")
        compose.onNodeWithTag("assistant-stop").performClick()
        // The fake can't be interrupted: it returns, and its answer goes nowhere.
        gate.countDown()
        compose.waitForText("Stopped", ms = 10_000)
        compose.waitFor("not answered") { asker.answered == 1 }
        compose.onNodeWithText("Not sent").assertExists()
        assertTrue(compose.onAllNodesWithText("Train or car to the coast").fetchSemanticsNodes().isEmpty())
        compose.onNodeWithTag("assistant-send").assertExists()
        compose.onNodeWithText("Try again").performClick()
        waitIdle(asker, 2)
        compose.waitForText("Home energy this week")
        assertEquals(1, asker.asked[1].turns.size)
    }

    /** With history off, nothing is kept and the list is hidden. */
    @Test
    fun historyOffKeepsNothing() {
        config.set(Keys.ASSISTANT_HISTORY, "off")
        val asker = FakeAsker({ Answers.DASHBOARD })
        show(asker)
        compose.onNodeWithContentDescription("Earlier conversations").assertDoesNotExist()
        ask("Hello")
        waitIdle(asker, 1)
        compose.waitForText("Home energy this week")
        assertTrue(store.list().isEmpty())
    }

    /** A shelf in a map whose first write waits until the test lets it go: a save that takes its time. */
    private class SlowShelf : Shelf {
        val rows = java.util.concurrent.ConcurrentHashMap<String, String>()
        val saving = CountDownLatch(1)
        val release = CountDownLatch(1)
        override fun get(key: String): String? = rows[key]
        override fun set(key: String, value: String?) {
            if (value == null) rows.remove(key) else rows[key] = value
        }
        override fun keys(): Set<String> = rows.keys.toSet()
        override fun setAll(values: Map<String, String?>) {
            saving.countDown()
            release.await(20, TimeUnit.SECONDS)
            values.forEach { (k, v) -> set(k, v) }
        }
    }

    /**
     * A session whose answer to "Train or car?" is being kept on [shelf] when [during] runs, on the main
     * thread. The test then lets the save go and waits until the question is done.
     */
    private fun answeredWhileSaving(shelf: SlowShelf, during: (AssistantSession) -> Unit): AssistantSession {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val asker = FakeAsker({ "Take the train" })
        lateinit var session: AssistantSession
        instrumentation.runOnMainSync { session = AssistantSession(app, asker, ConversationStore(shelf)) }
        val with = AskWith(Anthropic, Anthropic.default, rich = false, instructions = "", keep = true)
        instrumentation.runOnMainSync { session.ask(with, "Train or car?") }
        assertTrue("the save never started", shelf.saving.await(10, TimeUnit.SECONDS))
        instrumentation.runOnMainSync { during(session) }
        shelf.release.countDown()
        compose.waitFor("still busy", ms = 10_000) { compose.runOnUiThread { !session.busy } }
        return session
    }

    /** The conversation [shelf] keeps: its one conversation's entries, by kind. */
    private fun keptKinds(shelf: SlowShelf): List<Kind> {
        val kept = ConversationStore(shelf)
        val id = kept.list().single().id
        return kept.load(id)!!.entries.map { it.kind }
    }

    /**
     * Stop tapped once the answer is on screen, while it is being kept: nothing is stopped. The question
     * stays sent, no Stopped card comes, and the conversation is kept whole.
     */
    @Test
    fun stopAfterTheAnswerCameStopsNothing() {
        val shelf = SlowShelf()
        val session = answeredWhileSaving(shelf) { it.stop() }
        try {
            val items = compose.runOnUiThread { session.items.toList() }
            assertEquals(Item.Asked("Train or car?"), items.first())
            assertTrue(items.toString(), items.any { it is Item.Answer && it.text == "Take the train" })
            assertTrue(items.toString(), items.none { it is Item.Failed })
            assertEquals(listOf(Kind.QUESTION, Kind.PLAIN), keptKinds(shelf))
        } finally {
            compose.runOnUiThread { session.close() }
        }
    }

    /**
     * The conversation deleted while its answer is being kept: the save isn't cut off, and the
     * conversation is deleted again after it, so it doesn't come back.
     */
    @Test
    fun deletedWhileTheAnswerIsKeptStaysDeleted() {
        val shelf = SlowShelf()
        val session = answeredWhileSaving(shelf) { it.deleted(it.conversationId!!) }
        try {
            compose.waitFor("kept after it was deleted", ms = 10_000) { ConversationStore(shelf).list().isEmpty() }
        } finally {
            compose.runOnUiThread { session.close() }
        }
    }
}
