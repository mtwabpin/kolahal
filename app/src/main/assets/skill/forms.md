### Forms

A form asks for values before an action runs (0.5.33: `@requires 0.5.33`). Put `form` on any action with `args`: a card's, row's, button's or event's `tap`, the card's `button`, a `menu` entry, or a log line's button (`ctx.actions` entry `{ label, args, form }`). A tap opens a sheet Kolahal draws (Material 3, both home styles); Save runs the script with the action's `args` and `event.values`. Not on a `url` action or a switch. Typed commands stay: keep the work in one function that both call.

- Action: `args` (needed with a form), `label` (24: a menu entry's words, the sheet's title without one), `form`, `danger = true` (red entry and button: Remove).
- Form: `title` (40; else the label, else "Save"), `button` (16; else "Save"), `fields` (0 to 6). No fields: a confirmation ("Remove Haircut?", Remove). A lone `choice` field has no button: a tap on a choice saves.
- `button = { icon, tap }` on a `list` or `text` card: an icon button at the end of its title row (large Plain and Tonal cards), for the main input (Add a thing); `tap.label` needed. Its action also leads the card's long-press menu, so other sizes and looks reach it. Other kinds (stat, progress) use their `tap`.
- `menu`: up to 6 actions `{ label, args | url, form, danger }` on the card, a list row or an agenda event. A long-press shows them in the long-press sheet with Arrange widgets last; without a menu it opens Arrange widgets. Put `danger` last.

Every field: `name` (needed; letters, digits, `_`; up to 24; unique), `kind` (needed), `label` (24; else the name), `value` (its start), `optional = true` (else needed: empty says "Required"; the label ends "(optional)"), `default` (optional fields but `switch`: sent when left empty, shown in the label).

| Kind | Shows | `event.values` gets | Settings |
| --- | --- | --- | --- |
| `text` | one line | the text, trimmed | `max` (200; 80), `hint` (60), `notIn` (up to 200 texts it must not match, ignoring capitals and extra spaces: "Already in the list") |
| `number` | number keys, `unit` after | a number; whole with `decimals` 0 | `min`, `max`, `decimals` (0 to 6; 0), `unit` (8) |
| `date` | Today, Yesterday, Pick a day… | `"2026-12-05"` | `min`, `max`; days or `"today"` |
| `time` | the time picker | `"07:30"` | |
| `choice` | chips | the choice's value | `choices`: 1 to 12 words or `{ value, label, icon }` |
| `switch` | a switch | true or false | never empty |
| `app` | Pick an app | the package name | no access needed |

The run Save starts: `event.name` `"action"`, `event.label`, `event.widget` on a card, `args` the action's, and `event.values` by field name. An optional field left empty is absent (nil/undefined), or its `default`. `event.values` is absent in every other run.

`form.error(message, field?)`: in a form's run the sheet stays open with the message under `field` (or the title) and the values; Save is on again. Elsewhere it logs an error line. `return` after it.

Save: the sheet checks the fields first (Save off until they pass); the button shows it is working; when the run ends the sheet closes and the card shows its `widget.show`. A failed run keeps the sheet with "Failed:" and the error's first line. After 10 s the sheet closes and the run goes on. Back or a tap above closes it with no run. No 2-second tap gate. Refused as errors: an unknown `kind`, a bad or repeated `name`, over 6 fields or menu entries, 0 or over 12 choices, a menu entry without `label`, `form` with `url`.
