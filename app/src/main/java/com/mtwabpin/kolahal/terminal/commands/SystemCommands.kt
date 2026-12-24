// LAST_UPDATED: [2026-12-25 Fri 01:02]
// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import android.content.Intent
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.DamagedDb
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.LogKind
import com.mtwabpin.kolahal.data.LogRepository
import com.mtwabpin.kolahal.data.SafetyCopy
import com.mtwabpin.kolahal.data.StyledText
import com.mtwabpin.kolahal.data.TimeFormats
import com.mtwabpin.kolahal.productivity.DayPhrase
import com.mtwabpin.kolahal.productivity.pickRef
import com.mtwabpin.kolahal.script.FormRuns
import com.mtwabpin.kolahal.script.ScriptMeta
import com.mtwabpin.kolahal.script.ScriptScheduler
import com.mtwabpin.kolahal.terminal.GuiScreens
import com.mtwabpin.kolahal.terminal.MonthCalendar
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.SetupChecks
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.terminal.WorldClock
import com.mtwabpin.kolahal.widgets.listing
import java.text.DateFormat
import java.time.LocalDate
import java.util.Date

/**
 * Commands about the phone and home: `date` and `cal`, `widget` and `widgets`, `wallpaper`,
 * `tty`, `gui`, `scramble`, `fetch`, `backup`, `restart` and `setup text`.
 */
class SystemCommands(
    context: Context,
    private val ui: TerminalUi,
    /** Runs the backup outside the command's thread. */
    private val background: (label: String, block: () -> Unit) -> Unit,
) : CommandGroup(context) {
    private val conf = Config.get(context)

    /** `cal [dec [2027]]`: prints the month as a calendar, with today in bold. Weeks start on the locale's first day. */
    fun cal(rest: String) {
        val today = java.time.LocalDate.now()
        val month = MonthCalendar.parse(rest, today)
            ?: return error("Unknown month '$rest'\nUse cal, cal dec, cal dec 2027 or cal 2027-12")
        val lines = MonthCalendar.lines(
            month,
            today
        ) {
            StyledText.wrap(
                StyledText.Style.BOLD,
                it
            )
        }
        // One log line per row, in the terminal font, so the columns line up.
        lines.forEach { out(it, LogContext(LogContext.ALIGNED)) }
    }

    /** `date`: the time large, with today's date under it. Copy gives the date and time in full. */
    fun now() {
        val now = java.time.ZonedDateTime.now()
        val clock24 = Config.get(context)[Keys.CLOCK_24H]
        val time =
            now.format(java.time.format.DateTimeFormatter.ofPattern(TimeFormats.clock(clock24)))
        val day = now.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy"))
        out(
            StyledText.stats(listOf(time to day)),
            LogContext.of(LogContext.COPY to DateFormat.getDateTimeInstance().format(Date()))
        )
    }

    /**
     * `date tokyo new york`: prints the time in each place, one line each, and how far ahead or behind
     * it is. One place shows its time large, with the place under it.
     */
    fun date(words: List<String>) {
        val more = Lab.has(Lab.Feature.ANSWERS)
        if (more) DayPhrase.date(words, LocalDate.now())?.let { return dayAnswer(it) }
        val places = WorldClock.parse(words)
            ?: return error(
                "Unknown place${if (more) " or day" else ""} '${words.joinToString(" ")}'\nUse a city (tokyo, new york), a zone (Asia/Tokyo), utc, or an offset like +5:30" +
                        if (more) "\nOr a day: 14 march, next fri, in 3 weeks, until 14 march" else ""
            )
        val now = java.time.Instant.now()
        val clock24 = Config.get(context)[Keys.CLOCK_24H]
        if (places.size == 1) {
            val line = WorldClock.line(places[0], now, java.time.ZoneId.systemDefault(), clock24)
            val under = listOf(line.place, line.day, line.relative).filter { it.isNotEmpty() }
                .joinToString(" · ")
            return out(
                StyledText.stats(listOf(line.time to under)),
                LogContext.of(LogContext.COPY to "${line.place} ${line.detail}")
            )
        }
        for (place in places) {
            val line = WorldClock.line(place, now, java.time.ZoneId.systemDefault(), clock24)
            out(line.place, LogContext.of(LogContext.DESC to line.detail))
        }
    }

    /** `days until 14 march`, or a date alone, typed without a command ([com.mtwabpin.kolahal.commands.Answers]). */
    fun askedDay(line: String) {
        val today = LocalDate.now()
        (DayPhrase.question(line, today) ?: DayPhrase.date(listOf(line), today))?.let(::dayAnswer)
    }

    // ---- widgets ----------------------------------------------------------------------------

    /**
     * `widget` and `widgets`, [name] as typed ([WidgetWords]):
     * - `widgets` alone opens Arrange widgets.
     * - `widget page` turns home to page 1 of the widgets pages beside the log; `widget page 2` and
     *   `widget page work` to the page in that place, or with that name or the start of it
     *   ([WidgetWords.page]).
     * - `widget ls`, or `widget` alone, prints the placed widgets, under each page's name when there
     *   is more than one page. A tap on a widget opens Arrange widgets, one on a page's name turns
     *   home to that page.
     * - `widget add` opens the picker. The widget goes on the page home showed last.
     * `widgets page`, `widgets ls` and `widgets add` work the same.
     */
    fun widgets(name: String, args: List<String>) {
        val host = com.mtwabpin.kolahal.widgets.WidgetHost.get(context)
        when (WidgetWords.of(name, args)) {
            WidgetWords.Action.ARRANGE -> ui.openScreen(Screen.WIDGETS)
            WidgetWords.Action.PAGE -> if (!conf[Keys.WIDGETS_SHOW]) fix(
                "The widgets page is off\nTap to turn it on",
                "config set widgets.show on"
            ) else {
                val words = args.drop(1).joinToString(" ")
                if (words.isBlank()) return ui.showWidgetsPage()
                when (val to = WidgetWords.page(host.pages.value, words)) {
                    is WidgetWords.PageTarget.Found -> ui.showWidgetsPage(to.page)
                    is WidgetWords.PageTarget.Missing -> error(
                        to.message,
                        LogContext.of(LogContext.COPY to to.copy)
                    )
                }
            }

            WidgetWords.Action.LIST -> {
                val lines = host.listing(context)
                if (lines.isEmpty()) return info(
                    "No widgets yet\nTap to open the widget picker",
                    LogContext.of(LogContext.RUN to "widget add")
                )
                lines.forEachIndexed { i, line ->
                    val page = line.page
                    if (page != null) {
                        // A page's name over its widgets: a tap turns home to it. A gap sets the pages apart.
                        val run = if (page > 0) "widget page $page" else "widgets"
                        out(
                            line.text,
                            LogContext(mapOf(LogContext.RUN to run) + if (i > 0) LogContext.ITEM else emptyMap())
                        )
                    } else out(
                        line.text,
                        LogContext.of(LogContext.RUN to "widgets", LogContext.DESC to line.desc)
                    )
                }
            }

            WidgetWords.Action.ADD -> ui.openScreen(Screen.WIDGET_PICKER)
            null -> usage("widget")
        }
    }

    /**
     * - `wallpaper` says what the home screen wallpaper is: the user's own, the theme's color, or a shader
     *   ([WallpaperStatus]); and the lock screen's, when it has one of another kind. Then it lists what
     *   can become the wallpaper, each as a line to tap ([WallpaperStatus.choices]).
     * - `wallpaper theme` sets Kolahal's wallpaper ([com.mtwabpin.kolahal.control.WallpaperMatch]), in
     *   the theme's color as home last showed it.
     *   It asks first, because Android doesn't let an app read the wallpaper it replaces, so the
     *   old one can't be restored.
     * - The Material You themes take their colors from the wallpaper. So the wallpaper can't follow
     *   one, and both forms say so.
     * - `wallpaper shader <name>` makes a shader Kolahal's live wallpaper
     *   ([com.mtwabpin.kolahal.shader.WallpaperChoice]), always in Android's own preview, where people
     *   set it for the home screen, the lock screen or both.
     * - `wallpaper live` opens Android's own list of live wallpapers, for a phone whose wallpaper settings don't
     *   link to it.
     * - With Lab's pictures on ([com.mtwabpin.kolahal.data.Lab.Feature.PICTURE]), `wallpaper picture <name>` opens
     *   the composer for a still picture of that scene, with the same refusals as `wallpaper shader`, and not for one that only a touch
     *   draws. While they are off, it is the usage line, as any other word.
     */
    fun wallpaper(args: List<String>) {
        val match = com.mtwabpin.kolahal.control.WallpaperMatch
        // The theme in use, when it is a Material You one: its name is in the messages.
        val theme = conf[Keys.THEME].takeIf(com.mtwabpin.kolahal.data.MaterialYou::isOne)
            ?: com.mtwabpin.kolahal.data.MaterialYou.NAME
        when (args.firstOrNull()?.lowercase()) {
            null -> {
                val shown = com.mtwabpin.kolahal.shader.WallpaperChoice.shown(context)
                com.mtwabpin.kolahal.shader.WallpaperChoice.look(context)
                val home = WallpaperStatus.home(live = shown.home, matched = match.isMatched(context))
                WallpaperStatus.lines(
                    home = home,
                    lock = WallpaperStatus.lock(own = shown.lockOwn, live = shown.lock),
                    shader = com.mtwabpin.kolahal.shader.WallpaperChoice.drawn(),
                    theme = theme,
                    themeFromWallpaper = match.themeFromWallpaper,
                    turnedOff = com.mtwabpin.kolahal.shader.WallpaperChoice.turnedOff.value,
                ).forEach { info(it) }
                // What can become the wallpaper, each as a line to tap: its word, what it is, and a few words more.
                val choices = WallpaperStatus.choices(home)
                val column = choices.map { it.word }.maxBy { it.length }
                choices.forEach { c ->
                    out(
                        c.word,
                        LogContext.of(
                            (if (c.run != null) LogContext.RUN else LogContext.COMMAND) to (c.run ?: c.fill.orEmpty()),
                            LogContext.DESC to c.title,
                            LogContext.NAME_COL to column,
                            LogContext.ARGS to c.note,
                        ),
                    )
                }
            }

            "theme" -> when {
                match.themeFromWallpaper -> error(WallpaperStatus.said(com.mtwabpin.kolahal.control.WallpaperMatch.Result.FROM_WALLPAPER, theme))
                match.isMatched(context) -> info(WallpaperStatus.said(com.mtwabpin.kolahal.control.WallpaperMatch.Result.ALREADY, theme))
                // It asks first: Android doesn't let an app read the wallpaper it replaces, so the old one is lost.
                args.getOrNull(1) != "--yes" -> {
                    info(WallpaperStatus.REPLACES)
                    info("Tap to replace it", LogContext.of(LogContext.RUN to "wallpaper theme --yes"))
                }

                else -> match.useTheme(context).let { result ->
                    val words = WallpaperStatus.said(result, theme)
                    if (WallpaperStatus.failed(result)) error(words) else info(words)
                }
            }

            "shader" -> {
                if (takesOne("wallpaper shader", args.drop(1))) return
                val name = args.getOrNull(1)?.lowercase() ?: return usage("wallpaper")
                val shaders = com.mtwabpin.kolahal.shader.Shaders
                val choice = com.mtwabpin.kolahal.shader.WallpaperChoice
                if (!shaders.exists(name)) return noShader(name)
                val meta = shaders.source(context, name)?.let(com.mtwabpin.kolahal.shader.ShaderMeta::parse)
                    ?: return error("Shader $name can't be read")
                (choice.problem(name, meta) ?: shaders.problem(context, name))?.let { return error(shaders.problemLine(name, it)) }
                choice.set(context, name)
                // Always Android's own preview, also when Kolahal's wallpaper is the phone's already: there the
                // person sees the shader and says where it goes, the home screen, the lock screen or both.
                // Changed without it, a wallpaper that is only on the lock screen would seem not to have been set.
                if (runCatching { startActivity(choice.preview(context)) }.isFailure) error("This phone has no live wallpaper preview")
            }

            "live" -> if (runCatching { startActivity(Intent(android.app.WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }.isFailure) {
                error(WallpaperStatus.NO_LIST)
            }

            com.mtwabpin.kolahal.commands.LabCommands.PICTURE if com.mtwabpin.kolahal.data.Lab.has(conf, com.mtwabpin.kolahal.data.Lab.Feature.PICTURE) -> {
                if (takesOne("wallpaper picture", args.drop(1))) return
                val name = args.getOrNull(1)?.lowercase() ?: return error("Usage: wallpaper picture <name>")
                val shaders = com.mtwabpin.kolahal.shader.Shaders
                if (!shaders.exists(name)) return noShader(name)
                val meta = shaders.source(context, name)?.let(com.mtwabpin.kolahal.shader.ShaderMeta::parse)
                    ?: return error("Shader $name can't be read")
                (com.mtwabpin.kolahal.shader.WallpaperChoice.problem(name, meta) ?: shaders.problem(context, name))
                    ?.let { return error(shaders.problemLine(name, it)) }
                if (com.mtwabpin.kolahal.shader.ShaderStill.needsTouch(meta)) return error("$name shows nothing without a touch, so its picture would be empty")
                com.mtwabpin.kolahal.terminal.PictureRequest.ask(name)
                ui.openScreen(Screen.PICTURE)
            }

            else -> usage("wallpaper")
        }
    }

    /**
     * `scramble [on|off]`: home shows its log scrambled, for a screen recording, or as it is again
     * ([com.mtwabpin.kolahal.data.HomeScramble]). Its line in the log is scrambled like the others.
     */
    fun scramble(args: List<String>) {
        val scramble = com.mtwabpin.kolahal.data.HomeScramble
        val line = scramble.get(context).run(args) ?: return usage("scramble")
        // While it is on, the line names the way off: that command is what Copy gives.
        val on = line == scramble.ON || line == scramble.ALREADY_ON
        if (line == scramble.NOT_KEPT) error(line)
        else info(line, if (on) LogContext.of(LogContext.COPY to scramble.COPY) else LogContext.EMPTY)
    }

    /**
     * `tty <name>`: one of the full-screen screens over home
     * ([com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens]), in either home style; the gui style
     * doesn't offer it ([com.mtwabpin.kolahal.commands.TtyCommands]). `tty` alone lists them, a tap
     * on one opens it, as `gui` does for its screens.
     */
    fun tty(args: List<String>) {
        val names = com.mtwabpin.kolahal.terminal.tty.screens.TtyScreens.names
        val shorts = com.mtwabpin.kolahal.commands.CommandCatalog.COMMANDS.associate { it.name to it.short }
        val name = screenName("tty", "TTY", names.map { it to shorts[it].orEmpty() }, args) ?: return
        if (!takesOne("tty", args)) ui.showTtyScreen(name)
    }

    /**
     * `gui <name>` opens one of [GuiScreens], in either home style. `gui` alone lists them, a tap on
     * one opens it.
     * - A screen only `gui` opens (`notes`, `todo`, `usage`) opens here, in its window of its own;
     *   `config` opens as a page of the pages' window.
     * - One with a plain word (`settings`, `scripts`, …) goes through [run] with that word alone, the
     *   same path as typing it. A word in [off] (commands.off) isn't offered and doesn't open.
     * - A screen's other name (`2fa` for `totp`) opens it as its name does.
     * - `gui shaders <name>` opens the Shaders tab with that shader's sheet ([com.mtwabpin.kolahal.terminal.ShaderSheetRequest]).
     * - `gui plugins <name>` opens the Plugins tab with that plugin's sheet ([com.mtwabpin.kolahal.terminal.PluginSheetRequest]).
     * - `gui todo <n>` opens the Todo window on that todo's page: `#12` is its id, a plain `2` its
     *   place in the list `todo` shows, as `todo done` takes them ([pickRef]). A todo that isn't
     *   there says so in the log, and nothing opens.
     * - A plugin's name that is no screen's opens its page
     *   ([GuiScreens.pagePlugins]): it runs with the words after its name, or with its `@page` line's.
     *   With no words, a page whose run ended while Kolahal wasn't in front shows as it is
     *   ([com.mtwabpin.kolahal.terminal.PluginPageRuns.open]). A built-in screen's name wins.
     * - A plugin with an `@page` line whose page is switched off ([com.mtwabpin.kolahal.data.Script.pageOn])
     *   runs as its typed command does, with the same words, and writes to the log.
     */
    fun gui(args: List<String>, off: Set<String>, run: (String) -> Unit) {
        val offered = GuiScreens.offered(off)
        val asked = args.firstOrNull()?.lowercase()
        // Another name opens its screen: one of the screen's (`2fa`), or one of its plain word's as a command (`scripts`).
        val other = if (asked == null) null else (offered.firstOrNull { asked in it.aka } ?: GuiScreens.plainWord(offered, asked))?.name
        val plugins = com.mtwabpin.kolahal.data.ScriptRepository.get(context).all()
        val pages = GuiScreens.pagePlugins(plugins, offered)
        if (other == null && asked != null && offered.none { it.name == asked }) {
            pages.firstOrNull { it.name.lowercase() == asked }?.let { script ->
                if (!script.enabled) return pluginOff(script.name)
                // With no words, the page that is ready shows, or the run takes the `@page` line's words.
                ui.openPluginPage(script.name, args.drop(1).joinToString(" "))
                return
            }
            // Its page switched off: it runs as a typed command does, so page.show gets false and it writes to the log.
            plugins.firstOrNull { s -> !s.pageOn && s.name.lowercase() == asked && ScriptMeta.page(s.code) != null }?.let { script ->
                if (!script.enabled) return pluginOff(script.name)
                val words = args.drop(1).ifEmpty { FormRuns.words(ScriptMeta.page(script.code).orEmpty()) }
                ScriptScheduler.runNow(context, script, words)
                return
            }
        }
        val screens = offered.map { it.name to it.what } + pages.map { it.name to GuiScreens.PAGE_WHAT }
        val name = screenName("gui", "GUI", screens, if (other != null) listOf(other) else args) ?: return
        val entry = offered.first { it.name == name }
        // Only these three take a word of their own, and one.
        val own = entry.name in setOf("shaders", "plugins", "todo")
        if (takesOne(if (own) "gui ${entry.name}" else "gui", if (own) args.drop(1) else args)) return
        // `gui shaders <name>`: the tab opens with that shader's sheet.
        if (entry.name == "shaders") args.getOrNull(1)?.lowercase()?.let { shader ->
            if (!com.mtwabpin.kolahal.shader.Shaders.exists(shader)) return noShader(shader)
            com.mtwabpin.kolahal.terminal.ShaderSheetRequest.ask(shader)
        }
        // `gui plugins <name>`: the tab opens with that plugin's sheet.
        if (entry.name == "plugins") args.getOrNull(1)?.lowercase()?.let { plugin ->
            val script = plugins.firstOrNull { it.name.lowercase() == plugin }
                ?: return error("No plugin named '$plugin'\n'plugin ls' lists them", LogContext.of(LogContext.COPY to "plugin ls"))
            com.mtwabpin.kolahal.terminal.PluginSheetRequest.ask(script.id)
        }
        // `gui todo <n>`: the window opens on that todo's page.
        if (entry.name == "todo") args.getOrNull(1)?.let { ref ->
            val todo = pickRef(ref, com.mtwabpin.kolahal.productivity.TodoStore.get(context).all()) { it.id }
                ?: return error("No todo '$ref'\n'todo' lists them with numbers", LogContext.of(LogContext.COPY to "todo"))
            return ui.openTodo(todo.id)
        }
        val window = entry.window
        val screen = entry.screen
        if (window != null) ui.openWindow(window) else if (screen != null) ui.openScreen(screen) else run(entry.name)
    }

    /**
     * The screen [args] names for the prefix [command] (`gui`, `tty`), from [screens] (each a name
     * and a few words on it), in lowercase. Without a name it lists them, a tap on one opens it; an
     * unknown name is an error that names them. Either way it returns null.
     */
    private fun screenName(command: String, kind: String, screens: List<Pair<String, String>>, args: List<String>): String? {
        val name = args.firstOrNull()?.lowercase() ?: run {
            for ((each, what) in screens) out(each, LogContext.of(LogContext.RUN to "$command $each", LogContext.DESC to what))
            return null
        }
        if (screens.none { it.first == name }) {
            error("No $kind screen called $name\nScreens: ${screens.joinToString(", ") { it.first }}")
            return null
        }
        return name
    }

    /** `fetch`: a summary of this phone and Kolahal ([Fetch]), aligned in the terminal font. */
    fun fetch() {
        val (device, rows) = Fetch.facts(context)
        val at = System.currentTimeMillis()
        logs.addAll(
            Fetch.layout(
                device,
                rows,
                Fetch.columns(context, ui.logWidthPx()),
                conf[Keys.USER_NAME]
            ).map {
                LogRepository.Pending(
                    LogKind.OUTPUT,
                    it,
                    null,
                    LogContext(LogContext.ALIGNED),
                    at
                )
            })
    }

    /**
     * - `backup` writes today's backup file to the backup folder. If no folder is set, it asks for one first.
     * - `backup every daily|weekly|off` sets automatic backups.
     * - `backup dir` picks the folder.
     * - `backup start-over` goes on without a database that was damaged. Only the line that says so names it
     *   ([com.mtwabpin.kolahal.data.DamagedDb.line]): there is nothing for it to do otherwise. With a safety copy, it asks first.
     * - `backup safety-copy` brings back Lab's Safety copy, after a look at what it has ([safetyCopy]). The same line names it.
     */
    fun backup(args: List<String>) {
        val auto = com.mtwabpin.kolahal.data.AutoBackup
        when (args.firstOrNull()?.lowercase()) {
            null, "now" -> if (auto.folder(context) == null) {
                info("Pick a folder for backups\nThe backup is written there")
                ui.askBackupFolder(thenBackUp = true)
            } else background("backup") {
                val backup = auto.backUp(context)
                val saved = listOfNotNull(
                    "Backed up: ${backup.name}",
                    "Folder: ${auto.folderName(context) ?: "the backup folder"}",
                    backup.missing,
                ).joinToString("\n")
                when (val every = conf[Keys.BACKUP_AUTO].takeIf { it != "off" }) {
                    null -> info(
                        "$saved\n'backup every daily' automates it",
                        LogContext.of(LogContext.COPY to "backup every daily"),
                    )

                    else -> info("$saved\nAutomatic: $every")
                }
            }

            "every", "auto" -> {
                val value = when (val v = args.getOrNull(1)?.lowercase()) {
                    "day" -> "daily"; "week" -> "weekly"; else -> v
                }
                if (value == null || value !in Keys.BACKUP_AUTO.choices) return error("Usage: backup every <daily|weekly|off>")
                conf.set(Keys.BACKUP_AUTO, value)
                if (value == "off") return info("Automatic backups off")
                info("Backing up $value to ${auto.folderName(context) ?: "a folder you pick"}\nKeeping the newest ${conf[Keys.BACKUP_KEEP]} (backup.keep)")
                if (auto.folder(context) == null) ui.askBackupFolder(thenBackUp = false)
            }

            "dir", "folder" -> ui.askBackupFolder(thenBackUp = false)
            "start-over" -> {
                val copy = if (args.getOrNull(1) == "--yes" || !DamagedDb.held(context, DamagedDb.MAIN)) null else SafetyCopy(context).newest()
                if (copy != null) {
                    info("There is a safety copy of ${copy.day}\nTap to see what it has", LogContext.of(LogContext.RUN to DamagedDb.SAFETY_COPY))
                    info("Tap to go on without it", LogContext.of(LogContext.RUN to "${DamagedDb.START_OVER} --yes"))
                } else if (DamagedDb.startOver(context)) {
                    info("Going on without the damaged database\nOld backups are deleted as usual again")
                } else info("No damaged database is set aside")
            }

            // A word of `backup` only with the feature on, or while there is a copy.
            "safety-copy" -> if (SafetyCopy.isOn(context) || SafetyCopy(context).all().isNotEmpty()) safetyCopy(args.getOrNull(1) == "--yes") else usage("backup")

            else -> usage("backup")
        }
    }

    /** Says what the newest safety copy has, and brings it back once that is [confirmed]. Only while a damaged database is set aside. */
    private fun safetyCopy(confirmed: Boolean) = background("safety copy") {
        val copies = SafetyCopy(context)
        val copy = copies.newest()
        when {
            copy == null -> info("There is no safety copy yet\nOne is made once a week, while the phone charges and is idle")
            !DamagedDb.held(context, DamagedDb.MAIN) -> info("The last safety copy is of ${copy.day}\nNo damaged database is set aside, so there is nothing to bring back")
            !confirmed -> {
                info(SafetyCopy.offer(copy.day, copies.contents(copy), feedsToo = DamagedDb.held(context, DamagedDb.FEEDS)))
                info("Tap to bring it back\nKolahal restarts after it", LogContext.of(LogContext.RUN to "${DamagedDb.SAFETY_COPY} --yes"))
            }

            else -> {
                val back = copies.bringBack(copy)
                SafetyCopy.settle(context)
                info(
                    listOfNotNull(
                        "The safety copy of ${copy.day} is back, restarting to load it",
                        if (back.left == 0L) null else "${back.left} of its rows didn't fit and were left out",
                        if (back.stale.isEmpty()) null
                        else "Modules changed after the copy: ${back.stale.joinToString()}\nUpdate these plugins, or import them again",
                    ).joinToString("\n")
                )
                com.mtwabpin.kolahal.LauncherApp.restart(context, afterMs = 2_000)
            }
        }
    }

    /**
     * - `restart` relaunches the launcher.
     * - `restart plugins` (or `restart scripts`) stops the :script process, for stuck plugins.
     */
    fun restart(args: List<String>) {
        when (args.firstOrNull()) {
            null, "launcher" -> {
                info("Restarting…")
                // After a plain start, the next one has everything again.
                com.mtwabpin.kolahal.PlainStart.leave(context)
                com.mtwabpin.kolahal.LauncherApp.restart(context, afterMs = 300)
            }

            "plugins", "plugin", "scripts", "script" -> {
                val am = context.getSystemService(android.app.ActivityManager::class.java)
                val scriptProcess = am.runningAppProcesses.orEmpty()
                    .firstOrNull { it.processName.endsWith(":script") }
                if (scriptProcess == null) {
                    info("Plugin process isn't running")
                } else {
                    android.os.Process.killProcess(scriptProcess.pid)
                    info("Plugin process stopped\nScheduled plugins will start it again")
                }
            }

            else -> usage("restart")
        }
    }

    /** The text form of the setup checklist (`setup text`). Tapping an unchecked line runs its fix. */
    fun setupText() {
        info(
            "Setup checklist\nTap an unchecked item to fix it\nRun 'setup text' again to check again",
            LogContext.of(LogContext.COPY to "setup text"),
        )
        SetupChecks.run(context).forEach { c ->
            val mark = when {
                c.ok -> "[x]"
                c.fix == null -> "[-]"
                else -> "[ ]"
            }
            out(
                "$mark ${c.title} — ${c.detail}",
                LogContext(
                    LogContext.ITEM + if (c.ok || c.fix == null) emptyMap() else mapOf(LogContext.RUN to c.fix)
                )
            )
        }
    }
}
