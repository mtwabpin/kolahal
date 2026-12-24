// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import android.os.Build
import com.mtwabpin.kolahal.R
import com.mtwabpin.kolahal.BuildConfig
import com.mtwabpin.kolahal.commands.Accesses
import com.mtwabpin.kolahal.data.Config
import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.HomeOrder
import com.mtwabpin.kolahal.data.HomeStyles
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.data.SearchWords
import com.mtwabpin.kolahal.data.SettingTitles
import com.mtwabpin.kolahal.shader.Shaders
import com.mtwabpin.kolahal.terminal.LineSwipes
import com.mtwabpin.kolahal.terminal.Screen
import com.mtwabpin.kolahal.terminal.ScreenSaver
import com.mtwabpin.kolahal.widgets.WidgetPage

/**
 * Sliders that show home through Settings while the user drags them, like the brightness slider in
 * quick settings. The value says whether home shows in typing mode (key bar, prompt, suggestions).
 */
internal val PEEK_SLIDERS: Map<String, Boolean> = mapOf(
    Keys.FONT_SIZE.key to false,
    Keys.LOG_SPACING.key to false,
    Keys.LOG_ITEM_SPACING.key to false,
    Keys.SELECTOR_HEIGHT.key to false,
    // While this slider moves, home shows the selector's list open.
    Keys.SELECTOR_ROW_HEIGHT.key to false,
    // The phone's wallpaper behind the log, and behind the widgets page (that page shows instead of the log).
    Keys.LOG_WALLPAPER.key to false,
    Keys.WIDGETS_WALLPAPER.key to false,
    // How far down a shader's picture goes shows only behind the log.
    Keys.SHADER_FADE.key to false,
    Keys.KEYBAR_HEIGHT.key to true,
    Keys.PROMPT_HEIGHT_TYPING.key to true,
    // The space shows with the keyboard closed: the keyboard covers it.
    Keys.PROMPT_BOTTOM_PADDING.key to false,
    Keys.SUGGESTIONS.key to true,
    Keys.SUGGESTION_ROWS.key to true,
    Keys.CHIP_HEIGHT.key to true,
)

/**
 * Settings that only matter when another setting allows them. For example, the key bar's rows do
 * nothing while the key bar is off. Settings hides them until then, but `config` can still change every setting.
 */
private val SHOWN_WHEN: Map<ConfigKey<*>, (Config) -> Boolean> = run {
    fun on(switch: ConfigKey.Bool): (Config) -> Boolean = { it[switch] }
    fun choice(key: ConfigKey.Choice, test: (String) -> Boolean): (Config) -> Boolean =
        { test(it[key]) }
    mapOf<ConfigKey<*>, (Config) -> Boolean>(
        Keys.SEARCH_URL to choice(Keys.SEARCH_ENGINE) { it == "custom" },
        Keys.LAUNCH_INSTANT_MIN to choice(Keys.LAUNCH_INSTANT) { it != "off" },
        Keys.SUGGESTION_ROWS to choice(Keys.SUGGESTIONS_STYLE) { it == "chips" },
        // Only the list style shows descriptions.
        Keys.SUGGESTIONS_WRAP to choice(Keys.SUGGESTIONS_STYLE) { it != "chips" },
        Keys.KEYBAR_AUTO to on(Keys.KEYBAR_SHOW),
        Keys.KEYBAR_HEIGHT to on(Keys.KEYBAR_SHOW),
        Keys.KEYBAR to on(Keys.KEYBAR_SHOW),
        Keys.KEYBAR2 to on(Keys.KEYBAR_SHOW),
        Keys.SELECTOR_BROWSE to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_FILTER to { c: Config -> c[Keys.SELECTOR_RAIL] && c[Keys.SELECTOR_BROWSE] == "letters" },
        Keys.WIDGETS_WALLPAPER to { c: Config -> c[Keys.WIDGETS_SHOW] },
        // The widgets page as home's first page needs the app selector, its way to open apps.
        Keys.WIDGETS_START to { c: Config -> c[Keys.WIDGETS_SHOW] && c[Keys.SELECTOR_RAIL] },
        Keys.SELECTOR_SIDE to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_POSITION to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_HANDLE to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_LETTERS to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_HEIGHT to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_ICONS to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_ROW_HEIGHT to on(Keys.SELECTOR_RAIL),
        Keys.SELECTOR_SYSTEM_FONT to on(Keys.SELECTOR_RAIL),
        Keys.FEEDS_LOG_LINES to on(Keys.FEEDS_LOG),
        Keys.FEEDS_READ_SHOWN to on(Keys.FEEDS_LOG),
        // Without the header, its placement does not apply. The pinned header, the 24-hour clock (used
        // for the log's times), your name (used by fetch) and the swipe down (the prompt has it too)
        // still apply.
        Keys.HEADER_BELOW_BAR to on(Keys.HEADER_SHOW),
        // A screensaver that the gui style doesn't run (matrix, clock, pipes) is off there.
        Keys.SCREEN_SAVER_AFTER to { c: Config -> ScreenSaver.inEffect(c[Keys.SCREEN_SAVER], HomeStyles.ttyNow(c)) != ScreenSaver.OFF },
        // The tty style has no gap between a list's items, and no taller lines (HomeStyles.GUI_ONLY).
        Keys.LOG_ITEM_SPACING to { c: Config -> HomeStyles.applies(Keys.LOG_ITEM_SPACING, HomeStyles.ttyNow(c)) },
        Keys.LOG_TALLER_TAPS to { c: Config -> HomeStyles.applies(Keys.LOG_TALLER_TAPS, HomeStyles.ttyNow(c)) },
        // No shader is drawn before Android 13: the Shaders page says so instead ([SHADERS_CATEGORY]).
        Keys.SHADER_FADE to { _: Config -> Shaders.supported },
        Keys.SHADER_TOUCH to { _: Config -> Shaders.supported },
        Keys.SHADER_FPS to { _: Config -> Shaders.supported },
        Keys.SHADER_STILL to { _: Config -> Shaders.supported },
        Keys.SHADER_OVER_APPS to { _: Config -> Shaders.supported },
        // Lab's switch shows on its page, which is there only while Lab is on ([Lab.shows]).
        Keys.LAB_ON to on(Keys.LAB_ON),
    ) + Lab.Feature.entries.mapNotNull { f ->
        // A switch shows where Lab offers its feature: with Lab on, on an Android new enough.
        f.switch?.let { it.key to { c: Config -> Lab.has(Lab.on(c), f, Build.VERSION.SDK_INT) } }
    }
}

/**
 * The values Settings offers for a choice: every value, but for `screen.saver`, whose values follow
 * the home style ([ScreenSaver.choices]): off and decode in the gui style.
 */
internal fun shownChoices(key: ConfigKey.Choice, config: Config): List<String> =
    if (key == Keys.SCREEN_SAVER) ScreenSaver.choices(HomeStyles.ttyNow(config)) else key.choices

/**
 * The value Settings marks as chosen for a choice: the stored one, but
 * - for a screensaver the gui style doesn't run, which shows as off there ([ScreenSaver.inEffect]);
 * - for a line's swipe, what that side does now: the defaults trade sides with the page order
 *   ([LineSwipes]) as home shows them, with the widgets [pages] there are, in a layout that is right-to-left
 *   when [rtl] is.
 * The stored value stays.
 */
internal fun shownChoice(
    key: ConfigKey.Choice,
    value: String,
    config: Config,
    pages: List<WidgetPage>,
    rtl: Boolean = false,
): String = when (key) {
    Keys.SCREEN_SAVER -> ScreenSaver.inEffect(value, HomeStyles.ttyNow(config))
    Keys.LOG_SWIPE_LEFT -> LineSwipes.of(config, rtl, pages).left.id
    Keys.LOG_SWIPE_RIGHT -> LineSwipes.of(config, rtl, pages).right.id
    else -> value
}

/**
 * What Settings writes when [key] is set to [value]: that value, and for a line's swipe the other side's
 * action as it shows ([shownChoice], from the swipes in effect [now]) too. A side the defaults traded then
 * keeps what it does, instead of going back to its own default.
 */
internal fun choiceWrites(key: ConfigKey.Choice, value: String, now: LineSwipes): List<Pair<ConfigKey.Choice, String>> =
    when (key) {
        Keys.LOG_SWIPE_LEFT -> listOf(key to value, Keys.LOG_SWIPE_RIGHT to now.right.id)
        Keys.LOG_SWIPE_RIGHT -> listOf(Keys.LOG_SWIPE_LEFT to now.left.id, key to value)
        else -> listOf(key to value)
    }

/** Whether Settings shows [key], given the current values of the other settings ([SHOWN_WHEN]). */
internal fun applies(key: ConfigKey<*>, config: Config): Boolean =
    SHOWN_WHEN[key]?.invoke(config) ?: true

/**
 * Settings that can't work without the accesses Android gives Kolahal ([Accesses], by their words). Without one,
 * Settings hides them, and their group shows a line and a button that asks for it ([groupShows]). The stored
 * value stays, and `config` can still change every setting.
 */
internal val NEEDS_ACCESS: Map<ConfigKey<*>, List<String>> = buildMap {
    // Screen time isn't known without usage access, and unlocks are then counted only while Kolahal runs.
    put(Keys.USAGE_SCREEN_TIME_LIMIT, listOf(Accesses.USAGE))
    put(Keys.USAGE_UNLOCK_LIMIT, listOf(Accesses.USAGE))
    // No word plays a one-off shader without notification access, and none plays over an app without
    // Display over other apps. A build without it (BuildConfig.SHADER_OVER_APPS) has neither the setting nor that access.
    if (BuildConfig.SHADER_OVER_APPS) put(Keys.SHADER_OVER_APPS, listOf(Accesses.READ_NOTIFICATIONS, Accesses.OVERLAY))
}

/** What a group of settings shows: the settings it draws ([keys]), then a line and a button for each access in [asks]. */
internal data class GroupShows(val keys: List<ConfigKey<*>>, val asks: List<String>) {
    val isEmpty: Boolean get() = keys.isEmpty() && asks.isEmpty()
}

/**
 * What a group shows of [keys] (those that apply, [applies]) while the accesses [missing] aren't given: each
 * setting that has every access it [needs], and each missing access that one of the others needs, once.
 */
internal fun groupShows(
    keys: List<ConfigKey<*>>,
    missing: Set<String>,
    needs: Map<ConfigKey<*>, List<String>> = NEEDS_ACCESS,
): GroupShows {
    val lacks = keys.map { key -> needs[key].orEmpty().filter { it in missing } }
    return GroupShows(keys.filterIndexed { i, _ -> lacks[i].isEmpty() }, lacks.flatten().distinct())
}

/** Pages with an eye button that shows home while held. The value is the same typing flag as in [PEEK_SLIDERS]. */
internal val PEEK_PAGES: Map<String, Boolean> = mapOf(
    "look" to false,
    SHADERS_CATEGORY to false,
    "header" to false,
    "selector" to false,
    "log" to false,
    "suggestions" to true,
    "keyboard" to true
)

/** A settings page with grouped keys. A null group title means the group has no sub-header. */
internal class Category(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: Int,
    val groups: List<Pair<String?, List<ConfigKey<*>>>>,
    /** The manager screens this page links to, shown at the top. */
    val manage: List<Manage> = emptyList(),
) {
    val keys get() = groups.flatMap { it.second }
}

/**
 * A manager screen a Settings page links to: its row's title, subtitle and icon (null: the page's own). The row is there
 * while [shows] says the screen has something to change, from the settings and the widgets pages there are.
 */
internal class Manage(
    val title: String,
    val subtitle: String,
    val screen: Screen,
    val icon: Int? = null,
    val shows: (Config, List<WidgetPage>) -> Boolean = { _, _ -> true },
)

private val CATEGORIES = listOf(
    Category(
        "look", "Look & feel", "Theme, font, text size, system bars, screensaver", R.drawable.ic_palette,
        listOf(
            "Terminal" to listOf(
                Keys.THEME,
                Keys.THEME_ALWAYS_DARK,
                Keys.FONT,
                Keys.FONT_SANS,
                Keys.FONT_SIZE,
            ),
            "Screen" to listOf(Keys.SCREEN_HIDE_BARS),
            "Screensaver" to listOf(Keys.SCREEN_SAVER, Keys.SCREEN_SAVER_AFTER),
        ),
    ),
    // What is for every shader. The shaders themselves are on the Shaders tab, whose gear opens this page.
    Category(
        SHADERS_CATEGORY, "Shaders", "Fade, touch, frame rate, battery optimization", R.drawable.ic_shader,
        listOf(
            null to listOf(
                Keys.SHADER_FADE,
                Keys.SHADER_TOUCH,
                Keys.SHADER_FPS,
                Keys.SHADER_STILL,
            ),
            // Its title stands over what the setting needs, while an access is missing ([NEEDS_ACCESS]).
            "Over other apps" to listOfNotNull(Keys.SHADER_OVER_APPS.takeIf { BuildConfig.SHADER_OVER_APPS }),
        ),
    ),
    Category(
        HEADER_CATEGORY, "Header", "Its modules on each side, clock, your name, daily limits", R.drawable.ic_home,
        listOf(
            null to listOf(
                Keys.HEADER_SHOW,
                Keys.HEADER_BELOW_BAR,
            ),
            "Clock and name" to listOf(
                Keys.CLOCK_24H,
                Keys.USER_NAME,
            ),
            // The header's unlocks show them first; usage, unlocks and top color their figures too.
            "Daily limits" to listOf(
                Keys.USAGE_SCREEN_TIME_LIMIT,
                Keys.USAGE_UNLOCK_LIMIT,
            ),
        ),
        manage = listOf(
            Manage(
                "Arrange the header",
                "The modules on each side and their order",
                Screen.HEADER_PARTS,
                shows = { c, _ -> c[Keys.HEADER_SHOW] },
            )
        ),
    ),
    Category(
        "widgets", "Widgets", "Add, resize and arrange widgets", R.drawable.ic_widgets,
        listOf(
            null to listOf(
                Keys.WIDGETS_SHOW,
                Keys.WIDGETS_START,
                Keys.WIDGETS_WALLPAPER,
                Keys.WIDGET_CORNERS,
            ),
        ),
        manage = listOf(
            Manage("Arrange widgets", "Add, resize and reorder widgets", Screen.WIDGETS, shows = { c, _ -> c[Keys.WIDGETS_SHOW] }),
            // home.pages: the order of the log, the widgets pages, the Assistant and the Apps page. The log alone has none.
            Manage("Page order", "The order of home's pages", Screen.HOME_PAGES, R.drawable.ic_sort, shows = { c, pages -> HomeOrder.of(c, pages).count > 1 }),
        ),
    ),
    Category(
        "log", "Log", "Times, spacing, line height, history", R.drawable.ic_stat_terminal,
        listOf(
            "Display" to listOf(
                Keys.SHOW_TIMESTAMPS,
                Keys.LOG_DIM,
                Keys.LOG_GUTTER,
                Keys.LOG_SPACING,
                Keys.LOG_ITEM_SPACING,
                Keys.LOG_TALLER_TAPS,
                Keys.LOG_FOLD,
                Keys.LOG_WALLPAPER,
            ),
            "Swipes" to listOf(
                Keys.LOG_SWIPE_LEFT,
                Keys.LOG_SWIPE_RIGHT,
            ),
            "History" to listOf(
                Keys.LOG_FRESH,
                Keys.LOG_FRESH_ON_LOCK,
                Keys.LOG_KEEP_DAYS,
            ),
            "Tips" to listOf(Keys.LOG_TIPS),
        ),
    ),
    Category(
        FEEDS_CATEGORY, "Feeds", "Refresh, log, read / unread, notifications", R.drawable.ic_rss,
        listOf(
            "In the log" to listOf(
                Keys.FEEDS_LOG,
                Keys.FEEDS_LOG_LINES,
            ),
            "Read / unread" to listOf(
                Keys.FEEDS_READ_SHOWN,
                Keys.FEEDS_BACKLOG_READ,
            ),
            "Refreshing" to listOf(Keys.FEEDS_WIFI),
        ),
    ),
    Category(
        "suggestions", "Suggestions", "Style, icons, when they show", R.drawable.ic_keyboard_tab,
        listOf(
            null to listOf(
                Keys.SUGGESTIONS_STYLE,
                Keys.SUGGEST_ICONS,
                Keys.SUGGESTIONS_WRAP,
                Keys.SUGGESTIONS_AUTO,
                Keys.SUGGESTION_ROWS,
                Keys.SUGGEST_IDLE,
                Keys.SUGGESTIONS,
                Keys.CHIP_HEIGHT,
            ),
        ),
    ),
    Category(
        "keyboard", "Keyboard", "Key bar, prompt, autocorrect", R.drawable.ic_keyboard,
        listOf(
            "Key bar" to listOf(
                Keys.KEYBAR_SHOW,
                Keys.KEYBAR_AUTO,
                Keys.KEYBAR_HEIGHT,
                Keys.KEYBAR,
                Keys.KEYBAR2,
            ),
            "Prompt & keyboard" to listOf(
                Keys.PROMPT_HEIGHT_TYPING,
                Keys.PROMPT_BOTTOM_PADDING,
                Keys.IME_SUGGESTIONS,
                Keys.FOCUS_ON_HOME,
            ),
        ),
    ),
    // The app selector is separate from typing: it works while the keyboard is hidden.
    Category(
        "selector", "App selector", "Edge, letters, icons", R.drawable.ic_apps,
        listOf(
            null to listOf(Keys.SELECTOR_RAIL),
            "On the edge" to listOf(
                Keys.SELECTOR_BROWSE,
                Keys.SELECTOR_SIDE,
                Keys.SELECTOR_POSITION,
                Keys.SELECTOR_HEIGHT,
                Keys.SELECTOR_HANDLE,
                Keys.SELECTOR_LETTERS,
            ),
            "The list" to listOf(
                Keys.SELECTOR_FILTER,
                Keys.SELECTOR_ROW_HEIGHT,
                Keys.SELECTOR_ICONS,
                Keys.SELECTOR_SYSTEM_FONT,
            ),
        ),
    ),
    Category(
        "launch", "Launching & search", "Instant launch, Enter, web search", R.drawable.ic_search,
        listOf(
            "Launching" to listOf(
                Keys.LAUNCH_INSTANT,
                Keys.LAUNCH_INSTANT_MIN,
                Keys.LAUNCH_TOP,
                Keys.AUTO_LAUNCH,
            ),
            "Web search" to listOf(
                Keys.SEARCH_ENGINE,
                Keys.SEARCH_URL,
            ),
        ),
    ),
    // Its switches set commands.off (CommandsPage).
    Category(
        COMMANDS_CATEGORY,
        "Commands",
        "Turn off the ones you don't use",
        R.drawable.ic_terminal,
        listOf(null to emptyList())
    ),
    // The gear on the Plugins tab opens it.
    Category(
        PLUGINS_CATEGORY, "Plugins", "Automatic updates", R.drawable.ic_extension,
        listOf(null to listOf(Keys.PLUGINS_AUTO_UPDATE)),
    ),
    Category(
        "gestures", "Gestures", "Double-tap and swipes", R.drawable.ic_touch,
        listOf(
            null to listOf(
                Keys.GESTURE_DOUBLE_TAP,
                Keys.GESTURE_PROMPT_DOUBLE_TAP,
                Keys.GESTURE_SWIPE_DOWN,
                Keys.GESTURE_SWIPE_UP
            )
        ),
    ),
    Category(
        "tts", "Text to speech", "Voice and speed of the tts command", R.drawable.ic_volume,
        listOf(null to listOf(Keys.TTS_VOICE, Keys.TTS_SPEED)),
    ),
)

/**
 * A screen that Settings search finds by its [title], its [subtitle] and [words]. With [after], it also
 * has a row of its own on Settings' main page, after that category. A tab has none: the tab row shows it.
 * With [module], it is that header module's page ([Screen.HEADER_MODULE]).
 */
internal class ScreenRow(
    val title: String,
    val subtitle: String,
    val icon: Int,
    val screen: Screen,
    val after: String?,
    val words: String,
    val module: String? = null,
) {
    /** Whether the search for [q] finds it: each word of [q], in any order ([SearchWords.allIn]). */
    fun matches(q: String): Boolean =
        SearchWords.allIn(SearchWords.of(q), listOf(title, subtitle, words))
}

/** The screens Settings search finds besides the settings. The Shaders row is the tab: its settings are found on their page. */
internal val SCREEN_ROWS = listOf(
    ScreenRow(
        "Shaders",
        "Effects over home: CRT, paper, your own",
        R.drawable.ic_shader,
        Screen.SHADERS,
        after = null,
        words = "${Keys.SCREEN_SHADER.key} shader effect crt rain paper scanlines glow agsl glsl one-off",
    ),
) + headerModuleRows()

/**
 * Each header module's page, found by its name and by its options' names, titles, help and choices
 * (`header.memory.warn`, "warning color", "seconds"). They are only on its page, not in the lists
 * ([Keys.CONFIG_ONLY]).
 */
private fun headerModuleRows(): List<ScreenRow> = Keys.HEADER_PARTS.map { module ->
    val name = SettingTitles.MODULE_NAMES.getValue(module)
    val keys = Keys.headerModuleKeys(module)
    ScreenRow(
        name,
        "Header module: " + keys.joinToString { (SettingTitles[it.key] ?: it.key).substringAfter(": ") },
        R.drawable.ic_home,
        Screen.HEADER_MODULE,
        after = null,
        // The tap's help is the same for every module: its name alone, so "command" doesn't find all of them.
        words = "header module $module " + keys.joinToString(" ") { key ->
            (if (key == Keys.HEADER_TAPS[module]) key.key else key.key + " " + key.help) +
                    (if (key is ConfigKey.Choice) " " + key.choices.joinToString(" ") { ChoiceLabels.of(key, it) } else "")
        },
        module = module,
    )
}

/** The Backup page. It shows automatic backups, then the backup folder and the file actions ([SettingsScreen]). */
internal const val BACKUP_CATEGORY = "backup"

/** The Header page. It shows the top of home above its settings (HeaderPreview). */
internal const val HEADER_CATEGORY = "header"

private val BACKUP = Category(
    BACKUP_CATEGORY,
    "Backup",
    "Automatic backups, export, import",
    R.drawable.ic_download,
    listOf(null to listOf(Keys.BACKUP_AUTO))
)

/** [CATEGORIES] with Lab's Feeds page ([Lab.Feature.FEEDS_PAGE]): Feeds stands after Plugins, and says what is on it. */
private val withFeedsPage: List<Category> = CATEGORIES.single { it.id == FEEDS_CATEGORY }.let { feeds ->
    val page = Category(feeds.id, feeds.title, "New items in the log, read and unread, Wi-Fi", feeds.icon, feeds.groups)
    (CATEGORIES - feeds).flatMap { if (it.id == PLUGINS_CATEGORY) listOf(it, page) else listOf(it) }
}

/** The feeds category. It shows in the Feeds tab ([categorySettings]), not in the Settings list; with Lab's Feeds page ([Lab.Feature.FEEDS_PAGE]) only in the list. */
internal const val FEEDS_CATEGORY = "feeds"

/** The Plugins page. The gear on the Plugins tab opens it too. */
internal const val PLUGINS_CATEGORY = "plugins"

/** The Shaders page. The gear on the Shaders tab opens it too. */
internal const val SHADERS_CATEGORY = "shaders"

/** The Assistant's page: its rows are drawn by ui/assistant (assistantSettings), these keys are what search finds. */
const val ASSISTANT_CATEGORY = "assistant"

// A function, not a value: only called behind BuildConfig.ASSISTANT, so a build without it names none of its keys.
private fun assistantCategory() = Category(
    ASSISTANT_CATEGORY,
    "Assistant",
    "Service, model, API keys, history",
    R.drawable.ic_forum,
    listOf(
        null to listOf(Keys.ASSISTANT_PAGE),
        "Service" to listOf(Keys.ASSISTANT_SERVICE, Keys.ASSISTANT_MODEL),
        "Answers" to listOf(Keys.ASSISTANT_RICH, Keys.ASSISTANT_INSTRUCTIONS),
        "History" to listOf(Keys.ASSISTANT_HISTORY),
    ),
)

/**
 * Lab's page ([com.mtwabpin.kolahal.data.Lab]): a line on what Lab is, its switch, the
 * features' own switches ([Lab.SWITCHES]), and a row for each other Lab feature ([labFeatures]). The main list has its row last, and only while Lab is on ([shownCategories]).
 */
internal const val LAB_CATEGORY = "lab"

private val LAB = Category(
    LAB_CATEGORY,
    "Lab",
    "Unfinished features that may change or go",
    R.drawable.ic_experiment,
    listOf(null to listOf(Keys.LAB_ON) + Lab.SWITCHES.map { it.key }),
)

/**
 * Every settings page. Each setting is on one, except the [Keys.CONFIG_ONLY] ones: a test checks this.
 * A build without the Assistant (BuildConfig.ASSISTANT) has no page for it.
 */
internal fun allCategories(): List<Category> {
    // Plugins and Shaders come after the settings of the app itself.
    val feeds = Lab.has(Lab.Feature.FEEDS_PAGE)
    val last = if (feeds) listOf(PLUGINS_CATEGORY, FEEDS_CATEGORY, SHADERS_CATEGORY) else listOf(PLUGINS_CATEGORY, SHADERS_CATEGORY)
    val (addOns, own) = (if (feeds) withFeedsPage else CATEGORIES).partition { it.id in last }
    return own + (if (BuildConfig.ASSISTANT) listOf(assistantCategory()) else emptyList()) + addOns.sortedBy { last.indexOf(it.id) } + BACKUP + LAB
}

/**
 * The pages the main list of Settings has a row for, in order: every page but Feeds (in its tab, unless Lab's Feeds page
 * is on) and Backup (under the list). Plugins and Shaders are the last, before Lab, which shows only while it is on ([labOn]).
 */
internal fun shownCategories(labOn: Boolean): List<Category> =
    allCategories().filter { (it.id != FEEDS_CATEGORY || Lab.has(Lab.Feature.FEEDS_PAGE)) && it.id != BACKUP_CATEGORY && (it.id != LAB_CATEGORY || labOn) }

/**
 * Whether Settings search for [q] finds [key]: each word of [q], in any order, is in the setting's
 * title, its config name, its help or one of its choices' labels ([SearchWords.allIn], as the other
 * pages search). "size font" finds Font size; "solarized" finds the theme.
 */
internal fun matches(key: ConfigKey<*>, q: String): Boolean {
    val title = SettingTitles[key.key] ?: key.key
    val choices =
        if (key is ConfigKey.Choice) key.choices.map { ChoiceLabels.of(key, it) } else emptyList()
    return SearchWords.allIn(SearchWords.of(q), listOf(title, key.key, key.help) + choices)
}
