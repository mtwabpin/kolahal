---
title: Configuration keys
description: Every Kolahal setting with its type, default and meaning.
---

You can change settings on the [settings screen](/guides/themes-and-settings/#settings-screen) or with
`config set <key> <value>`.

- `config ls` lists every key with its current value. `*` marks keys that you changed from the default.
- `gui config` lists every key with its controls, grouped by prefix, with a search and a filter for changed keys.
- `config reset <key|all>` restores the default.

Types:

- **bool**: `on`/`off` (or `true`/`false`, `yes`/`no`, `1`/`0`)
- **number**: a whole number in the range shown
- **choice**: one of the listed values
- **text**: any text

## Header

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `header.show` | bool | `off` | show the [header](/getting-started/basics/#the-header), the line at the top of home, with the parts you chose on each side. When off, only the [pinned header](/getting-started/basics/#the-pinned-header) is at the top, and you open settings with `settings` |
| `header.below-bar` | bool | `on` | with the status bar hidden (`screen.hide-bars`), put the header below the status bar's area instead of next to the camera. When the status bar is shown, the header is always below it |
| `header.padding` | number 0–24 | `6` | space (dp) above and below the header's text. The header is one line of text with this much above and below it (31 dp at font size 14). Not in Settings |
| `header.left` | header modules separated by commas, or `none` | `time,date` | the header modules on the left side, from left to right. Any of `time` `date` `battery` `alarm` `todo` `network` `unlocks` `profiles` `settings` `memory` `storage` `speed` `temperature`. Each module can be on one side only. Also in Settings → Header → Arrange the header |
| `header.right` | as `header.left` | `alarm,todo,battery` | the header modules on the right side, from left to right. If they don't fit, modules in the middle are left out first |
| `header.<module>.tap` | text | empty | a command that a tap on that header module runs, as if typed at the prompt, for any module of `header.left`: `header.memory.tap`, `header.time.tap` and so on. Empty: what the module opens by default. On the module's page in Settings → Header → Arrange the header (tap the module) |
| `header.memory.shows` | choice: `percent` `used` `free` | `percent` | what the `memory` module shows: the share in use (`67%`), the gigabytes in use of the total (`5.1/7.6G`), or the free ones (`2.5G`). On the module's page |
| `header.memory.warn` | choice: `90` `80` `never` | `90` | the `memory` module turns the warning color when more than this share is in use. On the module's page |
| `header.memory.error` | choice: `low` `95` `never` | `low` | the `memory` module turns the error color when Android says memory is low (`low`), or when more than 95 % is in use. On the module's page |
| `header.memory.label` | text, up to 8 characters | `mem` | the word before the `memory` figure in the TTY style. Empty: the figure alone. On the module's page |
| `header.storage.shows` | choice: `free` `used` | `free` | what the `storage` module shows: the free space (`41G`) or the space in use (`87G`). On the module's page |
| `header.storage.warn` | choice: `10` `20` `never` | `10` | the `storage` module turns the warning color when less than this share is free. On the module's page |
| `header.storage.error` | choice: `5` `never` | `5` | the `storage` module turns the error color when less than 5 % is free. On the module's page |
| `header.storage.label` | text, up to 8 characters | `disk` | the word before the `storage` figure in the TTY style. Empty: the figure alone. On the module's page |
| `header.speed.shows` | choice: `both` `down` `up` | `both` | what the `speed` module shows: the download and upload speeds, or one of them. On the module's page |
| `header.speed.offline` | choice: `dashes` `hide` | `dashes` | what the `speed` module shows while the phone is offline: dashes, or nothing (`hide`), and then it takes no room. On the module's page |
| `header.temperature.unit` | choice: `c` `f` | `c` | the unit of the `temperature` module: degrees Celsius or Fahrenheit. On the module's page |
| `header.temperature.warn` | choice: `android` `40` `never` | `android` | when the `temperature` module turns the warning color: at Android's heat warning, and the error color when Android says it's severe (Android 10 and newer); over 40 °C (104 °F); or never. On the module's page |
| `header.time.hours` | choice: `clock` `12` `24` | `clock` | whether the `time` module shows 12- or 24-hour time: as `clock.24h` says, or always one of them. On the module's page |
| `header.time.seconds` | bool | `off` | show seconds in the `time` module. It then changes each second while the home screen is on screen. On the module's page |
| `header.pinned` | bool | `on` | show the [pinned header](/getting-started/basics/#the-pinned-header), the line under the header with what's playing and the plugins you pinned. When off, it takes no room, and the plugins stay pinned |
| `header.pinned-seconds` | number 2–60 | `5` | how many seconds each item in the pinned header shows before the next one. Not in Settings |
| `header.pinned-dots` | number 0–10 | `3` | dots at the end of the pinned header that show which item is on the screen, for up to this many items; a tap on them shows the next one. `0`: never. Not in Settings |
| `header.pinned-bar-above` | number 0–16 | `5` | space (dp) between the pinned header's text and its progress bar. Not in Settings |
| `header.pinned-bar-below` | number 0–16 | `5` | space (dp) under the pinned header's progress bar, before the log. Not in Settings |
| `clock.24h` | bool | `off` | use 24-hour time in the header and log |
| `agenda.todos` | bool | `on` | show reminders and todos with a due day in the `agenda` command and on the [Agenda screen](/guides/productivity/#agenda-screen), among the calendar's events. On the Agenda screen's menu. An Agenda widget has this choice on its own settings page |
| `user.name` | text | `kolahal` | your name in `name@device`, in `fetch`. Up to 32 characters, with no spaces or `@` |

## Appearance

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `theme.name` | choice: `rose-pine` `green` `amber` `mono` `dracula` `solarized` `gruvbox` `gruvbox-material` `nord` `material-you` `material-you-soft` `material-you-tinted` `material-you-black`, or [one you made](/guides/themes-and-settings/#your-own-themes) | `rose-pine` | color theme (also `theme <name>`). The phone's dark mode chooses its dark or [light version](/guides/themes-and-settings/#light-and-dark). The `material-you` ones take their colors from [your wallpaper](/guides/themes-and-settings/#material-you), on Android 12 and newer |
| `theme.always-dark` | bool | `off` | always use the theme's dark version, even in light mode |
| `screen.hide-bars` | choice: `none` `status` `both` | `none` | which of Android's bars Kolahal hides: `status` hides the status bar at the top (time, battery, notifications), and `both` hides it and the navigation bar at the bottom. A swipe from its edge shows a hidden bar for a moment. In Settings it is **Hide system bars** |
| `font.family` | choice: `system` `jetbrains-mono` `fira-code` `ibm-plex-mono` `source-code-pro` `iosevka` `custom` | `jetbrains-mono` | terminal font (also `font <name>`). `custom` is a .ttf/.otf file you imported with `font import` |
| `font.sans` | choice: `off` `prompt` `all` | `off` | use the system font instead of the terminal font, for the prompt or for the whole terminal (also `font sans <mode>`). Lists with aligned columns and the plugin editor keep the terminal font |
| `font.size` | number 10–24 | `14` | terminal font size (sp). Pinching the log also changes it |

## Screens

The full-screen [screens](/reference/commands/#screens), such as `matrix` and `clock`.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `screen.saver` | choice: `off` `matrix` `clock` `pipes` `decode` | `off` | a screensaver: this screen opens over home after `screen.saver-after` minutes without a touch, while the log page shows and nothing is open or typed. The first touch or key only closes it. It never starts while the screen is off, in battery saver, or with Android's **Remove animations** on. `matrix`, `clock` and `pipes` draw the character grid, so they run only with `home.style tty`: in the `gui` style Settings offers `off` and `decode`, and one of the others is off there and comes back with the TTY style (`config get` says so) |
| `screen.saver-after` | number 0–60 | `5` | minutes without a touch before the screensaver starts; 0 is 30 seconds. Settings shows it while the screensaver is on in the home style |
| `screen.shader` | choice: `off`, or the name of an installed shader or [one of yours](/scripting/shaders/#adding-your-own) | `off` | a [shader](/scripting/shaders/) over home and the screens (also `shader <name>`). Needs Android 13 or newer; on older versions nothing is drawn. It is on the **Shaders** tab |
| `screen.shader-fade` | number 0–100 | `100` | how much a [shader](/scripting/shaders/)'s picture gives way low on the screen, where the newest lines are, in percent. At 0 the picture goes down to the bottom. Effects over the text, such as `crt` and `paper`, don't fade. It applies on home and the full-screen screens, where the log is. It is in **Settings → Shaders** |
| `screen.shader-touch` | bool | `on` | shaders react to touch, such as a ripple where you tap. Off, a touch changes nothing in a shader: on home, the screens and the [live wallpaper](/scripting/shaders/#as-a-live-wallpaper), each is drawn as [before the first touch](/scripting/shaders/#uniforms). It is in **Settings → Shaders** |
| `screen.shader-fps` | choice: `30` `60` `120` | `60` | [maximum frame rate](/scripting/shaders/#maximum-frame-rate): the most frames a second a moving shader is drawn at, on home, the screens, the widgets pages and the live wallpaper. A higher rate makes fast motion smoother and uses more battery. A shader with slow motion keeps its own lower rate. It is in **Settings → Shaders** |
| `screen.shader-still` | bool | `off` | [battery optimization mode](/scripting/shaders/#battery-optimization-mode): shaders don't animate, so they use less battery, on home, the screens, the widgets pages and the live wallpaper. A shader is drawn again when something it shows changes or a plugin asks, and doesn't react to touch. It is in **Settings → Shaders** |
| `screen.shader-over-apps` | bool | `off` | play a [one-off shader](/scripting/shaders/#over-other-apps) over the app in front when a notification has one of its words. Only a shader rated for other apps plays there; any other waits for home. Needs Android's Display over other apps access (`allow overlay`) and Android 13 or newer. Android Go and other low-memory phones can't allow that access, so Kolahal doesn't offer it there. It is in **Settings → Shaders** |

## TTY home style

With `config set home.style tty`, home is drawn on a character grid, like a terminal: one font size and
no pictures (an image shows its text, a person their initials). The widgets page stays as it is. The
`tty.…` keys set how one part of home is drawn, in either home style: `gui`, as in the default home
style, or `tty`, on the grid. Not in Settings.

The full-screen [screens](/reference/commands/#screens) (`matrix`, `clock`, `top`…) are commands of this
style only, and so are plugins that draw a screen of their own. The grid has whole lines only, so
three settings of the log differ here:

- `log.spacing`: any value but 0 is one empty line above each group, and 0 is none.
- `log.item-spacing` and `log.taller-taps` aren't settings of this style: a list's items have no
  gap between them and every line is one row, so Settings and `config` leave both out there.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `home.style` | choice: `gui` `tty` | `gui` | how home is drawn: `gui`, or `tty`, on a character grid |
| `tty.suggestions` | choice: `gui` `tty` | `gui` | the prompt's suggestions. On the grid they have no icons |
| `tty.selector` | choice: `gui` `tty` | `gui` | the app selector on the edge (`selector.rail`). On the grid it has one font size and no icons |
| `tty.keybar` | choice: `gui` `tty` | `gui` | the key bar. On the grid its keys are text |
| `tty.quick-actions` | choice: `gui` `tty` | `gui` | the quick actions (`$`): a bottom sheet, or a box on the grid |
| `tty.menu` | choice: `gui` `tty` | `gui` | the menu that a long press opens on a line, an app or the pinned header, and the `plugin secret` box: a bottom sheet, or a box on the grid |

## Log

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `log.time` | choice: `off` `commands` `groups` | `groups` | times on the right of log lines. `groups`: on the first line of each group and when the minute changes. `commands`: on the lines you type |
| `log.dim` | bool | `off` | dim output older than the latest command |
| `log.spacing` | number 0–40 | `5` | gap (dp) above each output group. A group is a command and its output, or a background batch (feeds, plugins). With `home.style tty` any value but 0 is one empty line |
| `log.item-spacing` | number 0–40 | `5` | gap (dp) between the items of a list in one group, such as stories, contacts or feed items. The color bar runs through it. The default home style only: with `home.style tty` there is no gap |
| `log.gutter` | bool | `on` | thin color bar at the left of each log line: the accent color for commands, the plugin's color for background output, red for errors |
| `log.line-height` | number 10–56 | `22` | minimum height of a log line, in sp. 22 is 22 dp at the default text size, and it scales with the phone's text size. With `log.taller-taps`, lines you can tap get +10, and two-column rows get +14. A line has up to 3 dp of padding above and below. The padding gets smaller as the height gets close to one line of text (19 at text size 14), and there is none at that height. A line is never shorter than its text. Plugin status lines in the header also use this height |
| `log.taller-taps` | bool | `off` | make lines you can tap a little taller, so they're easier to hit. When off, every line has the same height. The default home style only: with `home.style tty` every line is one row |
| `log.tables` | choice: `boxed` `plain` | `boxed` | how tables in plugin lines look: boxed (on a shaded box, with lines between rows) or plain (columns only); wider tables scroll sideways. Only `config` changes it |
| `log.fold` | number 0–60 | `8` | fold a log line taller than this many lines of text, under "▾ N more lines"; a tap shows the rest. A line only a line or two longer shows whole. `0`: never fold |
| `log.wallpaper` | number 0–100 | `0` | how much of the phone's wallpaper shows behind the log, in percent. `0` is none. A higher number shows less of the theme's color. A [scene shader](/scripting/shaders/#what-it-works-well-over) hides it while it is on |
| `chips.height` | number 20–64 | `44` | height (dp) of suggestion chips, the suggestion list's rows and app chips in the log |
| `log.keep-days` | number 1–365 | `60` | delete log lines older than this many days (checked at least twice a day). Typed commands are kept for the ↑ history, and `clear history` deletes them. Starred lines are kept |
| `log.keep-lines` | number 500–50000 | `5000` | delete the oldest log lines beyond this number. Typed commands are counted separately, so ↑ history is kept. Starred lines are kept and not counted. Only with `config set`: the settings screen doesn't show it |
| `log.tips` | bool | `on` | for your first two weeks, one line a day about something you haven't used yet. Tap it to try it |
| `log.source-chips` | bool | `off` | when you come back to new lines from two or more sources, name each one on a [chip over the prompt](/getting-started/basics/#new-lines-by-app). Tap a chip to see only its lines (only with `config`) |
| `log.fresh` | number 0–240 | `10` | show a clean home screen after you've been away this many minutes (0: never). Earlier output is one tap away. `fresh` does this at once |
| `log.fresh-on-lock` | bool | `off` | also show a clean home screen after the phone was locked, however short the time away, also when it was locked while another app was open. A screen that turned off without locking (inside Android's lock delay) doesn't count |
| `log.swipe-left` | choice: `copy` `delete` `star` `fresh` `run` `none` | `delete` | what a swipe left on a log line does: copy its text, delete it (with **Undo** for a few seconds), star it or remove its star, `fresh` (hide the lines above it, as **Fresh from here** does), run its command again (on a line that has one), or `none`: the line stays still, and the swipe turns home's page if there is one. While both swipes are the defaults, they follow the [page order](/guides/widgets/#page-order): with the log first, copy and delete trade sides |
| `log.swipe-right` | choice: `copy` `delete` `star` `fresh` `run` `none` | `copy` | what a swipe right on a log line does, with the same choices as `log.swipe-left`. While both swipes are the defaults, they follow the page order |
| `notifs.dismiss-on-delete` | bool | `on` | deleting a notification's line also [dismisses the notification](/guides/notifications/#deleting-a-line-dismisses-its-notification): after a swipe once **Undo** is gone, with **Delete line** at once. Ongoing ones, such as music or a call, stay. Clearing the log dismisses nothing. Off: deleting a line only removes it from the log. Needs notification access. Only `config` changes it |
| `feeds.log` | bool | `on` | post new feed items in the log |
| `feeds.log-lines` | 1–50 | `10` | how many new items per feed and refresh appear in the log. The rest appear as one "+N more" line |
| `feeds.read-shown` | bool | `off` | items posted in the log count as read. When off, only items you opened or listed count as read |
| `feeds.backlog-read` | bool | `off` | when you subscribe, the posts already in the feed count as read |
| `feeds.wifi` | bool | `off` | scheduled refreshes run only on Wi-Fi (unmetered networks). `feed fetch` always runs |

## Data

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `data.plan` | number 0–2000 | `0` | your mobile data plan for a month, in GB. `data month` then shows how much of it is used, the pace, and the days left. 0: no plan |
| `data.start-day` | number 1–28 | `1` | the day of the month your plan starts again. `data month` counts from there |

## Daily limits

A figure of today at or over its limit shows in the theme's warning color, and at one and a half times
the limit or more in its error color. Only how the figures look changes: nothing is blocked, and nothing notifies
you. Both are in **Settings → Header → Daily limits**.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `usage.screen-time-limit` | number 0–1440 | `0` | a daily limit for screen time, in minutes: `180` is 3 hours. It colors today's screen time in `usage` (with a line that says how far over it is) and in `top`, and plugins read it with `usage.today`. 0: no limit |
| `usage.unlock-limit` | number 0–500 | `0` | a daily limit for unlocks. It colors today's count in the header's `unlocks` module, in `unlocks` (with a line that says how far over it is, and each day's line by its own count), in `top` and in `fetch`. 0: no limit |

## Launching and suggestions

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `launch.top` | bool | `on` | Enter opens the best match when it starts with what you typed |
| `launch.single` | bool | `on` | open the app automatically when only one app matches |
| `launch.instant` | choice: `off` `apps` `all` | `all` | run without Enter when only one match is left. `apps`: apps only. `all`: apps and commands, including whole lines like `torch on`. Sensitive commands always need Enter |
| `launch.instant-letters` | number 1–6 | `2` | how many letters to type before an instant launch |
| `suggestions.idle` | bool | `off` | show most-used apps when the prompt is empty |
| `suggestions.icons` | bool | `on` | show app icons next to app suggestions, in the list and on chips, and on the apps the log lists |
| `suggestions.wrap` | bool | `off` | show the whole description of a command or setting in the suggestion list, over several lines. When off, it is one line, cut short |
| `suggestions.save-line` | bool | `off` | offer to [save a line](/getting-started/basics/#saving-a-typed-line) that is no command and no app, as a reminder, a todo or a note, or as a web search |
| `suggestions.auto` | bool | `on` | show suggestions only while you type (keyboard open or text in the prompt) |
| `suggestions.style` | choice: `list` `chips` | `list` | how suggestions look while you type. `list`: a list above the prompt, with the best match at the bottom, nearest your thumb, and command descriptions. `chips`: a strip of chips |
| `suggestions.rows` | number 1–2 | `2` | rows of suggestion chips while you type (with `suggestions.style chips`) |
| `selector.rail` | bool | `off` | show the app selector on an edge of the log while the keyboard is closed. Slide along it to a letter, then onto the list to pick an app. Lift your finger on an app to open it. While its list is open, the log fades out behind it |
| `selector.browse` | choice: `letters` `apps` | `apps` | what sliding along the edge does. `letters`: moves one letter at a time. The letter's apps appear next to your thumb, with the letter large beside it. `apps`: moves through the whole list, one app at a time when you slide slowly |
| `selector.filter` | bool | `off` | with `letters`, the list shows only the letter's apps, not the whole list scrolled to that letter |
| `selector.side` | choice: `right` `left` | `right` | the edge you slide on. The list of apps opens on the other side |
| `selector.position` | choice: `bottom` `middle` `top` | `bottom` | where the slide area is on the edge. Keep it away from the back gesture |
| `selector.handle` | bool | `on` | show the slim A–Z handle on the edge when `selector.letters` is off. When off, the handle is hidden but the selector still works |
| `selector.letters` | bool | `on` | show the letters along the edge when you aren't sliding, so you can see where to touch. Only letters that have apps are shown |
| `selector.height` | number 200–900 | `400` | length (dp) of the part of the edge you slide on. Shorter means your thumb moves less. The list uses the whole height. With gesture navigation, a touch starts the selector only in the middle 200 dp, where the handle is or the letters are brighter |
| `selector.actions` | choice: `far-side` `off` | `off` | app actions while picking. `far-side`: the actions open when you lift your finger on the far side of the list. `off`: you get them only by long-pressing in the open list. Not in Settings ([what it does](/getting-started/basics/#app-actions-while-picking)) |
| `selector.row-height` | number 32–64 | `50` | height (dp) of each app in the app selector's list. Taller rows space the names out. It grows with a large text size |
| `selector.icons` | bool | `on` | show each app's icon in the app selector's list |
| `selector.system-font` | bool | `on` | use the system font in the app selector instead of the terminal font: in its list, the letters on the edge and the letter next to your thumb |
| `selector.aim` | number 0–40 | `10` | with `selector.browse apps`, a slow slide along the edge moves one app for every this many dp (`0`: a slide always scrolls the whole list). Not in Settings |
| `selector.aim-speed` | number 20–400 | `100` | slides slower than this (dp/s) move one app at a time. From 2.5 times this speed, they scroll the whole list again. Not in Settings |
| `apps.page` | bool | `off` | show the [Apps page](/guides/apps/#the-apps-page) on home: all your apps, A to Z, right of the log (`apps` in `home.pages` puts it elsewhere). The phone's wallpaper shows through it as through the log (`log.wallpaper`). GUI home style only. Not in Settings: `config` or the Config page (`gui config`) |
| `apps.layout` | choice: `list` `grid-letters` `grid` | `list` | how the Apps page shows your apps. `list`: a row for each app under its first letter. `grid-letters`: icons in rows of four under each letter. `grid`: one grid of icons, A to Z, without letters. Not in Settings |
| `suggestions.max` | number 0–30 | `30` | the most suggestions shown while you type |
| `search.engine` | choice: `duckduckgo` `google` `bing` `brave` `startpage` `kagi` `custom` | `duckduckgo` | web search engine for `search` / `g` |
| `search.url` | text | `https://duckduckgo.com/?q=%s` | custom search URL, with `%s` where the search text goes; one without `%s` is refused. Used when `search.engine` is `custom` |
| `commands.off` | text | empty | built-in commands turned off, separated by commas, such as `yt,wiki,maps` (`none`: all on). See [turning commands off](/reference/commands/#turning-commands-off). In Settings it is the Commands page |
| `commands.on` | text | empty | built-in commands that are off until you turn them on, turned on: for now only `t`, which runs a command in [Termux](/guides/termux/) (`none`: off). A command in `commands.off` stays off. See [off until you turn it on](/reference/commands/#off-until-you-turn-it-on). In Settings it is the switch of `t` on the Commands page |

## Gestures

Each gesture takes a command, `lock`, `shade`, `quick` (quick actions) or `none`. See [Gestures](/guides/gestures/).

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `gesture.double-tap` | text | `lock` | double-tap empty log space |
| `gesture.prompt-double-tap` | text | `none` | double-tap the empty prompt. `none`, the default, turns it off. With an action set, the keyboard comes up 0.3 s after a tap, so that a second tap can follow, and stays down after a double tap. With text typed, a double tap selects a word instead |
| `gesture.prompt-long-press` | text | `none` | long-press the empty prompt. `none`, the default, turns it off, and a long-press there shows Android's **Paste** button. With an action set, the button doesn't come up there. With text typed, a long-press selects a word instead |
| `gesture.swipe-down` | text | `shade` | swipe down on the header or the prompt |
| `gesture.swipe-up` | text | `none` | swipe up on the prompt. `none`, the default, turns it off, because it's easy to do by accident. `apps` opens the app grid |

## Widgets

See [Widgets](/guides/widgets/).

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `widgets.show` | bool | `on` | show the widgets pages next to the terminal. Swipe sideways on the home screen to reach them, a page at a time. `home.pages` sets where they are |
| `home.pages` | text | (empty) | the order of home's pages from the left, separated by commas: `log`, `widgets` (widgets page 1), `widgets:2` and on (a later page, by an id that stays with it when a page before it is removed; page 2 becomes `widgets` when page 1 is removed), `assistant` and `apps`. Empty: the Assistant, the widgets pages from the last to page 1, then the log, with the Apps page right of it when it is on. An id of no page is refused, with the ids there are. A page left out goes where the empty order puts it, next to its neighbor. In Settings → Widgets → Page order |
| `widgets.page-name` | bool | `on` | show the page's name in the strip at the top of a widgets page. `off` shows only the page dots; the strip keeps its height. Only `config` changes it |
| `widgets.start` | text | `off` | the widgets page home opens on, by its number or name: `config widgets.start 2`. Home and Back return to it. It is stored as the page's id (`widgets`, `widgets:3`), so it stays with the page when the page is renamed or moved. `off`: home opens on the log. If the page is removed, page 1. Needs the app selector (`selector.rail`) |
| `widgets.wallpaper` | number 0–100 | `0` | how much of the phone's wallpaper shows behind the widgets page, in percent. `0` is none. A higher number shows less of the theme's color |
| `widgets.corners` | choice: `own` `square` `slight` `rounded` `very` | `own` | how round the corners of Kolahal's widgets are: their own (24 dp on a 1×1, 28 dp on a larger one), 0, 8, 16 or 40 dp. Split's tiles take it on the widget's outside corners, and a smaller one where they meet. A widget drawn as a shape in the Shape look, and other apps' widgets, keep their own. In Settings → Widgets, with the widgets page shown under it |

## Assistant

In the full build only. See [Assistant](/guides/assistant/). The API keys aren't settings: you enter them in
Settings → Assistant or on the page, and `config` neither shows nor changes them.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `assistant.page` | bool | `off` | show the Assistant's page on home, to chat with Claude, Gemini or ChatGPT. Home's page order places it (`home.pages`; empty: outermost, past the widgets pages). Needs your own API key for the service |
| `assistant.service` | choice: `anthropic` `google` `openai` | `anthropic` | the service the Assistant asks: Claude, Gemini or ChatGPT. Each needs its own API key |
| `assistant.model` | text | empty | the model the Assistant asks: one the service offers, or another of its models by name (letters, digits, `.` `_` `:` `-`). Empty: the service's default. Changing the service in Settings empties it; the page's picker sets the service and the model together |
| `assistant.rich` | bool | `on` | answers drawn as cards, lists and rows (A2UI). Off: answers in plain text |
| `assistant.instructions` | text | empty | your own instructions, added to every conversation, up to 2000 characters. For example: answer in Spanish |
| `assistant.history` | bool | `on` | keep conversations on this phone, the newest 50, to open them again. Off: new ones aren't kept and the list is hidden. They're never in a backup |

## Keyboard and key bar

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `keybar.show` | bool | `off` | show the touch key bar |
| `keybar.auto` | bool | `on` | show the key bar only while the on-screen keyboard is open for the prompt (off: always) |
| `keybar.height` | number 20–64 | `40` | key bar row height (dp). Smaller leaves more room for the log |
| `prompt.height` | number 20–72 | `40` | prompt line height (dp), with the keyboard open or closed. It is never shorter than its text |
| `prompt.ghost` | bool | `on` | show the rest of the best match, faint, after what you type: the [ghost text](/getting-started/basics/#ghost-text). A swipe right on the prompt completes the line and runs it |
| `prompt.bottom-padding` | number 0–48 | `0` | space under the prompt (dp) while the keyboard is closed. Raise it when the screen's rounded corners cut the `$` |
| `keybar.row1` | text | `/,@,\|,=,+,-,*,UP,DOWN` | touch keys, separated by commas: `ESC` `TAB` `UP` `DOWN` `LEFT` `RIGHT` `HOME` `END` `BKSP` `ENTER` `SPACE` `KBD` or any text |
| `keybar.row2` | text | empty | second key bar row (same format; empty by default) |
| `keyboard.on-home` | bool | `off` | open the on-screen keyboard every time the home screen appears |
| `keyboard.suggestions` | bool | `off` | keyboard suggestions in the prompt. When off, the prompt is a password-type field: there is no autocorrect, but some keyboards then type only Latin letters |

## Text to speech

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `tts.voice` | text | empty | the voice [`tts`](/reference/commands/#terminal) speaks with: a voice's name from `tts voices`, or a language such as `en-GB`. Empty: the voice chosen in Android's text to speech settings, or one for the phone's language. Only voices that work offline are used |
| `tts.speed` | choice: `0.5` `0.75` `1` `1.25` `1.5` `1.75` `2` | `1` | how fast `tts` speaks. `1` is the normal speed |

## Plugins

See [Automatic updates](/scripting/overview/#automatic-updates).

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `plugins.auto-update` | bool | `on` | plugins and shaders from kolahal-scripts that you never edited update to new versions by themselves, at most once a day, when the home screen shows. Those from sources you added, and edited ones, wait for **Update**. Off: nothing is read or updated until you ask, except that the shaders an imported backup names are still downloaded. It is in **Settings → Plugins** |

## Backups

See [Automatic backups](/guides/backup/#automatic-backups).

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `backup.auto` | choice: `off` `daily` `weekly` | `off` | write the backup file to the folder you picked (`backup dir`), every day or every week |
| `backup.keep` | number 1–60 | `7` | how many automatic backups the folder keeps. Older ones are deleted (only with `config`) |

## Options by version

The version that added each option, newest first, with the option's default today. Options that were there from
the start, that were only renamed, or that were removed later aren't listed. The
[release notes](https://github.com/mtwabpin/kolahal/releases) say what each one did when it was added.

| Version | Options |
| --- | --- |
| 1.23.0 | `header.pinned` (`on`), `gesture.prompt-long-press` (`none`) |
| 1.21.0 | `log.source-chips` (`off`) |
| 1.20.0 | `prompt.ghost` (`on`) |
| 1.19.0 | `agenda.todos` (`on`), `suggestions.save-line` (`off`) |
| 1.17.0 | `screen.shader-fps` (`60`) |
| 1.16.0 | `screen.shader-fade` (`100`) |
| 1.15.0 | `screen.shader-still` (`off`), `tts.voice` (empty), `tts.speed` (`1`) |
| 1.9.0 | `commands.on` (empty) |
| 1.8.0 | `apps.page` (`off`), `apps.layout` (`list`) |
| 1.2.0 | `log.fresh-on-lock` (`off`) |
| 1.1.0 | `plugins.auto-update` (`on`) |
| 0.5.35 | `widgets.page-name` (`on`) |
| 0.5.32 | `screen.shader-touch` (`on`), `gesture.prompt-double-tap` (`none`) |
| 0.5.27 | `header.memory.shows` (`percent`), `header.memory.warn` (`90`), `header.memory.error` (`low`), `header.memory.label` (`mem`), `header.storage.shows` (`free`), `header.storage.warn` (`10`), `header.storage.error` (`5`), `header.storage.label` (`disk`), `header.speed.shows` (`both`), `header.speed.offline` (`dashes`), `header.temperature.unit` (`c`), `header.temperature.warn` (`android`), `header.time.hours` (`clock`), `header.time.seconds` (`off`) |
| 0.5.20 | `log.swipe-left` (`delete`), `log.swipe-right` (`copy`), `home.pages` (empty), `widgets.corners` (`own`) |
| 0.5.19 | `assistant.page` (`off`), `assistant.service` (`anthropic`), `assistant.model` (empty), `assistant.rich` (`on`), `assistant.instructions` (empty), `assistant.history` (`on`) |
| 0.5.18 | `notifs.dismiss-on-delete` (`on`) |
| 0.5.17 | `screen.saver` (`off`), `screen.saver-after` (`5`), `screen.shader` (`off`), `screen.shader-over-apps` (`off`), `home.style` (`gui`), `tty.suggestions` (`gui`), `tty.selector` (`gui`), `tty.keybar` (`gui`), `tty.quick-actions` (`gui`), `tty.menu` (`gui`), `usage.screen-time-limit` (`0`), `usage.unlock-limit` (`0`) |
| 0.5.12 | `data.plan` (`0`), `data.start-day` (`1`), `prompt.bottom-padding` (`0`) |
| 0.5.5 | `commands.off` (empty) |
| 0.5.0 | `log.item-spacing` (`5`) |
| 0.4.16 | `header.below-bar` (`on`), `header.padding` (`6`), `header.left` (`time,date`), `header.right` (`alarm,todo,battery`), `header.pinned-bar-above` (`5`), `header.pinned-bar-below` (`5`), `log.tables` (`boxed`), `log.fold` (`8`) |
| 0.4.14 | `header.pinned-seconds` (`5`), `header.pinned-dots` (`3`) |
| 0.4.12 | `widgets.start` (`off`) |
| 0.4.8 | `user.name` (`kolahal`) |
| 0.4.7 | `log.tips` (`on`), `selector.row-height` (`50`), `backup.auto` (`off`), `backup.keep` (`7`) |
| 0.4.6 | `selector.browse` (`apps`) |
| 0.4.5 | `log.wallpaper` (`0`), `widgets.wallpaper` (`0`) |
| 0.4.4 | `selector.filter` (`off`), `selector.system-font` (`on`) |
| 0.4.3 | `log.taller-taps` (`off`), `selector.side` (`right`), `selector.position` (`bottom`), `selector.letters` (`on`), `selector.actions` (`off`), `selector.icons` (`on`), `selector.aim` (`10`), `selector.aim-speed` (`100`) |
| 0.4.1 | `theme.always-dark` (`off`), `log.keep-lines` (`5000`) |
| 0.3.1 | `header.show` (`off`) |
| 0.3.0 | `suggestions.wrap` (`off`) |
| 0.2.5 | `font.sans` (`off`) |
