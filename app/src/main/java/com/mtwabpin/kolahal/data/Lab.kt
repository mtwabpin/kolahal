// LAST_UPDATED: [2026-12-20 Sun 17:06]
// REVIEWED: no
package com.mtwabpin.kolahal.data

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
     * A Lab feature: its [row] on Settings' Lab page, none for one with a switch of its own there ([switched]), and the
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

        /**
         * The quick menu: a button on home, in both styles, that opens a ring of screens, commands, aliases and scripts.
         * Its switch ([Keys.LAB_QUICK_MENU]) is on the Lab page, in place of a row ([switched]).
         */
        QUICK_MENU(null, Build.VERSION_CODES.P),

        /**
         * The Apps page: a page of home with every app, A–Z, in the GUI style only. Its switch ([Keys.LAB_APPS_PAGE])
         * is on the Lab page, with its layout ([Keys.LAB_APPS_LAYOUT]) under it while it is on.
         */
        APPS_PAGE(null, Build.VERSION_CODES.P),
    }

    /** Whether Lab is on in [config]. */
    fun on(config: Config): Boolean = config[Keys.LAB_ON]

    /** Whether [feature] is on: Lab is, and this Android is new enough. */
    fun has(config: Config, feature: Feature): Boolean = has(on(config), feature, Build.VERSION.SDK_INT)

    /** The same, with Lab [on] or off, on Android [sdk]. */
    fun has(on: Boolean, feature: Feature, sdk: Int): Boolean = on && sdk >= feature.minSdk

    /** The features turned on and off by a switch of their own on the Lab page, which have no row of their own there. */
    val switched: Set<Feature> = Feature.entries.filter { it.row == null }.toSet()

    /** Whether the quick menu shows on home: Lab is on, and so is its switch ([Keys.LAB_QUICK_MENU]). */
    fun quickMenu(config: Config): Boolean = has(config, Feature.QUICK_MENU) && config[Keys.LAB_QUICK_MENU]

    /**
     * Whether home has the Apps page: Lab is on, so is its switch ([Keys.LAB_APPS_PAGE]), and home is in the GUI style.
     * In the TTY style it isn't there, switched on or not.
     */
    fun appsPage(config: Config): Boolean =
        appsPage(on(config), config[Keys.LAB_APPS_PAGE], HomeStyles.ttyNow(config), Build.VERSION.SDK_INT)

    /** The same, with Lab [on] or off, its [switch] on or off, home in the TTY style or not ([tty]), on Android [sdk]. */
    fun appsPage(on: Boolean, switch: Boolean, tty: Boolean, sdk: Int): Boolean =
        has(on, Feature.APPS_PAGE, sdk) && switch && !tty

    /**
     * The features that are on in [config], in order, as the commands see them (`LabCommands`): one with a switch of
     * its own ([switched]) only while that switch is on too.
     */
    fun features(config: Config): List<Feature> = features(on(config), Build.VERSION.SDK_INT).filter {
        when (it) {
            Feature.QUICK_MENU -> config[Keys.LAB_QUICK_MENU]
            Feature.APPS_PAGE -> config[Keys.LAB_APPS_PAGE]
            Feature.PICTURE, Feature.HAPTICS -> true
        }
    }

    /** The features that are on, in order: Settings' Lab page has a row for each but the [switched] ones. */
    fun features(on: Boolean, sdk: Int): List<Feature> = Feature.entries.filter { has(on, it, sdk) }

    /** Whether `config`, completion and Settings show the setting [key] while Lab is [on]: all but the `lab.` ones while it is off. */
    fun shows(key: ConfigKey<*>, on: Boolean): Boolean = !key.key.startsWith("lab.") || on
}
