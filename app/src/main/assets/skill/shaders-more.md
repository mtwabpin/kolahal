### Where a shader runs

- **Over home**: `shader <name>`. It covers the whole home page in both home styles, cards and background included, and the full-screen screens (`tty top`, a plugin's screen, the screensaver). Without `@text`, home's app selector is drawn over its picture; with `@text` it covers the selector too. A shader that is neither `@text` nor `@once` is a scene: while it is on, the phone's wallpaper doesn't show behind home, so its `wallpaper` rating in `@suits` counts only for `@text` shaders and one-offs. `shader <name>` refuses a one-off.
- **The live wallpaper**: `wallpaper shader <name>`. Refused for a one-off and for a `@text` shader. `content` is one flat color, the theme's `bg`, with no text. A compile error there shows the plain background and logs nothing: try a shader over home first.
- **A one-off**: `shader play <name> [seconds]`, a plugin's `shader.play`, the Shaders screen, or a notification with words set by `shader words <name> Alex, picnic`. One plays at a time. It is drawn over the shader that is on, so its `content` already holds that shader's picture. It draws at the display's rate, and `@fps` and `@settles` don't count for it. It doesn't play in battery saver, with Remove animations on, on a hot phone, or under 15 % battery.
- **Over other apps**: a one-off rated `@suits apps good` (or `fair`) plays over the app in front when a notification's words start it, if the user turned that on and allowed Display over other apps, in a build that can. There `content` is clear (all 0): return only what you draw, premultiplied. `touch`, `pressed` and `tilt` stay as before a touch. `shader play` and `shader.play` play over home only.
- Not the screensaver: it is one of Kolahal's screens, and the shader over home draws over it.

`shader save template-empty` makes a shader to start from; the other templates are `template-tint`, `template-scene`, `template-moving`, `template-touch`, `template-value` and `template-once`. `shader check <name>` says whether it compiles, the uniforms Kolahal sets, how it read `@image`, its parameters, how often it draws, and any uniform that stays 0.

### How Kolahal sets the uniforms

- `time` pauses in battery saver, with Remove animations on, on a hot phone, under 15 % battery and after 60 s without a touch (these two not while charging).
- `progress` is 0 in anything but a one-off.
- `touchAge` counts up only with `@animated`; a still shader sees 0 after a touch.
- With `screen.shader-touch` off, no touch reaches a shader: `touch`, `touchAge` and `pressed` stay as before the first touch, and one whose only clock is `touchAge` stands still.
- With `screen.shader-still` on, an `@animated` shader is one frame: `time` holds a moment (40, or the header's `@still`, 0 to 120, plus steps up to about 10 minutes), and `touch` and `tilt` are as without any. It is drawn again when a parameter, the theme, `battery` or the minute of `date` changes.
- `cell`, `grid` and `origin` match the text only in the TTY style. In the GUI style, as the wallpaper and on screens, they come from the TTY font's cell, with the grid centered: use them for sizes, not to line things up with text.
- `dark` over home is 1 when the theme's background is darker than its text. `accent` is the prompt's color.
- `tilt` is smoothed, and "level" follows how the phone is held over about 6 seconds: a lean held still goes back to 0. It is 0 while the clock is stopped.
- `turn` grows to the right and down with the finger; the screen's width is half a turn. Use `sin(turn.x)` and `cos(turn.x)`, as `turn.x` steps from π to -π, and make the shader look complete at `0, 0`. Touch switched off doesn't stop it.
- `corner` and `cutout` are 0 on anything smaller than the screen, such as a preview.
- A still shader is drawn again on a touch, too.

### Parameters, more

- People change them in its details or with `shader set <name> <param> <value>`.
- `// @param fade 0.0..1.0 = 1.0 Fade toward the newest lines`, with exactly this title and range, is the user's setting for all shaders (`screen.shader-fade`): 1 gives way low on the screen, where the newest lines are, 0 fills it to the bottom. The setting applies on home and the full-screen screens, where the log is; elsewhere, such as behind a widgets page or on a card, the shader has its default.

To follow a value, end the line with `@follow <value>` (or a formula such as `@follow battery / 20`), and the parameter follows it until the user picks another. A number from Kolahal is spread over the range (a full battery is `max`); a formula's result is the value itself, kept in the range.

| Value | What it is |
| --- | --- |
| `battery` | 0 to 100 |
| `charging` | 0, or 1 while plugged in |
| `day` | time in hours, 0 to 24 |
| `night` | 0 by day, 1 at night, with dusk and dawn |
| `todos` | open todos, not spread: 3 is 3 |
| `unlocks` | today's unlocks (100 is a parameter's most) |
| `unlocks.usual` | today's unlocks against a usual day: 0 none, 1 as many, 2 at most |
| `screen` | today's screen time in minutes (480 is the most) |
| `screen.usual` | screen time, as `unlocks.usual` |
| `away` | minutes locked before the last unlock (240 is the most) |
| `unlocks.d1` … `unlocks.d7` | each of the last 7 days' unlocks, `d7` today, 0 to 1 (1: the busiest day) |
| `screen.d1` … `screen.d7` | the same for screen time |
| `screen.h1` … `screen.h8` | each three hours of today from midnight, 0 to 1: the part with the screen on |
| `<plugin>.<name>` | what a plugin gives with `shader.give` (`weather.rain`) |

Screen time and `away` need usage access (`allow usage`).

- A name is a letter or `_`, then up to 39 letters, digits or `_`. Without a title, the name is the title, `_` as spaces.
- A range needs its minimum under its maximum.
- A choice word starts with a letter or digit and has at most 20 characters; no two are the same in any case; the default is one of them written exactly.
- A `@follow` that can't be read is left out without a word. A formula can say `value` for the value it follows; its result is whole for a whole-number slider. A followed parameter glides to a new value over 2 seconds.

### A photo

`// @image photo Photo` (one per shader) gives it a photo the user picks in its settings. `photo` is in the photo's own pixels: sample `photo.eval(float2(u, v) * photoSize)` for `u`, `v` from 0 to 1. With none chosen, `photoSize` is `0, 0` and `photo` is clear.

- Optional (the default): without a photo, draw the shader's own look in the theme's colors. A widget card draws it so, as a scene.
- `// @image photo Photo required` (a last word `required`, not part of the label): it means little without one, as a frame. Draw an empty state; it is no card scene.

### What Kolahal refuses, and what it says

Before the compiler, `problems` stop a shader. The editor shows **Saved · can't be used:** and the problem, with its line; home logs "Shader <name> can't be used" once. The texts:

- `the file is larger than 64 KB`
- `it needs 'uniform shader content;', the surface it draws over`
- `'img': the only shader inputs are content and a photo's ('// @image img Photo')` (another `uniform shader`)
- `'@image photo' needs 'uniform shader photo;', the photo` (and `needs 'uniform float2 photoSize;', its size`)
- `'resolution' must be a float2, not float` (a known uniform of another type, or an array)
- `it has 25 parameters, and can have 24` (Kolahal before 1.3.0: `it has 9 parameters, and can have 8`)
- `'@param …' can't be read: write '@param amount 0.0..2.0 = 1.0 Title' or '@param shape a|b = a Title'`
- `'time' can't be a parameter: Kolahal sets it`
- `the parameter 'amount' is there twice`
- `the parameter 'amount' needs 'uniform float amount;'`
- `'@data …' can't be read: write '@data electrons 8', a name that Kolahal doesn't set and 1 to 64 numbers`
- `'@data electrons' needs 'uniform float electrons[8];'`
- `it has 5 @data lines, and can have 4`

These lines are left out, and the shader still works: `@fps` that isn't a whole number from 1 to 120, `@settles` that isn't 0.5 to 60. A `@once` that isn't a number makes no one-off; one outside 1 to 10 is brought into that range. `@once` makes it animated by itself. Words in `@suits` it can't read are left out. So is an `@image` that names a uniform Kolahal sets, and a second `@image`.

Kolahal turns a shader off at the next start if Kolahal stopped or hung while it was on in its first 10 seconds, and after three such times turns `screen.shader` off. Two fingers held still for a second turn a shader off.

### Mistakes to avoid

- Reading more than a few pixels around each one: it is slow. Moving pixels more than half a cell: a tap would miss what it shows.
- For noise, use the hash that Kolahal's shaders use: `float hash(float2 p) { float3 q = fract(float3(p.xyx) * 0.1031); q += dot(q, q.yzx + 33.33); return fract((q.x + q.y) * q.z); }`.
- Writing GLSL or Shadertoy code: `void main()`, `gl_FragCoord`, `fragColor`, `iTime`, `iResolution`, `texture(...)`, `sampler2D`. The entry point is `half4 main(float2 xy)`, the input is `content.eval(xy)`, and the uniforms are the ones in the table: any other name stays 0.
- Forms other than those under "Writing AGSL that compiles", above all a whole number in float math (`2` for `2.0`) and `%` for `mod()`.
- Using `time` without `@animated` (it stands still), or for the time of day (use `date`).
- A one-off that doesn't give back `here` when `progress` is 0 and 1: it jumps on and off.
- Forgetting premultiplied alpha: mix a color in as `color * amount` with `amount` as its alpha, as the examples do; returning alpha 1 makes a wallpaper or the page behind it opaque.
- Fixed colors such as `half4(1.0, 0.0, 0.0, 1.0)` instead of the theme's color uniforms, or the same strength on a light theme as on a dark one.
- Painting over text, icons and pictures in a scene: use the whole test under "Behind the text".
- Moving pixels far from where they are, or looking at hundreds of pixels around each one.
- Declaring `@text` for a scene that draws only on the page: it then can't be the wallpaper.
