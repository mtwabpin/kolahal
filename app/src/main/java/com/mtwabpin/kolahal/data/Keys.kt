// REVIEWED: no
package com.mtwabpin.kolahal.data

import com.mtwabpin.kolahal.assistant.ConversationStore
import com.mtwabpin.kolahal.assistant.Services
import com.mtwabpin.kolahal.shader.ShaderCatalog
import com.mtwabpin.kolahal.shader.Shaders


/**
 * A user-tunable setting, edited with `config set <key> <value>`.
 * [help] is its description, shown in Settings, in `config` and in the prompt's suggestions:
 * - A line break goes between its parts: what it does, what its values mean, when it doesn't apply.
 * - Every line but the last ends with a full stop, so it still reads well where a line break
 *   shows as a space (a suggestion cut to one line).
 */
sealed class ConfigKey<T>(val key: String, val default: T, val help: String) {
    abstract fun parse(raw: String): T?
    open fun format(value: T): String = value.toString()

    /** This key's value in [config], as the text it is stored as. */
    fun valueText(config: Config): String = format(config[this])

    class Bool(key: String, default: Boolean, help: String) :
        ConfigKey<Boolean>(key, default, help) {
        override fun parse(raw: String) = when (raw.lowercase()) {
            "on", "true", "yes", "1" -> true
            "off", "false", "no", "0" -> false
            else -> null
        }

        override fun format(value: Boolean) = if (value) "on" else "off"
    }

    class Num(key: String, default: Int, val range: IntRange, help: String) :
        ConfigKey<Int>(key, default, help) {
        override fun parse(raw: String) = raw.toIntOrNull()?.takeIf { it in range }
    }

    /**
     * One of [fixed], or one of [added]: values that come and go while the app runs (custom themes).
     * [notes] says what a value does, in a few words; the prompt's suggestions show it beside the value.
     * [also]: whether another text is a value too, though none of [choices], such as the name of a plugin that may not
     * be installed (yet).
     */
    class Choice(
        key: String, default: String, private val fixed: List<String>, help: String,
        private val added: () -> List<String> = { emptyList() },
        val notes: Map<String, String> = emptyMap(),
        private val also: (String) -> Boolean = { false },
    ) : ConfigKey<String>(key, default, help) {
        val choices: List<String> get() = fixed + added()
        override fun parse(raw: String) = raw.lowercase().takeIf { it in choices || also(it) }
    }

    /** Free text. [accept] turns what was typed into the value, or returns null when it can't be one. */
    class Text(
        key: String, default: String, help: String,
        private val accept: (String) -> String? = { it },
    ) : ConfigKey<String>(key, default, help) {
        override fun parse(raw: String) = accept(raw)
    }
}

object Keys {
    /** What the header can show. Each part is on one side at most ([HEADER_LEFT], [HEADER_RIGHT]). */
    val HEADER_PARTS = listOf(
        "time",
        "date",
        "battery",
        "alarm",
        "todo",
        "network",
        "unlocks",
        "profiles",
        "settings",
        "memory",
        "storage",
        "speed",
        "temperature",
    )
    val HEADER_SHOW = ConfigKey.Bool(
        "header.show",
        false,
        "Show the header, the line at the top of home: the time, the date, the battery and the header modules you chose.\nOff: only the pinned header shows, while music plays or a plugin is pinned. Open Settings with the settings command"
    )
    val HEADER_BELOW_BAR = ConfigKey.Bool(
        "header.below-bar",
        true,
        "With the status bar hidden (screen.hide-bars), put the header below the status bar's area, not beside the camera.\nWith the status bar shown, the header is always below it"
    )
    val HEADER_PADDING = ConfigKey.Num(
        "header.padding",
        6,
        0..24,
        "Space (dp) above and below the header's one line of text"
    )

    // The header's two sides. Each is a list of parts in the order they show; none leaves a side empty.
    val HEADER_LEFT = ConfigKey.Text(
        "header.left",
        "time,date",
        "The header modules on the left side, from the left.\n$HEADER_PARTS_HELP",
        ::headerParts
    )
    val HEADER_RIGHT = ConfigKey.Text(
        "header.right",
        "alarm,todo,battery",
        "The header modules on the right side, from the left.\n$HEADER_PARTS_HELP",
        ::headerParts
    )
    val HEADER_PINNED = ConfigKey.Bool(
        "header.pinned",
        true,
        "Show the pinned header, the line under the header with what's playing and the plugins you pinned, in turns.\nOff: it takes no room. The plugins stay pinned, and show again when it's on"
    )
    val HEADER_PINNED_SECONDS = ConfigKey.Num(
        "header.pinned-seconds",
        5,
        2..60,
        "How many seconds each item in the pinned header shows before the next one"
    )
    val HEADER_PINNED_DOTS = ConfigKey.Num(
        "header.pinned-dots",
        3,
        0..10,
        "Dots at the end of the pinned header show which item is on screen, for up to this many items. A tap on them shows the next one.\n0 turns them off"
    )

    // Each header module's own options (`header.<module>.<option>`). Settings shows them on the module's
    // page (Arrange the header, a tap on the module), not in its lists ([CONFIG_ONLY]). Their defaults are
    // what the header did before it had them.

    /**
     * What a tap on each header module runs ([HEADER_PARTS] to its `header.<module>.tap`): a command, as
     * if typed at the prompt; empty for what the module opens itself ([HEADER_TAP_DEFAULTS]).
     */
    val HEADER_TAPS: Map<String, ConfigKey.Text> = HEADER_PARTS.associateWith { module ->
        ConfigKey.Text(
            "header.$module.tap",
            "",
            "A command that a tap on the header's $module module runs, as if typed at the prompt.\nEmpty: its default, ${HEADER_TAP_DEFAULTS.getValue(module)}",
            ::headerTap,
        )
    }
    val HEADER_MEMORY_SHOWS = ConfigKey.Choice(
        "header.memory.shows",
        "percent",
        listOf("percent", "used", "free"),
        "What the header's memory module shows: the share in use (67%), the gigabytes in use of the total (5.1/7.6G), or the free ones (2.5G)",
        notes = mapOf("percent" to "The share in use: 67%", "used" to "In use of the total: 5.1/7.6G", "free" to "Free: 2.5G"),
    )
    val HEADER_MEMORY_WARN = ConfigKey.Choice(
        "header.memory.warn",
        "90",
        listOf("90", "80", "never"),
        "The memory module turns the warning color when more than this share is in use",
        notes = mapOf("90" to "Over 90% in use", "80" to "Over 80% in use", "never" to "No warning color"),
    )
    val HEADER_MEMORY_ERROR = ConfigKey.Choice(
        "header.memory.error",
        "low",
        listOf("low", "95", "never"),
        "The memory module turns the error color when Android says memory is low, or when more than 95% is in use",
        notes = mapOf("low" to "When Android says memory is low", "95" to "Over 95% in use", "never" to "No error color"),
    )
    val HEADER_MEMORY_LABEL = ConfigKey.Text(
        "header.memory.label",
        "mem",
        "The word before the memory module's figure in the TTY style (up to 8 characters, no spaces).\nEmpty: the figure alone",
        ::headerLabel,
    )
    val HEADER_STORAGE_SHOWS = ConfigKey.Choice(
        "header.storage.shows",
        "free",
        listOf("free", "used"),
        "What the header's storage module shows: the free space (41G) or the space in use (87G)",
        notes = mapOf("free" to "The free space: 41G", "used" to "The space in use: 87G"),
    )
    val HEADER_STORAGE_WARN = ConfigKey.Choice(
        "header.storage.warn",
        "10",
        listOf("10", "20", "never"),
        "The storage module turns the warning color when less than this share is free",
        notes = mapOf("10" to "Under 10% free", "20" to "Under 20% free", "never" to "No warning color"),
    )
    val HEADER_STORAGE_ERROR = ConfigKey.Choice(
        "header.storage.error",
        "5",
        listOf("5", "never"),
        "The storage module turns the error color when less than 5% is free",
        notes = mapOf("5" to "Under 5% free", "never" to "No error color"),
    )
    val HEADER_STORAGE_LABEL = ConfigKey.Text(
        "header.storage.label",
        "disk",
        "The word before the storage module's figure in the TTY style (up to 8 characters, no spaces).\nEmpty: the figure alone",
        ::headerLabel,
    )
    val HEADER_SPEED_SHOWS = ConfigKey.Choice(
        "header.speed.shows",
        "both",
        listOf("both", "down", "up"),
        "What the header's network speed module shows: the download and upload speeds, or one of them",
        notes = mapOf("both" to "Download and upload", "down" to "Download only", "up" to "Upload only"),
    )
    val HEADER_SPEED_OFFLINE = ConfigKey.Choice(
        "header.speed.offline",
        "dashes",
        listOf("dashes", "hide"),
        "What the network speed module shows while the phone is offline: dashes, or nothing, and it takes no room",
        notes = mapOf("dashes" to "Muted dashes", "hide" to "Nothing, and it takes no room"),
    )
    val HEADER_TEMPERATURE_UNIT = ConfigKey.Choice(
        "header.temperature.unit",
        "c",
        listOf("c", "f"),
        "The unit of the header's temperature module: degrees Celsius or Fahrenheit",
        notes = mapOf("c" to "Degrees Celsius", "f" to "Degrees Fahrenheit"),
    )
    val HEADER_TEMPERATURE_WARN = ConfigKey.Choice(
        "header.temperature.warn",
        "android",
        listOf("android", "40", "never"),
        "When the temperature module turns the warning color: at Android's heat warning (the error color when it is severe), over 40 °C (104 °F), or never.\nAndroid's heat warning needs Android 10 or newer",
        notes = mapOf("android" to "Android's heat warning, on Android 10 and newer", "40" to "Over 40 °C (104 °F)", "never" to "No warning color"),
    )
    val HEADER_TIME_SECONDS = ConfigKey.Bool(
        "header.time.seconds",
        false,
        "Show seconds in the header's time module.\nIt then changes each second while home is on screen"
    )

    /** The options on each header module's page, by module, after its tap ([HEADER_TAPS]). */
    val HEADER_MODULE_KEYS: Map<String, List<ConfigKey<*>>> = mapOf(
        "memory" to listOf(HEADER_MEMORY_SHOWS, HEADER_MEMORY_WARN, HEADER_MEMORY_ERROR, HEADER_MEMORY_LABEL),
        "storage" to listOf(HEADER_STORAGE_SHOWS, HEADER_STORAGE_WARN, HEADER_STORAGE_ERROR, HEADER_STORAGE_LABEL),
        "speed" to listOf(HEADER_SPEED_SHOWS, HEADER_SPEED_OFFLINE),
        "temperature" to listOf(HEADER_TEMPERATURE_UNIT, HEADER_TEMPERATURE_WARN),
        "time" to listOf(HEADER_TIME_SECONDS),
    )

    /** Every option of header module [module]: its own ([HEADER_MODULE_KEYS]), then its tap. */
    fun headerModuleKeys(module: String): List<ConfigKey<*>> =
        HEADER_MODULE_KEYS[module].orEmpty() + listOfNotNull(HEADER_TAPS[module])

    // The name in name@device: no @ of its own and no spaces, like usernames.
    val USER_NAME = ConfigKey.Text(
        "user.name", "kolahal",
        "Your name in name@device, in fetch (up to 32 characters, no spaces or @)",
    ) { raw ->
        raw.trim().takeIf { n -> n.length in 1..32 && n.none { it.isWhitespace() || it == '@' } }
    }
    val CLOCK_24H = ConfigKey.Bool("clock.24h", false, "Use 24-hour time in the header and log")
    val AGENDA_PLANS = ConfigKey.Bool(
        "agenda.todos",
        true,
        "Show reminders and todos with a due day in the agenda command and on the Agenda screen, among the calendar's events.\nAn Agenda widget has this choice in its own settings"
    )
    val KEYBAR = ConfigKey.Text(
        "keybar.row1", DEFAULT_KEYBAR,
        "Touch keys, comma separated: ESC TAB UP DOWN LEFT RIGHT HOME END BKSP ENTER SPACE KBD or literal text",
    )
    val KEYBAR2 = ConfigKey.Text(
        "keybar.row2",
        DEFAULT_KEYBAR2,
        "Second key bar row, in the same form as keybar.row1.\nEmpty by default"
    )
    val KEYBAR_SHOW = ConfigKey.Bool("keybar.show", false, "Show the touch key bar")
    val KEYBAR_AUTO = ConfigKey.Bool(
        "keybar.auto",
        true,
        "Show the key bar only while the on-screen keyboard is up for the prompt (off: always)"
    )
    val KEYBAR_HEIGHT = ConfigKey.Num(
        "keybar.height",
        40,
        20..64,
        "Key bar row height (dp).\nSmaller leaves more room for the log"
    )
    val PROMPT_HEIGHT_TYPING = ConfigKey.Num(
        "prompt.height",
        40,
        20..72,
        "Prompt line height (dp).\nIt never gets shorter than its text"
    )
    /** The ghost text (`Ghost`, in terminal). Only `config` has it. */
    val PROMPT_GHOST = ConfigKey.Bool(
        "prompt.ghost",
        true,
        "Show the rest of the best match, faint, after what you type.\nA swipe right on the prompt completes the line and runs it"
    )
    val PROMPT_BOTTOM_PADDING = ConfigKey.Num(
        "prompt.bottom-padding",
        0,
        0..48,
        "Space under the prompt (dp) while the keyboard is closed, for screens whose rounded corners cut the $"
    )

    /**
     * The themes that come with Kolahal. [CustomThemes] holds the ones people make.
     * A name added here can't be a saved theme's name any more: [CustomThemes.load] renames that theme.
     * The default ([THEME]) comes first.
     */
    val BUILT_IN_THEMES = listOf(
        "rose-pine",
        "green",
        "amber",
        "mono",
        "dracula",
        "solarized",
        "gruvbox",
        "gruvbox-material",
        "nord"
    ) + MaterialYou.VARIANTS
    val THEME = ConfigKey.Choice(
        "theme.name", "rose-pine", BUILT_IN_THEMES,
        "Color theme: a built-in one or one you made.\nEach has a dark and a light version, chosen by the phone's dark mode.\n" +
                "With ${MaterialYou.NAME}, the colors come from your wallpaper, on Android 12 and newer.\nWith ${MaterialYou.SOFT}, ${MaterialYou.TINTED} or ${MaterialYou.BLACK}, they're on a lighter, a tinted or a black background",
        added = { CustomThemes.names },
        notes = mapOf(
            MaterialYou.NAME to "Colors from your wallpaper, on Android 12 and newer",
            MaterialYou.SOFT to "Your wallpaper's colors on a lighter background",
            MaterialYou.TINTED to "Your wallpaper's colors on a tinted background",
            MaterialYou.BLACK to "Your wallpaper's colors on black",
        ),
    )
    val THEME_ALWAYS_DARK = ConfigKey.Bool(
        "theme.always-dark",
        false,
        "Always use the theme's dark version, even in light mode"
    )
    // Which of Android's own bars Kolahal hides. The name and the values say it: `screen.hide-bars both`.
    val SCREEN_HIDE_BARS = ConfigKey.Choice(
        "screen.hide-bars",
        "none",
        listOf("none", "status", "both"),
        "Which of Android's bars Kolahal hides: none, the status bar at the top (time, battery, notifications), or both that and the navigation bar at the bottom. A swipe from its edge shows a hidden bar for a moment",
        notes = mapOf(
            "none" to "The status bar and the navigation bar both show",
            "status" to "The top bar hides; swipe down from the top to see it",
            "both" to "Top and bottom bars hide; swipe from an edge to see them",
        ),
    )
    val SCREEN_SAVER = ConfigKey.Choice(
        "screen.saver",
        "off",
        listOf("off", "decode"),
        "Opens a screen over home after a while without a touch (screen.saver-after). Any touch or key closes it.\nDecode runs in both home styles, plugins with a full screen only in the TTY style.\nNever runs with the screen off, in battery saver or with Remove animations on",
        notes = mapOf(
            "off" to "No screensaver",
            "decode" to "The log's lines scramble and settle again",
        ),
        // A plugin, by its name: one that draws a screen (ScreenSaver.plugins). It may not be installed (yet), and what
        // sets one checks it. `top` is Kolahal's own screen, and no screensaver.
        also = { it != "top" && com.mtwabpin.kolahal.script.ScriptNames.NAME.matches(it) },
    )
    val SCREEN_SAVER_AFTER = ConfigKey.Num(
        "screen.saver-after",
        5,
        0..60,
        "Minutes without a touch on home before the screensaver (screen.saver) starts.\n0 is 30 seconds"
    )
    val FONT = ConfigKey.Choice(
        "font.family", "jetbrains-mono",
        listOf(
            "system",
            "jetbrains-mono",
            "fira-code",
            "ibm-plex-mono",
            "source-code-pro",
            "iosevka",
            "custom"
        ),
        "Terminal font (custom: a .ttf/.otf imported with 'font import')",
        notes = mapOf(
            "system" to "The phone's own font",
            "jetbrains-mono" to "JetBrains Mono, the default",
            "iosevka" to "Narrow, so more fits on a line",
            "custom" to "A .ttf or .otf you imported with font import",
        ),
    )
    val FONT_SANS = ConfigKey.Choice(
        "font.sans", "off", listOf("off", "prompt", "all"),
        "Use the system font instead of the terminal font: off, in the prompt only, or in all of the terminal.\nLists with aligned columns and the plugin editor stay monospace",
        notes = mapOf(
            "off" to "The terminal font everywhere",
            "prompt" to "The system font in the prompt only",
            "all" to "The system font in the log and the prompt, with columns in monospace",
        ),
    )
    val FONT_SIZE = ConfigKey.Num("font.size", 14, 10..24, "Terminal font size (sp)")
    val SUGGESTIONS =
        ConfigKey.Num("suggestions.max", 30, 0..30, "Max suggestions shown while typing")
    val AUTO_LAUNCH =
        ConfigKey.Bool("launch.single", true, "Launch automatically when only one app matches")
    val LAUNCH_INSTANT = ConfigKey.Choice(
        "launch.instant", "all", listOf("off", "apps", "all"),
        "Run without Enter once only one match is left: apps, or apps and commands.\nCalls, uninstall and other sensitive commands always need Enter",
        notes = mapOf(
            "off" to "Always wait for Enter",
            "apps" to "An app opens without Enter once it's the only match",
            "all" to "Apps and commands run without Enter once only one is left",
        ),
    )
    val LAUNCH_INSTANT_MIN =
        ConfigKey.Num("launch.instant-letters", 2, 1..6, "Letters to type before an instant launch")
    val LAUNCH_TOP = ConfigKey.Bool(
        "launch.top",
        true,
        "Enter launches the best match when it starts with what you typed"
    )
    val SUGGEST_ICONS = ConfigKey.Bool(
        "suggestions.icons",
        true,
        "Show app icons next to app suggestions, in the list and on chips, and on the apps the log lists"
    )
    val SUGGESTIONS_WRAP = ConfigKey.Bool(
        "suggestions.wrap",
        false,
        "Show a command's or setting's whole description in the suggestion list, over more lines.\nOff: one line, cut short"
    )
    val SUGGEST_IDLE =
        ConfigKey.Bool("suggestions.idle", false, "Show most-used apps when the prompt is empty")
    val SUGGESTIONS_AUTO = ConfigKey.Bool(
        "suggestions.auto",
        true,
        "Show suggestions only while typing (keyboard up or text in the prompt)"
    )
    val SUGGESTION_ROWS = ConfigKey.Num(
        "suggestions.rows",
        2,
        1..2,
        "Rows of suggestion chips while typing (suggestions.style chips)"
    )
    val SUGGESTIONS_STYLE = ConfigKey.Choice(
        "suggestions.style",
        "list",
        listOf("list", "chips"),
        "While typing: a list above the prompt (best match at the bottom, nearest the thumb) or a strip of chips",
        notes = mapOf(
            "list" to "A list above the prompt, the best match nearest your thumb",
            "chips" to "A strip of chips above the prompt",
        ),
    )
    val SELECTOR_RAIL = ConfigKey.Bool(
        "selector.rail",
        false,
        "Slide along the screen's edge to a letter, then onto the list to pick an app. Let go on one to launch it"
    )
    val SELECTOR_BROWSE = ConfigKey.Choice(
        "selector.browse",
        "apps",
        listOf("letters", "apps"),
        "What a slide along the edge moves through.\nWith letters, a letter at a time, with its apps beside your thumb.\nWith apps, the whole list, an app at a time when you slide slowly",
        notes = mapOf(
            "letters" to "A letter at a time, with its apps beside your thumb",
            "apps" to "The whole list, an app at a time when you slide slowly",
        ),
    )
    val SELECTOR_FILTER = ConfigKey.Bool(
        "selector.filter",
        false,
        "With letters: the list shows only the letter's apps, not the whole list scrolled to it"
    )
    val SELECTOR_SIDE = ConfigKey.Choice(
        "selector.side",
        "right",
        listOf("right", "left"),
        "The edge you slide on. The list of apps opens on the other side",
        notes = mapOf(
            "right" to "Slide on the right edge, with the list on the left",
            "left" to "Slide on the left edge, with the list on the right",
        ),
    )
    val SELECTOR_POSITION = ConfigKey.Choice(
        "selector.position",
        "bottom",
        listOf("bottom", "middle", "top"),
        "Position of the slide area on the edge: keep it away from the back gesture",
        notes = mapOf(
            "bottom" to "The slide area at the bottom of the edge",
            "middle" to "The slide area in the middle of the edge",
            "top" to "The slide area at the top of the edge",
        ),
    )
    val SELECTOR_HANDLE = ConfigKey.Bool(
        "selector.handle",
        true,
        "Show the slim A–Z handle on the edge.\nIt shows only while the letters along the edge are off.\nOff hides it, and the selector keeps working"
    )
    val SELECTOR_LETTERS = ConfigKey.Bool(
        "selector.letters",
        true,
        "Show the letters along the edge, so you can see where to touch"
    )
    val SELECTOR_HEIGHT = ConfigKey.Num(
        "selector.height",
        400,
        200..900,
        "Length (dp) of the part of the edge you slide on. Shorter means less thumb travel.\nThe list uses the whole height"
    )
    val SELECTOR_ICONS =
        ConfigKey.Bool("selector.icons", true, "Show each app's icon in the app selector's list")
    val SELECTOR_ROW_HEIGHT = ConfigKey.Num(
        "selector.row-height",
        50,
        32..64,
        "Height (dp) of each app in the app selector's list. Taller spaces the names out.\nIt grows with a large text size"
    )

    /**
     * The Apps page ([HomeEntry.Apps]): a page of home with every app, A–Z, right of the log unless `home.pages` puts it
     * elsewhere. In the GUI style only ([HomeOrder.appsPage]). Off by default.
     */
    val APPS_PAGE = ConfigKey.Bool(
        "apps.page",
        false,
        "A page of all your apps on home, right of the log: swipe left from the log to reach it. apps in Page order (home.pages) puts it elsewhere.\nThe phone's wallpaper shows through it as through the log (log.wallpaper). In the GUI style only"
    )

    /** How the Apps page ([APPS_PAGE]) shows the apps: rows under letters, icons under letters, or one grid of icons. */
    val APPS_LAYOUT = ConfigKey.Choice(
        "apps.layout",
        "list",
        listOf("list", "grid-letters", "grid"),
        "How the Apps page shows your apps",
        notes = mapOf(
            "list" to "A row for each app, under its first letter",
            "grid-letters" to "Icons in rows of four, under each letter",
            "grid" to "Icons in rows of four, A to Z, without letters",
        ),
    )
    val SELECTOR_SYSTEM_FONT = ConfigKey.Bool(
        "selector.system-font",
        true,
        "Use the system font in the app selector instead of the terminal font: its list, the letters on the edge and the one beside your thumb"
    )
    val SELECTOR_ACTIONS = ConfigKey.Choice(
        "selector.actions",
        "off",
        listOf("far-side", "off"),
        "How an app's actions open while you pick an app.\nWith far-side, lift on the far side of the list.\nWith off, only a long press in the open list opens them",
        notes = mapOf(
            "far-side" to "Lift on the far side of the list for an app's actions",
            "off" to "Actions only by long-press in the open list",
        ),
    )
    val SHOW_TIMESTAMPS = ConfigKey.Choice(
        "log.time",
        "groups",
        listOf("off", "commands", "groups"),
        "Right-aligned times on log lines.\nWith groups, a time shows on each group's first line and when the minute changes.\nWith commands, a time shows on each line you type",
        notes = mapOf(
            "off" to "No times",
            "commands" to "A time on each command you type",
            "groups" to "A time on each group's first line and when the minute changes",
        ),
    )
    val LOG_DIM = ConfigKey.Bool("log.dim", false, "Dim output older than the latest command")

    /**
     * Whether home shows the band above the prompt that asks to make Kolahal the home app while it
     * isn't ([com.mtwabpin.kolahal.ui.home.showsHomeBand]). Only `config` sets it, and on purpose it is
     * in no guide or page: the maintainer's choice (17 Dec 2026), "autosuggest like other stuff".
     */
    val HOME_ASK_DEFAULT = ConfigKey.Bool(
        "home.ask-default",
        true,
        "Show the band above the prompt that asks to make Kolahal the home app while it isn't",
    )

    /**
     * Only `config` sets it: TTY is opt-in, and never a switch in Settings (docs/tty-architecture.md,
     * the maintainer's decisions).
     */
    val HOME_STYLE = ConfigKey.Choice(
        "home.style",
        "gui",
        listOf("gui", "tty"),
        "How home is drawn: gui (text, chips and cards) or tty (a strict character grid, like a terminal)",
        notes = mapOf(
            "gui" to "Text, chips and cards, with pictures and sizes",
            "tty" to "A character grid, like a terminal: one font size, no pictures",
        ),
    )

    // How a few parts of home are drawn, one key each, in either home style: gui (the default: these
    // parts work better that way) or tty (on the character grid). Only `config` sets them: TTY stays a
    // config setting.
    val TTY_SUGGESTIONS = ConfigKey.Choice(
        "tty.suggestions",
        "gui",
        listOf("gui", "tty"),
        "How the prompt's suggestions are drawn: gui (with app icons) or tty (on the character grid, without icons)",
        notes = mapOf(
            "gui" to "With app icons",
            "tty" to "On the character grid, without icons",
        ),
    )
    val TTY_SELECTOR = ConfigKey.Choice(
        "tty.selector",
        "gui",
        listOf("gui", "tty"),
        "How the app selector on the edge is drawn: gui (with icons and magnified rows) or tty (on the character grid, without icons)",
        notes = mapOf(
            "gui" to "Icons, magnified rows and a letter bubble",
            "tty" to "On the character grid: one font size, no icons",
        ),
    )
    val TTY_KEYBAR = ConfigKey.Choice(
        "tty.keybar",
        "gui",
        listOf("gui", "tty"),
        "How the key bar is drawn: gui (with icons for the arrows and Enter) or tty (on the character grid, the keys as text)",
        notes = mapOf(
            "gui" to "With icons for the arrows and Enter",
            "tty" to "On the character grid, the keys as text",
        ),
    )
    val TTY_QUICK_ACTIONS = ConfigKey.Choice(
        "tty.quick-actions",
        "gui",
        listOf("gui", "tty"),
        "How the quick actions (\$) are shown: gui (a bottom sheet with icons) or tty (a box on the character grid, without icons)",
        notes = mapOf(
            "gui" to "A bottom sheet with icons",
            "tty" to "A box on the character grid, without icons",
        ),
    )
    val TTY_MENU = ConfigKey.Choice(
        "tty.menu",
        "gui",
        listOf("gui", "tty"),
        "How the long-press menu (on a line, an app or the pinned header) and the plugin secret box are shown.\nWith gui, a bottom sheet with icons. With tty, a box on the character grid, without icons",
        notes = mapOf(
            "gui" to "A bottom sheet with icons",
            "tty" to "A box on the character grid, without icons",
        ),
    )
    /** Over home in both styles and over the full-screen screens, drawn by the GPU on Android 13 and newer (ui/tty/TtyShader.kt). Any installed shader: they come and go ([Shaders.names]). The Shaders tab sets it. */
    val SCREEN_SHADER = ConfigKey.Choice(
        "screen.shader",
        ShaderCatalog.OFF,
        listOf(ShaderCatalog.OFF),
        "A shader over home and the full-screen screens, such as top.\nIt can be one from Get shaders, or your own .agsl file. The shader command lists those installed.\nNeeds Android 13 or newer",
        added = { Shaders.names },
        notes = mapOf(
            ShaderCatalog.OFF to "No shader",
        ),
    )
    /**
     * Whether a touch reaches shaders: on home, the full-screen screens and the live wallpaper. Off, each is drawn as
     * before the first touch, and a touch starts no frames for it (ui/tty/TtyShader.kt, ui/wallpaper/ShaderWallpaper.kt).
     * Settings → Shaders sets it.
     */
    val SHADER_TOUCH = ConfigKey.Bool(
        "screen.shader-touch",
        true,
        "Shaders react to touch, such as a ripple where you tap.\nOff: a touch changes nothing in a shader"
    )
    /**
     * The value of the parameter of this title in every shader that has it, on the surfaces with the newest lines and in the Shaders tab's
     * previews (shader/ShaderParams.kt). Not behind a widgets or plugin page, on a card, in the live wallpaper or in a picture.
     */
    val SHADER_FADE = ConfigKey.Num(
        "screen.shader-fade",
        100,
        0..100,
        "How much a shader's picture gives way low on the screen, where the newest lines are (%).\nIt applies on home and the full-screen screens, where the log is. At 0 the picture goes down to the bottom. Effects over the text, such as crt and paper, don't fade"
    )
    /**
     * The most frames a second a moving shader is drawn, wherever one is: `@fps` may ask for up to 120 (shader/ShaderClock.kt).
     * Settings → Shaders sets it. Its default is [com.mtwabpin.kolahal.shader.ShaderClock.MOST].
     */
    val SHADER_FPS = ConfigKey.Choice(
        "screen.shader-fps",
        "60",
        listOf("30", "60", "120"),
        "The most frames a second a moving shader is drawn at.\nA higher rate makes fast motion smoother and uses more battery. A shader with slow motion keeps its own lower rate",
        notes = mapOf(
            "30" to "Uses the least battery",
            "60" to "Smooth on most screens",
            "120" to "The smoothest, on a 120 Hz screen. Uses the most battery",
        ),
    )
    /**
     * A moving shader is drawn as one frame, and again only when something it shows changes, or when a
     * plugin asks (shader/ShaderStill.kt): on home, the full-screen screens, the widgets pages and the live wallpaper. Settings → Shaders sets it.
     */
    val SHADER_STILL = ConfigKey.Bool(
        "screen.shader-still",
        false,
        "Shaders don't animate, so they use less battery.\nA shader is drawn again only when something it shows changes, such as the theme or the time, or when a plugin asks. It doesn't react to touch"
    )
    /** A one-off shader that a notification's word plays is drawn over the app in front (shader/ShaderOverApps.kt). Only in a build that has it ([ALL]). Settings → Shaders sets it. */
    val SHADER_OVER_APPS = ConfigKey.Bool(
        "screen.shader-over-apps",
        false,
        "Play a one-off shader over the app in front when a notification has one of its words, if the shader is rated for other apps.\nNeeds Android's Display over other apps access, and Android 13 or newer"
    )
    val LOG_SPACING = ConfigKey.Num(
        "log.spacing",
        5,
        0..40,
        "Gap (dp) above each output group: a command and its output, or a background batch such as feeds or plugins.\nIn the TTY home style, any value but 0 is one empty line"
    )
    val LOG_ITEM_SPACING = ConfigKey.Num(
        "log.item-spacing",
        5,
        0..40,
        "Gap (dp) between the items of a list in one output group, such as stories, contacts or feed items. The color bar runs through it.\nOnly in the GUI home style. The TTY style has no gap there"
    )
    val LOG_GUTTER = ConfigKey.Bool(
        "log.gutter",
        true,
        "Thin color bar at the left of each log line: the accent color for commands, the plugin color for background output, red for errors"
    )
    val DATA_PLAN = ConfigKey.Num(
        "data.plan",
        0,
        0..2000,
        "Your mobile data plan for a month, in GB. `data month` shows how much is left, and the pace.\n0 means no plan"
    )
    val DATA_START_DAY = ConfigKey.Num(
        "data.start-day",
        1,
        1..28,
        "The day of the month your mobile data plan starts again, for `data month`"
    )

    // Daily limits: a figure of today at or over one shows in the warning color, from one and a half
    // times it in the error color (usage/UsageLimits). 0 is no limit. Settings → Header has them.
    val USAGE_SCREEN_TIME_LIMIT = ConfigKey.Num(
        "usage.screen-time-limit",
        0,
        0..1440,
        "Daily limit for screen time, in minutes: 180 is 3 hours. From the limit, today's screen time shows in the warning color, and from one and a half times it in the error color.\n0 turns it off"
    )
    val USAGE_UNLOCK_LIMIT = ConfigKey.Num(
        "usage.unlock-limit",
        0,
        0..500,
        "Daily limit for unlocks. From the limit, today's unlock count shows in the warning color, and from one and a half times it in the error color.\n0 turns it off"
    )
    val LOG_LINE_HEIGHT = ConfigKey.Num(
        "log.line-height",
        22,
        10..56,
        "Minimum height of a log line. A line is never shorter than its text.\n22 is 22 dp at the default text size, and it scales with the text size"
    )
    val LOG_WALLPAPER = ConfigKey.Num(
        "log.wallpaper",
        0,
        0..100,
        "How much of the phone's wallpaper shows behind the log (%).\n0 is none. Higher shows less of the theme's color. A scene shader hides it while it is on"
    )
    val LOG_TALLER_TAPS = ConfigKey.Bool(
        "log.taller-taps",
        false,
        "Make tappable lines slightly taller, so they're easier to hit.\nOff: every line is the same height.\nOnly in the GUI home style. On the TTY style's grid, every line is one row"
    )
    val LOG_TABLES = ConfigKey.Choice(
        "log.tables",
        "boxed",
        listOf("boxed", "plain"),
        "How tables in plugin lines look: boxed (on a shaded box, with lines between rows) or plain (columns only)",
        notes = mapOf(
            "boxed" to "On a shaded box, with lines between rows",
            "plain" to "Columns only",
        ),
    )
    val LOG_FOLD = ConfigKey.Num(
        "log.fold",
        8,
        0..60,
        "Fold a log line taller than this many lines of text. A tap shows the rest.\n0 turns folding off"
    )
    val CHIP_HEIGHT = ConfigKey.Num(
        "chips.height",
        44,
        20..64,
        "Height (dp) of suggestion chips, the suggestion list's rows and app chips in the log"
    )
    val LOG_KEEP_DAYS = ConfigKey.Num(
        "log.keep-days",
        60,
        1..365,
        "Delete log lines older than this many days.\nTyped commands are kept for ↑ history until 'clear all' or log.keep-lines deletes them. Starred lines are kept"
    )
    val LOG_KEEP_LINES = ConfigKey.Num(
        "log.keep-lines",
        5000,
        500..50_000,
        "Delete the oldest log lines past this many.\nTyped commands are counted separately, so ↑ history is kept.\nStarred lines are kept and not counted"
    )
    val LOG_FRESH = ConfigKey.Num(
        "log.fresh",
        10,
        0..240,
        "Home starts clean when you come back after this many minutes away. One tap shows the earlier lines again.\n0 turns it off"
    )
    val LOG_FRESH_ON_LOCK = ConfigKey.Bool(
        "log.fresh-on-lock",
        false,
        "Home also starts clean after the phone was locked, however short the time away. A screen that turned off without locking doesn't count"
    )
    /** What a swipe on a log line can do: terminal/LineSwipes has one action for each. */
    private val LINE_SWIPES = listOf("copy", "delete", "star", "fresh", "run", "none")
    private val LINE_SWIPE_NOTES = mapOf(
        "copy" to "Copies the line's text",
        "delete" to "Deletes the line, with Undo for a few seconds",
        "star" to "Stars the line, or removes its star",
        "fresh" to "Hides the lines above it, as fresh does",
        "run" to "Runs the line's command again",
        "none" to "The line stays still",
    )

    /** terminal/LineSwipes: what a swipe on a log line does, in the log and in a search's results. */
    val LOG_SWIPE_LEFT = ConfigKey.Choice(
        "log.swipe-left",
        "delete",
        LINE_SWIPES,
        "What a swipe left on a log line does: copy, delete, star, fresh (hide the lines above it), run (its command again) or none.\n" +
                "None: the line stays still, and the swipe turns home's page if there is one.\n" +
                "The defaults follow the page order: with the log first, copy and delete trade sides",
        notes = LINE_SWIPE_NOTES,
    )
    val LOG_SWIPE_RIGHT = ConfigKey.Choice(
        "log.swipe-right",
        "copy",
        LINE_SWIPES,
        "What a swipe right on a log line does: copy, delete, star, fresh (hide the lines above it), run (its command again) or none.\n" +
                "None: the line stays still, and the swipe turns home's page if there is one.\n" +
                "The defaults follow the page order: with the log first, copy and delete trade sides",
        notes = LINE_SWIPE_NOTES,
    )
    val LOG_TIPS = ConfigKey.Bool(
        "log.tips",
        true,
        "A tip a day in the log for your first two weeks: something you haven't used yet"
    )

    /** terminal/DismissOnDelete: a swipe dismisses once its Undo is gone, Delete line at once. Settings → Log shows it with notification access. */
    val NOTIFS_DISMISS_ON_DELETE = ConfigKey.Bool(
        "notifs.dismiss-on-delete",
        true,
        "Deleting a notification's line also dismisses the notification, once Undo is gone. Ongoing ones, such as music or a call, stay.\nOff: deleting a line only removes it from the log.\nClearing the log dismisses nothing. 'notifs clear' dismisses them all"
    )
    val FEEDS_LOG = ConfigKey.Bool("feeds.log", true, "Post new feed items in the log")
    val FEEDS_LOG_LINES = ConfigKey.Num(
        "feeds.log-lines",
        10,
        1..50,
        "New items per feed and refresh shown in the log.\nThe rest is one '+N more' line"
    )
    val FEEDS_READ_SHOWN = ConfigKey.Bool(
        "feeds.read-shown",
        false,
        "Items posted in the log count as read.\nOff: only opened or listed items do"
    )
    val FEEDS_BACKLOG_READ = ConfigKey.Bool(
        "feeds.backlog-read",
        false,
        "When you subscribe, the posts already in the feed count as read. Only newer ones are unread"
    )
    val FEEDS_WIFI = ConfigKey.Bool(
        "feeds.wifi",
        false,
        "Scheduled refreshes only on Wi-Fi (unmetered networks).\n'feed fetch' always runs"
    )

    // Read when home shows ([com.mtwabpin.kolahal.script.PluginUpdates]). It is under Settings → Plugins.
    val PLUGINS_AUTO_UPDATE = ConfigKey.Bool(
        "plugins.auto-update",
        true,
        "Shared plugins and shaders that you never edited update to new versions by themselves, once a day.\nThose from sources you added don't.\nOff: they update when you choose Update. Shaders that an imported backup names are still downloaded"
    )
    val SEARCH_ENGINE = ConfigKey.Choice(
        "search.engine", "duckduckgo",
        listOf("duckduckgo", "google", "bing", "brave", "startpage", "kagi", "custom"),
        "Web search engine for search / g",
        notes = mapOf(
            "custom" to "The address in search.url",
        ),
    )
    val SEARCH_URL = ConfigKey.Text(
        "search.url",
        "https://duckduckgo.com/?q=%s",
        "Custom search URL, used when search.engine = custom.\nIt needs %s where the query goes",
        ::searchUrl,
    )

    val TTS_VOICE = ConfigKey.Text(
        "tts.voice",
        "",
        "The voice the tts command and plugins' web cards speak with: a voice's name, or a language such as en-GB. The tts voices command lists them.\nEmpty: the voice Android's text to speech settings chose, or one for the phone's language.\nOnly voices that work offline are used"
    )
    val TTS_SPEED = ConfigKey.Choice(
        "tts.speed",
        "1",
        listOf("0.5", "0.75", "1", "1.25", "1.5", "1.75", "2"),
        "How fast the tts command and plugins' web cards speak. 1 is the normal speed"
    )

    // Settings → Commands sets it with a switch per command.
    val COMMANDS_OFF = ConfigKey.Text(
        "commands.off", "",
        "Built-in commands turned off, separated by commas. With none, all are on.\nA command that is off isn't suggested or listed in help. Its name opens the app it matches, as maps opens Maps.\nThe help, config and settings commands stay on",
        com.mtwabpin.kolahal.commands.CommandsOff::parse,
    )
    // Settings → Commands sets it with the switch of a command that is off until turned on (t).
    val COMMANDS_ON = ConfigKey.Text(
        "commands.on", "",
        "Built-in commands that are off until you turn them on, separated by commas. For now only t, which runs a command in Termux.\nA command also in commands.off stays off",
        com.mtwabpin.kolahal.commands.CommandsOff::parseOn,
    )
    val FOCUS_ON_HOME = ConfigKey.Bool(
        "keyboard.on-home",
        false,
        "Open the on-screen keyboard whenever the home screen is shown"
    )
    val BACKUP_AUTO = ConfigKey.Choice(
        "backup.auto",
        "off",
        listOf("off", "daily", "weekly"),
        "Write a backup file to a folder you pick, every day or every week",
        notes = mapOf(
            "off" to "No automatic backups",
            "daily" to "A backup file every day, in the folder you picked",
            "weekly" to "A backup file every week, in the folder you picked",
        ),
    )
    val BACKUP_KEEP = ConfigKey.Num(
        "backup.keep",
        7,
        1..60,
        "How many automatic backups to keep in the folder. Older ones are deleted"
    )
    val IME_SUGGESTIONS = ConfigKey.Bool(
        "keyboard.suggestions", false,
        "Keyboard suggestions in the prompt.\nOff: no autocorrect, because the prompt is then a password-type field. Some keyboards type only Latin letters there, and some have no voice typing.\nWith a screen reader on, it is a text field either way",
    )

    val WIDGETS_SHOW = ConfigKey.Bool(
        "widgets.show",
        true,
        "Show the widgets pages beside the terminal: swipe sideways on the home screen to reach them, a page at a time.\nPage order (home.pages) sets where they are",
    )
    val WIDGETS_PAGE_NAME = ConfigKey.Bool(
        "widgets.page-name",
        true,
        "Show the page's name in the strip at the top of a widgets page.\nOff shows only the page dots",
    )
    val HOME_PAGES = ConfigKey.Text(
        "home.pages",
        "",
        "The order of home's pages from the left: log, widgets (page 1), widgets:2 and on (later pages), assistant and apps, separated by commas.\nEmpty: the Assistant, the widgets pages from the last to page 1, then the log, with the Apps page right of it when it is on.\nA page left out goes where that order puts it",
        HomeOrder::parse,
    )
    val HOME_PAGE_TURN = ConfigKey.Choice(
        "home.page-turn",
        "slide",
        listOf(
            "slide", "fade", "cover", "reveal", "depth", "zoom", "cube", "room", "book", "flip", "carousel", "accordion",
            "curl", "dissolve", "ripple", "characters",
        ),
        "How home's pages turn when you swipe sideways. The swipe itself stays the same.\nCurl, dissolve, ripple and characters need Android 13 or newer. Pages slide on an older one.\nPages also slide with Android's Remove animations on, and with a screen reader",
        notes = mapOf(
            "slide" to "The pages move side by side",
            "fade" to "One page fades out, the other fades in",
            "cover" to "The next page slides over the one that stays",
            "reveal" to "The page slides away from the one under it",
            "depth" to "The page sinks back and fades as the next slides in",
            "zoom" to "Both pages step back, pass, and come forward",
            "cube" to "The pages are the sides of a cube that turns",
            "room" to "The same cube, seen from the inside",
            "book" to "The page turns on its left edge",
            "flip" to "A card turns over, with the next page on its back",
            "carousel" to "The pages are on a ring that turns",
            "accordion" to "One page is squeezed while the other opens",
            "curl" to "The page rolls up like paper",
            "dissolve" to "The page goes grain by grain",
            "ripple" to "The next page spreads from your finger, like a ring in water",
            "characters" to "The page turns over in small cells, with a character in each",
        ),
    )
    val WIDGETS_START = ConfigKey.Text(
        "widgets.start",
        WidgetsStart.OFF,
        "The widgets page home opens on, by its number or name: config widgets.start 2. Home and Back return to it.\nOff: home opens on the log. If that page is removed, page 1.\nNeeds the app selector (selector.rail)",
        WidgetsStart::parse,
    )

    /**
     * Whether home starts on a widgets page: widgets.start names one ([WidgetsStart]), with the widgets
     * pages on, and the app selector on. Without the selector, that page would have no way to open an
     * app, so home starts on the log; widgets.start keeps its value for when the selector is back.
     */
    fun widgetsFirst(c: Config): Boolean =
        c[WIDGETS_START] != WidgetsStart.OFF && c[WIDGETS_SHOW] && c[SELECTOR_RAIL]

    val WIDGETS_WALLPAPER = ConfigKey.Num(
        "widgets.wallpaper",
        0,
        0..100,
        "How much of the phone's wallpaper shows behind the widgets page (%).\n0 is none. Higher shows less of the theme's color"
    )
    val WIDGET_CORNERS = ConfigKey.Choice(
        "widgets.corners",
        "own",
        listOf("own", "square", "slight", "rounded", "very"),
        "How round the corners of Kolahal's widgets are.\nA card drawn as a shape in the Shape look keeps its shape",
        notes = mapOf(
            "own" to "As each widget has them: 24 dp on a 1×1, 28 dp on a larger one",
            "square" to "No rounding",
            "slight" to "8 dp",
            "rounded" to "16 dp",
            "very" to "40 dp",
        ),
    )

    /**
     * Lab: features that aren't finished ([Lab]). Off until Settings → About → Version is tapped 8 times, or until
     * `config set lab.on on` is typed in full. While it is off, `config`, completion and Settings leave it out
     * ([Lab.shows]).
     */
    val LAB_ON = ConfigKey.Bool(
        "lab.on",
        false,
        "Lab: unfinished features that may change or go, in Settings → Lab.\nOff: they're hidden, and tapping Version in Settings → About 8 times turns Lab on again"
    )

    // The Assistant (assistant/, ui/assistant): only in a build that has it (BuildConfig.ASSISTANT, [ALL]).
    // Getters, not fields: the keys live in [AssistantConfig], built only when something reads them, so
    // a build without the Assistant names nothing of it here and R8 leaves it all out.
    val ASSISTANT_PAGE: ConfigKey.Bool get() = AssistantConfig.PAGE
    val ASSISTANT_SERVICE: ConfigKey.Choice get() = AssistantConfig.SERVICE
    val ASSISTANT_MODEL: ConfigKey.Text get() = AssistantConfig.MODEL
    val ASSISTANT_RICH: ConfigKey.Bool get() = AssistantConfig.RICH
    val ASSISTANT_INSTRUCTIONS: ConfigKey.Text get() = AssistantConfig.INSTRUCTIONS
    val ASSISTANT_HISTORY: ConfigKey.Bool get() = AssistantConfig.HISTORY

    val GESTURE_DOUBLE_TAP = ConfigKey.Text(
        "gesture.double-tap",
        if (com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE) "lock" else "none",
        "Double-tap empty log space: $GESTURE_ACTIONS, quick (quick actions) or none"
    )
    val GESTURE_PROMPT_DOUBLE_TAP = ConfigKey.Text(
        "gesture.prompt-double-tap",
        "none",
        "Double-tap the empty prompt: $GESTURE_ACTIONS, quick or none"
    )
    val GESTURE_PROMPT_LONG_PRESS = ConfigKey.Text(
        "gesture.prompt-long-press",
        "none",
        "Long-press the empty prompt: $GESTURE_ACTIONS, quick or none.\nWith none, a long-press there shows Android's Paste button"
    )
    val GESTURE_SWIPE_DOWN = ConfigKey.Text(
        "gesture.swipe-down",
        "shade",
        "Swipe down on the header, the prompt or an empty log: $GESTURE_ACTIONS, quick or none"
    )
    val GESTURE_SWIPE_UP = ConfigKey.Text(
        "gesture.swipe-up",
        "none",
        "Swipe up on the prompt: $GESTURE_ACTIONS, quick or none.\nIt's none by default, because a swipe up is easy to make by accident. The apps command opens the app grid"
    )

    /** The settings that hold a command of yours: the gestures' and the header taps'. */
    val YOUR_COMMANDS: List<ConfigKey.Text> = listOf(
        GESTURE_DOUBLE_TAP,
        GESTURE_PROMPT_DOUBLE_TAP,
        GESTURE_PROMPT_LONG_PRESS,
        GESTURE_SWIPE_DOWN,
        GESTURE_SWIPE_UP,
    ) + HEADER_TAPS.values

    val ALL: List<ConfigKey<*>> = listOf(
        HEADER_SHOW,
        HEADER_BELOW_BAR,
        HEADER_PADDING,
        HEADER_LEFT,
        HEADER_RIGHT,
        HEADER_PINNED,
        HEADER_PINNED_SECONDS,
        HEADER_PINNED_DOTS,
        USER_NAME,
        CLOCK_24H,
        AGENDA_PLANS,
        KEYBAR_SHOW,
        KEYBAR_AUTO,
        KEYBAR_HEIGHT,
        PROMPT_HEIGHT_TYPING,
        PROMPT_BOTTOM_PADDING,
        PROMPT_GHOST,
        KEYBAR,
        KEYBAR2,
        THEME,
        THEME_ALWAYS_DARK,
        SCREEN_HIDE_BARS,
        SCREEN_SAVER,
        SCREEN_SAVER_AFTER,
        FONT,
        FONT_SANS,
        FONT_SIZE,
        SUGGESTIONS,
        SUGGEST_IDLE,
        SUGGEST_ICONS,
        SUGGESTIONS_WRAP,
        SUGGESTIONS_AUTO,
        SUGGESTION_ROWS,
        SUGGESTIONS_STYLE,
        SELECTOR_RAIL,
        SELECTOR_BROWSE,
        SELECTOR_FILTER,
        SELECTOR_SIDE,
        SELECTOR_POSITION,
        SELECTOR_HANDLE,
        SELECTOR_LETTERS,
        SELECTOR_HEIGHT,
        SELECTOR_ACTIONS,
        SELECTOR_ICONS,
        SELECTOR_ROW_HEIGHT,
        SELECTOR_SYSTEM_FONT,
        APPS_PAGE,
        APPS_LAYOUT,
        AUTO_LAUNCH,
        LAUNCH_TOP,
        LAUNCH_INSTANT,
        LAUNCH_INSTANT_MIN,
        SHOW_TIMESTAMPS,
        LOG_DIM,
        HOME_STYLE,
        HOME_ASK_DEFAULT,
        SCREEN_SHADER,
        SHADER_FADE,
        SHADER_TOUCH,
        SHADER_FPS,
        SHADER_STILL,
        // A build without drawing over other apps (BuildConfig.SHADER_OVER_APPS) has no setting for it.
        *listOfNotNull(SHADER_OVER_APPS.takeIf { com.mtwabpin.kolahal.BuildConfig.SHADER_OVER_APPS }).toTypedArray(),
        LOG_SPACING,
        LOG_ITEM_SPACING,
        LOG_GUTTER,
        LOG_LINE_HEIGHT,
        DATA_PLAN,
        DATA_START_DAY,
        USAGE_SCREEN_TIME_LIMIT,
        USAGE_UNLOCK_LIMIT,
        LOG_TALLER_TAPS,
        LOG_TABLES,
        LOG_FOLD,
        LOG_WALLPAPER,
        CHIP_HEIGHT,
        LOG_KEEP_DAYS,
        LOG_KEEP_LINES,
        LOG_FRESH,
        LOG_FRESH_ON_LOCK,
        LOG_SWIPE_LEFT,
        LOG_SWIPE_RIGHT,
        LOG_TIPS,
        NOTIFS_DISMISS_ON_DELETE,
        SEARCH_ENGINE,
        SEARCH_URL,
        COMMANDS_OFF,
        COMMANDS_ON,
        FOCUS_ON_HOME,
        IME_SUGGESTIONS,
        BACKUP_AUTO,
        BACKUP_KEEP,
        GESTURE_DOUBLE_TAP,
        GESTURE_PROMPT_DOUBLE_TAP,
        GESTURE_PROMPT_LONG_PRESS,
        GESTURE_SWIPE_DOWN,
        GESTURE_SWIPE_UP,
        FEEDS_LOG,
        FEEDS_LOG_LINES,
        FEEDS_READ_SHOWN,
        FEEDS_BACKLOG_READ,
        FEEDS_WIFI,
        PLUGINS_AUTO_UPDATE,
        WIDGETS_SHOW,
        WIDGETS_PAGE_NAME,
        HOME_PAGES,
        HOME_PAGE_TURN,
        WIDGETS_START,
        WIDGETS_WALLPAPER,
        WIDGET_CORNERS,
        LAB_ON,
        *Lab.SWITCHES.map { it.key }.toTypedArray(),
        *(if (com.mtwabpin.kolahal.BuildConfig.ASSISTANT) AssistantConfig.all() else emptyArray()),
        // Last, so they never take the place of another setting when the prompt suggests settings by what
        // they do (Completer): these change only how a part of home is drawn.
        TTY_SUGGESTIONS,
        TTY_SELECTOR,
        TTY_KEYBAR,
        TTY_QUICK_ACTIONS,
        TTY_MENU,
        // The header modules' own options, after them for the same reason: each is for one module.
        *HEADER_MODULE_KEYS.values.flatten().toTypedArray(),
        *HEADER_TAPS.values.toTypedArray(),
        TTS_VOICE,
        TTS_SPEED,
    )

    /**
     * Settings that the pages of the Settings screen leave out. Only `config` changes them, or a screen
     * of their own (the header's sides: Settings → Header → Arrange the header; a header module's options: its page, a tap on it there; the order of home's pages:
     * Settings → Widgets → Page order; the shader: the Shaders tab).
     */
    val CONFIG_ONLY: Set<ConfigKey<*>> = setOf(
        TTS_VOICE,
        TTS_SPEED,
        LOG_KEEP_LINES,
        LOG_LINE_HEIGHT,
        NOTIFS_DISMISS_ON_DELETE,
        LOG_TABLES,
        DATA_PLAN,
        DATA_START_DAY,
        SELECTOR_ACTIONS,
        BACKUP_KEEP,
        HEADER_PADDING,
        HEADER_PINNED_SECONDS,
        HEADER_PINNED_DOTS,
        HEADER_LEFT,
        HEADER_RIGHT,
        HOME_PAGES,
        // How home's pages turn: only `config` and the Config page change it.
        HOME_PAGE_TURN,
        // The Apps page: only `config` and the Config page (`gui config`) turn it on and choose its look.
        APPS_PAGE,
        APPS_LAYOUT,
        WIDGETS_PAGE_NAME,
        // On the Agenda screen (`gui agenda`), in its menu.
        AGENDA_PLANS,
        // Each header module's own options are on its page: Arrange the header, a tap on the module.
        *HEADER_MODULE_KEYS.values.flatten().toTypedArray(),
        *HEADER_TAPS.values.toTypedArray(),
        PROMPT_GHOST,
        COMMANDS_OFF,
        COMMANDS_ON,
        HOME_STYLE,
        HOME_ASK_DEFAULT,
        TTY_SUGGESTIONS,
        TTY_SELECTOR,
        TTY_KEYBAR,
        TTY_QUICK_ACTIONS,
        TTY_MENU,
        SCREEN_SHADER,
    )

    /** A setting by name. */
    fun byName(name: String): ConfigKey<*>? {
        val n = name.lowercase()
        return ALL.firstOrNull { it.key == n }
    }

    /**
     * Settings that were removed, with where their job went (what `config` says when given one).
     * Saved values are dropped ([migrate]). Backups that still have them import without them.
     */
    val REMOVED: Map<String, String> = mapOf(
        // 0.5.38: every plugin's page opens unless its own Page switch is off.
        "lab.plugin-pages" to "plugin pages are always on: switch one plugin's page off with plugin page <name> off, or Page on its sheet",
        // 1.17.1: the plugin editor has all of a plugin's files.
        "lab.plugin-files" to "plugins can always have several files: the button at the end of the plugin editor's symbol bar is for them",
        // 1.19.0: `help learn` is a use of `help`.
        "lab.learn" to "help learn is always there: it shows one command at a time, with a line to try",
        // 1.19.0: a setting of its own, taken out in 1.25.0.
        "lab.save-line" to "the rows that saved a typed line are gone. Start the line with remind, todo add, note or search instead: note buy milk",
        // 1.19.0: `mute` and `unmute` are commands.
        "lab.mute-for" to "mute and unmute are always there: mute whatsapp 1h",
        // 1.19.0: the settings for all feeds are on a page of Settings, not under the subscriptions.
        "lab.feeds-page" to "the feeds settings are always on Settings → Feeds, which the gear on the Feeds tab opens too",
        // 1.19.0: apps' shortcuts are among the suggestions.
        "lab.app-shortcuts" to "the suggestions always have apps' shortcuts, when Kolahal is the default home app",
        // 1.19.0: `undo` was tried in Lab and taken out.
        "lab.undo" to "the undo command is gone. config reset <key> puts a setting back to its default",
        // 1.19.0: `open -` was tried in Lab and taken out.
        "lab.open-last" to "the open - command is gone. open <app> opens an app by its name",
        // 1.19.0: starter sets were tried in Lab and taken out.
        "lab.starter-sets" to "starter sets are gone. plugin get <name> installs a plugin, shader get <name> a shader",
        // 1.19.0: `reply` was tried in Lab and taken out.
        "lab.reply" to "the reply command is gone. Tap a notification's line in the log to open it and answer there",
        // 1.19.0: these are always on.
        "lab.remind-line" to "Remind me… is always there: tap and hold a notification, a feed item, a link or a result in the log",
        "lab.log-search" to "a search of the log always takes a day or a kind: /parcel @yesterday, or a tap on a chip over the prompt",
        "lab.safety-copy" to "Kolahal always copies its database once a week, for when it is damaged. backup safety-copy says of which day the last one is",
        "lab.find-saved" to "the suggestions always have your todos, notes and contacts with the word you type",
        "lab.new-lines" to "the chips that named the apps with new lines are gone. log only <name> shows the lines of one app, feed or plugin",
        "lab.answers" to "5 km in mi, 20% off 80 and days until 14 march are always answered without a command, when no app or command has that name",
        "lab.agenda" to "the agenda always has your reminders, and your todos with a due day. config set agenda.todos off leaves the calendar's events alone",
        "lab.pick-lines" to "several lines can always be selected: tap and hold a line, then Select lines",
        // 1.21.0: always on too.
        "lab.log-days" to "a tap on the line that names a day in the log, such as Yesterday, always opens a calendar to go to another day",
        // 1.25.0: the quick menu was tried in Lab and taken out.
        "lab.quick-menu" to "the quick menu is gone. Tap $ at the start of the prompt for the quick actions",
        // 1.25.0: new lines by app was off by default and hardly useful.
        "log.source-chips" to "the chips that named the apps with new lines are gone. log only <name> shows the lines of one app, feed or plugin",
        // 1.25.0: saving a typed line was off by default and hardly useful.
        "suggestions.save-line" to "the rows that saved a typed line are gone. Start the line with remind, todo add, note or search instead: note buy milk",
        // 1.25.0: the header has no clock setting of its own.
        "header.time.hours" to "clock.24h sets 12- or 24-hour time for the header and the log",
        // 1.25.0: fixed at what their defaults were.
        "selector.aim" to "a slow slide along the app selector's edge always moves one app for every 10 dp",
        "selector.aim-speed" to "slides along the app selector's edge slower than 100 dp a second always move one app at a time",
        "header.pinned-bar-above" to "the space above the pinned header's progress bar is always 5 dp",
        "header.pinned-bar-below" to "the space below the pinned header's progress bar is always 5 dp",
    )

    /** `widgets.start` was a switch until 0.5.34: on opened home on page 1, off on the log. */
    private val OLD_START = mapOf("on" to "widgets", "true" to "widgets", "yes" to "widgets", "1" to "widgets", "off" to "off", "false" to "off", "no" to "off", "0" to "off")

    /** The screensavers that were Kolahal's own before 1.25.0, and the shared plugin that each is now. */
    val OLD_SAVERS: Map<String, String> = mapOf("matrix" to "tty-matrix", "clock" to "tty-clock", "pipes" to "tty-pipes")

    /**
     * Beside the settings in their file, once one of [OLD_SAVERS] was set as the name of a plugin of yours ([Config.set]):
     * [migrate] then leaves it as it is.
     */
    const val SAVER_IS_PLUGIN = "screen.saver-is-plugin"

    /**
     * Saved settings ([saved]: name to raw value) as today's version reads them.
     * - Settings that were removed ([REMOVED]) are left out.
     * - `widgets.start` on or off, from when it was a switch, is page 1 (`widgets`) or `off`.
     * - `commands.off` keeps the commands there are ([com.mtwabpin.kolahal.commands.CommandsOff.known]).
     * - `screen.saver` on a screen that is a plugin now has that plugin's name ([OLD_SAVERS]), so it runs again once the
     *   plugin is installed. Not with [saversArePlugins]: the name is a plugin's of yours then.
     */
    fun migrate(saved: Map<String, String>, saversArePlugins: Boolean = SAVER_IS_PLUGIN in saved): Map<String, String> =
        saved.filterKeys { it !in REMOVED }.mapValues { (name, value) ->
            when (name) {
                WIDGETS_START.key -> OLD_START[value.lowercase()] ?: value
                COMMANDS_OFF.key -> com.mtwabpin.kolahal.commands.CommandsOff.known(value)
                SCREEN_SAVER.key -> if (saversArePlugins) value else OLD_SAVERS[value.lowercase()] ?: value
                else -> value
            }
        }
}

private const val HEADER_PARTS_HELP =
    "Any of time, date, battery, alarm (the next one), todo (open todos), network, unlocks (today's count), profiles (work and private), settings (a button), memory (in use), storage (free), speed (download and upload) and temperature (the battery's), separated by commas.\nA header module shows on one side at most.\nFor an empty side, write none"

/** The parts in [raw] (separated by commas, spaces or both) as a header side's value. Returns none for an empty side, or null for an unknown or repeated part. */
internal fun headerParts(raw: String): String? {
    val parts = raw.lowercase().split(',', ' ').map { it.trim() }.filter { it.isNotEmpty() }
    if (parts == listOf("none") || parts.isEmpty()) return "none"
    if (parts.any { it !in Keys.HEADER_PARTS } || parts.distinct().size != parts.size) return null
    return parts.joinToString(",")
}

/** What an address starts with when it names its scheme: "https:", "geo:". A port after a host ("localhost:8080/") is none. */
private val SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:(?!\\d+/)")

/**
 * [raw] as the address a search opens ([Keys.SEARCH_URL]), or null when it has no `%s` for the query: every search would
 * then go somewhere else than the user set, without a word. One typed without `https://` gets it, as `url` does.
 */
internal fun searchUrl(raw: String): String? {
    val text = raw.trim()
    return if ("%s" !in text) null else if (SCHEME.containsMatchIn(text)) text else "https://$text"
}

/** A header side's parts, read from its value ([Keys.HEADER_LEFT], [Keys.HEADER_RIGHT]). */
internal fun headerSide(value: String): List<String> =
    value.split(',').filter { it in Keys.HEADER_PARTS }

/**
 * What a tap on each header module does while its `header.<module>.tap` is empty, in the words its page
 * shows ("Default: clock").
 */
internal val HEADER_TAP_DEFAULTS: Map<String, String> = mapOf(
    "time" to "clock",
    "date" to "clock",
    "battery" to "battery usage",
    "alarm" to "alarms",
    "todo" to "todo",
    "network" to "network settings",
    "unlocks" to "unlocks 7",
    "profiles" to "pause or resume",
    "settings" to "Settings",
    "memory" to "tty top",
    "storage" to "storage settings",
    "speed" to "data usage",
    "temperature" to "battery usage",
)

/** A header module's tap command ([Keys.HEADER_TAPS]): one line of up to 500 characters, or empty for its default. */
internal fun headerTap(raw: String): String? = raw.trim().takeIf { it.length <= 500 && it.none { c -> c == '\n' || c == '\r' } }

/** A word before a module's figure in the TTY style ([Keys.HEADER_MEMORY_LABEL]): up to 8 characters, no spaces; empty for none. */
internal fun headerLabel(raw: String): String? = raw.trim().takeIf { it.length <= 8 && it.none(Char::isWhitespace) }

// What a keyboard's letters page doesn't have. The rest (`.`, backspace, Enter) is right below the bar.
// No left and right arrows: dragging across the bar moves the cursor.
private const val DEFAULT_KEYBAR = "/,@,|,=,+,-,*,UP,DOWN"
private const val DEFAULT_KEYBAR2 = ""

// A build without the screen lock (LOCK_SERVICE off) has no lock to offer.
private val GESTURE_ACTIONS =
    if (com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE) "a command, lock, shade" else "a command, shade"

/**
 * The Assistant's settings, as [Keys.ASSISTANT_PAGE] and the others name them. Its services and their
 * models come from Services.ALL. Read only behind BuildConfig.ASSISTANT (or through those getters): the
 * Play build never builds this object, and R8 drops it with the services and A2UI.
 */
internal object AssistantConfig {
    val PAGE = ConfigKey.Bool(
        "assistant.page",
        false,
        "Show the Assistant's page on home, to chat with ${Services.ALL.joinToString { it.name }}.\nSettings → Widgets → Page order (home.pages) places it.\nNeeds your own API key for the service"
    )
    val SERVICE = ConfigKey.Choice(
        "assistant.service",
        Services.ALL.first().id,
        Services.ALL.map { it.id },
        "The service the Assistant asks. Each needs its own API key",
        notes = Services.ALL.associate { it.id to "${it.name}, by ${it.company}" },
    )
    val MODEL = ConfigKey.Text(
        "assistant.model",
        "",
        "The model the Assistant asks: one the service offers, or another of its models by name.\nEmpty: the service's default",
        { it.trim().takeIf { m -> Regex("[A-Za-z0-9._:-]*").matches(m) } },
    )
    val RICH = ConfigKey.Bool(
        "assistant.rich",
        true,
        "Answers drawn as cards, lists and rows (A2UI).\nOff: answers in plain text"
    )
    val INSTRUCTIONS = ConfigKey.Text(
        "assistant.instructions",
        "",
        "Your own instructions, added to every conversation. For example: answer in Spanish",
        { it.trim().takeIf { t -> t.length <= 2000 } },
    )
    val HISTORY = ConfigKey.Bool(
        "assistant.history",
        true,
        "Keep conversations on this phone, the newest ${ConversationStore.CAP}, to open them again.\nOff: new ones aren't kept and the list is hidden. They're never in a backup"
    )

    fun all(): Array<ConfigKey<*>> = arrayOf(PAGE, SERVICE, MODEL, RICH, INSTRUCTIONS, HISTORY)
}
