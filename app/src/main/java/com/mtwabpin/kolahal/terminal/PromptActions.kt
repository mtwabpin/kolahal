// LAST_UPDATED: [2026-12-24 Thu 11:49]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.notifications.ReplyTo
import com.mtwabpin.kolahal.terminal.commands.Aliases
import com.mtwabpin.kolahal.terminal.tty.CellWidth

/**
 * The prompt: what is typed, ↑ and ↓ through the history, the touch keys, suggestions, instant
 * launch and Enter. The view model holds one as `prompt`, and gives access to the command queue
 * and the settings through [Host].
 */
class PromptActions(private val host: Host, private val clockMs: () -> Long = { System.nanoTime() / 1_000_000 }) {
    /** What the prompt needs from the view model. */
    interface Host {
        /** Runs [block] on the serial command queue. */
        fun io(block: suspend () -> Unit)

        /** Runs [block], which opens an app, beside the command queue: a slow command doesn't hold it up. */
        fun opening(block: suspend () -> Unit) = io(block)
        fun emit(event: UiEvent)

        /** What launch.instant launches or runs for [text] as typed, or null when the line waits ([InstantRun.target]). */
        fun instantTarget(text: String): InstantRun.Target<AppEntry>?

        /** True when a tapped line runs at once, in `launch.instant all`. */
        fun runsOnTap(line: String): Boolean

        /** What the alias [word] stands for, or null when it isn't one. */
        fun abbreviation(word: String): String?

        /** What the eager alias [text] stands for, as written, or null when it isn't one. */
        fun eager(text: String): String? = null

        /**
         * What [line] in the prompt would change in the look ([LivePreview]), or null. It previews what Enter
         * runs ([enterLine]: `theme ro` shows rose-pine), or, with [asTyped], the line itself.
         */
        fun livePreview(line: String, asTyped: Boolean = false): LivePreview?

        /** The suggestions for [text], the first one first. */
        fun suggestions(text: String): List<Suggestion>

        /**
         * What Enter runs for [text] in place of the line as typed, the line of the highlighted row, or null
         * ([Completer.enterLine]). Asked on the main thread when Enter is pressed: it reads only what is in memory.
         */
        fun enterLine(text: String): String?

        /** Runs [line] as a typed command. It is called on the command queue. */
        suspend fun run(line: String)

        /**
         * Runs [line], a `reply` that the user pressed Enter on while the prompt named the chat with the notification
         * [chat]: only such a line may send words to somebody, and only to that chat.
         */
        suspend fun runReply(line: String, chat: String) = run(line)

        /** The chat that [line] names, for a `reply` ([ReplyTo.meant]), or null. [before]: what it was a letter ago. */
        fun meant(line: String, before: ReplyTo.Meant?): ReplyTo.Meant? = null

        /** Opens [app]. It is called in [opening]. */
        suspend fun launch(app: AppEntry)
    }

    /** The line in the prompt, with its cursor. */
    var input: TextFieldValue
        get() = shown
        private set(value) {
            if (value.text != shown.text) meant = host.meant(value.text, meant)
            shown = value
        }
    private var shown by mutableStateOf(TextFieldValue(""))

    /** The chat the line in the prompt names, for a `reply`: the one that Enter sends it to, or nobody. */
    private var meant: ReplyTo.Meant? = null

    /** A line that came into the prompt by itself, and until when an Enter isn't yet one on that line ([cameByItself]). */
    private var arrived: Pair<String, Long>? = null

    /**
     * The preview of a line that was just entered. It stays until the command has run; otherwise
     * the old look would show for a moment.
     */
    var entered by mutableStateOf<LivePreview?>(null)
        private set

    /** The commands for ↑, newest first. Written by the log's reload outside the main thread. Read on the main thread. */
    @Volatile
    var history: List<String> = emptyList()

    private var historyIndex = -1
    private var draft = ""

    fun onInputChange(typedValue: TextFieldValue) {
        val old = input.text
        // Pasted text may have line breaks. The prompt is one line, and would hide what stands on the others.
        val value = if (typedValue.text.none { it in LINE_BREAKS }) typedValue
        else typedValue.copy(text = buildString { typedValue.text.forEach { append(if (it in LINE_BREAKS) ' ' else it) } })
        // Cursor moves and IME composition updates must not abandon history navigation.
        if (value.text != old) historyIndex = -1
        // An alias as the first word, then a space, expands. The line then waits for Enter, as an alias does.
        abbreviated(old, value)?.let { input = it; return }
        // Typing means one character at a time (or IME composition). Pasting a whole word is not typing.
        val typed = value.text.length - old.length == 1 || value.composition != null
        val forward = value.text.length > old.length && value.selection.collapsed && value.selection.end == value.text.length
        // An eager alias's name typed as the whole line becomes what it stands for at once, and the
        // line goes on as if that were typed. Its expansion never sets off another eager alias.
        if (forward && typed && eager(value.text)) return
        input = value
        afterTyping(value.text, forward, typed)
    }

    /**
     * Instant run fires only while typing forward ([forward]) at the end of the line, so backspacing or
     * editing in the middle never fires it.
     * - A line with arguments may also end in a word that the keyboard commits whole, with its
     *   space (`torch on `). Then only a line with nothing left to choose runs.
     */
    private fun afterTyping(text: String, forward: Boolean, typed: Boolean) {
        if (searchWords(text) == null && forward && (typed || text.trim().contains(' '))) {
            instantRun(text)
        }
    }

    /**
     * When [text] is an eager alias's name ([Host.eager]), puts what it stands for in the
     * prompt, the cursor at the end, and true. What follows is what typing that line does; with
     * [Aliases.RET] at its end, Enter is pressed too ([submit]), but not by the user: such a line sends nothing to anybody.
     */
    private fun eager(text: String): Boolean {
        val (line, enter) = Aliases.typed(host.eager(text) ?: return false)
        input = TextFieldValue(line, TextRange(line.length))
        cameByItself(line)
        if (enter) submit(byUser = false) else afterTyping(line, forward = true, typed = true)
        return true
    }

    /**
     * launch.instant: launches or runs as soon as the input can mean only one thing. It goes by the line as
     * typed, not by Enter's highlighted row: `gui fe` waits for Enter, and in `all` `gui feeds` runs
     * ([InstantRun.target]).
     */
    private fun instantRun(text: String) {
        val target = host.instantTarget(text) ?: return
        setText("")
        host.emit(UiEvent.ScrollToBottom)
        when (target) {
            is InstantRun.Target.App -> host.opening { host.launch(target.app) }
            is InstantRun.Target.Command -> host.io { host.run(target.line) }
        }
    }

    /**
     * Enter: runs the line, and empties the prompt.
     *
     * Enter does what the highlighted row says. Usually that is the line as typed, but an argument from a
     * fixed list that only one value fits runs as that value: `gui fe` runs `gui feeds`, and the log and
     * the history show `gui feeds` ([Host.enterLine]). It is worked out from the text when Enter is pressed,
     * against the lists as they are then, not from the rows on screen: an Enter typed before the suggestions
     * came gives the same line, and a line queued behind `script rm hello` isn't decided after it ran. An
     * app's highlighted row needs nothing here: the command picks the same app itself. A line that is
     * no command and no app, but has a clock time in it, runs as a reminder: `remind dentist mon 10:30`.
     *
     * The line runs as it is ([asTyped]) when it ran once already: Run again in the log, or a line recalled
     * with ↑ or ↓ and not edited, so an old `script run he` doesn't reach another script now. Once it is
     * edited, Enter goes by the highlight again. A failure in working it out runs the line as typed.
     *
     * [byUser]: the user pressed Enter on the line, rather than Run again or an eager alias: a `reply` is sent on nothing else ([Host.runReply]).
     */
    fun submit(asTyped: Boolean = false, byUser: Boolean = !asTyped) {
        val line = input.text
        // Enter in a log search hides the keyboard to make room for the results. Results are tapped, not run.
        if (searchWords(line) != null) {
            host.emit(UiEvent.HideKeyboard)
            return
        }
        // Any edit of a recalled line sets the index back to -1 (onInputChange, insert, deleteBackward, setText).
        val recalled = historyIndex != -1
        // An Enter pressed as the line came is about the line before it: held down, or tapped twice.
        val seen = arrived?.let { (text, until) -> text != line || clockMs() >= until } ?: true
        val chat = meant?.key?.takeIf { byUser && seen }
        val run = if (asTyped || recalled || line.isBlank()) line
        else runCatching { host.enterLine(line) }.getOrNull() ?: line
        entered = host.livePreview(run, asTyped = true)
        input = TextFieldValue("")
        historyIndex = -1
        if (line.isBlank()) return
        host.io {
            try {
                if (chat != null) host.runReply(run, chat) else host.run(run)
            } finally {
                entered = null
            }
        }
        host.emit(UiEvent.ScrollToBottom)
    }

    /** Inserts [text] at the cursor (for touch keys). */
    fun insert(text: String) {
        val v = input
        val newText = v.text.replaceRange(v.selection.min, v.selection.max, text)
        historyIndex = -1
        val value = TextFieldValue(newText, TextRange(v.selection.min + text.length))
        abbreviated(v.text, value)?.let { input = it; return }
        // A touch key typed at the end of the line can finish an eager alias's name, as a key of the keyboard can.
        if (text.length == 1 && value.selection.end == newText.length && eager(newText)) return
        input = value
    }

    /** [value] with an alias typed as its first word expanded ([Abbreviations]), or null. */
    private fun abbreviated(old: String, value: TextFieldValue) =
        Abbreviations.onSpace(old, value, host::abbreviation)

    fun historyUp() {
        val history = history
        if (history.isEmpty()) return
        if (historyIndex == -1) draft = input.text
        historyIndex = (historyIndex + 1).coerceAtMost(history.lastIndex)
        recall(history.getOrNull(historyIndex) ?: return)
    }

    fun historyDown() {
        if (historyIndex == -1) return
        historyIndex--
        recall(if (historyIndex == -1) draft else history.getOrNull(historyIndex) ?: draft)
    }

    /**
     * Backspace for the touch key bar. Deletes the selection, or the character before the cursor: an emoji
     * whole, and of a letter with marks the last mark, as a keyboard does.
     */
    fun deleteBackward() {
        val v = input
        val sel = v.selection
        val (start, end) = if (sel.collapsed) {
            val from = step(v.text, sel.start, -1)
            val emoji = v.text.substring(from, sel.start).any { it.isSurrogate() || it == EMOJI_STYLE }
            (if (emoji) from else (sel.start - 1).coerceAtLeast(0)) to sel.start
        } else sel.min to sel.max
        if (start == end) return
        historyIndex = -1
        input = TextFieldValue(v.text.removeRange(start, end), TextRange(start))
    }

    /** Moves the cursor one character on, or back when [delta] is negative. */
    fun moveCursor(delta: Int) {
        input = input.copy(selection = TextRange(step(input.text, input.selection.end, delta)))
    }

    /**
     * The place one character from [pos] in [text]: after it, or before it when [delta] is negative. A
     * character is what shows as one ([CellWidth.clusterEnd]), so no place is inside an emoji.
     */
    private fun step(text: String, pos: Int, delta: Int): Int {
        var start = 0
        while (start < text.length) {
            val end = CellWidth.clusterEnd(text, start)
            if (delta < 0 && end >= pos) return start
            if (delta > 0 && end > pos) return end
            start = end
        }
        return text.length
    }

    fun onKeyBar(key: KeyBarKey) {
        when (key) {
            KeyBarKey.ESC -> escape()
            KeyBarKey.TAB -> complete()
            KeyBarKey.UP -> historyUp()
            KeyBarKey.DOWN -> historyDown()
            KeyBarKey.LEFT -> moveCursor(-1)
            KeyBarKey.RIGHT -> moveCursor(1)
            KeyBarKey.HOME -> input = input.copy(selection = TextRange(0))
            KeyBarKey.END -> input = input.copy(selection = TextRange(input.text.length))
            KeyBarKey.ENTER -> submit()
            KeyBarKey.KBD -> host.emit(UiEvent.FocusPrompt)
            KeyBarKey.SPACE -> insert(" ")
            KeyBarKey.BKSP -> deleteBackward()
        }
    }

    fun escape() {
        setText("")
    }

    /** TAB: accepts the first suggestion. When it is highlighted, that is the line Enter would run. */
    fun complete() {
        val first = host.suggestions(input.text).firstOrNull() ?: return
        when (first) {
            is Suggestion.Completion -> pickCompletion(first.replacement, tapped = false)
            is Suggestion.App -> setText(first.line)
        }
    }

    /**
     * A completion fills the prompt. In `launch.instant all`, if the line then has nothing left to
     * choose, it runs (`torch on`). [tapped] is true for a tapped suggestion. A suggestion taken
     * with Tab counts as typing.
     */
    private fun pickCompletion(replacement: String, tapped: Boolean) {
        // An alias picked as the first word (`a `) expands, as it does when typed with a space.
        abbreviated(
            replacement.dropLast(1),
            TextFieldValue(replacement, TextRange(replacement.length))
        )?.let {
            historyIndex = -1
            input = it
            return
        }
        setText(replacement)
        if (searchWords(replacement) != null || !replacement.trim().contains(' ')) return
        // A contact tapped for `call` opens the dialer at once, as a tap in the log does. The
        // dialer still waits for Call. Any other line runs only once it is complete (`torch on`).
        val line = replacement.trim()
        if (tapped && InstantRun.canonical(
                line.substringBefore(' ').lowercase()
            ) == "call" && host.runsOnTap(line)
        ) {
            setText("")
            host.emit(UiEvent.ScrollToBottom)
            host.io { host.run(line) }
        } else {
            instantRun(replacement)
        }
    }

    fun onSuggestion(s: Suggestion) {
        when (s) {
            is Suggestion.App -> {
                setText("")
                host.opening { host.launch(s.app) }
            }

            is Suggestion.Completion -> if (s.runs) {
                setText("")
                host.emit(UiEvent.ScrollToBottom)
                host.io { host.run(s.replacement.trim()) }
            } else pickCompletion(s.replacement, tapped = true)
        }
    }

    /** Sets a new line in the prompt. ↑ and ↓ start again from it. */
    fun setText(text: String) {
        historyIndex = -1
        // Another line, though it may begin with the same name.
        meant = null
        recall(text)
    }

    /** Puts [line] in the prompt by itself, for the user to read and enter: not for a tap, which shows what it does. */
    fun fill(line: String) {
        setText(line)
        cameByItself(line)
    }

    private fun cameByItself(line: String) {
        arrived = line to clockMs() + READ_MS
    }

    private fun recall(text: String) {
        input = TextFieldValue(text, TextRange(text.length))
    }

    private companion object {
        /** Asks for the emoji form of the character before it (U+FE0F), as in a red heart. */
        const val EMOJI_STYLE = '\uFE0F'

        const val LINE_BREAKS = "\n\r\u0085\u2028\u2029"

        /** How long after a line came by itself an Enter isn't taken for one on that line. */
        const val READ_MS = 700L
    }
}
