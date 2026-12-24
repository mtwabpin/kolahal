// LAST_UPDATED: [2026-12-25 Fri 00:54]
// REVIEWED: no
package com.mtwabpin.kolahal.data

import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mtwabpin.kolahal.shader.Shaders

/**
 * Lab: features that aren't finished, which may change or go. It is off until it is turned on ([Keys.LAB_ON]):
 * Settings → About → Version tapped 8 times (`LabTaps`), or `config set lab.on on` typed in full. While it is
 * off nothing of it shows: no Settings page, no rows, commands, completions or help, and the `lab.` settings themselves are
 * left out of `config`, completion and Settings search ([shows]). The words a feature adds to a command
 * (`LabCommands`) show and work only while that feature is on ([features]).
 *
 * The one place that says whether a Lab feature is on: [has]. A new feature is one more [Feature]: give it a
 * [Switch], and it is off until its switch on the Lab page is turned on. Its setting, its row, its title and its
 * place in `config` come from there.
 */
object Lab {
    /** A Lab feature's row on Settings' Lab page: what it is ([title]) and where to find it ([subtitle]). */
    class Row(val title: String, val subtitle: String)

    /**
     * A Lab feature's own switch on Settings' Lab page: the setting `lab.<name>` ([key]), off by default, with its
     * [title] and, in a line, what it does ([help]).
     */
    class Switch(name: String, val title: String, help: String) {
        val key: ConfigKey.Bool = ConfigKey.Bool("lab.$name", false, help)
    }

    /**
     * A Lab feature. On Settings' Lab page it has either a [row] that leads to it, or a [switch] of its own.
     * - [minSdk]: the oldest Android it works on. On an older one it doesn't show, even with Lab on.
     * - [settings]: other settings that belong to it. `config`, completion and Settings leave them out while it is off.
     */
    enum class Feature(
        val row: Row? = null,
        val minSdk: Int = Build.VERSION_CODES.P,
        val switch: Switch? = null,
        val settings: Set<String> = emptySet(),
    ) {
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

        /** The quick menu: a button in a bottom corner of home, in both styles, that opens a ring of screens, commands, aliases and scripts. */
        QUICK_MENU(
            switch = Switch(
                "quick-menu",
                "Quick menu",
                "A button in a bottom corner of home that opens a ring of screens, commands, aliases and plugins.\nTap it, or press it and slide to one",
            ),
        ),

        /** `reply`, and Reply and the notification's own buttons in the sheet of a notification's line (`ReplyCommands`, in terminal). */
        REPLY(
            switch = Switch(
                "reply",
                "Reply to messages",
                "Answer a message from the prompt with reply, through its notification.\nTap and hold a notification's line for Reply and the notification's own buttons",
            ),
        ),

        /** Select lines in the sheet of a log line, then taps pick more, to copy, star or delete together (`PickedLines`, in terminal). */
        PICK_LINES(
            switch = Switch(
                "pick-lines",
                "Select several lines",
                "Tap and hold a line in the log, then Select lines, and tap more lines.\nCopy, star or delete them together",
            ),
        ),

        /** A tap on the line that names a day in the log opens a calendar of the days with lines, and the log goes to one (`LogDays`, in terminal). */
        LOG_DAYS(
            switch = Switch(
                "log-days",
                "Go to a day in the log",
                "Tap the line that names a day in the log, such as Yesterday, to pick another day.\nThe log goes to its first line",
            ),
        ),

        /** `undo`: the last change made by a command or in Settings is taken back ([Changes], and `LastChange`, in terminal). */
        UNDO(
            switch = Switch(
                "undo",
                "Undo a change",
                "Type undo to take back the last change to a setting, a hidden or renamed app, or an alias, and undo again to put it back.\nIt says what it took back. Kolahal remembers one change, until it restarts",
            ),
        ),

        /** `open -`: the app opened before the last one, as `cd -` ([com.mtwabpin.kolahal.apps.PreviousApp]). */
        OPEN_LAST(
            switch = Switch(
                "open-last",
                "Go back to the last app",
                "Type open - to return to the app you opened before the last one, and again to switch between the two.\nOnly apps you open from Kolahal count",
            ),
        ),

        /** `mute <app> <time>` and `unmute`: an app's notifications stay out of the log for a while ([com.mtwabpin.kolahal.notifications.MuteTime]). */
        MUTE_FOR(
            switch = Switch(
                "mute-for",
                "Mute an app for a while",
                "Type mute, an app and a time, as mute whatsapp 1h or mute whatsapp tomorrow, to keep its notifications out of the log until then.\nIt ends by itself, and unmute ends it sooner. The notifications still show in Android",
            ),
        ),

        /** The Later group in the sheet of a log line: a reminder or a todo of the line (`LineLater`, in terminal). */
        REMIND_LINE(
            switch = Switch(
                "remind-line",
                "Remind me of this line",
                "Tap and hold a notification, a feed item, a link or a result in the log to be reminded of it later, or to add it to your todos.\nThe reminder or todo has the line's text, a message's too. Like your others, it is in backups, and plugins you allow to read reminders or todos see it",
            ),
        ),

        /** `/@yesterday`, `/@links` and the chips over the prompt while the log is searched ([com.mtwabpin.kolahal.commands.LogQuery]). */
        LOG_SEARCH(
            switch = Switch(
                "log-search",
                "Search the log by day and kind",
                "While you search with /, chips over the prompt narrow it to a day, links, starred lines or a kind.\nTyped, they are @yesterday, @fri, @12dec, @links",
            ),
        ),

        /** Reminders and todos among the calendar's events: `agenda`, the Agenda screen and the Agenda card ([com.mtwabpin.kolahal.productivity.DayPlan]). */
        AGENDA(
            switch = Switch(
                "agenda",
                "Reminders and todos in the agenda",
                "The agenda command, the Agenda screen and new Agenda widgets show reminders, and todos with a due day, among the events.\nAn Agenda widget you have already has a switch for them in its settings",
            ),
            settings = setOf("agenda.todos"),
        ),

        /** A typed line that matches nothing can become a reminder, a todo, a note or a search (`SaveLine`, in terminal). */
        SAVE_LINE(
            switch = Switch(
                "save-line",
                "Save a typed line",
                "A line that is no command and no app can be saved as a reminder, a todo or a note, or searched for on the web",
            ),
        ),

        /** An app's own shortcuts among the suggestions ([com.mtwabpin.kolahal.apps.ShortcutSearch]). */
        APP_SHORTCUTS(
            switch = Switch(
                "app-shortcuts",
                "App shortcuts as you type",
                "The suggestions have apps' own shortcuts, as New tab of a browser.\nA tap starts one. Kolahal must be the default launcher",
            ),
        ),

        /** A shader and a few plugins that go together, installed at once ([com.mtwabpin.kolahal.script.StarterSet]). */
        STARTER_SETS(
            switch = Switch(
                "starter-sets",
                "Starter sets",
                "A shader and a few plugins that go together, installed in one tap.\nThey are at the top of Get more",
            ),
        ),

        /**
         * Answers to a line without a command (`5 km in mi`, `days until 14 march`), and more ways to write a time, a sum, a pipe
         * and what other commands take ([com.mtwabpin.kolahal.commands.Answers]).
         */
        ANSWERS(
            switch = Switch(
                "answers",
                "Answers, and more ways to type",
                "Type 5 km in mi, 20% off 80 or days until 14 march, without a command.\nremind, todo, timer, alarm, agenda, usage, date, = and pipes take more ways to write things",
            ),
        ),

        /** Cards that use their room better: nothing cut that has room, no half-empty card (`cardLayouts`, in ui.widgets). */
        CARD_LAYOUTS(
            switch = Switch(
                "card-layouts",
                "Card layouts",
                "Widgets cut fewer words and use the empty room on a card: larger numbers, a second line, how many events are left out.\nThe widgets themselves stay the same",
            ),
        ),

        /** The settings for all feeds on a page of Settings, in place of the end of the Feeds tab. */
        FEEDS_PAGE(
            switch = Switch(
                "feeds-page",
                "Feeds settings page",
                "The settings for all feeds are on Settings → Feeds.\nA gear on the Feeds tab opens it, and the tab has only the feeds",
            ),
        ),

        /** New lines by app: chips over the prompt that say which sources wrote to the log while you were away (`NewSources`, in terminal). */
        NEW_LINES(
            switch = Switch(
                "new-lines",
                "New lines by app",
                "Chips over the prompt when you come back to new lines from two or more sources.\nTap one to show only its lines, and again to show them all.\nThey go with your next command",
            ),
        ),

        /** Find what you saved: the suggestions show the todos, notes and contacts that hold the word being typed (`SavedSearch`, in terminal). */
        FIND_SAVED(
            switch = Switch(
                "find-saved",
                "Find what you saved",
                "Suggestions also show your todos, notes and contacts with the word you type, from three letters.\nThey can be read by anyone who sees the screen as you type",
            ),
        ),

        /** Learn commands: `help learn`, one command at a time with a line to try (`Lessons`, in terminal). */
        LEARN(
            switch = Switch(
                "learn",
                "Learn commands",
                "help learn shows one command and a line to try.\nOnce you have run it, the next one follows.\nThe commands you typed before are skipped",
            ),
        ),

        /** Safety copy: a weekly copy of kolahal.db without the log, on the phone, for when it is damaged ([SafetyCopy]). */
        SAFETY_COPY(
            switch = Switch(
                "safety-copy",
                "Safety copy",
                "Once a week, while the phone charges and is idle, Kolahal copies its database without the log.\nIf the database is ever damaged, the log offers the copy.\nThe copies stay on the phone, so they don't replace a backup. Turning this off deletes them",
            ),
        ),
    }

    /** The features with a switch of their own, in the order of the Lab page. */
    val SWITCHES: List<Switch> = Feature.entries.mapNotNull { it.switch }

    /** The feature that a setting outside `lab.` belongs to ([Feature.settings]). */
    private val OWNER: Map<String, Feature> = Feature.entries.flatMap { f -> f.settings.map { it to f } }.toMap()

    /**
     * The features that are on now ([features]). [Config] keeps it, so that code with no settings at hand can ask ([has]):
     * the parser of a command line, a card. It is snapshot state: a screen that asks is drawn again when a switch changes.
     * Only home's process has the settings: in the others, where plugins run, none is on.
     */
    var now: Set<Feature> by mutableStateOf(emptySet())
        internal set

    /**
     * Keeps what [read] gives as the features that are on ([now]). One at a time: two settings changed at once, on two
     * threads, each read them here, so what was read first never stands over what was read after it.
     */
    internal fun follow(read: () -> Set<Feature>) = synchronized(this) { now = read() }

    /** Whether [feature] is on now. */
    fun has(feature: Feature): Boolean = feature in now

    /** Whether Lab is on in [config]. */
    fun on(config: Config): Boolean = config[Keys.LAB_ON]

    /** Whether [feature] is on: Lab is, this Android is new enough, and its switch is on when it has one. */
    fun has(config: Config, feature: Feature): Boolean =
        has(on(config), feature, Build.VERSION.SDK_INT) && feature.switch?.let { config[it.key] } != false

    /** Whether Lab offers [feature], its switch aside: with Lab [on] or off, on Android [sdk]. */
    fun has(on: Boolean, feature: Feature, sdk: Int): Boolean = on && sdk >= feature.minSdk

    /** The features that are on in [config], in order ([has]), as the commands see them (`LabCommands`). */
    fun features(config: Config): List<Feature> = Feature.entries.filter { has(config, it) }

    /** The features Lab offers, in order: Settings' Lab page has a row for each that has a [Feature.row], and a switch for the others. */
    fun features(on: Boolean, sdk: Int): List<Feature> = Feature.entries.filter { has(on, it, sdk) }

    /**
     * Whether `config`, completion and Settings show the setting [key]: not a `lab.` one while Lab is off, nor one
     * that belongs to a feature that is off ([Feature.settings]).
     */
    fun shows(key: ConfigKey<*>, config: Config): Boolean = shows(key, on(config)) { has(config, it) }

    /** The same, with Lab [on] or off, and [has] for whether a feature is on. */
    fun shows(key: ConfigKey<*>, on: Boolean, has: (Feature) -> Boolean): Boolean =
        if (key.key.startsWith("lab.")) on else OWNER[key.key]?.let(has) ?: true

    /**
     * The setting that `config` knows by [name], or null. A `lab.` one typed in full is known while Lab is off too:
     * that turns it on. One of a feature that is off isn't ([Feature.settings]).
     */
    fun setting(name: String, config: Config): ConfigKey<*>? =
        Keys.byName(name)?.takeIf { key -> OWNER[key.key]?.let { has(config, it) } ?: true }
}
