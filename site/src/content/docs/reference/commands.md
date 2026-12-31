---
title: Commands
description: Every built-in Kolahal command with its usage, aliases and subcommands.
---

This page lists every built-in command, in about the same sections as `help`.

If what you type isn't a command, an [alias](/guides/apps/#aliases) or a
[plugin command](/scripting/overview/#command-plugins), Kolahal matches it against app names. You can
[turn off](#turning-commands-off) the commands you don't use.

How to read the usage:

- `<angle brackets>`: required
- `[square brackets]`: optional
- `a|b`: one of the choices

A command and the word after it work in any case: `Plugin Ls` is `plugin ls`.

Where a usage has `…`, you can name several: `plugin off weather hn`, `feed rm 2 5`. If one of them isn't
there, nothing is changed. Only `plugin get` and `shader get` still install the others.

To filter a command's output or run several commands in a row, see [Pipes](/getting-started/basics/#pipes) and
[`&&`](/getting-started/basics/#running-commands-in-a-row).

## Apps

| Usage | Aliases | Description |
| --- | --- | --- |
| `open <app>[:shortcut] [-w\|-p\|-s]` | `launch` | open an app, or one of its shortcuts (`open maps:home`) |
| `shortcuts <app>` | | list an app's launcher shortcuts; tap one to start it |
| `activity <app> [<name>]` | | list the screens of an app that other apps may open; tap one to open it. With a name, open the one that matches it, or list them if several do (`activity settings wifi`). Personal profile apps only |
| `apps [work\|personal\|private\|hidden] [-l\|-a]` | `ls` | show the app grid: each profile's pinned and most-used apps, then **+N more** to show the rest (`-l`: every app, one per line; `-a`: include hidden apps). A locked private space shows one line in place of its apps |
| `info <app> [-w]` | | open app info |
| `uninstall <app> [-w]` | | uninstall an app |
| `hide <app> [-w]` | | hide an app from lists and search |
| `unhide <app>` | | show a hidden app again (`apps hidden` lists hidden apps) |
| `pin <app>` | `fav` | make an app a favorite. Favorites come first in the suggestions on an empty prompt (`suggestions.idle`) and have a star in the app selector. `pin` alone lists them |
| `unpin <app>` | `unfav` | remove a favorite |
| `pins` | `favs` | show a grid of pinned apps |
| `rename <app> = <name>` | | give an app your own label; `rename <app> =`, with your label or its own name, restores the original |
| `usage [<days> \| <app>]` | `screentime` | screen time for each app, named as Android names it (1–30 days), or one app in detail: today by hour and its last 7 days (needs Usage Access) |
| `usage [summary \| week \| month \| year \| full] [<app>]` | `screentime` | screen time over Android's weeks, months and years: `summary`, a line for each with its time a day; `full` shows all; with an app after `week`, `month` or `year`, that app alone. A word is the word only on its own or before an app: `usage weekly` is the app Weekly (needs Usage Access) |
| `usage yesterday` |  | screen time for each app yesterday |
| `usage <app> week\|month\|year` |  | the app may come before the word too: `usage youtube month` |
| `gui usage` | | open the [Usage screen](/guides/apps/#usage-screen): a chart of Android's own usage buckets for days, weeks, months and years, as Android keeps them, in UTC; tap a bar for its apps, tap an app for its page (needs Usage Access) |
| `storage` | | free space, the largest apps with their cache, and apps not opened for 30 days (needs Usage Access) |
| `installs [<n>]` | `updates` | recent app installs, updates and uninstalls |

## People

| Usage | Aliases | Description |
| --- | --- | --- |
| `call <name\|number>` | `dial` | call a contact or number (in the Play build, without a name it opens the contact picker) |
| `sms <name\|number> [<text>]` | `text` | start a text message (in the Play build, without a name it opens the contact picker) |
| `contacts [<query>]` | `contact` | find contacts (without a query, shows favorites). In the Play build, pick a contact, or use `--forget <name>` |
| `calls [<n>]` | | recent incoming, outgoing and missed calls (20 by default; `allow calls` asks for call log access) |

## Web

| Usage | Aliases | Description |
| --- | --- | --- |
| `search <query>` | `g` | search the web (set the search engine with `config search.engine`) |
| `yt <query>` | `youtube` | search YouTube |
| `wiki <query>` | | search Wikipedia |
| `maps <place>` | `map` | find a place in your maps app |
| `play <query>` | `store` | search the Play Store |
| `url <address>` | `web` | open a link |

## Feeds

| Usage | Aliases | Description |
| --- | --- | --- |
| `feeds` | | open the [Feeds tab](/guides/feeds/#feeds-tab) in Settings; `feeds <sub>` works like `feed <sub>` |
| `feed [add <url>\|url <id> <url>\|ls\|rm\|fetch\|read\|all\|open\|notify\|history\|every\|tag\|untag\|on\|off] [<id>\|#tag]` | | RSS/Atom subscriptions with unread counts |
| `gui feeds` | | open the [Feeds window](/guides/feeds/#feeds-window): every feed's items together, newest first, with a chip for each feed at the bottom |
| `rss <url>` | | fetch a feed into the log once |
| `notifs [all\|mute <app>\|unmute <app>\|muted\|log [on\|off]\|clear]` | `notifications` | your notifications in the terminal (needs notification access: `allow read-notifications`) |
| `mute [<app> [<time>]]` | | keep an app's notifications out of the log until then: `mute whatsapp 1h` ([Muting an app for a while](/guides/notifications/#muting-an-app-for-a-while)); alone, the muted apps |
| `unmute <app>` | | let them into the log again |

`feed` subcommands:

| Subcommand | Description |
| --- | --- |
| `feed`, `feed ls` | list subscriptions, in the [Feeds tab](/guides/feeds/#feeds-tab)'s order, with unread counts, check interval and status |
| `feed #<tag>` | list the ones with that [tag](/guides/feeds/#tags) (also `feed ls #<tag>`) |
| `feed add <url> [30m\|2h\|…]` | subscribe to a feed and fetch it now; then every hour, or as often as given |
| `feed url <id> <url>` | change a feed's address (for a typo, or a feed that moved); its items and settings stay |
| `feed rm <id> …` | unsubscribe and delete the feed's items; its saved items stay, under Saved in the Feeds window. **Undo** under the log brings it back for a few seconds (aliases `remove`, `delete`) |
| `feed fetch [<id> …]` | refresh now (alias `refresh`) |
| `feed read [<id>]` | show unread items, then mark them as read |
| `feed all [<id>]` | show the 40 newest stored items, read or unread |
| `feed open [<id>]` | open up to 5 unread items in the browser and mark them as read |
| `feed read #<tag>` | the feeds with that tag instead of one; also with `all`, `open` and `fetch` |
| `feed tag <id> <tag>` / `feed untag <id> <tag>` | add tags to a feed, or take them away |
| `feed notify <id> on\|off` | turn notifications for new items on or off |
| `feed history <id> on\|off` | add new items to Unread (on, the default), or show them only in the log ([Add to Unread](/guides/feeds/#add-to-unread)) |
| `feed every <id> <30m\|2h\|…>` | set how often to check (at least 15m) |
| `feed on\|off <id> …` | turn a feed on, or pause it |

`notifs` subcommands:

- `notifs`: active notifications
- `notifs all`: all notifications, including dismissed ones
- `notifs mute <app>`, `notifs unmute <app>`, `notifs muted`
- `notifs log on|off`
- `notifs clear`: dismiss all

## Control

See [Media and device controls](/guides/media-and-controls/).

| Usage | Aliases | Description |
| --- | --- | --- |
| `media [play\|pause\|toggle\|next\|prev\|stop]` | | show what's playing, or control it (needs notification access) |
| `mp` | | play / pause |
| `next` | | next track |
| `prev` | | previous track |
| `torch [on\|off]` | | flashlight (with no argument, it toggles) |
| `volume [0-100\|up\|down\|mute\|unmute]` | `vol` | media volume |
| `volume +10` / `volume -10` |  | change the media volume by that much, in percent |
| `ring [normal\|vibrate\|silent]` | | ringer mode (`silent` needs Do Not Disturb access) |
| `dnd [on\|off\|alarms\|none\|status]` | | Do Not Disturb (with no argument, it toggles; needs Do Not Disturb access: `allow dnd`) |
| `brightness [0-100\|up\|down\|auto]` | | screen brightness (needs Modify system settings: `allow settings`) |
| `brightness +10` / `brightness -10` |  | change the brightness by that much, in percent |
| `rotate [on\|off\|status]` | | auto-rotate (with no argument, it toggles; needs Modify system settings) |
| `screen-timeout [15s\|30s\|1m\|…]` | | screen timeout (needs Modify system settings) |
| `wifi` | | Wi-Fi panel |
| `bt` | `bluetooth` | Bluetooth settings |
| `nfc` | | NFC panel |
| `data [today \| yesterday \| week \| month]` | | Internet / mobile data panel; with a word, the data each app used today, yesterday, in the last 7 days or this month |
| `toggles` | | the state of every toggle; tap a line to change it |

## Productivity

See [Productivity](/guides/productivity/), and [Text editor](/guides/text-editor/) for `edit`. `<n>` is the number shown in the list.

| Usage | Aliases | Description |
| --- | --- | --- |
| `todo [<text>\|add <text>] [#<tag>] [due <when>]` | | list open todos, or add one (`todo buy milk`, `todo buy milk #errands`, `todo pay rent due fri`); tap an item to tick it |
| `todo <text> [by] <when>` |  | a due date without `due`: `todo call mom tomorrow`, `todo pay rent by fri` ([more ways to write a due date](/guides/productivity/#more-ways-to-write-a-due-date)) |
| `todo #<tag>` | | list the open todos with that [tag](/guides/productivity/#tags) |
| `todo done\|undo\|rm <n> …` | | tick, untick or delete an item, or several (`todo done 1 3`) |
| `todo edit <n> <text>` | | change an item's text |
| `todo due <n> <when\|none>` | | set an item's [due date](/guides/productivity/#todos), with a time if you like (`todo due 2 fri 18:30`), or take it away |
| `todo pin\|unpin <n> …` | | pin an item to the top of the list, or unpin it |
| `todo tag\|untag <n> <tag>` | | add a [tag](/guides/productivity/#tags) to an item, or take one away |
| `todo all` / `todo clear` | | show finished items too / delete finished items |
| `gui todo` | | open the [Todo screen](/guides/productivity/#todo-screen): add, tick, edit, date, pin, tag, reorder and delete items |
| `gui totp` | `gui 2fa` | open the [2FA codes](/guides/two-factor-codes/) behind the phone's unlock: copy a code, add, import from Aegis and export |
| `note <text>` | | save a quick note |
| `notes [grep <text>\|rm <n> …]` | | show notes, pinned first, then newest (tap one to copy it); `grep` shows those with every word you give, `rm` deletes those you name |
| `notes <text>` |  | show the notes with a text, as `notes grep` does |
| `edit` | | pick any file with Android's file picker, and open it in the text editor: a window of its own, which stays open when you go home |
| `edit new [<name>]` | | make a new file (the picker asks where), and open it |
| `edit recent` | | list the files opened lately, and those with unsaved text; tap one to open it |
| `edit <file>` | | open one of those by its name, or by the start of its name |
| `remind <when> <text>` | | set a reminder: `10m`, `in 20 min`, `2h`, `1h30m`, `18:30`, `6pm`, `tomorrow 9:00`, `fri 8am`, `dec 3 10:00`. Repeating: `every day 8:00`, `every weekday`, `every mon,thu 19:00`, `every month 1st`, `every year mar 14`. The time may also come after the text when it starts with `in`, `at`, `on` or `every`, is `today`, `tomorrow` or `tonight`, or has a clock time (`remind call mom in 20 min`, `remind gym fri 8am`). A time before 6 AM asks you to confirm; `remind --yes <when> <text>` doesn't ask |
| `remind [me to] <text> <when>` |  | more times are read: `tonight`, `tomorrow evening`, `in 2 weeks`, `next fri`, `the 1st`, `every morning` ([more ways to write a time](/guides/productivity/#more-ways-to-write-a-time)) |
| `reminders` / `remind rm <n> …` | | list pending reminders / cancel them |
| `remind past [clear\|rm <n> …]` | | list the [reminders that went off](/guides/productivity/#past-reminders), the last one first (tap one to put `remind 10m <text>` in the prompt) / remove them all / remove those you name |
| `gui reminders` | | open the [Reminders screen](/guides/productivity/#reminders-screen): add, edit, snooze and cancel reminders, and set again the ones that went off |
| `timer [<5m\|1h30m\|25> [<label>]]` | | start a timer in the clock app (with no arguments, show timers) |
| `timer 10 min tea` / `timer tea 10m` |  | the number and its unit apart, or the label first |
| `alarm [<HH:MM\|7am> [<label>]]` | | set an alarm in the clock app (with no arguments, show alarms) |
| `alarm in 8h` / `alarm <days> <HH:MM> [<label>]` |  | an alarm after a span, or on days that repeat: `alarm weekdays 6:30 gym` |
| `alarms` / `stopwatch` | | open the clock app |
| `agenda [<days>]` | | upcoming calendar events (3 days by default, up to 31), with your [reminders and todos](/guides/productivity/#reminders-and-todos-in-the-agenda) that have a due day among them; tap an event to open it, a todo to mark it done. `allow calendar` asks for calendar access |
| `agenda <day>` |  | the events of a day, or of some: `agenda tomorrow`, `agenda fri`, `agenda weekend`, `agenda next week` |
| `gui agenda` | | open the [Agenda screen](/guides/productivity/#agenda-screen): events, reminders and todos of the next 14 days, by day; tap one to open it |

## Plugins

| Usage | Description |
| --- | --- |
| `plugins` | open the plugin manager (the Plugins tab in Settings); `plugins <sub>` works like `plugin <sub>` |
| `shaders` | open the Shaders tab; `shaders <sub>` works like `shader <sub>` |
| `plugin <sub> <name>` | manage plugins; see the subcommands below |
| `lua <code>` | run Lua 5.4 code |
| `js <code>` | run JavaScript code (QuickJS) |
| `api [lua\|js]` | open the [plugin reference](/scripting/editor/#reference) the editor shows, for Lua or, with `js`, JavaScript; a tap copies an entry |
| `= <expr>` | [calculator](/guides/web-and-calculator/#calculator): `= 5 km in mi`, `= 5 ft 10 in in cm`, `= 100 usd in eur`, `= 20% off 80`, `= 9:30 + 1h45m`, `= 255 in hex`. Without the `=` too, unless an app has that name |
| `status [clear <name\|all>]` | show plugins' status lines, with the pinned ones marked; `clear` removes those of the plugins you name, or all of them |
| `follow [<plugin>]` | show a plugin's status line [outside Kolahal](/getting-started/basics/#follow-a-line), as a notification: a chip in the status bar on phones that show Android 16's Live Updates. Alone, it says what is followed and since when |
| `unfollow` | stop following it |
| `skill.md [shaders\|widgets]` | copy a [guide for an AI assistant](/scripting/overview/#writing-one-with-an-assistant) on writing plugins and shaders; with `shaders` or `widgets`, a shorter guide for just that. It isn't suggested or listed: type it in full |

`plugin` subcommands:

| Subcommand | Description |
| --- | --- |
| `plugin ls` | list plugins with their timers, flags and last result (plain `plugin` and `plugin list` do the same) |
| `plugin get [<name>\|<source>/<name> …] [--refresh] [--replace]` | list the [shared plugins](/scripting/overview/#getting-plugins-from-others) of every source, or install or update those you name; a name goes to the first source that has it; one that uses something private, or comes from a source you added, asks first on a sheet; `--replace` overwrites a copy you edited (alias `install`) |
| `plugin sources` | list the [sources](/scripting/overview/#your-own-plugins-repository) of Get plugins, with their addresses, how many plugins each has and when it was read |
| `plugin source add <owner/name\|link>` | add a source: a GitHub repository as `owner/name`, or an `https://` link to an `index.json`. Kolahal doesn't check its plugins |
| `plugin source rm <name>` | remove a source you added; the plugins you installed from it stay |
| `plugin new <name>[.lua\|.js] [lua\|js] [<template>]` | create a plugin of your own and open the editor; a [template](/scripting/library/#templates) is a word such as `command`, `widget`, `page` or `timer` |
| `plugin edit <name>` | open the plugin in the [editor](/scripting/editor/), a window of its own with its own card in Recents |
| `plugin run <name> [<words>]` | run now; the words become its `args`, as when you run it by name. It writes to the log: `gui <name>` opens a plugin's [page](/scripting/api/#pages). It runs one that shares an app's name, which typed alone opens the app |
| `plugin cat <name>` | print the code with line numbers (alias `show`) |
| `plugin diff <name>` | compare your copy with the shared version; a newer one is downloaded. Lines only in the shared version show as `-` (red), your lines as `+`, with three unchanged lines around each change. Copy text on the first line copies a plain diff |
| `plugin pictures <name>` | make [pictures](/scripting/pictures/) of its page, its widget and what it prints, to save or share with the plugin |
| `plugin every <name> <15m\|30m\|2h\|1d\|off>` | set an interval timer |
| `plugin at <name> <HH:mm[,HH:mm…]\|off>` | set daily times |
| `plugin notify <name> on\|off` | allow `notify()` for this plugin, or not |
| `plugin widget <name> on\|off` | offer its widget in **Add widget**, or not; a placed one says it's off |
| `plugin page <name> on\|off` | let `gui <name>` open its page, or not: then it writes to the log |
| `plugin on\|off <name> …` | turn a plugin on or off (aliases `enable`, `disable`) |
| `plugin triggers` | list plugins with `@on` lines and the events they run on (alias `events`) |
| `plugin access <name>` | show each [access switch](/scripting/overview/#switching-access-off), on or off; tap one to put the command that changes it in the prompt. It also says when the plugin has [internet and private data](/scripting/overview/#internet-and-private-data) |
| `plugin allow\|deny <name> <what…>` | turn access on or off: `internet`, `header` (pinned at the top), an `@uses` item, an `@on` event, or `notify` |
| `plugin pin\|unpin <name> …` | show the plugin's status line in the [pinned header](/getting-started/basics/#the-pinned-header), or stop showing it |
| `plugin secret <name> [<NAME> [--clear]]` | list the plugin's [secrets](/scripting/overview/#api-keys-and-other-secrets) and whether each is set. With a secret's name, open a box to set it (`--clear` deletes it; alias `secrets`) |
| `plugin set <name> [<option> [<value>\|--reset]]` | list the plugin's [options](/scripting/overview/#options) and their values. With an option and a value, set it (`""` sets an empty text, `--reset` restores the default). A number, a day (`2026-12-25`), a time (`07:30`) or an app (its name) is checked first (aliases `option`, `options`) |
| `plugin data <name> [clear]` | list what the plugin [keeps](/scripting/overview/#stored-data), one key and value to a line, sorted by key, and how much its database takes. With `clear`, clear it: the log offers **Undo** for a few seconds. Its code and settings stay |
| `plugin mv <name> <new-name>` | [rename the plugin](/scripting/overview/#renaming-a-plugin) (alias `rename`) |
| `plugin rm <name> …` | delete the plugin with its timers, data and status line, and turn off the [rules](/guides/rules/) that ran it; **Undo** under the log brings it back for a few seconds, except when a run is still using its database, and then the line says so (aliases `remove`, `delete`) |
| `plugin dir` | pick a sync folder (alias `folder`) |
| `plugin export` | write every plugin and `kolahal.json` to the folder |
| `plugin import` | read plugins back from the folder |

Plugin names can use lowercase letters, digits, `-` and `_` (up to 40 characters). A plugin name can't be the name of a built-in command.

The old forms `script` and `gui scripts` still work when typed in full.

## Terminal

| Usage | Aliases | Description |
| --- | --- | --- |
| `help [<command>]` | `?` | show every command in its section: its name, what it does, and its arguments in a muted line under that. Each section heading says how many commands it has. With a command, show that command in full: what it does, each way to use it, its other names, and a link here |
| `help <words>` |  | find the commands by what they do: `help flashlight`, `help screen brightness` |
| `help learn [next\|list\|<command>]` |  | learn the commands one at a time, each with a line to try. `next` goes on without trying it, `list` shows the ones that are left, and a command's name shows its lesson |
| `history` | | recent commands (tap one to use it again) |
| `clear [history\|all]` | `cls` | clear the screen, the ↑ history, or both |
| `backup [now\|every <daily\|weekly\|off>\|dir]` | | write the [backup file](/guides/backup/#automatic-backups), a zip, to your backup folder now, set automatic backups, or pick the folder. `backup safety-copy` says of which day the last [safety copy](/guides/backup/#a-safety-copy-on-the-phone) is, and brings it back when the database is damaged |
| `log only <name\|kind>` / `log all` | | show only the lines of one plugin, feed or app, or of one kind (`commands`, `plugins`, `feeds`, `notifications`, `apps`, `calls`, `reminders`, `links`, `starred`). This lasts until `log all`, ✕, Back or another command |
| `/<words> @<day\|links>` |  | [search the log by day and kind](/getting-started/basics/#searching-by-day-and-kind): `/parcel @yesterday`, `/@links @fri`, `/@xkcd @12dec` |
| `fresh` | | show a clean screen now, like `log.fresh`. Nothing is deleted: "▴ N earlier lines" brings it back. Not added to the log |
| `scramble [on\|off]` | | scramble home for a [screen recording](/reference/privacy/#screen-recordings): every line keeps its shape and colors but none of its text, and pictures show as plain blocks, until `scramble off`. Nothing stored changes |
| `restart [plugins]` | `reboot` | restart the launcher, or stop running plugins. After home [stopped several times in a row](/reference/privacy/#crash-reports), it brings back what that start left out |
| `update [install]` | | checks whether a newer release is out. `install` downloads it, checks it's signed with Kolahal's key and opens Android's installer. In the Google Play build, `update` opens Kolahal's page on Google Play, where Play shows Update if one is due, and `update install` says so |
| `alias [name = command] [--eager]` | | list or define [aliases](/guides/apps/#aliases). With `--eager` the alias expands as soon as its name is typed, and `RET` at the end of the expansion presses Enter too. Quotes keep spaces: `alias gg = 'gui '`. `gui alias` opens them on a screen, to add and edit |
| `unalias <name> …` | | remove an alias |
| `when <event>: <command>` | | run a command when something happens: `when headset: open music`. A [rule](/guides/rules/) can say at what time (`after 22:00`), and for a notification from which app and with which words |
| `when [on\|off\|run\|rm <n>]` | | list your rules, numbered, or turn one on or off, run it now, or delete it. `gui when` opens them on a page |
| `config [ls\|set\|get\|reset] <key> <v>` | `set` | settings (with no arguments, opens the settings screen) |
| `echo <text>` | | print text |
| `tts <text>` | | speak a text aloud with the phone's text to speech engine. A new text or a call stops it, and then the commands after its `&&` don't run. Music gets quieter while it speaks. In quotes, a text is always spoken: `tts "stop"` |
| `tts stop` | | stop speaking (`tts` alone does the same) |
| `tts voices` | | list the voices that work offline (tap one to use it) |
| `tts voice <name>` | | use a voice, or the best one for a language, such as `en-GB`. `tts voice default` goes back to the phone's own |
| `tts speed <0.5-2>` | | how fast it speaks: `0.5` `0.75` `1` `1.25` `1.5` `1.75` `2` |
| `tts settings` | | open Android's text to speech settings, where you choose the engine and add voices |
| `date [<place>...]` | `time` | current date and time. With places, shows the time in each place and how far ahead or behind it is. A place can be a city (`tokyo`, `new york`), a zone (`Asia/Tokyo`), `utc`, or an offset like `+5:30` |
| `date <day>` |  | the weekday of a day and how far away it is: `date 14 march`, `date next fri`, `date in 3 weeks`, `date 90 days ago`. `date until 14 march` and `date since 3 dec` count the days, and `date 3 dec to 14 march` those between. Tap a day still to come to set a reminder on it |
| `cal [<month>] [<year>]` | | show the month as a calendar, with today in bold: `cal`, `cal dec`, `cal dec 2027`, `cal 2027-12` |
| `t <command>` | | run a command line in [Termux](/guides/termux/) in the background: what it prints comes back to the log, stderr in the error color, and a non-zero exit code on a line under it. The whole line is Termux's, its `\|` and `&&` too. Off until you [turn it on](#turning-commands-off). Never runs without Enter, and plugins can't send it |
| `t open <command>` | | run the line in a new Termux session, and open Termux on it |

## Look

How home looks: its colors, its font, what is drawn over it and what is behind it. See
[Themes and settings](/guides/themes-and-settings/) and [Shaders](/scripting/shaders/).

| Usage | Aliases | Description |
| --- | --- | --- |
| `theme <name>` | | `rose-pine` (the default) `green` `amber` `mono` `dracula` `solarized` `gruvbox` `gruvbox-material` `nord` `material-you` `material-you-soft` `material-you-tinted` `material-you-black`; each has a [dark and a light version](/guides/themes-and-settings/#light-and-dark). The `material-you` ones take their colors from [your wallpaper](/guides/themes-and-settings/#material-you), on Android 12 and newer |
| `font [<name>\|import\|sans [off\|prompt\|all]]` | | terminal font: `system` `jetbrains-mono` `fira-code` `ibm-plex-mono` `source-code-pro` `iosevka` `custom`. With no arguments, lists them (tap one to use it). `import` picks a .ttf/.otf file. `sans prompt` uses the system font for the prompt, and `sans all` for everything (`font.sans`) |
| `shader [<name>\|use <name>\|ls\|on\|off]` | | a [shader](/scripting/shaders/) over home and the screens, on Android 13 and newer: one you installed, or one of yours (`shader use <name>` does the same as `shader <name>`). Alone, or with `ls` or `list`, it lists them. With one that isn't installed, a line says so, and a tap on it gets it and turns it on. `on` brings back the last one, also after it was turned off because Kolahal stopped; `off` always works |
| `shader set <name> <parameter> <value>` · `shader reset <name>` | | change a shader's [parameters](/scripting/shaders/#parameters), such as the amount of snow, and reset them |
| `shader set <name> <image> none` | | remove a shader's [photo](/scripting/shaders/#a-photo); without `none`, a tap opens its settings, where you choose it. Resetting its parameters keeps the photo |
| `shader follow <name> <parameter> <value>` · `shader values` | | let a parameter [follow a value](/scripting/shaders/#values-to-follow), such as `battery`, `todos` or one a plugin gives; `values` lists them |
| `shader play <name>` · `shader words <name> <words>` | | play a [one-off shader](/scripting/shaders/#one-off-shaders), such as `hearts`, once over home; `words` plays it when a notification has one of them, also [over the app in front](/scripting/shaders/#over-other-apps) |
| `shader get [<name> …]` · `shader get <name> --use` · `shader get --update` | | [shared shaders](/scripting/shaders/#getting-shaders): `get` lists them and marks those with a newer version, or installs or updates the ones you name; `--use` also turns it on; `--update` updates every one you installed |
| `shader check\|save\|rm <name>` · `shader reload` | | work with the installed shaders and [your own](/scripting/shaders/#adding-your-own): `check` says whether one compiles and what Kolahal sets for it, `save` writes its file to the plugin folder (`shader save template-tint` makes one of yours from a template), `rm` (or `remove`, `delete`) uninstalls it, or deletes one of yours, and takes several names, `reload` reads the folder again |
| `shader edit <name>` | | open a shader's code in the [editor](/scripting/shaders/#editing-one), a window of its own with its own card in Recents |
| `wallpaper` | | says what the home screen wallpaper is: yours, the theme's color or a shader, and the lock screen's when it differs. Then it lists what the wallpaper can become, each as a line to tap |
| `wallpaper theme` | | a plain wallpaper in your theme's color, so your wallpaper doesn't flash when you swipe home. It follows the theme until you set another wallpaper. Kolahal asks you to confirm first, because the old wallpaper can't be restored. The lock screen wallpaper doesn't change. **Settings → Look & feel → Wallpaper** has it too, with a shader and Android's list beside it. See the [FAQ](/reference/faq/#what-wallpaper-theme-does) |
| `wallpaper shader <name>` | | open Android's own preview with a shader as your [live wallpaper](/scripting/shaders/#as-a-live-wallpaper), to set it for the home screen, the lock screen or both |
| `wallpaper live` | | open Android's own list of live wallpapers, for a phone whose wallpaper settings don't link to it |
| `wallpaper picture <name>` |  | <Lab feature="picture" /> make a [still picture](/scripting/shaders/#a-still-picture) of a shader: save it, share it or set it as the wallpaper |

With `shader crt` (or [another one you installed, or one of yours](/scripting/shaders/)), the phone's
graphics chip draws an effect over home and the screens, on Android 13 and newer. `shader off` turns it off.
They are in the **Shaders** tab too.

## Widgets

See [Widgets](/guides/widgets/).

| Usage | Aliases | Description |
| --- | --- | --- |
| `widgets` | | open Settings → Widgets → Arrange widgets: your placed widgets; add, resize and arrange them. `widgets <sub>` works like `widget <sub>` |
| `widget add` | | open the widget picker; the widget goes on the widgets page shown last, page 1 at first |
| `widget ls` | | list placed widgets as text lines (tap one to open Arrange widgets); with more than one page, under each page's name (tap a name to turn home to that page); plain `widget` does the same |
| `widget page [<page>]` | | turn home to the widgets page: page 1, or the page in that place (`widget page 2`) or with that name, or the start of one (`widget page work`). If `widgets.show` is `off`, it says so; tap the line to turn the page on |

## Device

| Usage | Aliases | Description |
| --- | --- | --- |
| `settings` | `prefs` | Kolahal settings screen (with backup import and export) |
| `gui [<name>]` | | open one of Kolahal's screens, in either home style. `gui notes` opens [Notes](/guides/productivity/#notes-screen), `gui todo` the [Todo list](/guides/productivity/#todo-screen) (`gui todo 2` or `gui todo #12` on [that todo's page](/guides/productivity/#a-todos-page)), `gui reminders` the [Reminders screen](/guides/productivity/#reminders-screen), `gui usage` the [Usage screen](/guides/apps/#usage-screen), `gui feeds` the [Feeds window](/guides/feeds/#feeds-window) with every feed's items, `gui totp` (or `gui 2fa`) the [2FA codes](/guides/two-factor-codes/), `gui agenda` the [Agenda screen](/guides/productivity/#agenda-screen), `gui when` (or `gui rules`) your [rules](/guides/rules/#the-rules-page); these eight open only this way, each in a window of its own with its own card in Recents. `gui config` opens every [configuration key](/reference/config/) with its controls, and `gui alias` your [aliases](/guides/apps/#aliases-screen), to add and edit, also only this way. `gui settings`, `gui plugins`, `gui shaders`, `gui widgets`, `gui setup` and `gui tour` do the same as the command of that name, which still works. A command turned off in `commands.off` isn't listed or opened. `gui <plugin>` opens a plugin's [page](/scripting/api/#pages), each plugin's in [a window of its own](/scripting/api/#a-window-for-each-plugin). Alone, it lists them; tap one to open it |
| `setup` | | setup checklist page |
| `tour` | | a page-by-page tour of how Kolahal works, with a few first settings |
| `unlocks [<days> \| yesterday \| week \| month]` | | unlock counts (1–30 days); `week` and `month` as a chart; `month` also with the trend and a line per week |
| `fetch` | `neofetch`, `fastfetch` | a summary of this phone and Kolahal, in fastfetch style, under `name@device` (`user.name`). It shows Kolahal's icon next to the Android version, device, kernel, uptime, Kolahal's version, apps, plugins, feeds, theme, font, display, CPU, memory, storage, battery, network and today's unlocks, then the theme's colors |
| `allow [<what>]` | | the Android permissions Kolahal can use, each with whether it is allowed; tap one to allow it. `allow <what>` asks for one, or opens its page in Android's settings ([below](#allow)) |
| `crashes [share\|clear] [<n>]` | | crash reports kept on this phone, newest first (tap one to share it). `share` opens the share sheet with report `n` (by default, the newest). `clear` deletes all reports. See [Privacy](/reference/privacy/#crash-reports) |
| `home` | | choose the default home app |
| `lock` | | lock the screen (needs the accessibility service: `allow lock`) |
| `shade` | | pull down the notification shade |
| `system` | | Android system settings |

### allow

`allow` lists each permission with a word for it. `allow <word>` asks Android for that one when
Android can ask, and otherwise opens the page in Android's settings where you turn it on. Once you
say no to a permission Android asks for, `allow <word>` opens Kolahal's page in Android's settings
instead. The [setup checklist](/getting-started/setup/) has the same list.

| Usage | Android's name | What it is for |
| --- | --- | --- |
| `allow usage` | Usage access | screen time, data use and accurate unlock counts |
| `allow send-notifications` | Notifications | Kolahal sends you notifications: reminders, plugins, feeds |
| `allow read-notifications` | Notification access | Kolahal reads your notifications: `notifs`, `media`, plugins with `@uses notifications` |
| `allow lock` | Accessibility (Kolahal screen lock) | `lock` and double-tap to lock. Kolahal first says what the service does and asks |
| `allow dnd` | Do Not Disturb access | `dnd`, `ring silent` and plugins with `@uses dnd` |
| `allow settings` | Modify system settings | `brightness`, `rotate` and `screen-timeout` |
| `allow contacts` | Contacts | `call`, `sms` and `contacts` by name. Full build only: the Play build uses Android's contact picker |
| `allow calendar` | Calendar | `agenda`, the Agenda screen, the agenda widget and plugins with `@uses calendar` |
| `allow calls` | Call log | calls in the log, and `calls`. Full build only |
| `allow alarms` | Alarms & reminders | reminders, plugins' daily times and the runs they set themselves on the minute (Android 12 and newer) |
| `allow battery` | Unrestricted battery | timer plugins and feeds run on time |
| `allow overlay` | Display over other apps | a [one-off shader](/scripting/shaders/#over-other-apps) plays over the app in front (Android 13 and newer). Not on Android Go and other low-memory phones, which can't allow it |

`allow` is about Kolahal's own permissions. What one plugin may use is its own switches:
`plugin allow|deny <name> <what>`.

## Screens

These take the whole screen, like a program in a terminal, in your theme's colors and font. A tap,
Back or Home closes them, and so does any key on a hardware keyboard: a character you type goes on
into the prompt (except `q`, which only quits).

The screens are commands of the [TTY home style](/reference/config/#tty-home-style)
(`home.style tty`). In the default style they aren't suggested or listed, and their names are plain
words: `top` finds an app of that name, as any other word does.

| Usage | Aliases | Description |
| --- | --- | --- |
| `top` | | this phone and Kolahal at a glance, updated every second |
| `decode` | | the log lines on home scramble and settle again |
| `tty [<name>]` | | one of the screens by name, in either home style: `tty top`, or `tty tty-clock` for a [plugin's](#plugin-screens). Alone, it lists them; tap one to open it |

What the screens show:

- `decode`: the log lines on home scramble into random characters and settle into their text again, in
  one wave after another for as long as it is open. They stay where home has them, in home's own
  look, search results and `log only` included, and a line that comes in while it runs decodes in too.
- `top`: this phone and Kolahal at a glance, as the Unix `top` shows a computer, updated every
  second. The first line has the time, how long Kolahal has been running and today's unlocks. Under
  it are bars for the battery, the phone's memory, Kolahal's own memory and today's screen time
  (with usage access: `allow usage`). Then comes a table of your plugins: when each one last ran,
  how it ended, and when its timer runs it next. The latest run is at the top. From a
  [daily limit](/guides/apps/#daily-limits), today's unlocks and screen time are in the warning or
  error color, with the limit after them.

They pause while the screen is off or another app is open, and close if you're away for more than
30 seconds. In battery saver they run at a lower frame rate. With **Remove animations** on in
Android's accessibility settings, or while the phone is hot, `decode` shows the plain text, and the
bottom row says which of the two it is. `top` and a plugin's screen go on.

Instant launch never opens them, and plugins can't run them: type the whole name and press Enter.
In the TTY style `top` and `decode` are Kolahal's commands, so each runs the screen, not an alias, a
plugin or an app of that name. To use the name for something else there, turn the command off in
**Settings → Commands**. A plugin of yours named `top` still runs with `plugin run top`, and
`plugin mv top <new-name>` renames it. In the default style the name is yours again: your alias,
your plugin or the app.

### Plugin screens

A plugin can draw a full-screen screen of its own with [`tty.screen`](/scripting/api/#ttyscreenspec). Such
a plugin is a command: type its name, or `tty` and its name. In the default style it isn't suggested or
listed, but its whole name still runs it.

Get plugins has [some to install](/scripting/library/#screens): falling characters (`tty-matrix`),
growing pipes (`tty-pipes`), a steam locomotive (`tty-sl`), a large clock (`tty-clock`) and a startup
sequence (`tty-boot`). `plugin get tty-clock` installs one, and `tty-clock` runs it. Before Kolahal
1.25.0 these five were commands of Kolahal: `matrix`, `pipes`, `sl`, `clock` and `boot`.

### Screensaver

With `screen.saver` set to `decode`, or in the [TTY home style](/reference/config/#tty-home-style) to
an installed [screen plugin](#plugin-screens) such as `tty-matrix`, that screen opens over
home after `screen.saver-after` minutes (5 by default) without a touch, while the log page shows and
nothing is open or typed. With `keyboard.on-home` on, the keyboard being up doesn't count as typing:
the screensaver puts it away, and it comes back when the screensaver closes. The first touch or key
only closes it. It never starts while the screen is
off, in battery saver, or with **Remove animations** on. Your phone usually turns its screen off
sooner, so you'll mostly see it on a charger. Set it in **Settings → Look & feel → Screensaver**.

A plugin runs as when you type its name, but nothing of the run goes to the log, and it needs its
**Full screen** access as always. It gets no taps or keys as the screensaver. As nobody is there, it
can't run commands or open links either, and can change your wallpaper once every 15 minutes at most.
A screen that closes by itself, such as `tty-sl`, comes again after `screen.saver-after` minutes more.
If a plugin isn't installed, is off or fails, home stays as it is until you touch it and leave it alone again.
`config screen.saver` and Settings say why it shows nothing. A plugin you rename stays the screensaver.

If your screensaver was `matrix`, `clock` or `pipes` before Kolahal 1.25.0, it is set to the plugin
`tty-matrix`, `tty-clock` or `tty-pipes` now, and works again once you install it.

## Turning commands off

You can turn off the commands you don't use: **Settings → Commands** has a switch for each one.
This helps when a command has the name of an app you open often. With `maps` off, typing `maps`
opens Maps.

The list is long, so the page has a search field at the top. Type a few letters to find a command:

- by its name: `wiki`;
- by what it does: `screen time` finds `usage`;
- by another name for it: `youtube` finds `yt`.

A command that is off:

- isn't suggested, and `help` doesn't list it (`help` names the commands that are off at the end);
- doesn't run, by its name or its other names: with `yt` off, `youtube` opens the YouTube app;
- can't be run by plugins or gestures either, or by a tap on a command line you typed.

Kolahal's own buttons still work: a tap on the header's todo count still runs `todo`, and "tap to
allow" lines still run `plugin` and `allow`, even with those commands off. So does the setup
checklist.

`help`, `config` and `settings` always stay on, so you can turn the others back on. From the
prompt: `config set commands.off yt,wiki,maps`, and `config set commands.off none` turns them all
back on.

### Off until you turn it on

`t`, which runs a command in [Termux](/guides/termux/), is off until you turn it on: its switch in
**Settings → Commands** starts off, and `help` doesn't list it as one you turned off. While it is off, `t` isn't
a command's name at all: an alias or a plugin of yours called `t` works, and so does a backup that has one.
Once it is on, the command wins.

From the prompt: `config set commands.on t`, and `config set commands.on none` turns it off again. A command
in `commands.off` stays off, whatever `commands.on` says.

## Profiles

| Usage | Description |
| --- | --- |
| `work [on\|off\|status]` | pause / resume the work profile |
| `private [on\|off\|status]` | lock / unlock the private space |

## Profile flags

If you have a work profile, a private space or cloned apps, app commands take a flag to choose one:

- `-w`: work
- `-p`: personal
- `-s`: private space
- `-c`: clone

See [Work profile & private space](/guides/profiles/).
