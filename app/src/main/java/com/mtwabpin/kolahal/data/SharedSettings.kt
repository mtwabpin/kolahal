// LAST_UPDATED: [2026-12-24 Thu 15:23]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import com.mtwabpin.kolahal.BuildConfig

/**
 * Settings the :script process needs. That process reads the settings file once, when it starts,
 * and never sees later changes. So home copies these settings into the database that both processes
 * read, whenever they change ([mirror], called from [com.mtwabpin.kolahal.LauncherApp]).
 * - Every shared setting is in [KEYS], and only there: [mirror] copies them all in one go.
 * - [get] of a key that isn't in [KEYS] would quietly give its default, as nobody copies it. A debug
 *   build refuses it, so a new script feature can't read a setting that never arrives.
 */
object SharedSettings {
    /** The settings the :script process reads. */
    val KEYS: List<ConfigKey<*>> = listOf(
        Keys.LOG_KEEP_LINES,
        Keys.DATA_PLAN,
        Keys.DATA_START_DAY,
        Keys.USAGE_SCREEN_TIME_LIMIT,
        Keys.USAGE_UNLOCK_LIMIT,
        // The time words of `fmt` (`fmt.clock`) write a time as this setting says.
        Keys.CLOCK_24H,
        // `shader.picture` draws with the theme's colors, and a shader's text cell is the log's.
        Keys.THEME,
        Keys.THEME_ALWAYS_DARK,
        Keys.FONT_SIZE,
        Keys.LOG_LINE_HEIGHT,
        // An error in a plugin's module says "Tap to edit" when the editor opens modules ([Lab.pluginFiles]).
        Keys.LAB_ON,
        Lab.Feature.PLUGIN_FILES.switch!!.key,
    )

    fun <T> get(context: Context, key: ConfigKey<T>): T {
        if (BuildConfig.DEV_BUILD) require(key in KEYS) { "${key.key} isn't shared with the :script process: add it to SharedSettings.KEYS" }
        return KvStore(context, Stores.SHARED_SETTINGS).get(key.key)?.let { key.parse(it) }
            ?: key.default
    }

    /** Sets one shared setting directly: [mirror] copies them from the settings; a test sets one here. */
    fun <T> set(context: Context, key: ConfigKey<T>, value: T) {
        if (BuildConfig.DEV_BUILD) require(key in KEYS) { "${key.key} isn't shared with the :script process: add it to SharedSettings.KEYS" }
        KvStore(context, Stores.SHARED_SETTINGS).set(key.key, key.format(value))
    }

    /** Copies each of [KEYS] from [config], for the :script process. */
    fun mirror(context: Context, config: Config) {
        val store = KvStore(context, Stores.SHARED_SETTINGS)
        for (key in KEYS) store.set(key.key, key.valueText(config))
    }
}
