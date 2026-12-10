// LAST_UPDATED: [2026-12-10 Thu 12:54]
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
 * - a call that needs a `@uses` line the script lacks,
 * - `@` lines Kolahal doesn't know or can't read (`@evrey 1h`, `@at 25:00`, `@on unlok`,
 *   `@on notification com.example/chat`, `@widget graph`, `@icon sunn`, `@connects https://x.com/`),
 * - a script that makes requests without a `@connects` line.
 * These are hints, not errors. The script is saved either way.
 */
object ScriptCheck {
    /** Something to check on [line] (1-based). */
    data class Issue(val line: Int, val text: String)

    /** Every `@` line the header may have ([ScriptMeta]). */
    internal val DIRECTIVES = setOf(
        "command", "desc", "usage", "on", "uses", "secret", "option",
        "title", "author", "version", "tags", "every", "at", "notify", "requires", "widget", "gives", "icon",
        "connects", "service", "terms", "content",
    )

    /** The hint for a script that uses the internet without `@connects`: it reaches any address until it has one. */
    const val CONNECTS_MISSING = "List the hosts it reaches with @connects"

    /** The `@` lines of which only the first counts ([ScriptMeta.service]). */
    private val ONLY_ONE = setOf("service", "terms", "content")

    /** What is wrong with a `@widget <kind> [<size>]` line, whose text after `@widget` is [rest]. Null when it reads well. */
    private fun widgetIssue(rest: String): String? {
        val words = rest.trim().split(Regex("\\s+"))
        val kind = words[0]
        val size = words.getOrNull(1)
        return when {
            kind.isEmpty() -> "@widget needs a kind: ${WidgetKind.forScripts.joinToString(", ") { it.id }}"
            WidgetKind.named(kind) == null -> "@widget $kind isn't a kind: ${
                WidgetKind.forScripts.joinToString(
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
        return if (WidgetKind.named(kind) == null) widgetIssue(rest) else null
    }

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
    )

    /** The `@` lines a script with a screen of its own can't have ([ScriptMeta.isScreen]). */
    internal val SCREEN_REFUSES = setOf("every", "at", "on", "widget")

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
                "@$name doesn't work with @uses tty: a script that draws a full screen runs only when you start it"
            )
        }

        // A script that makes requests reaches any address until it lists its hosts.
        if (ScriptMeta.makesRequests(code) && !ScriptMeta.connects(code).declared) out += Issue(1, CONNECTS_MISSING)

        // The code with its comment lines emptied, because a note about `http.get` is not a call.
        val body = lines.joinToString("\n") { if (it.trimStart().startsWith(comment)) "" else it }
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
        // By line, the @connects hint last: a real mistake comes first in what saving says.
        return out.distinct().sortedWith(compareBy<Issue>({ it.text == CONNECTS_MISSING }, { it.line }))
    }
}
