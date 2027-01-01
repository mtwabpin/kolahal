### Sizes and looks

The `@widget` size is where a card starts; the user picks any of the six sizes and the look, never the plugin (an unknown size gives the kind's own). Each kind is made for some sizes and offers some looks:

| Kind | Made for | Looks |
| --- | --- | --- |
| `stat` | 1x1, 2x1, 2x2, 4x1 | Plain, Tonal, Bold, Split, Shape, Poster |
| `text` | 2x1, 2x2, 4x1, 4x2 | Plain, Tonal, Bold, Split, Shape |
| `list` | 2x2, 4x2, 4x4 | Plain, Tonal, Bold, Split, Shape |
| `progress` | 1x1, 2x1, 2x2, 4x1, 4x2 | Plain, Tonal, Bold, Split, Shape |
| `chart` | 2x1, 2x2, 4x2 | Plain, Tonal, Bold, Split, Shape |
| `countdown` | 1x1, 2x1, 2x2 | Plain, Tonal, Bold, Split, Shape, Poster |
| `buttons` | 2x1, 2x2, 4x1, 4x2 | Plain, Tonal, Split, Shape |
| `toggles` | 2x1, 2x2, 4x1 | Plain, Tonal, Split, Shape |
| `clock` | 2x1, 2x2, 4x1 | Plain, Tonal, Bold, Split, Shape, Poster |
| `agenda` | 2x2, 4x2, 4x4 | Plain, Tonal, Bold, Split, Shape, Now |
| `image` | 2x1, 2x2, 4x2, 4x4 | Plain, Tonal, Shape |
| `versus` | 2x1, 2x2, 4x1, 4x2 | Plain, Tonal, Bold, Split |
| `sky` | 2x1, 2x2 | Plain, Tonal, Bold, Split, Shape |
| `tiles` | 2x2, 4x1, 4x2, 4x4 | Plain, Tonal |
| `columns` | 2x2, 4x1, 4x2, 4x4 | Plain, Tonal |
| `table` | 4x2, 2x2, 4x4 | Plain, Tonal |
| `code` | 2x2, 4x1, 4x2 | Plain, Tonal |
| `terminal` | 2x2, 4x1, 4x2, 4x4 | Plain, Tonal |
| `choice` | 2x1, 2x2, 4x1 | Plain, Tonal |
| `counter` | 2x1, 2x2, 4x1 | Plain, Tonal |
| `share` | 2x2, 4x1, 4x2, 4x4 | Plain, Tonal |
| `trip` | 2x2, 4x1, 4x2 | Plain, Tonal |
| `deck` | 2x2, 4x1, 4x2 | Plain, Tonal |
| `shader` | 2x2, 4x2, 4x4 | Plain, Tonal |

Plain is the default. Tonal fills the card with its `color`; Bold makes the main value large; Split draws connected tiles; Shape puts the main value in a shape; Poster crops a huge value at the edge; Now shows an agenda's event now and the free time after. While a card has a `note` or its last run failed, any look but Tonal draws as Plain; a `footer` doesn't.

A shape the user picks wins over `shape`. It is left out for `countdown`, `sky`, `list`, `agenda`, `buttons`, `toggles`, `versus`, the kinds with only Plain and Tonal, and progress bars; a clock, a gauge and rings skip `slanted`, `arch`, `ghost` and `pill`. In a square card (1x1, 2x2) the shape is the whole card; in a wide one the main value sits in it.

### What a card shows at each size

A card draws for the space it gets: **small** (1x1), **wide** (one row: 2x1, 4x1) or **large** (two rows or more). There is no title line; a large text or list shows `title` over its content, and a stat without `label` uses `title`. Small and wide cards have no last line. A `badge` sits at the top; 1x1, Poster, one-shape cards and cropped pictures leave it out.

- `stat`: small shows `value`, `unit` and `label` only. Wide puts `delta` by the value and `more` between it and the label, as many as fit. `points` draw only on wide and large; large has `more` and the `progress` bar at the bottom, and a long `label` wraps over the room between, smaller to fit (in Plain, Tonal, Bold and Shape). `target` follows the value, or the label at 2x1.
- `text`: small has no `caption`; large shows the text bold. A text too long for the card gets smaller, then is cut with "…".
- `list`: as many rows as fit, then "+3 more". Under 200 dp wide (a 2x2 on most phones) `detail` is left out. Small and wide show only the `lead`, when there is one; large shows it over the rows.
- `progress`: without `style` the space picks a ring or a bar. A wide ring has the title and `label` beside it; a large one has `label` under it. Stage `details` show at 4x2 and up.
- `chart`: `labels` show on large only, with `value` large and `label`; so do `marks` and `goal` labels and a `series` legend (in `label`'s place at 2x2). Series share one scale; 1x1, Bold and Shape draw the first. `labels` may name each point (of the longest series), and `texts` give each one's value in words (with `series`, in each series): a card writes the first and the last label, and a screen reader says the points by their words and names. `empty` shows in the plot's place while a line or bars have under 2 points, or dots none.
- `countdown`: the `from` bar is left out on small, takes the label's place on wide, and is at the bottom with dates at its ends on large.
- `buttons`: 2 fit at 2x1, 4 at 2x2 and 4x1, 8 at 4x2, and a taller card has more rows; a button is never under 48 dp, so later ones drop: put the most used first. A button's or switch's `value` is left out in icon-only and low cells.
- `clock`: small, or one zone: one large time. Wide: zones side by side. Large: a row a zone.
- `image`: `caption` on large only. Cropped (`fit = "crop"`, the default), the picture covers a wide or large card.
- `agenda`: as many events as fit, then "+3 more".
- `tiles`: as many as fit, the first ones first. `columns`: from the one before `now`; `level` and `detail` on large only.
- `table`: as many rows as fit, always with the marked one; columns that don't fit are left out, the last first.
- `terminal`: the newest lines that fit, each on one line; spaces at a line's start and empty lines stay.
- `choice`: the chosen option always shows. A tap fills it at once; with no answer in 10 s the old one is back.
- `counter`: quick taps add up, then one run with the final number. At 1x1 a tap is +. The `goal` bar is on large.
- `share`: a ring with `value` in it at 2x2, else a bar with `label` over it.
- `trip`: `facts` at 4x2 and up. Without `left` the card writes it: "Leaves in 2h 5m", "3h left", "Arrived". Its `icon` moves on the line.
- `deck`: one card at a time, its place kept across runs. A card's `button` (its `tap` needs a `label`) acts on the card that shows; the deck's own actions go in `menu`.
- `shader`: `caption` from 4x2 up. On a page: a pause button and the sliders, which run nothing. Words alone before Android 13.

### Options of a card

The first card of a plugin reads the plugin's options (`plugin set`, the plugin's sheet). Another card, with its `event.instance`, reads its own values where the user set them on the card's settings page, under **This card**, and the plugin's elsewhere. Saving an option runs the plugin again for each card that reads it; so does switching on an access. The others fill on `"widget"` runs and taps.

### When it runs, and what the card says

Runs for a widget: its own timers and events, and `"widget"` runs. A `"widget"` run's return value isn't logged: skip `log`. A failed `"widget"` run or tap leaves the content, with "Failed 10:42" on a large card. With no timer it runs only when seen or tapped. A widget can be placed up to 6 times, each with its own options; `@every`, `@at` and `@on` runs fill the first only.

- A `"widget"` run comes only while the widgets page shows the card: when it has no content yet, or content older than `staleAfter` (checked each minute). After a failed run the next try waits `staleAfter` too. `refresh` runs it again every so many seconds while the card shows.
- A card shows each `widget.show` while the run goes on (before 1.12.0: only the last, at the end). So a button can show "Connecting…", make a request, then show "Connected". If the run fails, the card goes back to what it showed before it.
- A failed timer or event run doesn't mark the card. The same error is logged once, until such a run works; for `@at` and `schedule`, once a day.
- The age ("Updated 3 min ago") shows on a large card once the content is older than `staleAfter`. With **Last updated** on, it always shows, also on a wide card with room for it; never at 1x1, nor in Bold, Split, Shape or Poster. The last line is the `note`, the `footer` (cut first), then the age.

### Taps

- A tap with `args` runs the plugin with `event.name` `"action"`, `event.widget` true, `event.label` when the tap has a `label`, and `event.instance` on a further card. It counts as a run the user started.
- One run each 2 seconds for a card: a second quick tap waits, then runs. A switch shows it is working and ignores taps meanwhile.
- A long press on a card opens Arrange widgets, never the plugin; on a card, row or event with a `menu`, it shows the menu, with Arrange widgets last.

### Mistakes it refuses

Each error starts with `widget:` and names the place: `widget: a stat widget has no field 'colour'; use kind, title, …`; `item 2 of items: …`; `… must be a time in seconds, not in milliseconds: divide it by 1000`; `items has 9 buttons: give 8 at most`. Also refused: more than 6 switches, an empty `items` of buttons or switches, `sides` other than 2.

`widget.show` checks the description even when it returns false (no card placed, or access off), so `plugin run <name>` finds mistakes early.

### Icons

Kolahal's own names: sun, moon, cloud, rain, snow, storm, wind, fog, temp, drop, alarm, timer, clock, calendar, bell, home, work, lock, unlock, wifi, battery, bolt, torch, phone, dnd, person, people, mail, chat, quote, music, play, pause, news, book, feed, heart, star, check, flag, fire, leaf, trophy, ball, cricket, money, cart, chart, up, down, parcel, gift, car, bus, train, plane, walk, pin, globe, coffee, code, bug, link; or any Material Symbols Rounded name (`name.fill`: filled). Other lowercase words over 4 letters are errors.

### Plugin pages

Where its Page switch is off, `page.show` returns false, so log the same facts as well (`page.log`).

- `page.show{ title, subtitle, cards, buttons, refresh, staleAfter, previous, next, pager, views }` (JS: `page.show({ … })`) opens the plugin's page when the run ends, only where the user asked for it: `gui <name>`, a widget's tap or menu entry, or a tap on the page. Elsewhere it returns false (a typed command, a button under a line, a run another plugin started); on a timer or an event it is an error.
- `title` (needed, 40); `subtitle` (80: the line under the title, after the plugin's title); `cards`: 1 to 8, top to bottom, each a description as `widget.show` takes it, with its `kind` (needed) and a `size` of `4x1`, `4x2` or `4x4` (else the kind's 4-wide size, or `4x2`); `buttons`: up to 3 `{ label, icon, args, url, page, form, danger, main }` in a row at the bottom, `label` (24) and `args` or `url` needed, `page` only `"plugin"`, `main = true` (1.24.0): wide, the others only icons; `refresh = { args }`: Refresh in the title row and a drag down; `back = { args }` (1.28.0): run as Back leads here; `staleAfter` (60 to 604800 s, an hour without it): older, the page says its age and runs `refresh` once as it comes back; `previous` and `next` (`{ label, args }`): the ends of the button row and a swipe, one left out at an end, and with either `buttons` holds 1; `pager` (1.15.0): `"arrows"` beside that button (default) or `"names"` over it; `views`: 2 to 4 `{ label, args, on }` (label 16) under the title, exactly one `on = true`. A page is at most 64 KB.
- `{ kind = "web", html, data, alt }` (1.15.0): HTML with CSS and JavaScript, as tall as its content; `alt` (200) needed. A shared plugin brings files: `@web lesson.html`, `file = "lesson.html"`. In it: `kolahal.data`, `kolahal.ondata = fn`, `kolahal.run("args")` in a tap; with `await`, no tap needed (1.28.0): `kolahal.get(key)`, `kolahal.set(key, text)` (its `store`), `kolahal.query(sql, values)` (reads its database); once tapped (1.29.0), `kolahal.speak(text, "en")` reads up to 500 characters aloud (false: stopped), `kolahal.hush()` stops it; colors `var(--text)`, `--card`, `--muted`, `--accent`, `--line`. No internet or typing.
- `{ kind = "contents", sections = { { title, detail, open, items = { { title, detail, done, now, tap } } } } }` (1.28.0): sections that fold. `done`, 0 to 1 or true, fills a ring; `now = true` on one at most. Up to 60 sections of 60 items, 600 in all.
- A `table` on a page (0.5.38; `mark`, `strong` and a `tap` from 1.12.0) takes no `size`: as tall as its rows, 50 and 8 columns at most.
- On a page: a list keeps 60 rows, their words whole; a tap with `page = "plugin"` adds an arrow, and `footer` is under the rows; a `text` keeps 2000 characters, as tall as its lines; a stat and agenda show all they hold, `size` their least height; a card's own `title` (and `badge`) names it; without `tap`, a tap does nothing.
- A tap on a button, card, row, menu entry, view, previous or next runs the plugin with its `args`, `event.name` `"page"` and `event.label` its label (`"Refresh"` for Refresh, a tap's own `label` on a card or row); a `page.show` in that run changes the page in place, and without one the page stays and shows the run's first log line. Keep state in `args` and `store`.
- `page = "plugin"` on a widget's tap or menu entry (with `args`) opens the page at once; its run fills it. On a page, a tap with it opens the run's page over this one, and Back returns to the one under it (4 deep).
- A run that ends without `page.show` leaves its log or error on a loading page, with Try again.
- `-- @page <args>`: `gui <name>` runs it with those args to open the page; `gui <name> <args>` with others.
- `page.log(page)` writes the same page to the log as one line, where `page.show` returns false: `if not page.show(p) then page.log(p) end`. The title and subtitle are the line; each card follows in the log's form (a chart as its `summary`); buttons with `args` stay buttons.
- A large `chart` on a page writes its names along the bottom where `labels` has one for each point, and calls out its highest point (a line its lowest too) by its `texts` (or number) where it has names or `texts` and no `marks`. With names or `texts`, a finger on the plot shows the point under it in the card's head. Large `dots` there write the day of the month under each dot, and a finger on one shows its day and `texts`. An `image` with `fit = "fit"` is as tall as its shape.

#### Data files

For a plugin shared as a folder with large lists (1.28.0): `@data words.json` names `data/words.json` (a list of objects; `.jsonl`: one a line), `@setup` a run before its first use, up to 10 minutes. That run fills `data`, a database other runs only read:

```lua
-- @data words.json
-- @setup
if event and event.name == "setup" then
  db.exec("CREATE TABLE data.words (word TEXT PRIMARY KEY, meaning TEXT)")
  setup.step("Reading words")
  db.load("words.json", "INSERT INTO data.words VALUES (?, ?)", { "word", "meaning" })
  return
end
local rows = db.query("SELECT meaning FROM data.words WHERE word = ?", { argline })
log(#rows > 0 and rows[1].meaning or "Not found")
```

Make an index (`CREATE INDEX data.by_meaning ON words (meaning)`) before `db.load`: after it, all rows are sorted in memory. Fill `data` by `db.load` or `db.batch`, not in `db.transaction`. `db.read(file)` gives a data file's text, up to 4 MB, in any run.

#### How a page is laid out

- Title and subtitle: the title is the thing in one or two words, the same on every view; the subtitle says which part shows (a period, a place, an object) with at most one figure: `"December 2026, 21 of 31 days"`. No card repeats the subtitle, and none is titled as the page.
- Cards: the first answers what the widget raised, history next, detail last. With more than one card, every list has its own `title`, and its count as `badge` where that helps; a group is a list of its own. An empty page is one card whose `empty` names the button that fills it: "No countdowns yet. Tap Add to save one".
- Buttons: Refresh is the page's `refresh`, with a `staleAfter` that suits the data (a minute for a live score, an hour for news); the way back and on is `previous` and `next`, labeled with where they go ("November", "Fri 11"), never "Previous"; other ways to show it are `views`. `buttons` are for acts, one word each ("Add": the form's title says what), or a link (`url`). Remove is a row's `menu` entry with a `form` that asks first, never a button.
- In and out: the card's tap opens the page (`page = "plugin"`) unless the tap is the plugin's main act; then its menu's last entry does, named for what it shows ("Month"). `gui <name>` works with nothing set up and says what to set. A row that leads to more opens its own page with `page = "plugin"`; Back returns. A failure in a page's run is an error: the page shows it, so draw no card for it.
- A figure looks the same on the card and on the page: the same unit, order and place ("12 days" on both, never "12 d" on one). Times come from `fmt.clock`, `fmt.day`, `fmt.ago` and `fmt.duration`.
- In a row, the title names the thing (`"Arsenal v Chelsea"`); a score, price, value or age is `trailing` (`"2–1"`), never part of the title; a change is colored words in `detail` (`fmt.color("good", "+2.4%")`); a state is a `fmt.tag` chip; an app's row has `app` (its package); a low and a high are a `range`; one fact a row. One function builds a row for the card and the page.
