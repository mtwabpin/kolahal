### Screens

`tty.screen(spec)` (with `@uses tty`) opens a full screen over home after the code has run, when the user starts the plugin or as the screensaver (any tap or key closes it, nothing is logged). Fields: `fps` (0 to 30, 10; 0: only `start`, `key` and `tap`), `title` (for TalkBack), `start(g)`, `frame(g, t, dt)` (seconds), `key(k)` (a character, or `"up"`, `"down"`, `"left"`, `"right"`, `"enter"`, `"space"`, `"escape"`, `"tab"`, `"delete"`), `tap(col, row)`, `resize(g)`, `stop()`. Returning false closes it, as Back does; so does a key without `key` or a tap without `tap`.

The grid `g`: `g.cols`, `g.rows` (cells, counted from 0); `g.put(col, row, text, style?)`, `g.fill(col, row, width, height, char?, style?)`, `g.clear(style?)`, `g.box(col, row, width, height, style?)`, `g.bar(col, row, width, value, style?)`. A style is a role, or `{ color, bg, bold, faint, italic, underline, strike, inverse }`. Each call has 1 second; a frame over 50 ms 30 times in a row closes the screen. Fetch data first. To read: `template-screen` and the `tty-*` plugins (`plugin get tty-matrix`).

### Not possible

- Anything outside this API: no location, contacts, messages, calls, files outside its folder, camera, sensors, Bluetooth, other libraries, or drawing of its own outside a widget's kinds and a screen's grid.
- Running more often than every 15 minutes in the background; reacting to any events but the `@on` ones.
- Putting a terminal command behind a tap; placing its widget, pinning, or switching its notifications on.
- Reading a secret's value, or sending it to another site.
- Links other than http and https (`tel:`, an app's own links).
- A run over 60 seconds or 64 MB.
