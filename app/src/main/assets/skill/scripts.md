## Plugins

### The smallest plugin

```lua
-- @command
-- @desc Says hello: hello [name]
-- @usage [<name>]
return "hello, " .. (argline ~= "" and argline or "world")
```

What a run returns is printed. An error stops the run.

Lua and JavaScript have the same API. In Lua every call blocks. In JavaScript top-level `await` and `return` work, and `Promise.all` runs requests at once.

### Plugin header

Header lines are comments at the top: `-- @name value` in Lua, `// @name value` in JavaScript.

| Line | What it does |
| --- | --- |
| `@command` | Runs by its name at the prompt: `<name> args…`. |
| `@desc <text>` | One line, shown in `help`, suggestions and Plugins. |
| `@usage [<args>]` | Its arguments: `[<city>]`; its words are suggested as you type. Empty: it takes none. |
| `@uses <what>, …` | See "What a plugin may use". A call without its item is an error. |
| `@on <event>, …` | The events under "Runs", down to `reminder`. `notification <package> …` runs only for those apps. |
| `@share <kind>, …` | Takes what is shared with it from other apps: `text`, `link`, `image`. 1.14.0. |
| `@every 1h` | Its timer: `15m` (the shortest), `2h`, `1d`, a number of minutes, or `off`; at most a week. Runs that go online wait for a network. |
| `@at 07:30, 18:00` | Daily times, HH:mm. On the minute with `allow alarms`, else within the hour. |
| `@widget <kind> [<size>]` | Fills a card on the widgets page: see "Widgets". |
| `@option <name> <default> <description>` | A setting the user changes, read as `options.<name>` (always text). |
| `@secret <NAME> <site> <description>` | An API key the user sets, read with `secrets.get`, sent only to that site. |
| `@connects <host> …` | Hosts it may request: `a.com`, `*.a.com`, `*`. |
| `@service <name>`, `@terms <url>`, `@content ai\|people\|data` | For About this service. |
| `@gives <name>, …` | Values it gives shaders with `shader.give` (up to 8): small letters, digits, `-` and `_`, at most 20. |
| `@shaders <name>, …` | The shaders it brings, in Get plugins only. Leave it out: name one from the Shaders tab. 1.15.0. |
| `@modules <name>, …` | Its other code files. Leave it out: write one file. 1.17.0. |
| `@notify` | Suggests notifications. |
| `@title <text>` | Its name in Plugins. |
| `@icon <name>` | A widget icon name, at the end of its lines in the GUI log. |
| `@author <name>`, `@version <x.y>`, `@tags <word>, …` | Who wrote it; its version; search words. |
| `@requires <x.y.z>` | The oldest Kolahal it runs on. |

- `@option`: the name (a letter, then letters, digits, `_`; at most 32); the default is one word, `"several words"` or `""`; a default like `metric|imperial` offers a choice, and its first word is the default. Set in its sheet or with `plugin set <name> <option> <value>`.
- `@secret OWM_KEY api.openweathermap.org Your OpenWeather key`: the name (as above), the site (with its subdomains; several with commas; `*` is any), a description. Set in its sheet or with `plugin secret <name> <NAME>`.
- With `@uses tty` it is a command only: no `@every`, `@at`, `@on`, `@widget`, `@share` or `schedule.at`.

### Runs

Each run starts fresh: keep what lasts in `store`, many rows in `db`.

`event` says what started the run; `nil` / `null` for one typed or run by `plugin run`.

| `event.name` | Other fields |
| --- | --- |
| `charger`, `unplug` | `level` (battery %), `plug` (`ac`, `usb`, `wireless`, `other`) while plugged in |
| `notification` | `app`, `pkg`, `title`, `text`, `time` (ms) |
| `headset` | `type` (`wired`), `device`, `mic` |
| `boot` | `uptime` (seconds) |
| `unlock`, `wifi`, `offline`, `screen-off`* | none |
| `vpn` (1.15.0), `do-not-disturb`*, `power-saver`*, `airplane`* | `on`: true or false |
| `battery`* | `low`: true or false, `level` |
| `ringer`* | `mode`: `normal`, `vibrate`, `silent` |
| `theme`* | `dark`: true or false |
| `alarm`* | the next one changed: `at` (seconds), if any |
| `todo`* (done), `reminder`* (due) | as `todos.list`, `reminders.list`, and the same `@uses` |
| `every` | its timer |
| `at` | `time`: the daily time (`"07:30"`) |
| `schedule` | `id`, `at` (seconds): set with `schedule.at` |
| `action` | a tap on a button under a line or on its widget: `label`; `widget` true for a widget tap; its words are in `args` |
| `notification-action` | a tap on a button of its notification: the same, without `widget` |
| `share` | `kind` (`text`, `link`, `image`), `text`, `title`, `url` (a link's), `file` (an image's, as `save = true` gives, for this run only) |
| `widget` | its card wants content: when placed, when older than `staleAfter`, on `refresh`, on a tap on a card with no `tap` |
| `refresh` | a pinned status line's `refresh` |

*: 1.17.0. `event.instance`: a further widget's number as text (`"2"`).

### Plugin API

`?` marks an optional argument. In JavaScript, write `await` before `http.*` (not `http.base64`), `rss.fetch`, `rss.fresh`, `termux.run` and `sleep`.

#### Output

| Call | What it does |
| --- | --- |
| `log(title, body?, ctx?)` | Adds a line: the title, and the body muted under it. `log(title, ctx)` works too. Returns the line; `line.set(title, body?, ctx?)` changes it in place while the run lasts. |
| `logs(titles)` | One title line per item of a list or per argument. |
| `print(...)`, `console.log(...values)`, `console.error(...values)` | Logs the values; the last (JavaScript only) as an error line. |
| `md.log(title, body?, ctx?)` | Like `log`, reading Markdown: `**bold**`, `*italic*`, `~~strike~~`, `++underline++`, `` `code` ``, `[text](https://…)`; `- ` and `1. ` lists in the body. `log` never reads Markdown. |
| `md.escape(text)` | → the text with Markdown marks escaped, for web text in `md.log`. |
| `notify(title, body, ctx?)` | → bool. Posts one if its notifications are on; `ctx.url` opens on a tap; `ctx.actions` (1.14.0): up to 3 buttons, each `{ label, args }` (runs the plugin) or `{ label, url }`, by name. At most 10 a run. |
| `status(text, opts?)` | Sets its status line (first line, 80 characters): on its card, in `status`, and at the top of home once pinned. `opts.progress` (0 to 1) adds a bar, `opts.color` is its role, `opts.refresh` (10 to 3600 s) runs it again while shown. `status(nil)` clears it. 20 changes a run. |
| `allowed(what)` | → bool: may it use `what`: `"header"` (pinned), `"widget"` (placed), an `@uses` item or an `@on` event. |

`ctx` (a table): `url` (a tap opens it), `copy` (what Copy text copies: part of what the line shows, or its url), `image` (a picture's http(s) link, shown under the line), `mono = "1"` (terminal font, for columns), `gap = true` (a small space above), `actions` (up to 3 buttons, each `{ "Snooze", "snooze 30" }`: label, then the words this plugin runs with on a tap; or `{ label, args, form }`).

A run logs at most 500 lines and 256K characters.

#### Styles

Each returns styled text. Roles: `accent`, `link`, `info`, `muted`, `text`, `good`, `warn`, `bad`; the theme picks the colors, so never give a color value.

| Call | What it makes |
| --- | --- |
| `fmt.bold(text)`, `fmt.italic(text)`, `fmt.underline(text)`, `fmt.strike(text)` | bold, italic, underlined, struck through |
| `fmt.mono(text)`, `fmt.code(text)` | the terminal font (1.15.0); it on a shaded chip |
| `fmt.color(role, text)` | text in a role's color |
| `fmt.tag(role?, text)` | a short label on a shaded chip; accent without a role |
| `fmt.link(text, url)` | text that opens a web link |
| `fmt.list(items, numbered?)` | a body list: bullets, or 1., 2. … |
| `fmt.table(rows, {header?, align?})` | a body table: each row a list of cells; `header = true`: the first row is the header; `align = "lrr"`, one letter a column. Up to 8 columns and 50 rows |
| `fmt.bar(value, {max?, color?})` | a bar as wide as the line, `value` of `max` (1) |
| `fmt.bars(rows, {max?, color?, unit?})` | a bar a row, one scale; each row a list `{ label, value, text? }` |
| `fmt.ranges(rows, {min?, max?, color?, unit?})` | a bar from low to high a row; each row a list `{ label, low, high, lowText?, highText? }` |
| `fmt.stats(items)` | a line of big numbers; each item a list `{ value, label }`. Up to 5 |
| `fmt.plain(text)` | the text without styles |
| `fmt.clock(t)`, `fmt.day`, `fmt.ago`, `fmt.duration(s)` | plain text, `t` and `s` in seconds: `3:00 PM` (per `clock.24h`), `Today`, `12 min`, `4h 12m` |

#### Web and data

| Call | What it does |
| --- | --- |
| `http.get(url, headers?)` | → `{ status, ok, body, headers }`. `ok` is true for 2xx; header names are lowercase; up to 4 MB of body is read. |
| `http.cached(url, seconds?)` | A GET that reuses its stored response while younger than `seconds` (600); adds `cached`. Only successful bodies are kept. |
| `http.request{ url, method, body, contentType, headers, timeout, auth, save, file }` | Any method (JS: `http.request({ … })`). A string body goes as text, a table / object as JSON. `timeout`: up to 60 s. `auth = { user, password }`: Basic auth. `save = true` puts an ok answer in a file for this run (the answer's `file` and `size`; its `body` is empty), `save = "a.jpg"` in its folder; `file` sends one. Up to 64 MB. |
| `http.base64(file)` | → a placeholder for `http.request`'s body, where the file goes as Base64: `body = { content = http.base64(f) }`. |
| `rss.fetch(url)` | → `{ title, link, icon, items }`, each item `{ title, link, id, date, summary, image, author, duration, comments, time }`. |
| `rss.fresh(url)` | Like `rss.fetch`, only items this plugin hasn't had; marked seen when the run succeeds. |
| `rss.parse(xml)` | Parses feed XML you have (no `await`). |
| `store.get(key)` | → string or nil/null. Its own store, kept between runs. |
| `store.set(key, value)` | Stores a string; nil/null deletes it. Up to 1 MB a value, 1,000 keys and 16 MB a plugin. |
| `db.query(sql, values?)` | → the rows of a SELECT, each by column name, up to 10,000 and 8 MB. See "Its database". |
| `db.exec(sql, values?)` | Runs one statement that changes something → `{ changes, id }`. |
| `db.batch(sql, rows)` | One INSERT, UPDATE or DELETE for each list of values, all or none → rows changed. |
| `db.transaction(fn)` | Keeps all that `fn` changes, or none if it raises. No requests in it; not async. |
| `db.size()`, `db.export(save)` | → bytes; saves the database as a file (`save` as for `files.zip`) → the file. |
| `secrets.get(name)` | → a placeholder for an `@secret` key, or nil/null until set. Put it in a URL, header, body or `auth`; Kolahal fills it in only in https requests to its site. |
| `json.encode(value)`, `json.decode(text)` | Lua only (JavaScript has `JSON`): a table to JSON text, and back (arrays start at 1; bad JSON is an error, so `pcall` web text). |
| `sleep(ms)` | Waits, up to 5000 ms a call. |
| `require(name)` | → what a file of `@modules` returns. |
| `schedule.at(time, opts?)` | Runs it once at `time` (seconds), within 366 days. `opts`: `id` (`"run"`; the same id replaces a waiting run), `args` (text). Up to 20 waiting, 5 minutes apart. To repeat, set the next in each run. |
| `schedule.list()`, `schedule.cancel(id?)` | → its waiting runs, `[{ id, at, args }]`; cancels one, or all without `id` → bool. |
| `files.list()`, `files.read(name)` | → its folder's files, `[{ name, size, changed }]`; the text of one, up to 4 MB. |
| `files.write(name, text)`, `files.delete(name)` | Writes a text file; deletes one → bool. |
| `files.zip(save, entries)` | Makes a zip, up to 64 MB → the file. `save`: a name in its folder, or true for this run. Entries: a file, or `{ name, file }` or `{ name, text }`. |

A network failure raises an error (JS: rejects); an HTTP error status doesn't, so check `ok`. A JavaScript run makes 4 requests at a time.

#### Its database

SQLite, one database of its own, made by the first `db.exec`, up to 64 MB. No `@uses`. For a few values `store` is simpler.

```lua
db.exec("CREATE TABLE IF NOT EXISTS weight (day TEXT PRIMARY KEY, kg REAL)")
db.exec("INSERT OR REPLACE INTO weight VALUES (?, ?)", { "2026-12-22", 71.4 })
local rows = db.query("SELECT day, kg FROM weight WHERE kg > ? ORDER BY day", { 70 })
```

- One statement a call, a plain `?` for each value. `nil` / `null` is NULL; true and false are 1 and 0; a table goes in as JSON text.
- Not allowed: ATTACH, VACUUM, BEGIN and COMMIT, temporary tables, and most PRAGMAs. `PRAGMA user_version` numbers the schema; `PRAGMA foreign_keys = ON` lasts for the run.
- The phone's SQLite: 3.22 on Android 9. `ON CONFLICT … DO UPDATE` needs Android 11, `RETURNING` Android 14. Text search: `fts4`.

#### The phone

| Call | What it does |
| --- | --- |
| `device.battery()` | → `{ level, charging }`; `level` 0 to 100 or nil. |
| `device.network()` | → `"wifi"`, `"cell"`, `"eth"`, `"vpn"`, `"net"` or `"offline"`; under a VPN, its connection. |
| `device.vpn()` | → bool: a VPN is on (1.15.0). |
| `device.unlocks(days?)` | → today's count; `days` (1 to 30): daily counts, oldest first. |
| `device.unlockLimit()` | → the limit or nil. |
| `device.dnd()` | → `"off"`, `"priority"`, `"alarms"` or `"none"`. |
| `device.setDnd(mode)` | `"off"`, `"on"` (priority), `"alarms"` or `"none"`; → false without access. |
| `clipboard.get()` | → text or nil; usually nil in timer runs, always for a sensitive copy. |
| `clipboard.set(text)` | Copies up to 100,000 characters. |
| `apps.list()` | → `[{ label, pkg, profile }]`, launchable apps; `profile`: `"personal"` or `"other"`. |
| `notifications.recent(n?)` | → `[{ pkg, app, title, text, time }]`, newest first, 20 (up to 50); `time` in ms. |
| `launcher.run(command)` | → bool. Runs a command as typed, only in a run started from the prompt, 10 a run; none that changes things (`clear`, `plugin`…). |
| `web.open(url)` | → bool. Opens an http(s) link in a user-started run; 3 a run, no secret |
| `termux.run(line, opts?)` | → `{ stdout, stderr, code }` of a line in Termux; `opts.timeout` s (30). |
| `wallpaper.set(file, { where?, home? })` | Sets an answer's `file` or a name in its folder. `where`: `"lock"` (default), `"home"` or `"both"`. `home` (1.15.0): home's own file. On a timer or event, once in 15 minutes. |
| `backup.text()` | → the backup as JSON, without databases. One backup call a run. |
| `backup.zip()` | → `{ file, size, left }`: the whole backup, for `http.request`'s `file`. `left`: plugins with an unreadable database. |
| `backup.files()` | → `{ files = [{ name, file, size }], left }`: what is in the zip. |
| `device.work()` | → `"on"`, `"paused"`, or nil without a work profile. |
| `device.setWork(on)` | Turns the work profile on or off; → false if Android refuses (only in the foreground). |

#### Your lists and app usage

Times are seconds since 1970 (`os.time()` in Lua, `Date.now() / 1000` in JS).

| Call | What it does |
| --- | --- |
| `todos.list()` | → `[{ id, text, done, pinned, tags, description, due, allDay }]`, up to 200; `tags`: a list of words. |
| `todos.setDone(id, done)` | Marks it done (true) or open (false); `id` may be text; → true if changed. 20 a run. |
| `notes.list(n?)` | → `[{ id, text, created, pinned }]`, pinned, then newest first, 10 (up to 50). |
| `reminders.list()` | → `[{ id, text, at, repeats }]`, soonest first; `repeats` is words, or nil. |
| `todos.add(text, opts?)` | → its id. `opts`: `description`, `due`, `allDay` (the day alone), `pinned`, `tags`. |
| `notes.add(text, opts?)` | → its id. `opts`: `title` (its first line), `pinned`. |
| `reminders.add(text, time, opts?)` | → its id. `opts.repeats`: `"every day"`, `"every mon,thu"`, `"every month 15"`… 50 `add` calls a run, all together. |
| `calendar.events(days?)` | → `[{ id, title, starts, ends, allDay }]` for 3 days (1 to 30), up to 100. |
| `feeds.unread(n?)` | → unread feed items as `rss.fetch`'s, plus `feed`, 10 (up to 50); no request. |
| `usage.today(n?)` | → `{ total, limit, color, apps = [{ app, pkg, minutes }] }`: today's screen time, its daily limit and role (`warn`, `bad`) or nil, and the `n` (10, up to 30) apps used most. |
| `usage.days(n?)` | → `[minutes]` for the last `n` days (7, up to 30), oldest first; only days Android has. |
| `usage.data(since?)` | → `{ mobile, wifi }` bytes since a time (midnight); `"month"` gives the data plan's month, adding `since`, `plan`, `pace`, `daysLeft`. |
| `usage.unused(days?)` | → `[{ app, pkg, days, bytes }]`, apps not opened for `days` (30; 7 to 365) or more, up to 50. |
| `usage.summary(period, app?)` | `"week"`, `"month"` or `"year"` → `{ perDay, rows = [{ from, to, minutes, perDay, unlocks, current }], top }`. |

Without usage access, usage calls return nil. Switched off, list calls return empty lists.

#### Shaders, widgets, screens and run values

| Call | What it does |
| --- | --- |
| `shader.give(name, value)` | Gives a value named on the `@gives` line: a number (0 to 1 spreads over a shader parameter's range) or a word; nil/null takes it away. Shaders see it as `<plugin>.<name>`. 40 changes a run. |
| `shader.play(name, seconds?)` | Plays a one-off shader (like `hearts`) over home once, 1 to 10 s. |
| `shader.redraw()` | With `screen.shader-still` on, draws home's shader and the live wallpaper again at another moment. Once a run; once a minute in runs the user didn't start. `@requires 1.15.0`. |
| `shader.picture{ shader, params, data, value, label, caption, lines, dark, time }` | A screen-sized picture of a shader with words: → `{ file, size }` for `wallpaper.set`; nil before Android 13. `@requires 1.15.0`. |
| `widget.show{ kind, title, … }` | Fills its widget (JS: `widget.show({ … })`); → true when placed, false when only checked. See "Widgets". |
| `widget.clear()` | Empties its widget. |
| `form.error(message, field?)` | In a form's run: the sheet stays open, the message under that field. Elsewhere: an error line. |
| `tty.screen{ fps, title, start, frame, key, tap, resize, stop }` | A full screen of its own (JS: `tty.screen({ … })`). See "Screens". |
| `args` | The words after the command's name: a table in Lua, an array in JS. Empty in timer runs. |
| `argline` | The same words joined by spaces. |
| `event` | See "Runs". |
| `options` | Its `@option` values by name, as text. |

### What a plugin may use

Each has a switch, asked for when the plugin is turned on. `commands` and `termux` include `internet`.

| `@uses` | Allows | Also needs |
| --- | --- | --- |
| `internet` | `http`, `rss`, `web.open`, any link or picture | |
| `notifications` | `notifications.recent`, `@on notification` | notification access: `allow read-notifications` |
| `clipboard` | `clipboard.get`, `clipboard.set` | |
| `apps` | `apps.list` | |
| `commands` | `launcher.run` | |
| `dnd` | `device.dnd`, `device.setDnd` | Do Not Disturb access: `allow dnd` |
| `todos` | `todos.list`, `todos.setDone` | |
| `notes` | `notes.list` | |
| `reminders` | `reminders.list` | |
| `calendar` | `calendar.events` | the calendar permission: `allow calendar` |
| `feeds` | `feeds.unread` | |
| `usage` | every `usage` call | usage access: `allow usage` |
| `tty` | `tty.screen` | |
| `effects` | `shader.play` | |
| `termux` | `termux.run` | Termux |
| `backup` | every `backup` call | |
| `schedule` | every `schedule` call | |
| `files` | every `files` call but `files.zip(true, …)`; a file's name in any other call | a folder the user picks |
| `wallpaper` | `wallpaper.set` | |
| `add` | `todos.add`, `notes.add`, `reminders.add` | |
| `work` | `device.work`, `device.setWork` | a work profile |
