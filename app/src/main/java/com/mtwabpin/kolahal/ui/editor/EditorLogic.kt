// LAST_UPDATED: [2026-12-24 Thu 15:07]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.editor

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.script.ApiDoc
import com.mtwabpin.kolahal.script.ApiDocs
import com.mtwabpin.kolahal.terminal.CodePlace

/** Pure helpers for the editors, with no Compose code: find, completion, inline docs and lines. */
object EditorLogic {

    /** Start offsets of all non-overlapping matches of a query, up to [MAX_MATCHES]. */
    class Matches(val starts: IntArray, val length: Int, val capped: Boolean) {
        val size get() = starts.size

        /** Index of the first match that starts at or after [offset]. If there is none, it wraps to 0. */
        fun indexAtOrAfter(offset: Int): Int {
            if (starts.isEmpty()) return -1
            var lo = 0
            var hi = starts.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (starts[mid] < offset) lo = mid + 1 else hi = mid
            }
            return if (lo == starts.size) 0 else lo
        }

        /**
         * Index of the match to go to from a cursor at [offset]: the next one ([forward]), or the
         * one before. Both wrap around: after the last match comes the first, and before the first
         * comes the last. -1 when there are no matches.
         */
        fun indexFrom(offset: Int, forward: Boolean): Int {
            if (starts.isEmpty()) return -1
            if (forward) return indexAtOrAfter(offset + 1)
            // 0 means either "the first match is at/after the cursor" or "no match is". Both wrap to the last match.
            val i = indexAtOrAfter(offset)
            return if (i == 0) size - 1 else i - 1
        }

        companion object {
            val EMPTY = Matches(IntArray(0), 0, false)
        }
    }

    const val MAX_MATCHES = 100_000

    /** How many matches are highlighted around the current one. The others are only counted, but you can still move to them. */
    const val MAX_HIGHLIGHTS = 2_000

    fun findMatches(
        text: String,
        query: String,
        ignoreCase: Boolean,
        limit: Int = MAX_MATCHES
    ): Matches {
        if (query.isEmpty() || query.length > text.length) return Matches.EMPTY
        var out = IntArray(16)
        var n = 0
        var i = text.indexOf(query, 0, ignoreCase)
        while (i >= 0) {
            if (n == limit) return Matches(out.copyOf(n), query.length, capped = true)
            if (n == out.size) out = out.copyOf(n * 2)
            out[n++] = i
            i = text.indexOf(query, i + query.length, ignoreCase)
        }
        return Matches(out.copyOf(n), query.length, capped = false)
    }

    /**
     * The matches to draw: at most [max], around the current one. Null when there are none.
     * [current] is the index of the current match. With none (-1), the first ones are drawn, and
     * none is marked as current.
     */
    internal fun highlights(
        matches: Matches,
        current: Int,
        max: Int = MAX_HIGHLIGHTS
    ): MatchHighlights? {
        if (matches.size == 0) return null
        val c = current.coerceIn(0, matches.size - 1)
        val from = (c - max / 2).coerceAtLeast(0)
        val to = (from + max).coerceAtMost(matches.size)
        return MatchHighlights(
            matches.starts.copyOfRange(from, to),
            matches.length,
            if (current >= 0) matches.starts[c] else -1
        )
    }

    /** Replaces every match of [query] in [text]. Returns the new text and the number of replacements. */
    fun replaceAll(
        text: String,
        query: String,
        replacement: String,
        ignoreCase: Boolean
    ): Pair<String, Int> {
        val m = findMatches(text, query, ignoreCase, Int.MAX_VALUE)
        if (m.size == 0) return text to 0
        val sb =
            StringBuilder(text.length + (replacement.length - query.length).coerceAtLeast(0) * m.size)
        var last = 0
        for (s in m.starts) {
            sb.append(text, last, s).append(replacement)
            last = s + query.length
        }
        sb.append(text, last, text.length)
        return sb.toString() to m.size
    }

    /** The identifier being typed at the cursor. For `http.ge|`: qualifier `http`, partial `ge`, start at `g`. */
    data class Prefix(val qualifier: String?, val partial: String, val start: Int)

    private fun Char.isIdent() = isLetterOrDigit() || this == '_' || this == '$'

    fun prefixAt(text: String, cursor: Int): Prefix? {
        if (cursor < 0 || cursor > text.length) return null
        var s = cursor
        while (s > 0 && text[s - 1].isIdent() && cursor - s < 64) s--
        val partial = text.substring(s, cursor)
        if (partial.isNotEmpty() && partial[0].isDigit()) return null
        var qualifier: String? = null
        if (s > 0 && text[s - 1] == '.') {
            var q = s - 1
            while (q > 0 && text[q - 1].isIdent() && s - q < 64) q--
            qualifier = text.substring(q, s - 1)
            if (qualifier.isEmpty() || qualifier[0].isDigit()) return null
            // Chains like `a.b.c` and `x:method` are not API namespaces.
            if (q > 0 && (text[q - 1] == '.' || text[q - 1] == ':')) return null
        }
        return Prefix(qualifier, partial, s)
    }

    /** Whether [cursor] is inside a line comment or a string literal. This is a rough check of the current line only. */
    fun inCommentOrString(text: String, cursor: Int, lang: ScriptLang): Boolean {
        val lineStart = text.lastIndexOf('\n', cursor - 1) + 1
        if (cursor - lineStart > 2_000) return false
        var quote = 0.toChar()
        var i = lineStart
        while (i < cursor) {
            val c = text[i]
            if (quote != 0.toChar()) {
                if (c == '\\') i++ else if (c == quote) quote = 0.toChar()
            } else if (c == '"' || c == '\'' || c == '`') {
                quote = c
            } else if (lang == ScriptLang.LUA && c == '-' && i + 1 < cursor && text[i + 1] == '-') {
                return true
            } else if (lang == ScriptLang.JS && c == '/' && i + 1 < cursor && text[i + 1] == '/') {
                return true
            }
            i++
        }
        return quote != 0.toChar()
    }

    /**
     * Completions for the identifier at [cursor].
     * - After a known namespace (`http.`), it offers that namespace's members.
     * - Otherwise it offers globals, namespaces and keywords, once at least 2 characters are typed.
     *
     * Order of results:
     * - case-sensitive prefix matches before case-insensitive ones,
     * - API names before keywords,
     * - shorter names first,
     * - then alphabetical.
     */
    fun completions(text: String, cursor: Int, lang: ScriptLang): List<ApiDoc> {
        val p = prefixAt(text, cursor) ?: return emptyList()
        if (p.qualifier == null && p.partial.length < 2) return emptyList()
        if (p.qualifier != null && !ApiDocs.isNamespace(p.qualifier, lang)) return emptyList()
        if (inCommentOrString(text, cursor, lang)) return emptyList()
        return rank(ApiDocs.forLang(lang), p)
    }

    fun rank(docs: List<ApiDoc>, p: Prefix, limit: Int = 30): List<ApiDoc> {
        val candidates = docs.filter { d ->
            d.qualifier == p.qualifier && d.member.startsWith(p.partial, ignoreCase = true) &&
                    // A keyword or value that is already complete has nothing left to insert.
                    !(d.member == p.partial && (d.kind == ApiDoc.Kind.KEYWORD || d.kind == ApiDoc.Kind.VALUE))
        }
        return candidates.sortedWith(
            compareBy(
                { if (it.member.startsWith(p.partial)) 0 else 1 },
                { if (it.kind == ApiDoc.Kind.KEYWORD) 1 else 0 },
                { it.member.length },
                { it.member },
            )
        ).take(limit)
    }

    /** The text that replaces the partial identifier when the user accepts [doc]. */
    fun insertion(doc: ApiDoc, nextChar: Char?): String = when (doc.kind) {
        ApiDoc.Kind.FUNCTION -> if (nextChar == '(') doc.member else doc.member + "("
        ApiDoc.Kind.NAMESPACE -> if (nextChar == '.') doc.member else doc.member + "."
        else -> doc.member
    }

    /** The text after an edit the editor made for the user, and where the cursor goes. */
    data class Edited(val text: String, val cursor: Int)

    /**
     * [text] after the user accepts the completion [doc] at [cursor]: its [insertion] replaces the
     * identifier being typed. The cursor goes after it, and steps over a `(` or `.` that was already
     * there. Null when no identifier is being typed at [cursor].
     */
    fun accept(text: String, cursor: Int, doc: ApiDoc): Edited? {
        val p = prefixAt(text, cursor) ?: return null
        val next = text.getOrNull(cursor)
        val ins = insertion(doc, next)
        var after = p.start + ins.length
        // Step over an existing `(` / `.` that the insertion relied on.
        if ((doc.kind == ApiDoc.Kind.FUNCTION && next == '(') || (doc.kind == ApiDoc.Kind.NAMESPACE && next == '.')) after++
        return Edited(text.replaceRange(p.start, cursor, ins), after)
    }

    /**
     * [text] with the directive [line] (`-- @every `, `-- @command\n`) added. A directive is a line
     * of its own: it goes above the line the cursor is on. The cursor goes after it, to type what
     * follows, or to the line below when nothing follows ([line] ends with a line break).
     */
    fun insertDirective(text: String, cursor: Int, line: String): Edited {
        val start = if (cursor == 0) 0 else text.lastIndexOf('\n', cursor - 1) + 1
        val body = if (line.endsWith("\n")) line else line + "\n"
        val caret = start + if (line.endsWith("\n")) body.length else line.length
        return Edited(text.substring(0, start) + body + text.substring(start), caret)
    }

    /**
     * [text] with [block] (an example of several lines) added at [cursor], on lines of its own: a
     * line break goes before it when the cursor is inside a line, and after it unless a line break
     * follows. The cursor goes after it.
     */
    fun insertBlock(text: String, cursor: Int, block: String): Edited {
        val at = cursor.coerceIn(0, text.length)
        val before = if (at > 0 && text[at - 1] != '\n') "\n" else ""
        val after = if (at < text.length && text[at] == '\n') "" else "\n"
        val added = before + block.trimEnd('\n') + after
        return Edited(text.substring(0, at) + added + text.substring(at), at + added.length)
    }

    /**
     * The API entry to show docs for at [cursor]:
     * - the dotted name under or just before the cursor, if it is known;
     * - otherwise the innermost unclosed call `name(` before the cursor. It scans back at most 1000 chars.
     */
    fun docAt(text: String, cursor: Int, lang: ScriptLang): ApiDoc? {
        if (cursor < 0 || cursor > text.length) return null
        var end = cursor
        while (end < text.length && text[end].isIdent() && end - cursor < 64) end++
        dottedNameBefore(text, end)?.let { name -> ApiDocs.find(name, lang)?.let { return it } }

        var depth = 0
        var i = cursor - 1
        val stop = (cursor - 1_000).coerceAtLeast(0)
        while (i >= stop) {
            when (text[i]) {
                ')', ']', '}' -> depth++
                '[', '{' -> if (depth == 0) return null else depth--
                '(' -> if (depth == 0) {
                    var j = i
                    while (j > 0 && text[j - 1] == ' ') j--
                    return dottedNameBefore(text, j)?.let { ApiDocs.find(it, lang) }
                } else depth--
            }
            i--
        }
        return null
    }

    /** Returns the dotted name (like `http.get`) that ends at [end] (exclusive). */
    private fun dottedNameBefore(text: String, end: Int): String? {
        var s = end
        while (s > 0 && (text[s - 1].isIdent() || text[s - 1] == '.') && end - s < 64) s--
        val name = text.substring(s, end).trim('.')
        return name.ifEmpty { null }
    }

    /** Offset where [line] (1-based) starts. Returns the text length if the line is past the end. */
    fun lineStart(text: String, line: Int): Int {
        if (line <= 1) return 0
        var offset = 0
        repeat(line - 1) {
            val next = text.indexOf('\n', offset)
            if (next < 0) return text.length
            offset = next + 1
        }
        return offset
    }

    /**
     * The width of the widest line in [text], using [measure] for one line's width. The editor field
     * gets this width, so it does not need to measure the whole text before layout.
     * - [cellPx] is at least the width of any ASCII character. [tabPx] is the width of a tab.
     * - Any other character counts as two cells, because no glyph is wider.
     * - The line with the widest guess is measured first. Then only the lines whose guess is wider
     *   than that (few: a guess is never narrower than the line) are measured, widest guess first.
     * - It runs at every key in a text that doesn't wrap: one pass, over arrays of numbers.
     */
    fun widestLine(text: String, cellPx: Float, tabPx: Float, measure: (String) -> Float): Float {
        if (text.isEmpty()) return 0f
        var starts = IntArray(256)
        var guesses = FloatArray(256)
        var lines = 0
        var top = 0
        var start = 0
        var guess = 0f
        for (i in 0..text.length) {
            val c = if (i < text.length) text[i] else '\n'
            if (c == '\n') {
                if (lines == starts.size) {
                    starts = starts.copyOf(lines * 2)
                    guesses = guesses.copyOf(lines * 2)
                }
                starts[lines] = start
                guesses[lines] = guess
                if (guess > guesses[top]) top = lines
                lines++
                start = i + 1
                guess = 0f
            } else {
                guess += when (c) {
                    '\t' -> tabPx
                    in ' '..'~' -> cellPx
                    else -> 2 * cellPx
                }
            }
        }
        fun width(line: Int): Float {
            val end = text.indexOf('\n', starts[line]).let { if (it < 0) text.length else it }
            return measure(text.substring(starts[line], end))
        }

        var widest = width(top)
        val wider = (0 until lines).filter { it != top && guesses[it] > widest }
            .sortedByDescending { guesses[it] }
        for (line in wider) {
            if (guesses[line] <= widest) break
            widest = maxOf(widest, width(line))
        }
        return widest
    }

    /** The line (from 0) that the character at [offset] is on. */
    fun lineOf(text: String, offset: Int): Int {
        var line = 0
        for (i in 0 until offset.coerceIn(0, text.length)) if (text[i] == '\n') line++
        return line
    }

    /** Whether a line of [text] has more than [max] characters. It stops at the first one. */
    fun hasLineLongerThan(text: String, max: Int): Boolean {
        var start = 0
        while (true) {
            val end = text.indexOf('\n', start)
            if ((if (end < 0) text.length else end) - start > max) return true
            if (end < 0) return false
            start = end + 1
        }
    }

    /**
     * The text that inserting the icon [name] at [cursor] adds: the name in quotes, ready for
     * `icon = "sun"`, or the bare name when the cursor is already after a quote.
     */
    fun iconInsert(text: String, cursor: Int, name: String): String =
        if (cursor > 0 && text.getOrNull(cursor - 1) in setOf('"', '\'')) name else "\"$name\""

    /**
     * The language whose colors a file gets, from the ending of its [name]. Null: plain text.
     */
    fun syntaxFor(name: String): Syntax? = when (name.substringAfterLast('.', "").lowercase()) {
        "lua" -> Syntax.LUA
        "js", "mjs", "cjs" -> Syntax.JS
        "json" -> Syntax.JSON
        else -> null
    }

    private val PROSE = setOf("txt", "text", "md", "markdown", "org", "rst", "adoc", "tex")

    /**
     * Whether a file's lines wrap when it opens, from its [name]: writing does (notes, Markdown, a
     * file with no ending such as README), and code and data don't, as each of their lines means one thing.
     */
    fun wrapsByDefault(name: String): Boolean =
        name.substringAfterLast('.', "").lowercase().let { it.isEmpty() || it in PROSE }

    /** A finished run as the editor shows it: what happened, whether it failed, and the line that failed. */
    data class RunResult(val text: String, val failed: Boolean, val line: Int? = null)

    private val LINE_SUFFIX = Regex(""" \(line (\d+)\)$""")

    /**
     * Reads a run's recorded status. The status is one of:
     * - `ok in 812ms`
     * - `timeout`
     * - `stopped: <why>`
     * - `error: <message> (line 7)`
     *
     * Set [tapHint] for the editor's line, where a tap jumps to the failing line.
     */
    fun runResult(status: String?, timeoutSeconds: Long, tapHint: Boolean = true): RunResult =
        when {
            status == null -> RunResult("Ran · its output is in the log", failed = false)
            status.startsWith("ok in ") -> RunResult(
                "Ran in ${status.removePrefix("ok in ")} · its output is in the log",
                failed = false
            )

            status == "timeout" -> RunResult(
                "Stopped after ${timeoutSeconds}s (the time limit)",
                failed = true
            )

            status.startsWith("stopped: ") -> RunResult(
                "Stopped: ${status.removePrefix("stopped: ")}",
                failed = true
            )

            else -> {
                val line = LINE_SUFFIX.find(status)?.groupValues?.get(1)?.toIntOrNull()
                val message = status.removePrefix("error: ").replace(LINE_SUFFIX, "")
                // Lua puts the location first (`etest:13: attempt to …`). Remove it, because the line number is already shown.
                if (line != null) RunResult(
                    "Line $line: ${
                        message.replace(
                            Regex("""^\S+:$line:\s*"""),
                            ""
                        )
                    }" + if (tapHint) " · tap to go there" else "", failed = true, line = line
                )
                else RunResult("Error: $message", failed = true)
            }
        }

    /** Where a failed run stopped, and the error's words. */
    data class Failure(val at: CodePlace, val said: String)

    private val PLACE_SUFFIX = Regex(""" \((?:line (\d+)|(?:modules/)?([a-z0-9-]+):(\d+))\)$""")

    /**
     * The line a run's recorded [status] ends with, for an editor that has the plugin's modules too: `error: <message> (line 7)`
     * in the main file, `error: <message> (forecast:7)` in a module. Null when it has none.
     */
    fun failure(status: String?): Failure? {
        if (status == null || !status.startsWith("error: ")) return null
        val (line, module, moduleLine) = PLACE_SUFFIX.find(status)?.destructured ?: return null
        val at = CodePlace(module.ifEmpty { null }, line.ifEmpty { moduleLine }.toIntOrNull() ?: return null)
        // As in [runResult], without a place that the message starts with.
        return Failure(at, status.removePrefix("error: ").replace(PLACE_SUFFIX, "").replace(Regex("""^\S+:${at.line}:\s*"""), ""))
    }

    /** What the editor's message line adds after a plain Run of a script that takes arguments or events. */
    const val RUN_WITH_HINT = "Long-press Run for arguments or an event"

    /**
     * Whether a plain Run of [code] points to Run with…: the script is a command (`@command`, so it
     * can take arguments), it runs on an event (`@on`) or at a time (`@at`), it sets its own runs ([setsRuns]),
     * or it takes what is shared with it (`@share`).
     */
    fun offersRunWith(code: String): Boolean {
        val meta = com.mtwabpin.kolahal.script.ScriptMeta
        return meta.isCommand(code) || meta.events(code).isNotEmpty() || meta.at(code).isNotEmpty() || setsRuns(code) ||
                meta.shares(code).isNotEmpty()
    }

    /** Whether it can set runs for itself: it says `@uses schedule`, and has no screen of its own, which gets none. */
    fun setsRuns(code: String): Boolean {
        val meta = com.mtwabpin.kolahal.script.ScriptMeta
        return com.mtwabpin.kolahal.script.PlannedRuns.USES in meta.uses(code) && !meta.isScreen(code)
    }
}

/**
 * Undo history in steps, up to 200. A new step starts after a pause in typing or at a newline.
 * Only the current text is stored in full. Each step stores only what changed from the step before
 * ([Edit]), so the history of a big script is not 200 copies of it.
 */
internal class UndoHistory(
    initial: String,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /** At offset [at], [removed] was replaced by [inserted]. The rest of the text did not change. */
    private class Edit(val at: Int, val removed: String, val inserted: String) {
        fun redo(text: String) =
            text.substring(0, at) + inserted + text.substring(at + removed.length)

        fun undo(text: String) =
            text.substring(0, at) + removed + text.substring(at + inserted.length)

        companion object {
            fun between(before: String, after: String): Edit {
                val most = minOf(before.length, after.length)
                var start = 0
                while (start < most && before[start] == after[start]) start++
                var end = 0
                while (end < most - start && before[before.length - 1 - end] == after[after.length - 1 - end]) end++
                return Edit(
                    start,
                    before.substring(start, before.length - end),
                    after.substring(start, after.length - end)
                )
            }
        }
    }

    /** The text after the last step. [undo] steps back from this. */
    private var top = initial
    private var topNewlines = initial.count { it == '\n' }

    /** The steps that led to [top], oldest first. */
    private val undo = ArrayDeque<Edit>()

    /** Undone steps. The most recently undone step is last. */
    private val redo = ArrayDeque<Edit>()
    private var lastRecord = 0L

    /**
     * The text before the step that is still being typed. It is kept so it is not rebuilt on every
     * key press. The first [record] of each step sets it: after undo, redo or [checkpoint],
     * [lastRecord] is 0, so the next record starts a step.
     */
    private var stepStart: String = initial

    private fun setTop(text: String) {
        top = text
        topNewlines = text.count { it == '\n' }
    }

    fun record(text: String) {
        val now = clock()
        val newlines = text.count { it == '\n' }
        val newline = text.length > top.length && newlines != topNewlines
        if (now - lastRecord > 600 || newline || undo.isEmpty()) {
            stepStart = top
            undo.addLast(Edit.between(top, text))
            if (undo.size + 1 > 200) undo.removeFirst()
        } else {
            // The same step continues: it now goes from the text before the step to this text.
            undo.removeLast()
            undo.addLast(Edit.between(stepStart, text))
        }
        top = text
        topNewlines = newlines
        lastRecord = now
        redo.clear()
    }

    /** Makes the next [record] start a new undo step. Used around replace operations. */
    fun checkpoint() {
        lastRecord = 0
    }

    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun undo(): String? {
        val step = undo.removeLastOrNull() ?: return null
        redo.addLast(step)
        lastRecord = 0
        setTop(step.undo(top))
        return top
    }

    fun redo(): String? {
        val step = redo.removeLastOrNull() ?: return null
        undo.addLast(step)
        lastRecord = 0
        setTop(step.redo(top))
        return top
    }
}
