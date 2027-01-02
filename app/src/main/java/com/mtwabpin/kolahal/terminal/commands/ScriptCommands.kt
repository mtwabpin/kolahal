// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.text.format.DateUtils
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.Script
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.StatusLines
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.data.shortTime
import com.mtwabpin.kolahal.notify.Notifier
import com.mtwabpin.kolahal.pictures.canBePictured
import com.mtwabpin.kolahal.script.InstallConsent
import com.mtwabpin.kolahal.script.LineDiff
import com.mtwabpin.kolahal.script.OptionField
import com.mtwabpin.kolahal.script.PlannedRuns
import com.mtwabpin.kolahal.script.PluginData
import com.mtwabpin.kolahal.script.PluginDownloads
import com.mtwabpin.kolahal.script.PluginFolders
import com.mtwabpin.kolahal.script.PluginParts
import com.mtwabpin.kolahal.script.PluginTemplates
import com.mtwabpin.kolahal.script.ScriptAccess
import com.mtwabpin.kolahal.script.ScriptCatalog
import com.mtwabpin.kolahal.script.ScriptFolder
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptNames
import com.mtwabpin.kolahal.script.ScriptOptions
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.script.ScriptSources
import com.mtwabpin.kolahal.script.SecretStore
import com.mtwabpin.kolahal.script.ServiceNotice
import com.mtwabpin.kolahal.terminal.InstallAsks
import com.mtwabpin.kolahal.terminal.PictureAsks
import com.mtwabpin.kolahal.terminal.ScriptActions
import com.mtwabpin.kolahal.terminal.ScriptChanges
import com.mtwabpin.kolahal.terminal.ServiceAsks
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.terminal.runNowWithText
import kotlinx.coroutines.runBlocking
import java.time.LocalDate
import java.time.ZoneId

/**
 * The `script …` and `status` commands, and `@command` scripts run by their name.
 * They live outside [CommandProcessor], so the dispatcher needs only one line per command.
 */
class ScriptCommands(
    context: Context,
    private val ui: TerminalUi,
    /** Runs slow work (folder sync) outside the serial command queue. Failures are logged. */
    private val background: (label: String, block: () -> Unit) -> Unit,
) : CommandGroup(context) {
    private val scripts = ScriptRepository.get(context)
    private val folder = ScriptFolder(context)
    private val changes = ScriptChanges(context)


    /**
     * Runs the `@command` script named [name]. Returns null if there is no such script, or when [typed]
     * alone it has an installed app's name: the app opens then ([ScriptNames.opensApp]). While the plugins can't be read
     * (a full phone) there is none, so that apps still open by their name.
     */
    fun runCommand(name: String, args: List<String>, typed: Boolean = true): Unit? {
        var named: Script? = null
        Quietly.storing(context, "Reading the plugins") { named = scripts.byName(name) }
        val script = named?.takeIf { ScriptMeta.isCommand(it.code) } ?: return null
        // Typed alone, a plugin with an app's name opens the app, as `maps` does; with words it runs.
        // Kolahal's own buttons and tap-to-run lines run the plugin.
        if (typed && ScriptNames.opensApp(name, args.joinToString(" "), ScriptNames.appNames(context)) != null) return null
        // A script that is off (for example, an import not reviewed yet) doesn't run by its name.
        if (!script.enabled) {
            pluginOff(script.name)
            return Unit
        }
        if (scripts.notSetUp(script)) {
            val (line, ctx) = com.mtwabpin.kolahal.script.PluginSetups.line(script)
            info(line, scriptCtx(script) + ctx.values)
            return Unit
        }
        // A typed command writes to the log in either style: page.show gets false. `gui <name>` opens the page.
        ScriptScheduler.runNow(context, script, args)
        return Unit
    }

    /**
     * - `status` lists the scripts' status lines and marks the pinned ones.
     * - `status clear <name|all>` removes them; several names remove several, or none when one has no line.
     */
    fun status(args: List<String>) {
        val all = StatusLines.all(context)
        when (args.firstOrNull()) {
            null, in CommandParsing.LIST -> {
                // Only lines of scripts that are on. The pinned ones show at the top of home.
                val on = scripts.all().filter { it.enabled }.associateBy { it.name }
                val lines = all.filter { it.name in on }
                if (lines.isEmpty()) return info("No status lines\nPlugins set them with status(text)")
                lines.forEach { l ->
                    val pinned = on.getValue(l.name).grants.allows(ScriptAccess.HEADER)
                    // Pinned ones get a tag, and a line with a bar (status(text, { progress })) shows it, in its color.
                    val bar =
                        l.progress?.let { LogContext.bar(it.toDouble(), l.color?.role) }.orEmpty()
                    out(
                        "${l.name} ▸ ${l.text}" + if (pinned) " " + StyledText.tag(
                            StyledText.ColorRole.ACCENT,
                            "pinned"
                        ) else "", LogContext.of(LogContext.SCRIPT to l.name) + bar
                    )
                }
                if (lines.none { on.getValue(it.name).grants.allows(ScriptAccess.HEADER) }) info("None pinned\n'plugin pin <name>' shows one at the top\nOr long-press one")
            }

            "clear" -> {
                val names = args.drop(1).map { it.lowercase() }.distinct()
                val every = names.isEmpty() || names == listOf("all")
                val there = all.map { it.name }
                if (every && there.isEmpty()) return info("No status lines to clear")
                if (!every) names.firstOrNull { it !in there }?.let {
                    return error("$it has no status line\n'status' lists them", copy("status"))
                }
                (if (every) there else names).forEach { StatusLines.clear(context, it) }
                logs.onStatusChanged()
                info("Cleared status: ${if (every) "all" else names.joinToString()}")
            }

            else -> usage("status")
        }
    }

    /** [raw]: what [args] were read from, for an empty text at its end, which they don't have ([CommandParsing.endsEmpty]). */
    fun script(args: List<String>, raw: String = "") {
        val sub = args.firstOrNull() ?: "ls"
        val target = args.getOrNull(1)
        when (sub) {
            in CommandParsing.LIST -> listScripts()
            "triggers", "events" -> listTriggers()
            "dir", "folder" -> {
                folder.uri?.let { info("Plugin folder: ${it.lastPathSegment}") }
                ui.pickScriptFolder()
            }

            // Folder sync can be slow on SAF providers, so run it outside the serial command queue.
            "export" -> background("export") {
                val shaders = folder.exportShaders()
                info(exported(folder.export(), shaders))
            }
            "import" -> background("import") {
                val r = folder.import()
                info(
                    "Imported: ${r.created} new, ${r.updated} updated" +
                            (if (r.shaders.isNotEmpty()) "\nShaders: ${r.shaders.joinToString()}" else "") +
                            if (r.skipped.isNotEmpty()) "\nSkipped: ${r.skipped.joinToString()}" else ""
                )
            }

            "new" -> {
                val (name, lang) = parseName(
                    target ?: return error("Usage: plugin new <name>[.lua|.js] [<template>]\nTemplates: ${PluginTemplates.KINDS.keys.joinToString(" ")}\nOr give the language after the name: lua or js")
                )
                // The name's form and the built-in names; a plugin of that name is said with how to open it.
                ScriptNames.invalid(name, ScriptNames.builtIn(context)) { false }?.let { return error(it) }
                val words = args.drop(2).map { it.lowercase() }
                val chosen = words.firstNotNullOfOrNull(ScriptLang::of) ?: lang ?: ScriptLang.LUA
                words.firstOrNull { ScriptLang.of(it) == null && it !in PluginTemplates.KINDS && it != "--cmd" && it != "cmd" }?.let {
                    return error("No template '$it'\nTemplates: ${PluginTemplates.KINDS.keys.joinToString(" ")}\nOr give the language: lua or js")
                }
                val template = words.firstOrNull { it in PluginTemplates.KINDS }
                    ?: PluginTemplates.COMMAND.takeIf { "--cmd" in words || "cmd" in words }
                if (scripts.byName(name) != null) return error(
                    "${ScriptNames.alreadyExists(name)}\n'plugin edit $name' opens it",
                    copy("plugin edit $name"),
                )
                val code = changes.starterCode(name, chosen, template)
                fun create(serviceSeen: String?) {
                    val script = changes.create(name, chosen, code, serviceSeen)
                    info("Created ${script.name}.${script.lang.ext}", scriptCtx(script))
                    ui.openEditor(script)
                }
                // As New plugin does: a template that goes online shows About this service first, but for the command one.
                if (template == null || template == PluginTemplates.COMMAND) create(null)
                else ServiceAsks.before(name, code, null) { seen -> background("plugin new") { create(seen) } }
            }

            "edit" -> if (!takesOne("plugin edit", args.drop(1))) withScript(target) { ui.openEditor(it) }
            // The words after the script name are its args, as when it runs by its name.
            "run" -> withScript(target) {
                info(
                    runNowWithText(context, it, args.drop(2)),
                    scriptCtx(it)
                )
            }

            "every" -> withScript(target) { s ->
                val minutes = CommandParsing.parseInterval(args.getOrNull(2))
                    ?: return error("Usage: plugin every <name> <interval|off>\nSuch as 15m, 30m, 2h or 1d")
                if (minutes > 0 && ScriptMeta.isScreen(s.code)) return error("${s.name} ${ScriptMeta.SCREEN_ONLY}")
                val effective = changes.interval(s, minutes)
                info(
                    if (effective == 0) "${s.name}: timer off" else "${s.name}: runs every ${
                        CommandParsing.formatInterval(
                            effective
                        )
                    }" +
                            if (minutes in 1 until ScriptScheduler.MIN_INTERVAL_MIN) "\nThe Android minimum is 15m" else "",
                    scriptCtx(s),
                )
            }

            "at" -> withScript(target) { s ->
                val times = when (val read =
                    CommandParsing.dailyTimes(CommandParsing.clockWords(args.drop(2)))) {
                    null -> return error("Usage: plugin at <name> <HH:mm|off>\nSeveral times go with commas: 08:00,18:30")
                    is CommandParsing.DailyTimes.Bad -> return error("Invalid time '${read.word}'\nUse HH:mm")
                    is CommandParsing.DailyTimes.Times -> read.times
                }
                if (times.isNotEmpty() && ScriptMeta.isScreen(s.code)) return error("${s.name} ${ScriptMeta.SCREEN_ONLY}")
                changes.times(s, times)
                info(
                    if (times.isEmpty()) "${s.name}: no daily times" else "${s.name}: daily at ${
                        times.joinToString(
                            ", "
                        )
                    }", scriptCtx(s)
                )
                // Without Alarms & reminders a daily time's alarm is inexact, as a reminder's is.
                if (times.isNotEmpty() && !com.mtwabpin.kolahal.productivity.ReminderScheduler.canBeExact(context)) {
                    info(
                        "Exact alarms are off\n${s.name} may run up to an hour late\nTap to allow them",
                        LogContext.of(LogContext.RUN to "allow alarms")
                    )
                }
            }

            "notify" -> withScript(target) { s ->
                val on = CommandParsing.onOff(args.getOrNull(2)) ?: return error("Usage: plugin notify <name> on|off")
                scripts.setNotify(s.id, on)
                info("${s.name}: notifications ${if (on) "on" else "off"}", scriptCtx(s))
                if (on && !Notifier.canPost(context)) ui.requestNotificationPermission()
            }

            // Its widget or its page, as the switches on its sheet ([PluginParts]).
            "widget", "page" -> withScript(target) { s ->
                val on = CommandParsing.onOff(args.getOrNull(2)) ?: return error("Usage: plugin $sub <name> on|off")
                if (sub == "widget" && !PluginParts.hasWidget(s.code)) return error("${s.name} has no widget\nIts code has no @widget line")
                if (sub == "page" && !s.parsed.hasPage) return error("${s.name} has no page\nIts code has no @page line and never calls page.show")
                scripts.setPart(s.id, PluginParts.key(sub) ?: return, on)
                // Its widgets, on again, run once to fill their cards.
                if (on && sub == "widget") ScriptActions.accessAllowed(context, s.name)
                info("${s.name}: $sub ${if (on) "on" else "off"}", scriptCtx(s))
            }

            "on", "enable" -> named(args.drop(1))?.forEach { turnOn(it) }
            "off", "disable" -> named(args.drop(1))?.forEach { switch(it, false) }
            // This uses the network, so run it outside the serial command queue.
            "get", "install" -> background("plugin get") { getShared(args.drop(1)) }
            "sources" -> listSources()
            "source" -> source(args.drop(1))
            // An unknown name isn't repeated: a value typed in its place would be in the log.
            "secret", "secrets" ->
                if (target != null && scripts.byName(parseName(target).first) == null) {
                    error("No plugin of that name\n'plugin ls' lists them", copy("plugin ls"))
                } else withScript(target) { s -> secret(s, args.drop(2)) }
            "set", "option", "options" -> withScript(target) { s ->
                val words = args.drop(2)
                option(s, if (words.size == 1 && CommandParsing.endsEmpty(raw)) words + "" else words)
            }
            "data" -> data(args.drop(1))
            "access" -> if (!takesOne("plugin access", args.drop(1))) withScript(target) { listAccess(it) }
            "pin", "unpin" -> named(args.drop(1))?.forEach { pin(it, sub == "pin") }

            "allow", "deny" -> withScript(target) { s ->
                val items = args.drop(2).map { it.lowercase() }
                if (items.isEmpty()) return error(
                    "Usage: plugin $sub <name> <what…>\n'plugin access ${s.name}' lists them",
                    copy("plugin access ${s.name}"),
                )
                setAccess(s, items, sub == "allow")
            }

            in CommandParsing.REMOVE -> delete(named(args.drop(1)) ?: return)

            "mv", "rename" -> withScript(target) { s ->
                val to = args.getOrNull(2)?.lowercase()?.removeSuffix(".${s.lang.ext}")
                    ?: return error("Usage: plugin mv <name> <new-name>")
                if (to == s.name) return info("${s.name} already has that name", scriptCtx(s))
                changes.rename(s, to)?.let { return error(it) }
                val renamed = scripts.byId(s.id) ?: return
                val command = ScriptMeta.isCommand(renamed.code)
                info(
                    "Renamed ${s.name}.${s.lang.ext} to ${renamed.name}.${renamed.lang.ext}" +
                            if (command) "\nRun it as '${renamed.name}'" else "",
                    scriptCtx(renamed) + copy(renamed.name.takeIf { command }).values,
                )
            }

            "cat", "show" -> if (!takesOne("plugin $sub", args.drop(1))) withScript(target) { s ->
                // "Copy text" on the first line copies the whole script. Only the first line has it:
                // on every line, each row would be as big as the code.
                val at = System.currentTimeMillis()
                logs.addAll(s.code.lines().mapIndexed { i, l ->
                    val ctx =
                        if (i == 0) LogContext.of(LogContext.COPY to s.code) + LogContext.ALIGNED else LogContext(
                            LogContext.ALIGNED
                        )
                    LogRepository.Pending(
                        LogKind.OUTPUT,
                        // The log's own markers in the code show as `�`, so no part of a line is hidden.
                        "${(i + 1).toString().padStart(3)}  ${StyledText.shown(l)}",
                        null,
                        ctx,
                        at
                    )
                })
            }

            // It may download the shared version, so it runs outside the serial command queue.
            "diff" -> if (!takesOne("plugin diff", args.drop(1))) withScript(target) { s -> background("plugin diff") { diff(s) } }
            "pictures" -> if (!takesOne("plugin pictures", args.drop(1))) withScript(target) { s ->
                if (canBePictured(s.code)) PictureAsks.show(s.name)
                else error("${s.name} has nothing to make a picture of\nPictures are of a page, a widget or what a command prints")
            }
            else -> unknownSubcommand()
        }
    }

    /**
     * The answer to a word after `plugin` that is no subcommand. It lists every subcommand that completion offers,
     * not the catalog's short `script <sub> <name>`.
     */
    private fun unknownSubcommand() {
        error("Usage: plugin <subcommand> <name>\nSubcommands: ${SUBCOMMANDS.joinToString(" ")}")
    }

    /** `plugin on <name>`: turns [s] on. About this service shows first when it is due: I understand turns it on, Cancel leaves it off. */
    private fun turnOn(s: Script) {
        if (!ServiceNotice.due(s.code, s.serviceSeen)) return switch(s, true)
        ServiceAsks.before(s.name, s.code, s.serviceSeen) { seen ->
            background("plugin on") {
                seen?.let { scripts.setServiceSeen(s.id, it) }
                scripts.byId(s.id)?.let { switch(it, true) }
            }
        }
    }

    /** `plugin rm <name> …`: deletes [gone], with one Undo for all, as Delete on a plugin's page has. */
    private fun delete(gone: List<Script>) {
        val back = gone.mapNotNull { s ->
            val (said, deleted) = changes.delete(s)
            info(said)
            deleted
        }
        logs.onStatusChanged()
        if (back.isEmpty()) return
        ui.offerUndo(if (back.size == 1) "Deleted ${back[0].script.name}" else "Deleted ${back.size} plugins") {
            back.forEach { deleted ->
                val (said, failed) = changes.undelete(deleted)
                if (failed) error(said) else info(said)
            }
        }
    }

    /** `plugin pin <name>` and `plugin unpin <name>`: the status line of [s] at the top of home, or no longer. */
    private fun pin(s: Script, pin: Boolean) {
        // A pin that its code no longer has a line for can still go.
        if (!pin && !s.grants.allows(ScriptAccess.HEADER)) return info("${s.name} isn't pinned", scriptCtx(s))
        if (pin && !s.parsed.setsStatus) return error("${s.name} has no status line to pin\nIt never calls status()")
        // A script that is off never runs, so its pinned line would show nothing. Unpinning still works.
        if (pin && !s.enabled) return error(
            "${s.name} is off\n'plugin on ${s.name}' turns it on, then pin it",
            copy("plugin on ${s.name}"),
        )
        changes.access(s, ScriptAccess.HEADER, pin)
        val hidden = pin && !Config.get(context)[Keys.HEADER_PINNED]
        info(
            (if (pin) "${s.name}: pinned to the top" else "${s.name}: unpinned") + if (hidden) ScriptAccess.PINNED_HIDDEN else "",
            scriptCtx(s) + copy(ScriptAccess.SHOW_PINNED.takeIf { hidden }).values,
        )
    }

    /**
     * `script get [<name>|<source>/<name>]… [--refresh] [--replace]`:
     * - without a name, lists the scripts of every source, with the source of those not from
     *   kolahal-scripts. A source that can't be read says why; the others still list.
     * - with names, installs or updates those scripts, each from the first source that has it, or from
     *   the source named. The lists are read again first, so "up to date" is said of the version
     *   it would get; a list that can't be read gives its kept copy, and then nothing is called up
     *   to date. A new script that needs nobody's word is installed on. For the others one sheet asks first, the
     *   one that Install on its row in Get plugins shows ([InstallConsent]); agreeing installs it, on and allowed, and
     *   Cancel installs nothing.
     */
    private fun getShared(args: List<String>) {
        val catalog = ScriptCatalog(context)
        val refresh = "--refresh" in args
        // `name`, `name.lua` or `source/name`: the script's name in lowercase, without its extension.
        val refs = args.filter { !it.startsWith("--") }.map { word ->
            val name = word.substringAfterLast('/').lowercase().substringBefore('.')
            if ('/' in word) "${word.substringBeforeLast('/')}/$name" else name
        }.distinct()
        val sources = catalog.sources()
        if (refs.isEmpty()) {
            val listings = catalog.listings(refresh)
            val entries = listings.flatMap { it.offered }
            val installed = scripts.all()
            info("Shared plugins from ${sources.joinToString(", ") { it.name }}\n'plugin get <name>' installs one")
            listings.forEach { l -> l.error?.let { error("Can't read ${l.source.name}\n${sentence(it)}") } }
            if (entries.isEmpty() && listings.none { it.error != null }) info("None yet")
            entries.forEach { e ->
                val state = when (catalog.state(e, installed)) {
                    ScriptCatalog.State.NOT_INSTALLED -> ""
                    ScriptCatalog.State.INSTALLED -> " " + StyledText.tag(
                        StyledText.ColorRole.GOOD,
                        "installed"
                    )

                    ScriptCatalog.State.UPDATE_AVAILABLE -> " " + StyledText.tag(
                        StyledText.ColorRole.WARN,
                        "update"
                    )

                    ScriptCatalog.State.MODIFIED -> " " + StyledText.tag(
                        StyledText.ColorRole.MUTED,
                        "edited"
                    )

                    ScriptCatalog.State.NAME_TAKEN -> " " + StyledText.tag(
                        StyledText.ColorRole.BAD,
                        catalog.installedFrom(e.name)?.takeIf { it != e.source }
                            ?.let { "installed from $it" } ?: "name taken",
                    )

                    ScriptCatalog.State.NEEDS_NEWER -> " " + StyledText.tag(
                        StyledText.ColorRole.BAD,
                        "needs Kolahal ${e.requires}"
                    )
                }
                val desc = listOfNotNull(
                    e.source.takeUnless(ScriptSources::isOwn)?.let { "from $it" },
                    e.title,
                    e.version.ifBlank { null }?.let { "v$it" },
                    e.author.ifBlank { null }?.let { "by $it" },
                    e.desc.ifBlank { null },
                )
                val get = "plugin get ${ScriptSources.ref(entries, e)}"
                out(
                    "${e.name}.${e.lang.ext}$state",
                    LogContext.of(
                        LogContext.COMMAND to get,
                        LogContext.DESC to desc.joinToString(" · ")
                    ) + LogContext.ITEM
                )
            }
            return
        }
        refs.firstOrNull { '/' in it && ScriptSources.find(sources, it.substringBeforeLast('/')) == null }?.let {
            return error(
                "No source '${it.substringBeforeLast('/')}'\n'plugin sources' lists them",
                copy("plugin sources"),
            )
        }
        // The lists are read again first: a copy kept from up to an hour ago may call an older copy up
        // to date, or name a file its source has replaced since. A list that can't be read gives its kept copy.
        val listings = catalog.listings(refresh = true)
        for (ref in refs) {
            // One of several that fails doesn't keep the others from being installed.
            if (refs.size == 1) getOne(ref, "--replace" in args, catalog, listings, sources)
            else try {
                getOne(ref, "--replace" in args, catalog, listings, sources)
            } catch (e: java.io.IOException) {
                error("$ref isn't installed\n${e.reason()}")
            } catch (e: IllegalStateException) {
                error("$ref isn't installed\n${e.reason()}")
            }
        }
    }

    /** `plugin get` with one name, [ref]: installs or updates it from [listings]. Throws when its files can't be fetched or used. */
    private fun getOne(
        ref: String,
        replace: Boolean,
        catalog: ScriptCatalog,
        listings: List<ScriptCatalog.Listing>,
        sources: List<ScriptSources.Source>,
    ) {
        val entry = ScriptSources.pick(listings.flatMap { it.entries }, ref, sources)
            ?: return if (listings.any { it.error == ScriptCatalog.UNREACHABLE && it.readAt == null }) {
                error(ScriptCatalog.OFFLINE)
            } else {
                val unread = listings.filter { it.error != null && it.readAt == null }.map { "Can't read ${it.source.name}: ${it.error}" }
                error((listOf("No shared plugin '$ref'") + unread + "'plugin get' lists them").joinToString("\n"), copy("plugin get"))
            }
        // The source whose list was read only from the copy kept, and why. Null when it was read now.
        val unread = listings.firstOrNull { it.source.name == entry.source }?.error
        when (catalog.state(entry, scripts.all())) {
            ScriptCatalog.State.NEEDS_NEWER -> return error("${entry.name} needs Kolahal ${entry.requires} or newer")
            ScriptCatalog.State.NAME_TAKEN -> return error(
                catalog.installedFrom(entry.name)?.takeIf { it != entry.source }
                    ?.let { "You installed ${entry.name} from $it" }
                    ?: ScriptNames.clash(context, entry.name)
                    ?: "You have your own plugin named ${entry.name}",
            )

            ScriptCatalog.State.INSTALLED -> return if (unread != null) {
                error("Can't check ${entry.name} for an update\n${sentence(unread)}")
            } else {
                info("${entry.name} is installed and up to date")
            }
            ScriptCatalog.State.MODIFIED -> if (!replace) {
                return error(
                    "You edited ${entry.name}\n'plugin get $ref --replace' replaces it\nExport it first to keep a copy",
                    copy("plugin get $ref --replace"),
                )
            }

            else -> Unit
        }
        // Home shows how far it is, with its data, which comes as soon as the plugin is installed.
        runBlocking { PluginDownloads.following(entry) { track -> fetch(entry, catalog, replace, track) } }
    }

    /** Downloads [entry] with its files and its data, as [track] counts them, and installs it or asks first. */
    private suspend fun fetch(entry: ScriptCatalog.Entry, catalog: ScriptCatalog, replace: Boolean, track: PluginDownloads.Track) {
        val update = scripts.byName(entry.name) != null
        val data = catalog.missingData(entry)
        val (code, files) = try {
            catalog.download(entry).let { it to catalog.files(entry, it, track) }
        } catch (e: java.io.IOException) {
            if (!ScriptCatalog.unreachable(e)) throw e
            return error(ScriptCatalog.OFFLINE)
        }
        if (update) {
            val s = catalog.install(entry, code, replace = replace, files = files)
            val said = PluginDownloads.said(track.data(context, s, data), s.name, update = true)
            info(listOfNotNull("Updated ${s.name}.${s.lang.ext} to ${entry.version}", said).joinToString("\n"), scriptCtx(s))
            return
        }
        val consent = InstallConsent.of(entry, code)
        if (consent == null) {
            val s = catalog.install(entry, code, files = files)
            changes.noFilesWithoutFolder(s.id)
            track.data(context, s, data)
            return installed(s, entry)
        }
        InstallAsks.show(consent) {
            background("plugin get") {
                val s = catalog.install(entry, code, consent.allow, serviceSeen = consent.notice?.fingerprint, files = files)
                changes.noFilesWithoutFolder(s.id)
                if (PluginFolders.USES in consent.uses) ui.pickPluginFolder(s)
                runBlocking {
                    PluginDownloads.following(entry) { after ->
                        after.expect(track.done + data)
                        after.add(track.done)
                        after.data(context, s, data)
                    }
                }
                installed(s, entry)
            }
        }
    }

    /** What `plugin get` says of [s], just installed from [entry]: its timers, and what it may use. */
    private fun installed(s: Script, entry: ScriptCatalog.Entry) {
        val timer = listOfNotNull(
            s.intervalMin.takeIf { it > 0 }?.let { "Runs every ${CommandParsing.formatInterval(it)}" },
            s.atTimes.takeIf { it.isNotEmpty() }?.let { "Runs daily at ${it.joinToString(", ")}" },
        )
        // An app with the plugin's name opens by its name alone: the line says how to reach each.
        val shared = ScriptNames.appNamed(context, s.name)?.let { "\n" + ScriptNames.sharedWithApp(s.name, it) }.orEmpty()
        info("Installed ${s.name}.${s.lang.ext} from ${entry.source}" + shared + timer.joinToString("") { "\n$it" }, scriptCtx(s))
        if (scripts.notSetUp(s)) com.mtwabpin.kolahal.script.PluginSetups.line(s).let { (line, ctx) -> info(line, scriptCtx(s) + ctx.values) }
        canUse(s)
    }

    /** Says what [s], just switched on or installed, may use, and how to turn one off. Nothing for one that uses nothing. */
    private fun canUse(s: Script) {
        val grants = scripts.byId(s.id)?.grants ?: return
        val uses = grants.declared.filter(grants::allows)
        if (uses.isNotEmpty()) info(
            "${s.name} can use: ${uses.joinToString()}\n'plugin deny ${s.name} <what>' turns one off",
            scriptCtx(s)
        )
    }

    /**
     * `script sources`: the sources of Get plugins in order, each with its address, how many
     * scripts it had when it was last read, and the error of its last read. Nothing is downloaded.
     */
    private fun listSources() {
        info("Sources of Get plugins, in order\n'plugin source add <owner/name>' adds one")
        ScriptCatalog(context).kept().forEach { l ->
            val facts = listOfNotNull(
                l.source.index,
                if (l.source.builtIn) "reviewed" else "not checked by Kolahal",
                l.readAt?.let { ScriptSources.scriptCount(l.offered.size) },
                l.readAt?.let {
                    "read " + DateUtils.getRelativeTimeSpanString(
                        it,
                        System.currentTimeMillis(),
                        DateUtils.MINUTE_IN_MILLIS
                    )
                } ?: "not read yet",
                l.error?.let { "can't read it: $it" },
            )
            val tag =
                if (l.error != null) " " + StyledText.tag(StyledText.ColorRole.BAD, "error") else ""
            out(
                "${l.source.name}$tag",
                LogContext.of(LogContext.DESC to facts.joinToString(" · ")) + LogContext.ITEM
            )
        }
    }

    /**
     * - `script source add <owner/name or link>` adds a source at the end, says that Kolahal
     *   doesn't check its scripts, and reads its list.
     * - `script source rm <name>` removes one. The scripts installed from it stay.
     */
    private fun source(args: List<String>) {
        val catalog = ScriptCatalog(context)
        val what = args.drop(1).joinToString(" ").trim()
        when (args.firstOrNull()?.lowercase()) {
            "add" -> {
                if (what.isEmpty()) return error("Usage: plugin source add <owner/name>\nOr a link to an index.json: https://…/index.json")
                val source = when (val p = ScriptSources.parse(what)) {
                    is ScriptSources.Parsed.Bad -> return error(p.why)
                    is ScriptSources.Parsed.Ok -> p.source
                }
                if (!catalog.add(source)) return info("${source.name} is a source already")
                info("Added ${source.name}\nIt reads ${source.index}")
                info(
                    StyledText.tag(
                        StyledText.ColorRole.WARN,
                        "warning"
                    ) + " Kolahal doesn't check plugins from ${source.name}\nOnly add repositories you trust"
                )
                // Reading it uses the network, so it runs outside the serial command queue.
                background("plugin source add") {
                    val read = catalog.listing(source)
                    if (read.error != null) error("Can't read ${source.name}\n${sentence(read.error)}")
                    else info(
                        "${source.name} has ${ScriptSources.scriptCount(read.offered.size)}\n'plugin get' lists them",
                        copy("plugin get"),
                    )
                }
            }

            in CommandParsing.REMOVE -> {
                if (what.isEmpty()) return error("Usage: plugin source rm <name>")
                ScriptSources.find(catalog.sources(), what)?.takeIf { it.builtIn }?.let { return error("${it.name} can't be removed") }
                val removed = catalog.remove(what)
                    ?: return error("No source '$what'\n'plugin sources' lists them", copy("plugin sources"))
                info("Removed ${removed.name}\nThe plugins you installed from it stay")
            }

            else -> error("Usage: plugin source add|rm <name>\n'add' takes owner/name or a link to an index.json")
        }
    }

    /**
     * - `script secret <name>` lists the script's `@secret` names.
     * - `script secret <name> <NAME>` opens a masked box for the value.
     * - `--clear` forgets the value.
     *
     * A value typed on the line also works. That line isn't logged ([holdsSecret]), but the
     * keyboard may have seen it, so the box is the better way. A name the script doesn't declare may be
     * a value too, so the error doesn't repeat it.
     */
    private fun secret(s: Script, args: List<String>) {
        val declared = ScriptMeta.secrets(s.code)
        val store = SecretStore(context)
        val name = args.firstOrNull()
        if (name == null) {
            if (declared.isEmpty()) return info("${s.name} declares no @secret", scriptCtx(s))
            info("Secrets of ${s.name}\n'plugin secret ${s.name} <NAME>' sets one", scriptCtx(s))
            declared.forEach { d ->
                out(
                    d.name.padEnd(16) + when {
                        store.isSet(s.name, d) -> StyledText.tag(StyledText.ColorRole.GOOD, "set")
                        store.hostsChanged(s.name, d) -> StyledText.tag(
                            StyledText.ColorRole.WARN,
                            "set for other sites"
                        )

                        else -> StyledText.tag(StyledText.ColorRole.MUTED, "not set")
                    },
                    LogContext.of(
                        LogContext.DESC to listOf(
                            d.desc,
                            "sent only to ${d.hosts.joinToString()}"
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        LogContext.COMMAND to "plugin secret ${s.name} ${d.name}",
                    ) + LogContext.ALIGNED,
                )
            }
            return
        }
        val d = declared.firstOrNull { it.name == name }
            ?: return error(
                "${s.name} has no @secret of that name" + if (declared.isEmpty()) "" else "\nIt has: ${
                    declared.joinToString(
                        " "
                    ) { it.name }
                }"
            )
        val rest = args.drop(1)
        when {
            rest.isEmpty() -> ui.askSecret(s, d.name)
            rest == listOf("--clear") -> {
                // One set for other sites is there too, and goes.
                if (!store.isSet(s.name, d) && !store.hostsChanged(s.name, d)) return info("${s.name}: ${d.name} isn't set", scriptCtx(s))
                store.set(s.name, d.name, null, d.hosts)
                info("${s.name}: ${d.name} cleared", scriptCtx(s))
            }

            rest.joinToString(" ").length < SecretStore.MIN_LENGTH -> error("${d.name} must be at least ${SecretStore.MIN_LENGTH} characters")
            else -> {
                store.set(s.name, d.name, rest.joinToString(" "), d.hosts)
                info(
                    "${s.name}: ${d.name} set\nThat line isn't logged\n" +
                            "Next time, 'plugin secret ${s.name} ${d.name}' opens a box the keyboard doesn't learn from",
                    scriptCtx(s) + copy("plugin secret ${s.name} ${d.name}").values,
                )
            }
        }
    }

    /**
     * `script set <name> [<option> [<value…>|--reset]]`: lists the script's `@option`s and their
     * values, or changes one; the value "" is an empty text. A number, a day, a time or an app is checked
     * as its field in the sheet does ([OptionField.typed]). A change goes as one in the Scripts sheet
     * does ([ScriptActions.optionSet]).
     */
    private fun option(s: Script, args: List<String>) {
        val declared = ScriptMeta.options(s.code)
        val store = ScriptOptions(context)
        fun shown(value: String) = value.ifEmpty { "\"\"" }
        val name = args.firstOrNull()
        if (name == null) {
            if (declared.isEmpty()) return info("${s.name} has no @option", scriptCtx(s))
            info("Options of ${s.name}\n'plugin set ${s.name} <option> <value>' changes one", scriptCtx(s))
            val values = store.values(s.name, declared)
            val changed = store.changed(s.name, declared)
            declared.forEach { o ->
                out(
                    o.name.padEnd(16) + shown(values.getValue(o.name)) + if (o.name in changed) "" else " (default)",
                    LogContext.of(
                        LogContext.DESC to listOf(
                            o.desc,
                            o.choices.joinToString("|"),
                            o.field?.let(OptionField::words).orEmpty(),
                        ).filter { it.isNotBlank() }.joinToString(" · "),
                        LogContext.COMMAND to "plugin set ${s.name} ${o.name} ",
                    ) + LogContext.ALIGNED,
                )
            }
            return
        }
        val o = declared.firstOrNull { it.name == name }
            ?: return error(
                "${s.name} has no @option $name" + if (declared.isEmpty()) "" else "\nIt has: ${
                    declared.joinToString(
                        " "
                    ) { it.name }
                }"
            )
        val rest = args.drop(1)
        when {
            rest.isEmpty() -> info(
                "${s.name}: ${o.name} = ${
                    shown(
                        store.values(s.name, listOf(o)).getValue(o.name)
                    )
                }", scriptCtx(s)
            )

            rest == listOf("--reset") -> {
                store.set(s.name, o.name, null)
                info("${s.name}: ${o.name} reset to default, ${shown(o.default)}", scriptCtx(s))
                ScriptActions.optionSet(context, s.name, o.name)
            }

            else -> {
                var value = rest.joinToString(" ")
                if (o.field != null) when (val typed = OptionField.typed(o.name, o.field, value, LocalDate.now(), ::appNames)) {
                    is OptionField.Typed.Ok -> value = typed.value
                    is OptionField.Typed.No -> return error(typed.why)
                }
                if (o.choices.isNotEmpty() && value !in o.choices) return error(
                    "${o.name} must be one of ${
                        o.choices.joinToString(
                            ", "
                        )
                    }"
                )
                store.set(s.name, o.name, value)
                info("${s.name}: ${o.name} = ${shown(value)}", scriptCtx(s))
                ScriptActions.optionSet(context, s.name, o.name)
            }
        }
    }

    /** The apps the app list shows, by the names it shows and those they gave themselves, for an option that is an app. */
    private fun appNames(): List<OptionField.AppName> {
        val apps = AppRepository.get(context)
        // The list may still be loading in a command typed right after a start.
        if (apps.apps.value.isEmpty()) apps.awaitLoaded(3_000)
        return apps.apps.value.flatMap { listOf(OptionField.AppName(it.label, it.pkg), OptionField.AppName(it.originalLabel, it.pkg)) }
    }

    /**
     * `plugin data <name> [clear]` ([PluginData]):
     * - Alone, what the plugin keeps, as a table of keys and values sorted by key, each value on one
     *   line. The line above says how much, its database included, and how to clear it.
     * - `clear` clears it. The log offers Undo under it for a few seconds ([TerminalUi.offerUndo]), as
     *   `clear` does, which puts back exactly what was there. Its code and settings stay.
     */
    private fun data(words: List<String>) {
        when (val ask = PluginData.parse(words)) {
            PluginData.Ask.Usage -> error("Usage: plugin data <name> [clear]")
            is PluginData.Ask.Show -> withScript(ask.name) { s ->
                val all = PluginData.read(context, s)
                val size = PluginData.size(context, s)
                if (size.isNone) return info("${s.name} keeps no data", scriptCtx(s))
                info(
                    "What ${s.name} keeps: ${PluginData.summary(size)}\n'plugin data ${s.name} clear' clears it",
                    scriptCtx(s) + copy("plugin data ${s.name} clear").values,
                )
                if (all.isEmpty()) return
                val rows = listOf(listOf("Key", "Value")) + all.map { (k, v) -> listOf(StyledText.strip(k), PluginData.oneLine(v)) }
                out(StyledText.table(rows, header = true), scriptCtx(s))
            }

            is PluginData.Ask.Clear -> withScript(ask.name) { s ->
                val kept = try {
                    PluginData.clear(context, s)
                } catch (e: java.io.IOException) {
                    return error(e.message.orEmpty())
                }
                ScriptActions.dataChanged()
                if (kept.isEmpty) return info("${s.name} keeps no data", scriptCtx(s))
                info("Cleared what ${s.name} keeps, ${kept.what}\nIts code and settings stay", scriptCtx(s))
                offerBack(s, kept)
            }
        }
    }

    /** Undo for `plugin data <name> clear`. While a run of the plugin uses its database it says so, and is offered again. */
    private fun offerBack(s: Script, kept: PluginData.Kept) {
        ui.offerUndo("${s.name}'s data cleared") {
            try {
                PluginData.restore(context, s, kept)
                info("Put back what ${s.name} keeps, ${kept.what}", scriptCtx(s))
            } catch (e: com.mtwabpin.kolahal.script.PluginDb.Busy) {
                error(e.message.orEmpty())
                offerBack(s, kept)
            } catch (e: java.io.IOException) {
                error(e.message.orEmpty())
            }
            ScriptActions.dataChanged()
        }
    }

    /** `script access <name>`: lists each switch, whether it is on or off, and where it comes from. Tap one to change it. */
    private fun listAccess(s: Script) {
        val grants = s.grants
        val items = ScriptAccess.switchable(s)
        if (items.isEmpty() && !s.parsed.postsNotifications) {
            return info(
                "${s.name}.${s.lang.ext} has no access switches\nNo status line to pin, notifications, @uses or @on",
                scriptCtx(s)
            )
        }
        info(
            "Access switches of ${s.name}.${s.lang.ext}\n'plugin allow|deny ${s.name} <what>' changes one" +
                    ScriptAccess.warningHint(ScriptAccess.privateWithInternet(grants)),
            scriptCtx(s)
        )
        fun row(item: String) {
            val from = when (item) {
                // The internet without the line comes from before it was needed ([com.mtwabpin.kolahal.script.KeptInternet]).
                in ScriptMeta.USES -> if (item == ScriptAccess.INTERNET && s.keepsInternet) "" else " · @uses $item"
                in ScriptMeta.EVENTS -> " · @on $item"
                else -> ""
            }
            // Files allowed without a folder can't be used: the row says so, and a tap says where to pick one.
            val noFolder = item == PluginFolders.USES && grants.allows(item) && PluginFolders.of(context, s.id) == null
            val on = grants.allows(item) && !noFolder
            // On and off as tags, as in toggles. A permission not decided yet says so.
            val state = if (on) StyledText.tag(
                StyledText.ColorRole.GOOD,
                "on"
            ) else if (noFolder) StyledText.tag(
                StyledText.ColorRole.WARN,
                "no folder yet"
            ) else if (item in grants.undecided) StyledText.tag(
                StyledText.ColorRole.WARN,
                "not allowed yet"
            ) else StyledText.tag(StyledText.ColorRole.MUTED, "off")
            out(
                "${item.padEnd(ACCESS_WIDTH)}$state",
                LogContext.of(
                    LogContext.DESC to ScriptAccess.label(item) + from,
                    LogContext.COMMAND to "plugin ${if (on) "deny" else "allow"} ${s.name} $item",
                ) + LogContext.ALIGNED,
            )
        }
        // Same order as on the Scripts screen: internet and pinning, notifications, what the script
        // declares with @uses, and last the events it runs on.
        val (events, access) = items.partition { it in ScriptMeta.EVENTS }
        val (base, declared) = access.partition { it == ScriptAccess.INTERNET || it == ScriptAccess.HEADER }
        base.forEach(::row)
        if (s.parsed.postsNotifications) out(
            "notify".padEnd(ACCESS_WIDTH) + if (s.notify) StyledText.tag(
                StyledText.ColorRole.GOOD,
                "on"
            ) else StyledText.tag(StyledText.ColorRole.MUTED, "off"),
            LogContext.of(
                LogContext.DESC to "Posting notifications",
                LogContext.COMMAND to "plugin notify ${s.name} ${if (s.notify) "off" else "on"}"
            ) +
                    LogContext.ALIGNED,
        )
        declared.forEach(::row)
        events.forEach(::row)
    }

    /** Says that [s] has no folder for its files yet. A tap opens its sheet, where its switch asks for one. */
    private fun pickFolderLine(s: Script) {
        val open = "gui plugins ${s.name}"
        info(
            "Pick a folder for it on its page\nTap to open ${s.name} in Plugins",
            scriptCtx(s) + mapOf(LogContext.RUN to open, LogContext.COPY to open),
        )
    }

    /** `script allow|deny <name> <what…>`. `notify` is the notifications switch. */
    private fun setAccess(s: Script, items: List<String>, on: Boolean) {
        val all = ScriptAccess.switchable(s)
        if (ScriptAccess.WIDGET in items && ScriptAccess.WIDGET in ScriptAccess.items(s.code)) {
            return error("${s.name}'s widget is on while it is placed\nAdd or remove it on the widgets page")
        }
        items.firstOrNull { it != "notify" && it !in all }?.let { item ->
            val has = all + listOfNotNull("notify".takeIf { s.parsed.postsNotifications })
            return error(
                if (item in ScriptMeta.USES) "${s.name} doesn't declare @uses $item"
                else "No '$item' for ${s.name}\n" + if (has.isEmpty()) "It has no access switches" else "It has: ${
                    has.joinToString(
                        " "
                    )
                }"
            )
        }
        // Files need a folder that opens, and only its page can ask for one: the other items are set as asked.
        if (on && PluginFolders.USES in items && PluginFolders.name(context, s.id) == null) {
            val rest = items - PluginFolders.USES
            if (rest.isNotEmpty()) setAccess(s, rest, true)
            return pickFolderLine(s)
        }
        for (item in items) {
            if (item == "notify") scripts.setNotify(s.id, on) else scripts.setAccess(s.id, item, on)
        }
        // The runs it set for itself go with the switch.
        if (PlannedRuns.USES in items) scripts.byId(s.id)?.let { ScriptScheduler.sync(context, it) }
        // After pinning or unpinning, update the top of home now.
        if (ScriptAccess.HEADER in items) logs.onStatusChanged()
        // A card that a switch stopped is filled again at once.
        if (on) ScriptActions.accessAllowed(context, s.name)
        // Allowing one side of the internet and private data, with the other on, says so under the line.
        val pair = scripts.byId(s.id)?.grants?.takeIf { on }?.let { ScriptAccess.privateWithInternet(it) }.orEmpty()
            .takeIf { p -> items.any { it == ScriptAccess.INTERNET || it in p } }.orEmpty()
        val hidden = on && ScriptAccess.HEADER in items && !Config.get(context)[Keys.HEADER_PINNED]
        info(
            "${s.name}: " + items.joinToString(", ") { "$it ${if (on) "on" else "off"}" } + ScriptAccess.warningHint(pair) +
                if (hidden) ScriptAccess.PINNED_HIDDEN else "",
            scriptCtx(s) + copy(ScriptAccess.SHOW_PINNED.takeIf { hidden }).values,
        )
        if (on && "notify" in items && !Notifier.canPost(context)) ui.requestNotificationPermission()
    }

    private fun listScripts() {
        val all = scripts.all()
        if (all.isEmpty()) {
            info("No plugins yet\nTry 'plugin new hn' or 'plugin new news.js'")
            return
        }
        val config = com.mtwabpin.kolahal.data.Config.get(context)
        // One query says which plugins have set runs; only those are asked for all of theirs.
        val planned = PlannedRuns.next(context).keys
        all.forEach { s ->
            val own = if (s.id in planned) PlannedRuns.of(context, s.id) else emptyList()
            val timer = listOfNotNull(
                s.intervalMin.takeIf { it > 0 }
                    ?.let { "every ${CommandParsing.formatInterval(it)}" },
                s.atTimes.takeIf { it.isNotEmpty() }?.let { "at " + it.joinToString(",") },
                own.takeIf { it.isNotEmpty() }?.let { runs ->
                    val now = System.currentTimeMillis()
                    "set for " + runs.take(PLANNED_SHOWN).joinToString(", ") {
                        TimeFormats.whenLabel(it.at, now, ZoneId.systemDefault(), config[Keys.CLOCK_24H])
                    } + if (runs.size > PLANNED_SHOWN) " and ${runs.size - PLANNED_SHOWN} more" else ""
                },
            ).joinToString(" ").ifEmpty { "manual" }
            val last = s.lastRun?.let { "${config.shortTime(it)} ${s.lastStatus.orEmpty()}" }
                ?: "never run"
            val parts = buildList {
                add(timer)
                if (ScriptMeta.isCommand(s.code)) add("command")
                ScriptMeta.events(s.code).takeIf { it.isNotEmpty() }
                    ?.let { add("on " + it.joinToString(",")) }
                if (s.notify && s.parsed.postsNotifications) add("notify")
                add(last)
            }
            // A script that is switched off says so in a tag after its name. An item each: the details beside it wrap.
            val off = if (s.enabled) "" else " " + StyledText.tag(StyledText.ColorRole.MUTED, "off")
            // The internet together with private data, as the Scripts screen marks it: 'script access' says which.
            val pair = if (ScriptAccess.privateWithInternet(s.grants).isEmpty()) "" else " " + StyledText.tag(
                StyledText.ColorRole.WARN,
                ScriptAccess.PAIR_NAME.lowercase()
            )
            out(
                "${s.name}.${s.lang.ext}$off$pair",
                scriptCtx(s) + mapOf(LogContext.DESC to parts.joinToString(" · ")) + LogContext.ITEM
            )
        }
    }

    /** Lists the scripts with `@on` lines and the events they run on. */
    private fun listTriggers() {
        val subscribed = scripts.all().mapNotNull { s ->
            val events = ScriptMeta.eventsText(s.code)
            val unknown = ScriptMeta.unknownEvents(s.code)
            if (events.isEmpty() && unknown.isEmpty()) null else Triple(s, events, unknown)
        }
        if (subscribed.isEmpty()) {
            info("No plugin has an @on line\nIn Lua, add '-- @on unlock'\nIn JS, add '// @on charger'")
        }
        subscribed.forEach { (s, events, unknown) ->
            val parts = buildList {
                add(if (events.isEmpty()) "no known events" else "on " + events.joinToString(", "))
                if (unknown.isNotEmpty()) add("unknown: " + unknown.joinToString(", "))
                if (!s.enabled) add("off")
            }
            out(
                "${s.name}.${s.lang.ext}",
                scriptCtx(s) + mapOf(LogContext.DESC to parts.joinToString(" · "))
            )
        }
        info("Events: ${ScriptMeta.EVENTS.joinToString(" ")}")
    }

    /** `script on|off <name>`, once About this service is read: switches [s] and says what it may use. */
    private fun switch(s: Script, enabled: Boolean) {
        // You typed this, so it also allows what the script declares. The next line says what that is.
        changes.enabled(s, enabled)
        if (enabled) changes.noFilesWithoutFolder(s.id)
        // Switching a script on allows what it declares that nobody has decided yet. Say what it may use.
        val grants = scripts.byId(s.id)?.grants
        // The internet together with private data is said under the line, as on the script's page.
        val pair = grants?.takeIf { enabled }?.let { ScriptAccess.privateWithInternet(it) }.orEmpty()
        val now = if (enabled) "on" else "off"
        info(
            "${s.name}: ${if (s.enabled == enabled) "already $now" else "turned $now"}" + ScriptAccess.warningHint(pair),
            scriptCtx(s)
        )
        if (enabled) canUse(s)
        if (enabled) scripts.byId(s.id)?.let { ScriptAccess.askForSecrets(context, it) }
    }

    private inline fun withScript(name: String?, action: (Script) -> Unit) {
        if (name == null) return error("Plugin name required")
        val script = scripts.byName(parseName(name).first)
        if (script == null) noPlugin(name) else action(script)
    }

    /** The scripts [names] name, each once. All of them or none: null, and it has said so, when there is no name or a script isn't there. */
    private fun named(names: List<String>): List<Script>? {
        if (names.isEmpty()) {
            error("Plugin name required")
            return null
        }
        return names.map { name ->
            scripts.byName(parseName(name).first) ?: run {
                noPlugin(name)
                return null
            }
        }.distinctBy { it.id }
    }

    private fun noPlugin(name: String) = error("No plugin named '$name'\n'plugin ls' lists them", copy("plugin ls"))

    private fun scriptCtx(s: Script) = LogContext.of(LogContext.SCRIPT to s.name)

    /** A line whose "Copy text" gives [command], the one command it suggests. Null gives nothing. */
    private fun copy(command: String?) = LogContext.of(LogContext.COPY to command)

    /**
     * `plugin diff <name>`: compares your copy of a shared plugin with its source's version, like Compare on the Plugins tab.
     * - It shows the changed lines, with three unchanged lines around each.
     * - Lines only in the shared version are red (-). Lines only in yours use the accent color (+).
     * - Other unchanged lines are only counted.
     * - "Copy text" on the first line copies it as a plain diff.
     * - The last line says how to get the shared version.
     *
     * The shared version is the newest in the list kept. When that isn't the one you installed, it is downloaded.
     */
    private fun diff(s: Script) {
        val catalog = ScriptCatalog(context)
        val file = "${s.name}.${s.lang.ext}"
        val source = catalog.installedFrom(s.name)
        val entry = catalog.cached().orEmpty().firstOrNull { it.name == s.name && it.source == source }
        val files = try {
            runBlocking { catalog.compare(s, entry) }
        } catch (e: java.io.IOException) {
            if (!ScriptCatalog.unreachable(e)) throw e
            return error(ScriptCatalog.OFFLINE)
        } ?: return info(
                "$file isn't from Get plugins\nThere is nothing to compare it with",
                scriptCtx(s)
            )
        // Which file a change is in is said for a plugin with several.
        val named = s.modules.isNotEmpty() || s.webSums.isNotEmpty() || files.any { it.file != file }
        val hunks = files.flatMap { it.hunks }
        if (hunks.isEmpty()) return info("$file matches the shared version", scriptCtx(s))
        val changed = hunks.flatMap { it.lines }
        fun lines(n: Int) = if (n == 1) "1 line" else "$n lines"
        val removed = lines(changed.count { it.kind == LineDiff.Kind.REMOVED })
        val added = lines(changed.count { it.kind == LineDiff.Kind.ADDED })
        val sign = mapOf(
            LineDiff.Kind.REMOVED to "-",
            LineDiff.Kind.ADDED to "+",
            LineDiff.Kind.SAME to " "
        )
        val plain = buildString {
            files.forEach { f ->
                append("--- shared/${f.file}\n+++ ${f.file}\n")
                f.hunks.forEach { h ->
                    h.lines.forEach {
                        append(sign.getValue(it.kind)).append(' ').append(it.text).append('\n')
                    }
                }
            }
        }
        val at = System.currentTimeMillis()
        val out = ArrayList<LogRepository.Pending>()
        fun add(text: String, ctx: LogContext = LogContext(LogContext.ALIGNED)) {
            out += LogRepository.Pending(LogKind.OUTPUT, text, null, ctx, at)
        }
        add(
            "$file against the shared version\n" + StyledText.color(
                StyledText.ColorRole.BAD,
                "- $removed only in the shared version"
            ) +
                    "\n" + StyledText.color(StyledText.ColorRole.ACCENT, "+ $added only in yours"),
            LogContext.of(LogContext.COPY to plain) + scriptCtx(s).values,
        )
        for (f in files) {
            if (named) add(StyledText.color(StyledText.ColorRole.MUTED, f.file))
            for ((skipped, hunkLines) in f.hunks) {
                if (skipped > 0) add(
                    StyledText.color(
                        StyledText.ColorRole.MUTED,
                        "⋯ ${lines(skipped)} unchanged"
                    )
                )
                for ((kind, line) in hunkLines) {
                    val text = "${sign.getValue(kind)} ${StyledText.shown(line).replace("\t", "    ")}"
                    add(
                        when (kind) {
                            LineDiff.Kind.REMOVED -> StyledText.color(StyledText.ColorRole.BAD, text)
                            LineDiff.Kind.ADDED -> StyledText.color(StyledText.ColorRole.ACCENT, text)
                            LineDiff.Kind.SAME -> StyledText.color(StyledText.ColorRole.MUTED, text)
                        }
                    )
                }
            }
        }
        logs.addAll(out)
        // Without its entry in the list there is nothing to get.
        if (entry == null) return
        // How to go back to the shared version. An edited copy is replaced only when asked, like Reset on the Plugins tab.
        val get = "plugin get ${ScriptSources.ref(catalog.cached().orEmpty(), entry)}"
        if (catalog.copy(s, entry)?.edited == true) {
            info(
                "Restore the shared version with\n'$get --replace'\nExport yours first to keep it",
                scriptCtx(s) + copy("$get --replace").values,
            )
        } else {
            info(
                "Update to the shared version with\n'$get'",
                scriptCtx(s) + copy(get).values,
            )
        }
    }

    /** Whether [line] may hold a secret's value ([carriesSecret]), by the plugins there are. When they can't be read, it may. */
    fun holdsSecret(line: String): Boolean = carriesSecret(line) { plugin ->
        var names: List<String>? = null
        Quietly.storing(context, "Reading the plugins") {
            names = scripts.byName(parseName(plugin).first)?.let { s -> ScriptMeta.secrets(s.code).map { it.name } }
        }
        names
    }

    private fun parseName(raw: String): Pair<String, ScriptLang?> {
        val ext = raw.substringAfterLast('.', "")
        val lang = ScriptLang.of(ext)
        return (if (lang != null) raw.substringBeforeLast('.') else raw).lowercase() to lang
    }

    companion object {
        /** The width of the names in `plugin access`: the longest, `do-not-disturb`, and a space or two. */
        private const val ACCESS_WIDTH = 16

        /** How many of the runs a plugin set `plugin list` names before it counts the rest. */
        private const val PLANNED_SHOWN = 3

        /** What `plugin export` says: how many plugins and shaders are in the folder. */
        internal fun exported(plugins: Int, shaders: Int): String =
            "Exported $plugins ${if (plugins == 1) "plugin" else "plugins"} + kolahal.json" + when (shaders) {
                0 -> ""
                1 -> " + 1 shader"
                else -> " + $shaders shaders"
            }

        /** The subcommands that keep a secret. */
        internal val SECRET = setOf("secret", "secrets")

        /**
         * True for a line that contains a secret's value, or may: it is never logged.
         * - `plugin secret <name> <NAME> <value>` (or `script secret …`).
         * - One with a word that is no plugin or no `@secret` of it, as `plugin secret weather OWM_KEY=abc123`: that may be the value.
         * - `plugin set <name> <NAME> <value>` with a secret's name: `set` is for its options, so nothing is set, but the value is there.
         *
         * [names]: the `@secret` names of a plugin, null when there is none of that name.
         */
        fun carriesSecret(line: String, names: (plugin: String) -> List<String>?): Boolean {
            // Split the line the same way the command will, so no kind of space can hide a word.
            val words = CommandParsing.tokenize(line.trim())
            if (words.size < 3 || words[0].lowercase() !in setOf("plugin", "plugins", "script", "scripts")) return false
            val sub = words[1].lowercase()
            if (sub in setOf("set", "option", "options")) return words.size > 4 && names(words[2]).orEmpty().any { it.equals(words[3], ignoreCase = true) }
            if (sub !in SECRET) return false
            if (words.size > 5 || (words.size == 5 && words[4] != "--clear")) return true
            val declared = names(words[2]) ?: return true
            return words.size > 3 && words[3] !in declared
        }

        /** The subcommands that take several names (`plugin on wx hn`): completion offers another after each. */
        internal val TAKE_SEVERAL = setOf("get", "install", "on", "enable", "off", "disable", "pin", "unpin") + CommandParsing.REMOVE

        /** The subcommands that can follow `script`, for completion. */
        val SUBCOMMANDS = listOf(
            "ls",
            "new",
            "edit",
            "run",
            "every",
            "at",
            "notify",
            "widget",
            "page",
            "on",
            "off",
            "get",
            "sources",
            "source",
            "access",
            "allow",
            "deny",
            "pin",
            "unpin",
            "secret",
            "set",
            "data",
            "triggers",
            "mv",
            "rm",
            "cat",
            "diff",
            "pictures",
            "dir",
            "export",
            "import"
        )
    }
}
