// LAST_UPDATED: [2026-12-24 Thu 11:49]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.notifications.ReplyTo
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The prompt's typing, Enter, history and touch keys, with a view model that only writes down what it is asked. */
class PromptActionsTest {
    private class FakeHost : PromptActions.Host {
        /** The blocks put on the command queue, not run yet. */
        val queued = mutableListOf<suspend () -> Unit>()
        val events = mutableListOf<UiEvent>()
        val ran = mutableListOf<String>()

        /** The replies that may be sent, with their chat. They are in [ran] too. */
        val replies = mutableListOf<Pair<String, String>>()

        /** The notification of the chat that a `reply` names now, or null for nobody. */
        var chat: String? = "key"

        /** The lines instant launch was asked about. */
        val asked = mutableListOf<String>()

        /** What instant launch runs: a line for each typed text that should run. */
        var instant: Map<String, String> = emptyMap()
        var aliases: Map<String, String> = emptyMap()

        /** The eager aliases ([PromptActions.Host.eager]), name to expansion. */
        var eagerAliases: Map<String, String> = emptyMap()
        var preview: LivePreview? = null
        var suggestions: List<Suggestion> = emptyList()

        /** How often the suggestions were asked for. */
        var suggestionsAsked = 0

        /** What Enter runs in place of a typed line ([PromptActions.Host.enterLine]), and the lines it was asked about. */
        var enter: Map<String, String> = emptyMap()
        val enterAsked = mutableListOf<String>()

        /** Working out Enter's line throws. */
        var failEnter = false

        /** The [livePreview] calls that asked for the line as typed. */
        val previewedAsTyped = mutableListOf<String>()

        override fun io(block: suspend () -> Unit) {
            queued += block
        }

        override fun emit(event: UiEvent) {
            events += event
        }

        override fun instantTarget(text: String): InstantRun.Target<AppEntry>? {
            asked += text
            return instant[text]?.let { InstantRun.Target.Command(it) }
        }

        override fun runsOnTap(line: String) = false
        override fun abbreviation(word: String) = aliases[word]
        override fun eager(text: String) = eagerAliases[text]
        override fun livePreview(line: String, asTyped: Boolean): LivePreview? {
            if (asTyped) previewedAsTyped += line
            return preview
        }

        override fun enterLine(text: String): String? {
            enterAsked += text
            if (failEnter) error("bad script")
            return enter[text]
        }
        override fun suggestions(text: String): List<Suggestion> {
            suggestionsAsked++
            return suggestions
        }
        override suspend fun run(line: String) {
            ran += line
        }

        override suspend fun runReply(line: String, chat: String) {
            replies += line to chat
            run(line)
        }

        override fun meant(line: String, before: ReplyTo.Meant?) =
            chat?.takeIf { line.startsWith("reply sam") }?.let { before ?: ReplyTo.Meant("sam", it) }

        override suspend fun launch(app: AppEntry) {}

        /** Runs what is on the queue, in order. */
        fun drain() = runBlocking {
            while (queued.isNotEmpty()) queued.removeAt(0)()
        }
    }

    private val host = FakeHost()
    private var now = 10_000L
    private val prompt = PromptActions(host) { now }

    /** Types [text] one character at a time, at the end of the line. */
    private fun type(text: String) = text.forEach { c ->
        val next = prompt.input.text + c
        prompt.onInputChange(TextFieldValue(next, TextRange(next.length)))
    }

    @Test
    fun enterRunsTheLineAndEmptiesThePrompt() {
        type("echo hi")
        prompt.submit()
        assertEquals("", prompt.input.text)
        assertEquals(listOf(UiEvent.ScrollToBottom), host.events)
        host.drain()
        assertEquals(listOf("echo hi"), host.ran)
    }

    /**
     * `gui fe`: only one screen starts with it, so its row is highlighted and Enter runs it. The line that
     * runs is what the log and the history keep.
     */
    @Test
    fun enterRunsTheHighlightedValue() {
        host.enter = mapOf("gui fe" to "gui feeds")
        type("gui fe")
        prompt.submit()
        assertEquals("", prompt.input.text)
        host.drain()
        assertEquals(listOf("gui feeds"), host.ran)
    }

    /** A tap on a row that saves the line runs it at once; on any other completion it fills the prompt. */
    @Test
    fun aTapRunsARowThatRuns() {
        type("milk")
        prompt.onSuggestion(Suggestion.Completion("Add a todo", "todo add milk", runs = true))
        assertEquals("", prompt.input.text)
        assertEquals(listOf(UiEvent.ScrollToBottom), host.events)
        host.drain()
        assertEquals(listOf("todo add milk"), host.ran)

        prompt.onSuggestion(Suggestion.Completion("note", "note "))
        assertEquals("note ", prompt.input.text)
        host.drain()
        assertEquals(listOf("todo add milk"), host.ran)
    }

    /** `todo li` adds a todo "li": nothing is highlighted, and Enter runs the line as typed. */
    @Test
    fun withNothingHighlightedEnterRunsTheLineAsTyped() {
        type("todo li")
        prompt.submit()
        host.drain()
        assertEquals(listOf("todo li"), host.ran)
        assertEquals(listOf("todo li"), host.enterAsked)
    }

    /**
     * An Enter before the suggestions have come resolves the same way: the line is worked out from the
     * text when Enter is pressed, and the rows on screen aren't asked.
     */
    @Test
    fun enterBeforeTheSuggestionsResolvesTheSameWay() {
        host.enter = mapOf("theme ro" to "theme rose-pine")
        prompt.setText("theme ro")
        prompt.submit()
        assertEquals("decided when Enter is pressed", listOf("theme ro"), host.enterAsked)
        host.drain()
        assertEquals(listOf("theme rose-pine"), host.ran)
        assertEquals(0, host.suggestionsAsked)
    }

    /**
     * A line queued behind one that changes the lists (`script rm hello`) is decided as the lists were when
     * Enter was pressed, not after the earlier command ran.
     */
    @Test
    fun aQueuedLineIsDecidedWhenEnterIsPressed() {
        host.enter = mapOf("script run he" to "script run hello")
        prompt.setText("script rm hello")
        prompt.submit()
        prompt.setText("script run he")
        prompt.submit()
        // As if the first command had changed the list before the second runs.
        host.enter = mapOf("script run he" to "script run help")
        host.drain()
        assertEquals(listOf("script rm hello", "script run hello"), host.ran)
    }

    /** A line recalled with ↑ and entered unedited ran before: it runs as it is. */
    @Test
    fun aRecalledLineRunsAsItIs() {
        host.enter = mapOf("script run he" to "script run hello")
        prompt.history = listOf("script run he")
        prompt.historyUp()
        prompt.submit()
        host.drain()
        assertEquals(listOf("script run he"), host.ran)
        assertTrue(host.enterAsked.isEmpty())
    }

    /** Once a recalled line is edited, Enter goes by the highlight again. */
    @Test
    fun anEditedRecalledLineGoesByTheHighlight() {
        host.enter = mapOf("gui fe" to "gui feeds")
        prompt.history = listOf("gui f")
        prompt.historyUp()
        type("e")
        prompt.submit()
        host.drain()
        assertEquals(listOf("gui feeds"), host.ran)
    }

    /** Working out Enter's line may fail (a script's code that can't be read): the line still runs, as typed. */
    @Test
    fun aFailureRunsTheLineAsTyped() {
        host.failEnter = true
        prompt.setText("script every he")
        prompt.submit()
        host.drain()
        assertEquals(listOf("script every he"), host.ran)
    }

    /** Run again in the log runs the line as it ran: no value is guessed for it. */
    @Test
    fun aLineRunAgainRunsAsGiven() {
        host.enter = mapOf("gui fe" to "gui feeds")
        prompt.setText("gui fe")
        prompt.submit(asTyped = true)
        host.drain()
        assertEquals(listOf("gui fe"), host.ran)
        assertTrue(host.enterAsked.isEmpty())
        assertEquals(listOf("gui fe"), host.previewedAsTyped)
    }

    @Test
    fun enterOnAnEmptyLineRunsNothing() {
        prompt.submit()
        assertTrue(host.queued.isEmpty())
        assertTrue(host.events.isEmpty())
    }

    @Test
    fun theLooksPreviewStaysUntilTheCommandHasRun() {
        host.preview = LivePreview(theme = "dark")
        type("theme dark")
        prompt.submit()
        assertEquals(LivePreview(theme = "dark"), prompt.entered)
        host.drain()
        assertNull(prompt.entered)
    }

    @Test
    fun enterInASearchHidesTheKeyboardAndKeepsTheLine() {
        type("/battery")
        prompt.submit()
        assertEquals("/battery", prompt.input.text)
        assertEquals(listOf(UiEvent.HideKeyboard), host.events)
        assertTrue(host.queued.isEmpty())
    }

    @Test
    fun instantLaunchRunsWhatTheTypedLineCanOnlyMean() {
        host.instant = mapOf("tor" to "torch")
        type("tor")
        assertEquals("", prompt.input.text)
        assertEquals(listOf(UiEvent.ScrollToBottom), host.events)
        host.drain()
        assertEquals(listOf("torch"), host.ran)
    }

    @Test
    fun instantLaunchIsNotAskedInASearchNorForAPastedWord() {
        type("/ab")
        prompt.setText("")
        prompt.onInputChange(TextFieldValue("maps", TextRange(4)))
        assertTrue(host.asked.isEmpty())
    }

    @Test
    fun instantLaunchIsNotAskedWhenTypingInTheMiddle() {
        prompt.setText("ab")
        prompt.onInputChange(TextFieldValue("axb", TextRange(2)))
        assertTrue(host.asked.isEmpty())
    }

    @Test
    fun anAliasExpandsOnTheSpaceAfterIt() {
        host.aliases = mapOf("m" to "open maps")
        type("m ")
        assertEquals("open maps ", prompt.input.text)
        assertEquals(TextRange(10), prompt.input.selection)
    }

    @Test
    fun upAndDownWalkTheHistoryAndKeepTheDraft() {
        prompt.history = listOf("newest", "older")
        type("dra")
        prompt.historyUp()
        assertEquals("newest", prompt.input.text)
        prompt.historyUp()
        assertEquals("older", prompt.input.text)
        prompt.historyUp()
        assertEquals("older", prompt.input.text)
        prompt.historyDown()
        assertEquals("newest", prompt.input.text)
        prompt.historyDown()
        assertEquals("dra", prompt.input.text)
        prompt.historyDown()
        assertEquals("dra", prompt.input.text)
    }

    @Test
    fun typingStartsTheHistoryAgain() {
        prompt.history = listOf("newest", "older")
        prompt.historyUp()
        type("x")
        prompt.historyUp()
        assertEquals("newest", prompt.input.text)
    }

    @Test
    fun tabTakesTheFirstSuggestion() {
        host.suggestions =
            listOf(Suggestion.Completion("battery", "battery"), Suggestion.Completion("bat", "bat"))
        type("bat")
        prompt.complete()
        assertEquals("battery", prompt.input.text)
    }

    @Test
    fun aCompletionWithItsArgumentsRunsWhenInstantLaunchSaysSo() {
        host.instant = mapOf("torch on" to "torch on")
        host.suggestions = listOf(Suggestion.Completion("on", "torch on"))
        prompt.complete()
        assertEquals("", prompt.input.text)
        host.drain()
        assertEquals(listOf("torch on"), host.ran)
    }

    @Test
    fun touchKeysEditAtTheCursor() {
        prompt.setText("helo")
        prompt.onKeyBar(KeyBarKey.LEFT)
        prompt.insert("l")
        assertEquals("hello", prompt.input.text)
        assertEquals(TextRange(4), prompt.input.selection)
        prompt.onKeyBar(KeyBarKey.END)
        prompt.onKeyBar(KeyBarKey.BKSP)
        assertEquals("hell", prompt.input.text)
        prompt.onKeyBar(KeyBarKey.HOME)
        prompt.onKeyBar(KeyBarKey.BKSP)
        assertEquals("hell", prompt.input.text)
        prompt.onKeyBar(KeyBarKey.ESC)
        assertEquals("", prompt.input.text)
    }

    /** An emoji is one character to the touch keys, however many code units it has. */
    @Test
    fun touchKeysNeverSplitAnEmoji() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        for (emoji in listOf("\uD83D\uDE00", family, "\uD83C\uDDEE\uD83C\uDDF3", "\u2764\uFE0F")) {
            prompt.setText("hi $emoji!")
            prompt.onKeyBar(KeyBarKey.LEFT)
            prompt.onKeyBar(KeyBarKey.LEFT)
            assertEquals(emoji, TextRange(3), prompt.input.selection)
            prompt.onKeyBar(KeyBarKey.RIGHT)
            assertEquals(emoji, TextRange(3 + emoji.length), prompt.input.selection)
            prompt.onKeyBar(KeyBarKey.BKSP)
            assertEquals("hi !", prompt.input.text)
            assertEquals(TextRange(3), prompt.input.selection)
        }
        // A letter with a mark loses the mark first, as on a keyboard.
        prompt.setText("\u0915\u093F")
        prompt.onKeyBar(KeyBarKey.BKSP)
        assertEquals("\u0915", prompt.input.text)
        prompt.setText("")
        prompt.onKeyBar(KeyBarKey.LEFT)
        prompt.onKeyBar(KeyBarKey.RIGHT)
        prompt.onKeyBar(KeyBarKey.BKSP)
        assertEquals("", prompt.input.text)
    }

    @Test
    fun theKeyboardKeyAsksForThePrompt() {
        prompt.onKeyBar(KeyBarKey.KBD)
        assertEquals(listOf(UiEvent.FocusPrompt), host.events)
    }

    /**
     * An eager alias's name typed as the whole line becomes its expansion at once, the cursor at the end,
     * by the keyboard or the touch keys; the line then goes on as if typed.
     */
    @Test
    fun anEagerAliasExpandsAsItsNameIsTyped() {
        host.eagerAliases = mapOf("gg" to "gui ")
        type("g")
        assertEquals("g", prompt.input.text)
        type("g")
        assertEquals("gui ", prompt.input.text)
        assertEquals(TextRange(4), prompt.input.selection)
        assertTrue("the expansion goes on as typed", "gui " in host.asked)
        type("f")
        assertEquals("gui f", prompt.input.text)

        prompt.setText("")
        prompt.insert("g")
        prompt.insert("g")
        assertEquals("gui ", prompt.input.text)

        // A keyboard that composes the word types it too.
        prompt.setText("")
        prompt.onInputChange(TextFieldValue("gg", TextRange(2), composition = TextRange(0, 2)))
        assertEquals("gui ", prompt.input.text)
    }

    /** Only the whole line, typed forward at its end, is the name. */
    @Test
    fun anEagerAliasNeedsTheWholeLineTypedAtItsEnd() {
        host.eagerAliases = mapOf("gg" to "gui ")
        type("x gg")
        assertEquals("x gg", prompt.input.text)
        prompt.setText("g")
        prompt.onInputChange(TextFieldValue("gg", TextRange(1)))
        assertEquals("gg", prompt.input.text)
    }

    /** Pasting the name, recalling it with ↑, picking it as a suggestion or backspacing to it leaves it as it is. */
    @Test
    fun onlyTypingSetsOffAnEagerAlias() {
        host.eagerAliases = mapOf("gg" to "gui ")
        prompt.onInputChange(TextFieldValue("gg", TextRange(2)))
        assertEquals("pasted", "gg", prompt.input.text)

        prompt.setText("")
        prompt.history = listOf("gg")
        prompt.historyUp()
        assertEquals("recalled", "gg", prompt.input.text)

        prompt.setText("")
        host.suggestions = listOf(Suggestion.Completion("gg", "gg"))
        prompt.complete()
        assertEquals("taken with Tab", "gg", prompt.input.text)
        prompt.setText("")
        prompt.onSuggestion(Suggestion.Completion("gg", "gg"))
        assertEquals("tapped", "gg", prompt.input.text)

        prompt.setText("ggg")
        prompt.onInputChange(TextFieldValue("gg", TextRange(2)))
        assertEquals("backspaced on the keyboard", "gg", prompt.input.text)
        prompt.setText("ggg")
        prompt.onKeyBar(KeyBarKey.BKSP)
        assertEquals("backspaced on the key bar", "gg", prompt.input.text)
        assertTrue(host.queued.isEmpty())
    }

    /** An eager alias's expansion never sets off another one. */
    @Test
    fun eagerAliasesDontChain() {
        host.eagerAliases = mapOf("gg" to "hh", "hh" to "echo chained")
        type("gg")
        assertEquals("hh", prompt.input.text)
    }

    /** Only the user's own Enter sends a `reply`: not Run again, nor an eager alias's RET. */
    @Test
    fun onlyTheUsersEnterCountsAsEntered() {
        type("reply sam hi")
        prompt.submit()
        host.drain()
        assertEquals(listOf("reply sam hi" to "key"), host.replies)
        prompt.setText("reply sam hi")
        prompt.submit(asTyped = true)
        host.eagerAliases = mapOf("brb" to "reply sam back soon RET")
        type("brb")
        host.drain()
        assertEquals(listOf("reply sam hi", "reply sam hi", "reply sam back soon"), host.ran)
        assertEquals(listOf("reply sam hi" to "key"), host.replies)
    }

    /** A line that came by itself is sent only by an Enter pressed once it could be read, not by one held down or tapped twice. */
    @Test
    fun anEnterAsALineComesDoesNotSendIt() {
        prompt.fill("reply sam hi")
        now += 300
        prompt.submit()
        host.drain()
        assertEquals(listOf("reply sam hi"), host.ran)
        assertEquals(emptyList<Any>(), host.replies)
        prompt.fill("reply sam hi")
        now += 1_000
        prompt.submit()
        host.drain()
        assertEquals(listOf("reply sam hi" to "key"), host.replies)
        // An eager alias's words come by themselves too.
        host.eagerAliases = mapOf("brb" to "reply sam back soon")
        type("brb")
        prompt.submit()
        host.drain()
        assertEquals(1, host.replies.size)
        // Typed on, the line is the user's.
        type("brb")
        type(" ok")
        prompt.submit()
        host.drain()
        assertEquals("reply sam back soon ok" to "key", host.replies.last())
    }

    /** The chat is the one the line named as it was typed, not one of the same name that came since. Another line starts afresh. */
    @Test
    fun aReplyGoesToTheChatTheLineNamed() {
        type("reply sam")
        host.chat = "other"
        type(" hi")
        prompt.submit()
        host.drain()
        assertEquals(listOf("reply sam hi" to "key"), host.replies)
        prompt.setText("reply sam hi")
        prompt.submit()
        host.drain()
        assertEquals("reply sam hi" to "other", host.replies.last())
        host.chat = null
        type("reply sam hi")
        prompt.submit()
        host.drain()
        assertEquals("nobody was named", 2, host.replies.size)
    }

    /** Line breaks in pasted text become spaces: the one line shows all of it. */
    @Test
    fun pastedLinesBecomeOne() {
        val text = "reply sam hi\nthere\r\nyou"
        prompt.onInputChange(TextFieldValue(text, TextRange(text.length)))
        assertEquals("reply sam hi there  you", prompt.input.text)
        assertEquals(TextRange(text.length), prompt.input.selection)
    }

    /** A closing RET presses Enter: the rest runs, and the prompt empties. */
    @Test
    fun aClosingRetPressesEnter() {
        host.eagerAliases = mapOf("rr" to "echo hi RET")
        type("rr")
        assertEquals("", prompt.input.text)
        host.drain()
        assertEquals(listOf("echo hi"), host.ran)
    }
}
