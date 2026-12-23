// LAST_UPDATED: [2026-12-23 Wed 11:23]
// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.widgets.WidgetIcons
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize

/**
 * What the editor points out when you save a script. It reads only the script's text and finds:
 * - a name the API doesn't have (`http.gte`),
 * - a call that needs a `@uses` line the script lacks, and a file it names outside `files` ([namedFiles]),
 * - `@` lines Kolahal doesn't know or can't read (`@evrey 1h`, `@at 25:00`, `@on unlok`,
 *   `@on notification com.example/chat`, `@widget graph`, `@icon sunn`, `@connects https://x.com/`).
 * These are hints, not errors. The script is saved either way.
 */
object ScriptCheck {
    /** Something to check on [line] (1-based). */
    data class Issue(val line: Int, val text: String)

    /** Every `@` line the header may have ([ScriptMeta]). */
    internal val DIRECTIVES = setOf(
        "command", "desc", "usage", "on", "uses", "secret", "option",
        "title", "author", "version", "tags", "every", "at", "notify", "requires", "widget", "page", "shaders", "web", "share", "gives", "icon",
        "connects", "service", "terms", "content",
    )

    /** The `@` lines of which only the first counts ([ScriptMeta.service]). */
    private val ONLY_ONE = setOf("service", "terms", "content")

    /**
     * What is wrong with a `@widget <kind> [<size>]` line, whose text after `@widget` is [rest]. Null
     * when it reads well.
     */
    private fun widgetIssue(rest: String): String? {
        val words = rest.trim().split(Regex("\\s+"))
        val kind = words[0]
        val size = words.getOrNull(1)
        return when {
            kind.isEmpty() -> "@widget needs a kind: ${WidgetKind.forWidgets.joinToString(", ") { it.id }}"
            !isWidget(kind) -> "@widget $kind isn't a kind: ${
                WidgetKind.forWidgets.joinToString(
                    ", "
                ) { it.id }
            }"

            size != null && WidgetSize.named(size) == null -> "@widget $kind $size isn't a size: ${
                WidgetSize.entries.joinToString(
                    ", "
                ) { it.id }
            }"

            else -> null
        }
    }

    /**
     * What the editor says about [code]'s `@widget` line when its kind isn't one Kolahal draws, so
     * the script has no widget ([ScriptMeta.widget]): `@widget stats isn't a kind: …`. A run's
     * `widget.show` says the same. Null when there is no such line, or its kind is one.
     */
    fun widgetKindIssue(code: String): String? {
        val rest = code.lineSequence().mapNotNull { directive.find(it) }
            .firstOrNull { it.groupValues[2] == "widget" }?.groupValues?.get(3) ?: return null
        val kind = rest.trim().split(Regex("\\s+"))[0]
        return if (!isWidget(kind)) widgetIssue(rest) else null
    }

    /** Whether a widget can be of the kind called [kind]. A web card can't: it goes on a page alone. */
    private fun isWidget(kind: String) = WidgetKind.named(kind)?.pageOnly == false

    /** What each `@uses` name allows a script to call. Every name of [ScriptMeta.USES] has its calls here (ScriptUsesTest). */
    internal val NEEDS = linkedMapOf(
        "notifications" to Regex("""(?<![.\w])notifications\s*\.\s*recent\b"""),
        "clipboard" to Regex("""(?<![.\w])clipboard\s*\.\s*\w+"""),
        "apps" to Regex("""(?<![.\w])apps\s*\.\s*list\b"""),
        "commands" to Regex("""(?<![.\w])launcher\s*\.\s*run\b"""),
        "dnd" to Regex("""(?<![.\w])device\s*\.\s*(dnd|setDnd)\b"""),
        "work" to Regex("""(?<![.\w])device\s*\.\s*(work|setWork)\b"""),
        // Only the calls themselves. A script may have a table of its own that is called `notes` or `feeds`.
        "todos" to Regex("""(?<![.\w])todos\s*\.\s*(list|setDone)\b"""),
        "notes" to Regex("""(?<![.\w])notes\s*\.\s*list\b"""),
        "reminders" to Regex("""(?<![.\w])reminders\s*\.\s*list\b"""),
        "calendar" to Regex("""(?<![.\w])calendar\s*\.\s*events\b"""),
        "feeds" to Regex("""(?<![.\w])feeds\s*\.\s*unread\b"""),
        "usage" to Regex("""(?<![.\w])usage\s*\.\s*(today|days|data|summary|unused)\b"""),
        "tty" to Regex("""(?<![.\w])tty\s*\.\s*screen\b"""),
        "effects" to Regex("""(?<![.\w])shader\s*\.\s*play\b"""),
        "termux" to Regex("""(?<![.\w])termux\s*\.\s*run\b"""),
        "backup" to Regex("""(?<![.\w])backup\s*\.\s*(text|zip|files)\b"""),
        PlannedRuns.USES to Regex("""(?<![.\w])schedule\s*\.\s*(at|list|cancel)\b"""),
        PluginFolders.USES to Regex("""(?<![.\w])files\s*\.\s*(list|read|write|delete)\b"""),
        PluginWallpaper.USES to Regex("""(?<![.\w])wallpaper\s*\.\s*set\b"""),
        PluginItems.USES to Regex("""(?<![.\w])(todos|notes|reminders)\s*\.\s*add\b"""),
    )

    private val request = Regex("""(?<![.\w])http\s*\.\s*request\s*[({]""")
    private val tableInCall = Regex("""^\(\s*\{""")

    /** The calls whose first argument may be the name of a file in the folder. */
    private val takesFile = listOf("wallpaper" to "set", "http" to "base64", "files" to "zip", "db" to "export")
        .associate { (space, name) -> "$space.$name" to Regex("""(?<![.\w])$space\s*\.\s*$name\b""") }
    private val firstIsText = Regex("""^\s*\(?\s*["'`]""")

    /** `save = "` or `file: "` in the options of `http.request`. The first group is the sign between the two. */
    private val namesFile = listOf("save", "file").associateWith { Regex("""(?<![.\w$])["']?$it["']?\s*([:=])(?!=)\s*["'`]""") }

    /**
     * An entry of `files.zip`'s list that is a name: a text alone between the list's separators, or the `file` of one.
     * Its `name` and its `text` are no files.
     */
    private val zipsFile = listOf(
        Regex("""[{\[,]\s*(["'`])(?:\\.|(?!\1)[^\\\n])*\1\s*[,;}\]]"""),
        Regex("""(?<![.\w$])["']?file["']?\s*[:=](?!=)\s*["'`]"""),
    )

    /**
     * Where [code] names a file of the plugin's folder outside `files.list` and its like, which needs `@uses files` too:
     * `http.request` with a `save` or `file` that is a text, the calls of [takesFile] with one, and `files.zip` with an
     * entry that is one. `save = true` and a run's own file need no folder. A name in a variable can't be told from those, so the run says it. [body] is [codeOnly]'s, whose
     * offsets are [code]'s. kolahal-scripts' tools/rules.mjs says the same.
     */
    private fun namedFiles(code: String, body: String): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        for (call in request.findAll(body)) {
            val start = call.range.last
            // The options are one bracket deep in `http.request{ … }`, and two in `http.request({ … })`. What is
            // deeper is another table's, such as the fields of `headers`.
            val own = if (tableInCall.containsMatchIn(body.substring(start))) 2 else 1
            val options = StringBuilder()
            var depth = 0
            for (k in start until body.length) {
                when (body[k]) {
                    '(', '{', '[' -> depth++
                    ')', '}', ']' -> depth--
                }
                options.append(if (depth <= own) code[k] else ' ')
                if (depth == 0) break
            }
            for ((name, field) in namesFile) {
                // The sign must be code: one inside a string or a comment is blank in [body].
                val hit = field.findAll(options).any { m -> m.groups[1]?.let { body[start + it.range.first] != ' ' } == true }
                if (hit) out += call.range.first to "http.request's $name with a name"
            }
        }
        for ((call, regex) in takesFile) {
            regex.findAll(body).firstOrNull { firstIsText.containsMatchIn(code.substring(it.range.last + 1)) }
                ?.let { out += it.range.first to "$call with a name" }
        }
        for (call in takesFile.getValue("files.zip").findAll(body)) {
            val open = body.indexOf('(', call.range.last)
            if (open < 0 || body.substring(call.range.last + 1, open).isNotBlank()) continue
            val arguments = code.substring(open, closing(body, open))
            if (zipsFile.any { it.containsMatchIn(arguments) }) out += call.range.first to "files.zip with a file's name"
        }
        return out
    }

    /** Where the bracket at [open] in [body] closes, or the end of [body]. */
    private fun closing(body: String, open: Int): Int {
        var depth = 0
        for (k in open until body.length) {
            when (body[k]) {
                '(', '{', '[' -> depth++
                ')', '}', ']' -> if (--depth == 0) return k + 1
            }
        }
        return body.length
    }

    /** The `@` lines a script with a screen of its own can't have ([ScriptMeta.isScreen]). */
    internal val SCREEN_REFUSES = setOf("every", "at", "on", "widget", "share")

    private val directive = Regex("""^\s*(--|//)\s*@(\w+)\b[ \t]*(.*)$""")

    fun check(code: String, lang: ScriptLang): List<Issue> {
        val lines = code.lines()
        val out = ArrayList<Issue>()
        val comment = if (lang == ScriptLang.LUA) "--" else "//"
        // The lines of which only the first counts, as they come.
        val seen = HashSet<String>()

        lines.forEachIndexed { i, line ->
            val m = directive.find(line) ?: return@forEachIndexed
            val (_, name, rest) = m.destructured
            when (name) {
                !in DIRECTIVES -> out += Issue(
                    i + 1,
                    "Unknown directive @$name" + (DIRECTIVES.firstOrNull {
                        CommandParsing.editDistance(
                            it,
                            name
                        ) <= 2
                    }?.let { ": @$it?" } ?: ""))

                "every" if CommandParsing.parseInterval(rest.trim())?.takeIf { it >= 0 } == null ->
                    out += Issue(
                        i + 1,
                        "@every ${rest.trim()} isn't an interval: 15m, 1h, 1d or off"
                    )

                "at" -> rest.split(',', ' ').filter { it.isNotBlank() }
                    .firstOrNull { ScriptScheduler.normalizeTime(it) == null }
                    ?.let { out += Issue(i + 1, "@at $it isn't a time: HH:mm, such as 07:30") }

                // An unknown event, a package name that isn't one, or one after an event other than notification.
                "on" -> ScriptMeta.readOn(rest).problems.firstOrNull()
                    ?.let { out += Issue(i + 1, it.second) }
                // Read the names the same way a run does: a name in capitals, or after a tab, counts.
                "uses" -> ScriptMeta.usesNames(rest).firstOrNull { it !in ScriptMeta.USES }
                    ?.let {
                        out += Issue(
                            i + 1,
                            "@uses $it isn't valid: ${ScriptMeta.USES.joinToString(", ")}"
                        )
                    }

                "widget" -> widgetIssue(rest)?.let { out += Issue(i + 1, it) }
                "icon" -> when (val icon = rest.trim()) {
                    "" -> out += Issue(i + 1, "@icon needs a name: Icons in the reference lists them")
                    else -> if (!WidgetIcons.isName(icon)) out += Issue(i + 1, "@icon $icon isn't an icon name: Icons in the reference lists them")
                }

                "share" -> {
                    val kinds = ScriptMeta.SHARES.joinToString(", ")
                    val words = ScriptMeta.usesNames(rest)
                    if (words.isEmpty()) out += Issue(i + 1, "@share needs what it takes: $kinds")
                    words.firstOrNull { it !in ScriptMeta.SHARES }
                        ?.let { out += Issue(i + 1, "@share $it isn't valid: $kinds") }
                }

                "shaders" -> {
                    val names = ScriptMeta.usesNames(rest)
                    if (names.isEmpty()) out += Issue(i + 1, "@shaders needs the names of the shaders it brings, such as rings, waves")
                    names.firstOrNull { !PluginPack.isShader(it) }
                        ?.let { out += Issue(i + 1, "@shaders $it isn't a name: small letters, digits and -, at most 40") }
                }

                "web" -> {
                    val names = ScriptMeta.usesNames(rest)
                    if (names.isEmpty()) out += Issue(i + 1, "@web needs the names of the web files it brings, such as lesson.html, lesson.css")
                    names.firstOrNull { !PluginPack.isWeb(it) }
                        ?.let { out += Issue(i + 1, "@web $it isn't a web file's name: small letters, digits and -, at most 40, then .html, .css, .js or .svg") }
                }

                "gives" -> ScriptMeta.usesNames(rest).firstOrNull { !ShaderValues.NAME.matches(it) }
                    ?.let { out += Issue(i + 1, "@gives $it isn't a name: small letters, digits, - and _, at most 20") }

                "connects" -> {
                    val words = ScriptMeta.usesNames(rest)
                    if (words.isEmpty()) out += Issue(i + 1, "@connects needs a host: api.example.com, *.example.com, or * for any address")
                    words.firstOrNull { !ScriptMeta.isHostPattern(it) }?.let {
                        out += Issue(i + 1, "@connects $it isn't a host: no scheme, path or port, such as api.example.com")
                    }
                }
            }
            if (name in ONLY_ONE && !seen.add(name)) {
                out += Issue(i + 1, "Only the first @$name line counts")
            } else when (name) {
                "service" -> if (rest.isBlank()) out += Issue(i + 1, "@service needs the service's name, such as Urban Dictionary")
                "terms" -> if (!ScriptMeta.isTermsAddress(rest.trim())) out += Issue(i + 1, "@terms needs an https address of the service's terms")
                "content" -> if (ScriptMeta.Content.named(rest) == null) {
                    val kinds = ScriptMeta.Content.entries.joinToString(", ") { it.id }
                    out += Issue(i + 1, if (rest.isBlank()) "@content needs a kind: $kinds" else "@content ${rest.trim()} isn't a kind: $kinds")
                }
            }
        }

        // A script with a screen of its own is a command only: these lines count for nothing in it.
        if (ScriptMeta.isScreen(code)) lines.forEachIndexed { i, line ->
            val m = directive.find(line) ?: return@forEachIndexed
            val (_, name, rest) = m.destructured
            val off = name == "every" && CommandParsing.parseInterval(rest.trim()) == 0
            if (name in SCREEN_REFUSES && !off) out += Issue(
                i + 1,
                "@$name doesn't work with @uses tty: a plugin that draws a full screen runs only when you start it"
            )
        }

        // The code without its comments and the text of its strings ([codeOnly]): a note about `http.get`
        // is not a call, and neither is "kolahal-backup.json" or "notes.txt".
        val body = codeOnly(code, lang)
        fun lineOf(offset: Int) = body.substring(0, offset).count { it == '\n' } + 1
        val uses = ScriptMeta.uses(code)
        for ((use, call) in NEEDS) {
            if (use in uses) continue
            val hit = call.find(body) ?: continue
            out += Issue(
                lineOf(hit.range.first),
                "${hit.value.replace(Regex("\\s"), "")} needs a `$comment @uses $use` line"
            )
        }

        if (PluginFolders.USES !in uses) for ((offset, what) in namedFiles(code, body)) {
            out += Issue(lineOf(offset), "$what needs a `$comment @uses ${PluginFolders.USES}` line")
        }

        val docs = ApiDocs.all.filter { lang in it.langs }
        val names = docs.mapTo(HashSet()) { it.name }
        val spaces = docs.filter { it.kind == ApiDoc.Kind.NAMESPACE }.map { it.name }
        for (ns in spaces) {
            // If the script defines its own table with that name, the script fills it, so skip it.
            if (Regex("""(?<![.\w])(local\s+|let\s+|const\s+|var\s+)?$ns\s*=[^=]""").containsMatchIn(
                    body
                )
            ) continue
            for (hit in Regex("""(?<![.\w])$ns\s*\.\s*([A-Za-z_]\w*)""").findAll(body)) {
                val member = hit.groupValues[1]
                if ("$ns.$member" !in names) out += Issue(
                    lineOf(hit.range.first),
                    "$ns.$member isn't in the API" + (
                            names.filter { it.startsWith("$ns.") }
                                .minByOrNull { CommandParsing.editDistance(it, "$ns.$member") }
                                ?.takeIf { CommandParsing.editDistance(it, "$ns.$member") <= 2 }
                                ?.let { ": $it?" } ?: ""
                            ))
            }
        }
        return out.distinct().sortedBy { it.line }
    }

    /**
     * [code] with its comments and string literals turned into spaces, so that [check] looks for calls
     * in code only. Line breaks stay where they are, so every offset keeps its line.
     * - Lua: `-- …` to the end of the line, `--[[ … ]]` and `--[==[ … ]==]`; '…' and "…", where a
     *   backslash escapes the next character; long strings `[[ … ]]` and `[==[ … ]==]`.
     * - JavaScript: `// …` to the end of the line and `/* … */`; '…' and "…" as in Lua; template
     *   literals `…`, whose `${ … }` parts are code again, with strings and templates of their own.
     * - A quoted string that no quote closes ends at the end of its line, as the languages read it.
     *   So a quote that starts no string (in a regular expression, `/'/`) hides only the rest of its line.
     * - A long string, long comment, block comment or template that never closes runs to the end.
     */
    internal fun codeOnly(code: String, lang: ScriptLang): String {
        val out = code.toCharArray()
        val n = code.length
        fun blank(from: Int, to: Int) {
            for (k in from until minOf(to, n)) if (out[k] != '\n') out[k] = ' '
        }
        // Where a quoted string that starts at [start] ends: after its closing quote, or at its line's end.
        fun quotedEnd(start: Int): Int {
            val quote = code[start]
            var k = start + 1
            while (k < n) {
                when (code[k]) {
                    '\\' -> k += 2
                    quote -> return k + 1
                    '\n' -> return k
                    else -> k++
                }
            }
            return n
        }

        fun lineEnd(start: Int): Int = code.indexOf('\n', start).let { if (it < 0) n else it }
        if (lang == ScriptLang.LUA) {
            // The level of a Lua long bracket at [start] (`[[` is 0, `[==[` is 2), or -1 when there is none.
            fun level(start: Int): Int {
                if (start >= n || code[start] != '[') return -1
                var k = start + 1
                while (k < n && code[k] == '=') k++
                return if (k < n && code[k] == '[') k - start - 1 else -1
            }

            fun longEnd(start: Int, level: Int): Int {
                val close = "]" + "=".repeat(level) + "]"
                val k = code.indexOf(close, start + level + 2)
                return if (k < 0) n else k + close.length
            }

            var i = 0
            while (i < n) {
                val c = code[i]
                val end = when {
                    c == '-' && i + 1 < n && code[i + 1] == '-' ->
                        level(i + 2).let { if (it >= 0) longEnd(i + 2, it) else lineEnd(i) }
                    c == '[' -> level(i).let { if (it >= 0) longEnd(i, it) else -1 }
                    c == '"' || c == '\'' -> quotedEnd(i)
                    else -> -1
                }
                if (end < 0) i++ else {
                    blank(i, end); i = end
                }
            }
            return String(out)
        }
        // For each `${ … }` open around this point: the braces opened inside it and not closed yet.
        val subs = ArrayList<Int>()
        var inTemplate = false
        var i = 0
        while (i < n) {
            val c = code[i]
            val next = if (i + 1 < n) code[i + 1] else ' '
            if (inTemplate) {
                when {
                    c == '\\' -> { blank(i, i + 2); i += 2 }
                    c == '`' -> { blank(i, i + 1); i++; inTemplate = false }
                    c == '$' && next == '{' -> { blank(i, i + 2); i += 2; subs += 0; inTemplate = false }
                    else -> { blank(i, i + 1); i++ }
                }
                continue
            }
            when {
                c == '/' && next == '/' -> lineEnd(i).let { blank(i, it); i = it }
                c == '/' && next == '*' -> code.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }.let { blank(i, it); i = it }
                c == '"' || c == '\'' -> quotedEnd(i).let { blank(i, it); i = it }
                c == '`' -> { blank(i, i + 1); i++; inTemplate = true }
                c == '{' -> { if (subs.isNotEmpty()) subs[subs.lastIndex]++; i++ }
                c == '}' && subs.isNotEmpty() -> {
                    // The `}` that closes a `${`: what follows is the template's text again.
                    if (subs.last() == 0) {
                        subs.removeAt(subs.lastIndex); blank(i, i + 1); inTemplate = true
                    } else subs[subs.lastIndex]--
                    i++
                }
                else -> i++
            }
        }
        return String(out)
    }
}
