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

Plain is the default. Tonal fills the card with its `color`; Bold makes the main value large; Split draws connected tiles; Shape puts the main value in a shape; Poster crops a huge value at the edge; Now shows an agenda's event now and the free time after. While a card has a `note` or its last run failed, any look but Tonal draws as Plain; a `footer` doesn't.

A shape the user picks wins over `shape`. It is left out for `countdown`, `sky`, `list`, `agenda`, `buttons`, `toggles`, `versus` and progress bars; a clock, a gauge and rings skip `slanted`, `arch`, `ghost` and `pill`. In a square card (1x1, 2x2) the shape is the whole card; in a wide one the main value sits in it.

### What a card shows at each size

A card draws for the space it gets: **small** (1x1), **wide** (one row: 2x1, 4x1) or **large** (two rows or more). There is no title line; a large text or list shows `title` over its content, and a stat without `label` uses `title`. Small and wide cards have no last line. A `badge` sits at the top; 1x1, Poster, one-shape cards and cropped pictures leave it out.

- `stat`: small shows `value`, `unit` and `label` only. Wide puts `delta` by the value and `more` between it and the label, as many as fit. `points` draw only on wide and large; large has `more` and the `progress` bar at the bottom. `target` follows the value, or the label at 2x1.
- `text`: small has no `caption`; large shows the text bold.
- `list`: as many rows as fit, then "+3 more". Under 200 dp wide (a 2x2 on most phones) `detail` is left out. Small and wide show only the `lead`, when there is one; large shows it over the rows.
- `progress`: without `style` the space picks a ring or a bar. A wide ring has the title and `label` beside it; a large one has `label` under it. Stage `details` show at 4x2 and up.
- `chart`: `labels` show on large only, with `value` large and `label`; so do `marks` and `goal` labels and a `series` legend (in `label`'s place at 2x2). Series share one scale; 1x1, Bold and Shape draw the first. `labels` may name each point, one for each (of the longest series), and `texts` give each point's value in words, one for each (with `series`, in each series): a card writes the first and the last label, and a screen reader says the points by their words and names. `empty` shows in the plot's place while a line or bars have under 2 points, or dots none.
- `countdown`: the `from` bar is left out on small, takes the label's place on wide, and is at the bottom with dates at its ends on large.
- `buttons`: 2 fit at 2x1, 4 at 2x2 and 4x1, 8 at 4x2; a button is never under 48 dp, so later ones drop: put the most used first. A button's or switch's `value` is left out in icon-only and low cells.
- `clock`: small, or one zone: one large time. Wide: zones side by side. Large: a row a zone.
- `image`: `caption` on large only. Cropped (`fit = "crop"`, the default), the picture covers a wide or large card.
- `agenda`: as many events as fit, then "+3 more".

### Options of a card

The first card of a plugin reads the plugin's options (`plugin set`, the plugin's sheet). Another card, with its `event.instance`, reads its own values where the user set them on the card's settings page, under **This card**, and the plugin's elsewhere. Saving an option runs the plugin again for each card that reads it; so does switching on an access it uses. The others fill on `"widget"` runs and taps.

The card's settings page also has its color (the plugin's or a role), its shape, its scene, and **What shows**: Name, Icon and **Last updated**.

### When it runs, and what the card says

Runs for a widget: its own timers and events, and `"widget"` runs. A `"widget"` run's return value isn't logged: skip `log`. A failed `"widget"` run or tap leaves the content, with "Failed 10:42" on a large card. With no timer it runs only when seen or tapped. A widget can be placed up to 6 times, each with its own options; `@every`, `@at` and `@on` runs fill the first only.

- A `"widget"` run comes only while the widgets page shows the card: when it has no content yet, or content older than `staleAfter` (checked each minute). After a failed run the next try waits `staleAfter` too. `refresh` runs it again every so many seconds while the card shows.
- A card never runs twice at once; a run asked for meanwhile is dropped.
- A card with no content yet shows a loading shape, then "Not loaded yet" after 20 s ("Waiting for network" offline).
- A failed run with no content yet shows the error's first line and line number; an older failure reads "Failed 2 d ago". A timer run's failure doesn't mark the card; its error is logged once, until a run works.
- The age ("Updated 3 min ago") shows on a large card once the content is older than `staleAfter`. With **Last updated** on, it always shows, also on a wide card with room for it; never at 1x1, nor in Bold, Split, Shape or Poster. The last line is the `note`, the `footer` (cut first), then the age; the footer shows where the age may.

### Taps

- A tap with `args` runs the plugin with `event.name` `"action"`, `event.widget` true, `event.label` when the tap has a `label`, and `event.instance` on a further card. It counts as a run the user started.
- One run each 2 seconds for a card: a second quick tap waits, then runs. A switch shows it is working and ignores taps meanwhile.
- A long press on a card opens Arrange widgets, never the plugin; on a card, row or event with a `menu`, it shows the menu, with Arrange widgets last.
- With the plugin off, or without its `@widget` line, a tap opens Plugins.

### Mistakes it refuses

Each error starts with `widget:` and names the place: `widget: a stat widget has no field 'colour'; use kind, title, …`; `item 2 of items: …`; `… must be a time in seconds, not in milliseconds: divide it by 1000`; `items has 9 buttons: give 8 at most`. Also refused: more than 6 switches, an empty `items` of buttons or switches, `sides` other than 2.

`widget.show` checks the description even when it returns false (no card placed, or access off), so `plugin run <name>` finds mistakes early. Code typed at the prompt can't fill a card.

### Icons

Kolahal's own names: sun, moon, cloud, rain, snow, storm, wind, fog, temp, drop, alarm, timer, clock, calendar, bell, home, work, lock, unlock, wifi, battery, bolt, torch, phone, dnd, person, people, mail, chat, quote, music, play, pause, news, book, feed, heart, star, check, flag, fire, leaf, trophy, ball, cricket, money, cart, chart, up, down, parcel, gift, car, bus, train, plane, walk, pin, globe, coffee, code, bug, link; or any Material Symbols Rounded name (`name.fill`: filled). Other lowercase words over 4 letters are errors.

### Plugin pages

Where its Page switch is off, `page.show` returns false and opens nothing, so log the same facts as well.

- `page.show{ title, subtitle, cards, buttons }` (JS: `page.show({ … })`) opens the plugin's page in Kolahal's pages window, from `gui <name>`, a widget's tap, menu or button, or the page's own buttons. A typed command writes to the log: it gets false, as do a button under a line and a run another plugin started, and `gui <name>` opens the page. On a timer or an event it is an error.
- `title` (needed, 40), `subtitle` (80), `cards`: 1 to 8, top to bottom, each a description as `widget.show` takes it, with its `kind` and a `size` of `4x1`, `4x2` or `4x4` (else the kind's 4-wide size); `buttons`: up to 3 `{ label, icon, args, form, danger }` in one row at the bottom, `label` and `args` needed. More is an error; the page is at most 64 KB.
- A tap on a button, or on a card, row or button with `args`, runs the plugin with those `args` and `event.name` `"page"` (`event.label`); a `page.show` in that run changes the page in place, and none leaves it. Back leaves it. Keep state in `args` and `store`.
- A widget tap with `page = "plugin"` (with `args`) opens the page at once, loading; its run fills it.
- `-- @page <args>`: `gui <name>` runs it with those args to open the page; `gui <name> <args>` with others.
- `page.log(page)` writes the same page to the log as one line, for where `page.show` returns false: `if not page.show(p) then page.log(p) end`. The title and subtitle are the line; each card follows in the log's form (its title bold, a stat as big numbers, a list as a table, a chart as its `summary`); buttons with `args` are the line's buttons. It never opens a page.
- A run that ends after the user left Kolahal leaves a line to tap instead of a page.
- A large `chart` on a page writes its names along the bottom, as many as fit, where `labels` has one for each point, and calls out its highest and lowest point by their `texts` (or numbers) where it has names or `texts` and no `marks`. With names or `texts`, a finger on the plot shows the point under it in the card's head (words for `value`, name for `label`) until it lifts; it runs nothing. Large `dots` there write the day of the month under each dot, and a finger on a dot shows its day and `texts`. An `image` with `fit = "fit"` there is as tall as its shape needs (up to three widths), its `size` only until it loads.
