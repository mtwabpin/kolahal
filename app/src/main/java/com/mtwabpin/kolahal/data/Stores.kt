// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.content.Context
import android.content.SharedPreferences

/**
 * The value that [read] gets from the file, or null when what is stored there is of another kind: Android throws then.
 * Only an edited backup brings such a value, onto a phone that didn't have the key yet ([FullBackup] leaves it out
 * of the others), and one bad value must not stop what reads the whole file, such as the app list.
 */
internal fun <T> SharedPreferences.readOrNull(read: SharedPreferences.() -> T?): T? = try {
    read()
} catch (_: ClassCastException) {
    null
}

/**
 * Every preferences file and key-value scope Kolahal keeps, and where each one travels. Code opens a
 * preferences file only through [Prefs.open], and names a scope only by a constant here, so a new one
 * can't be added without saying where it goes. StoresTest checks that, and that the backup rules in
 * res/xml say the same as this list.
 */
object Stores {
    /**
     * A preferences file.
     * - [inBackup]: copied as it is into Kolahal's own backup file ([FullBackup]). Some others travel there
     *   in a readable section of their own instead ([Backup]: widgets, the script folder's scripts).
     * - [toCloud]: in Android's cloud backup. The others are excluded in data_extraction_rules.xml
     *   (cloud-backup) and backup_rules.xml (Android 11 and older).
     * - [toNewPhone]: in a transfer from your old phone, over a cable or Wi-Fi. The others are excluded
     *   in data_extraction_rules.xml (device-transfer).
     */
    class Prefs internal constructor(
        val name: String,
        val inBackup: Boolean,
        val toCloud: Boolean = true,
        val toNewPhone: Boolean = true
    ) {
        fun open(context: Context): SharedPreferences =
            context.getSharedPreferences(name, Context.MODE_PRIVATE)

        override fun toString() = name
    }

    /** Settings (`config`). */
    val CONFIG = Prefs("config", inBackup = true)
    val ALIASES = Prefs("aliases", inBackup = true)

    /** Hidden apps, labels, pins. Those of a private space's apps are in [PRIVATE_APPS]. */
    val APPS = Prefs("apps", inBackup = true)

    /** The same for the apps of a private space ([com.mtwabpin.kolahal.apps.AppPrefs]): their names are not for the cloud, nor for a backup file. */
    val PRIVATE_APPS = Prefs("private_apps", inBackup = false, toCloud = false)

    /** Which apps you open and when: not for the cloud. */
    val APP_USAGE = Prefs("app_usage", inBackup = true, toCloud = false)

    /** Which apps are muted: not for the cloud. */
    val NOTIF_PREFS = Prefs("notif_prefs", inBackup = true, toCloud = false)

    /**
     * What the plugins from the library that came with Kolahal until 1.15 were installed as. Empty since: they are in
     * [SCRIPT_CATALOG] ([com.mtwabpin.kolahal.script.LibraryTakeover]). An older backup still has them.
     */
    val SCRIPT_LIBRARY = Prefs("script_library", inBackup = true)

    /** What each plugin from Get plugins was installed as, and when each source's list was read ([com.mtwabpin.kolahal.script.ScriptCatalog]). */
    val SCRIPT_CATALOG = Prefs("script_catalog", inBackup = true)

    /** Where the shaders from Get shaders came from ([com.mtwabpin.kolahal.shader.ShaderStore]). */
    val SHADER_CATALOG = Prefs("shader_catalog", inBackup = true)

    /** What shaders' parameters are set to ([com.mtwabpin.kolahal.shader.ShaderParams]). */
    val SHADER_PARAMS = Prefs("shader_params", inBackup = true)

    /** The words that play one-off shaders ([com.mtwabpin.kolahal.shader.ShaderWords]): names, so not for the cloud. */
    val SHADER_WORDS = Prefs("shader_words", inBackup = true, toCloud = false)

    /** The rules of `when` ([com.mtwabpin.kolahal.rules.RuleStore]): they name apps and words you wait for, so not for the cloud. */
    val RULES = Prefs("rules", inBackup = true, toCloud = false)

    /** The live wallpaper's shader ([com.mtwabpin.kolahal.shader.WallpaperChoice]). */
    val WALLPAPER_SHADER = Prefs("wallpaper_shader", inBackup = true)

    /** The sources added to Get plugins: a backup has them in a section of their own, added to what is here. */
    val SCRIPT_SOURCES = Prefs("script_sources", inBackup = false)

    /** Home's own state: the first run's tour, one-time moves, the pinned status lines. */
    val LAUNCHER = Prefs("launcher", inBackup = true)

    /** In [LAUNCHER]: the first start is over, or there was one before an update or a restore. */
    const val INTRO_SHOWN = "intro_shown"

    /** The Play build's picked contacts: names and numbers stay on the phone. */
    val PICKED_CONTACTS = Prefs("picked_contacts", inBackup = false, toCloud = false)

    /** `wallpaper theme`'s wallpaper id: another phone's same number is someone's own wallpaper. */
    val WALLPAPER_MATCH =
        Prefs("wallpaper_match", inBackup = false, toCloud = false, toNewPhone = false)

    /** Crash reports belong to this phone. */
    val CRASH = Prefs("crash", inBackup = false, toCloud = false, toNewPhone = false)

    /** The boot that `@on boot` last fired for: restored from a backup, an older one would look like a new boot. */
    val TRIGGERS = Prefs("triggers", inBackup = false)
    val DAILY_SCHEDULE = Prefs("daily_schedule", inBackup = false)

    /** The picked script folder: a storage permission, which doesn't move. */
    val SCRIPT_FOLDER = Prefs("script_folder", inBackup = false)

    /** Whether this phone's plugins from that library were recorded anew ([com.mtwabpin.kolahal.script.LibraryTakeover]). A new phone does it for what comes from the old one. */
    val LIBRARY_UPDATES = Prefs("library_updates", inBackup = false)

    /** The widgets placed: a backup has them in a section of their own. */
    val WIDGETS = Prefs("widgets", inBackup = false)
    val TIPS = Prefs("tips", inBackup = false)
    val SCRIPTS_PAGE = Prefs("scripts_page", inBackup = false)
    val AUTO_BACKUP = Prefs("auto_backup", inBackup = false)
    val REMINDERS = Prefs("reminders", inBackup = false)

    /**
     * The text editor's recent files: their addresses, with storage permissions that don't move.
     * The names say what you work on, so they stay on this phone.
     */
    val EDITOR = Prefs("editor", inBackup = false, toCloud = false, toNewPhone = false)

    /** The app that played last, for the Now playing card: which app you listen with is not for the cloud. */
    val MEDIA = Prefs("media", inBackup = false, toCloud = false)

    /**
     * Whether `scramble` is on, and its seed ([HomeScramble]): how this phone shows home now, not a
     * setting. Never in a backup, the cloud or a new phone.
     */
    val SCRAMBLE = Prefs("scramble", inBackup = false, toCloud = false, toNewPhone = false)

    /** The plugin whose status line `follow` shows as a notification ([com.mtwabpin.kolahal.script.LineFollower]): until a restart of this phone. */
    val FOLLOW = Prefs("follow", inBackup = false, toCloud = false, toNewPhone = false)

    val PREFS = listOf(
        CONFIG,
        ALIASES,
        APPS,
        PRIVATE_APPS,
        APP_USAGE,
        NOTIF_PREFS,
        SCRIPT_LIBRARY,
        SCRIPT_CATALOG,
        SHADER_CATALOG,
        SHADER_PARAMS,
        SHADER_WORDS,
        RULES,
        WALLPAPER_SHADER,
        SCRIPT_SOURCES,
        LAUNCHER,
        PICKED_CONTACTS,
        WALLPAPER_MATCH,
        CRASH,
        TRIGGERS,
        DAILY_SCHEDULE,
        SCRIPT_FOLDER,
        LIBRARY_UPDATES,
        WIDGETS,
        TIPS,
        SCRIPTS_PAGE,
        AUTO_BACKUP,
        REMINDERS,
        EDITOR,
        MEDIA,
        SCRAMBLE,
        FOLLOW,
    )

    // Key-value scopes ([KvStore]), all in kolahal.db. The database stays out of the cloud and goes to a new phone.
    // In a backup file, a scope goes as it is, except those below that say otherwise.

    /** The last call seen. This phone only. */
    const val CALLS = "calls"

    /** The apps seen: another phone's list would log every app as installed or updated. This phone only. */
    const val PACKAGES = "packages"

    /** Daily notes of the scripts' and start-up's work ([Quietly], ScriptWorker). This phone only. */
    const val WORKER = "worker"

    /** Settings copied for the :script process ([SharedSettings]). This phone only. */
    const val SHARED_SETTINGS = "shared-settings"

    /** The copy of recent notifications kept for scripts. This phone only. */
    const val NOTIFICATIONS_MIRROR = "system"

    /** Which install wrote the database ([ThisInstall]). This phone only. */
    const val INSTALL = "install"

    /**
     * What each placed script widget shows, by the widget's key ([com.mtwabpin.kolahal.widgets.WidgetRef.key]:
     * `weather`, `weather#2`): the checked description as JSON
     * ([com.mtwabpin.kolahal.widgets.WidgetStates]). A run makes it again, and it may hold private text. This phone only.
     */
    const val WIDGET = "widget"

    /** When a widget's content was set, when a run was last tried, and its last error, by the widget's key. This phone only. */
    const val WIDGET_META = "widget.meta"

    /**
     * Which widgets of each script are on the widgets page, by script name: a list of their ids
     * ([com.mtwabpin.kolahal.widgets.PlacedIds]). It is a copy of the placed list, for the `:script`
     * process, which can't see the list. The list is in [WIDGETS] and writes this again at start. This phone only.
     */
    const val WIDGET_PLACED = "widget.placed"

    /** Scripts' status lines, by script name. */
    const val STATUS = "status"

    /** What a status line shows besides its text, by script name. */
    const val STATUS_EXTRAS = "status.extra"

    /** The values that scripts give shaders, by script name ([com.mtwabpin.kolahal.shader.ShaderValues]). A run makes them again. This phone only. */
    const val SHADER_VALUES = "shader.values"

    /** The one-off shader that a script asked for, until home takes it ([com.mtwabpin.kolahal.shader.ShaderPlay]). This phone only. */
    const val SHADER_PLAY = "shader.play"

    /**
     * The folder each plugin has for its files, by the plugin's id ([com.mtwabpin.kolahal.script.PluginFolders]), and a
     * copy of where Kolahal keeps plugins and backups, for the `:script` process. Storage permissions don't move. This phone only.
     */
    const val PLUGIN_FOLDERS = "plugin.folders"

    /**
     * Which version of its files belongs to the code of each plugin with modules, by the plugin's name
     * ([com.mtwabpin.kolahal.script.PluginPack.note]). The files are this phone's. This phone only.
     */
    const val PLUGIN_FILES = "plugin.files"

    /**
     * The Assistant's conversations ([com.mtwabpin.kolahal.assistant.ConversationStore]): what you asked and
     * what came back, kept only while `assistant.history` is on. This phone only.
     */
    const val ASSISTANT = "assistant"

    /** Exchange rates for `fx`. */
    const val FX = "fx"

    /** Unlocks counted without Usage Access, by day ([com.mtwabpin.kolahal.unlock.UnlockCounter]). */
    const val UNLOCKS = "unlocks"

    /** The log's marks ([LogMarks]): line ids that go with the lines, in a backup and to a new phone. */
    const val LOG_MARKS = "log-marks"

    /** The Todo list's choices that go with the todos: its sort ([com.mtwabpin.kolahal.productivity.TodoStore.sort]). In a backup. */
    const val TODO_LIST = "todos"

    /** A script's own store (`store`, `rss.fresh`): "script:<id>". A backup keys it by the script's name, as ids differ between phones. */
    const val SCRIPT_PREFIX = "script:"

    /** The store of `lua` and `js` lines typed at the prompt. It has a script's limits, and goes into a backup as it is. */
    const val PROMPT = "repl"

    /** A script's secret values: "secret:<name>". Never in a backup. */
    const val SECRET_PREFIX = "secret:"

    /**
     * A script's option values: "option:<name>". What you set for one of its further widgets only
     * is in a scope of its own: "option:<name>#2" ([com.mtwabpin.kolahal.script.ScriptOptions]).
     */
    const val OPTION_PREFIX = "option:"

    /**
     * The scopes about this phone. They don't go into a backup, and a restore keeps this phone's. If a
     * backup file holds them, they are skipped. A transfer to a new phone copies them, so [ThisInstall]
     * clears them there.
     */
    val THIS_PHONE = listOf(
        CALLS,
        PACKAGES,
        WORKER,
        SHARED_SETTINGS,
        NOTIFICATIONS_MIRROR,
        INSTALL,
        WIDGET,
        WIDGET_META,
        WIDGET_PLACED,
        SHADER_VALUES,
        SHADER_PLAY,
        PLUGIN_FOLDERS,
        PLUGIN_FILES,
        ASSISTANT,
    )

    val SCOPES = THIS_PHONE + listOf(STATUS, STATUS_EXTRAS, FX, UNLOCKS, LOG_MARKS, TODO_LIST, PROMPT)
}
