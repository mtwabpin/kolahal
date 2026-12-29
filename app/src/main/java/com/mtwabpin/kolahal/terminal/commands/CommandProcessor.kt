// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.mtwabpin.kolahal.apps.AppEntry
import com.mtwabpin.kolahal.apps.AppPrefs
import com.mtwabpin.kolahal.apps.AppRepository
import com.mtwabpin.kolahal.apps.ProfileMemory
import com.mtwabpin.kolahal.commands.Answers
import com.mtwabpin.kolahal.commands.ApiCommand
import com.mtwabpin.kolahal.commands.Chains
import com.mtwabpin.kolahal.commands.CommandCatalog.PRODUCTIVITY
import com.mtwabpin.kolahal.commands.CommandParsing
import com.mtwabpin.kolahal.commands.CommandSearch
import com.mtwabpin.kolahal.commands.CommandsOff
import com.mtwabpin.kolahal.commands.InstantRun
import com.mtwabpin.kolahal.commands.Pipes
import com.mtwabpin.kolahal.commands.TtyCommands
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.HomeScramble
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.FullBackup
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.Quietly
import com.mtwabpin.kolahal.data.ScriptLang
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.SharedText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.data.WorkWatch
import com.mtwabpin.kolahal.data.takeWhole
import com.mtwabpin.kolahal.rules.RuleEvents
import com.mtwabpin.kolahal.rules.RuleRun
import com.mtwabpin.kolahal.rules.RuleText
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.TOO_LARGE_TO_COPY
import com.mtwabpin.kolahal.terminal.TerminalUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Parses and runs commands typed at the prompt. Everything it prints goes into the persistent log
 * with a [LogContext], so the lines can still be tapped or long-pressed later.
 */
class CommandProcessor(context: Context, private val ui: TerminalUi) : CommandGroup(context) {
    private val apps = AppRepository.get(context)
    private val scripts = ScriptRepository.get(context)
    private val conf = Config.get(context)
    private val prefs = AppPrefs.get(context)
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val controls by lazy { ControlCommands(context) }
    private val productivity = ProductivityCommands(context, ui)
    private val scriptCommands = ScriptCommands(context, ui, ::background)
    private val followCommands by lazy { FollowCommands(context, ::background) }
    private val configCommands = ConfigCommands(context, ui)
    private val people = PeopleCommands(context, ui)
    private val appCommands = AppCommands(context, ::background)
    private val usageCommands by lazy { UsageCommands(context) }
    private val feedCommands = FeedCommands(context, ui, appCommands)
    private val editCommands = EditCommands(context, ui)
    private val shaderCommands by lazy { ShaderCommands(context, ui, ::background) }
    private val aliasCommands = AliasCommands(context)
    private val whenCommands by lazy { WhenCommands(context, ui) }
    private val helpCommands = HelpCommands(context, ::off)
    private val learnCommands = LearnCommands(context, ::off)
    private val calcCommands = CalcCommands(context, ::background)
    private val webCommands = WebCommands(context)
    private val logCommands = LogCommands(context, ui)
    private val systemCommands = SystemCommands(context, ui, ::background)
    private val allowCommands = AllowCommands(context, ui)
    private val termuxCommands = TermuxCommands(context, ui, ::background)
    private val ttsCommands by lazy { TtsCommands(context, ::background) }

    /**
     * Runs [block] outside the command's thread. What it prints still counts as the command's output,
     * and in a `&&` line the next command waits for it ([WorkWatch]).
     */
    private fun background(label: String, block: () -> Unit) {
        val cause = logs.currentCause
        val watch = WorkWatch.now
        watch?.jobStarted()
        // The command's lines wait in its batch until it ends: written now, they stay above the block's.
        logs.flushBatch()
        // It is still what a plugin or a rule sent, on another thread.
        val rule = RuleRun.running
        val sent = ScriptScheduler.runningSentCommand
        val work = { if (rule) RuleRun.during(block) else if (sent) ScriptScheduler.sentByScript(block) else block() }
        backgroundScope.launch {
            try {
                WorkWatch.during(watch) {
                    logs.withCause(cause) {
                        runCatching(work).onFailure { error("$label: ${it.reason()}") }
                    }
                }
            } finally {
                watch?.jobEnded()
            }
        }
    }

    /**
     * Runs [line] as typed.
     * - [expand] = false runs it exactly as given. Aliases must not rewrite tap-to-run lines.
     * - [fromApp] = true: Kolahal itself sent it (a button, a header tap, a setup fix, a tap-to-run
     *   line). A command turned off ([CommandsOff]) still runs then. Typed lines, gestures and
     *   scripts keep the check.
     */
    fun run(line: String, expand: Boolean = true, fromApp: Boolean = false) {
        val typed = CommandParsing.spaces(line).trim()
        if (typed.isEmpty()) return
        // The commands to run, each with its aliases expanded. Null: `a &&`, `&& b`, nothing between two.
        val commands = commandsOf(typed, expand)
        // Which command lines are logged:
        // - The same command again with nothing printed in between (settings, settings…) stays one line.
        // - `fresh` is not logged at all, because it would put a line straight back on the clean screen.
        // - A line that contains a script secret's value, or a feed's name and password, is not logged. So the
        //   log, and the history built from it, never see the value.
        // - One that the full phone has no room for isn't logged. It still runs: apps open.
        val secret = carriesSecret(typed) || commands?.any(::holdsSecret) == true
        var logged: Long? = null
        Quietly.storing(context, "Logging a command") {
            val last = logs.last()
            logged = when {
                typed.lowercase() == "fresh" || secret -> null
                // The output joins the existing line.
                last != null && last.second == LogKind.COMMAND && last.third == typed -> last.first
                else -> logs.add(
                    LogKind.COMMAND,
                    typed,
                    ctx = LogContext.of(
                        LogContext.COMMAND to typed,
                        // One that calls or texts someone stays out of backups. Marked now, as its alias may be another one by then.
                        LogContext.PERSONAL to "1".takeIf { FullBackup.toSomeone(typed, prefs.aliases()) },
                    )
                )
            }
        }
        val commandId = logged
        // Running a command ends `log only`, because what you typed and what it prints must be visible.
        if (!ScriptScheduler.runningSentCommand && typed.substringBefore(' ')
                .lowercase() != "log"
        ) ui.filterLog(null)
        // Everything it prints, now or later (a script, a feed fetch, a download), is marked as its output.
        when {
            commands == null -> logs.withCause(commandId) { error(EMPTY_SIDE) }
            commands.size == 1 -> logs.withCause(commandId) { runAlone(commands[0], fromApp) }
            else -> {
                // A command a script sent: so are the rest, also those that run later on another thread.
                val byScript = ScriptScheduler.runningSentCommand
                Chains.run(
                    commands,
                    start = { part ->
                        if (byScript) ScriptScheduler.sentByScript { runPart(part, fromApp, commandId) }
                        else runPart(part, fromApp, commandId)
                    },
                    later = { rest -> inBackground(commandId, rest) },
                )
            }
        }
    }

    /** Runs [work] outside the command's thread: waiting for a script or a fetch never holds up the commands typed meanwhile. */
    private fun inBackground(commandId: Long?, work: suspend () -> Unit) {
        backgroundScope.launch {
            // As on the command queue: a failure is logged, and never takes home down.
            runCatching { work() }.onFailure { logs.withCause(commandId) { error("Error: ${it.reason()}") } }
        }
    }

    /**
     * Runs [line], the command of a rule of `when`, because of what [happened]. It is read as a typed one, aliases, `&&` and
     * pipes included, and it runs as one that a plugin sent ([RuleRun]), so a command turned off doesn't run.
     * - The log gets one info line for it, with what [happened] and the command, and the output comes under that line. It is no typed
     *   line: not in the history, and not what Run again repeats.
     * - [busy] is told when each command starts and when it has ended, with what it left running, and what it causes ([com.mtwabpin.kolahal.rules.RuleHost.run]).
     */
    fun runRule(line: String, happened: String, busy: (Boolean, Set<String>) -> Unit) {
        val typed = CommandParsing.spaces(line).trim()
        val commands = commandsOf(typed, expand = true)
        val secret = carriesSecret(typed) || commands?.any(::holdsSecret) == true
        var logged: Long? = null
        Quietly.storing(context, "Logging a rule") {
            logged = logs.add(LogKind.INFO, if (secret) happened else "$happened\nRule: $typed", ctx = LogContext.of(LogContext.APART to "1"))
        }
        val cause = logged
        if (commands == null) return logs.withCause(cause) { error(EMPTY_SIDE) }
        var started = 0
        Chains.run(
            commands,
            start = { part ->
                started++
                val last = started == commands.size
                val causes = RuleEvents.causes(part)
                busy(true, causes)
                var waits = false
                try {
                    val ended = RuleRun.during { runPart(part, fromApp = false, cause, followed = !last) }
                    if (ended !is Chains.Ended.Later) ended
                    else {
                        waits = true
                        val rest = Chains.Ended.Later { try { ended.outcome() } finally { busy(false, causes) } }
                        // Nobody waits for what the last command left running, but it may still cause an event.
                        if (last) inBackground(cause) { rest.outcome() }
                        rest
                    }
                } finally {
                    if (!waits) busy(false, causes)
                }
            },
            later = { rest -> inBackground(cause, rest) },
        )
    }

    /** Whether one of [line]'s commands holds what is never logged ([holdsSecret]). */
    private fun carriesSecret(line: String) = Chains.split(line).any(::holdsSecret)

    /** Whether [command] holds a script secret's value ([ScriptCommands.holdsSecret]) or a feed's login ([FeedCommands.carriesLogin]). */
    private fun holdsSecret(command: String): Boolean = scriptCommands.holdsSecret(command) || FeedCommands.carriesLogin(command) ||
            // `when headset: feed add https://me:secret@…`: the command after the colon.
            RuleText.commandOf(command)?.let(::carriesSecret) == true

    /**
     * The commands of [line] ([Chains]), with each one's aliases expanded when [expand] is true
     * ([Aliases.commands]). Null when one is empty.
     */
    private fun commandsOf(line: String, expand: Boolean): List<String>? =
        if (expand) Aliases.commands(line, TtyCommands.reserved(conf), ::standsFor)
        else Chains.split(line).takeUnless { parts -> parts.size > 1 && parts.any { it.isEmpty() } }

    /**
     * Runs [part], one command of a `&&` line, as [commandId]'s output, and says how it ended. It
     * failed when it logged an error line. When it left work running, the next command waits for it,
     * at most [CHAIN_WAIT_MS], and then a run failed when it logged an error line too. [followed]: a command comes after it.
     */
    private fun runPart(part: String, fromApp: Boolean, commandId: Long?, followed: Boolean = true): Chains.Ended {
        val watch = WorkWatch()
        val mark = logs.maxId()
        WorkWatch.during(watch) { logs.withCause(commandId) { runLogged(part, fromApp) } }
        if (watch.erred) return Chains.Ended.Failed
        if (!watch.busy) return Chains.Ended.Ok
        return Chains.Ended.Later {
            val work = androidx.work.WorkManager.getInstance(context)
            val done = watch.await(System.currentTimeMillis() + CHAIN_WAIT_MS, { id ->
                val state = runCatching { work.getWorkInfoById(id).get() }.getOrNull()?.state
                when {
                    // Gone from WorkManager: it ended. Its error lines, if any, are in the log.
                    state == null -> true
                    !state.isFinished -> null
                    else -> state == androidx.work.WorkInfo.State.SUCCEEDED
                }
            })
            if (!done && followed) logs.withCause(commandId) {
                info("'${part.substringBefore(' ')}' is still running after ${TimeFormats.duration(CHAIN_WAIT_MS)}\nThe commands after it didn't run")
            }
            // A script or a fetch writes its lines in its own process: only the log has them.
            done && !watch.erred && !(commandId != null && logs.erredSince(mark, commandId))
        }
    }

    /**
     * Runs [command], the only one of its line. When you typed it and the lesson of `help learn` waits for it
     * ([LearnCommands.awaited]), the lesson is learned once it has printed no error.
     */
    private fun runAlone(command: String, fromApp: Boolean) {
        val lesson = if (fromApp || ScriptScheduler.runningSentCommand) null else learnCommands.awaited(command)
        if (lesson == null) return runLogged(command, fromApp)
        val watch = WorkWatch()
        WorkWatch.during(watch) { runLogged(command, fromApp = false) }
        if (!watch.erred) learnCommands.learned(lesson)
    }

    /**
     * Runs one command whose aliases are expanded, with its pipes. Writes its output together
     * ([LogRepository.batched]): one write for a page of output, not one per line.
     */
    private fun runLogged(expanded: String, fromApp: Boolean) = logs.batched {
        // Aliases were expanded first, so `alias hf = help | grep feed` pipes too. The `alias` command itself keeps the pipe in its definition,
        // and so does `when` in its rule ([Pipes.split]).
        val stages = if (expanded.substringBefore(' ')
                .lowercase() == "alias"
        ) listOf(expanded) else Pipes.split(expanded)
        if (stages.size > 1) {
            // `cmd | grep x | head 5`: capture what the command prints right away, then filter it.
            val taker = Pipes.taker(stages)
            val (_, captured) = logs.capture { execute(stages[0], fromApp) }
            val shown = Pipes.apply(captured, if (taker == null) stages.drop(1) else stages.subList(1, stages.lastIndex)).fold(
                onSuccess = { if (taker == null) logs.addAll(it) else handOn(taker, it, fromApp); it },
                onFailure = { logs.addAll(captured); error(it.message ?: "Invalid pipe"); captured },
            )
            // `feed read | head 3`: only the items the filters left count as read.
            if (FeedCommands.readsItems(stages[0])) feedCommands.markRead(shown)
            return@batched
        }
        execute(expanded, fromApp)
    }

    /** Gives what the filters left ([lines]) to [taker], the name after the last pipe ([Pipes.TAKERS]). Only its errors are printed. */
    private fun handOn(taker: String, lines: List<LogRepository.Pending>, fromApp: Boolean) {
        logs.addAll(lines.filter { it.kind == LogKind.ERROR })
        val text = Pipes.text(lines)
        if (text.isBlank()) return error("Nothing to $taker\nOnly what a command prints at once can go through a pipe")
        if (!fromApp && CommandsOff.isOff(taker, off())) return error("$taker is turned off in Settings → Commands")
        // Lines from notifications and calls hold other people's words: the keyboard doesn't show them, and what is logged
        // of them here is marked as they are, so it stays out of backups.
        val private = Pipes.ofPeople(lines, ProfileMemory.privateCheck(context))
        if (!private) return take(taker, text, fromApp, private = false)
        val (_, added) = logs.capture { take(taker, text, fromApp, private = true) }
        logs.addAll(added.map { it.copy(ctx = it.ctx + mapOf(LogContext.PERSONAL to "1")) })
    }

    /** Has [taker] do its work with [text]; [private]: somebody else's words are in it. */
    private fun take(taker: String, text: String, fromApp: Boolean, private: Boolean) {
        val count = text.count { it == '\n' } + 1
        when (taker) {
            "copy" -> {
                val clip = ClipData.newPlainText("kolahal", text)
                if (private || HomeScramble.get(context).on) clip.description.extras =
                    android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
                // Android refuses about a megabyte and more.
                runCatching { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip) }
                    .onFailure { return error(TOO_LARGE_TO_COPY) }
                info(if (count == 1) "Copied" else "Copied $count lines", LogContext.of(LogContext.COPY to text))
            }

            "share" -> startActivity(SharedText.intent(context, text, SharedText.fileName("")))

            // A search takes words, not a page of them.
            "search" -> webCommands.search(text.replace('\n', ' ').takeWhole(SEARCH_MAX))
            "note" -> execute("note $text", fromApp)
            // In quotes, a text is always spoken: `stop` too.
            "tts" -> execute("tts \"$text\"", fromApp)
        }
    }

    /** Runs one command whose aliases are already expanded. [fromApp]: see [run]. */
    private fun execute(trimmed: String, fromApp: Boolean) {
        // "= 6*7" is a quick calculator. It accepts any Lua expression.
        if (trimmed.startsWith("=")) return calcCommands.calc(trimmed.drop(1).trim())
        val (name, rest, args) = CommandParsing.words(trimmed)
        runCatching {
            // A command turned off (commands.off) is as if it didn't exist: its name opens the app it matches.
            // One that is off until turned on (`t`) isn't a command's name at all: a plugin of yours may have it.
            // Kolahal's own buttons and tap-to-run lines still run it.
            if (!fromApp && CommandsOff.isOff(name, off())) return@runCatching if (InstantRun.canonical(name) in CommandsOff.UNTIL_ON) {
                scriptCommands.runCommand(name, args, typed = !fromApp) ?: fallbackLaunch(trimmed)
            } else fallbackLaunch(trimmed)
            when (name) {
                "alias" -> aliasCommands.alias(rest)
                "unalias" -> aliasCommands.unalias(args)
                "when" -> whenCommands.run(rest)
                in AppCommands.NAMES -> appCommands.run(name, args)
                in UsageCommands.NAMES -> usageCommands.run(name, args)
                // `data` alone opens the mobile data panel; `data today` and `data month` show the data each app used.
                "data" if args.isNotEmpty() -> usageCommands.run(name, args)
                "help", "?" -> when {
                    args.isEmpty() -> helpCommands.help()
                    learnCommands.answers(args) -> learnCommands.learn(args.drop(1))
                    else -> helpCommands.commandHelp(args)
                }
                // Offered to nobody (CommandCatalog.HIDDEN): it runs only when typed in full.
                "skill.md" -> helpCommands.skill(rest)
                "fetch", "neofetch", "fastfetch" -> systemCommands.fetch()
                // Full-screen screens over home, until a key or a tap (terminal/tty/screens). Commands only
                // in the tty style (TtyCommands.SCREENS): in the gui style the name is a plain word, as below.
                "matrix", "pipes", "sl", "clock", "top", "decode", "boot" -> if (tty()) ui.showTtyScreen(name)
                else scriptCommands.runCommand(name, args, typed = !fromApp) ?: fallbackLaunch(trimmed)
                "tty" -> systemCommands.tty(args)
                // `gui settings` runs `settings` alone, as typed: the same path, and commands.off counts as for the word.
                "gui" -> systemCommands.gui(args, if (fromApp) emptySet() else off()) { execute(it, fromApp) }
                "shader" -> shaderCommands.run(args)
                "shaders" -> if (args.isEmpty()) ui.openScreen(Screen.SHADERS) else shaderCommands.run(args)
                "clear", "cls" -> logCommands.clear(args)
                "backup" -> systemCommands.backup(args)
                "log" -> logCommands.logFilter(args)
                "fresh" -> ui.freshScreen()
                "scramble" -> systemCommands.scramble(args)
                "restart", "reboot" -> systemCommands.restart(args)
                "history" -> logCommands.history()
                // `scripts` and `script` are the commands' other names: typed in full, they still run.
                "plugins", "scripts" -> if (args.isEmpty()) ui.openScreen(Screen.SCRIPTS) else scriptCommands.script(args, rest)

                "plugin", "script" -> scriptCommands.script(args, rest)
                "edit" -> editCommands.run(args)
                "lua" -> calcCommands.eval(ScriptLang.LUA, rest)
                "js" -> calcCommands.eval(ScriptLang.JS, rest)
                "api" -> ApiCommand.lang(args)?.let(ui::openReference) ?: usage("api")
                // The updater is created only behind the build switch, so R8 removes it from the Play build.
                // Play allows no updates except its own (tools/check-play-build.sh checks this): there, `update`
                // opens Kolahal's page on Google Play.
                "update" -> if (com.mtwabpin.kolahal.BuildConfig.SELF_UPDATE) {
                    UpdateCommands(context, ::background).run(args)
                } else {
                    PlayUpdate(context).run(args)
                }

                "rss" -> feedCommands.rss(rest)
                "feeds" -> if (args.isEmpty()) ui.openScreen(Screen.FEEDS) else feedCommands.feeds(
                    args
                )

                "feed" -> feedCommands.feeds(args)
                "widgets", "widget" -> systemCommands.widgets(name, args)
                "notifs", "notifications" -> feedCommands.notifs(args)
                // Alone, each lists the muted apps.
                "mute", "unmute" -> feedCommands.notifs(if (args.isEmpty()) listOf("muted") else listOf(name) + args)
                "url", "web" -> webCommands.openUrl(rest)
                "source" -> webCommands.openUrl(com.mtwabpin.kolahal.Links.SOURCE)
                "wallpaper" -> systemCommands.wallpaper(args)
                "search", "g" -> webCommands.search(rest)
                "yt", "youtube" -> webCommands.search(rest, "youtube")
                "wiki" -> webCommands.search(rest, "wikipedia")
                "maps", "map" -> if (rest.isBlank()) fallbackLaunch(trimmed) else webCommands.openUri(
                    "geo:0,0?q=" + Uri.encode(
                        rest
                    ), "Maps: $rest"
                )

                "play", "store" -> if (rest.isBlank()) fallbackLaunch(trimmed) else webCommands.openUri(
                    "market://search?q=" + Uri.encode(
                        rest
                    ), "Play Store: $rest"
                )

                "calls" -> people.calls(args)
                "call", "dial" -> people.call(rest)
                "sms", "text" -> people.sms(args)
                "contacts", "contact" -> people.listContacts(rest)
                "crashes" -> logCommands.crashes(args)
                "setup" -> if (args.firstOrNull() == "text") systemCommands.setupText() else ui.openScreen(Screen.SETUP)
                "tour" -> ui.openScreen(Screen.ONBOARDING)
                "status" -> scriptCommands.status(args)
                "follow" -> followCommands.follow(args)
                "unfollow" -> followCommands.unfollow(args)
                "allow" -> allowCommands.run(args)
                "settings", "prefs" -> ui.openScreen(Screen.SETTINGS)
                "system" -> startSettings(Settings.ACTION_SETTINGS)
                "home" -> startSettings(Settings.ACTION_HOME_SETTINGS)
                "lock" -> if (!com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE) {
                    error(AllowCommands.NO_LOCK)
                } else if (!com.mtwabpin.kolahal.gesture.LockService.lock()) {
                    fix(
                        "Locking needs an accessibility service\nTap to allow Kolahal screen lock",
                        "allow lock"
                    )
                }

                "shade" -> com.mtwabpin.kolahal.gesture.Gestures.expandShade(context)
                "date", "time" -> if (args.isEmpty()) systemCommands.now() else systemCommands.date(args)
                "echo" -> out(rest)
                "tts" -> ttsCommands.run(rest)
                // Off until turned on (CommandsOff.UNTIL_ON): the whole line goes to Termux, its `&&` and `|` too (Chains, Pipes).
                "t" -> termuxCommands.run(rest)
                "cal" -> systemCommands.cal(rest)
                "config", "set" -> if (name == "config" && args.isEmpty()) ui.openScreen(Screen.SETTINGS) else configCommands.config(
                    args,
                    rest
                )

                "theme" -> configCommands.config(listOf("set", Keys.THEME.key) + args)
                "font" -> configCommands.font(args)
                in com.mtwabpin.kolahal.commands.ControlSpecs.NAMES -> controls.run(name, args)
                in PRODUCTIVITY -> productivity.run(name, rest)
                else -> scriptCommands.runCommand(name, args, typed = !fromApp) ?: fallbackLaunch(trimmed)
            }
        }.onFailure { error("$name: ${it.reason()}") }
    }

    // ---- aliases --------------------------------------------------------------------------

    /** Expands the first word through your aliases ([Aliases.expand]), an eager one without its closing `RET`. */
    private fun expandAliases(line: String): String =
        Aliases.expand(line, TtyCommands.reserved(conf), ::standsFor)

    /** What the alias [name] stands for when a line runs ([Aliases.running]). Null when it isn't one. */
    private fun standsFor(name: String): String? =
        prefs.alias(name)?.let { Aliases.running(it, prefs.isEager(name)) }

    /**
     * What the alias [word] stands for, for the prompt to show in its place ([com.mtwabpin.kolahal.terminal.Abbreviations]),
     * expanded as Enter would expand it. Null when:
     * - [word] isn't an alias (or is a built-in name);
     * - the line would carry a script secret, which the prompt must not show;
     * - Enter would expand the line again (an alias that leads back to itself).
     */
    fun abbreviation(word: String): String? {
        if (prefs.alias(word) == null) return null
        val line = expandAliases(word).trim()
        if (line == word || carriesSecret(line) || expandAliases(line).trim() != line) return null
        return line
    }

    /**
     * What the eager alias [word] stands for, as written, for the prompt to put in place of the
     * line as soon as [word] is typed ([com.mtwabpin.kolahal.terminal.PromptActions]). Null when [word]
     * isn't an eager alias, is a built-in name, or the expansion carries a script secret.
     */
    fun eager(word: String): String? {
        val name = word.lowercase()
        if (!prefs.isEager(name) || name in TtyCommands.reserved(conf)) return null
        return prefs.alias(name)?.takeUnless(::carriesSecret)
    }

    /**
     * Launches [app] for a tap on it, its suggestion or its line. When its profile is paused (work)
     * or locked (private space), it asks first whether to resume it ([TerminalUi.askResume]): a line
     * in the log is easy to miss after a tap in the app selector.
     */
    fun launch(app: AppEntry) =
        if (app.profile.quiet) ui.askResume(app) else appCommands.launch(app)

    /** The answer Resume to [TerminalUi.askResume]: resumes [app]'s profile, waits for it, then opens [app]. */
    fun resumeAndLaunch(app: AppEntry) = appCommands.resumeAndLaunch(app)

    /** Treats any input that isn't a command as an app name. */
    private fun fallbackLaunch(text: String) {
        // Just after a start, with no saved list, the apps may not be read yet: wait a little rather than "not found".
        if (apps.apps.value.isEmpty()) apps.awaitLoaded(3_000)
        val ranked = apps.searchRanked(text)
        // A sum or a question: only a name that holds those letters in one piece wins over its answer.
        if ((ranked.firstOrNull()?.second ?: Int.MAX_VALUE) > 3 && answered(text)) return
        val matches = ranked.map { it.first }
        when {
            matches.isEmpty() -> notFound(text)
            matches[0].label.equals(text, ignoreCase = true) -> appCommands.launch(matches[0])
            matches.size == 1 && conf[Keys.AUTO_LAUNCH] -> appCommands.launch(matches[0])
            // Enter launches the top suggestion chip, as long as it starts with the input.
            conf[Keys.LAUNCH_TOP] && ranked[0].second <= 2 -> appCommands.launch(matches[0])
            else -> {
                // Only a private space's apps match: the typed line is marked as the grid is.
                matches.take(12).map { it.profile }.distinct().singleOrNull()?.let { typedFor(it) }
                appCommands.appGrid(matches.take(12))
                info("${matches.size} matches\nTap one to launch it")
            }
        }
    }

    /**
     * Answers [text] when it asks something without naming a command ([Answers]): `5 km in mi`, `days until 14 march`.
     * Returns whether it did. A plugin's command never reaches the network this way: `=` isn't one it may send.
     */
    private fun answered(text: String): Boolean {
        val off = off()
        when (Answers.of(text) ?: return false) {
            Answers.Kind.SUM -> if ("=" in off) return false else calcCommands.calc(text)
            Answers.Kind.MONEY -> if ("=" in off || ScriptScheduler.runningSentCommand) return false else calcCommands.calc(text)
            Answers.Kind.DAY -> if ("date" in off) return false else systemCommands.askedDay(text)
            Answers.Kind.PHONE -> if ("call" in off) return false else didYouMean(text, "call $text")
        }
        return true
    }

    /** Says that [head] is no command, with the line it may be. A tap puts it in the prompt. */
    private fun didYouMean(head: String, line: String) {
        logs.add(
            LogKind.ERROR,
            "Command not found: $head\nDid you mean '$line'?\nTap to put it in the prompt",
            // The trailing space marks it as a line to fill in, not to run, whatever launch.instant says.
            ctx = LogContext.of(LogContext.COMMAND to "$line ", LogContext.COPY to line),
        )
    }

    /** The built-in commands turned off (commands.off), as far as they are commands in the home style ([TtyCommands.off]). */
    private fun off() = TtyCommands.off(CommandsOff.off(conf), tty())

    /** Whether home is in the tty style now: the screens are commands only there ([TtyCommands]). */
    private fun tty() = HomeStyles.ttyNow(conf)

    /** Unknown input: suggests the closest command, in case the first word has a typo. */
    private fun notFound(text: String) {
        val head = text.substringBefore(' ').lowercase()
        val rest = text.substringAfter(' ', "")
        val off = off()
        // A command turned off, and no app of that name: say why it didn't run.
        if (CommandsOff.isOff(
                head,
                off
            )
        ) return InstantRun.canonical(head).let { name ->
            // `t` is off until you turn it on: it was never turned off.
            if (name in CommandsOff.UNTIL_ON) error("Command not found: $text\n$name is off until you turn it on in Settings → Commands")
            else error("Command not found: $text\n$name is turned off in Settings → Commands")
        }
        val tty = tty()
        // `flashlight on`: another word for a command.
        CommandSearch.instead(text, TtyCommands.offeredNames(tty) - off)?.let { return didYouMean(head, it) }
        val candidates = TtyCommands.offeredNames(tty) - off + prefs.aliases().keys +
                scripts.all().filter { ScriptMeta.isCommand(it.code) && TtyCommands.offersScript(it.code, tty) }.map { it.name }
        val best = CommandParsing.nearest(head, candidates)
        if (best == null) {
            // The commands about it, if there are any: `help sound`.
            if (CommandSearch.knows(head, TtyCommands.offeredNames(tty) - off)) fix("Command not found: $text\nTap to see the commands about '$head'", "help $head")
            else error("Command not found: $text\n'help' lists the commands", LogContext.of(LogContext.COPY to "help"))
        } else {
            didYouMean(head, "$best $rest".trim())
        }
    }

    private fun startSettings(action: String) = startActivity(Intent(action))

    companion object {
        /**
         * The longest a command of a `&&` line waits for the work the one before it started. A script
         * run stops itself after a minute, two when a request asked to wait longer
         * ([com.mtwabpin.kolahal.script.ScriptWorker.MAX_TIMEOUT_MS]). A fetch that waits for a network
         * or a long download is let go then, and the rest of the line doesn't run.
         */
        const val CHAIN_WAIT_MS = 3 * 60_000L

        private const val EMPTY_SIDE = "&& needs a command on each side\nFor example: feed fetch && feed read"

        /** The most characters of an output that `| search` looks up. */
        private const val SEARCH_MAX = 300
    }
}
