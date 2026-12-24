### Widgets

A plugin describes a card on the widgets page; Kolahal draws it.

`@widget <kind> [<size>]`. Sizes: `1x1`, `2x1`, `2x2`, `4x1`, `4x2`, `4x4` (columns × rows; 4 columns). A card draws for its space: put what matters first.

| Kind | Shows | Default size |
| --- | --- | --- |
| `stat` | a big value, up to 3 smaller | `2x1` |
| `text` | lines and a caption | `2x2` |
| `list` | rows | `4x2` |
| `progress` | a ring, bars, rings, gauge or stages | `2x1` |
| `chart` | numbers over time | `2x2` |
| `countdown` | a live count to or since a moment | `2x1` |
| `buttons` | buttons | `4x1` |
| `toggles` | switches | `4x1` |
| `clock` | live time in places | `2x1` |
| `agenda` | events by day | `4x2` |
| `image` | a picture from the web | `2x2` |
| `versus` | two sides and a score | `4x1` |
| `sky` | the sun's or moon's path | `2x2` |
| `tiles` | equal values | `4x2` |
| `columns` | moments side by side | `4x2` |
| `table` | rows and columns | `4x2` |
| `code` | a QR code or barcode | `2x2` |
| `terminal` | a program's output | `4x2` |
| `choice` | one of a few options | `4x1` |
| `counter` | a number, − and + | `2x2` |
| `share` | parts of a whole | `4x2` |
| `trip` | the way from A to B | `4x2` |
| `deck` | cards a tap turns | `4x1` |
| `shader` | a shader's scene with words | `4x4` |

Fields of every kind, optional (lengths in characters; longer is cut): `kind` (else the `@widget` line's), `title` (40), `icon` (a Material Symbols Rounded name, `name.fill` filled, or up to 4 characters: an emoji), `color` (a role), `shape` (in the Shape look: `cookie4`, `cookie6`, `cookie9`, `cookie12`, `clover4`, `clover8`, `sun`, `burst`, `circle`, `pixel`, `gem`, `slanted`, `arch`, `ghost`, `pill`), `tap` (an action), `button` (`{ icon, tap }`: an icon button in the title row; 0.5.33), `menu` (up to 6 actions with a `label`, on a long-press; 0.5.33), `staleAfter` (60 to 604800 s; else 1 h; toggles 1 min), `refresh` (10 to 3600 s, while shown; both clamped), `note` (16) and `footer` (60, quiet): a large card's last line, in Plain and Tonal; `badge` (8, a pill on top; not buttons, toggles).

Each kind's own:

- `stat`: `value` (needed, 40), `label` (60), `unit` (12), `delta` (16), `trend` (`up`, `down`, `flat`), `more` (up to 3 `{ value, label }`, 24 each), `progress` (0 to 1, 2 with `target`), `target` (16: "of 8,000"), `moving` (bool: a wave), `points` (numbers: a line behind), `scene` (an installed shader behind it: `pond`, `rain`, `dunes`).
- `text`: `text` (needed, 500, keeps line breaks), `caption` (60).
- `list`: `items` (needed, may be empty, 12 kept), `empty` (60) with `emptyDetail` (60; 1.11.0), `lead` (`{ value, unit, label }`: a big top line), `avatars` (bool: round pictures; 0.5.28). A row: `title` (needed, 80), `detail` (120), `trailing` (24), `icon`, `color`, `tap`, `done` (bool: a checkbox), `range` (`{ low, high, value }`: a bar; numbers in `trailing` too), `image` (`https://`, at its start; large cards; 0.5.28), `app` (a package: its icon), `menu`.
- `progress`: `value` and `max` (1), `text` (24, in the ring), `label` (60), `style` (`ring`, `bar`, `gauge`: with `value`; `rings`: draws `items`), `moving`; or `items`, up to 4 bars `{ label, value, max, text, color, unit, moving }` (`unit`, `moving`: rings only); or `stages` (2 to 6 names) with `stage` (from 1; `value`: the way to the next) and `details` (16 each, under the names). Only a gauge: `min`, `unit`, `zones` (up to 5 `{ from, color }`, `from` rising).
- `chart`: `points` (oldest first, 60 kept), `style` (`line`, `bars`, `dots`: a dot a day, last today), `min`, `max`, `value` (40), `label` (60), `labels` (16: 2 ends or 1 a point), `summary` (200, spoken), `marks` (3 `{ at, label }`, `at` from 1; label 12), `goal` (`{ value, label }`; label 16), `series` (2-3 `{ points, label, color, texts }` for `points`; label 16, needed): 0.5.28, not dots; `zones` (a gauge's, per point), dots' `last` (`YYYY-MM-DD`), `texts` (16, 1 a point), `empty` (60: no plot): 0.5.38; `highlight` (false: plain last bar): 1.17.0.
- `countdown`: `to` (needed, seconds), `from` (seconds, adds a bar), `label` (60), `style` (`days`, `clock`, `dots`: a dot a day, `page`: calendar page), `reached` (60). Or `since` (seconds) alone, to count up (`days`, `clock`; 1.12.0). Milliseconds are an error.
- `buttons`: `items`, 1-8 `{ label, icon, color, tap, value }`; `label` (24) and `tap` needed; `value` (12): under the label.
- `toggles`: `items`, 1-6 `{ label, icon, on, tap, value }`; `on`: the state now; `value` (12) replaces On/Off; `tap` is `{ args }`. Its run must change it and `widget.show` the new state, even on failure.
- `clock`: `zones` (needed, 1-4 `{ zone, label }`, zone e.g. `Asia/Tokyo`), `seconds` (bool). Give `staleAfter = 604800`.
- `agenda`: `events` (needed, 20 kept, may be empty) `{ title, starts, ends, allDay, where, color, tap, menu }`; `title`, `starts` needed; `days` (1 to 14, 3), `empty` (60). All-day events start at local midnight.
- `image`: `image` (needed, `https://`), `alt` (needed, 200: what it shows), `caption` (60), `fit` (`crop`, `fit`).
- `versus`: `sides` (needed, 2 `{ name, mark, color, value, text, detail, score, clock, lines }`, `name` needed, `value` ≥ 0, `lines` ≤ 3), `score` ("2–1" splits; optional with side scores, clocks), `turn` (1, 2), `moving`, `caption` (60). `score`, `clock`, `lines`: 0.5.23.
- `sky`: `rises`, `sets` (needed, seconds; `sets` < a day after `rises`; for the moon, its next set), `phase` (0 to 1: the moon), `waxing`, `phases` (with `phase`, up to 4 `{ phase, waxing, at }`).

These need `@requires 1.12.0`:

- `tiles`: `items`, 1-8 `{ label, value, unit, icon, color, trend, tap }`; `label` (24), `value` (12) needed.
- `columns`: `items`, 1-12 `{ top, icon, level, value, detail, color, now }`; `top` (12) needed; `level` 0 to 1: a bar; `now = true` fills one.
- `table`: `rows`, `header`, `align` as `fmt.table`; `mark`: a row to fill, `strong`: a bold column, from 1.
- `code`: `value` (needed), `format` (`qr`, 213 bytes; `ean13`; `code128`, 40), `label` (60). No `tap`: a tap shows it full screen.
- `terminal`: `lines` (needed, newest last, 60 kept, 200 each), `running` (bool: a cursor).
- `choice`: `items`, 2-6 `{ label, tap, icon, value }`, `tap` with `args`; `selected`, from 1. The run must show the new one.
- `counter`: `value` (a number), `step` (1), `min`, `max`, `goal`, `unit`, `label`. With `tap = { args = "set" }`, − and + run it once with `set 7`.
- `share`: `items`, 1 to 6 `{ label, value, text, color }` (`value` a number); `value`, `unit`, `label`: the whole.
- `trip`: `from`, `to` (`{ name, code, at }`: `name` or `code`; `at` in seconds moves it), `progress` (0 to 1), `left`, `status` (24), `statusColor`, `facts` (up to 4 `{ label, value }`).
- `deck`: `items`, 1 to 10 `{ title, text, back, icon, color, button }`; `title` (80) needed; `button`: `{ icon, tap }`. No `tap`: a tap turns to `back`, then the next.
- `shader`: 1.15.0. `shader` (a name), `alt` (200) needed; `params` (`{ name = number or word }`), `data` (`{ name = numbers }`), `value` (40), `label`, `caption` (60). On a page it moves (unless `moves = false`), a tap opens it full screen; up to 3 `sliders` `{ param, label, min, max, step, value, unit, color }`.

A tap has one of: `{ args = "add 1" }` runs the plugin with those words (`event.name` is `"action"`); `{ url = "https://…" }` opens a link. It may add `label` (24, spoken) and, with `args`, `page = "log"` to show the log, `form` (fields a sheet asks for first; the run gets `event.values`) and `danger = true` (red, for removing). Without `tap`, a tap refreshes.

Rules: an unknown or misplaced field, a wrong type, or too many buttons or stages is an error naming it; Kolahal capitalizes labels; a text keeps only `fmt.bold`, `.italic`, `.underline`, `.strike` and `.color` (in `text`, `caption`, a stat's `label`; a row's `title`, `detail`, `trailing` add `.tag`); Markdown isn't read. A description is at most 32 KB; a run calls `widget.show` and `.clear` up to 20 times.
