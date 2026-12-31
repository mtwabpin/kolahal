// REVIEWED: no
package com.mtwabpin.kolahal.script

import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.sha256Hex
import com.mtwabpin.kolahal.script.ScriptMeta.value
import com.mtwabpin.kolahal.shader.ShaderValues
import com.mtwabpin.kolahal.widgets.FormField
import com.mtwabpin.kolahal.widgets.WidgetIcons
import com.mtwabpin.kolahal.widgets.WidgetKind
import com.mtwabpin.kolahal.widgets.WidgetSize
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Directives read from a script's comments:
 *
 *   -- @command            (or `// @command` in JS) — the script can be run from the prompt by name
 *   -- @desc <text>        — a one-line description shown in `help` and suggestions
 *   -- @usage <args>       — the arguments, written like a built-in usage line (`[random|<number>]`);
 *                            empty when there are none. Used for suggestions and `launch.instant`
 *   -- @on <event>[, ...]  — run when a device event happens (see [EVENTS]); the payload is `event`.
 *                            `notification <package> …` runs only for those apps ([notificationApps])
 *   -- @uses <what>[, ...] — what it needs, the internet too (see [USES]); without it, those calls fail
 *   -- @secret <NAME> <site> <description> — a key you set, read with secrets.get, sent only to <site> ([Secret])
 *   -- @option <name> <default> <description> — a setting you change without editing the code, read as options.<name> ([Option]).
 *                            `[number 0..20]`, `[date]`, `[time]` or `[app]` before the description says what it takes ([OptionField])
 *   -- @connects <host> [<host> ...] — the hosts its requests go to; a request to another one stops the run ([connects])
 *
 * Directives that name the outside service it talks to, for About this service ([service]):
 *
 *   -- @service <name>     — the service's name as people know it: Urban Dictionary
 *   -- @terms <https URL>  — its terms or privacy page
 *   -- @content ai|people|data — what its answers are: written by an AI, by people on the web, or facts (the default)
 *
 * Directives that describe the script, so a script file is complete on its own (Get plugins reads these too):
 *
 *   -- @title <text>       — its name for people: Hacker News
 *   -- @icon <name>        — an icon name, as a widget's ([WidgetIcons]): its log lines end with it in place of its name ([icon])
 *   -- @author <name>, @version <x.y>, @tags <word>[, ...]
 *   -- @every <15m|1h|1d>, @at <HH:mm>[, ...], @notify — the timers and notifications it suggests,
 *                            set when it is added from a file or Get plugins
 *   -- @requires <x.y.z>   — the oldest Kolahal it works with; older versions don't import it
 *   -- @gives <name>[, ...] — the values it gives shaders ([gives])
 *   -- @shaders <name>[, ...] — the shaders it brings ([shaders], [PluginPack])
 *   -- @web <file>[, ...]  — the web files it brings, for its page's web cards ([web], [PluginPack])
 *   -- @modules <name>[, ...] — its other code files, for `require` ([modules], [PluginModules])
 *   -- @data <file>[, ...] — the data files it brings, `.json` or `.jsonl`, for `db.load` and `db.read` ([data], [PluginDataFiles])
 *   -- @setup [<number>]   — it is set up before its first use, and again when the number changes ([setup], [PluginSetup])
 *   -- @widget <kind> [<size>] — it has a widget for the widgets page ([Widget]): `@widget stat 2x1`
 *   -- @page [<args>]      — it has a page (`page.show`): `gui <name>` runs it with these arguments ([page])
 *   -- @share <kind>[, ...] — it takes what you share from another app: text, link, image ([shares], [PluginShare])
 */
object ScriptMeta {
    /**
     * The first Kolahal with `@modules`: a plugin that has the line says it needs this one or a later one, as an older
     * Kolahal would run its main file without them.
     */
    const val MODULES_SINCE = "1.17.0"

    /** The Kolahal that knows `@data` and `@setup` lines ([PluginSetup]). */
    const val DATA_SINCE = "1.28.0"

    /**
     * What a script's code says of itself, each read once, when first asked ([parse]). The script list
     * changes at every run, but code rarely does: the Scripts screen, the widgets, the command list
     * and each access check read the details from here, not from the code again.
     *
     * Its header lines are read from its main file [code] alone: a header line in one of its [modules] counts for nothing.
     * What the code does ([goesOnline], [setsStatus], [postsNotifications], [hasPage], [usage]) is read from them all.
     */
    class Parsed(private val code: String, private val files: Collection<String> = emptyList()) {
        private val names by lazy { listOf(Names(code)) + files.map(::Names) }
        val title by lazy { title(code) }
        val icon by lazy { icon(code) }
        val description by lazy { description(code) }
        val author by lazy { author(code) }
        val version by lazy { version(code) }
        val isCommand by lazy { isCommand(code) }
        val isScreen by lazy { isScreen(code) }
        val events by lazy { events(code) }
        val notificationApps by lazy { notificationApps(code) }
        val uses by lazy { uses(code) }
        val secrets by lazy { secrets(code) }
        val options by lazy { options(code) }
        val widget by lazy { widget(code) }
        val gives by lazy { gives(code) }
        val shaders by lazy { shaders(code) }
        val web by lazy { web(code) }
        val modules by lazy { modules(code) }
        val data by lazy { data(code) }
        val setup by lazy { setup(code) }
        val goesOnline get() = names.any { it.online }
        val connects by lazy { connects(code) }
        val service by lazy { service(code) }
        val setsStatus get() = names.any { it.status }
        val postsNotifications get() = names.any { it.notify }
        val page by lazy { page(code) }
        val hasPage by lazy { page != null || names.any { it.showsPage } }
        val shares by lazy { shares(code) }

        /** The command line's usage for a script called [name] ([usage]). */
        fun usage(name: String): String? = usage(code, name).takeUnless { it == name && usageLine.find(code) == null && files.any(::readsArgs) }
    }

    /**
     * The codes last parsed, the least used left out first. It must be more than the scripts a phone has:
     * the lists are read in the same order each time, so with one script too many none would be found again.
     */
    private const val PARSED_KEPT = 256
    private val parsed = object : LinkedHashMap<Any, Parsed>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Any, Parsed>) =
            size > PARSED_KEPT
    }

    /** [code]'s details, read once per version of the code ([Parsed]). Any thread. */
    fun parse(code: String): Parsed =
        synchronized(parsed) { parsed.getOrPut(code) { Parsed(code) } }

    /** The same for a plugin with [modules], text by name ([PluginPack.modules]): what its code does is read from them too. */
    fun parse(code: String, modules: Map<String, String>): Parsed =
        if (modules.isEmpty()) parse(code)
        else synchronized(parsed) { parsed.getOrPut(code to modules) { Parsed(code, modules.values) } }

    // The header's patterns look for spaces and tabs, not \s: that takes line ends too, and in a file of blank lines each search would
    // run to the end of them from every line.
    private val command = Regex("""^[ \t]*(--|//)[ \t]*@command\b""", RegexOption.MULTILINE)
    private val desc = Regex("""^[ \t]*(--|//)[ \t]*@desc[ \t]+(.+)$""", RegexOption.MULTILINE)
    private val usageLine = Regex("""^[ \t]*(--|//)[ \t]*@usage\b[ \t]*(.*)$""", RegexOption.MULTILINE)
    private val argRef = Regex("""\b(args|argline)\b""")
    private val on = Regex("""^[ \t]*(--|//)[ \t]*@on\b(.*)$""", RegexOption.MULTILINE)
    private val usesLine = Regex("""^[ \t]*(--|//)[ \t]*@uses\b(.*)$""", RegexOption.MULTILINE)
    private val notifyLine = Regex("""^[ \t]*(--|//)[ \t]*@notify\b""", RegexOption.MULTILINE)
    private val spaces = Regex("\\s+")

    /**
     * What a script may ask for with `@uses`. This line alone says what it may ask for: its code is never searched for it.
     * - `internet`: requests (http.*, rss.*), pictures by address, links in its output, and web.open. `commands` and
     *   `termux` bring it along ([withInternet])
     * - `notifications`: notifications.recent and the `@on notification` trigger
     * - `clipboard`
     * - `apps`: apps.list
     * - `commands`: launcher.run (terminal commands and other scripts)
     * - `dnd`: device.dnd and device.setDnd (Do Not Disturb)
     * - `work`: device.work and device.setWork (the work profile)
     * - `todos`: todos.list, todos.setDone and the `@on todo` trigger (your todo list: reading it, and marking a todo done or open)
     * - `notes`: notes.list
     * - `reminders`: reminders.list and the `@on reminder` trigger
     * - `calendar`: calendar.events (the phone's calendar; Kolahal also needs Android's calendar permission)
     * - `feeds`: feeds.unread (the unread items of the feeds you follow)
     * - `usage`: usage.* (your screen time, data use and unused apps)
     * - `tty`: tty.screen (a full-screen screen of its own over home). It makes the script a command only ([isScreen])
     * - `effects`: shader.play (a one-off shader over home, for some seconds)
     * - `termux`: termux.run (a command line run in Termux)
     * - `backup`: backup.text, backup.zip and backup.files (the whole backup, as Export everything writes it, to upload somewhere)
     * - `schedule`: schedule.at, schedule.list and schedule.cancel (the script sets its own next runs, [PlannedRuns])
     * - `files`: files.*, and a name in http.request's save and file, in wallpaper.set, http.base64, files.zip or db.export (one folder you pick, [PluginFolders])
     * - `wallpaper`: wallpaper.set (a picture as the wallpaper, [PluginWallpaper])
     * - `add`: todos.add, notes.add and reminders.add (it adds and reads nothing, [PluginItems])
     * The user allows each one ([ScriptAccess]).
     *
     * A new name here also needs:
     * - its label and help ([ScriptAccess.label], [ScriptAccess.help]): the access and install dialogs show them,
     * - its calls in [ScriptCheck], so the editor says when the `@uses` line is missing,
     * - its short name and its pill icon (`USES_SHORT` and `PILL_ICONS`, in ui/),
     * - its name in the `allowed` entry of [ApiDocs], and a row in the `@uses` tables of the site's
     *   scripting/overview.md and of skill.md (assets/skill/scripts.md),
     * - its place in [ScriptAccess.PRIVATE] or [ScriptAccess.NOT_PRIVATE]: whether it reads data about you.
     * ScriptUsesTest checks the first three and the two tables, ScriptPrivacyTest the last.
     */
    val USES = listOf(
        ScriptAccess.INTERNET,
        "notifications",
        "clipboard",
        "apps",
        "commands",
        "dnd",
        "work",
        "todos",
        "notes",
        "reminders",
        "calendar",
        "feeds",
        "usage",
        "tty",
        "effects",
        "termux",
        "backup",
        PlannedRuns.USES,
        PluginFolders.USES,
        PluginWallpaper.USES,
        PluginItems.USES,
    )

    /** Known names from every `@uses` line, with the internet that some of them need ([withInternet]). Unknown names are ignored. */
    fun uses(code: String): Set<String> {
        val named = withInternet(usesLine.findAll(code).flatMap { m -> usesNames(m.groupValues[2]) }.toSet())
        return USES.filterTo(LinkedHashSet()) { it in named }
    }

    /**
     * [names] with `internet` when one of them needs it: `commands`, as a search sends its words to a site, and
     * `termux`, as a command there reaches any site. So an author needn't write both.
     */
    fun withInternet(names: Set<String>): Set<String> =
        if (names.any { it in NEED_INTERNET }) names + ScriptAccess.INTERNET else names

    private val NEED_INTERNET = setOf("commands", HostApi.TERMUX)

    /** The names on one `@uses` line, after `@uses`. They can be separated by commas, spaces or tabs, in any case. */
    fun usesNames(rest: String): List<String> =
        rest.split(',', ' ', '\t').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    /** Events a script can subscribe to with `@on`. Those of [EventTable] are listened for only while a script uses them. */
    val EVENTS =
        listOf("unlock", "charger", "unplug", "wifi", "offline", "vpn", "notification", "boot", "headset") + EventTable.NAMES

    /** The events that tell about your data, and the `@uses` item without which each runs nothing ([ScriptAccess.Grants.runsOn]). */
    val EVENT_USES: Map<String, String> = mapOf("notification" to "notifications") +
        EventTable.ROWS.mapNotNull { row -> row.uses?.let { row.name to it } }

    /** Whether it runs by its name: it says `@command`, or it has a screen of its own ([isScreen]). */
    fun isCommand(code: String) = command.containsMatchIn(code) || isScreen(code)

    /**
     * Whether it has a full-screen screen of its own: it says `@uses tty`. Such a script is a command
     * and nothing else, as a screen that takes home unasked would be in the way. So its `@every`, `@at`,
     * `@on` and `@widget` lines count for nothing: [every], [at], [events] and [widget] read none.
     */
    fun isScreen(code: String) = ScreenSession.USES in uses(code)

    /** Why a script with a screen of its own has no timer, event or widget, after its name. */
    const val SCREEN_ONLY = "runs only when you start it\nIt draws a full screen"

    /** What a script can take from another app's share menu, with `@share` ([PluginShare]). */
    val SHARES = listOf("text", "link", "image")

    private val shareLine = Regex("""^[ \t]*(--|//)[ \t]*@share\b(.*)$""", RegexOption.MULTILINE)

    /**
     * The kinds on its `@share` lines, of [SHARES]. Unknown words are ignored. None for a script with a
     * screen of its own, which only its name starts ([isScreen]).
     */
    fun shares(code: String): Set<String> {
        val named = shareLine.findAll(code).flatMap { usesNames(it.groupValues[2]) }.toSet()
        return if (named.isEmpty() || isScreen(code)) emptySet() else SHARES.filterTo(LinkedHashSet()) { it in named }
    }

    /**
     * [code] without its comments and the prose in its strings ([CodeText.names]). Where its language isn't known, its
     * `@share` lines go first: their word `image` isn't a picture that the script fetches.
     */
    internal fun bare(code: String) =
        CodeText.names(if ("@share" in code && CodeText.langOf(code) == null) shareLine.replace(code, "") else code)

    /** The names in the code of a script, all read from one scan of it ([bare]). */
    private class Names(code: String) {
        val status: Boolean
        val notify: Boolean
        val online: Boolean
        val showsPage: Boolean

        init {
            val bare = bare(code)
            status = namesStatus(bare)
            notify = notifyRef.containsMatchIn(bare)
            online = onlineRef.containsMatchIn(bare)
            showsPage = pageShowRef.containsMatchIn(bare)
        }
    }

    /**
     * An `event` like the one that [name] brings (or that a daily [time] brings, `at`), with made-up
     * values. Used to try a script from the editor. A notification comes from the first of [apps], the
     * script's [notificationApps], when it names some, so the script doesn't stop at its check of `event.pkg`.
     * A daily time's `event.times` are [times], the script's daily times, or else that time alone.
     * A share is of the kind [share]; its run gets a sample picture for `image` ([HostApi.withSample]).
     */
    fun sampleEvent(
        name: String,
        time: String? = null,
        apps: List<String>? = null,
        times: List<String>? = null,
        share: String? = null,
    ): Map<String, Any?> = when (name) {
        PluginShare.EVENT -> when (share) {
            "image" -> mapOf("name" to name, "kind" to share)
            "link" -> mapOf(
                "name" to name, "kind" to share,
                "text" to "https://example.com/article", "url" to "https://example.com/article", "title" to "An article",
            )

            else -> mapOf("name" to name, "kind" to "text", "text" to "Some words from another app")
        }

        "charger" -> mapOf("name" to name, "level" to 64, "plug" to "ac")
        "unplug" -> mapOf("name" to name, "level" to 64)
        "notification" -> {
            val pkg = apps?.firstOrNull()
            mapOf(
                "name" to name,
                // The app's name isn't known here: the last word of its package stands for it.
                "app" to (pkg?.substringAfterLast('.')?.replaceFirstChar { it.uppercase() } ?: "Messages"),
                "pkg" to (pkg ?: "com.google.android.apps.messaging"),
                "title" to "Alice",
                "text" to "Running late, there in 10",
                "time" to System.currentTimeMillis() / 1000,
            )
        }

        "headset" -> mapOf("name" to name, "type" to "wired", "device" to "Headset", "mic" to true)
        "wifi" -> mapOf("name" to name, "network" to "wifi")
        "vpn" -> mapOf("name" to name, "on" to true)
        "boot" -> mapOf("name" to name, "uptime" to 42)
        "at" -> (time ?: "09:00").let { t ->
            mapOf("name" to name, "time" to t, "times" to (times?.takeIf { t in it } ?: listOf(t)))
        }
        SetupRun.EVENT -> mapOf("name" to name, "first" to true)
        PlannedRuns.USES -> mapOf(
            "name" to name,
            "id" to PlannedRuns.DEFAULT_ID,
            "at" to System.currentTimeMillis() / 1000,
        )
        else -> mapOf("name" to name) + EventTable.row(name)?.sample?.invoke().orEmpty()
    }

    private val onlineRef = Regex("""\b(http|rss)\s*\.\s*\w""")

    /** Whether the code makes web requests or reads feeds (`http.`, `rss.`). A timed run of it waits for a network. */
    fun goesOnline(code: String) = onlineRef.containsMatchIn(bare(code))

    private val screenCall = Regex("""\btty\s*\.\s*screen\b""")

    /** Whether the code opens a screen of its own (`tty.screen`): its run may go on as long as the screen does. */
    fun opensScreen(code: String) = screenCall.containsMatchIn(bare(code))

    // Not the name of a table's field: `status = "On time"` in Lua, `status: "On time"` after `{` or `,` in JavaScript.
    private val statusRef = Regex("""(?<![.:\w])(?:status\b(?!\s*(?::|=(?!=)))|(?<![{,]\s{0,60})status\s*:)""")
    private val statusCall = Regex("""(?<![.:\w])(?<!function\s{1,9})status\s*\(""")

    // A variable or a parameter of the script's own that has the name: `local code, status = …`, `(status) => …`.
    private val ownStatus = Regex("""(?<![.:\w])(?:(?:local|const|let|var)\s+(?:[\w$]+\s*,\s*)*status\b|(?:const|let|var)\s*\{[^{}]*\bstatus\b[^{}]*\}|function\b[^()]*\((?:[^()]*,)?\s*status\s*[,)]|status\s*=>)|\((?:[^()]*,)?\s*status\s*(?:,[^()]*)?\)\s*=>""")
    private val notifyRef = Regex("""(?<![.:\w@])notify\b""")

    /**
     * Whether the code names `status`, for its header line, or `notify`, for posting notifications. It decides which
     * switches and menu items are shown for the script, never what the script may do ([ScriptAccess]).
     * Any mention of the name in the code counts (`local show = status`). A comment doesn't, nor prose in a string
     * ([CodeText.names]). A field such as `res.status`, a table's own (`status = "On time"`, as a trip has), or the
     * `@notify` line, doesn't count either. Nor does a variable of the script's own called status, unless it calls `status(…)`.
     */
    fun setsStatus(code: String) = namesStatus(bare(code))

    private fun namesStatus(bare: String) =
        statusRef.containsMatchIn(bare) && (statusCall.containsMatchIn(bare) || !ownStatus.containsMatchIn(bare))

    fun postsNotifications(code: String) = notifyRef.containsMatchIn(bare(code))

    /**
     * Whether a run of the script can send something out by itself: it declares the internet, or [keepsInternet]
     * ([KeptInternet]), and has a host for its requests ([connects]) or runs commands in Termux.
     */
    fun sendsOut(code: String, keepsInternet: Boolean = false): Boolean = parse(code).run {
        (keepsInternet || ScriptAccess.INTERNET in uses) &&
            (connects.hosts.isNotEmpty() || HostApi.TERMUX in uses)
    }

    /** `@connects *`: any address, for a script that fetches the addresses you give it. */
    const val ANY_HOST = "*"

    private val connectsLine = Regex("""^[ \t]*(--|//)[ \t]*@connects\b(.*)$""", RegexOption.MULTILINE)
    private val hostName = Regex("""^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$""")

    /**
     * The hosts a script's own requests go to, from its `@connects` lines ([connects]).
     * - [hosts]: each one in lowercase: `api.github.com`, `*.example.com`, or `*` for any address.
     * - [declared]: the script has a `@connects` line. A script without one reaches any address, as with
     *   `*`, once it has the internet.
     */
    data class Connects(val hosts: List<String>, val declared: Boolean) {
        /** Whether a request may go to [host] ([hostAllowed]). */
        fun allows(host: String): Boolean = hostAllowed(hosts, host)

        /** Whether it reaches any address (`*`). */
        val any: Boolean get() = ANY_HOST in hosts
    }

    /**
     * Whether [host] is one of [hosts], as `@connects` writes them. Case doesn't count, nor a dot at
     * the end of [host].
     * - `*` allows every host.
     * - `*.example.com` allows each subdomain of example.com, at any depth, but not example.com itself.
     * - Any other entry allows that host alone.
     */
    fun hostAllowed(hosts: Collection<String>, host: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        if (h.isEmpty()) return false
        return hosts.any { p ->
            p == ANY_HOST || p == h || (p.startsWith("*.") && h.endsWith(p.substring(1)))
        }
    }

    /**
     * Whether [word] can stand in a `@connects` line: `*`, a host, or `*.` and a host. A host has
     * no scheme, path or port: letters, digits, `-` and dots. Read in lowercase.
     */
    fun isHostPattern(word: String): Boolean {
        val w = word.lowercase()
        return w == ANY_HOST || hostName.matches(w.removePrefix("*."))
    }

    /** The words of every `@connects` line, as written. Spaces or commas separate them. */
    internal fun connectsWords(code: String): List<String> =
        connectsLine.findAll(code).flatMap { usesNames(it.groupValues[2]) }.toList()

    /**
     * The script's `@connects` hosts ([Connects]). Several lines add up; a word that isn't a host
     * ([isHostPattern]) is left out, and the editor's check names it. Without a line, any address.
     */
    fun connects(code: String): Connects {
        val declared = connectsLine.containsMatchIn(code)
        if (!declared) return Connects(listOf(ANY_HOST), false)
        val hosts = connectsWords(code).filter(::isHostPattern).map { it.trimEnd('.') }.distinct()
        return Connects(hosts, true)
    }

    /** What a service's answers are: `@content ai|people|data`. */
    enum class Content(val id: String) {
        /** Written by an AI. */
        AI("ai"),

        /** Written by people on the web. */
        PEOPLE("people"),

        /** Facts from a service: weather, prices. */
        DATA("data");

        companion object {
            /** The kind named [word], in any case, or null. */
            fun named(word: String?): Content? = entries.firstOrNull { it.id == word?.trim()?.lowercase() }
        }
    }

    /**
     * The outside service a script talks to, from its `@connects`, `@service`, `@terms` and
     * `@content` lines ([service]). About this service shows it before the script's access.
     * - [name]: `@service`, the name people know it by. Null without the line.
     * - [terms]: `@terms`, an https address of its terms or privacy page. Null without a valid one.
     * - [content]: `@content`; [Content.DATA] without the line.
     */
    data class Service(
        val connects: Connects,
        val name: String?,
        val terms: String?,
        val content: Content,
    ) {
        /**
         * The four lines as one value, which changes when any of them does: About this service shows
         * again then. The order of the hosts doesn't count. Null for a script without `@connects`,
         * which has no notice.
         */
        val fingerprint: String?
            get() = if (!connects.declared) null else sha256Hex(
                listOf(
                    "connects=" + connects.hosts.sorted().joinToString(" "),
                    "service=" + name.orEmpty(),
                    "terms=" + terms.orEmpty(),
                    "content=" + content.id,
                ).joinToString("\n").toByteArray()
            )
    }

    /** The script's service lines ([Service]). The first `@service`, `@terms` and `@content` line counts. */
    fun service(code: String): Service = Service(
        connects(code),
        value(code, "service"),
        terms(code),
        Content.named(value(code, "content")) ?: Content.DATA,
    )

    /** `@terms`: its address when it is an https one, else null. The editor's check names a wrong one. */
    fun terms(code: String): String? =
        value(code, "terms")?.takeIf(::isTermsAddress)

    /** Whether [link] can be a `@terms` address: an https one. */
    fun isTermsAddress(link: String): Boolean =
        link.toHttpUrlOrNull()?.isHttps == true

    fun description(code: String): String? =
        desc.find(code)?.groupValues?.get(2)?.let(::words)?.ifEmpty { null }

    /**
     * The words of a directive, [raw], as Kolahal's own lines may show them: without the log's style marks
     * ([StyledText.strip]), so a plugin's code can't put a link or a tag in them, and without spaces around them.
     */
    private fun words(raw: String): String = StyledText.strip(raw).trim()

    /** The text after a `@<name>` directive, or null when there is none or it is empty. */
    private fun value(code: String, name: String): String? =
        valueRegex(name).find(code)?.groupValues?.get(2)?.let(::words)?.takeIf { it.isNotEmpty() }

    /** The pattern of each directive [value] looks for, made once: a directive is looked for many times. */
    private val valueRegexes = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun valueRegex(name: String): Regex =
        valueRegexes.getOrPut(name) {
            Regex(
                """^[ \t]*(--|//)[ \t]*@$name\b[ \t]*(.*)$""",
                RegexOption.MULTILINE
            )
        }

    /**
     * `@secret OWM_KEY api.openweathermap.org Your OpenWeather API key`: a value you set in the
     * script's sheet or with `script secret`. The script reads it with `secrets.get("OWM_KEY")`.
     * It is sent only to [hosts] or their subdomains (`*` means any host).
     */
    data class Secret(val name: String, val hosts: List<String>, val desc: String) {
        fun allows(host: String): Boolean = hosts.any {
            it == "*" || host.equals(it, ignoreCase = true) || host.endsWith(
                ".$it",
                ignoreCase = true
            )
        }
    }

    private val secretLine = Regex("""^[ \t]*(--|//)[ \t]*@secret\b[ \t]*(.*)$""", RegexOption.MULTILINE)
    private val secretName = Regex("^[A-Za-z][A-Za-z0-9_]{0,39}$")

    // After the name come the sites, joined by commas (spaces around them allowed), then the description.
    private val secretRest = Regex("""^([^\s,]+(?:\s*,\s*[^\s,]+)*)\s*(.*)$""")

    /** Every well-formed `@secret` line (a name, then its hosts). If a name appears twice, the first line wins. */
    fun secrets(code: String): List<Secret> = secretLine.findAll(code).mapNotNull { m ->
        val parts = words(m.groupValues[2]).split(spaces, limit = 2)
        val name = parts.getOrNull(0)?.takeIf(secretName::matches) ?: return@mapNotNull null
        val rest = secretRest.find(parts.getOrNull(1).orEmpty()) ?: return@mapNotNull null
        val hosts =
            rest.groupValues[1].split(',').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        Secret(name, hosts, rest.groupValues[2].trim())
    }.distinctBy { it.name }.toList()

    /**
     * `@option city London The city to show`: a setting you change in the script's sheet or with
     * `script set`, without editing its code. The script reads it as `options.city`.
     * - The default is one word, `"quoted words"` or `""`.
     * - `metric|imperial` makes a choice. Its first value is the default.
     * - `[number 0..20]`, `[date]`, `[time]` or `[app]` before the description makes it a form's [field]
     *   ([OptionField]). Null for text and for a choice.
     */
    data class Option(
        val name: String,
        val default: String,
        val choices: List<String>,
        val desc: String,
        val field: FormField? = null,
    )

    private val optionLine = Regex("""^[ \t]*(--|//)[ \t]*@option\b[ \t]*(.*)$""", RegexOption.MULTILINE)
    private val optionName = Regex("^[A-Za-z][A-Za-z0-9_]{0,31}$")
    private val optionRest = Regex("^(\"[^\"]*\"|\\S+)\\s*(.*)$")

    /** Every well-formed `@option` line. If a name appears twice, the first line wins. */
    fun options(code: String): List<Option> =
        optionLine.findAll(code).mapNotNull { m -> option(m.groupValues[2])?.first }.distinctBy { it.name }.toList()

    /**
     * What an `@option` line says, from the [line]'s text after `@option`, and what is wrong with the brackets
     * before its description ([OptionField.read]), if anything. Null when it names no option.
     */
    internal fun option(line: String): Pair<Option, String?>? {
        val parts = words(line).split(spaces, limit = 2)
        val name = parts.getOrNull(0)?.takeIf(optionName::matches) ?: return null
        val rest = optionRest.find(parts.getOrNull(1).orEmpty().trim()) ?: return Option(name, "", emptyList(), "") to null
        val raw = rest.groupValues[1]
        val choices =
            if (!raw.startsWith('"') && '|' in raw) raw.split('|').filter { it.isNotEmpty() }
                .distinct() else emptyList()
        val read = OptionField.read(name, raw, choices.isNotEmpty(), rest.groupValues[2].trim())
        return Option(
            name,
            choices.firstOrNull() ?: raw.removeSurrounding("\""),
            choices,
            read.desc,
            read.field,
        ) to read.problem
    }

    /** `@widget stat 2x1`: the script has a widget of this [kind]. [size] is the size it gets when placed. */
    data class Widget(val kind: WidgetKind, val size: WidgetSize)

    private val widgetLine = Regex("""^[ \t]*(--|//)[ \t]*@widget\b[ \t]*(.*)$""", RegexOption.MULTILINE)

    /**
     * The script's `@widget <kind> [<size>]` line. The first such line counts.
     * - Null when there is no line, or when its kind is not one Kolahal draws as a widget ([WidgetKind.forWidgets]).
     * - Without a size, or with a word that is not a size ([WidgetSize]), the kind's own size is used.
     *   So a wrong size does not hide the widget.
     */
    fun widget(code: String): Widget? {
        if (isScreen(code)) return null
        val words =
            widgetLine.find(code)?.groupValues?.get(2)?.split(' ', '\t')?.filter { it.isNotBlank() }
                ?: return null
        val kind = WidgetKind.named(words.firstOrNull())?.takeUnless { it.pageOnly } ?: return null
        return Widget(kind, WidgetSize.named(words.getOrNull(1)) ?: kind.size)
    }

    private val pageLine = Regex("""^[ \t]*(--|//)[ \t]*@page\b[ \t]*(.*)$""", RegexOption.MULTILINE)

    /**
     * The arguments of the script's `@page [<args>]` line, which `gui <name>` runs it with to open its
     * page: "" for none. Null without the line. The first such line counts.
     */
    fun page(code: String): String? = pageLine.find(code)?.groupValues?.get(2)?.trim()

    private val pageShowRef = Regex("""(?<![.:\w])page\.show\b""")

    /** Whether the script has a page: a `@page` line ([page]), or a call of `page.show`. */
    fun hasPage(code: String): Boolean = page(code) != null || pageShowRef.containsMatchIn(bare(code))

    private val givesLine = Regex("""^[ \t]*(--|//)[ \t]*@gives\b(.*)$""", RegexOption.MULTILINE)

    /** The names of the values it gives shaders with `shader.give` ([ShaderValues]), from its `@gives` lines: at most [ShaderValues.MAX]. */
    fun gives(code: String): List<String> =
        givesLine.findAll(code).flatMap { usesNames(it.groupValues[2]) }
            .filter(ShaderValues.NAME::matches).distinct().take(ShaderValues.MAX).toList()

    private val shadersLine = Regex("""^[ \t]*(--|//)[ \t]*@shaders\b(.*)$""", RegexOption.MULTILINE)

    /** The names of the shaders it brings with it, from its `@shaders` lines ([PluginPack]). A word that can't be a shader's name is left out. */
    fun shaders(code: String): List<String> =
        shadersLine.findAll(code).flatMap { usesNames(it.groupValues[2]) }.filter(PluginPack::isShader).distinct().toList()

    private val webLine = Regex("""^[ \t]*(--|//)[ \t]*@web\b(.*)$""", RegexOption.MULTILINE)

    /** The names of the web files it brings with it, from its `@web` lines, as [shaders]: `lesson.html`. */
    fun web(code: String): List<String> = webWords(code).filter(PluginPack::isWeb)

    /** The words on the `@web` lines of [code]. */
    private fun webWords(code: String): List<String> =
        webLine.findAll(code).flatMap { usesNames(it.groupValues[2]) }.distinct().toList()

    /** [code] with its `@web` lines naming [names], as [withModules]. */
    fun withWeb(code: String, lang: ScriptLang, names: List<String>): String =
        withNames(code, lang, "web", webLine, names + (webWords(code) - web(code).toSet() - names.toSet()))

    private val modulesLine = Regex("""^[ \t]*(--|//)[ \t]*@modules\b(.*)$""", RegexOption.MULTILINE)

    /**
     * How many of [lines], a plugin's from its first one on, are its header: comments and empty lines, up to the code. The
     * `@modules` line counts only there, as the editor writes it: below, the same words can be the text of a string.
     */
    internal fun headerSize(lines: List<String>): Int =
        lines.indexOfFirst { line -> line.isNotBlank() && line.trimStart().let { !it.startsWith("--") && !it.startsWith("//") } }
            .let { if (it < 0) lines.size else it }

    /** The words on the `@modules` lines of [code]'s header. */
    private fun modulesWords(code: String): List<String> {
        if ("@modules" !in code) return emptyList()
        val lines = code.split("\n")
        return lines.take(headerSize(lines)).mapNotNull { modulesLine.find(it.removeSuffix("\r")) }.flatMap { usesNames(it.groupValues[2]) }.distinct()
    }

    /** The names of its modules, from its header's `@modules` lines: `forecast`, for `modules/forecast.lua`. At most [PluginPack.MAX_MODULES]. */
    fun modules(code: String): List<String> = modulesWords(code).filter(PluginPack::isModuleName).take(PluginPack.MAX_MODULES)

    private val dataLine = Regex("""^[ \t]*(--|//)[ \t]*@data\b(.*)$""")
    private val setupLine = Regex("""^[ \t]*(--|//)[ \t]*@setup\b(.*)$""")

    /** What follows [found] on the lines of [code]'s header. Below it, a shader in a string may have an `@data` line of its own. */
    private fun inHeader(code: String, key: String, found: Regex): List<String> {
        if (key !in code) return emptyList()
        val lines = code.split("\n")
        return lines.take(headerSize(lines)).mapNotNull { found.find(it.removeSuffix("\r"))?.groupValues?.get(2) }
    }

    /** The names of its data files, from its header's `@data` lines: `words.json`. At most [PluginDataFiles.MAX_FILES]. */
    fun data(code: String): List<String> = dataNames(code).take(PluginDataFiles.MAX_FILES)

    /** As [data], but all of them. */
    internal fun dataNames(code: String): List<String> = inHeader(code, "@data", dataLine).flatMap(::usesNames).distinct().filter(PluginDataFiles::isData)

    /**
     * The number on its `@setup` line: 1 without one there, or with a word that is no number ([setupNumber]). Null without the
     * line. A plugin with a screen of its own is set up as any other.
     */
    fun setup(code: String): Int? = inHeader(code, "@setup", setupLine).firstOrNull()?.let { setupNumber(it) ?: 1 }

    /** The number that [rest], the text after `@setup`, says: 1 for none, null for anything else than a whole number from 1 on. */
    internal fun setupNumber(rest: String): Int? = rest.trim().let { if (it.isEmpty()) 1 else it.toIntOrNull()?.takeIf { n -> n >= 1 } }

    /**
     * [code] with its `@modules` lines naming [names], and nothing else changed. The first line is written anew where it
     * is, and the others go. Without one, the line comes after the header's last one. No [names]: no line. A word there that
     * [modules] doesn't take, such as a ninth name, stays at the end.
     */
    fun withModules(code: String, lang: ScriptLang, names: List<String>): String =
        withNames(code, lang, "modules", modulesLine, names + (modulesWords(code) - modules(code).toSet() - names.toSet()))

    /**
     * [code] with the `@[key]` lines of its header, which [found] matches, as one line with [words] ([withModules]). A plugin can
     * bring hundreds of web files: more words than fit in [LINE] characters go on, on further lines, as kolahal-scripts takes no longer ones.
     */
    private fun withNames(code: String, lang: ScriptLang, key: String, found: Regex, words: List<String>): String {
        val mark = if (lang == ScriptLang.LUA) "--" else "//"
        val lines = code.split("\n")
        val size = headerSize(lines)
        // A file with Windows line endings keeps them.
        val end = if (lines.first().endsWith("\r")) "\r" else ""
        val line = words.fold(emptyList<String>()) { made, word ->
            val longer = made.lastOrNull()?.let { "$it, $word" }
            if (longer != null && longer.length <= LINE) made.dropLast(1) + longer else made + "$mark @$key $word"
        }.takeIf { it.isNotEmpty() }?.joinToString("$end\n")
        val at = lines.take(size).indexOfFirst { found.containsMatchIn(it.removeSuffix("\r")) }
        if (at < 0) {
            if (line == null) return code
            val last = lines.take(size).indexOfLast { headerLine.containsMatchIn(it) }
            return (lines.take(last + 1) + (line + end) + lines.drop(last + 1)).joinToString("\n")
        }
        return lines.mapIndexedNotNull { i, text ->
            when {
                i >= size || !found.containsMatchIn(text.removeSuffix("\r")) -> text
                i == at && line != null -> line + if (text.endsWith("\r")) "\r" else ""
                else -> null
            }
        }.joinToString("\n")
    }

    /** The longest line [withNames] writes. */
    private const val LINE = 300

    private val headerLine = Regex("""^\s*(--|//)\s*@[a-z]+\b""")

    fun title(code: String): String? = value(code, "title")

    /**
     * `@icon battery_charging_full`: the icon its log lines end with in the GUI style, in place of its
     * name. Kolahal's own names or Material Symbols names, with `.fill` for the filled form
     * ([WidgetIcons.isName]). Null when there is no line, or its word is no icon name: the editor's
     * check names it ([ScriptCheck]).
     */
    fun icon(code: String): String? = value(code, "icon")?.takeIf(WidgetIcons::isName)

    fun author(code: String): String? = value(code, "author")

    fun version(code: String): String? = value(code, "version")

    /** `@every 1h`: the interval it suggests, in minutes. Null if there is none (or it is `off`). */
    fun every(code: String): Int? =
        value(code, "every")?.takeUnless { isScreen(code) }?.let { com.mtwabpin.kolahal.commands.CommandParsing.parseInterval(it) }
            ?.takeIf { it > 0 }

    /** `@at 07:00, 18:30`: the daily times it suggests, as "HH:mm". */
    fun at(code: String): List<String> =
        value(code, "at")?.takeUnless { isScreen(code) }?.split(',', ' ')?.filter { it.isNotBlank() }
            ?.mapNotNull(ScriptScheduler::normalizeTime)
            ?.distinct()?.sorted().orEmpty()

    /**
     * A script's interval after its code changes from [old] to [new]. [current] is the interval now.
     * - A new or changed `@every` line sets the interval.
     * - A removed `@every` line undoes the interval it had set. A timer set in the sheet stays.
     * - A script that now has a screen of its own has none ([isScreen]).
     */
    fun intervalAfter(old: String, new: String, current: Int): Int {
        if (isScreen(new)) return 0
        val was = every(old)?.coerceAtLeast(ScriptScheduler.MIN_INTERVAL_MIN)
        val now = every(new)?.coerceAtLeast(ScriptScheduler.MIN_INTERVAL_MIN)
        return when {
            now == was -> current
            now != null -> now
            current == was -> 0
            else -> current
        }
    }

    /** A script's daily times after its code changes from [old] to [new]. [current] is the value now. Same rule as [intervalAfter], for `@at` lines. */
    fun timesAfter(old: String, new: String, current: List<String>): List<String> {
        if (isScreen(new)) return emptyList()
        val was = at(old)
        val now = at(new)
        return when {
            now == was -> current
            now.isNotEmpty() -> now
            current.sorted() == was -> emptyList()
            else -> current
        }
    }

    /**
     * A shared copy's interval after an update or a reset, from the version [old] it was installed as to [new]. [current] is the
     * interval now. An update isn't an edit of yours ([intervalAfter]), so a timer you changed or switched off stays. One that
     * still is what [old] suggested was never changed: it takes [new]'s `@every`, or goes with the line.
     */
    fun intervalUpdated(old: String, new: String, current: Int): Int {
        fun suggested(code: String) = every(code)?.coerceAtLeast(ScriptScheduler.MIN_INTERVAL_MIN) ?: 0
        return if (current == suggested(old)) suggested(new) else current
    }

    /** A shared copy's daily times after an update or a reset. Same rule as [intervalUpdated], for `@at` lines. */
    fun timesUpdated(old: String, new: String, current: List<String>): List<String> =
        if (current.sorted() == at(old)) at(new) else current

    /** `@notify`: the script suggests that it may post notifications. */
    fun notifies(code: String): Boolean = notifyLine.containsMatchIn(code)

    fun requires(code: String): String? = value(code, "requires")

    /** True when [code]'s `@requires` names a newer Kolahal than [current] (a version name such as 0.4.0). */
    fun needsNewer(code: String, current: String): Boolean =
        requires(code)?.let { isNewer(it, current) } == true

    /** True when version [wanted] is newer than [current]. False when either one isn't a version. */
    fun isNewer(wanted: String, current: String): Boolean {
        val want = versionParts(wanted) ?: return false
        val have = versionParts(current) ?: return false
        for (i in 0 until maxOf(want.size, have.size)) {
            val w = want.getOrElse(i) { 0 }
            val h = have.getOrElse(i) { 0 }
            if (w != h) return w > h
        }
        return false
    }

    /** Turns "0.4.0" or "0.4.0-lite" into [0, 4, 0]. Null when it isn't a version. */
    internal fun versionParts(v: String): List<Int>? =
        v.trim().removePrefix("v").substringBefore('-').split('.')
            .map { it.toIntOrNull() ?: return null }

    /**
     * The command's usage line, `name args…`, like a built-in one.
     * - From `@usage`, if there is one. The name in front is optional there.
     * - Just [name], when the code never reads `args` or `argline`, so it can't take any.
     * - Null when unknown. Then nothing is suggested after the name, and it never runs without Enter.
     */
    fun usage(code: String, name: String): String? {
        val m = usageLine.find(code) ?: return if (readsArgs(code)) null else name
        val rest = words(m.groupValues[2])
        val args =
            if (rest == name || rest.startsWith("$name ")) rest.removePrefix(name).trim() else rest
        return if (args.isEmpty()) name else "$name $args"
    }

    /** Whether the code reads what is typed after the command's name. */
    private fun readsArgs(code: String) = argRef.containsMatchIn(bare(code))

    /** Known events from every `@on` line, in [EVENTS] order. Unknown names are ignored. */
    fun events(code: String): List<String> {
        if (isScreen(code)) return emptyList()
        val named = onLines(code).flatMap { line -> line.events.map { it.first } }.toSet()
        return EVENTS.filter { it in named }
    }

    /** Words in `@on` lines that are neither an event nor a package after `notification` (for warnings). */
    fun unknownEvents(code: String): List<String> =
        onLines(code).flatMap { line -> line.problems.map { it.first } }.distinct()

    /**
     * A package name as Android writes it: two or more words of letters, digits and `_`, each starting
     * with a letter, joined by dots. `com.example.chat`.
     */
    val PACKAGE = Regex("""[A-Za-z][A-Za-z0-9_]*(\.[A-Za-z][A-Za-z0-9_]*)+""")

    /**
     * The apps whose notifications run the script: the package names after `notification` in its
     * `@on` lines, `@on notification com.example.chat org.example.mail, unlock`. Null when every app's
     * do: an `@on notification` names none, or the script has no such line.
     * - Several lines add up. One `@on notification` without names means every app.
     * - After a comma, a word with a dot is one more name of the last `notification` ([readOn]).
     * - A word after `notification` that is not a package name matches no app: such a line runs for
     *   none of them until it is fixed. The editor's check names the word ([ScriptCheck]).
     */
    fun notificationApps(code: String): List<String>? {
        if (isScreen(code)) return null
        val named = onLines(code).flatMap { it.events }.filter { it.first == "notification" }
        if (named.isEmpty() || named.any { it.second.isEmpty() }) return null
        return named.flatMap { it.second }.filter(PACKAGE::matches).distinct()
    }

    /** Whether a notification from [pkg] runs a script whose `@on notification` names [apps] ([notificationApps]). */
    fun runsFor(apps: Collection<String>?, pkg: String?): Boolean = apps == null || pkg in apps

    /** The events as a person reads them, in [EVENTS] order: `notification (com.example.chat)`, `unlock`. */
    fun eventsText(code: String): List<String> {
        val apps = notificationApps(code)
        return events(code).map {
            if (it == "notification" && apps != null) "$it (${apps.joinToString(", ")})" else it
        }
    }

    /**
     * What one `@on` line names, read by [readOn].
     * - [events]: each event, with the words after it when it is `notification`, in line order.
     * - [problems]: each word that is neither, with what the editor's check says of it.
     */
    internal class OnLine(
        val events: List<Pair<String, List<String>>>,
        val problems: List<Pair<String, String>>
    )

    /**
     * Reads the text after `@on`. Commas and spaces separate events. The words after `notification`,
     * up to the next comma or event, are the package names of the apps it is for. A word with a dot at the
     * start of a later comma part is one too, of the last `notification`: `@on notification com.a, com.b`
     * is for both apps, `@on notification, com.a` for that one. Events are read in any case; package names
     * are kept as written, as Android's are.
     */
    internal fun readOn(rest: String): OnLine {
        val events = ArrayList<Pair<String, List<String>>>()
        val problems = ArrayList<Pair<String, String>>()
        // The names of the last `notification` on the line, over commas.
        var last: MutableList<String>? = null
        for (part in rest.split(',')) {
            // The names after `notification` in this part, while there is one. Its pair in events holds this same list.
            var apps: MutableList<String>? = null
            // Before this part's first event, a word with a dot goes to the last `notification`.
            var lead = true
            for (word in part.split(spaces).filter { it.isNotEmpty() }) {
                val name = word.lowercase()
                if (lead && name !in EVENTS && last != null && '.' in word) apps = last
                when {
                    name in EVENTS -> {
                        lead = false
                        apps = if (name == "notification") ArrayList<String>() else null
                        if (name == "notification") last = apps
                        events += name to (apps ?: emptyList())
                    }
                    // A word without a dot is more likely a misspelled event than a package.
                    apps != null && '.' in word -> {
                        apps.add(word)
                        if (!PACKAGE.matches(word)) problems += word to
                                "@on notification $word isn't a package name: letters, digits, _ and dots, such as com.example.chat"
                    }

                    apps != null -> {
                        apps.add(word)
                        problems += word to "@on $word isn't an event or a package name: ${EVENTS.joinToString(", ")}"
                    }

                    PACKAGE.matches(word) -> problems += word to
                            "@on $word: only notification takes package names, as in @on notification $word"

                    else -> problems += word to "@on $word isn't an event: ${EVENTS.joinToString(", ")}"
                }
            }
        }
        return OnLine(events, problems)
    }

    private fun onLines(code: String): List<OnLine> =
        on.findAll(code).map { readOn(it.groupValues[2]) }.toList()
}
