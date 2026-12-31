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
 *   `@on notification com.example/chat`, `@widget graph`, `@icon sunn`, `@connects https://x.com/`,
 *   `@option goal 30 [number 0..20] …`).
 * - a `sleep` of more than it takes, most likely meant as milliseconds (`sleep(300)`),
 * - `@modules` and `require` that don't agree ([modulesIssues]),
 * - calls of a setup without the `@setup` line ([setupIssues]), and `db.load` or `db.read` with a file that isn't on the `@data` line.
 * A plugin's modules are read as its main file is, but for the header, which only the main file has.
 * These are hints, not errors. The script is saved either way.
 */
object ScriptCheck {
    /** Something to check on [line] (1-based) of the main file, or of the module [file] (`forecast`). */
    data class Issue(val line: Int, val text: String, val file: String? = null) {
        /** Where it is, as the editor says it: `line 12`, or `forecast:12`. */
        val place: String get() = if (file == null) "line $line" else "$file:$line"
    }

    /** Every `@` line the header may have ([ScriptMeta]). */
    internal val DIRECTIVES = setOf(
        "command", "desc", "usage", "on", "uses", "secret", "option",
        "title", "author", "version", "tags", "every", "at", "notify", "requires", "widget", "page", "shaders", "web", "modules", "data", "setup", "share", "gives", "icon",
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
        // The calls that go online, and the fields that hold a link or a picture (`{ url = link }`).
        ScriptAccess.INTERNET to Regex(
            """(?<![.\w])(http\s*\.\s*(get|request|cached)|rss\s*\.\s*(fetch|fresh)|web\s*\.\s*open|fmt\s*\.\s*link)\b""" +
                """|(?<=[{,]\s{0,60})(url|image)\b(?=\s*(:|=(?![=>])))"""
        ),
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
     * entry that is one. `save = true` and a run's own file need no folder. A name in a variable can't be told from those, so the run says it. [body] is [CodeText.codeOnly]'s, whose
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

    /** The line that declares [use], as [lang] writes a comment: `-- @uses internet`. A run's error gives it too ([HostApi.may]). */
    fun usesLine(lang: ScriptLang, use: String): String = (if (lang == ScriptLang.LUA) "--" else "//") + " @uses $use"

    private val directive = Regex("""^\s*(--|//)\s*@(\w+)\b[ \t]*(.*)$""")

    /** `require` where it is called or named, but not a field or a method of that name. */
    private val requireRef = Regex("""(?<![.\w:$])require\b(?!\s*(?::|=(?!=)))""")
    private val ownRequire = Regex("""\b(?:local|let|const|var|function)\s+require\b""")
    private val textArgument = Regex("""\s*(?:\(\s*(["'`])([^"'`\\\n]*)\1(?=\s*[,)])|(["'`])([^"'`\\\n]*)\3)""")

    /**
     * The first argument of the call whose name ends at [at] of [code], when it is a plain text. Null for any other, which only
     * the run knows: a variable, a template with ${…} in it, or a text joined with more.
     */
    private fun firstText(code: String, at: Int): String? {
        val m = textArgument.matchAt(code, at) ?: return null
        val said = m.groups[2]?.value ?: m.groups[4]?.value ?: return null
        return said.takeUnless { "\${" in it && m.value.endsWith("`") }
    }

    /** How many `require` calls of one file are read: enough for any plugin, and odd text ends soon. */
    private const val REQUIRES_MAX = 500

    /** Each `require` in [code]: where it is, and the name it is given, or null when that isn't a text. [body] is [CodeText.codeOnly]'s. */
    private fun requires(code: String, body: String): List<Pair<Int, String?>> =
        if (ownRequire.containsMatchIn(body)) emptyList()
        else requireRef.findAll(body).take(REQUIRES_MAX).map { m ->
            m.range.first to firstText(code, m.range.last + 1)
        }.toList()

    /** `sleep` with a plain number, its first group (also `1_500`, `1e3` and `.3`): the only call whose length can be told from the code. */
    private val plainSleep = Regex("""(?<![.\w:$])sleep\s*\(\s*((?:\d[\d_]*(?:\.\d*)?|\.\d+)(?:[eE][+-]?\d+)?)\s*\)""")

    /** A function of the plugin's own by that name, which takes what it likes. */
    private val ownSleep = Regex("""\b(?:local|let|const|var|function)\s+sleep\b""")

    private fun lineAt(text: String, offset: Int) = text.substring(0, offset).count { it == '\n' } + 1

    /**
     * Where the `@modules` line of [code], the `require` calls and the files don't agree. [modules]: the text of each module
     * by its name, null for one whose file is missing. Null when the files aren't known, and then only [code] is read.
     * kolahal-scripts' tools/rules.mjs says the same.
     */
    private fun modulesIssues(code: String, lang: ScriptLang, modules: Map<String, String?>?): List<Issue> {
        val out = ArrayList<Issue>()
        val named = LinkedHashMap<String, Int>()
        var hasLine = false
        val lines = code.lines()
        lines.take(ScriptMeta.headerSize(lines)).forEachIndexed { i, line ->
            val m = directive.find(line)?.takeIf { it.groupValues[2] == "modules" } ?: return@forEachIndexed
            hasLine = true
            ScriptMeta.usesNames(m.groupValues[3]).filter(PluginPack::isModuleName).forEach { named.putIfAbsent(it, i + 1) }
        }
        val called = requires(code, CodeText.codeOnly(code, lang)).map { (at, name) -> Triple(null as String?, lineAt(code, at), name) } +
            modules.orEmpty().flatMap { (file, text) ->
                if (text == null) emptyList()
                else requires(text, CodeText.codeOnly(text, lang)).map { (at, name) -> Triple(file, lineAt(text, at), name) }
            }
        if (named.isEmpty()) {
            // A line that names none has an issue of its own.
            if (!hasLine) called.firstOrNull()?.let { (_, line, _) ->
                out += Issue(line, "require needs a `${if (lang == ScriptLang.LUA) "--" else "//"} @modules` line")
            }
            return out
        }
        if (named.size > PluginPack.MAX_MODULES) out += Issue(
            named.values.first(), "@modules names ${named.size} modules: at most ${PluginPack.MAX_MODULES}"
        )
        for ((file, line, name) in called) if (name != null && name !in named) out += Issue(line, "require: '$name' isn't on the @modules line", file)
        if (modules != null) for ((name, line) in named) {
            // One over the most is left out of what a run gets, and has been said.
            if (name !in modules) continue
            if (modules[name] == null) out += Issue(line, "@modules $name: its file $name.${lang.ext} is missing")
            else if (called.none { it.third == name || it.third == null }) out += Issue(line, "@modules $name isn't used: nothing requires it")
        }
        return out
    }

    /**
     * What the editor says of the plugin with the main file [code] and its [modules]: the text of each by its name, null for
     * one whose file is missing. Null when its files aren't known. The main file's issues come first.
     */
    fun check(code: String, lang: ScriptLang, modules: Map<String, String?>? = null): List<Issue> {
        val lines = code.lines()
        val out = ArrayList<Issue>()
        // The lines of which only the first counts, as they come.
        val seen = HashSet<String>()

        lines.forEachIndexed { i, line ->
            val m = directive.find(line) ?: return@forEachIndexed
            val (mark, name, rest) = m.destructured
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
                "on" -> {
                    val read = ScriptMeta.readOn(rest)
                    read.problems.firstOrNull()?.let { out += Issue(i + 1, it.second) }
                    // An event of [EventTable] about your data runs nothing without its item.
                    for ((event) in read.events) EventTable.row(event)?.uses?.takeIf { it !in ScriptMeta.uses(code) }
                        ?.let { out += Issue(i + 1, "@on $event needs a `$mark @uses $it` line") }
                }
                // Read the names the same way a run does: a name in capitals, or after a tab, counts.
                "uses" -> ScriptMeta.usesNames(rest).firstOrNull { it !in ScriptMeta.USES }
                    ?.let {
                        out += Issue(
                            i + 1,
                            "@uses $it isn't valid: ${ScriptMeta.USES.joinToString(", ")}"
                        )
                    }

                "option" -> ScriptMeta.option(rest)?.let { (option, problem) ->
                    if (problem != null) out += Issue(i + 1, "@option ${option.name}: $problem")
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

                "modules" -> {
                    val names = ScriptMeta.usesNames(rest)
                    if (i >= ScriptMeta.headerSize(lines)) out += Issue(i + 1, "@modules counts only at the top, above the code")
                    else if (names.isEmpty()) out += Issue(i + 1, "@modules needs the names of its other code files, such as forecast, icons")
                    else names.firstOrNull { !PluginPack.isModuleName(it) }
                        ?.let { out += Issue(i + 1, "@modules $it isn't a module's name: small letters, digits and -, at most 40, without its ending") }
                }

                "data" -> {
                    val names = ScriptMeta.usesNames(rest)
                    val files = names.filter(PluginDataFiles::isData)
                    // Below the header, a shader in a string may have an `@data` line of its own.
                    if (i >= ScriptMeta.headerSize(lines)) {
                        if (files.isNotEmpty()) out += Issue(i + 1, "@data counts only at the top, above the code")
                    } else if (names.isEmpty()) out += Issue(i + 1, "@data needs the names of its data files, such as words.json, birds.jsonl")
                    else if (files.size < names.size) out += Issue(
                        i + 1, "@data ${names.first { it !in files }} isn't a data file's name: small letters, digits and -, at most 40, then .json or .jsonl"
                    )
                }

                "setup" -> if (i >= ScriptMeta.headerSize(lines)) out += Issue(i + 1, "@setup counts only at the top, above the code")
                else if (ScriptMeta.setupNumber(rest) == null) out += Issue(i + 1, "@setup ${rest.trim()} isn't a number: @setup, or @setup 2 to set it up again")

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

        ScriptMeta.dataNames(code).takeIf { it.size > PluginDataFiles.MAX_FILES }?.let { names ->
            out += Issue(lines.indexOfFirst { directive.find(it)?.groupValues?.get(2) == "data" } + 1, "@data names ${names.size} files: at most ${PluginDataFiles.MAX_FILES}")
        }
        out += modulesIssues(code, lang, modules)
        out += setupIssues(code, code, lang, file = null)
        for ((file, text) in modules.orEmpty()) if (text != null) out += setupIssues(code, text, lang, file)
        val uses = ScriptMeta.uses(code)
        out += codeIssues(code, lang, uses, file = null)
        val inModules = modules.orEmpty().flatMap { (file, text) ->
            if (text == null) emptyList()
            else (headerIssues(file, text) + codeIssues(text, lang, uses, file) + out.filter { it.file == file }).distinct().sortedBy { it.line }
        }
        return out.filter { it.file == null }.distinct().sortedBy { it.line } + inModules
    }

    private val setupCall = Regex("""(?<![.\w])(db\s*\.\s*load|setup\s*\.\s*step)\b""")
    private val dataCall = Regex("""(?<![.\w])db\s*\.\s*(load|read)\b""")

    /** A table of the plugin's own by the name of one of ours, which has the functions it likes. */
    private fun hasOwn(body: String, space: String) = Regex("""(?<![.\w])$space\s*=[^=]""").containsMatchIn(body)

    /**
     * What the setup calls in [code], the main file [main] or its module [file], need of the main file's header: the `@setup`
     * line, and each data file on the `@data` line. kolahal-scripts' tools/rules.mjs says the same.
     */
    private fun setupIssues(main: String, code: String, lang: ScriptLang, file: String?): List<Issue> {
        val out = ArrayList<Issue>()
        val body = CodeText.codeOnly(code, lang)
        val mark = if (lang == ScriptLang.LUA) "--" else "//"
        val own = listOf("db", "setup").filterTo(HashSet()) { hasOwn(body, it) }
        if (ScriptMeta.setup(main) == null) setupCall.findAll(body)
            .firstOrNull { it.value.substringBefore('.').trim() !in own }
            ?.let { out += Issue(lineAt(body, it.range.first), "${it.value.replace(Regex("\\s"), "")} needs a `$mark @setup` line", file) }
        if ("db" in own) return out
        val named = ScriptMeta.data(main)
        for (hit in dataCall.findAll(body).take(REQUIRES_MAX)) {
            val name = firstText(code, hit.range.last + 1) ?: continue
            if (name !in named) out += Issue(lineAt(body, hit.range.first), "db.${hit.groupValues[1]}: '$name' isn't on the @data line", file)
        }
        return out
    }

    /** Whether [code] has a line of a plugin's header. */
    internal fun hasHeader(code: String): Boolean = code.lineSequence().any { line -> directive.find(line)?.groupValues?.get(2) in DIRECTIVES }

    /** The header lines of the module [file], whose text is [code]: they do nothing there. */
    private fun headerIssues(file: String, code: String): List<Issue> = code.lines().mapIndexedNotNull { i, line ->
        directive.find(line)?.groupValues?.get(2)?.takeIf { it in DIRECTIVES }
            ?.let { Issue(i + 1, "@$it counts for nothing in a module: only the main file has a header", file) }
    }

    /** What [code] calls that the API doesn't have, or that needs a `@uses` line the plugin lacks: it has [uses]. [file]: as [Issue.file]. */
    private fun codeIssues(code: String, lang: ScriptLang, uses: Set<String>, file: String?): List<Issue> {
        val out = ArrayList<Issue>()
        // The code without its comments and the text of its strings ([CodeText.codeOnly]): a note about `http.get`
        // is not a call, and neither is "kolahal-backup.json" or "notes.txt".
        val body = CodeText.codeOnly(code, lang)
        fun lineOf(offset: Int) = lineAt(body, offset)
        for ((use, call) in NEEDS) {
            if (use in uses) continue
            val hit = call.find(body) ?: continue
            out += Issue(
                lineOf(hit.range.first),
                "${hit.value.replace(Regex("\\s"), "")} needs a `${usesLine(lang, use)}` line",
                file,
            )
        }

        if (PluginFolders.USES !in uses) for ((offset, what) in namedFiles(code, body)) {
            out += Issue(lineOf(offset), "$what needs a `${usesLine(lang, PluginFolders.USES)}` line", file)
        }

        // kolahal-scripts' tools/rules.mjs says the same.
        if (!ownSleep.containsMatchIn(body)) for (hit in plainSleep.findAll(body)) {
            if (hit.groupValues[1].replace("_", "").toDouble() * 1000 > HostApi.SLEEP_MAX_MS) out += Issue(lineOf(hit.range.first), HostApi.SLEEP_TOO_LONG, file)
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
                            ),
                    file,
                )
            }
        }
        return out
    }
}
