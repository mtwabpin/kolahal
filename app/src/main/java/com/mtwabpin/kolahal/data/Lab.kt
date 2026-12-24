// LAST_UPDATED: [2026-12-24 Thu 15:07]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.os.Build
import com.mtwabpin.kolahal.shader.Shaders

/**
 * Lab: features that aren't finished, which may change or go. It is off until it is turned on ([Keys.LAB_ON]):
 * Settings → About → Version tapped 8 times (`LabTaps`), or `config set lab.on on` typed in full. While it is
 * off nothing of it shows: no Settings page, no rows, commands, completions or help, and the `lab.` settings themselves are
 * left out of `config`, completion and Settings search ([shows]). The words a feature adds to a command
 * (`LabCommands`) show and work only while that feature is on ([features]).
 *
 * The one place that says whether a Lab feature is on: [has]. A new feature is one more [Feature].
 */
object Lab {
    /** A Lab feature's row on Settings' Lab page: what it is ([title]) and where to find it ([subtitle]). */
    class Row(val title: String, val subtitle: String)

    /**
     * A Lab feature: its [row] on Settings' Lab page, none for one with a switch of its own there, and the
     * oldest Android it works on ([minSdk]). On an older one it doesn't show, even with Lab on. The title and help of
     * a switch are its setting's ([Keys], [SettingTitles]).
     */
    enum class Feature(val row: Row?, val minSdk: Int) {
        /** A still picture of a scene: Make a picture in its details on the Shaders screen, `wallpaper picture <name>`. */
        PICTURE(
            Row(
                "Make a picture from a shader",
                "Open a scene on the Shaders screen, then Make a picture: save it to the gallery or set it as your wallpaper",
            ),
            Shaders.MIN_SDK,
        ),

        /** The haptics test: a page, opened from Settings' Lab page, that plays each kind of touch feedback and copies a report. */
        HAPTICS(
            Row("Haptics test", "Play each kind of vibration, mark what you feel, and copy a report"),
            Build.VERSION_CODES.P,
        ),

        /** Folder access: a page, opened from Settings' Lab page, of the folders and files Kolahal may open, each with a way to remove it. */
        FOLDERS(
            Row("Folder access", "The folders and files Kolahal can open, what uses each one, and removing access"),
            Build.VERSION_CODES.P,
        ),

        /** Tables: a page, opened from Settings' Lab page, that shows every table of the app's databases and the plugins' own. It only reads. */
        TABLES(
            Row("Tables", "Read every table Kolahal keeps on this phone"),
            Build.VERSION_CODES.P,
        ),

        /**
         * The quick menu: a button on home, in both styles, that opens a ring of screens, commands, aliases and scripts.
         * Its switch ([Keys.LAB_QUICK_MENU]) is on the Lab page, in place of a row.
         */
        QUICK_MENU(null, Build.VERSION_CODES.P),

        /**
         * A plugin's modules in the plugin editor: a Files button that opens, adds, renames and deletes them, one save for
         * all, and an error in one opens it. Its switch ([Keys.LAB_PLUGIN_FILES]) is on the Lab page, in place of a row.
         * Running, installing and backing up such a plugin never ask for it.
         */
        PLUGIN_FILES(null, Build.VERSION_CODES.P),
    }

    /** Whether Lab is on in [config]. */
    fun on(config: Config): Boolean = config[Keys.LAB_ON]

    /** Whether [feature] is on: Lab is, and this Android is new enough. */
    fun has(config: Config, feature: Feature): Boolean = has(on(config), feature, Build.VERSION.SDK_INT)

    /** The same, with Lab [on] or off, on Android [sdk]. */
    fun has(on: Boolean, feature: Feature, sdk: Int): Boolean = on && sdk >= feature.minSdk

    /** Whether the quick menu shows on home: Lab is on, and so is its switch ([Keys.LAB_QUICK_MENU]). */
    fun quickMenu(config: Config): Boolean = has(config, Feature.QUICK_MENU) && config[Keys.LAB_QUICK_MENU]

    /** Whether the plugin editor has the plugin's modules too: Lab is on, and so is the switch ([Keys.LAB_PLUGIN_FILES]). */
    fun pluginFiles(config: Config): Boolean = has(config, Feature.PLUGIN_FILES) && config[Keys.LAB_PLUGIN_FILES]

    /** The same for a run, whose process doesn't see the settings change ([SharedSettings]). */
    fun pluginFiles(context: Context): Boolean =
        SharedSettings.get(context, Keys.LAB_ON) && SharedSettings.get(context, Keys.LAB_PLUGIN_FILES)

    /**
     * The features that are on in [config], in order, as the commands see them (`LabCommands`): one with a switch of
     * its own (no [Feature.row]) only while that switch is on too.
     */
    fun features(config: Config): List<Feature> = features(on(config), Build.VERSION.SDK_INT).filter {
        when (it) {
            Feature.QUICK_MENU -> config[Keys.LAB_QUICK_MENU]
            Feature.PLUGIN_FILES -> config[Keys.LAB_PLUGIN_FILES]
            Feature.PICTURE, Feature.HAPTICS, Feature.FOLDERS, Feature.TABLES -> true
        }
    }

    /** The features that are on, in order: Settings' Lab page has a row for each that has a [Feature.row]. */
    fun features(on: Boolean, sdk: Int): List<Feature> = Feature.entries.filter { has(on, it, sdk) }

    /** Whether `config`, completion and Settings show the setting [key] while Lab is [on]: all but the `lab.` ones while it is off. */
    fun shows(key: ConfigKey<*>, on: Boolean): Boolean = !key.key.startsWith("lab.") || on
}
