// REVIEWED: no
package com.mtwabpin.kolahal.terminal.commands

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.FontFiles
import com.mtwabpin.kolahal.data.HomeEntry
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.LogContext
import com.mtwabpin.kolahal.data.MaterialYou
import com.mtwabpin.kolahal.data.ScriptRepository
import com.mtwabpin.kolahal.data.WidgetsStart
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.ShaderSafety
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.ScreenSaver
import com.mtwabpin.kolahal.terminal.TerminalUi
import com.mtwabpin.kolahal.widgets.WidgetHost
import com.mtwabpin.kolahal.widgets.WidgetPages

/** The `config` / `set`, `theme` and `font` commands. Like the other command groups, they live outside [CommandProcessor]. */
class ConfigCommands(context: Context, private val ui: TerminalUi) : CommandGroup(context) {
    private val conf = Config.get(context)
    private val scripts = ScriptRepository.get(context)


    /** [raw] is the argument text before it is split into words. This keeps free-text values intact, for example a key bar with quotes. */
    fun config(args: List<String>, raw: String = "") {
        val sub = args.firstOrNull()
        when {
            sub == null || sub == "ls" || sub == "list" -> {
                // A gap above each group of keys (log.*, header.*, …), not above every key: a list this
                // long would get twice as long.
                var group: String? = null
                val tty = HomeStyles.ttyNow(conf)
                // A setting that does nothing in the home style (log.item-spacing in tty) isn't listed, nor
                // lab.on while Lab is off.
                Keys.ALL.filter { HomeStyles.applies(it, tty) && Lab.shows(it, conf) }.forEach { k ->
                    val marker = if (conf.isDefault(k)) "" else " *"
                    val first = k.key.substringBefore(".") != group
                    group = k.key.substringBefore(".")
                    out(
                        "${k.key} = ${shown(k)}$marker",
                        LogContext.of(
                            LogContext.COMMAND to "config set ${k.key} ",
                            LogContext.DESC to k.help
                        ) + if (first) LogContext.ITEM else emptyMap(),
                    )
                }
                info(
                    "Tap a line to edit it\n* = changed from default\n'config reset <key|all>' puts back the default",
                    LogContext.of(LogContext.COPY to "config reset"),
                )
            }

            sub == "get" -> withKeys(args.drop(1)) {
                out("${it.key} = ${shown(it)}")
                saverProblem(it)
            }
            sub == "reset" -> {
                if (args.size == 2 && args[1].equals("all", ignoreCase = true)) {
                    Keys.ALL.forEach(conf::reset)
                    info("All settings reset")
                } else withKeys(args.drop(1)) {
                    conf.reset(it)
                    info("${it.key} = ${conf.display(it)} (default)")
                }
            }

            sub == "set" -> setKey(args.getOrNull(1), args.drop(2).joinToString(" "), raw)
            Lab.setting(sub, conf) != null -> setKey(sub, args.drop(1).joinToString(" "), raw)
            else -> error("Usage: config <key> <value>\nOr: config ls, config get <key>, config reset <key|all>")
        }
    }

    /**
     * - `font` lists the fonts. Tap one to use it.
     * - `font <name>` sets the font.
     * - `font import` opens the file picker.
     * - `font sans <mode>` sets font.sans.
     */
    fun font(args: List<String>) {
        val sub = args.firstOrNull()?.lowercase()
        val hasCustom = FontFiles.customFile(context) != null
        when (sub) {
            null, "ls", "list" -> {
                val current = conf[Keys.FONT]
                FontFiles.names.forEach { name ->
                    if (name == FontFiles.CUSTOM && !hasCustom) return@forEach
                    val mark = if (name == current) "*" else " "
                    out(
                        "$mark ${name.padEnd(16)} ${FontFiles.label(name)}",
                        LogContext.of(LogContext.RUN to "font $name") + LogContext.ALIGNED
                    )
                }
                info("Tap a font to use it\n'font import' adds your own .ttf or .otf\n'config font.size <n>' sets its size")
                info("System font: ${conf[Keys.FONT_SANS]}\n'font sans prompt' uses it for the prompt\n'font sans all' uses it for everything")
            }

            "import" -> ui.requestFontImport()
            "sans" -> args.getOrNull(1)?.let { setKey(Keys.FONT_SANS.key, it, "") }
                ?: info("font.sans = ${conf.display(Keys.FONT_SANS)}\nUsage: font sans off|prompt|all")

            FontFiles.CUSTOM if !hasCustom ->
                fix("No custom font yet\nTap to import a .ttf or .otf", "font import")

            else -> if (!takesOne("font", args)) setKey(Keys.FONT.key, sub, "")
        }
    }

    private inline fun withKey(name: String?, action: (ConfigKey<*>) -> Unit) {
        val key = name?.let { Lab.setting(it, conf) }
        when {
            key != null -> action(key)
            name?.lowercase() in Keys.REMOVED -> name!!.lowercase()
                .let { error("$it was removed\n${Keys.REMOVED.getValue(it).replaceFirstChar(Char::uppercase)}") }

            else -> error("Unknown setting '${name.orEmpty()}'\n'config' shows the settings", LogContext.of(LogContext.COPY to "config"))
        }
    }

    /** [action] for each setting that [names] name; for none of them when one isn't there, which [withKey] says. */
    private inline fun withKeys(names: List<String>, action: (ConfigKey<*>) -> Unit) {
        if (names.isEmpty()) return withKey(null) {}
        val keys = ArrayList<ConfigKey<*>>()
        for (name in names) withKey(name) { keys += it }
        if (keys.size == names.size) for (key in keys.distinct()) action(key)
    }

    private fun setKey(name: String?, parsed: String, raw: String): Unit = withKey(name) { key ->
        // For text settings, take the value exactly as typed after the name, so quotes stay.
        val at =
            if (key is ConfigKey.Text && name != null) raw.indexOf(name, ignoreCase = true) else -1
        var value = if (at >= 0) raw.substring(at + name!!.length).trim() else parsed
        // `config set keybar.row2 ""` sets an empty text, for settings whose help allows one.
        if (key is ConfigKey.Text && (value == "\"\"" || value == "''")) value = ""
        else if (value.isBlank()) {
            error("${key.key} = ${conf.display(key)}  (${hint(key)})")
            return saverProblem(key)
        }
        // Only a plugin that is installed and draws a screen can be the screensaver.
        if (key == Keys.SCREEN_SAVER) noSaver(value.lowercase())?.let { problem ->
            return error(problem.text, problem.command?.let { LogContext.of(LogContext.COPY to it) } ?: LogContext.EMPTY)
        }
        // widgets.start takes a page's number or name, and stores the page's id, which stays with it.
        if (key == Keys.WIDGETS_START) {
            val pages = WidgetHost.get(context).pages.value
            value = WidgetsStart.typed(value, pages) ?: return error(
                "No widgets page '$value'\nType off, a page's number (1 to ${pages.size}) or its name",
            )
        }
        // Home can start on a widgets page only with the app selector on: there it is the way to open apps.
        if (key == Keys.WIDGETS_START && value != WidgetsStart.OFF && !conf[Keys.SELECTOR_RAIL]) {
            return error(
                "widgets.start needs the app selector\n'config set selector.rail on' turns it on",
                LogContext.of(LogContext.COPY to "config set selector.rail on"),
            )
        }
        // home.pages names pages there are: an id of none is refused, with the ids there are.
        if (key == Keys.HOME_PAGES) {
            val there = listOf(HomeEntry.Log.id) +
                    WidgetHost.get(context).pages.value.map { HomeOrder.idOf(it.location) } +
                    listOfNotNull(HomeEntry.Assistant.id.takeIf { BuildConfig.ASSISTANT }) +
                    // The Apps page, on or off, as the Assistant's in a build that has it.
                    listOf(HomeEntry.Apps.id)
            val ids = HomeOrder.parse(value)?.let(HomeOrder::listed)
            if (ids == null || ids.any { it !in there }) return error("Invalid value for ${key.key}: ${there.joinToString(", ")}")
        }
        if (conf.set(key, value)) {
            info("${key.key} = ${shown(key)}")
            saverProblem(key)
            // Android 9 to 11 has no wallpaper colors for material-you to take. Say what it shows instead.
            if (key == Keys.THEME && MaterialYou.isOne(conf[Keys.THEME]) && !MaterialYou.supported) info(
                MaterialYou.note(conf[Keys.THEME])
            )
            // A shader that was turned off because Kolahal stopped may be tried again, as with `shader on`.
            if (key == Keys.SCREEN_SHADER && conf[Keys.SCREEN_SHADER] != ShaderCatalog.OFF) {
                ShaderSafety.get(context).turnedOn()
                if (!Shaders.supported) info("${Shaders.NEEDS}\nNothing is drawn on this phone")
            }
        } else if (key == Keys.SCREEN_SHADER && ShaderCatalog.valid(value.trim().lowercase())) {
            value.trim().lowercase().let { noShader(it, " and use it", ShaderCommands.getAndUse(it)) }
        } else error("Invalid value for ${key.key}: ${hint(key)}")
    }

    /**
     * [key]'s value as `config` shows it, with a note where the home style sets it aside: a
     * screensaver the gui style doesn't run ([ScreenSaver.note]), or a setting that does nothing in
     * the tty style ([HomeStyles.GUI_ONLY]), or where this phone can't draw a page turn.
     */
    private fun shown(key: ConfigKey<*>): String {
        val tty = HomeStyles.ttyNow(conf)
        val note = when {
            key == Keys.SCREEN_SAVER -> ScreenSaver.note(conf[Keys.SCREEN_SAVER], tty)
            // The page's name or number, beside its id.
            key == Keys.WIDGETS_START -> WidgetHost.get(context).pages.value.let { pages ->
                WidgetsStart.index(conf[Keys.WIDGETS_START], pages)?.let { WidgetPages.title(pages, it) }
            }
            !HomeStyles.applies(key, tty) -> "does nothing in the TTY style"
            key == Keys.HOME_PAGE_TURN && conf[Keys.HOME_PAGE_TURN] in HomeStyles.SHADER_TURNS && !Shaders.supported ->
                "needs Android 13 or newer, so pages slide"
            else -> null
        }
        return conf.display(key) + (note?.let { " ($it)" } ?: "")
    }

    /** Why [name] can't be set as the screensaver: a plugin that isn't installed, or has no screen. Null for any other value. */
    private fun noSaver(name: String): ScreenSaver.Problem? {
        if (Keys.SCREEN_SAVER.parse(name) == null) return null
        val all = scripts.all()
        val plugin = all.firstOrNull { it.name == name }
        if (plugin?.parsed?.isScreen == true) return null
        // One that was Kolahal's own: the plugin it is now.
        val now = Keys.OLD_SAVERS[name].takeIf { plugin == null } ?: return ScreenSaver.problem(name, all, BuildConfig.VERSION_NAME)
        return if (all.any { it.name == now }) ScreenSaver.Problem("$name is a plugin now", "config set screen.saver $now", "uses it")
        else ScreenSaver.Problem("$name is a plugin now", "plugin get $now", "installs it")
    }

    /** Under the value of `screen.saver`: why its plugin shows nothing, if it is one that doesn't ([ScreenSaver.problemOrLastRun]). */
    private fun saverProblem(key: ConfigKey<*>) {
        if (key != Keys.SCREEN_SAVER) return
        val saver = ScreenSaver.inEffect(conf[Keys.SCREEN_SAVER], HomeStyles.ttyNow(conf))
        if (!ScreenSaver.isPlugin(saver)) return
        val problem = ScreenSaver.problemOrLastRun(saver, scripts.all(), BuildConfig.VERSION_NAME) ?: return
        info(problem.text, problem.command?.let { LogContext.of(LogContext.COPY to it) } ?: LogContext.EMPTY)
    }

    private fun hint(key: ConfigKey<*>) = when (key) {
        Keys.SCREEN_SAVER -> ScreenSaver.choices(HomeStyles.ttyNow(conf), scripts.all()).joinToString("|")
        is ConfigKey.Bool -> "on|off"
        is ConfigKey.Num -> "${key.range.first}..${key.range.last}"
        is ConfigKey.Choice -> HomeStyles.offered(key, HomeStyles.ttyNow(conf)).joinToString("|")
        is ConfigKey.Text -> key.help
    }
}
