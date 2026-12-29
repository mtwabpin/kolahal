// REVIEWED: no
package com.mtwabpin.kolahal.commands

import com.mtwabpin.kolahal.data.Lab
import com.mtwabpin.kolahal.rules.RuleKind

/**
 * Every built-in command, with:
 * - its usage, its help, and what the `help` list and `help <command>` show ([COMMANDS], [CommandSpec]);
 * - its place in `help` ([HELP_SECTIONS]);
 * - which build has it ([FEATURE_COMMANDS]; `update` is in every build, with [updateSpec]'s text for the build);
 * - whether it is offered at all ([HIDDEN]);
 * - which home style offers it ([TtyCommands]).
 *
 * `CommandProcessor` (in terminal) runs the commands. Each one's other names and whether it is sensitive are in its entry ([CommandSpec]).
 * Each list has one entry per line, so that two new commands added at once don't conflict.
 */
object CommandCatalog {
    /** The commands without what Lab's features add or change: [COMMANDS] has it while they are on. */
    private val SPECS: List<CommandSpec> = listOf(
        CommandSpec(
            "help",
            // Not `learn`, which more words follow: a line that ends a usage runs as you type it.
            "help [<command>|<words>]",
            "Show this list, or just one command",
            short = "This list",
            args = "<command> · <what it does> · learn",
            uses = listOf(
                "help" to "every command",
                "help <command>" to "one command in full",
                "help flashlight" to "the commands about something",
                "help learn [next|list|<command>]" to "one command at a time, with a line to try",
            ),
            aka = listOf("?"),
            sensitive = false
        ),
        // Offered to nobody ([HIDDEN]): it runs only when typed in full. `help skill.md` typed in full shows this.
        CommandSpec(
            "skill.md",
            "skill.md [shaders|widgets]",
            "Copy a guide for an AI assistant on how to write plugins and shaders for Kolahal: paste it into the assistant, then say what to build. With shaders or widgets, a shorter guide for just that",
            short = "Copy the guide for an AI assistant",
            args = "shaders · widgets",
            uses = SkillText.Guide.entries.map { it.command to SkillText.about(it) },
            sensitive = true,
        ),
        *ControlSpecs.SPECS.toTypedArray(),
        CommandSpec(
            "apps",
            "apps [work|personal|private|hidden] [-l|-a]",
            "App grid (-l: one per line, -a: hidden apps too)",
            short = "Your apps as a grid",
            args = "work · personal · private · hidden · -l · -a",
            uses = listOf(
                "apps" to "your apps as a grid",
                "apps work" to "only the work profile's apps",
                "apps personal" to "only the personal apps",
                "apps private" to "only the private space's apps",
                "apps hidden" to "only the hidden apps",
                "apps -l" to "one app per line",
                "apps -a" to "hidden apps too",
            ),
            aka = listOf("ls"),
            sensitive = false,
        ),
        CommandSpec(
            "open",
            "open <app>[:shortcut] [-w|-p|-s]",
            "Launch an app or one of its shortcuts",
            short = "Open an app or shortcut",
            args = "<app>[:shortcut] · -w · -p · -s",
            aka = listOf("launch"),
            sensitive = false
        ),
        CommandSpec(
            "shortcuts",
            "shortcuts <app>",
            "An app's launcher shortcuts",
            short = "An app's shortcuts",
            args = "<app>",
            sensitive = false
        ),
        CommandSpec(
            "activity",
            "activity <app> [<name>]",
            "List an app's activities, or open one: a screen without an icon",
            short = "Any screen of an app",
            args = "<app> [<name>]",
            uses = listOf(
                "activity <app>" to "the screens other apps may open; tap one to open it",
                "activity <app> <name>" to "open one by its name or class, for an alias",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "info",
            "info <app> [-w]",
            "Open app info",
            short = "An app's info page",
            args = "<app> · -w",
            sensitive = true
        ),
        CommandSpec(
            "uninstall",
            "uninstall <app> [-w]",
            "Uninstall an app",
            short = "Uninstall an app",
            args = "<app> · -w",
            sensitive = true
        ),
        CommandSpec(
            "work", "work [on|off|status]", "Pause / resume the work profile",
            short = "Pause the work profile", args = "on · off · status",
            uses = listOf(
                "work" to "whether it is on or paused",
                "work on" to "resume the work profile",
                "work off" to "pause it",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "private", "private [on|off|status]", "Lock / unlock private space",
            short = "Lock private space", args = "on · off · status",
            uses = listOf(
                "private" to "whether it is unlocked or locked",
                "private on" to "unlock private space",
                "private off" to "lock it",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "unlocks",
            "unlocks [<days> | yesterday | week | month]",
            "Unlock counts; week and month as a chart",
            short = "Unlock counts",
            args = "<days> · yesterday · week · month",
            sensitive = false
        ),
        CommandSpec(
            "fetch",
            "fetch",
            "This phone and Kolahal at a glance, fastfetch style",
            short = "This phone at a glance",
            aka = listOf("neofetch", "fastfetch"),
            sensitive = false
        ),
        CommandSpec(
            "source",
            "source",
            "Open Kolahal's source code on GitHub",
            short = "Source code on GitHub",
            sensitive = true
        ),
        CommandSpec(
            "wallpaper",
            "wallpaper [theme|shader <name>|live]",
            "What your wallpaper is, and what it can become. theme: a plain wallpaper in your theme's color, so your wallpaper doesn't flash when you swipe home. shader: a shader as your live wallpaper. live: Android's list of live wallpapers",
            short = "Your wallpaper",
            args = "theme · shader <name> · live",
            uses = listOf(
                "wallpaper" to "what your wallpaper is: your own, the theme's color or a shader; then what it can become, to tap",
                "wallpaper theme" to "a plain wallpaper in your theme's color, which follows the theme, so your wallpaper doesn't flash when you swipe home",
                "wallpaper shader <name>" to "a shader as your live wallpaper: Android's preview opens, for the home screen, the lock screen or both",
                "wallpaper live" to "Android's own list of live wallpapers, for a phone whose wallpaper settings don't link to it",
            ),
            sensitive = true
        ),
        CommandSpec(
            "plugin",
            "plugin <sub> <name>",
            "Subcommands: ls get sources source new edit run every at notify widget page on off access allow deny pin unpin secret set data triggers mv rm cat diff pictures dir export import",
            short = "Manage plugins",
            args = "ls · get · sources · source · new · edit · run · every · at · notify · widget · page · on · off · access · allow · deny · pin · unpin · secret · set · data · triggers · mv · rm · cat · diff · pictures · dir · export · import",
            uses = listOf(
                "plugin ls" to "your plugins, with timers and last results",
                "plugin get [<name> …]" to "shared plugins, or install or update those you name",
                "plugin get <name> --replace" to "install it over a copy you edited",
                "plugin sources" to "where Get plugins reads from",
                "plugin source add <owner/name>" to "add a plugins repository",
                "plugin source rm <name>" to "remove a source",
                "plugin new <name> [<template>]" to "a new plugin, from a template",
                "plugin edit <name>" to "open the editor",
                "plugin run <name> [<words>]" to "run it now",
                "plugin cat <name>" to "print its code",
                "plugin diff <name>" to "compare it with the shared version",
                "plugin pictures <name>" to "make pictures of it, to share with it",
                "plugin every <name> <15m|off>" to "run it on a timer",
                "plugin at <name> <HH:mm|off>" to "run it at times each day",
                "plugin notify <name> on|off" to "let it notify you, or not",
                "plugin widget <name> on|off" to "offer its widget, or not",
                "plugin page <name> on|off" to "open its page, or write to the log",
                "plugin on|off <name> …" to "turn one or more on or off",
                "plugin triggers" to "plugins that run on events",
                "plugin access <name>" to "what it may use",
                "plugin allow|deny <name> <what>" to "turn one access on or off",
                "plugin pin|unpin <name> …" to "its status line at the top, or not",
                "plugin secret <name> [<NAME>]" to "its secrets, or set one; --clear after it deletes it",
                "plugin set <name> [<option> <value>]" to "its options, or set one; --reset for the value is its default",
                "plugin data <name> [clear]" to "what it keeps, or clear it",
                "plugin mv <name> <new-name>" to "rename it",
                "plugin rm <name> …" to "delete one or more, with their data",
                "plugin dir" to "pick the sync folder",
                "plugin export" to "write every plugin to the folder",
                "plugin import" to "read the plugins back from the folder",
            ),
            aka = listOf("script"),
            sensitive = true,
        ),
        CommandSpec(
            "=",
            "= <expr>",
            "Calculator · = 15% of 80 · = 5 km in mi · = 5 ft 10 in in cm · = 100 usd in eur",
            short = "Calculator",
            args = "15% of 80 · 5 km in mi · 100 usd in eur",
            sensitive = true
        ),
        CommandSpec(
            "lua",
            "lua <code>",
            "Evaluate Lua 5.4",
            short = "Run Lua",
            args = "<code>",
            sensitive = true
        ),
        CommandSpec(
            "js",
            "js <code>",
            "Evaluate JavaScript (QuickJS)",
            short = "Run JavaScript",
            args = "<code>",
            sensitive = true
        ),
        CommandSpec(
            "api",
            "api [lua|js]",
            "Open the plugin API reference the plugin editor shows: functions, directives, widget and log examples, and icons. Lua by default, js for JavaScript. A tap copies an entry",
            short = "Plugin API reference",
            args = "lua · js",
            uses = listOf(
                "api" to "the reference for Lua",
                "api js" to "the reference for JavaScript",
            ),
            sensitive = false,
        ),
        CommandSpec(
            "rss",
            "rss <url>",
            "Fetch a feed into the log once",
            short = "Read a feed once",
            args = "<url>",
            sensitive = true
        ),
        CommandSpec(
            "feed",
            "feed [add <url> [<interval>]|url <id> <url>|ls|rm|fetch|read|all|open|notify|history|every|tag|untag|on|off] [<id>|#tag]",
            "RSS/Atom subscriptions with unread counts (no args: text list)",
            short = "Your feeds, with unread",
            args = "add <url> [<interval>] · ls · rm · fetch · read · all · open · notify · history · every · tag · untag · on · off · url <id> <url>",
            uses = listOf(
                "feed" to "your feeds, in the Feeds tab's order, with unread counts",
                "feed #<tag>" to "the ones with that tag",
                "feed add <url> [<2h>]" to "subscribe, and fetch it now (then every hour, or as given)",
                "feed url <id> <url>" to "change a feed's address",
                "feed rm <id> …" to "unsubscribe, and delete the unsaved items",
                "feed fetch [<id> …]" to "check for new items now",
                "feed read [<id>]" to "unread items, then mark them read",
                "feed all [<id>]" to "the newest items, read or not",
                "feed open [<id>]" to "open up to 5 unread items in the browser",
                "feed read #<tag>" to "only the feeds with that tag (also with all, open and fetch)",
                "feed tag <id> <tag>" to "tag a feed",
                "feed untag <id> <tag>" to "take a tag away",
                "feed notify <id> on|off" to "notify you of new items, or not",
                "feed history <id> on|off" to "add new items to Unread, or only log them",
                "feed every <id> <2h>" to "how often to check (15m at least)",
                "feed on|off <id> …" to "turn feeds on, or pause them",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "feeds",
            "feeds",
            "Feed manager screen (add, intervals, notifications, OPML)",
            short = "Feed manager",
            sensitive = true
        ),
        CommandSpec(
            "widgets",
            "widgets",
            "Settings → Widgets → Arrange widgets: add, resize and arrange them",
            short = "Arrange widgets",
            sensitive = false,
        ),
        CommandSpec(
            "widget",
            "widget [add|ls|page [<page>]]",
            "Add a widget, list the placed ones, or turn home to a widgets page (no args: text list)",
            short = "Add or list widgets",
            args = "add · ls · page",
            uses = listOf(
                "widget add" to "pick a widget to add to the widgets page shown last",
                "widget ls" to "the placed widgets, as text, by page",
                "widget page" to "turn home to the widgets page, page 1",
                "widget page 2" to "turn home to page 2, or to a page by its name: widget page work",
            ),
            sensitive = true
        ),
        CommandSpec(
            "notifs",
            "notifs [all|mute <app>|unmute <app>|muted|log [on|off]|clear]",
            "Your notifications in the terminal",
            short = "Your notifications",
            args = "all · mute <app> · unmute <app> · muted · log [on|off] · clear",
            uses = listOf(
                "notifs" to "the notifications showing now",
                "notifs all" to "dismissed ones too",
                "notifs mute <app>" to "keep an app's notifications out of the log",
                "notifs mute <app> 1h" to "for a while: 1h, tomorrow, fri 18:00",
                "notifs unmute <app>" to "let them in again",
                "notifs muted" to "the muted apps",
                "notifs log on|off" to "notifications in the log, or not",
                "notifs clear" to "dismiss them all",
            ),
            aka = listOf("notifications"),
            sensitive = true,
        ),
        CommandSpec(
            "mute",
            "mute [<app> [<time>]]",
            "Keep an app's notifications out of the log, for a while or until you unmute it. Alone, the muted apps",
            short = "Mute an app in the log",
            args = "<app> · <app> <time>",
            uses = listOf(
                "mute <app> 1h" to "for an hour; also tomorrow, fri 18:00 or any time that remind takes",
                "mute <app>" to "until you unmute it",
                "mute" to "the muted apps, and until when",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "unmute",
            "unmute <app>",
            "Let a muted app's notifications into the log again",
            short = "End an app's mute",
            args = "<app>",
            sensitive = true,
        ),
        CommandSpec(
            "search",
            "search <query>",
            "Web search (engine: config search.engine)",
            short = "Search the web",
            args = "<query>",
            aka = listOf("g"),
            sensitive = false
        ),
        CommandSpec(
            "yt",
            "yt <query>",
            "Search YouTube",
            short = "Search YouTube",
            args = "<query>",
            aka = listOf("youtube"),
            sensitive = false
        ),
        CommandSpec(
            "wiki",
            "wiki <query>",
            "Search Wikipedia",
            short = "Search Wikipedia",
            args = "<query>",
            sensitive = false
        ),
        CommandSpec(
            "maps",
            "maps <place>",
            "Find a place in your maps app",
            short = "Find a place",
            args = "<place>",
            aka = listOf("map"),
            sensitive = false
        ),
        CommandSpec(
            "play",
            "play <query>",
            "Search the Play Store",
            short = "Search the Play Store",
            args = "<query>",
            aka = listOf("store"),
            sensitive = false
        ),
        CommandSpec(
            "storage",
            "storage",
            "Free space, the largest apps, and apps not opened for 30 days",
            short = "Storage and unused apps",
            sensitive = false
        ),
        CommandSpec(
            "usage",
            "usage [<days> | <app> | summary | week | month | year | full] [<app>]",
            "Screen time per app, named as Android names it, or one app in detail; over Android's weeks, months and years with a word. ≈ marks Android's own totals: about right, not exact. Its weeks and months start where the one before ended, not on Monday or the 1st. Tap a line of the summary to see that level.",
            short = "Screen time per app",
            args = "<days> · <app> · summary · week · month · year · full",
            uses = listOf(
                "usage" to "time per app today",
                "usage yesterday" to "time per app yesterday",
                "usage <days>" to "time per app over 1 to 30 days",
                "usage <app>" to "one app: today by hour, and its last 7 days",
                "usage summary" to "each level: how far back, and the time a day",
                "usage week" to "a row a week: its total and its time a day; the change; the top apps",
                "usage month" to "the same, a row a month",
                "usage year" to "a row a year, its top apps, and apps used less or new",
                "usage <app> month" to "one app: a row a month, its share of screen time, when last used",
                "usage full" to "the summary and every level",
            ),
            aka = listOf("screentime"),
            sensitive = false
        ),
        CommandSpec(
            "installs",
            "installs [<n>]",
            "Recent app installs, updates and uninstalls",
            short = "Recent installs",
            args = "<n>",
            aka = listOf("updates"),
            sensitive = false
        ),
        // The Play build has no READ_CONTACTS. There, a command without a name opens Android's contact picker.
        if (com.mtwabpin.kolahal.BuildConfig.CONTACTS) CommandSpec(
            "call",
            "call <name|number>",
            "Dial a contact or number",
            short = "Call someone",
            args = "<name|number>",
            aka = listOf("dial"),
            sensitive = true
        )
        else CommandSpec(
            "call",
            "call [<name|number>]",
            "Dial a contact or number",
            short = "Call someone",
            args = "[<name|number>]",
            aka = listOf("dial"),
            sensitive = true
        ),
        if (com.mtwabpin.kolahal.BuildConfig.CONTACTS) CommandSpec(
            "sms",
            "sms <name|number> [<text>]",
            "Start a text message",
            short = "Text someone",
            args = "<name|number> [<text>]",
            aka = listOf("text"),
            sensitive = true
        )
        else CommandSpec(
            "sms",
            "sms [<name|number> [<text>]]",
            "Start a text message",
            short = "Text someone",
            args = "[<name|number> [<text>]]",
            aka = listOf("text"),
            sensitive = true
        ),
        if (com.mtwabpin.kolahal.BuildConfig.CONTACTS) CommandSpec(
            "contacts",
            "contacts [<query>]",
            "Find contacts (favorites when empty)",
            short = "Find a contact",
            args = "<query>",
            aka = listOf("contact"),
            sensitive = false
        )
        else CommandSpec(
            "contacts",
            "contacts [<query>|--forget <name>]",
            "Pick a contact, or find one picked before",
            short = "Pick a contact",
            args = "<query> · --forget <name>",
            aka = listOf("contact"),
            sensitive = false
        ),
        CommandSpec(
            "calls",
            "calls [<n>]",
            "Recent calls: incoming, outgoing and missed",
            short = "Recent calls",
            args = "<n>",
            sensitive = false
        ),
        CommandSpec(
            "url",
            "url <address>",
            "Open a link",
            short = "Open a link",
            args = "<address>",
            aka = listOf("web"),
            sensitive = true
        ),
        CommandSpec(
            "history",
            "history",
            "Recent commands (tap to reuse)",
            short = "Recent commands",
            sensitive = false
        ),
        CommandSpec(
            "clear", "clear [history|all]", "Clear the screen, the ↑ history, or both",
            short = "Clear the screen", args = "history · all",
            uses = listOf(
                "clear" to "clear the screen",
                "clear history" to "clear the ↑ history",
                "clear all" to "clear both",
            ),
            aka = listOf("cls"), sensitive = true,
        ),
        CommandSpec(
            "backup",
            "backup [now|every <daily|weekly|off>|dir]",
            "Back up everything to a folder now, or every day or week",
            short = "Back up everything",
            args = "now · every <daily|weekly|off> · dir",
            uses = listOf(
                "backup" to "back up now; the first time, pick a folder",
                "backup every daily" to "back up every day",
                "backup every weekly" to "back up every week",
                "backup every off" to "stop automatic backups",
                "backup dir" to "pick the backup folder",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "log",
            "log [only <name|kind>|all]",
            "Show only one plugin's, feed's or app's lines, one kind of line, or the starred ones",
            short = "Show only some lines",
            args = "only <name|kind> · all",
            uses = listOf(
                "log only <name>" to "only one plugin's, feed's or app's lines",
                "log only <kind>" to "only commands, plugins, feeds, notifications, apps, calls, reminders, links or starred lines",
                "log all" to "every line again",
            ),
            sensitive = false,
        ),
        CommandSpec(
            "fresh",
            "fresh",
            "Start a clean screen now, like log.fresh; earlier lines are one tap away (not logged)",
            short = "A clean screen",
            sensitive = false
        ),
        CommandSpec(
            "scramble",
            "scramble [on|off]",
            "Scramble home for a screen recording: every line, its pictures, the pinned line and the sheets show no real text until scramble off; nothing stored changes",
            short = "Hide the log for a recording",
            args = "on · off",
            uses = listOf(
                "scramble" to "scramble home: lines keep their shape and colors, not their text",
                "scramble off" to "show the real text again",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "restart",
            "restart [plugins]",
            "Restart the launcher, or stop running plugins",
            short = "Restart Kolahal",
            args = "plugins",
            aka = listOf("reboot"),
            sensitive = true
        ),
        updateSpec(com.mtwabpin.kolahal.BuildConfig.SELF_UPDATE),
        CommandSpec(
            "status", "status [clear <name|all>]", "Plugins' status lines, the pinned ones marked",
            short = "Plugins' status lines", args = "clear <name|all>",
            uses = listOf(
                "status" to "plugins' status lines, the pinned ones marked",
                "status clear <name> …" to "remove the line of one plugin or more",
                "status clear" to "remove them all",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "follow", "follow [<plugin>]", "Show a plugin's status line as a notification, outside Kolahal: a chip in the status bar on phones with Android 16's Live Updates",
            short = "A plugin's status line outside Kolahal", args = "<plugin>",
            uses = listOf(
                "follow" to "what is followed, and since when",
                "follow <plugin>" to "show its status line as a notification, one plugin at a time",
                "unfollow" to "stop it",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "unfollow", "unfollow", "Stop following a plugin's status line",
            short = "Stop following",
            sensitive = true,
        ),
        CommandSpec(
            "setup",
            "setup [text]",
            "Setup checklist page (text: print it in the log)",
            short = "Setup checklist",
            args = "text",
            sensitive = false
        ),
        CommandSpec(
            "tour",
            "tour",
            "How Kolahal works, a page at a time, with a few initial settings",
            short = "How Kolahal works",
            sensitive = false
        ),
        // The words after it come from Accesses; the Play build leaves some out.
        CommandSpec(
            "allow",
            "allow [<what>]",
            "The Android permissions Kolahal can use, and whether each is allowed; allow <what> asks for one, or opens its page in Android's settings",
            short = "Android permissions",
            args = Accesses.OFFERED.joinToString(" · ") { it.word },
            uses = listOf("allow" to "every permission and whether it is allowed; tap one to allow it") +
                    Accesses.OFFERED.map { "allow ${it.word}" to "${it.title}: ${it.short}" },
            sensitive = true,
        ),
        CommandSpec(
            "crashes",
            "crashes [share|clear] [<n>]",
            "Crash reports kept on this phone; share one to report a bug",
            short = "Crash reports",
            args = "share <n> · clear",
            uses = listOf(
                "crashes" to "crash reports, newest first",
                "crashes share [<n>]" to "share one; the newest by default",
                "crashes clear" to "delete them all",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "home",
            "home",
            "Choose the default launcher",
            short = "Choose the home app",
            sensitive = true
        ),
        CommandSpec(
            "lock",
            "lock",
            "Lock the screen (needs the accessibility service: allow lock)",
            short = "Lock the screen",
            sensitive = true
        ),
        CommandSpec(
            "shade",
            "shade",
            "Pull down the notification shade",
            short = "Pull down notifications",
            sensitive = true
        ),
        CommandSpec(
            "settings",
            "settings",
            "Kolahal settings screen (+ backup import/export)",
            short = "Kolahal settings",
            aka = listOf("prefs"),
            sensitive = false
        ),
        // The screens it opens (terminal/GuiScreens.kt), in both home styles: notes, todo, reminders, usage, feeds, totp, config, alias, agenda and when only this
        // way, the others as their plain word does. GuiScreensTest checks the names here.
        CommandSpec(
            "gui",
            "gui [<name>]",
            "Open a Kolahal screen: notes, todo, reminders, usage, feeds, totp (or 2fa), config, alias, agenda and when (your rules), or settings, plugins, shaders, widgets, setup and tour (their own commands open these too)",
            short = "Open a GUI screen",
            args = "<name>",
            uses = listOf(
                "gui" to "the screens, a tap opens one",
                "gui notes" to "your notes, to read, search and edit",
                "gui todo" to "your todo list, to tick, add and edit",
                "gui reminders" to "your reminders, to add, edit, snooze and cancel",
                "gui usage" to "Android's usage buckets, as Android keeps them, in UTC",
                "gui feeds" to "every feed's items together, newest first",
                "gui totp" to "2FA codes, behind the phone's unlock (gui 2fa too)",
                "gui config" to "every setting, with its controls",
                "gui alias" to "your aliases, to add and edit",
                "gui agenda" to "events, reminders and todos of the next 14 days",
                "gui when" to "your rules, to add, edit and turn off",
                "gui plugins" to "the Plugin manager, the same as plugins",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "plugins",
            "plugins",
            "Plugin manager screen (import files, timers)",
            short = "Plugin manager",
            aka = listOf("scripts"),
            sensitive = true
        ),
        CommandSpec(
            "system",
            "system",
            "Android system settings",
            short = "Android settings",
            sensitive = true
        ),
        CommandSpec(
            "config",
            "config [ls|set|get|reset] <key> <v>",
            "Settings (no args opens the settings page)",
            short = "Settings by name",
            args = "ls · set · get · reset <key> [<value>]",
            uses = listOf(
                "config" to "open the settings page",
                "config ls" to "every setting; tap one to change it",
                "config get <key> …" to "the value of one setting or more",
                "config set <key> <value>" to "change a setting",
                "config reset <key> …" to "put one or more back to the default",
                "config reset all" to "put them all back",
            ),
            aka = listOf("set"),
            sensitive = true,
        ),
        CommandSpec(
            "theme",
            "theme <name>",
            "Themes: ${com.mtwabpin.kolahal.data.Keys.BUILT_IN_THEMES.joinToString(" ")}",
            short = "Colors",
            args = "<name>",
            sensitive = true
        ),
        CommandSpec(
            "font",
            "font [<name>|import|sans [off|prompt|all]]",
            "Terminal font: system jetbrains-mono fira-code ibm-plex-mono source-code-pro iosevka custom (no args: list); sans: the system font for the prompt or everything",
            short = "Terminal font",
            args = "<name> · import · sans [off|prompt|all]",
            uses = listOf(
                "font" to "the fonts; tap one to use it",
                "font <name>" to "use a font",
                "font import" to "add your own .ttf or .otf",
                "font sans prompt" to "the system font for the prompt",
                "font sans all" to "the system font for everything",
                "font sans off" to "the terminal font everywhere",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "date",
            "date [<place>...|<day>|until <day>|since <day>]",
            "Current date and time, the time in a city, a zone, utc or an offset, or what day a date is and how far away",
            short = "Date and time",
            args = "<place>… · <day> · until <day> · since <day> · <day> to <day>",
            uses = listOf(
                "date" to "now",
                "date tokyo london" to "the time in other places",
                "date 14 march" to "its weekday, and how far away it is",
                "date until 14 march" to "the days until then",
                "date 3 dec to 14 march" to "the days between",
            ),
            aka = listOf("time"),
            sensitive = false
        ),
        CommandSpec(
            "echo",
            "echo <text>",
            "Print text",
            short = "Print text",
            args = "<text>",
            sensitive = true
        ),
        CommandSpec(
            "tts",
            "tts [<text>|stop|voices|voice <name>|speed <0.5-2>|settings]",
            "Text to speech: speak a text aloud with the phone's own voice, offline. With no text, stop speaking",
            short = "Speak a text aloud",
            args = "<text> · stop · voices · voice <name> · speed <0.5-2> · settings",
            uses = listOf(
                "tts <text>" to "speak it; a new text stops the one before",
                "tts \"stop\"" to "in quotes, a text is always spoken",
                "tts stop" to "stop speaking, as tts alone does",
                "tts voices" to "the voices that work offline; tap one to use it",
                "tts voice <name>" to "use a voice, or a language such as en-GB",
                "tts voice default" to "the phone's own voice again",
                "tts speed <0.5-2>" to "how fast it speaks; 1 is normal",
                "tts settings" to "Android's text to speech settings, to add voices",
            ),
            sensitive = false,
        ),
        CommandSpec(
            "cal",
            "cal [<month>] [<year>]",
            "The month as a calendar, today in bold · cal dec · cal dec 2027 · cal 2027-12",
            short = "A month's calendar",
            args = "<month> [<year>]",
            sensitive = false
        ),
        // Off until turned on (CommandsOff.UNTIL_ON). It runs any shell code, so it never runs without Enter.
        CommandSpec(
            "t",
            "t [open] <command>",
            "Run a command line in Termux: its output comes back to the log. With open, it runs in a Termux session that opens. Needs Termux from F-Droid or GitHub, with allow-external-apps on",
            short = "Run a command in Termux",
            args = "open · <command>",
            uses = listOf(
                "t <command>" to "run it in the background, its output in the log",
                "t open <command>" to "run it in a Termux session, and open Termux",
            ),
            sensitive = true
        ),
        // The screens take the whole screen until a key or a tap. Each is sensitive: typing `cl`
        // or `ma` on the way to an app must not open one, and a script can't. They are commands only
        // in the tty home style ([TtyCommands]): in the gui style `clock` opens the Clock app, and
        // `tty <name>` runs only when typed in full.
        CommandSpec(
            "tty",
            "tty [<name>]",
            "Open a full-screen screen until a key or a tap: matrix, clock, pipes, decode, sl, top or boot",
            short = "Open a TTY screen",
            args = "<name>",
            uses = listOf(
                "tty" to "the screens, a tap opens one",
                "tty clock" to "the time in big digits, until a key or a tap",
            ),
            sensitive = true
        ),
        CommandSpec(
            "matrix",
            "matrix",
            "Characters fall down the whole screen, as in the film, until a key or a tap",
            short = "Matrix rain",
            sensitive = true
        ),
        CommandSpec(
            "pipes",
            "pipes",
            "Pipes grow across the whole screen, until a key or a tap",
            short = "Growing pipes",
            sensitive = true
        ),
        CommandSpec(
            "sl",
            "sl",
            "A steam locomotive crosses the screen",
            short = "A steam locomotive",
            sensitive = true
        ),
        CommandSpec(
            "clock",
            "clock",
            "The time in big digits, with the date, until a key or a tap",
            short = "The time in big digits",
            sensitive = true
        ),
        CommandSpec(
            "top",
            "top",
            "This phone and Kolahal at a glance, updated each second, as top shows a computer, until a key or a tap",
            short = "This phone, live",
            sensitive = true
        ),
        CommandSpec(
            "decode",
            "decode",
            "Home's log lines scramble and settle again, until a key or a tap",
            short = "The log scrambles and settles",
            sensitive = true
        ),
        CommandSpec(
            "boot",
            "boot",
            "A startup sequence with this phone's counts, then home comes back",
            short = "A startup sequence",
            sensitive = true
        ),
        CommandSpec(
            "shaders",
            "shaders",
            "Shaders screen (use one, add your own, get more)",
            short = "Shaders screen",
            sensitive = true
        ),
        CommandSpec(
            "shader",
            "shader [<name>|ls|use|on|off|set|reset|follow|values|play|words|get|check|reload|edit|save|rm] [<name>]",
            "A shader over home and the full-screen screens: one that you installed, or your own .agsl file (screen.shader). Needs Android 13 or newer",
            short = "A shader over home and the screens",
            args = "<name> · ls · use · on · off · set · reset · follow · values · play · words · get · check · reload · edit · save · rm",
            uses = listOf(
                "shader" to "the installed shaders: tap one to use it",
                "shader <name>" to "use a shader; shader use <name> does the same",
                "shader off" to "no shader; this always works, even when the screen can't be read",
                "shader on" to "the last one again, also after it was turned off for being slow",
                "shader set <name> <parameter> <value>" to "change a shader, such as the amount of snow; without a value, what it can be",
                "shader set <name> <image> none" to "remove a shader's photo; without none, where to choose it",
                "shader reset <name>" to "reset its parameters to their defaults",
                "shader follow <name> <parameter> <value>" to "make a parameter follow a value, such as battery, todos or one a plugin gives, or a formula, such as battery / 20; off ends it",
                "shader values" to "the values there are to follow",
                "shader play <name>" to "play a one-off shader, such as hearts, once over home",
                "shader words <name> <words>" to "play it when a notification has one of the words, with commas between; off ends it",
                "shader get" to "shaders people share, marked when one you installed has a newer version; tap one to install it",
                "shader get <name> …" to "install or update shared shaders; they stay off until you use them, or with --use the one named is turned on",
                "shader get --update" to "update every shader you installed with shader get",
                "shader check <name>" to "whether it compiles, and what Kolahal sets for it",
                "shader reload" to "read the .agsl files in the plugin folder again",
                "shader edit <name>" to "open the editor",
                "shader save <name>" to "save a shader's file in the plugin folder's shaders folder, to edit it there",
                "shader save template-tint" to "a shader of your own to edit, from a template: template-empty, -tint, -scene, -moving, -touch, -value or -once",
                "shader rm <name> …" to "uninstall shaders; one you wrote is deleted; remove and delete do the same",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "alias", "alias [name = command]", "List or define aliases",
            short = "Your aliases", args = "<name> = <command>",
            uses = listOf(
                "alias" to "your aliases",
                "alias <name>" to "what one stands for",
                "alias <name> = <command>" to "make one: <name> and a space at the start of the line becomes <command>",
                "alias <name> = <command> --eager" to "<name> becomes <command> as soon as it is typed; RET at the end presses Enter too",
                "alias <name> = '<command> '" to "quotes keep the spaces in <command>",
                "unalias <name> …" to "remove one or more",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "unalias",
            "unalias <name> …",
            "Remove an alias, or several",
            short = "Remove an alias",
            args = "<name> …",
            sensitive = true
        ),
        CommandSpec(
            "when",
            "when [<event>: <command>|on <n>|off <n>|run <n>|rm <n>]",
            "Rules: run a command when something happens, such as a headset that connects",
            short = "Run a command when something happens",
            args = "<event>: <command> · on · off · run · rm <n>",
            uses = listOf(
                "when" to "your rules; tap one to turn it on or off",
                "when <event>: <command>" to "make one, such as when headset: open music && media play; the events are ${RuleKind.entries.joinToString { it.words }}",
                "when <event> after <time>: <command>" to "only from that time until midnight",
                "when <event> between <time> and <time>: <command>" to "only between those times",
                "when notification from <app>: <command>" to "when one of an app's notifications arrives",
                "when notification has <words>: <command>" to "when its text has the words; also for a reminder and todo done",
                "when on <n> …" to "turn one or more on",
                "when off <n> …" to "turn one or more off",
                "when run <n>" to "run its command now",
                "when rm <n> …" to "delete one or more; remove and delete do the same",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "pin",
            "pin <app>",
            "Favorite: first on an empty prompt (suggestions.idle) and starred in the app selector (pins lists them)",
            short = "Pin an app",
            args = "<app>",
            aka = listOf("fav"),
            sensitive = true
        ),
        CommandSpec(
            "unpin",
            "unpin <app>",
            "Remove a favorite",
            short = "Unpin an app",
            args = "<app>",
            aka = listOf("unfav"),
            sensitive = true
        ),
        CommandSpec(
            "pins",
            "pins",
            "Grid of pinned apps",
            short = "Your pinned apps",
            aka = listOf("favs"),
            sensitive = false
        ),
        CommandSpec(
            "hide",
            "hide <app> [-w]",
            "Hide an app from lists and search",
            short = "Hide an app",
            args = "<app> · -w",
            sensitive = true
        ),
        CommandSpec(
            "unhide",
            "unhide <app>",
            "Show a hidden app again ('apps hidden')",
            short = "Show a hidden app",
            args = "<app>",
            sensitive = true
        ),
        CommandSpec(
            "rename",
            "rename <app> = <name>",
            "Custom label (empty restores)",
            short = "Rename an app",
            args = "<app> = <name>",
            sensitive = true
        ),
        CommandSpec(
            "todo",
            "todo [<text> [#tag] [due <when>]|#tag|add|done|undo|edit|due|pin|unpin|tag|untag|rm <n>|all|clear]",
            "Todo list (tap an item to tick it)",
            short = "Your todo list",
            args = "<text> · #tag · add · done · undo · edit · due · pin · unpin · tag · untag · rm <n> · all · clear",
            uses = listOf(
                "todo" to "the list",
                "todo <text>" to "add an item",
                "todo <text> due <when>" to "add one due on a day (or by fri, tomorrow)",
                "todo <text> #<tag>" to "add one with a tag",
                "todo #<tag>" to "the ones with that tag",
                "todo done <n> …" to "tick one or more",
                "todo undo <n> …" to "untick one or more",
                "todo edit <n> <text>" to "change one",
                "todo due <n> <when|none>" to "set or clear its date",
                "todo pin <n> …" to "pin one or more to the top",
                "todo unpin <n> …" to "unpin one or more",
                "todo tag <n> <tag>" to "tag one",
                "todo untag <n> <tag>" to "take a tag away",
                "todo rm <n> …" to "remove one or more",
                "todo all" to "with the ticked ones",
                "todo clear" to "remove the ticked ones",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "note",
            "note <text>",
            "Save a quick note",
            short = "Save a quick note",
            args = "<text>",
            sensitive = true
        ),
        CommandSpec(
            "notes", "notes [<text>|rm <n>]", "Your notes, pinned first, then newest (tap to copy)",
            short = "Your notes", args = "<text> · rm <n>",
            uses = listOf(
                "notes" to "your notes, pinned first, then newest; tap one to copy it",
                "notes <text>" to "only the notes with these words",
                "notes rm <n> …" to "remove one or more",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "edit",
            "edit [<file>|new [<name>]|recent]",
            "Open a text file in the text editor, a window of its own that stays open when you go home",
            short = "Edit a text file",
            args = "<file> · new [<name>] · recent",
            uses = listOf(
                "edit" to "pick a file to open",
                "edit new [<name>]" to "make a new file, and open it",
                "edit recent" to "the files opened lately, and those with unsaved text; tap one to open it",
                "edit <file>" to "open one of those by its name",
            ),
            sensitive = true,
        ),
        CommandSpec(
            "remind",
            "remind <when> <text>",
            "Notify later · 10m · in 2 weeks · 18:30 · tonight · tomorrow 9:00 · fri 8am · next fri · dec 3 10:00 · every mon 19:00 · rm <n> · past: the ones that went off · past clear",
            short = "Remind you later",
            args = "<when> <text> · rm <n> · past · past clear · past rm <n>",
            uses = listOf(
                "remind <when> <text>" to "set one: 10m, 18:30, tomorrow 9:00, fri 8am, dec 3 10:00",
                "remind every <when> <text>" to "one that repeats: day 8:00, weekday, mon,thu 19:00, month 1st",
                "remind rm <n> …" to "cancel one or more; reminders lists them",
                "remind past" to "the ones that went off",
                "remind past rm <n> …" to "take one or more off that list",
                "remind past clear" to "empty that list",
            ),
            sensitive = true
        ),
        CommandSpec("reminders", "reminders", "Pending reminders", short = "Pending reminders", sensitive = false),
        CommandSpec(
            "timer",
            "timer [<5m|1h30m|25> [<label>]]",
            "Start a timer in the clock app: 5m · 1 hour 30 min · 25 · tea 5m (no args: show timers)",
            short = "A timer in the clock app",
            args = "<5m|1h30m|25> [<label>]",
            sensitive = true
        ),
        CommandSpec(
            "alarm",
            "alarm [<HH:MM|7am> [<label>]]",
            "Set an alarm in the clock app · 7am · in 8h · weekdays 6:30 gym · every mon,wed 7:00 (no args: show alarms)",
            short = "An alarm in the clock app",
            args = "[<days>] <HH:MM> [<label>]",
            sensitive = true
        ),
        CommandSpec(
            "alarms",
            "alarms",
            "Show the clock app's alarms",
            short = "The clock app's alarms",
            sensitive = true
        ),
        CommandSpec(
            "stopwatch",
            "stopwatch",
            "Open the clock app",
            short = "Open the clock app",
            sensitive = true
        ),
        CommandSpec(
            "agenda",
            "agenda [<days>|<day>]",
            "Upcoming calendar events, reminders and todos (tap to open one) · tomorrow · fri · 14 march · week · next week",
            short = "Upcoming events",
            args = "<days> · tomorrow · fri · week · next week",
            sensitive = false
        ),
    )

    /** What follows from a list of commands ([specs]). */
    private class Table(val specs: List<CommandSpec>, val sections: Map<String, List<String>>) {
        val names: Set<String> = specs.map { it.name }.toSet()
        val synonyms: Map<String, String> = specs.flatMap { spec -> spec.aka.map { it to spec.name } }.toMap()
        val sensitive: Set<String> = specs.filter { it.sensitive }.mapTo(HashSet()) { it.name }
        val reserved: Set<String> = names + synonyms.keys
        val offered: List<CommandSpec> = specs.filter { it.name !in UNAVAILABLE && it.name !in HIDDEN }
        val offeredNames: Set<String> = offered.mapTo(LinkedHashSet()) { it.name }
        val usages: Map<String, String> = specs.associate { it.name to it.usage }
    }

    /** The catalog while no Lab feature changes it. */
    private val plain: Table by lazy { Table(SPECS, SECTIONS) }

    /** The catalog last made with Lab's features, and those that were on. */
    @Volatile
    private var withLab: Pair<Set<Lab.Feature>, Table>? = null

    /** The catalog now: the features of Lab that are on add their commands to it and change its words ([LabCommands.catalog]). */
    private val table: Table
        get() {
            val on = Lab.now.filterTo(HashSet()) { it in LabCommands.CHANGING }
            if (on.isEmpty()) return plain
            withLab?.let { (features, made) -> if (features == on) return made }
            return Table(LabCommands.catalog(SPECS, on), LabCommands.sections(SECTIONS, on)).also { withLab = on to it }
        }

    /** Every built-in command. As the lists below, it follows Lab's switches: read it at each use, and keep nothing made from it. */
    val COMMANDS: List<CommandSpec> get() = table.specs

    /** Every built-in command name. Used to check aliases, script names and typos. */
    val COMMAND_NAMES: Set<String> get() = table.names

    /** Each other name ([CommandSpec.aka]) and the command it stands for. */
    val SYNONYMS: Map<String, String> get() = table.synonyms

    /** The commands that never run without Enter, and that scripts can't send ([CommandSpec.sensitive]). */
    val SENSITIVE: Set<String> get() = table.sensitive

    /** Names that a script or an alias can't use: the command names and their synonyms. */
    val RESERVED_NAMES: Set<String> get() = table.reserved

    /** [RESERVED_NAMES] and [OFFERED_NAMES] without the commands Lab adds: what is kept or read back must not depend on a switch. */
    val PLAIN_RESERVED: Set<String> get() = plain.reserved
    val PLAIN_OFFERED: Set<String> get() = plain.offeredNames

    /**
     * Synonyms that are a command's name from before: typed in full they still run, but no list shows them.
     */
    val FORMER_NAMES: Set<String> = setOf("script", "scripts")

    /**
     * `update`: the full build checks GitHub's releases, a build that doesn't update itself ([selfUpdate] false,
     * the Play build) opens Kolahal's page on Google Play.
     */
    internal fun updateSpec(selfUpdate: Boolean) = if (selfUpdate) CommandSpec(
        "update",
        "update [install]",
        "Check for updates (install: download and install the latest)",
        short = "Check for updates",
        args = "install",
        sensitive = true
    ) else CommandSpec(
        "update",
        "update",
        "Open Kolahal on Google Play",
        short = "Open Kolahal on Google Play",
        sensitive = true
    )

    /**
     * For each feature that a build can leave out (screen lock, call log):
     * whether this build has it, and its commands.
     */
    internal val FEATURE_COMMANDS = listOf(
        com.mtwabpin.kolahal.BuildConfig.LOCK_SERVICE to setOf("lock"),
        com.mtwabpin.kolahal.BuildConfig.CALL_LOG to setOf("calls"),
    )

    /**
     * Commands whose feature this build leaves out. They are not suggested or listed in help,
     * so the Play build doesn't offer what it can't do. If the user types one anyway, it explains why it is missing.
     */
    val UNAVAILABLE: Set<String> =
        FEATURE_COMMANDS.filterNot { it.first }.flatMap { it.second }.toSet()

    /**
     * Commands offered to nobody, in any build: not suggested, not listed in `help` or Settings →
     * Commands, and not run by instant launch. Typed in full, they run.
     * - `skill.md` copies a guide for an AI assistant ([SkillText]).
     */
    val HIDDEN: Set<String> = setOf(
        "skill.md",
    )

    /** The commands this build offers in the tty home style. Help lists them and completion suggests them; [TtyCommands.offered] gives a style's. */
    val OFFERED: List<CommandSpec> get() = table.offered
    val OFFERED_NAMES: Set<String> get() = table.offeredNames

    /** The usage line for each command name, for option completion and instant runs. */
    val COMMAND_USAGES: Map<String, String> get() = table.usages

    /** Commands handled by `ProductivityCommands` (in terminal). */
    val PRODUCTIVITY = setOf(
        "todo",
        "note",
        "notes",
        "remind",
        "reminders",
        "timer",
        "alarm",
        "alarms",
        "stopwatch",
        "agenda",
    )

    /** The groups in `help`. Every offered command is in one (a test checks this). Any that is not shows after the groups. */
    val HELP_SECTIONS: Map<String, List<String>> get() = table.sections

    private val SECTIONS: Map<String, List<String>> = linkedMapOf(
        "apps" to listOf(
            "open",
            "shortcuts",
            "activity",
            "apps",
            "pin",
            "unpin",
            "pins",
            "info",
            "uninstall",
            "hide",
            "unhide",
            "rename",
            "usage",
            "storage",
            "installs",
        ),
        "people" to listOf(
            "call",
            "sms",
            "contacts",
            "calls",
        ),
        "web" to listOf(
            "search",
            "yt",
            "wiki",
            "maps",
            "play",
            "url",
        ),
        "feeds" to listOf(
            "feeds",
            "feed",
            "rss",
            "notifs",
            "mute",
            "unmute",
        ),
        "control" to ControlSpecs.SPECS.map { it.name },
        "profiles" to listOf(
            "work",
            "private",
        ),
        "productivity" to listOf(
            "todo",
            "note",
            "notes",
            "edit",
            "remind",
            "reminders",
            "timer",
            "alarm",
            "alarms",
            "stopwatch",
            "agenda",
        ),
        "plugins" to listOf(
            "plugins",
            "plugin",
            "lua",
            "js",
            "api",
            "=",
            "status",
            "follow",
            "unfollow",
        ),
        "terminal" to listOf(
            "help",
            "history",
            "clear",
            "fresh",
            "log",
            "scramble",
            "restart",
            "update",
            "alias",
            "unalias",
            "when",
            "config",
            "backup",
            "echo",
            "tts",
            "date",
            "cal",
            "t",
        ),
        // How home looks: its colors, its font, what is drawn over it and what is behind it.
        "look" to listOf(
            "theme",
            "font",
            "shader",
            "shaders",
            "wallpaper",
        ),
        "widgets" to listOf(
            "widgets",
            "widget",
        ),
        "device" to listOf(
            "settings",
            "gui",
            "setup",
            "tour",
            "fetch",
            "source",
            "unlocks",
            "allow",
            "crashes",
            "home",
            "lock",
            "shade",
            "system",
        ),
        "screens" to listOf(
            "tty",
            "matrix",
            "pipes",
            "sl",
            "clock",
            "top",
            "decode",
            "boot",
        ),
    )
}
