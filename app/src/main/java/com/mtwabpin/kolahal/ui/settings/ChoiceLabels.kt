// LAST_UPDATED: [2026-12-24 Thu 16:01]
// REVIEWED: no
package com.mtwabpin.kolahal.ui.settings

import com.mtwabpin.kolahal.data.ConfigKey
import com.mtwabpin.kolahal.data.Keys
import com.mtwabpin.kolahal.data.MaterialYou

/**
 * The words Settings shows for a choice's values. Only the screen changes: the value stays what
 * `config` takes and what a backup holds.
 * - A value listed here shows as its label.
 * - Any other value shows with a capital letter, dashes as spaces: `far-side` is "Far side".
 */
internal object ChoiceLabels {
    private val LABELS: Map<String, Map<String, String>> = mapOf(
        // The setting is called "Hide system bars": None, Status bar, Both.
        Keys.SCREEN_HIDE_BARS.key to mapOf("status" to "Status bar"),
        Keys.FONT_SANS.key to mapOf("prompt" to "Prompt only"),
        Keys.SEARCH_ENGINE.key to mapOf("duckduckgo" to "DuckDuckGo"),
        Keys.SHADER_FPS.key to mapOf("30" to "30 fps", "60" to "60 fps", "120" to "120 fps"),
        Keys.WIDGET_CORNERS.key to mapOf("own" to "Its own", "slight" to "Slightly rounded", "very" to "Very rounded"),
        // The Apps page: "Grid by letter" says what the grid is split by.
        Keys.APPS_LAYOUT.key to mapOf("grid-letters" to "Grid by letter"),
        // The header modules' options, as their pages say them.
        Keys.HEADER_MEMORY_SHOWS.key to mapOf("percent" to "Percent used", "used" to "GB used of total", "free" to "GB free"),
        Keys.HEADER_MEMORY_WARN.key to mapOf("90" to "Over 90%", "80" to "Over 80%"),
        Keys.HEADER_MEMORY_ERROR.key to mapOf("low" to "Android's low-memory warning", "95" to "Over 95%"),
        Keys.HEADER_STORAGE_SHOWS.key to mapOf("free" to "Free", "used" to "Used"),
        Keys.HEADER_STORAGE_WARN.key to mapOf("10" to "Under 10% free", "20" to "Under 20%"),
        Keys.HEADER_STORAGE_ERROR.key to mapOf("5" to "Under 5% free"),
        Keys.HEADER_SPEED_SHOWS.key to mapOf("both" to "Down and up", "down" to "Down only", "up" to "Up only"),
        Keys.HEADER_TEMPERATURE_UNIT.key to mapOf("c" to "°C", "f" to "°F"),
        Keys.HEADER_TEMPERATURE_WARN.key to mapOf("android" to "Android's heat warning", "40" to "Over 40°C"),
        Keys.HEADER_TIME_HOURS.key to mapOf("clock" to "Follows the clock setting"),
        // The services by the names the Assistant shows (Claude, Gemini, ChatGPT). Only in a build that has it.
        *(if (com.mtwabpin.kolahal.BuildConfig.ASSISTANT) {
            arrayOf(Keys.ASSISTANT_SERVICE.key to com.mtwabpin.kolahal.assistant.Services.ALL.associate { it.id to it.name })
        } else emptyArray()),
    )

    /**
     * A number that a setting shows as something else: the screensaver's 0 minutes is half a minute,
     * and a daily limit of 0 is none.
     */
    private val NUMBERS: Map<String, Map<Int, String>> = mapOf(
        Keys.SCREEN_SAVER_AFTER.key to mapOf(0 to "30 s"),
        Keys.USAGE_SCREEN_TIME_LIMIT.key to mapOf(0 to "Off"),
        Keys.USAGE_UNLOCK_LIMIT.key to mapOf(0 to "Off"),
    )

    /** What a number setting's slider shows for [value]: the number, or its words where it has some. */
    fun of(key: ConfigKey.Num, value: Int): String = NUMBERS[key.key]?.get(value) ?: value.toString()

    fun of(key: ConfigKey.Choice, value: String): String =
        LABELS[key.key]?.get(value) ?: readable(value)

    /** Built-in themes whose names need more than capitals. */
    private val THEME_LABELS = mapOf("rose-pine" to "Rosé Pine")

    /**
     * A built-in theme's name with capitals ("Gruvbox Material"), or its label ("Rosé Pine").
     * A theme you made keeps its name as you wrote it.
     */
    fun theme(name: String): String = when (name) {
        in THEME_LABELS -> THEME_LABELS.getValue(name)
        in Keys.BUILT_IN_THEMES -> name.split('-')
            .joinToString(" ") { it.replaceFirstChar(Char::uppercase) }

        else -> name
    }

    /**
     * A note under a theme's name on its card, or null for no note.
     * The Material You themes have one on Android 9 to 11 ([supported] is false there): the phone has no
     * wallpaper colors, so the card shows Material's standard colors.
     */
    fun themeNote(name: String, supported: Boolean = MaterialYou.supported): String? =
        "Android 12+".takeIf { MaterialYou.isOne(name) && !supported }

    private fun readable(value: String) = value.replace('-', ' ').replaceFirstChar(Char::uppercase)
}
