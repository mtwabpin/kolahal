# Kolahal TTY mode: architecture

How the TTY home style and shaders are built, and why. The maintainer's decisions come first; the
rest describes the code. Where this document and the code disagree, the code wins.

## The maintainer's decisions (21 November 2026)

These override anything below that says otherwise.

- **TTY is an opt-in style, not a second GUI.** It is there for people who want a real terminal and
  accept what that costs. It does not have to do everything the GUI does: whatever a character grid
  can't do well is left out of TTY.
- **No images.** Log images, person pictures, app icons and notification icons are not drawn in TTY.
  An image shows as its alt text (`[image: a graph of the week]`, a link when it has one); a person as
  their initials; an app or notification source as its name.
- **One font size on the grid.** Nothing is drawn larger or smaller than the grid's cells: a stat's
  big value is bold (or inverse) at the grid size, a heading is bold. `font.size` and pinch-to-zoom
  still set the size of the whole grid.
- **The widgets page always stays GUI.** Only home's log page and its parts (header, pinned line,
  prompt, suggestions, key bar, sheets) have a TTY form.
- **No GUI catch-up.** The GUI does not get the scroll thumb or the selection mode because TTY has
  them. Where only the GUI can do something (images, pictures, icons, mixed sizes), TTY's answer is
  the plain form above, and that counts as done.
- **Shaders come after TTY**, as their own option (§7).
- **TTY stays a config setting** (22 November): `config set home.style tty` and the other TTY keys,
  never a switch in Settings, and no guide page on the website.

## 0. The design in one page

| Question | In the code |
|---|---|
| What is shared | Everything in the Model and in `terminal/`: `LogEntry`, `buildRows`, `LogPager`, `LogSearcher`, `LogLineActions`, `PromptActions`, `HomeSession`, the view model's flows. Plus one shared layer: a renderer-agnostic `LineModel` (`terminal/LineModel.kt`: what a row shows and what can be tapped), which the GUI's `LogLine` (`ui/home/LogView.kt`) and the grid's `LineLayout` both draw from. |
| What is per mode | Only drawing and pointer geometry: `ui/home/*` for the GUI; `ui/tty/*` for TTY. |
| Where the cell layout lives | Pure Kotlin in `terminal/tty/` (no `android.graphics`, no `compose.ui`), JVM-tested. Painting lives in `ui/tty/`. |
| The switch | `home.style` is a `ConfigKey.Choice` (`gui`, `tty`) read in `TerminalScreen` (`HomeStyle.of`). Five more keys choose, part by part and in either style, whether a part is drawn on the grid or with the GUI's own composable: `tty.suggestions`, `tty.selector`, `tty.keybar`, `tty.quick-actions`, `tty.menu` (`gui`, the default, or `tty`; `TtyParts` in `ui/home/HomeState.kt`). |
| Rendering engine | A `LazyColumn` of composables (`TtyLineRow` in `ui/tty/TtyLog.kt`) that paint a cached `CellBlock` in `drawBehind`. A `CellBlock` is a small `CellBuffer`, so log rows, home's parts and screens all paint through the same `GridPainter.draw(CellBuffer)`. Not one giant canvas with its own scrolling, and not Compose `Text`. |
| Box drawing, blocks, sparklines | Drawn as geometry by the painter (U+2500–259F), never as font glyphs, so they join at every font, size and line height. |
| Width of a glyph | A pure `CellWidth` (0, 1 or 2 cells) decides layout. The painter then makes the pixels fit the cells (scale or center), so layout never depends on a device's fallback fonts. |
| Colors | Only the 14 `Palette` roles, as `Ink`. Dim is a color (blend toward bg), not layer alpha. |
| Accessibility | One semantics node per log row built from `LineModel.spoken()` and `LineModel.targets`, the same source the GUI uses. The canvas itself is not exposed. |
| Screens | `TtyScreen` interface over `CellBuffer`, pure and deterministic; hosted by `TtyScreenHost`. Each of the seven is a command of its own (`matrix`, `clock`, `top`…), in the TTY style only; `tty <name>` opens any of them in both styles. In the GUI style the seven names are plain words (an alias, a script or an app), `tty` and scripts with `@uses tty` are offered nowhere but run when typed in full, and the screensaver offers only `decode` (§6.1, `TtyCommands`). |
| Shaders | `RenderEffect.createRuntimeShaderEffect` on home in **both** styles, on the full-screen screens and as a live wallpaper; API 33+ only. Android 9–12 get no effect (§7.5). |
| Shipping | TTY stays a config setting (`config set home.style tty`), never in Settings and with no page on the website. Shaders have a tab of their own. |

- *Settings of one style*: `log.item-spacing` and `log.taller-taps` do nothing in the TTY style,
  which has no gap between a list's items and no line taller than a row; Settings and `config`
  leave them out there (`HomeStyles.GUI_ONLY`). `log.spacing` is one empty row there for any value
  but 0 (`HomeStyles.ttyGroupGapRows`, the maintainer's word of 24 November).
- Not in the code, in either style: a scroll thumb and a selection mode (both in
  `docs/tasks.org`). A CRT look drawn without shaders (`tty.crt`) and a frame-time watchdog for
  shaders were built and removed on 22 November.

## 1. The seam

### 1.1 Why a shared model

`buildRows` says which rows exist; it does not say what a row is made of: whether the time shows,
whether the row is the two-column or name-column form, the app grid, where the text ends and the
tables and bars start, the built-in bar, the buttons, the source, the person, whether the row is
tappable, whether it may fold, the profile tag, the unread mark. A second renderer that repeated
those decisions would drift, so they are made once, in `LineModel`. Not a full "document" (rows
already wrapped and positioned): wrapping and geometry are exactly what differs between a
proportional layout and a cell grid, and a shared layout would force one renderer's constraints on
the other.

### 1.2 The shared layer: `LineModel`

`terminal/LineModel.kt`, pure, JVM-tested (`LineModelTest` over `LogCorpus`), holds `Piece`,
`Para`, `LineModel`, `Target`, `LineOptions`, `lineModel`, `targets`, `spoken`, `markRanges` and the
spoken forms of tables, bars and stats; `TimeMode` is there too, and `Ink` is in `terminal/Ink.kt`.

- `LineModel` keeps the whole `entry: LogEntry` and has no ink of its own: the title's ink is
  `Body.Words.ink`. It has `mono` (the line aligns columns with spaces).
- `Body` is `Words(paras, ink, heading, indent, bullet, blank)`, `TwoColumns(name, desc)`,
  `NameColumns(name, desc, args, nameWidthOf)` or `AppGrid`; `Para(role, pieces, level, prefix)`
  with `Role` `TITLE`, `DETAIL`, `BODY`. `TwoColumns` and `NameColumns` keep their texts as
  `StyledText` strings. `Block` is `Text`, `Table`, `Meters`, `Stats` or `Chart`.
- `Source` is `Name(name)` or `Icon(key, name)`; `Person(name, photo, big)`;
  `Button(index, label, args, done)`.
- `Target` is `Line`, `Link`, `Button(index, label)` (a done button is not a target), `App` or
  `Fold`: everything a row can do, in reading order. Both renderers build pointer handling and
  semantics from it.
- `LineOptions(timeMode, foldLines)`: the clock format and `log.tables` are read by the renderers.

The GUI's `LogLine` takes the model (`rememberLineModel` in `ui/home/LogView.kt`), and `RichBody`
(`ui/home/RichText.kt`) draws its blocks.

### 1.3 State both styles share

`LogScroll` and `rememberLogScroll` in `ui/home/LogScroll.kt` (scroll follow, the jump-to-line
flash, loading older lines, "away from bottom"); `FoldState` and `HomeState` in
`ui/home/HomeState.kt`; `HeaderPart`, `HeaderParts` and `headerParts` in `terminal/HeaderModel.kt`
(a part has a `kind`, `text`, `ink`, `tag`, `label`, `description`, `target`, `profile`, `battery`
and `charging`; the GUI maps `kind` to its icons, TTY to text). `TerminalScreen` holds the state and
the menu and calls `GuiHome` (`ui/home/GuiHome.kt`) or `TtyHome` (`ui/tty/TtyHome.kt`); both take a
`HomeCalls` bundle of narrow callbacks. Because the state sits above both bodies, the scroll
anchor, input, focus, folds and search survive a switch of style. No composable of either style
takes the whole `TerminalViewModel`.

### 1.4 The switch

`Keys.HOME_STYLE` is `home.style` (`gui`, `tty`), applied in `TerminalScreen` through
`HomeStyle.of`, and it is in `Keys.CONFIG_ONLY`: only `config` sets it. It is `home.style`, not
`log.style`, because the style covers the header, the pinned line, the prompt, suggestions and the
key bar, not only the log. Settings' live preview passes through (`TtyHome`'s `preview`), so every
setting previews in TTY as well. The keys that exist besides it:

- `tty.suggestions`, `tty.selector`, `tty.keybar`, `tty.quick-actions`, `tty.menu`: each `gui`
  (the default: the GUI's own composable) or `tty` (on the grid), in either home style; the part
  keeps its style's place. Config only. On the GUI home the key bar and the suggestions measure a
  grid of their own (`WithTtyFrame`), and the grid's selector stays under the shader with the log.
- `screen.shader`, `screen.saver` and `screen.saver-after`.

The prompt's cursor is always a block that blinks every 530 ms while the prompt has focus, the
window has focus and home is started, and stands still when Android's animator scale is 0. `boot`
runs only as a command.

### 1.5 Packages

`terminal/tty/` may import `data/` and `terminal/`, never `ui/`. LayersTest checks it, and also
that `terminal/tty` reaches no `android.graphics` or `androidx.compose.ui` (that is what keeps the
layout JVM-testable) and that `ui/tty` reaches no `androidx.compose.material3`. Each part of home
has one `*Cells` object, and shaders have a package of their own.

```
terminal/       LineModel.kt  Ink.kt  HeaderModel.kt     shared, pure
                ScreenSaver.kt  TopFacts.kt              when the screensaver opens; what `top` reads
terminal/tty/   Cell.kt (CellStyle, CellRect)  CellWidth.kt  CellBuffer.kt (and ShapedRun)
                CellBlock.kt (CellTarget, CellBlock, BlockWriter)  BlockCache.kt
                Wrap.kt  LineLayout.kt (LogLook, GridApp)  BlockLayout.kt (Blocks)  BidiText.kt  BoxShapes.kt
                HomeCells.kt  HeaderCells.kt (and PinnedCells)  PromptCells.kt  SuggestionCells.kt
                KeyBarCells.kt  SheetCells.kt  SelectorCells.kt  BandCells.kt  Decode.kt
                screens/ TtyScreen.kt (TtyScreen, PlacedRows, TtyKey, ScreenEnv, ScreenData, TtyScreens)
                         Matrix.kt  Clock.kt  Pipes.kt  Sl.kt  Top.kt  Boot.kt  DecodeScreen.kt  LogDecode.kt
                         ShownLog.kt  ScriptScreen.kt (and FramePlayer)
ui/tty/         GridMetrics.kt  GridPainter.kt  BoxGlyphs.kt  TtyPalette.kt  TtyGrid.kt  TtyCells.kt (TtyFrame, TtyBand)
                TtyHome.kt  TtyLog.kt  TtyHeader.kt (and TtyPinned)  TtyPrompt.kt  TtySuggestions.kt
                TtyKeyBar.kt  TtySheet.kt  TtyBands.kt  TtySelector.kt  TtyScreenHost.kt  ShownLogReport.kt
                TtyShader.kt  OverShader.kt  ShaderCache.kt  LiveTilt.kt
shader/         the shaders' Model: Shaders, ShaderCatalog, ShaderMeta, ShaderScene, ShaderUniforms, ShaderParam(s),
                ParamTarget, ShaderValues, UsageValues, UsageWatch, ShaderPlay, ShaderWords, ShaderSuits,
                ShaderSafety, ShaderClock, ShaderStill, ShaderTilt, ShaderDate, ShaderPhone, ShaderStore, SharedShaders,
                ShaderOverApps, WallpaperChoice
ui/shaders/     the Shaders screen, a shader's details, a shared one's sheet, ShaderOverlay
ui/wallpaper/   ShaderWallpaper (the live wallpaper service), WallpaperState, WallpaperWriter, Picture*
script/         Screen*.kt, ScriptScreenService: scripts' own screens (§6.3)
```

`decode` in the GUI style is drawn by home's own texts (`ui/home/DecodedText.kt`).

## 2. The rendering engine

### 2.1 The choice

A `LazyColumn` of canvas-drawn blocks gives the pixels of one canvas (a block's draw code is the
same code a single canvas would run) with the scrolling, accessibility and test surface of the
GUI's log: virtualization, fling, nested scrolling with the pager, one semantics node per item, and
the `line-<id>` tags tests find. The one thing a single canvas does better, a dense buffer for
full-screen programs, is kept for screens, where there is no scrolling, selection or per-row
semantics to lose. §9 says why the other ways were not taken.

### 2.2 Cells

One dense form for everything:

- `CellStyle` is a cell's look in 32 bits: the fg ink (4 bits), the bg ink (4 bits) and the flags
  `BOLD`, `FAINT`, `ITALIC`, `UNDERLINE`, `STRIKE`, `INVERSE` and `MIRROR` (a box or block shape
  drawn flipped, for right-to-left frames). No colors, only roles.
- `CellBuffer(cols, rows)` keeps a glyph int and a style int per cell. A glyph is 0 (empty), a code
  point, `WIDE_TAIL` (the right half of a 2-cell cluster) or the negative id of a cluster of several
  code points (at most 4,096 kept; unused ones are dropped). It has `put` (a code point or text),
  `fill`, `clear`, `resize`, `copyRow`, `rowText`, `dump`, the `dirty` rows, and the `shaped` runs
  of joining scripts (`ShapedRun`).
- `CellBlock(grid: CellBuffer, targets: List<CellTarget>, foldedRows)` is a log row:
  `hit(x, y, cellW, cellH, slop)` and `dump`. `BlockWriter` builds it and mirrors it for a
  right-to-left frame. There are no images (by the decisions) and no selection (§3.4).
- Home's parts are `HomeCells(grid, spots)`: a `CellBuffer` and its tappable `Spot`s.
- A block costs `cols × rows × 8` bytes (`CellBuffer.bytes`); the log keeps 400 laid-out lines,
  under 2 MB (`LayoutPerformanceTest`).

### 2.3 Measuring: `GridMetrics` (ui/tty)

`GridMetrics(regular, bold, textSizePx, lineHeightPx)`:

- `cellW = round(paint.measureText("0"))` in whole pixels. `paint.textScaleX = cellW / advance`
  takes up the rounding, so 80 cells are exactly 80 × cellW. Both faces get their own `textScaleX`.
- `cellH = max(ceil(descent − ascent), round(log.line-height in sp → px))`, whole pixels.
  `log.line-height` therefore keeps its meaning, `font.size` too, and pinch-to-zoom keeps working
  (the columns change, the lines are laid out again).
- `line`, a box line's width, is `cellW / 8`, at least 1 px.
- Ligatures off: `paint.fontFeatureSettings = "'liga' 0, 'calt' 0"` (Fira Code, JetBrains Mono).
- A font that is not monospace still works (each glyph is centered in its cell); whether it is
  monospace is measured but not reported. The grid ignores `font.sans`, and Settings shows it as in
  the GUI style.

`TtyGrid` holds the metrics, the `TtyPalette` and the `GridPainter`; `rememberTtyGrid()` makes it
again when the font, size, line height or theme changes. `TtyFrame.of(grid, widthPx, margin)` gives
the columns and `originX` with a 12 dp margin (`GRID_MARGIN`), and every part of home reads the same
frame (`LocalTtyFrame`), so columns line up from the top of the screen to the bottom.

### 2.4 Width of a glyph: `CellWidth` (terminal/tty, pure)

Layout must give the same answer on every phone and in JVM tests, so it cannot ask a `Paint`.

- `CellWidth` (`of`, `total`, `clusters`, `clusterEnd`, `width`, `ofCodePoint`) splits text into
  grapheme clusters (Extend, ZWJ sequences, variation selectors, regional-indicator pairs, emoji
  modifiers, Hangul) and gives each 0 cells (a lone combining mark or a zero-width character), 2
  (East Asian Wide and Fullwidth, emoji presentation, flags) or 1. The marks come from
  `Character.getType` and the wide ranges from a table in the file. `CellWidthTest` (JVM).
- A tab advances to the next multiple of 8 (`Wrap.kt`).
- A wide cluster never splits across the row end: it wraps whole.
- Painting makes the glyph obey: the painter measures the cluster in the font that Android picks;
  if it is wider than its cells it is scaled down horizontally to fit, if narrower it is centered.
  So an emoji font or a CJK fallback with odd advances cannot push the next cell.
- Joining scripts (Arabic, Hebrew, Indic, Thai) must be shaped together, so their cells cannot be
  drawn one by one: their words are `ShapedRun`s, a word at a time (`BidiText.joins`), drawn with
  `drawTextRun` and fitted to their cells, stretched at most 1.5 times. Nothing inside them is
  hit-tested.

### 2.5 Layout: `LineModel` → `CellBlock` (terminal/tty, pure)

`LineLayout.layout(model, look: LogLook, time, foldOpen, marks, apps, initials, footer)` in
`terminal/tty/LineLayout.kt`, with the blocks in `Blocks` (`BlockLayout.kt`) and wrapping in
`Wrap.kt`. `LogLook` carries `cols`, `gutter`, `dim`, `boxedTables`, `foldLines`, `itemGapRows` and
`rtl`. A row is at least 16 columns wide (`MIN_COLS`).

Row frame, left to right (mirrored in RTL, §2.9):

```
│ text text text text text text text text      12:04
│ continued text
^gutter (col 0, `│` in the gutter's ink; space when log.gutter off → text starts at col 0)
  ^text from col 2                              ^time: right-aligned, DIM, only on the row's first line
```

| Model part | Cells |
|---|---|
| Gaps | Whole rows. Above a command and its output there is one empty row when `log.spacing` is anything but 0, and none at 0 (`HomeStyles.ttyGroupGapRows`; its dp are the GUI's). The row goes between the lines' blocks (`TtyLog` passes `itemGapRows = 0`). A list's items have no gap between them, whatever `log.item-spacing` says (`HomeStyles.TTY_ITEM_GAP_DP`, 0): a list prints line under line, as in a terminal. |
| Gutter | `│` in PROMPT / SCRIPT / ERROR ink (drawn by BoxGlyphs, so it is continuous down a group). |
| Words | greedy wrap at spaces to the text width; a word longer than the width breaks at a cluster; list levels indent 2 cells each with the prefix (`•`, `◦`, `3.`) hanging; a script line's title is BOLD and its body DIM on the following rows. |
| Unread | an unread script line starts with `•` (the GUI's bullet); the divider is `── 3 new since you left ──…` in bold accent, under a blank row. |
| Day | `── Tue 17 Nov ──…`, muted, under a blank row. |
| Styles | BOLD → bold face; ITALIC → italic; UNDERLINE, STRIKE → line flags; CODE → bg SURFACE; TAG → INVERSE with one padding cell each side (` done `); color role → fg ink. |
| Links | UNDERLINE + LINK ink, a `CellTarget(Link)` with one rect per wrapped piece. |
| Profile tag `[W]`, `[P]` | INVERSE in WORK / PRIVATE ink. |
| Source | always the name, muted, after the title (` · name`); no icons. |
| Time | `log.time`; at the right edge of the row's first line, shown only when at least 8 cells of text are left beside it. |
| Dimmed (`log.dim`) | FAINT flag on every cell of the block (a color blend, §5), not alpha. |
| TwoColumns / NameColumns | name column = widest name (`namecol`) or 40 % of the width, desc wraps in its own column, `args` DIM under it. |
| AppGrid | names in `ls`-style columns, a profile's tag before the name, no icons (`GridApp`). A capped grid shows its first apps, then a `+N more` row (`Target.Fold`, kept open in the log's `FoldState`); open, it shows them all and `▴ Show less`. A search's result shows them all. |
| Table (`log.tables boxed`) | `┌─┬─┐ │ │ ├─┼─┤ └─┴─┘`; header row BOLD with `╞═╪═╡` under it; right-aligned cells padded on the left. `plain`: two spaces between columns, header underlined. Widths: natural if they fit; else shrink the widest columns and wrap inside cells (a table row may be several grid rows); below 3 cells a column, the table turns into records (`header: value` lines, one blank row between rows). |
| Meter(s) | `label  start ▕████████▌       ▏ end`; label, start and end columns sized over the consecutive bars so tracks align (as the GUI does); fill in eighths; a range (`from > 0`) is drawn by geometry, so both ends have eighth precision; track ink DIM, fill ink the meter's role or PROMPT. |
| Built-in bar (`ctx.bar`) | the same track after the words, to the right edge short of the time. |
| Stats | values BOLD on one row, labels DIM under them, in equal columns; when they do not fit, the longest label is cut with … if that makes them fit (to no fewer than 10 cells, never narrower than its value), and otherwise they wrap to a second pair of rows. |
| Chart (`fmt.columns`) | a sparkline two rows tall in eighths, one cell per column (2 when there is room), newest column in PROMPT, future slots `·` DIM, labels on the row under it. |
| Buttons (`ctx.actions`) | `[ Snooze 30 min ]  [ Done ]` in PROMPT, on their own row(s); a tapped one `[✓ Done ]`, muted, the others removed. |
| Image | `[image: <file name>]`, muted, or underlined in the link color when the line opens a link. Log images have no alt text, so the name comes from the image's address. |
| Person | the initials, inverse and bold, in the color the GUI gives the avatar. |
| Fold (`log.fold`) | `▾ N more lines` (`Target.Fold`) folds only when more than two rows (`FOLD_SLACK`) would be hidden; the open form is `▴ Show less`, in the link color. A folded line's hidden rows are counted while laid out, not estimated. |
| Search | matches are inverse in the warn ink; a result has a `footer` line saying where hidden words were found. |

### 2.6 Painting: `GridPainter` (ui/tty)

`GridPainter(m, palette)` has `draw(canvas, buffer: CellBuffer, x0, y0, rowFrom, rowTo)`, used for
log rows, home's parts and screens alike, and `drawBand`, which carries the box lines of a part's
first and last rows on through the room above and below them (finger-sized sheet rows and key bar
keys). Per row: backgrounds (only cells whose bg is not BG, so `log.wallpaper` still shows
through), glyphs, then underlines and strikes. A run of ASCII in one style is one `drawText`; any
other character is squeezed or centered in its cells.

- Box drawing and blocks are drawn by `BoxGlyphs` from the shapes in `terminal/tty/BoxShapes.kt`
  (light, heavy, double, dashed, rounded and diagonal lines; eighths, quadrants, shades) and the
  header's battery, kept in the Private Use Area. Lines are centered on the cell's mid-lines and
  extended to the cell edges. This is what kitty, Alacritty and WezTerm do, for the same reason:
  font glyphs leave gaps when the line height is not the font's.
- Widths are kept per character, so a frame allocates nothing (checked by
  `LayoutPerformanceTest`).
- No bitmaps or glyph atlas: Android's text stack caches glyphs already, a theme change needs no
  invalidation of ours, and memory stays flat.
- The painter takes no selection, marks or pressed target: search marks are cells' styles, and a
  pressed target or a highlighted line is painted on the surface color by the composable that
  holds the block. Only the prompt's cursor blinks (`ui/tty/TtyPrompt.kt`, 530 ms).

### 2.7 Scrolling and the list

`TtyLog` and `TtySearchResults` (`ui/tty/TtyLog.kt`) share one list: a
`LazyColumn(reverseLayout = true)` on the GUI's list state, with the same keys and extra items (the
empty log's tips, `▴ N earlier lines · tap to show`, the day and unread dividers). Each line is a
`TtyLineRow` composable: exactly its block's height in px, the block painted in `drawBehind`,
pointer input and semantics on the same node, and a child node for each button, app and fold.
Laid-out lines are kept in a `BlockCache` of 400 (`KEPT_LINES`), keyed by the row, the `LogLook`,
the options, the fold, the marks, the time format and, for an apps grid, the installed apps;
`TtyCaches` lets them go through `LauncherApp.keepsInMemory`. A miss lays out on the spot; nothing
is laid out ahead.

The list scrolls by pixel and rests anywhere; there is no scroll thumb. "Scroll to the newest line"
is a chip over the log's bottom, centered on whole columns, with a 48 dp touch and the tag
`jump-latest` (`TtyJumpLatest` in `ui/tty/TtyBands.kt`).

### 2.8 Performance

`LayoutPerformanceTest` (JVM) lays out 5,000 corpus rows, some right to left, in under 4 s in each
direction (loose, for a busy machine), keeps the cache at 400 lines under 2 MB, and checks that
reading a block as the painter does on each frame allocates under 4 KB over 100 frames. The block
cache is registered with `LauncherApp.keepsInMemory`, so it is dropped on trim-memory like the
screen's other caches. Screens set their own rate (`matrix`, `pipes`, `sl` 30; `boot` 60; `decode`
24; `clock` 4; `top` 2 frames a second), at most 15 in battery saver. Nothing measures the cold
start or the scroll frames on a device.

### 2.9 RTL and bidi

- Direction of a paragraph: first strong character (as Compose does), via `java.text.Bidi`, which
  exists on the JVM and on Android. Only the order inside a row follows bidi; mirrored characters
  (brackets) follow it too.
- In an RTL locale the frame mirrors: gutter in the last column, time at the left edge, tables'
  first column on the right, bars filling from the right, the key bar's order reversed.
- A row of a paragraph starts at the frame's start, whatever its direction, as the GUI's one-line
  text does. `BlockWriter` keeps each wrapped row as a *unit* that moves to the other side whole,
  and turns runs of box drawing and blocks around cell by cell (`┌` ↔ `┐`; eighths with no mirror
  character get `CellStyle.MIRROR`). Home's parts are mirrored after layout (`HomeCells.mirrored`);
  their nodes keep `Modifier.offset`, which Compose already turns around in a right-to-left layout.
- The swipe directions follow `log.swipe-left` and `log.swipe-right`, as in the GUI (`LineSwipes.of`).

## 3. Interaction

### 3.1 Hit-testing

`pointer (px) → the item (the LazyColumn already routed the event to the item's node) →
CellBlock.hit → Target → the same callbacks the GUI calls` (`TtyLineCalls`):

| Target | Tap | Long press |
|---|---|---|
| `Line` | `vm.onTap(entry)` | the line's menu |
| `Link(url)` | `vm.openUrl(url)` | the line's menu |
| `Button(i)` | `vm.runLineAction(entry, i)` | the line's menu |
| `App(i)` | `vm.launchApp(app)` | `onAppLongPress(app)` |
| `Fold` | `foldState.toggle(id)` | the line's menu |

- Touch size: cells are small (a row is about 22 dp), so a tap resolves to the nearest target
  within 24 dp of the finger, preferring the one under it; a `Line` target is the whole block. The
  slop is 24 dp whatever `log.taller-taps` says: that setting is the GUI's alone.
- Press feedback: the pressed target, or the whole line, is painted on the SURFACE color (after
  80 ms). The line whose menu is open and the line a search result jumped to get SURFACE too.

### 3.2 Swipe to copy / delete

The GUI's thresholds and directions (`TtyLineRow`; `log.swipe-left` and `log.swipe-right` say what
each side does, `LineSwipes.of`). The block slides
by whole cells; the uncovered cells show `⧉ Copy` (PROMPT) or `✕ Delete` (ERROR). A delete or a
run acts past a third of the width, the others, which are easy to take back, past 32 dp
(`LineSwipe.limit` in `terminal/LineSwipes.kt`) → `vm.swipeCopy` / `vm.swipeDelete`, and the undo
row appears. Horizontal drags that a row
did not take still turn the pager.

### 3.3 Menus and sheets: `TtySheet`

`TtySheet` (`ui/tty/TtySheet.kt`, cells from `SheetCells`) is a dialog with a box at the bottom of
the screen: the line in the top border, where it came from and its link under it, then the
actions, the destructive ones last in the error color, below a rule. It renders the same
`ActionMenu` as `ActionSheet`, without icons; ↑/↓ move, Enter runs, Esc closes, a tap outside
closes. The secret prompt is `TtySecretSheet`, with a masked field (`TtyField`). They are used only
with `tty.menu tty` (a long press's menu, the pinned line's and the media line's menus, the secret
box) and `tty.quick-actions tty` (the quick actions), in either home style; by default home
shows the GUI's `ActionSheet` and dialog. Material screens (Settings, Scripts, the editor…) are not part of TTY and
stay Material 3 Expressive; `ui/tty/` calls no Material component at all, which LayersTest checks.

### 3.4 Selection and copy on the grid

There is no selection mode. Copy on the grid is the same as in the GUI: a swipe, or "Copy text" in
the long-press menu. A selection mode is in `docs/tasks.org`.

### 3.5 Search (`/`)

`LogSearcher` and `vm.search` are the GUI's. Results are `LogRow`s built with `trim = false`, shown
by `TtySearchResults` (`ui/tty/TtyLog.kt`), the same line rows plus the "found in" row. Matches:
`markRanges` (`terminal/LineModel.kt`) gives source ranges, and those cells are inverse in WARN
ink. A fold never hides a match (rows with marks do not fold). `TtySearchSummary` and
`TtyFilterBar` are one grid row each (`ui/tty/TtyBands.kt`, tags `log-search-summary`,
`log-filter`).

### 3.6 Prompt and keyboard: `TtyPrompt`

The editing engine is a `BasicTextField` on `vm.input`/`vm.onInputChange`, so IME composition,
hardware keys, `ime.suggestions`, autofill kept out (`noAutofill`), editable-text semantics and every `PromptActions`
path are the GUI's. Its own text and cursor are transparent.

`TtyPrompt` (`ui/tty/TtyPrompt.kt`, cells from `PromptCells`) draws `$ `, the text, `✕` and `⌨`
(the key bar toggle); the `$` is the quick actions target (`prompt-quick`). The text field under
the cells is as wide as its text, in the grid's font stretched to the cells (`gridTextStyle`), with
its own text, cursor and selection clear, and it is moved by whole cells to keep the cursor in
view, so the selection handles sit on the drawn text. The cursor is always a block that blinks
every 530 ms while the prompt and the window have focus and home is started; behind another app or
under a dialog it stands still. Selecting and the selection's handles are the field's own.
`prompt.height` is the row's height in dp (at least a cell); `prompt.bottom-padding` is space under
home, as in the GUI.

Where the screen's rounded bottom corners (Android 12 and newer) cut the row, the cells they would
cut at its ends, 4 dp clear included, stay empty, as the header's do at the top: the `$` and the
buttons move in by whole cells, and their targets still reach the row's ends (`HeaderCells.zones`,
`PromptCells.ends`, `ScreenCorners`). The GUI's prompt moves its `$` and ⌨ in the same way, by
pixels. Both prompts and both headers take their x on home's page (`cornerX`, `LocalHomePage`), not
in the window, so while home turns to the widgets page their ends move with the page. Keys: Enter,
↑/↓ history, Tab, Esc and Ctrl+U clear, Ctrl+L clears the screen, Ctrl+A and Ctrl+E
(`PromptKeys`). A swipe up on the row runs `gesture.swipe-up`, a swipe down `gesture.swipe-down`,
as on the header; both prompts share the detector (`promptSwipes` in `ui/home/Prompt.kt`).

### 3.7 Suggestions and the app selector

`TtySuggestionList` and `TtySuggestionStrip` (`ui/tty/TtySuggestions.kt`, cells from
`SuggestionCells`): the list's rows are `chips.height` tall at least, the Enter target has its name
inverse and `↵` at its end, the list takes at most 40 % of the screen; chips are ` $ name ` on the
surface color, one row or two (`suggestions.rows 2` and more than three chips). No icons on the
grid (`suggestions.icons` has no effect there). The app selector on the grid is `TtyRailLetters`,
`TtyRailHandle` and `TtyRailWave` (`ui/tty/TtySelector.kt`, cells from `SelectorCells`): the letters
at rest, the handle, and the letters around the thumb with the current one inverse in the accent
color; nothing is magnified. The log fades by layer alpha (`selectorFade`). Both are on the grid
only with `tty.suggestions tty` and `tty.selector tty`, in either home style; by default home
shows the GUI's list, chips and selector.

### 3.8 Header, pinned line, key bar, bands

- Header: `TtyHeader` (`ui/tty/TtyHeader.kt`, cells from `HeaderCells`): time bold, date muted,
  alarm `◷ 07:00`, todos `✓ 3` (a check mark every bundled font has), unlocks `unl 41`, network as
  its name (`wifi`, `cell`, `offline` in red), battery as a battery the painter draws over three
  cells (`BoxShapes.battery`: outline, terminal, fill to the level, a bolt in it while charging, as
  the GUI's) then `82%`, a profile as its tag inverse in its color, settings `⚙`. Parts that don't
  fit are dropped from the middle outward, and a camera cutout splits the row into zones the parts
  flow around. A cell at either end that the screen's rounded corners (Android 12 and newer) would
  cut, 4 dp clear included, stays empty (`HeaderCells.zones`, `ScreenCorners`). Each part is a node
  `header-<part>`; a swipe down runs `gesture.swipe-down`.
- Pinned line: `TtyPinned`, in the same file (cells from `PinnedCells`; whose turn it is comes from
  `rememberPinnedLine` in `ui/home/PinnedLine.kt`, for both styles): each item is its text row
  and a progress row under it (an eighth-cell `▔` bar), the dots `·●·` at the row's end; what's
  playing is its line and `⏭`. Hidden while typing.
- Key bar: `TtyKeyBar` (`ui/tty/TtyKeyBar.kt`, cells from `KeyBarCells`): each row `keybar.height`
  tall, labels centered in equal spans on the surface color, a muted `│` between keys, the pressed
  key inverse; with more keys than fit, each takes a finger's width and the row scrolls. Tags
  `keybar` (each row), `key-<name>`, `tty-keybar` (the bar). On the grid only with
  `tty.keybar tty`, in either home style.
- Bands: `TtyNotice` (`undo-row`), `TtyUpdateProgress`, `TtySearchSummary`, `TtyFilterBar`,
  `TtyDefaultHomeBand` (`default-home`), `TtyLivePreviewBand` (`live-preview`) and `TtyJumpLatest`
  (`jump-latest`), in `ui/tty/TtyBands.kt`, cells from `BandCells`.

### 3.9 The widgets page

TTY replaces only what `TerminalScreen` draws, so the pager in `MainActivity`, page turning, the
page's accessibility actions and `vm.onHomePageShown` are the GUI's. The widgets page stays the
GUI's.

## 4. Accessibility

The canvas draws nothing TalkBack can see; the semantics tree is built from the same models.

- Log row: the node has `text = spoken(time)` (so `onNodeWithText` in tests works too; an unread
  line starts with "new"), `onClick`, `onLongClick("actions")`, and custom actions from
  `LineLayout.actions`: each link, each button, the fold, Copy and Delete. Buttons, apps and the
  fold are child nodes with the GUI's click labels ("show the whole line", "fold the line"), so a
  switch or keyboard user reaches them directly. Tag `line-<id>`.
- Tables, bars, stats and charts are read as words: `LineModel.spoken` uses the GUI's wording, so
  both styles say the same sentence.
- Dividers: the day divider is a `heading()`; the unread divider reads "N new since you left".
- Home's parts: one node per spot (`SpotNode` in `ui/tty/TtyCells.kt`) with the GUI's words.
- Prompt: the transparent `BasicTextField` carries the editable-text semantics.
- Focus order is list order; the `LazyColumn` provides scroll actions and collection info.
- Font scale: `font.size` is in sp, so cells grow with the system text size.
- Screens: the host is one node with the screen's `title` ("Screensaver: …" for the screensaver)
  and an `onClick` labelled "close". The screensaver does not check for a screen reader
  (`ScreenSaver` looks at the screen, battery saver and Remove animations only). Shaders and
  one-off shaders are off with a screen reader on (§7).
- Contrast has no test of its own (§5.1).
- The parity tests: `ParityTest` (JVM) checks that the grid shows every word `spoken` says, in
  both directions, has every target the model lists where its words are, and offers the same
  actions; `TtyParityTest` (device) compares the two styles' semantics for the log and home's
  parts.

## 5. Theming

### 5.1 Palette

`TtyPalette(palette)` (`ui/tty/TtyPalette.kt`) resolves `Ink → ARGB int` once per palette change
(`colorOf`):

| Ink | From `Palette` | ANSI analogy |
|---|---|---|
| BG, SURFACE | `bg`, `surface` | black, bright black (as a background) |
| FG, DIM | `fg`, `dim` | white, bright black |
| PROMPT | `prompt` (the accent; `fmt` role `accent`) | bright green / theme accent |
| ERROR, WARN, GOOD | `error`, `warn`, `good` | red, yellow, green |
| INFO, LINK | `info`, `link` | blue, cyan |
| SCRIPT | `script` | magenta |
| PERSONAL, WORK, PRIVATE | the profile colors | — |

- There are no other colors. A script's per-name color (`scriptColor`) picks from the palette's
  roles.
- FAINT (dimmed old output) = `lerp(ink, bg, 1 − DIM_ALPHA)` (0.62, the GUI's), precomputed per
  ink: the same pixels as the GUI's alpha fade over a plain background, without a layer. Over a
  wallpaper (`log.wallpaper`) the result differs slightly from true alpha; accepted, it is what
  SGR 2 does.
- INVERSE swaps fg and bg.
- Dark and light, every built-in theme, custom themes and Material You need nothing special: they
  all arrive as a `Palette`, and `theme.always-dark` is applied before that.
- `log.wallpaper`: BG cells are not painted.
- Contrast: the palettes' own tests check some themes' contrast, not the grid's inverse pairs, and
  nothing nudges an ink for Material You or a custom theme.

## 6. Screens

### 6.1 Interface (terminal/tty/screens, pure)

`terminal/tty/screens/TtyScreen.kt`:

```kotlin
interface TtyScreen {
    val name: String
    val title: String                     // what TalkBack says
    /** Frames per second wanted; 0: only when [frame] asks. The host may give fewer. */
    val fps: Int
    val animated: Boolean                 // false for `clock`: it keeps running with Remove animations on
    fun start(env: ScreenEnv)
    fun resize(cols: Int, rows: Int)
    /** Draws into [grid]. Returns false when the program has ended (boot, sl). */
    fun frame(grid: CellBuffer, timeMs: Long, deltaMs: Long): Boolean
    val restMs: Long                      // a screen at rest says how long it needs no frame, 5 s at most
    fun resumed()
    fun still(grid: CellBuffer)           // the one frame shown with Remove animations on or when hot
    val stillEveryMs: Long
    /** True if the screen used it; otherwise the host exits and passes it on. */
    fun key(key: TtyKey): Boolean
    fun tap(col: Int, row: Int): Boolean
    fun stop()
}
```

`PlacedRows` lets a screen put each grid row at its own place (`decode`). `ScreenEnv` has `cols`,
`rows`, a `random`, a `clock`, `clock24`, `data`, `zone`, `locale`, `cellW`, `cellH` and `log` (the
lines home shows); `ScreenData` holds what `boot`, `top` and `decode` read. `TtyScreens.names` is
`matrix`, `clock`, `pipes`, `decode`, `sl`, `top`, `boot`. Screens only use `Ink`s, so every theme
works, light ones included.

| Screen | Notes |
|---|---|
| `matrix` | half-width katakana, digits and a few signs in every other column |
| `clock` | big block digits centered as drawn (a one-digit hour too) with the date, AM/PM beside them without `clock.24h` |
| `pipes` | heavy box lines, so pipes join at any font |
| `sl` | crosses once; `frame` returns false |
| `top` | Kolahal's uptime, today's unlocks, bars for the battery, free memory, Kolahal's memory and today's screen time (usage access), then the scripts by latest run with their result and next timer; read each second from `ScreenData.top` (`TopSource`, made by `terminal/TopFacts`) |
| `decode` | the log lines on home scramble and settle (`terminal/tty/Decode`); see "The lines home shows" in §6.2 |
| `boot` | `[ ok ]` lines from real startup facts, typed through `Decode` (each character passes through a few others), 0.9 s to type and 0.3 s held; only as `boot` or `tty boot` |

- Commands: in the TTY style every screen is a command of its own, sensitive, so only its whole
  name and Enter open it; `tty <name>` (`SystemCommands.tty`) opens one in either style; `tty`
  alone lists them, as `gui` lists its screens. `commands/TtyCommands.kt` holds the rule: in the GUI
  style the seven names are not commands (`CommandProcessor` sends them on to a script or an app,
  aliases of them expand), `tty` is hidden as `skill.md` is, and command scripts with `@uses tty`
  (`ScriptMeta.isScreen`) are not suggested, listed or run by instant launch. Making or renaming a
  script or alias checks the style's names (`TtyCommands.reserved`); reading them back from the
  folder or a backup checks `TtyCommands.ALWAYS_RESERVED`, which leaves the seven out, so none is
  dropped.
- Screensaver: `ScreenSaver.choices` is off and the four in the TTY style, off and `decode` in the
  GUI style, where `decode` scrambles home's own log; a stored `matrix`, `clock` or `pipes` is off
  in the GUI style (`ScreenSaver.inEffect`) and runs again with the TTY style.

### 6.2 Host and lifecycle (`ui/tty/TtyScreenHost`)

- `TtyScreenHost` (`ui/tty/TtyScreenHost.kt`) runs over home in both styles, shown from
  `vm.ttyScreen` (`TerminalUi.showTtyScreen`). Screens work in **both** home styles because the
  host only needs `GridMetrics` and the painter.
- Its loop runs under `repeatOnLifecycle(RESUMED)` with `withFrameNanos`, only while the window has
  focus and the log page is shown (`LocalTerminalShown`), and repaints the whole buffer when any
  row changed. A screen at rest says so (`TtyScreen.restMs`), and the host sleeps until then.
- It closes on a tap the screen doesn't use, Back, or a key the screen doesn't use (the typed
  character goes into the prompt, so typing is never swallowed; `q` types nothing); back within
  30 s (`RESUME_WITHIN_MS`), the same screen goes on.
- Process death: the screen is not restored (a program that was running in a terminal is gone
  after a reboot too); the log, input and scroll anchor restore.
- Battery: at most 15 frames a second in battery saver; with Remove animations on, or when the
  phone is hot (thermal status MODERATE or more), a moving screen shows one still frame and a hint
  instead of stopping. It never keeps the screen on.
- A screen shows `screen.shader` over it, and a one-off shader that plays (§7).
- Screensaver: `screen.saver` (`off`, `matrix`, `clock`, `pipes`, `decode`) and
  `screen.saver-after` (1 to 60 minutes, or 0 for 30 seconds; default 5), in Settings → Look & feel
  → Screensaver, in both styles. It opens after that long with no touch while home is resumed and
  focused, on the log page, with no sheet open and nothing typed; not in battery saver, with the
  screen off or with Remove animations on. Since the phone's own screen timeout usually comes
  first, it mostly shows on a charger or dock; that is intended. A touch or key only closes it, and
  leaving home or the page closes it at once. When it opens is `terminal/ScreenSaver.kt` (pure);
  `ScreenSaverWatch` in home runs it.
- **The lines home shows** (for `decode`): the tty home's list, for the log or a search's results,
  sets a reader on `vm.shownLog` (`ShownLogSource`) while it is on screen
  (`ui/tty/ShownLogReport`). Asked with a cell's size, it lays out the items on screen as the TTY
  log has them and says where each whole row is, in px (`ShownLog`): where the log draws it, gaps
  and scroll included. The host gives it to the screen in its own area's px (`ScreenEnv.log`), and a
  screen that is `PlacedRows` has each grid row drawn at its own place. `decode` reads it again each
  second (10 times a second at first and after a pause), so it never shows a line for longer than
  home does. In the GUI style none of this runs: the host is see-through, and home's own texts draw
  the effect (`LogDecode`, `ui/home/DecodedText.kt`) over their own layouts, so nothing moves.

### 6.3 Scripts drawing on the grid

A script with `@uses tty` draws a screen of its own with `tty.screen` (the website's API page,
Screens, is the reference).

- The script runs in its own process (`:script`), as every script does, so there is no shared
  buffer or thread to swap. Its drawing calls go to home as numbers and texts (`ScreenFrame`), and
  home puts them on its grid (`FramePlayer`), bounded in size. Home sends the next tick only after
  it got the last one's frame, so a slow script drops its own frames.
- Functions: `start(g)`, `frame(g, t, dt)`, `key(k)`, `tap(col, row)`, `resize(g)`, `stop()`. Only a
  returned `false` closes the screen. A tap or a key closes it unless the script has `tap` or `key`;
  Back always does.
- The budget is per call: 1 s (QuickJS's timeout, the Lua hook) ends the screen at once; 30 frames
  in a row over 50 ms (not less: QuickJS on a mid-range phone takes longer than that for a screen
  of cells) end it too, with an error. A call may draw 8 screens. `RunWatchdog` is told of each call.
- A screen has no limit in all (the maintainer's decision of 22 November): it runs for as long as
  home shows it. WorkManager stops a worker after about ten minutes, so the run leaves its worker
  once home shows the screen (`ScreenRuns`): the worker ends, and the same run goes on in the
  `:script` process, which home's binding to `ScriptScreenService` (`BIND_IMPORTANT`) keeps. The
  run is one coroutine from its first line to its last, so everything a run does (access, secrets,
  lines, last run, errors, one at a time) is the same code. Home keeps the binding 5 s after the
  screen closed, for the run's end; if the process goes away while the screen shows, home closes it
  and logs why.
- Nothing grows over hours: one tick out at a time, at most 256 events waiting, a frame's calls let
  go when sent, at most 500 lines a run, and the grid forgets the clusters it no longer shows.
- A script with `@uses tty` is a command only: `@every`, `@at`, `@on` and `@widget` count for
  nothing (`ScriptMeta.isScreen`), stored timers are ignored, and only a run you started opens a
  screen: not a timer, an event, a refresh, or a run another script sent.
- A style names the text's `color` and `bg`, not an `ink`, as `fmt.bar` and `status` do: role
  names only, so every theme works.

## 7. Shaders (API 33+)

- *Where it attaches*: three layers: home in the GUI style (`GuiHome`), home in the TTY style
  (`TtyHome`) and the screen host (`TtyScreenHost`). Each puts `rememberTtyShader`
  (`ui/tty/TtyShader.kt`) first in its modifier chain, so the shader covers the background too, and
  a screen shows it in either home style. A shader's sheet has home itself as its picture, drawn by
  the same code in the pages' window (`HomePicture`, `rememberPeekShader`), or the shader as the live
  wallpaper draws it (`rememberWallpaperLook`). One of the two is drawn at a time, under the theme's
  color until its shader is compiled (`ShaderPicture`, `ShownShader`). It obeys the same pauses as home,
  Battery optimization mode and React to touch. Get more draws a shared shader over a small sample
  (`rememberShaderPreview`, used by `ui/shaders/ShaderPreview.kt`), and Start from a template
  draws each template still, over a whole screen made small (`SmallShaderPreview`: the sample laid
  out at a smaller density, so the shader runs at the box's own pixels). No preview is marked in
  `ShaderSafety` or logs a line, and only the sheet's picture follows touches.
- *Files*: the Model is the `shader/` package. `ShaderMeta` (the header and the uniforms, pure),
  `ShaderCatalog` (names and the templates), `ShaderUniforms` (sets the uniforms) and
  `ShaderSafety` are there, and the Android side is `shader/Shaders.kt` (compiling, the user's
  files, turning one on and off, the log lines). The user's files are in `files/shaders/`, kept in
  step with the script folder by `script import` / `script export` and `shader reload` /
  `shader save`, so a shader is found by name without the folder. None comes with the
  app: they are installed from kolahal-scripts (`ShaderStore`, which records where each came from), or
  are the user's own. `assets/shaders/` has the templates only. `assets/shaders-1.15.zip` has the 62
  that came with Kolahal until 1.15: `ShaderBox` moves them into the user's files after an update from
  it, and a backup from then gets the ones it uses from there too.
- *Commands* (`terminal/commands/ShaderCommands.kt`): `shader` or `shader ls`, `shader <name>`
  or `use <name>`, `on`, `off`, `set`, `reset`, `follow`, `values`, `play`, `words`,
  `get` (`get --update` updates every installed one), `check`, `reload`, `edit`, `save`, `rm` (or `delete`).
  The live wallpaper's shader is `wallpaper shader <name>` (`SystemCommands.wallpaper`). `screen.shader` is a `Choice` whose list
  grows by the user's files (`Choice.added`, as `theme.name`), so it completes. `save` of a
  template's name (`ShaderCatalog.TEMPLATES`: `template-*.agsl` in `assets/shaders/`, never
  listed or used) saves a copy as the user's `my-<idea>` (`my-<idea>-2` when that is taken, also by a
  file in the script folder) and writes it into the script folder, as Add shader → Start from a
  template does (`ShaderCommands.fromTemplate`).
- *Editor*: `shader edit <name>` and Edit in a shader's sheet open its code in `ui/editor/ShaderEditor.kt`, a screen
  around the editing core the script and text editors share (`CodeEditor`), with AGSL's colors (`Syntax.AGSL`: its
  types, the word of a header line, and the names Kolahal sets) and Save and Close only. It is a
  window of its own (`ui/editor/ShaderEditorActivity.kt`), as the script editor is. Save goes through
  `Shaders.save`, so `Shaders.version` grows and home and the live wallpaper read it again, then runs
  `Shaders.check`: the message line has its problem, with the compiler's line (`Shaders.Check.line`) to go to. A
  shader that fails is saved all the same. One installed from a list keeps the record of where it came from, and counts as
  edited: it no longer updates by itself.
- *Shaders tab*: `ui/shaders/ShadersScreen.kt` (a shader's sheet in `ui/shaders/ShaderSheet.kt`,
  what a row says in `ui/shaders/ShaderPage.kt`, a shared one's sheet in `ui/shaders/SharedShaderPage.kt`), by the maintainer's
  request of 22 November. The key itself is in `Keys.CONFIG_ONLY`, on no settings page.
  What is for every shader is on Settings → Shaders (`SHADERS_CATEGORY`), which the tab's gear opens.
- *Tilt*: `ShaderTilt` (pure, JVM-tested) turns gravity into the lean: compared with a level that follows
  the phone (6 s), smoothed (0.12 s), on the screen's own sides, 1 at 30 degrees, and changed only by more
  than 0.012 and at most 30 times a second (more only for a moving shader with a higher `@fps`, which also asks the sensor for more readings), so it rests on a table. `LiveTilt` has the one sensor listener
  that all surfaces share (`TYPE_GRAVITY`, or the accelerometer steadied; `SENSOR_DELAY_GAME`, so no
  permission), registered while a surface holds it: a shader that declares `tilt`, home resumed, focused
  and on its page, and `ShaderClock.moves`. When the last lets go it eases to 0 in about 0.7 s, and then
  nothing runs: a surface that had to stop waits for a touch or a change of the battery. A still shader is
  drawn again at each change; an animated one reads the lean as it draws, and follows it only while its
  clock stands still. The preview in Settings follows it too.
- *Battery optimization mode* (`screen.shader-still`): `shader/ShaderStill.kt` says which shaders it holds (`keeps`, those that
  can be a wallpaper) and at which moment of their clock (`moment`: `@still` or 40 s, then steps of 37.3 s, 16 of them).
  `count` is the moment's number: a plugin's `shader.redraw` raises it, and it is kept, so a look or a restart doesn't
  change the picture. Home reads it when the run asks, shown or not (`LauncherApp.followShadersOfRuns`), so its first frame on
  return has it. `date` is the minute's start for what is kept still (`ShaderDate.minuteOf`), on a card too.
  The live wallpaper gets the count as `WallpaperState.redraw`. What a still shader is drawn again for
  keeps the moment, so a slider doesn't make the picture jump. No frame loop, touch or sensor runs.
- *A still scene as a picture*: a still shader, or one kept still, with `half4 scene(float2 xy)` that reads neither `content`, the touch nor
  the lean is made into two programs (`ShaderScene`, pure): one draws only the scene, into a hardware bitmap as large as
  the surface; the other is the shader with the scene read from it. `KeepScene` makes the picture 0.3 s after what it
  shows last changed (`SceneKey`), off the main thread; until then, and when anything fails, the whole shader is drawn.
  Only home and the screens do this, each surface with a picture of its own, let go when home stops.
- *Finger and battery*: `pressed` comes from the touch watcher (Initial pass, nothing consumed; a cancel
  ends it), `battery` and `charging` from `DeviceStatus`, the header's. Each draws a still shader again
  only when it changes.
- *No frame-time watchdog* (the maintainer's decision of 22 November): a slow shader is the user's
  to turn off, and a shader is proven after 10 s in front. A compile error is checked before the
  first frame, and is one log line.
- *Safe mode*: the mark is written to disk before the shader is compiled (`ShaderSafety.begin`), so
  a crash in the compiler counts. It goes when the shader has been in front for 10 s (`PROVEN_MS`:
  then it is proven, and the count of trips starts over), when the last surface stops drawing it, or
  with the process's end for a reason that isn't a crash or a hang (`ApplicationExitInfo`; an
  unknown reason counts as one). A tripped shader is not drawn until its code changes or the user
  turns a shader on again; after three trips in a row (`MAX_TRIPS`) `screen.shader` is set to off.
  What is tripped is in the crash preferences, which stay on this phone. A compile error, or a
  uniform Android refuses, is one log line (once per shader and problem) whose tap runs
  `shader check <name>`; home goes on without the effect.
  A widgets page's shader (`rememberPageShader`, on home and in Arrange widgets) has the same guard
  under marks of its own (`ShaderSafety.Mark.PAGE`: up to eight at once, one for each shader drawn
  behind a page, proven only while its page is in view), so home's mark and the pages' never take
  each other's place. One marked when Kolahal crashed or hung is tripped as home's is, with its line,
  but without counting toward `MAX_TRIPS` (one crash can find several marked behind pages),
  and kept from the pages (`pageBarred`) until the user turns a shader on, also after another shader
  trips. The Background choices in a page's options draw unmarked, as the Shaders screen does.
- *Off*: `shader off`, `config set screen.shader off`, Shaders → None, and two fingers held still
  for a second (observed on the layer itself, nothing consumed). Off with a screen reader on; with
  **Remove animations** a moving shader stands still rather than going off.

### 7.1 Where the shader attaches

One layer per surface (the top of §7), each with
`renderEffect = RenderEffect.createRuntimeShaderEffect(runtime, "content")` set through the
`shaderEffect` modifier in `ui/tty/TtyShader.kt`.

- The grid is drawn normally into the layer; the shader post-processes the layer's pixels. Nothing
  in `terminal/tty/` or the painter knows about shaders, which is the reason for this choice.
- Text is never drawn in the shader (as a data texture): that would move font fallback, shaping and
  emoji into AGSL.
- Sheets and Android's own windows (IME, dialogs) are outside the layer and stay sharp. Settings is
  a different screen and is never affected, which makes it a way out.
- Touch is not warped by a `RenderEffect`. The contract for shader authors, on the website's
  shader page: displacement inside the screen must stay under half a cell except near the corners;
  the shared `crt` obeys it.

### 7.2 Uniforms

The uniforms the host sets are `ShaderMeta.KNOWN`, set by `ShaderUniforms` only when the shader
declares them with a type of the right size; `content` is the one `shader` input every shader has, and
is required; the only other is the photo an `@image` line names (below).
Another name stays 0 (`shader check` lists those).

| Uniform | Type | Value |
|---|---|---|
| `content` | `shader` | the surface: home (either style) or a screen; the theme's background alone in the live wallpaper |
| `resolution` | `float2` | the surface's size, px |
| `cell` | `float2` | a cell's size, px |
| `grid` | `float2` | columns and rows: the grid's columns where the surface knows them, else what fits; rows that fit |
| `origin` | `float2` | where column 0 starts, px, and 0 |
| `time` | `float` | the shader's own clock, seconds; it moves only in an `@animated` shader while it may move (§7.4) |
| `progress` | `float` | 0 to 1 as a one-off shader runs (§7.7) |
| `touch` | `float2` | the last touch, px; `-1, -1` before one |
| `touchAge` | `float` | seconds since it in an `@animated` shader, 0 in a still one, 1000 before a touch |
| `pressed` | `float` | 1 while a finger is down on the surface |
| `tilt` | `float2` | the phone's lean, about -1 to 1 each way (`ShaderTilt`) |
| `battery`, `charging` | `float` | 0 to 1, and 1 while plugged in (the header's `DeviceStatus`) |
| `corner` | `float` | the radius of the screen's rounded corners, px, the largest of the four: on home and a screen `WindowInsets.getRoundedCorner` of the window when the surface is as large as the window (`WindowCorner` in `ui/tty/TtyShader.kt`, read once), else 0 (a small sample); in the live wallpaper `Display.getRoundedCorner`. It draws nothing again |
| `cutout` | `float4` | the camera's cutout at the top of the screen, px: left, top, right, bottom. On home and a screen `DisplayCutout.getBoundingRectTop` of the window's insets when the surface is as large as the window (`WindowCorner.cutout`, read again when the window's size changes), else 0; in the live wallpaper `Display.getCutout`, read with the surface's size. All 0 with no cutout at the top, as in landscape. It draws nothing again |
| `wallpaper` | `float` | 1 in the live wallpaper (§7.9), else 0 |
| `dark` | `float` | 1 for a dark theme |
| `date` | `float4` | year, month, day, seconds since midnight, local time (`ShaderDate`) |
| `bg` `surface` `fg` `dim` `accent` `error` `warn` `good` `info` `link` | `half4` | the theme's colors; with `layout(color)` through `setColorUniform`, else as four floats with alpha |
| `<image>` | `shader` | the photo an `@image <image> <label>` line asks for, in its own pixels; a transparent shader while none is chosen |
| `<image>Size` | `float2` | that photo's width and height, px; `0, 0` while none is chosen |

A parameter's uniform (§7.6) is a `float` of its own name. A list a plugin gives (`@data electrons 8`, since 1.15.0) is a
`float` array of its name and length, up to 4 lists of 1 to 64 numbers, all 0 where no plugin gives them. `half` and `float` types are both
accepted; one of these names declared as an array or with the wrong size, a second `shader` input,
or a file over 64 KB is refused before compiling (`ShaderMeta.problems`).

A shader's photo (since 1.4.0, `@requires 1.4.0`): one `@image` line per shader. It is optional unless
the line's last word is `required` (`ShaderMeta.Image.required`): an optional one draws the shader's own
look without it and stays a widget card scene; a required one (the shared `photo-frame`) is no card scene
(`StatScenes.isScene`). The user picks it with Android's photo picker in the shader's settings sheet
(`ShaderPhotoRow`); `ShaderImages` keeps one copy per shader and image in `files/shader-images/<shader>/<image>.png`,
its long side at most the screen's or 2048 px, which home and the TTY home (`TtyShader`), the live wallpaper (a
process of its own, through `WallpaperWriter` and `ShaderWallpaper`), Lab's pictures and one-offs over other apps
(`ShaderOverApps`) bind; a card's still binds none. The backup file carries the photos (`Backup`, `shaderImages`),
and one restored from it with a side over 2048 px is made smaller to 2048 (`ShaderImages.restore`); Android's cloud
backup leaves the folder out. `shader rm` removes the photos of a shader of the user's own, and keeps those of one from a list; `shader reset` keeps them.

The user-facing page, `site/src/content/docs/scripting/shaders.md`, lists the same uniforms and
types.

### 7.3 Files

- The user's `*.agsl` files come from the scripts folder (top level or `shaders/`, with
  `script import` and `shader reload`), from a picked file, and from Get more
  (the top of §7).
- The header comments read by `ShaderMeta.parse`: `@name` (or `@title`), `@description` (or
  `@desc`), `@animated` (needs a frame loop; without it the shader costs nothing while the screen
  is still), `@param` (§7.6), `@once` (§7.7), `@suits` and `@text` (§7.8), `@fps` and `@settles`
  (§7.4), and for shared shaders `@author`, `@version`, `@license`, `@requires` (the oldest
  Kolahal) and `@tags`. A `@fps` or `@settles` line that can't be read is left out with a message
  (`ShaderMeta.warnings`, shown by `shader check` and the sheet's Check), and the shader still runs.
- A compile error is a log line with the compiler's line number whose tap runs
  `shader check <name>`; a shader that fails to turn on keeps the one that was on.
- Sandbox: AGSL has no I/O, no loops over unbounded data, no access outside its inputs; it is a
  pure function of the uniforms. The only harms are unreadable output and GPU time. No `@uses` is
  needed.

### 7.4 Safety

| Guard | In the code |
|---|---|
| Crash / hang at start | The mark is written before compiling, and a shader is proven after 10 s in front (*Safe mode* at the top of §7; `shader/ShaderSafety.kt`). |
| Always-available off | (1) Shaders → None; (2) `shader off`; (3) two fingers held still for a second. |
| Battery | `ShaderClock.moves`: an `@animated` shader's time stands still in battery saver, with Remove animations on, at thermal status MODERATE or more, below 15 % (`LOW_BATTERY`) unless charging, and after 60 s without a touch (`IDLE_MS`) unless charging. It never turns off for these. |
| Idle | The frame loop (30 frames a second, `ShaderClock.FPS`, or as the header and `screen.shader-fps` say, below) runs only while home is in front, and home's own loop stops under a full-screen screen, which has its own. The phone's state is checked every 2 s while a shader moves and every second while it stands still, and not while its touch has settled (it waits for the next touch). A shader that was in front for 10 s is kept compiled (`ShaderCache`), so home shows it at once when it is composed again. |
| Accessibility | Shaders and one-off shaders are off while a screen reader is on, with no opt-in. With Remove animations on, a moving shader stands still. |
| Pace | `ShaderClock.fps` (`Pace.of(meta)`) decides for everything that draws a moving shader: home, the screens, the screensaver, the live wallpaper, plugin pages and widget scenes, one-offs and previews. While it may move, a shader is drawn `// @fps N` times a second (1 to 120, 30 without it), and never more than the setting `screen.shader-fps` says (30, 60 or 120; 60 at first), nor more than 15 on a warm phone (`WARM_FPS`). For `// @settles S` seconds after a touch (0.5 to 60, 60 without it), one that reads the touch (`touch`, `touchAge` or `pressed`) is drawn 30 times a second, or at its own `@fps` when that is more, and a touch wakes a slower loop at once. One whose only clock is `touchAge` (no `time` or `progress`) and has `@settles` is drawn only for those seconds after a touch, not before the first: it then waits for a touch, charger or not. A one-off shader (`@once`) ignores `@settles`, and without `@fps` it is drawn as often as the setting allows, on a warm phone too. |
| Frames | `ShaderPacer` (pure) picks which of the screen's frames a loop draws: the first one that comes a whole period after the last one drawn, with a small slack for frames that waver. So the frames are always the same number of refreshes apart, and never more often than asked: 60 is each frame at 60 Hz, every second one at 120, 45 a second at 90 Hz and 48 at 144; 30 is every second, third and fourth one at 60, 90 and 120 Hz. Up to about 40 a second the loop sleeps until 6 ms before its frame, so `@fps 10` wakes 10 times a second; above that it takes each of the screen's frames and skips those that aren't due, as a sleep could miss one. It counts from the last frame drawn, so a slow frame leaves no queue. `time` moves by the frames' own times, in ns (`ShaderClock.Elapsed`); a pause counts as one short step. |
| Screen rate | Only a shader that is drawn more than 30 times a second asks the screen for its rate (`ShaderClock.asks`), and only while it moves: the live wallpaper with `Surface.setFrameRate` (a fixed source, only where the switch is seamless), Kolahal's own screens with `Modifier.preferredFrameRate` and a one-off over other apps with `View.requestedFrameRate`, both from Android 15. It is a wish: the phone may keep another rate, and the pacing above fits any. |

### 7.5 Android 9–12

No AGSL before API 33, and no effect at all on Android 9–12. `shader` there says "Shaders need
Android 13 or newer" (`Shaders.NEEDS`) and lists the shaders, and nothing is drawn.

### 7.6 Parameters and the values they follow

A shader can have up to 24 parameters (`ShaderParam.MAX`), each a header line
`// @param amount 0.0..2.0 = 1.0 Amount of snow` (a range: a slider, whole numbers when no value
has a decimal point) or `// @param shape round|star = round Shape` (2 to 8 words: buttons, up to four in a row; the
uniform gets the word's place). Its value is a `float` uniform of its name; a name of `KNOWN` is
refused.

- `shader/ShaderParam.kt` reads a line; `shader/ShaderParams.kt` keeps what people set, by shader
  and name, as text (kept when a shader is updated; a value the new version can't have falls back
  to its default). Sliders and buttons are in a shader's details (`ui/shaders/ShaderParamRows.kt`: a
  parameter that follows a value has no slider, and a run of three or more that follow one series, such
  as `screen.h1`…`h8`, is one row that opens, `ui/shaders/ShaderSeries.kt`);
  `shader set`, `shader reset`. A slider being dragged changes the shader on screen at once
  (`ShaderParams.tryOut`).
- A parameter can follow a value instead (`shader follow`, or Follow in its details):
  `shader/ShaderValues.kt`. Kolahal's own are `battery` (0–100), `charging`, `day` (hours, 0–24)
  and `night` (0 by day, 1 at night, with an hour and a half of dusk and dawn), and the phone's use
  (`shader/UsageValues.kt`, pure: `unlocks`, `unlocks.usual`, `unlocks.d1`…`d7`, `screen` in minutes,
  `screen.usual`, `screen.d1`…`d7`, `screen.h1`…`h8`, `away` in minutes). `UsageWatch` works those out in
  the main process only while home's shader or the live wallpaper's follows one, or one that Settings →
  Shaders lists while it is open (`UsageWatch.list`): after an unlock
  (`UnlockCounter.unlocked`, 2 s later), when home resumes after 5 minutes or more, and every 5 minutes
  while it stays resumed; unlocks from `UnlockCounter.history`, screen time and `away` from one
  `AppUsage.read` (from today's midnight, yesterday's with `away`, and from the oldest finished day not
  kept yet, once a day). Screen time and `away` need usage access. They are kept with the scripts'
  values in `ShaderValues.given` (`setUse`, only when they changed), so they reach the live wallpaper
  in its state, and in the scripts' store under `@use`, no script's name (`keepUse`), so the next start
  begins with them rather than the sliders; what a script named `unlocks`, `screen` or `todos` gives is dropped (`ShaderValues.KEPT`).
  `todos`, how many to-dos are open, goes the same way: `UsageWatch` counts them when it reads, and alone
  after each write (`TodoStore.changes`, which a script's `todos.setDone` in `:script` and a restored backup
  raise too). Without a formula a parameter takes the count itself, in its range. The Follow
  menu lists `todos`, `unlocks`, `unlocks.usual`, `screen`, `screen.usual` and `away`, not the rows of days and
  blocks; `shader values` puts each row on one line. Scripts give more
  with `shader.give(name, value)` under an `@gives` line, named `<script>.<name>` (at most 8 a
  script, kept in a store, gone when the script is off or deleted). A number is spread over the
  parameter's range, or worked through a formula with the calculator (`battery / 20`, at most 80
  characters); a word picks the parameter's word. A header can suggest one:
  `… @follow weather.rain`. `shader values` lists them.
- On home a followed value glides to its new place in 2 s (`GLIDE_MS` in `ui/tty/TtyShader.kt`);
  a still shader is drawn again when a parameter changes.

### 7.7 One-off shaders, and words in a notification

- `// @once 6`: the shader runs once for that many seconds (1 to 10) over home and over the shader
  that is on, then goes; `progress` goes from 0 to 1 meanwhile. `shader/ShaderPlay.kt`: one plays at
  a time, another that comes meanwhile is left out, and one waits for home to be in front for 30
  minutes at most. `shader play <name> [seconds]` starts one, and so does a script's
  `shader.play` (from `:script`, through a store home reads). It is drawn by `rememberPlayedShader`
  / `rememberPlayedOnHome` (`ui/tty/TtyShader.kt`) on home, or on a full-screen screen when one is
  open. It is marked in `ShaderSafety` while it plays, as home's shader is (`LoadedShader.play`,
  `ArmWhileShown`): one that was playing when Kolahal crashed or hung is turned off at the next start
  and isn't played until its code changes or a shader is turned on. It is not
  played in battery saver, with Remove animations on, when hot or low on battery, or with a screen
  reader on. `hearts`, its six variations (`hearts-fountain` … `hearts-bounce`), `pulse` and the six made of light (`comet` … `northern-lights`) are the ones in kolahal-scripts.
- Words that play one: `shader/ShaderWords.kt` keeps, per shader, words with commas between (at most
  200 characters), set in its details or with `shader words <name> <words>|off`. Kolahal's own
  notification listener asks it for each notification (whole words, any case, in the title or
  text); notifications from the private space are left out. It needs notification access, not a
  script. The words of a shader that was removed stay (Undo brings it back), but don't play it.

### 7.8 Ratings

`// @suits dark good, light fair, wallpaper poor` (`shader/ShaderSuits.kt`): how well a shader
works over a dark theme, a light one and a page the phone's wallpaper shows through, each `good`,
`fair` or `poor`, as its author says. A shader's details show them, and the Shaders screen's
filters use them. Turning on a shader that is poor over a wallpaper while more than 20 % of the
wallpaper shows (`log.wallpaper`, `WALLPAPER_SHOWS`) gives a warning; it is turned on anyway.
`// @text` says a shader works on text (`crt`, `lcd`, `eink`, `foil`, `riso`), so it can't be a
wallpaper.

### 7.9 The live wallpaper

A shader can be the phone's live wallpaper, apart from `screen.shader`: `wallpaper shader <name>`
or Set as wallpaper in its details; `wallpaper` alone says what the home and lock screens show
(`WallpaperChoice.shown`, `terminal/commands/WallpaperStatus.kt`). `shader/WallpaperChoice.kt` keeps the choice (default `pond`,
for someone who picks Kolahal in Android's own list) and opens Android's live wallpaper preview the
first time. Not a one-off and not an `@text` shader; Android 13 and newer.

- The service is `ui/wallpaper/ShaderWallpaper.kt`, in a process of its own (`:wallpaper` in the
  manifest), so a shader that crashes it doesn't take home along. Home writes all it needs
  (`WallpaperState`: the code, the parameters, what they follow and the formulas, the values
  scripts gave and those of the phone's use (§7.6), the theme's colors dark and light,
  `theme.always-dark`, the cell size) to a file,
  whenever one of them changes (`WallpaperWriter`, started from `MainActivity`).
- It draws over a page of the theme's color (`wallpaper` is 1), only while it is visible; a moving
  shader follows `ShaderClock.moves` at its header's pace under the user's maximum (`ShaderClock.fps`,
  §7.4), a still one is drawn when something it shows changes. A followed parameter glides with a 0.6 s time constant (`GLIDE_S`), not home's 2 s.
- Home covers it on a page that lets none of it through while the window still shows the wallpaper for another page
  (`log.wallpaper`, `widgets.wallpaper`): `CoverWallpaper` tells the engine with `sendWallpaperCommand`, and it stops
  until home says otherwise or is left (`WallpaperSight`, pure). The window's flag stays, as changing it lays home out again.
- Its own guard (`WallpaperGuard`): a shader that was started and not proven (10 s) in three processes
  in a row (`MAX_TRIES`) is not tried again until its code changes or the user sets it again
  (`WallpaperChoice.set`, which `WallpaperState.again` tells the wallpaper); the page shows alone. The guard's file says
  that it was given up, and home says so once in the log (`WallpaperChoice.look`, when home shows). A process
  counts a shader once, however many engines Android makes for it (the preview, the picker's pictures).
- It reads `state.json` itself, not through `AtomicFile`, whose read deletes home's write in progress.
- On Android 14 and newer it can be the lock screen's alone: `WallpaperChoice.isWallpaper` asks for
  both screens.

### 7.10 Tilt

See *Tilt* at the top of §7: `shader/ShaderTilt.kt` (pure) and `ui/tty/LiveTilt.kt` (the one
sensor listener). Shaders that declare `tilt`: `foil`, `mountains`, `night`, `snowfall`. "Uses
tilt" shows on the Shaders screen and in Get more (an optional `tilt` in the sources'
index).

## 8. Testing

### 8.1 JVM

`CellWidthTest`, `CellBufferTest`, `BoxShapesTest`, `LineLayoutTest` (dumps checked in the test),
`BidiLayoutTest`, `HomeCellsTest` (header, pinned line, prompt, suggestions, chips, key bar, sheets,
bands, selector cells), `ParityTest` (§8.2), `LayoutPerformanceTest` (§2.8), `DecodeTest`,
`ScreensTest` (seeded `Random`, set clock), `TopScreenTest`, `screens/DecodeScreenTest`,
`screens/LogDecodeTest`, `screens/ScriptScreenTest`, `LineModelTest` over `LogCorpus`
(`terminal/`), `ScreenSaverTest`, `TtyPartsTest`, LayersTest's two assertions, and for shaders
`ShaderMetaTest`, `ShaderParamTest`, `ShaderValuesTest`, `UsageValuesTest`, `ShaderPlayTest`,
`ShaderWordsTest`, `ShaderStillTest`, `ShaderSafetyTest`, `ShaderClockTest`, `ShaderDateTest`, `ShaderTiltTest`,
`ShaderCatalogTest`, `SharedShadersTest` and `WallpaperStateTest`.

### 8.2 Keeping the two renderers from drifting

Two renderers make every log feature cost twice; these keep the second copy honest.

1. One `LineModel`: both renderers `when` over the sealed `Body` and `Block` types with no `else`,
   so a new kind of block does not compile until both draw it.
2. One corpus: `LogCorpus` (in the JVM tests, in their `terminal` package: one `LogEntry` per
   context key and per `fmt.*` function).
3. `ParityTest` (JVM) checks the grid against the model for every corpus row at 32, 40 and 80
   columns, in both directions; `TtyParityTest` (device) composes home in both styles and compares
   the log's and home's parts' semantics (text, click and long click, actions), lines right to left,
   and state across recreation (`StateRestorationTester`). Neither performs the actions to compare
   callbacks.

### 8.3 Device tests

The TTY style has suites of its own: `TtyLogTest` (the lines on the grid, a switch without a
restart, fold, swipe copy), `TtyHomeTest` (prompt, suggestions, chips, sheets, quick actions,
selector, header, key bar, and each `tty.*` part in both values), `TtyParityTest` (§8.2),
`HomeDecodeTest`, `HomeScreensaverTest`, `ScriptScreenHomeTest`, and `TtyShaderTest` (shared
shaders compile; drawn over home in both styles and over a screen; off; one-off shaders, and none in
battery saver; a broken shader logs and draws nothing; a wrong uniform is caught first; a tripped
shader stays off; two fingers; Android older than 13; the motion sensor read only when needed; a
press redraws a still shader), which checks pixels with `captureToImage()`. The GUI's home suites
have no `home.style` parameter, and there is no `AccessibilityChecks` on the TTY tests.

## 9. What not to do

| Approach | Why not |
|---|---|
| A "terminal skin": the GUI's composables with a monospace font, square corners and flat chips | It is the degraded skin the maintainer ruled out. Compose `Text` cannot hold a grid: fallback fonts and emoji have their own advances, ligatures merge cells, box-drawing glyphs gap at any line height other than the font's, and tables would still be laid out in pixels. |
| One canvas for the whole home with hand-written scrolling | Re-implements virtualization, fling, overscroll, nested scrolling with the pager, scroll semantics and item keys, and breaks every test that finds `line-<id>`. Gives no pixel the chosen design cannot produce. Kept only for full-screen screens. |
| A custom `View` / `SurfaceView` / OpenGL glyph atlas | `SurfaceView` cannot take a `RenderEffect`, is opaque to the wallpaper setting and to Compose's semantics; an atlas duplicates Android's glyph cache and needs its own shaping and fallback. The log is not redrawn fast enough to need it. |
| A real terminal emulator (VT parser, PTY, a Termux-style view) fed with ANSI text | The log is structured data with actions, not a byte stream. Flattening `LogEntry` to escape codes throws away taps, long-press actions, links, folds and semantics, then has to smuggle them back. |
| `StyledText` → ANSI string → cells | Same loss, smaller. `LineModel` → cells keeps targets and source offsets. |
| Per-cell composables, or a `Text` per row | Thousands of nodes; no control over glyph placement. |
| A separate activity or view model for TTY | Forks state (history, undo, search, pinned turns) and makes live switching impossible. |
| Sharing a wrapped, positioned "document" between the renderers | Wrapping is the part that differs; one of the renderers would get the other's line breaks. Share what a row *is*, not where its glyphs go. |
| Mode-specific script API (`fmt.ttyTable`, a flag telling scripts the mode) | A script must not know or care. `fmt.*` means the same; only screens (`tty.screen`) are grid-specific, and they work in both styles. |
| Letting cells carry arbitrary RGB | Breaks "colors only from the theme's roles", light themes and contrast. |
| Fractional-row gaps to match `log.spacing` in dp | One half row and it is no longer a grid. The gaps are whole rows: one empty row above a group unless `log.spacing` is 0, none between a list's items. |
| Dimming with layer alpha | Needs an offscreen layer per dimmed row (the GUI already works around this with `DIMMED_BY_PART`); a color blend is free and is how terminals do faint text. |
| Text drawn in the shader | See §7.1. |
| TTY in Settings | A half-converted home under the name "TTY" is the compromise; TTY stays a config key (the decisions). |
| A blur or bloom library, or OpenGL, for shaders on Android 9–12 | A second rendering path to maintain for a decorative effect; Android 9–12 get no effect. |
