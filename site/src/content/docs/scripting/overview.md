---
title: Plugins overview
description: Lua 5.4 and JavaScript plugins in Kolahal, timers, notifications, status lines, command plugins and the sandbox.
---

Plugins are small programs that run inside the launcher. A plugin can:

- fetch things from the web,
- print lines into the log,
- post notifications,
- set a status line that you can pin at the top,
- become a new terminal command.

You write plugins in **Lua 5.4** or **JavaScript** (QuickJS). Both languages get the same
[API](/scripting/api/).

<span id="your-first-script"></span>

## Your first plugin

[Your first plugin](/scripting/first-plugin/) builds a small widget from an empty file, in ten short steps. To
start from a working one instead:

```sh
plugin new hn              # hn.lua from an RSS template, opens the editor
plugin new news.js         # JavaScript instead (or: plugin new news js)
plugin new weather --cmd   # a command template that takes arguments
```

You can also open the plugin manager (`gui plugins`) and tap **Add plugin → New plugin**. Then:

```sh
plugin run hn              # run it now
plugin every hn 30m        # and every 30 minutes
```

The fastest way to start is [Get plugins](#getting-plugins-from-others). `plugin get` lists the plugins people share,
[Kolahal's own](/scripting/library/) among them. `plugin get weather` asks once for
what it uses, then installs it, on and with useful timers already set.

## Writing one with an assistant

`skill.md` copies a guide for an AI assistant: how to write plugins and
[shaders](/scripting/shaders/) for Kolahal, with the whole API, the header lines, the uniforms and
a few examples. Kolahal doesn't suggest it or list it in `help`, so type it in full.

Two focused guides go deeper into one thing:

- `skill.md shaders`: shaders only, with more examples, how Kolahal sets each uniform, and what it
  refuses.
- `skill.md widgets`: plugins that fill a [widget](/scripting/api/#widgets), with the whole API,
  what a card shows at each size and look, and an example of each kind.

1. Type `skill.md`, `skill.md shaders` or `skill.md widgets`. A line in the log says which guide was
   copied and how long it is.
2. Paste it into the assistant you use, and say what to build: "a widget that shows my next
   train", "a shader that looks like rain on glass".
3. Add what it writes, as the guide tells it to explain: `plugin new <name>` and paste the code
   into the editor, or `shader save template-tint`, then `shader edit my-tint` for a shader.

Read the code before you allow what it asks for, as for any plugin you didn't write.

## Lua or JavaScript?

|  | Lua 5.4 | JavaScript (QuickJS) |
| --- | --- | --- |
| Network calls | block (this is fine: plugins never run on the UI thread) | `async`: `await http.get(…)`; `Promise.all` works |
| JSON | `json.encode` / `json.decode` | built-in `JSON` |
| Print | `log(…)` or `print(…)` | `log(…)`, `console.log`, `console.error` |
| Arguments | `args` (table), `argline` (string) | `args` (array), `argline` (string) |
| Top level | `return value` prints it | `return value` prints it; top-level `await` works |

Use the language you like. Get plugins has plugins in both.

### How fast each is

For most plugins the speed of the language doesn't matter: a plugin that fetches a page waits
longer for the network than it spends running, and a widget or screen waits on drawing. The numbers
below help when a plugin does a lot of work of its own.

How it was measured:

- Kolahal 0.5.36's debug build on the Android emulator (x86_64, Android 16), on a desktop
  processor.
- Each test ran 3 times to warm up, then 20 times timed. The tables give the median; the 90th
  percentile was close to it, except in the shortest tests, where a single pause shows.
- The time is taken in Kotlin around the call into the engine, so it includes starting the engine
  and loading the plugin.
- A phone is slower than a desktop processor. The times won't carry over, but the ratios between
  the two languages do.
- The debug build makes calls into Kolahal (`store`, `md`, and the rest of the API) a little more
  expensive than in a release build.

| Test | What the plugin does | Lua | JavaScript | Faster |
| --- | --- | --- | --- | --- |
| Empty | nothing | 1.1 ms | 2.0 ms | Lua, 1.9× |
| Additions | adds the numbers 1 to 1,000,000 in a loop | 12 ms | 19 ms | Lua, 1.5× |
| Table | puts 10,000 keys in a table (an object in JS), then reads them back | 9.0 ms | 5.8 ms | JS, 1.5× |
| fib(25) | the recursive Fibonacci function: about 250,000 calls | 16 ms | 8.9 ms | JS, 1.8× |
| Strings, the fast way | joins 10,000 pieces of 10 characters at once | 3.9 ms | 2.8 ms | JS, 1.4× |
| Strings, the naive way | adds 10,000 pieces to a string one at a time | 40 ms | 3.1 ms | JS, 13× |
| JSON | makes 1,000 small records, turns them into JSON text and back | 40 ms | 7.1 ms | JS, 5.7× |
| `store.get` | 10,000 calls to `store.get` | 197 ms | 309 ms | Lua, 1.6× |
| `md.escape` | 10,000 calls to `md.escape` | 84 ms | 157 ms | Lua, 1.9× |

The whole run of an empty plugin, median and (in brackets) 90th percentile:

| What is timed | Lua | JavaScript |
| --- | --- | --- |
| The engine alone | 1.1 ms (2.9 ms) | 2.0 ms (2.7 ms) |
| A run as Kolahal makes it: reading the plugin from the database, the log, recording the run | 3.3 ms (3.9 ms) | 4.6 ms (5.4 ms) |
| The same run, started in the separate plugin process | 31 ms (36 ms) | 26 ms (30 ms) |

Plugins run in a process of their own, apart from the launcher. Handing a run to that process adds
about 20 to 30 ms, whatever the plugin does, and every run pays it: by a timer, an event or a
command.

What it means for a plugin:

- The network, or drawing a widget or screen, takes most of the time in most plugins.
- Calls into Kolahal cost the most: about 8 to 30 µs each. In a loop, call once and keep the
  result in a variable.
- In Lua, build a long string with `table.concat`, not with `..` in a loop.
- Lua's `json` is several times slower than JavaScript's built-in `JSON`. For a plugin that reads
  or writes a lot of JSON, JavaScript is the better choice.
- Otherwise, use the language you like.

<details>
<summary>The code of each test</summary>

Empty: a plugin with no code.

Additions:

```lua
local s = 0
for i = 1, 1000000 do s = s + i end
```

```js
let s = 0;
for (let i = 1; i <= 1000000; i++) s += i;
```

Table:

```lua
local t = {}
for i = 1, 10000 do t["k" .. i] = i end
local s = 0
for i = 1, 10000 do s = s + t["k" .. i] end
```

```js
const t = {};
for (let i = 1; i <= 10000; i++) t["k" + i] = i;
let s = 0;
for (let i = 1; i <= 10000; i++) s += t["k" + i];
```

fib(25):

```lua
local function fib(n) if n < 2 then return n end return fib(n - 1) + fib(n - 2) end
assert(fib(25) == 75025)
```

```js
function fib(n) { return n < 2 ? n : fib(n - 1) + fib(n - 2); }
if (fib(25) !== 75025) throw new Error("fib");
```

Strings, the fast way:

```lua
local p = {}
for i = 1, 10000 do p[i] = "abcdefghij" end
local s = table.concat(p)
assert(#s == 100000)
```

```js
const p = [];
for (let i = 0; i < 10000; i++) p.push("abcdefghij");
const s = p.join("");
if (s.length !== 100000) throw new Error("len");
```

Strings, the naive way:

```lua
local s = ""
for i = 1, 10000 do s = s .. "abcdefghij" end
assert(#s == 100000)
```

```js
let s = "";
for (let i = 0; i < 10000; i++) s += "abcdefghij";
if (s.length !== 100000) throw new Error("len");
```

JSON:

```lua
local d = {}
for i = 1, 1000 do
  d[i] = { id = i, name = "item" .. i, tags = { "a", "b" }, pos = { x = i, y = i * 2 } }
end
local data = { items = d }
local s = json.encode(data)
local back = json.decode(s)
assert(#back.items == 1000)
```

```js
const d = [];
for (let i = 1; i <= 1000; i++)
  d.push({ id: i, name: "item" + i, tags: ["a", "b"], pos: { x: i, y: i * 2 } });
const data = { items: d };
const s = JSON.stringify(data);
const back = JSON.parse(s);
if (back.items.length !== 1000) throw new Error("len");
```

`store.get`:

```lua
for i = 1, 10000 do store.get("bench") end
```

```js
for (let i = 0; i < 10000; i++) store.get("bench");
```

`md.escape`:

```lua
for i = 1, 10000 do md.escape("x") end
```

```js
for (let i = 0; i < 10000; i++) md.escape("x");
```

</details>

<span id="running-scripts"></span>

## Running plugins

A plugin runs in these cases:

- **On demand**: with `plugin run <name> [args…]`, the **Run** button, or `Ctrl+R` in the editor.
- **On an interval**: `plugin every <name> 30m`. You can use `15m`, `2h`, `1d`, a number of
  minutes, or `off`.
- **At daily times**: `plugin at <name> 08:00,18:30` (or `off`). You can also set them in the
  plugin's sheet: type them in **Daily at**, or tap its clock to pick a time.
- **At a time it sets itself**, with [`schedule.at`](/scripting/api/#schedule), if you allow it.
- **As a command**, if it has an [`@command`](#command-plugins) line.
- **On an event**, if it has an [`@on`](#event-triggers) line.
- **When you share something with it**, if it has a [`@share`](#share-with-a-plugin) line.
- **From a button on its notification**, if it [adds one](/scripting/api/#notifytitle-body-ctx).

Timer rules:

- The shortest interval is 15 minutes. This is Android's limit.
- A plugin can have an interval and daily times at the same time.
- Setting a timer turns a disabled plugin back on. A plugin whose
  [About this service](#about-this-service) you haven't read stays off, with a line that shows the
  page and turns it on; the timer starts then.
- `plugin off <name>` disables a plugin but keeps its timers.
- A run on an interval waits for a network only if the plugin goes online (`http`, `rss`).
- The plugin can tell a run on its interval from one you typed
  ([`event.name`](/scripting/api/#event) is `"every"`).

Daily times are alarms:

- If you allow **Alarms & reminders** for Kolahal (an Android setting; `allow alarms` asks for
  it), the plugin runs on the exact minute, even while the phone sleeps. It runs in the foreground
  for its few seconds.
- Without that permission, it runs within the hour.
- Each time runs the plugin once. If the phone was off at that time, the run starts late, after the
  phone is on again. If several times passed, they run one after another, the earliest first. After
  days off, each time still runs only once.
- The plugin can tell which daily time started it ([`event.time`](/scripting/api/#event)).
- It waits for a network only if the plugin makes requests and there is no network. After days without
  one, each time runs once, not once for each day.

A plugin can also set its own next runs, with [`schedule.at`](/scripting/api/#schedule) and an
[`@uses schedule`](#what-a-plugin-may-use) line. Which to use when you write one:

- `@every`, when it should look for something now and then: the weather, a feed.
- `@at`, when it should run at the same time each day: a morning summary.
- `schedule`, when the time comes from the plugin's data or changes from run to run: 10 minutes
  before an event starts, or 45 minutes after you typed its command.

`@every` and `@at` set the plugin's timers, which you can change. No call changes them. The runs a
plugin set itself follow the rules of daily times above. While any are waiting, the plugin's sheet
lists them under **Runs it set**, each with a button that cancels it. Switching the plugin off, or
its **Choose when it runs** off, cancels them all.

`plugin ls` shows every plugin with its timers, whether it is a command, its notification setting
and the result of its last run. A tag after a plugin's name says when it is off, and when it has
[internet and private data](#internet-and-private-data).

The plugin manager (`gui plugins`, or the **Plugins** tab in Settings;
[its parts, numbered](/getting-started/parts/#plugins-tab)) shows one card per plugin. A card
shows:

- the plugin's title and file. The file of a plugin from Get plugins says "Shared" (or the name of
  [a source you added](#your-own-plugins-repository)); one of yours says "Yours".
- how it runs and how its last run went (red if it failed),
- **Run**, for a command,
- its on/off switch,
- a pill when something needs doing:
  - **New version · Update**: a newer version was shared.
  - **Edited · Reset**: you edited a shared plugin, and nothing newer exists.
  - **Add key**: it needs a key ([`@secret`](#api-keys-and-other-secrets)) that has no value yet.
    The pill opens the box for the key.
- a small shield mark after its file, when it has internet access together with access to
  private data ([what that means](#internet-and-private-data)).

A card is tinted in the theme's color when its plugin is on, and faded when it is off.

A plugin that draws a [full-screen screen](/scripting/api/#screens) belongs to the
[TTY home style](/reference/config/#tty-home-style). With the other style, its card is faded,
says **TTY style only** and has no **Run**, and home doesn't suggest its name. Typed in full, the
name still runs it.

The arrow on a card shows its details. The arrow at the top, after **Sort**, shows the details of all cards. The
details are, from the top:

- its status line and description.
- a line for each problem, with its button at the right end:
  - **Failed 10:42** and the error (the run's time and message are said only here).
  - **API_KEY is not set** · **Add key**.
  - **Edited by you** · **Compare**, **Reset to shared version**.
  - **Newer shared version** · **Update** (and **Compare** when you edited it; then
    updating replaces your edits).
- lines with a small icon in front:
  - clock: how it runs, its next run and its last run. An event plugin has a pill for each event
    here.
  - terminal: how to call it (commands only).
  - shield: a pill for each thing it may do (internet, pinned at the top, notifications, what it
    declares).
- the line about [internet and private data](#internet-and-private-data), when it has both.

A pill is filled in the theme's color when it is on and faded when it is off. Tap a pill to switch
it. While the details are open, the pill next to the summary is hidden: the lines have the buttons.

At the top, beside the title, are **Filters**, **Sort**, the arrow for all details and the gear. The search button sits over
**Add plugin**: tap it and the search field takes the navigation bar's place, on the keyboard. ✕ empties it and closes it.

- **Search** finds a plugin by its name, title, description, author or tags.
- **Filters** (the sliders) opens the filter chips, in groups:
  - Status: On, Off, Failed, Needs a key.
  - How it runs: Command, Timer, Event, Pinned.
  - Source: Shared (from Get plugins), Yours.
  - Version: Up to date, New version, Edited. For shared plugins.
  - Access: Internet and private data, for plugins that have both
    ([why](#internet-and-private-data)).
  - Uses: what plugins declare with `@uses`.
  - Language: Lua, JavaScript.

  In a group, any chip may match: Command *or* Timer. Across groups, all must: Shared *and*
  (Command or Timer). Each chip shows how many plugins it would show with the chips of the other
  groups. A chip with 0 is gray, but it still works. **Show N plugins** closes the sheet.
- The chips that are on show above the cards, each with ×. **Clear** turns them all off. The
  badge on Filters counts them.
- **Sort**: by name, last run, or recently changed (the latest change to a plugin's code or name
  first). Name is the default: the name a card shows, its title or else its file name, with case
  and accents ignored. Plugins that never ran or never changed come last. Another sort shows as a
  chip above the cards, such as "Sorted by last run"; tap it to sort by name again. **Clear**
  leaves the sort as it is.
- A line says how many plugins show, for example "4 of 11 plugins", and the sort while it is Name.
- The search, the filters and the sort stay while you open a plugin, the editor or another page.
  Going home resets them.

When shared plugins differ from their source, a banner says how many: new versions and
edited ones. **Review** shows only those. **Update all…** lists them: those with a new version are
ticked, edited ones with nothing newer are not. **Update N** updates the ticked ones. × hides the
banner until another plugin differs.

Update and Reset change the code. Options, access and pinning stay, and so do timers you changed or
switched off. A timer you never changed follows the one the new version suggests. A copy you
edited asks first, and offers **Compare first** and **Export your copy first**. After an update or
a reset, **Undo** (for 10 seconds) puts your copy back.

- Tap a card for its sheet: its name and what it is at the top, then its switches, access, notifications,
  [stored data](#stored-data), timers and **Delete**. Under **Enabled**, a plugin with a widget has a
  **Widget** switch, and one with a page a **Page** switch; see [Widget and page](#widget-and-page). **Run**, **Edit** and **Export** are at the bottom of the sheet and stay in view while the rest scrolls.
  A command, or a plugin with `@on`, `@at` or `@share`, also has **Run with…** there: words for its arguments, or
  an event to simulate, as in the [editor](/scripting/editor/).
  Swipe left or right on the sheet for the other plugins, in the list's order; under the name it says
  where the plugin is in the list, such as "3 of 12".
- **Add plugin** has **Get plugins** ([the plugins people share](#getting-plugins-from-others)), **New plugin**
  (your own, from a [template](/scripting/library/#templates)) and **Import a file**.
- The gear at the top opens **Settings → Plugins**, which has **Update plugins and shaders automatically** ([automatic updates](#automatic-updates)).

The plugin's **return value** is printed into the log. Tables and objects are printed as JSON.
The first line of a run ends with the plugin's name, unless the line is right under the command
that ran it. When a plugin fails, you can tap the error line. It opens the editor at the line that
failed.

A run you start always logs its error. In runs that start by themselves, the same error is not
logged each time:

- On an interval (`@every`) or for an event (`@on`), it is logged once, until such a run works.
- At a daily time (`@at`) or a time the plugin set (`schedule`), it is logged once a day, until such
  a run works.
- Each kind of start, and each event, counts for itself. A different error is logged, and so is the
  same one after the plugin's code changed.

The **Plugins** tab shows the error of the last run either way. What the plugin logs itself is logged
each time.

### One-liners

```sh
lua return 6 * 7
js [1, 2, 3].map(x => x * 2)
= 2^10
```

`lua` and `js` run a short piece of code and print its value. The Lua REPL first tries
`return <code>`, so expressions work without `return`.

## Notifications

`notify(title, body, ctx)` posts a notification only when notifications are **on for that
plugin**:

```sh
plugin notify hn on
```

A notification can have up to 3 [buttons](/scripting/api/#notifytitle-body-ctx), which run the plugin
again or open a link. Needs Kolahal 1.14.0.

When notifications are off, `notify` shows nothing. The plugin's log lines still show the content.
If Android blocks Kolahal's notifications, a "tap to allow" line appears (once a day). See
[Notifications](/guides/notifications/#notifications-from-plugins-and-feeds).

## Status lines

`status(text)` sets one line for this plugin, for example `weather ▸ Tokyo: ☀️ +27°C`.
`status(nil)` (or `null` in JS) clears it. Kolahal uses only the first line of the text, up to 80
characters.

- The line shows on the plugin's card in Plugins and in `status`.
- If you pin the plugin, the line also shows at the top of home, in the
  [pinned header](/getting-started/basics/#the-pinned-header). It takes turns there with what's
  playing and with your other pinned plugins. There it shows the text alone, without the plugin's
  name, so it has room.
- A plugin can't pin itself.
- `follow weather` shows the line outside Kolahal, as a [notification](/getting-started/basics/#follow-a-line).
- [`status(text, opts)`](/scripting/api/#statustext-opts) adds a bar there, and quicker updates
  while the line shows.

```sh
status                # list status lines, the pinned ones marked
plugin pin weather    # show its line at the top (plugin unpin weather takes it away)
status clear weather  # remove one (or: status clear all)
```

Tap a line at the top to run its plugin again. Long-press it for Run now, Follow, Unpin and Edit. Every line
that a plugin logged also has **Pin to top** (or **Unpin**) in its long-press sheet, under the plugin's name.

## Widgets

A plugin can fill a card on the [widgets page](/guides/widgets/): a big number, a few lines of
text, a list, a ring, a chart, a countdown, buttons, switches, clocks, an agenda, a picture, a
match's score or the sun's path. The plugin says what to show. Kolahal draws it, in the theme's
colors.

```lua
-- @title Battery
-- @widget progress 1x1
-- @on charger, unplug

local b = device.battery()
widget.show{
  kind = "progress",
  value = b.level or 0, max = 100,
  text = (b.level or "?") .. "%",
  label = b.charging and "Charging" or "On battery",
}
```

- The `@widget` line says that the plugin has a widget, which kind of card it is, and how large it
  starts: `@widget <kind> [<size>]`.
  - The kinds are `stat`, `text`, `list`, `progress`, `chart`, `countdown`, `buttons`, `toggles`,
    `clock`, `agenda`, `image`, `versus`, `sky`, `tiles`, `columns`, `table`, `code`, `terminal`,
    `choice`, `counter`, `share`, `trip`, `deck` and `shader`.
  - The sizes are `1x1`, `2x1`, `2x2`, `4x1`, `4x2` and `4x4`, in cells of a 4-column grid.
- `widget.show{…}` fills the card. Each kind has its own fields:
  [the API reference](/scripting/api/#widgets) lists them.
- You place the widget yourself. Run `widget add` (or tap **Add widget** in Arrange widgets) and pick
  it in the **Kolahal** group. A plugin can't place itself.
- Until you place it, `widget.show` only checks what it gets, and stores nothing.
- A tap on the card can run the plugin again with arguments, or open a web link
  ([Taps](/scripting/api/#taps)). Without either, a tap refreshes the card. After a run that an
  access switch stopped, the tap opens Plugins instead, where you can allow it.
- A row, a button, a switch and an event can have a tap of their own.
- A plugin can't put a terminal command behind a tap.

When the plugin runs:

- on its own timers and events, as any plugin does;
- when you place the widget;
- when the widgets page shows the widget with content older than one hour. The description's
  `staleAfter` changes the hour.

In the last two cases `event.name` is `"widget"`, and the run is quiet: what the plugin returns
isn't logged ([when a widget's plugin runs](/scripting/api/#when-a-widgets-plugin-runs)).

A plugin with no timer is a good widget. It runs only when you look at it or tap it, so it uses no
battery in the background.

Widgets need Kolahal 0.5.8 or newer. Many of [Kolahal's plugins](/scripting/library/#widgets) have one,
for example weather, hn and countdown. Three [templates](/scripting/library/#templates) are a start
for your own: **Widget**, **Checklist widget** and **Widget with forms**.

<span id="command-scripts"></span>

## Command plugins

Add `@command` in a comment, and the plugin becomes a terminal command with the plugin's name.

- `@desc` gives it a one-line description in `help` and in suggestions.
- `@usage` lists its arguments, in the same form as the usage lines in `help`: `[a|b]` is a
  choice, and `<city>` is a value you type. Kolahal suggests the words in it as you type (`xkcd`
  offers `xkcd random`), and `help` shows the line.

```lua
-- weather.lua
-- @command
-- @uses internet
-- @desc Current weather: weather [city]
-- @usage [<city>]
local city = argline ~= "" and argline or "London"
local r = http.get("https://wttr.in/" .. city .. "?format=3")
if not r.ok then error("HTTP " .. r.status) end
log((r.body:gsub("%s+$", "")))
```

```sh
weather paris
```

In JavaScript, use `// @command` and `// @desc …`. The arguments are in `args` and `argline`.

A command plugin that you run from the prompt can also call
[`launcher.run`](/scripting/api/#launcherruncommand) (with `@uses commands`). When the same plugin
runs on a timer, it gets no arguments. Most of Kolahal's plugins use this to tell the two cases apart.

When `launch.instant` is `all`, a command that takes no arguments runs as soon as you have typed
enough of its name, like the built-in commands. A plugin counts as taking no arguments if:

- it has an empty `@usage` line, or
- it never reads `args` or `argline`.

A plugin that reads them but has no `@usage` line always waits for Enter.

A plugin may have the name of an app you have installed, such as `gemini` beside the Gemini app.
Typed alone, the name opens the app, as `maps` and `play` do; with words (`gemini what is a lunar
eclipse`) it runs the plugin, and `plugin run gemini` runs it without any. Its widget, its page and
its timers run it as always.

## Event triggers

A plugin can also run when something happens on the device. Add one or more `@on` lines:

```lua
-- @on unlock
-- @on charger
```

In an event run, the plugin gets an `event` object. `event.name` is the event. Most events add
[more details](/scripting/api/#event).

| Event | When it runs the plugin | Needs |
| --- | --- | --- |
| `unlock` | You unlock the phone | |
| `charger`, `unplug` | The charger is plugged in, or unplugged | |
| `wifi`, `offline` | The phone connects to Wi-Fi; it loses its network | |
| `vpn` | A VPN goes on or off ([more](#a-vpn)) | Kolahal 1.15.0 |
| `notification` | A notification comes ([from some apps](#notifications-from-some-apps) or all) | `@uses notifications` |
| `boot` | The phone has restarted | |
| `headset` | A headset connects: wired, and from Kolahal 1.23.0 Bluetooth and USB too. Bluetooth speakers and most cars count | |
| `battery` | The battery gets low, or is fine again | Kolahal 1.17.0 |
| `screen-off` | The screen goes off | Kolahal 1.17.0 |
| `do-not-disturb` | Do Not Disturb goes on or off | Kolahal 1.17.0 |
| `ringer` | The ringer changes to normal, vibrate or silent | Kolahal 1.17.0 |
| `power-saver` | Power saving goes on or off | Kolahal 1.17.0 |
| `airplane` | Airplane mode goes on or off | Kolahal 1.17.0 |
| `theme` | The phone's dark theme goes on or off | Kolahal 1.17.0 |
| `alarm` | The time of the next alarm changes, or the last alarm is gone | Kolahal 1.17.0 |
| `todo` | A todo is done ([more](#todos-and-reminders)) | `@uses todos`, Kolahal 1.17.0 |
| `reminder` | A reminder is due ([more](#todos-and-reminders)) | `@uses reminders`, Kolahal 1.17.0 |

```lua
-- @on charger
-- @on unplug
local b = device.battery()
status((b.charging and "charging " or "on battery ") .. (b.level or "?") .. "%")
```

The same event runs a plugin at most once in 30 seconds (a notification: once for each app). A loose
cable can't start a run every second. A plugin with `@on` lines for both `charger` and `unplug`, or
for both `wifi` and `offline`, still ends with the last state. If that came too soon, its run starts
when the 30 seconds are over. The same goes for an event that is a change of one thing, such as
`do-not-disturb` or `alarm`.

### Changes on the phone

`battery`, `do-not-disturb`, `ringer`, `power-saver`, `airplane`, `theme` and `alarm` run the plugin
when something changes, and `event` says how it is now. In Lua:

```lua
-- @requires 1.17.0
-- @on battery, do-not-disturb
if event and event.name == "battery" then
  log(event.low and "Battery low: " .. event.level .. "%" or "The battery is fine again")
elseif event and event.name == "do-not-disturb" then
  log(event.on and "Do Not Disturb is on" or "Do Not Disturb is off")
end
```

In JavaScript:

```js
// @requires 1.17.0
// @on battery, do-not-disturb
if (event && event.name === "battery") {
  log(event.low ? `Battery low: ${event.level}%` : "The battery is fine again");
} else if (event && event.name === "do-not-disturb") {
  log(event.on ? "Do Not Disturb is on" : "Do Not Disturb is off");
}
```

- Only a change runs the plugin. How the phone is when Kolahal starts, or when you switch the plugin on, doesn't.
- A change while Kolahal isn't running starts nothing. While Kolahal is your home app, Android keeps it running most of the time.
- A run that waits for the 30 seconds to be over is lost if Kolahal stops before then.
- Android decides when the battery is low: on most phones at 15%.
- While the phone sleeps, a run may start some time after the event.
- Kolahal listens for one of these, and for `screen-off`, only while a plugin that is on uses it.

### Todos and reminders

`@on todo` runs the plugin when a todo is done, wherever you or a plugin marked it: with the `todo` command, on
the Todo page, on a widget. `@on reminder` runs it when a reminder is due, along with the
reminder's notification. Each needs the same `@uses` line as reading them, and that switch on:

```lua
-- @requires 1.17.0
-- @on todo
-- @uses todos
if event and event.name == "todo" then
  log("Done: " .. event.text)
end
```

- Each todo and each reminder counts by itself: three todos done in a row are three runs.
- A todo that is opened again, or put back by Undo, runs nothing. Neither does a restored backup.
- A reminder runs the plugin also when Kolahal isn't running, as Android starts it for the reminder. One that was
  due while the phone was off comes after the start.

### A plugin that causes its own event

A plugin may finish a todo in its `@on todo` run, or set Do Not Disturb in its `@on do-not-disturb` run. That event
doesn't run the same plugin again, and neither does a reminder that it adds in an `@on reminder` run. Other plugins on the event do run, and what they do then doesn't run
the first one either. After three plugins in a row, it ends: what the third does runs none. A todo that a plugin finishes in a run you start, or on its timer, is an event for
every plugin, itself too.

Kolahal can't tell what a command in [Termux](/guides/termux/) changed, so such a change runs the plugin again, at most
once in 30 seconds.

### A VPN

`@on vpn` runs the plugin when a VPN goes on and when it goes off. `event.on` says which:

```lua
-- @requires 1.15.0
-- @on vpn
if event and event.name == "vpn" then
  log(event.on and "The VPN is on" or "The VPN is off")
end
```

- The run starts about 3 seconds after the change. A VPN that reconnects within that time doesn't start it,
  and neither does a change between Wi-Fi and mobile data under the VPN.
- What counts as a VPN is the same as for [`device.vpn()`](/scripting/api/#devicevpn). With two VPNs on, such as
  one in the work profile, only the first to go on and the last to go off count.
- On Android 9 to 11, Kolahal notices a VPN that leaves Kolahal out (split tunneling) only when you return to home.
- A change while Kolahal isn't running starts nothing. To know the state at any time, ask `device.vpn()`.
- Needs Kolahal 1.15.0.

### Notifications from some apps

`@on notification` runs the plugin for a notification from any app. To run it only for some apps,
write their package names after `notification`, separated by spaces. A comma ends the list, so
other events can follow:

```lua
-- @on notification com.example.chat org.example.mail, unlock
-- @uses notifications
```

- A notification from any other app doesn't start the plugin at all.
- Several `@on notification` lines add up. One without package names runs it for every app.
- An app that isn't installed is no error: the plugin runs once it is installed and posts a
  notification.
- A package name is letters, digits, `_` and dots, such as `com.example.chat`. Saving points out a
  word that isn't one; until it is fixed, that line runs the plugin for no app.
- The plugin's sheet shows the apps under **Events**, each on a line of its own by its name, with
  its icon when it is installed.
- **Run with…** in the editor simulates a notification from the first app on the line.

To find an app's package name, long-press the app in the [apps grid](/guides/apps/) and choose
**Copy package**.

## Share with a plugin

A plugin with a `@share` line takes what you share from other apps. Name one or more kinds:

```lua
-- @requires 1.14.0
-- @share text, link, image
```

| Kind | What it takes |
| --- | --- |
| `text` | Text, with or without a web address |
| `link` | Text with a web address, as a browser shares a page |
| `image` | One picture |

1. In the other app, tap **Share** and choose **Kolahal plugin**. For text, Android can show one Kolahal icon
   that opens to it and **Add to Notes**.
2. A sheet shows the plugins that take it, the ones you shared with last first. Tap one.
3. The plugin runs in the background and a short notice says **Shared with** and its name. You stay in the
   other app, and what the plugin logs is in the log.

- **Kolahal plugin** is in the share menu only while a plugin that is on takes that kind.
- The plugin gets what you shared in [`event`](/scripting/api/#something-shared).
- A plugin gets only what you share with it, so there is no permission to allow. Its sheet says **Gets
  what you share with it** under **Enabled**.
- **Run with…** in the editor and on the plugin's sheet runs it with a sample share.
- A plugin with a full-screen screen (`@uses tty`) can't take shares.
- Needs Kolahal 1.14.0.

<span id="describing-a-script"></span>

## Describing a plugin

More comment lines describe a plugin, so the file is complete on its own. The plugin manager shows
them, and [Kolahal's plugins](/scripting/library/) have them too.

```lua
-- @title Hacker News
-- @icon news
-- @desc New front-page stories since the last run
-- @author Your Name
-- @version 1.2
-- @every 1h
-- @notify
-- @tags news, tech
```

| Line | What it does |
| --- | --- |
| `@title <text>` | The display name, shown above the file name. |
| `@icon <name>` | An [icon](/scripting/api/#icons) at the end of the plugin's lines in the log, in place of its name: Kolahal's own names or Material Symbols Rounded names, as a widget's `icon` takes. It is drawn in the line's dim color, and a screen reader reads the plugin's name. The TTY style shows the name. |
| `@desc <text>` | A one-line description, shown in `help`, suggestions and the plugin manager. |
| `@author <name>`, `@version <x.y>` | Shown in the plugin's sheet in the plugin manager. |
| `@every <15m\|1h\|1d>`, `@at <HH:mm>[, …]` | The suggested timer. Kolahal sets it when you add the plugin from Get plugins, a file or a folder. |
| `@notify` | Suggests notifications. Kolahal switches them on when you add the plugin. |
| `@gives <name>[, …]` | The values it gives [shaders](/scripting/shaders/#values-to-follow) with `shader.give`. |
| `@shaders <name>[, …]` | The [shaders the plugin brings](#shaders-a-plugin-brings) with it. |
| `@web <file>[, …]` | The [web files the plugin brings](#web-files-a-plugin-brings) for its page. |
| `@modules <name>[, …]` | The plugin's [other code files](#several-code-files). |
| `@data <file>[, …]` | The [data files the plugin brings](/scripting/api/#data-files-and-setup), `.json` or `.jsonl`. They are downloaded when it is set up. |
| `@setup [<number>]` | The plugin is [set up](/scripting/api/#data-files-and-setup) before its first use. A higher number sets it up again. |
| `@widget <kind> [<size>]` | The plugin has a [widget](#widgets) for the widgets page, of this kind. The size is the one it starts with. |
| `@page [<args>]` | The plugin has a [page](/scripting/api/#pages): `gui <name>` runs it with these arguments to open it. |
| `@share <kind>[, …]` | The plugin takes what you [share with it](#share-with-a-plugin): `text`, `link`, `image`. |
| `@tags <word>[, …]` | Search keywords for Get plugins. |
| `@requires <x.y.z>` | The oldest Kolahal version the plugin works with. Kolahal won't add it from a file, a folder, a backup or Get plugins until you have that version or newer. |

The [Plugin check](/tools/script-check/) reads a plugin's header and syntax in your browser, as the
editor would, before the plugin goes on the phone.

## Several code files

A long plugin can be split into modules: more files in the same language, which its main file takes in with
[`require`](/scripting/api/#requirename). The main file has the header and names them, without their ending:

```lua
-- @title Weather
-- @modules forecast
-- @requires 1.17.0
local forecast = require("forecast")
log("Tokyo", forecast.today("Tokyo"))
```

```lua
-- forecast.lua
local forecast = {}

function forecast.today(city)
  return "Clear in " .. city
end

return forecast
```

The same in JavaScript, where a module gives what it puts in `module.exports` or `exports`:

```js
// @title Weather
// @modules forecast
// @requires 1.17.0
const forecast = require("forecast");
log("Tokyo", forecast.today("Tokyo"));
```

```js
// forecast.js
exports.today = (city) => `Clear in ${city}`;
```

### Starting one on the phone

1. Open a plugin in the [editor](/scripting/editor/), or make one with **Plugins → Add plugin → New plugin**.
2. Tap **Add file**, the button at the end of the symbol bar. Type a name, such as `forecast`, and tap **Add**. The empty module opens,
   and the main file's `@modules` line has its name.
3. Write the module's code.
4. Tap the same button, now **Files**, and tap the main file. Take the module in there with `require("forecast")`.
5. Tap **Run**. It saves all the files, then runs the plugin.

This needs Kolahal 1.17.1. More in [Several files](/scripting/editor/#several-files).

### Adding it to Kolahal

If you have the files already, or write them on a computer:

1. Make a folder for the plugin, on a computer or on the phone, with the modules in a `modules` folder inside it. The main file's
   name becomes the plugin's name:

   ```
   weather/
     weather.lua
     modules/
       forecast.lua
       icons.lua
   ```

2. Name each module on the main file's `@modules` line, with commas between them: `-- @modules forecast, icons`.
3. To look for mistakes first, open the folder in the [Plugin check](/tools/script-check/).
4. Zip the folder. On the phone, open **Plugins → Add plugin → Import a file** and pick the zip.
5. The plugin is added switched off. Turn it on with its switch, or with `plugin on weather`.

You can also add it without a zip: put the main file and its modules side by side in one folder on the phone, and pick them all
together in step 4.

If a module is missing, nothing is added, and a message names its file.

### Changing it

The [plugin editor](/scripting/editor/#several-files) opens, adds, renames and deletes modules, from Kolahal 1.17.1. You can also change
them elsewhere:

1. Change the file on the computer or in a text editor. If you no longer have the files, open the plugin's sheet and tap
   **Export**: it saves them all as a zip, laid out as above.
2. Zip the folder and pick the zip again, as when you added it. The same name updates the plugin.
3. Turn the plugin on again: new code always arrives switched off.

If you change plugins often, sync a folder instead of making zips. Pick it with `plugin dir`, and `plugin import` reads what
changed in it. All your plugins share this folder, so each has a folder of its own under `modules`:

```
weather.lua
modules/weather/forecast.lua
modules/weather/icons.lua
```

`plugin export` writes the plugins you already have there the same way. More in [Folder sync](/guides/backup/#folder-sync).

### Limits and rules

- Up to 8 modules, 64 KB each and 256 KB together. A name has small letters, digits and `-`, at most 40.
- All the files of a plugin are in one language.
- Only the main file has a header. What the plugin may use comes from its `@uses` lines, for the modules too. A module with a
  header of its own can't be picked together with the main file.
- A module can require another module of the plugin, but two can't require each other.
- An error in a module names its file and line. Tap it to open the file there.
- Modules are installed, updated, renamed and deleted with the plugin, and a backup has them.
- To share one in a [repository](https://github.com/mtwabpin/kolahal-scripts/blob/main/CONTRIBUTING.md#a-plugin-with-several-code-files),
  use the same folder: `scripts/weather/weather.lua` and `scripts/weather/modules/forecast.lua`.
- Needs Kolahal 1.17.0.

## Shaders a plugin brings

A plugin in Get plugins can bring [shaders](/scripting/shaders/) of its own, up to 8, for its page
and its pictures:

```lua
-- @shaders shells, lattice, spectrum
-- @requires 1.15.0
```

- Its sheet says how many it brings, and **Show code** has their names below the plugin's code: tap one to read it.
- They are installed, updated, renamed and deleted with the plugin. A backup has them too.
- They are for that plugin only, so the Shaders tab doesn't list them. A name in the plugin's code means its
  own shader first, then one of the Shaders tab's.
- In the repository, each is a file beside the plugin, such as `scripts/atoms/shaders/shells.agsl`. The
  [contributing guide](https://github.com/mtwabpin/kolahal-scripts/blob/main/CONTRIBUTING.md#a-plugin-that-brings-shaders)
  has the rules.
- A plugin you write on the phone, or add from a file or a folder, can't bring shaders. Add the shader in the
  Shaders tab and use its name in the plugin.
- Needs Kolahal 1.15.0.

## Web files a plugin brings

A plugin in Get plugins can bring HTML, CSS, JavaScript and SVG files, for the
[web cards](/scripting/api/#a-web-card-on-a-page) of its page:

```lua
-- @web lesson.html, lesson.css, quiz.js
-- @requires 1.15.0
```

- As many files as you like, up to 1 MB each and 16 MB together. A file's name has small letters, digits and `-`, and ends in
  `.html`, `.css`, `.js` or `.svg`. Many names can go on several `@web` lines.
- More than 12 files, a file over 64 KB, or more than 256 KB together need Kolahal 1.28.0. An older Kolahal doesn't
  install such a plugin.
- They go with the plugin as [its shaders](#shaders-a-plugin-brings) do: its sheet says how many it brings, **Show code** (**Show files** once
  it is installed) lists them, and an update, a new name, a deletion and a backup include them.
- The [plugin editor](/scripting/editor/#web-files) opens and changes them. The plugin then counts as edited, so it isn't updated automatically.
- In the repository they are in the plugin's `web` folder, such as `scripts/angles/web/lesson.html`.
- The editor can't add one, so a plugin you write on the phone has none. Give the page in the card's `html`.
- Needs Kolahal 1.15.0.

<span id="the-sites-a-script-reaches"></span>

## The sites a plugin reaches

A plugin that makes requests may list the hosts they go to, with `@connects`. A plugin that uses an
outside service may name it too, so About this service can say what it is:

```lua
-- @connects api.urbandictionary.com
-- @service Urban Dictionary
-- @terms https://www.urbandictionary.com/tos.php
-- @content people
```

| Line | What it does |
| --- | --- |
| `@connects <host> …` | Every host its requests go to: `api.github.com`, `*.example.com` for any subdomain of example.com (not example.com itself: list both if it needs both), or `*` alone for any address, for a plugin that fetches the addresses you give it, such as a feed reader. No scheme, path or port. Several lines add up, and case doesn't count. |
| `@service <name>` | The service's name as people know it: `Urban Dictionary`. Without it, the notice names the first host. |
| `@terms <https URL>` | The service's terms or privacy page. |
| `@content ai\|people\|data` | What the service's answers are: written by an AI, written by people on the web, or facts such as weather or prices. `data` when the line is missing. |

- `@connects` covers every request the plugin makes: `http`, `rss`, each redirect, and the pictures
  that its lines and its widget ask Kolahal to fetch. A request to a host it doesn't list stops the
  run, with a line such as:

  ```text
  urban can't reach example.com
  Its @connects lists: api.urbandictionary.com
  Add the host to @connects to allow it
  ```

  Where the line lists another host of the same domain, one more line offers the `*.` that covers
  both: for `thumb.wikimedia.org` beside `upload.wikimedia.org`, "Or add *.wikimedia.org for every
  subdomain of wikimedia.org".

- Kolahal fetches a line's or a widget's picture later, when it shows. Each hop of that fetch,
  redirects included, goes only to a host the plugin lists; a picture from another host doesn't
  show. Nothing is fetched while the plugin, or its Internet access, is off. A picture that Kolahal
  already keeps for that address shows as it is.
- A link that you tap, and [`web.open`](/scripting/api/#webopenurl), aren't covered: the plugin
  sends nothing through them.
- A plugin with [`@uses internet`](#what-a-plugin-may-use) and without this line may reach any site,
  as with `*`; its page reads "Internet: any website you give it". Declaring it adds
  the hosts on the plugin's page and card, [About this service](#about-this-service) before the
  plugin gets its access, and a block on every other host.
- The plugin's sheet and its card's details list the hosts under Internet. `*` reads "any website
  you give it". A plugin with `@uses termux` adds "any website through Termux": a command in Termux
  isn't held to `@connects`.

### About this service

Before a plugin with `@connects` gets its access, a page shows what it talks to (as you install it from the list or with
`plugin get`, it is part of the sheet that asks): what its answers are (an AI's, or people's on the web), that Kolahal isn't made by or connected to the service, that
what it shows may be wrong or out of date, and that what you type into it is sent to the service.
The terms are a link at the end. **Cancel** leaves the plugin off; **I understand** goes on to its
access.

- It shows when you install a plugin from Get plugins, when you start one from a template that has `@connects`, and when you turn on a
  plugin with `@connects` for the first time: with its switch, with `plugin on`, or from a line.
  A timer doesn't turn such a plugin on until you have read the page.
- It shows again when the plugin's `@connects`, `@service`, `@terms` or `@content` lines change.
  An update that changes them switches the plugin off, with a line to read the page and turn it on.
- An update that removes `@connects` from a plugin that makes requests switches it off too, as it
  may then reach any website. The line it leaves turns it on again; there is no page to read.
- Your own edits to these lines don't ask again.
- With the long-press menu on the grid (`tty.menu`), the page over home is a box in the grid's
  style, with the same lines.

## Sandbox and limits

Plugins run in a separate `:script` process. If an engine crashes, the home screen keeps working.

- A run can take at most **60 seconds** and use at most **64 MB** of memory.
  - A [setup](/scripting/api/#data-files-and-setup) can take up to 10 minutes.
  - A request with a longer [`timeout`](/scripting/api/#httprequestopts) makes the run longer, so
    the wait fits, up to 120 seconds in all.
  - A [screen of its own](/scripting/api/#ttyscreenspec) goes on after the code, for as long as you leave it
    open. Each call of its functions has 1 second.
  - In Lua, `string.rep` refuses results over 16 MB.
  - If memory grows past 128 MB between checks, the run is stopped and the plugin process restarts.
  - Its [modules](#several-code-files) count in both: the limits are for the whole run.
- A run can log at most **500 lines** and **256K characters**. Error lines count, and so do each
  line's link and other details. Past either limit, one line says that the rest wasn't logged.
- A run can send at most **10 commands** with `launcher.run`. A plugin started by another plugin's
  `launcher.run` can't send any. This stops plugins from starting each other without end.
- A run can open at most **3 links** with [`web.open`](/scripting/api/#webopenurl), and only a run you
  started opens any.
- **Lua**:
  - Each run gets a fresh state.
  - These are removed: `java`, `io`, `package`, `debug`, `dofile`, `loadfile` and the
    process-level `os` functions. [`require`](/scripting/api/#requirename) is Kolahal's own: it gives the plugin's
    modules and nothing else. `os.time`, `os.date`, `os.clock` and `os.difftime` remain.
  - Only text chunks can be loaded.
  - An instruction-count hook enforces the timeout and the memory cap. The hook also covers
    coroutines, and `pcall`, `xpcall` and `coroutine.resume` can't catch these errors.
  - If a C function runs past the deadline, a watchdog kills the plugin process.
- **JavaScript**: QuickJS with only the bindings in the [API](/scripting/api/), a 64 MB memory limit
  and an evaluation timeout. There is no file, process or network access except through the API.
- `sleep(seconds)` waits at most 5 seconds per call.
- If something is stuck, `restart plugins` stops the plugin process. Scheduled plugins start it
  again.

<span id="what-a-script-may-use"></span>

## What a plugin may use

Some things need permission. A plugin can use the internet, your notifications, the clipboard, the list of your
apps, running commands, Do Not Disturb, your own lists (todos, notes, reminders, the calendar,
feeds), adding to your todos, notes and reminders, your app usage, a full-screen screen, Termux, your full backup, choosing when it runs, a folder for its files,
your wallpaper and the work profile only if it asks for them with a
`@uses` line at the top:

```lua
-- @uses internet, notifications, clipboard
```

Kolahal doesn't look for these in the code: what a plugin may ask for is what this line names.

| `@uses` | allows |
| --- | --- |
| `internet` | every request ([`http`](/scripting/api/#http) and [`rss`](/scripting/api/#rss-and-atom)), the links and pictures on its lines, notifications, widgets and pages (`url`, `image`, `fmt.link`), and [`web.open`](/scripting/api/#webopenurl). [`@connects`](#the-sites-a-plugin-reaches) lists the sites its requests may go to |
| `notifications` | [`notifications.recent`](/scripting/api/#notificationsrecentn) and the [`@on notification`](#notifications-from-some-apps) trigger |
| `clipboard` | [`clipboard.get` and `clipboard.set`](/scripting/api/#clipboardget--clipboardsettext) |
| `apps` | [`apps.list`](/scripting/api/#appslist) |
| `commands` | [`launcher.run`](/scripting/api/#launcherruncommand): terminal commands, and other plugins by name, when you start the plugin, from the prompt or with a tap on its widget, page or buttons. It includes `internet`, as a search sends its words to a site |
| `dnd` | [`device.dnd` and `device.setDnd`](/scripting/api/#devicednd--devicesetdndmode): reading and setting Do Not Disturb |
| `todos` | [`todos.list`](/scripting/api/#todoslist) and [`todos.setDone`](/scripting/api/#todossetdoneid-done): reading your todos, and marking one done or open again. Also the [`@on todo`](#todos-and-reminders) trigger |
| `notes` | [`notes.list`](/scripting/api/#noteslistn): reading your notes |
| `reminders` | [`reminders.list`](/scripting/api/#reminderslist): reading the reminders that are set. Also the [`@on reminder`](#todos-and-reminders) trigger |
| `calendar` | [`calendar.events`](/scripting/api/#calendareventsdays): reading the events of the next days from the phone's calendar. Kolahal also needs Android's calendar permission |
| `feeds` | [`feeds.unread`](/scripting/api/#feedsunreadn): reading the unread items of the feeds you follow |
| `usage` | [`usage.today`](/scripting/api/#usagetodayn), [`usage.days`](/scripting/api/#usagedaysn), [`usage.data`](/scripting/api/#usagedatasince), [`usage.unused`](/scripting/api/#usageunuseddays), [`usage.summary`](/scripting/api/#usagesummaryperiod-app): your screen time, data use and the apps you don't open |
| `tty` | [`tty.screen`](/scripting/api/#ttyscreenspec): a full-screen screen of its own over home, with the taps and keys there, when you start the plugin or as your screensaver. Such a plugin is a command, with no timer, event or widget |
| `effects` | [`shader.play`](/scripting/api/#shaderplayname-seconds): a one-off shader, such as hearts, over home for some seconds |
| `termux` | [`termux.run`](/scripting/api/#termux): a command line run in [Termux](/guides/termux/), with what it prints. Its switch is **Run commands in Termux**, and Kolahal also needs Termux's permission. It includes `internet`, as a command can reach any site |
| `backup` | [`backup.text`, `backup.zip` and `backup.files`](/scripting/api/#your-backup): your whole backup, what Export everything saves, to upload somewhere. Its switch is **Your full backup** |
| `schedule` | [`schedule.at`, `schedule.list` and `schedule.cancel`](/scripting/api/#schedule): setting its own next runs, such as 10 minutes before a match. Its switch is **Choose when it runs** |
| `files` | [`files.list`, `files.read`, `files.write` and `files.delete`](/scripting/api/#files), and a file name in [`http.request`](/scripting/api/#save-an-answer-send-a-file), `http.base64`, `files.zip`, `db.export` or `wallpaper.set`: files in one folder you pick. Its switch is **A folder for its files** |
| `wallpaper` | [`wallpaper.set`](/scripting/api/#wallpapersetfile-opts): setting a picture as the wallpaper of the home screen, the lock screen or both. Its switch is **Change your wallpaper** |
| `add` | [`todos.add`](/scripting/api/#todosaddtext-opts), [`notes.add`](/scripting/api/#notesaddtext-opts) and [`reminders.add`](/scripting/api/#remindersaddtext-time-opts): adding todos, notes and reminders, without reading those you have. Its switch is **Add todos, notes and reminders** |
| `work` | [`device.work` and `device.setWork`](/scripting/api/#devicework--devicesetworkon): reading, pausing and resuming the work profile |

- If a plugin calls one of these without its `@uses` line, it stops with an error, which gives the line
  to add: ``http.get needs a `-- @uses internet` line``. A link or a picture on a line without it is
  left out, and one line in the log says so.
- When you write a plugin in the editor, you add the line once: saving allows what it names, while the
  plugin is on. The editor points out a call whose line is missing, but blocks nothing.
- Each item is separate. A plugin with `@uses notes` can't read your todos or your calendar.
- With `todos` a plugin can also mark a todo done or open again. With `add` it can add todos, notes
  and reminders. It can't edit or delete one, and `add` doesn't let it read any.
- Code you type at the prompt (`lua`, `js`, `=`) may use everything.
- With [`@connects`](#the-sites-a-plugin-reaches) lines, `internet` covers only the hosts they list. Without
  one, or with `@connects *`, that is every address, this phone and your local network too ([HTTP](/scripting/api/#http)).
- Until Kolahal 1.15.0, the internet needed no line. A plugin that used it then keeps it without the line
  until its code changes. An older Kolahal ignores the name `internet`, so a plugin with the line works
  there too.

### Widget and page

A plugin's sheet has a switch for its widget and one for its page, under **Enabled**. Both are on
until you switch them off:

- **Widget**, for a plugin with a `@widget` line. When off, **Add widget** doesn't offer it, and a
  widget of it already on the widgets page stays there and says **Widget is off**. A tap on it
  opens Plugins, where you switch it on again.
- **Page**, for a plugin with a `@page` line or a call of `page.show`.
  When off, `gui <name>` doesn't offer or open it: it runs the plugin as its command does, and
  `page.show` returns false, so the plugin writes to the log. A widget's tap or menu entry with
  `page = "plugin"` runs it, and home turns to the log.

A plugin's page opens from `gui <name>`, a tap or a menu entry on its widget, and a tap on the page
itself, in [a window of its own](/scripting/api/#a-window-for-each-plugin). A typed command writes to the log, in either home style.

In the terminal: `plugin widget <name> on|off` and `plugin page <name> on|off`. The switches stay
through an update of the plugin, and a backup and `plugin export` keep them.

### Switching access off

Open a plugin's sheet (Plugins → tap the plugin). It has two groups:

- **Access**: a switch for each thing the plugin uses.
- **Events**: a switch for each event in its `@on` lines.

The pills in the card's details switch the same things, in the same two groups.

The switches are:

- one for each thing its `@uses` line names, **Internet** first;
- **Pinned at the top**, when its code calls `status`;
- **Post notifications**, when its code calls `notify`.

What a plugin may do comes only from its header and these switches. Its code is never searched for it, only
to decide whether to show the last two. The [Plugin check](/tools/script-check/) shows the switches a
plugin will have, and the calls whose line is missing.

When a switch is off, a call returns nothing if that is a valid result. Otherwise the plugin stops:

| Switch | When it is off, the plugin… |
| --- | --- |
| Internet | stops at its first `http`, `rss`, `termux.run` or `web.open` call, with a line you can tap to allow it again. Its lines have no links or pictures. |
| Pinned at the top | is off until you pin it. Its `status()` line shows only on its card and in `status`, not at the top of home. |
| Post notifications | runs as before. `notify()` returns false. |
| An `@uses` item | gets nothing. `apps.list()`, `notifications.recent()` and the calls for [your lists](/scripting/api/#your-lists) return empty lists, `clipboard.get()` returns nil, `clipboard.set()` does nothing, and `launcher.run`, `todos.setDone` and `schedule.cancel` return false. `schedule.list()` returns an empty list, and the runs the plugin set are canceled. `backup.text`, `schedule.at`, `termux.run`, `tty.screen`, `wallpaper.set`, `todos.add`, `notes.add`, `reminders.add` and the calls for [files](/scripting/api/#files) stop the plugin, with a line you can tap to allow it again. Switching **A folder for its files** off also gives the folder up, and the files in it stay. |
| An `@on` event | doesn't run on that event. |

- A plugin's [widget](#widgets) has no access switch. Placing the widget on the widgets page turns it on,
  and removing it turns it off. Its **Widget** switch ([above](#widget-and-page)) says whether it is offered. While it is off, `widget.show` stores nothing.
- To unpin a plugin, long-press its line at the top of home and tap **Unpin**.
- In the terminal, `plugin access <name>` lists the switches. `plugin allow <name> <what…>` and
  `plugin deny <name> <what…>` change them. `notify` is the name of the notifications switch.
- A plugin can check a switch with [`allowed(what)`](/scripting/api/#allowedwhat) and do something
  else when it is off.

Imported plugins and updates:

- Plugins you import (from a file, a folder or a backup) are **switched off**. So is a plugin whose
  code an import replaces. You have to allow its access again.
- When you switch a plugin on in the plugin manager, it lists everything the plugin declares with
  `@uses`, all on. You can switch off what you don't want first.
- `plugin on <name>` allows everything and lists it.
- **A folder for its files** is allowed only together with a folder: turn on its switch on the plugin's sheet
  and pick one.
- If you turn a plugin on another way (you give it a timer, or you import one that was on), it
  doesn't get what it asks for. A line in the log lets you allow it.
- If an update from Get plugins declares something new, or runs on a new event,
  that new item starts switched off. A line in the log offers to allow it.
- Restoring a backup brings back only the switches you turned off, never the ones you turned on.

Links on a line (`url`, `image`, or a notification's link) must be web links. Kolahal drops any
other kind (`tel:`, `upi:`, an app's own link). A line's `copy` must be the text the line shows,
part of it, or its link.

### Internet and private data

Private data here is what a plugin can read about you: your notifications, the clipboard, your app
list, your todos, notes, reminders, calendar and feeds, your app usage, what a command in Termux
prints, which can be your Termux files, your full backup (your notes, lists, log and what other plugins saved, among the rest), and the status of the work profile. A plugin that can read any of these and can also use the internet is able to send what it
reads off the phone: to the hosts its [`@connects`](#the-sites-a-plugin-reaches) lines list, or to any
site when it has no such line.

So when a plugin has internet access together with any of these, its sheet says so under its
access switches, and names what it can read:

> This plugin can read your notifications and use the internet. Only allow both for a plugin you
> trust.

- The line goes as soon as you switch either side off. What counts is what is switched on, not
  what the plugin declares.
- The same line shows where access is given: when you switch a plugin on, and when you install one
  from Get plugins. In the editor, a save that gives your plugin both says what it can now do.
- Its card has a small shield mark after its file, and the card's details have the line. The
  **Access** filter, **Internet and private data**, shows only these plugins.
- In the terminal, `plugin ls` tags these plugins. `plugin access`, `plugin on` and `plugin allow`
  say it under their first line, and the sheet of `plugin get` has it before you agree.
- It is a warning only: nothing stops working, and nothing asks again.
- A plugin that runs commands in Termux can send what it reads to any site, whatever its
  `@connects` lines list.

Running commands, Do Not Disturb, a full-screen screen, effects, events, choosing when it runs, changing your wallpaper, adding todos, notes and reminders, pinning, widgets and
posting notifications don't count: they read nothing about you. `launcher.run` returns only true or
false, never what a command shows.

## API keys and other secrets

A plugin that needs an API key or a token doesn't keep it in its code. Instead, it names the key
with an `@secret` line, and you set the value on the phone:

```lua
-- @uses internet
-- @secret OWM_KEY api.openweathermap.org Your OpenWeather API key
local key = secrets.get("OWM_KEY")
if not key then return "set OWM_KEY in the plugin's sheet" end
local r = http.get("https://api.openweathermap.org/data/2.5/weather?q=Tokyo&units=metric&appid=" .. key)
if not r.ok then error("HTTP " .. r.status) end
log("Tokyo", json.decode(r.body).main.temp .. "°C")
```

The `@secret` line gives:

1. the key's name,
2. the site the key may be sent to (its subdomains are included; separate several sites with
   commas; `*` means any site),
3. a short description.

Set the value in the plugin's sheet (Plugins → tap the plugin → **Secrets**), or with
`plugin secret <name> <NAME>`. That command opens an input box that the keyboard doesn't learn
from. If you switch on a plugin whose keys aren't set, a line appears in the log. Tap it to set
them.

- **Storage**: values are encrypted with a key kept in Android's Keystore. They stay on this phone:
  they are not in the [backup file](/guides/backup/), Android's backups or exported plugins.
  Deleting a plugin deletes its values.
- **What the plugin gets**: `secrets.get` returns a placeholder, never the value. It returns nil
  until the value is set.
  - The plugin puts the placeholder where the request needs the key.
  - Kolahal puts the value in its place only in a request over https to a site that the `@secret`
    line names.
  - The placeholder can't be part of the site's name (`https://<key>.example.com`), because the
    name goes to the address lookup unencrypted.
  - A plugin can't work on the key itself (encode it, sign with it).
  - Reading a name that has no `@secret` line stops the plugin with an error.
  - Code typed at the prompt can't read secrets.
- **Display**: a value must be at least 4 characters. It is never shown: in log lines, the header,
  notifications, results and errors it appears as `••••`. The box you set it in is kept out of
  screenshots and of the window's picture in Recents.
- **Where it can go**: a value goes only to the sites that its `@secret` line named when you set
  it.
  - A request that carries it anywhere else stops the plugin. This includes redirects.
  - The body of a request that carries it isn't sent on to another host by a redirect: the plugin gets
    the redirect as its answer.
  - The clipboard, the plugin's store and `launcher.run` reject a placeholder. Anywhere else (a
    line, a notification's link) it stays a placeholder, shown as `••••`.
  - If an update or another file names other sites for the key, Kolahal doesn't use the key until
    you set it again. A line in the log tells you.
  - If new code has no `@secret` line for the key, its value is deleted.
- **Trust**: a plugin never holds the value, so it can't send it anywhere else. But it can still use
  the key at its site in any way the site allows. Give keys only to plugins you trust.

## Options

Options are settings that a plugin reads when it runs, such as a city, a feed's address or units.
They are `@option` lines, so you can change them without editing the code. If you edit a shared
plugin, it stops updating by itself. If you only change its options, it still gets
them.

```lua
-- @uses internet
-- @option city London The city to show
-- @option units metric|imperial Units for temperatures
local r = http.get("https://wttr.in/" .. options.city .. "?format=3&" .. (options.units == "metric" and "m" or "u"))
if not r.ok then error("HTTP " .. r.status) end
log((r.body:gsub("%s+$", "")))
```

The `@option` line gives:

1. the option's name (letters, digits and `_`),
2. its default: one word, `"several words"` in quotes, or `""` for none. `metric|imperial` makes a
   choice, and the first choice is the default.
3. a short description. Brackets before it say that the option is [a number, a day, a time or an app](#a-number-a-day-a-time-or-an-app).

The plugin reads `options.city`. The value is always text, so convert it with `tonumber` or
`Number()` if you need a number.

### A number, a day, a time or an app

Words in brackets before the description say what an option takes. Kolahal then sets it with the same
controls as a [form's field](/scripting/forms/#the-field-kinds), and takes only a value that fits. Needs Kolahal 1.18.0.

```lua
-- @option goal 8 [number 0..20 glasses] What you aim for in a day
-- @option shade 0.5 [number 0.00..1.00] How dark the card is
-- @option until "" [date today..] The day it ends
-- @option at 07:30 [time] When it tells you
-- @option app "" [app] The app it counts
```

| Brackets | How it is set | The plugin reads |
| --- | --- | --- |
| `[number]`, `[number 0..20]`, `[number 0..]`, `[number ..20 kg]` | A box with the number keyboard and the unit after it | `"8"`, `"0.25"` |
| `[date]`, `[date today..]`, `[date 2026-01-01..2026-12-31]` | The calendar | `"2026-12-25"` |
| `[time]` | The time picker, in 12- or 24-hour form as your clock is | `"07:30"` |
| `[app]` | A list of your apps with a search | its package name, `"com.example.chat"` |

- A range is optional, and so is either end of it. The unit is one word, up to 8 characters.
- A number is a whole one, unless its range or its default has digits after the point. The most digits
  written there are how many a value may have: `0.00..1.00` takes two.
- With `""` as its default an option may be left empty, and then the plugin reads an empty text.
- `today` in a range is the day on which the option is set. A day that has passed since stays as it is.
- `plugin set` checks a value the same way. It takes an app's name or its package name.
- If you add brackets to an option that people have set already, a value that doesn't fit isn't used:
  the plugin reads the default. The value is kept, and the option's row shows it and says what it must be.
- An `[app]` option can still hold a name that someone typed before it had the brackets.
- Brackets that Kolahal can't read stay in the description, and the option takes any text. The editor
  says what is wrong with them. An older Kolahal does the same with every option that has brackets.

An option named `icon`, or whose name ends in `_icon` or `Icon`, offers the [icon names](/scripting/api/#icons)
as you type its value, each with its icon, and `plugin set` completes them. An emoji still works.

To change an option:

- in the plugin's sheet: Plugins → tap the plugin → **Options**, or
- with `plugin set <name> <option> <value>`. `plugin set <name>` lists the options, and `--reset`
  puts the default back.

Your values are stored apart from the code, by plugin name.

- They are kept through updates and renames.
- They are included in the [backup file](/guides/backup/).
- They are deleted with the plugin.
- If a value is no longer one of the choices (for example, an update removed it), or doesn't fit the
  option's [brackets](#a-number-a-day-a-time-or-an-app), the plugin reads the default.
- When the plugin's widget is on the widgets page more than once, each further widget can have
  values of its own ([the same widget more than once](/guides/widgets/#the-same-widget-more-than-once)).

## Stored data

A plugin keeps what it needs between runs with [`store.set`](/scripting/api/#storegetkey--storesetkey-value):
a count, the last value it saw, whether a switch is on. Kolahal also keeps there what `rss.fresh` has
already seen and the responses `http.cached` saved. For many rows, a plugin can have a
[database](/scripting/api/#database) with `db.exec`. Each plugin sees only its own.

To see it, open the plugin's sheet (Plugins → tap the plugin). **Stored data** says how much room it takes, such as "33 MB";
a plugin that keeps nothing has no such row. Tap it for a page with a row for each kind: what the plugin saved in its
own database, the files it downloaded and the database made from them. Each says how large it is and whether it goes into your backup.
Under them is each key the plugin stored and its value, sorted by key. A long value shows its first lines: tap it to see all of it, up to 20,000 characters or 1,000
lines. Long-press
a value for **Copy**; a value that is stringified JSON also offers **Beautify as JSON**, or **Parse and
beautify as JSON** for JSON stored inside a JSON string, to show it indented.

**Clear data**, at the bottom of that page, empties it, the database included, for a plugin that is stuck on an old value or
to start it over. It asks first. Its code, options, secrets, access and timers stay; its widget and
status line show what they showed until its next run. **Undo** puts back what was there.

From the terminal, `plugin data <name>` lists the keys and values, and the size of the database, and `plugin data <name> clear`
clears them, with **Undo** under the log for a few seconds.

Stored data goes into the [backup file](/guides/backup/) and is deleted with the plugin. The data a plugin
[was set up with](/scripting/api/#data-files-and-setup) isn't in the backup. **Stored data** counts it, and **Clear data** takes it away too: the plugin
has to be set up again. **Download again**, beside it, gets only the downloaded files anew and keeps what the plugin saved, such as
your progress. The plugin goes on with the files it has until the new ones are here.

<span id="getting-scripts-from-others"></span>

## Getting plugins from others

**Plugins → Add plugin → Get plugins** opens **Get more**, the list of what people share in
[kolahal-scripts](https://github.com/mtwabpin/kolahal-scripts) on GitHub, [Kolahal's own plugins](/scripting/library/)
among them. [Shaders](/scripting/shaders/#getting-shaders) are in the same list, and so is **Learn**, lessons in math,
science and programming from [kolahal-learn](https://github.com/mtwabpin/kolahal-learn). It is the one place Kolahal gets
plugins from: none come with the app. Each plugin is reviewed before it is added. Kolahal asks for the list of its own
version first, and for the general list when there is none.

At the end of each row is its button: **Install**, **Update** when a newer version is shared, or **Uninstall**
for one that is installed and up to date. A row without a button says why: **Edited** for a copy you changed,
**Name taken**, or **Needs** and the Kolahal version it needs.

A row also says how much installing the plugin downloads, from 1 MB on. While it is installed or updated, a bar on the row, and on the
plugin's card and sheet in the Plugins tab, shows how far that is, and the button is off until it is done. `plugin get` shows the same bar above the prompt.

The chips under the search field are filters, each with how many it leaves:

- **Plugins** or **Shaders** shows only that kind. **Get plugins** opens the page with **Plugins** on. Tap a chip that
  is on to turn it off: with neither on, both show, and each row begins with **Plugin** or **Shader**.
- **Installed** (every one you have a copy of), **Updates** and **Not installed** go by where each stands.
- The rest are the tags that several share, and for shaders what they are, such as **Dark theme** or **Still**. Turn on
  more than one to see those that match them all.
- A chip that would leave nothing isn't there.

The search looks through what the filters show. When it finds more of the other kind, a line under the list says so,
such as "3 shaders match": tap it to see them. A sideways swipe on a sheet goes through the list as it shows.

The list is kept on the phone. When GitHub can't be reached, the one from before shows, and a line says so.

To install one, tap **Install** on its row:

- A plugin that uses nothing private is installed at once, switched on, with the timers it suggests.
  **Undo** on the message takes it off again.
- For one that uses something, such as the internet or your notifications, one sheet lists what it uses, with
  [About this service](#about-this-service) when it has `@connects`. **Allow and install** installs it, on, with all
  of that allowed. **Cancel** installs nothing.
- For one from a [source you added](#your-own-plugins-repository), the sheet always shows, and names the source.
- One that keeps files asks for a folder after that.

To read its code first, or to choose what it can use, tap the row instead. The plugin's page has **Install** too:
it asks with a switch for each thing it uses, and everything but its files starts on.

**Uninstall** asks first, because a plugin's timers, stored data and status line go with it. **Undo** in the message
brings the plugin back with all of them. If it keeps files, pick its folder again. **Delete** on a plugin's sheet in the
Plugins tab works the same way.

Updates:

- Plugins from kolahal-scripts and kolahal-learn that you never edited update by themselves, once a day
  ([automatic updates](#automatic-updates)). The rest wait for you, as below.
- When Get plugins (or `plugin get`) finds a newer version of a shared plugin, its card in the
  plugin manager shows **New version · Update**. The plugin's sheet has an **Update to …** button.
  Both use the list from the last time Get plugins read it, so nothing is downloaded until
  you update.
- Anything new that the update asks for starts switched off.
- An update that changes the plugin's `@connects`, `@service`, `@terms` or `@content` lines shows
  [About this service](#about-this-service) first. One that removes `@connects` switches the plugin
  off: turn it on again to let it reach any website.
- A copy you edited is replaced only when you ask: Update asks first. A copy you edited with nothing
  newer shows **Edited · Reset**, which brings the shared version back. **Compare** shows what you changed.
- Your options, access and pinning stay, and so do timers you changed or switched off. A timer you
  never changed follows the one the new version suggests.
- **Undo** puts your copy back, with its timers, and switched on again if the update switched it off. The daily check doesn't
  install that version again. It takes the next one, and you can still update by hand at any time.

In the terminal:

- `plugin get` lists the plugins, with the source of those from a
  [source you added](#your-own-plugins-repository).
- `plugin get <name>` installs or updates one (or several: `plugin get weather hn`), as **Install** on its row does: on at once when it uses
  nothing private, otherwise after the same sheet.
- The list is kept for an hour. `--refresh` reads it again. `plugin get <name>` always reads it
  again first.
- `--replace` replaces a copy you edited.

To share one of your plugins, see the repository's
[contributing guide](https://github.com/mtwabpin/kolahal-scripts/blob/main/CONTRIBUTING.md). Get plugins can show
[pictures of it](/scripting/pictures/), which Kolahal makes for you.

To write your own, start from a [template](/scripting/library/#templates): **Add plugin → New plugin**, or
`plugin new <name> <template>`. Templates come with Kolahal, so they aren't in Get plugins.

### Automatic updates

Plugins you installed from kolahal-scripts or kolahal-learn, and never edited, update by themselves:

- At most once a day, when the home screen shows. Nothing runs in the background. A check that
  fails, with no network for example, says nothing and is tried again later.
- Only to a version that works with your Kolahal. Plugins from a
  [source you added](#your-own-plugins-repository), and copies you edited, wait until you tap
  **Update** or run `plugin get <name>`.
- Each update works as **Update** does: the file must match the list, anything new it asks for
  starts switched off with a line to allow it, and a change to its `@connects`, `@service`, `@terms`
  or `@content` lines switches it off until you read [About this service](#about-this-service) again.
- A timer you never changed follows the one the new version suggests. One you changed or switched off stays.
- One line in the log names what was updated, for example "Plugins updated: Daily mood 2.6, Live
  chess 3.0". It has no **Undo**.

To turn it off, switch off **Update plugins and shaders automatically** in **Settings → Plugins**, or
run `config plugins.auto-update off`. Then Kolahal reads the list only when you ask, and after you import a
backup that names shaders to download. Shaders you installed update in the
same check, and the same switch turns that off.

<span id="your-own-scripts-repository"></span>

### Your own plugins repository

Get more can also list plugins and shaders from other repositories, yours or someone else's. Tap
**Sources** at the bottom of the page to see them:

- Each source shows its name, the address Kolahal reads, how many plugins and shaders it has, when it was last
  read, and why it couldn't be read, if it couldn't.
- Kolahal's own, kolahal-scripts and kolahal-learn, are always first, and stay.
- **Add source** takes a GitHub repository as `owner/name`, or an `https://` link to an
  `index.json`. Before you add it, the dialog shows the address it reads, for example
  `https://owner.github.io/name/index.json`.
- **Remove** takes a source off the list. Plugins you installed from it stay.

Kolahal doesn't check the plugins of a source you add: only its own two are reviewed. Only add
repositories you trust. The rest works as for those two:

- A plugin from a source you added names that source, in Get plugins and on its card.
- **Install** on its row and `plugin get` always ask first: the sheet names the source and what the plugin uses.
- Each file must match the checksum in its list, or it isn't installed.
- The list and the files are only read over https. A source that redirects to an `http://` address can't be read.
- Its updates come from the source you installed it from.
- When two sources have a plugin with the same name, Get plugins shows both. One that is
  installed from the other source shows **Name taken**, and its sheet says where you installed it from.
- A source that can't be read shows why, and the other sources' plugins still show.

To make a repository of your own:

1. Open [kolahal-scripts-template](https://github.com/mtwabpin/kolahal-scripts-template) and tap
   **Use this template**.
2. In your new repository, go to **Settings → Pages** and set the source to **GitHub Actions**.
3. Add each plugin as `scripts/<name>/<name>.lua` (or `.js`), and push. The repository's GitHub
   Action checks the plugins and publishes the list. [Shaders](/scripting/shaders/#getting-shaders-from-others)
   go in `shaders/<name>/<name>.agsl`.
4. In Kolahal, add `owner/name` in **Sources**.

A repository can also have a list for each version of Kolahal, in a folder named after the version's
three numbers: `https://owner.github.io/name/0.5.17/index.json`, with its files under
`https://owner.github.io/name/0.5.17/`. Kolahal asks a source for the list of its own version first,
and for the general list (`https://owner.github.io/name/index.json`) when the source has none. A
repository with only the general list works with every version. One made from the template publishes
each branch named like a version, such as `0.5.17`, in that version's folder.

In the terminal:

- `plugin sources` lists the sources.
- `plugin source add <owner/name or link>` adds one, and says that Kolahal doesn't check its plugins.
- `plugin source rm <name>` removes one.
- `plugin get <name>` installs from the first source that has the name. `plugin get <source>/<name>`
  picks the source, for example `plugin get owner/name/tide`.

The sources you added are part of the [backup file](/guides/backup/).

<span id="renaming-a-script"></span>

## Renaming a plugin

Tap the ✎ next to a plugin's name in its sheet (Plugins → tap the plugin), or run
`plugin mv <name> <new-name>`.

- A command plugin then runs by its new name.
- Its timers, access switches, stored data, keys and status line stay with it.
- Your [rules](/guides/rules/), aliases, gestures and header taps that run it get the new name. Buttons of the Shortcuts
  widget keep the old one: change those in the widget's list.
- A plugin from Get plugins becomes yours. It no longer gets updates, and you
  can install the original again.
- Lines already in the log keep the old name.

<span id="moving-scripts"></span>

## Moving plugins

Plugins are part of the [backup file](/guides/backup/). You can also import and export them as
single `.lua` / `.js` files, or sync them with a folder (`plugin dir`, `plugin export`,
`plugin import`). [Shaders](/scripting/shaders/) travel the same way, as `.agsl` files.
