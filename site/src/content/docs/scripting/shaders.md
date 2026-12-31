---
title: Shaders
description: AGSL shaders over home and the full-screen screens, how to get them, how to write and add your own, and how to turn one off.
---

A shader is a small program that the phone's graphics chip runs for every pixel. Kolahal can draw
one over home and the [full-screen screens](/reference/commands/#screens), such as `top` and
`decode`. Settings, menus and the keyboard stay as they are. The widgets pages stay as they are too,
unless you give a page a shader of its own as its [background](/guides/widgets/#a-pages-background),
behind its widgets. Shaders are written in AGSL, Android's version of GLSL.

Shaders need **Android 13 or newer**.

No shader comes with Kolahal. [Get shaders](#getting-shaders) has them, or type `shader get rain`. The [shader gallery](/shaders/)
shows them all in your browser. If you updated from 1.15.0 or older, the shaders that came with it are installed, and stay
until you uninstall them.

## Turning a shader on

Open the **Shaders** tab and tap a shader for its details, then **Use** at the bottom. It is checked first: if it
doesn't compile, the one that is on stays, and its row says why. In the details of the one in use, **Turn off** turns
shaders off.

The search button, over **Add shader**, opens a search field at the bottom that looks in names, descriptions and tags. The chips
at the top of the list keep the shaders that work well in a
[dark theme, a light one or over a wallpaper](#what-it-works-well-over), are still or animated, use tilt, can be adjusted, are one-off or are yours.
Yours, the installed ones and the one-offs are in alphabetical order. **Show all** clears the search and the chips.

What is for every shader is in **Settings → Shaders**; the gear at the top of the **Shaders** tab opens it too.

**Fade toward the newest lines** says how much a shader's picture gives way low on the screen, where the newest lines are.
At 0 it goes down to the bottom. It applies on home and the full-screen screens, where the log is.
`config set screen.shader-fade 0` does the same.

**React to touch** is on at first: ripples start where you tap, and lights gather near your finger.
Turn it off and no shader changes with a touch, on home, the screens or the
[live wallpaper](#as-a-live-wallpaper). `config set screen.shader-touch off` does the same.

**Battery optimization mode** is off at first. With it on, shaders don't animate: see
[Battery optimization mode](#battery-optimization-mode).

Each row shows what the shader looks like and what it is: in use, yours or from a
[source you added](#getting-shaders), animated, using [tilt](#tilt-and-power), edited, turned off (and why),
or with an update. Tap a row for its details: your own home with that shader, over the whole screen, and a panel with what you
can change in it. It isn't turned on until you tap **Use** at the bottom of the panel (**Turn off** for the one in use, **Play**
for a [one-off](#one-off-shaders)), beside **Edit**.

- **Home** and **Wallpaper** at the top of the panel switch between home with the shader and the shader as your phone's
  wallpaper. A shader that can't be a wallpaper has no switch.
- Pull the panel up, or tap its handle, for the rest: what the shader is and what it works well over, **Check**, **Share**,
  **Save to folder**, **Uninstall**, its version, author and license, and **Update** when there is one.
- While you drag a slider, only that slider stays. Tap the picture to hide the panel; tap again or go back to show it.
- Swipe left or right on the picture for the other shaders.
- With the phone on its side the panel is at the right. In split screen, the details have a small picture of the whole screen
  beside or above the controls.
- With a screen reader on, **Hide the panel** and **Show the panel** are buttons.

- Some take a [photo](#a-photo) you pick: its row, over the parameters, has **Choose…**, which opens Android's photo
  picker, and **Remove**. Until you choose one it says **Theme colors**, or **No photo yet** for `photo-frame`.
- Some shaders have **parameters**, such as the amount of snow: sliders on the panel, and the picture follows them as you
  drag. To type a number instead, long-press the parameter's name or its value. **Reset**, at the end of the **Parameters**
  heading, sets them all to their defaults; it shows once one differs.
- A parameter that [follows a value](#values-to-follow) is one line: what it follows, its value and a thin bar for it.
  Its slider comes back when you pick **Nothing** in its **Follow** menu.
- Parameters that follow a row of values, such as the eight parts of today's screen time in `seismograph`, are one row
  with a small chart of their values. Tap it to show or hide each of them. There, a parameter's **Follow** button is
  its link icon: hold it to see what it follows.
- **Check** compiles it and says which [uniforms](#uniforms) it uses.
- **Save to folder** writes its file into the plugin folder, to edit it there, and **Share** passes its code on.
- **Update** brings a newer version of a shared shader.
- **Uninstall** takes away one you installed, and turns it off first if it is in use. **Undo** brings it back. What you set for
  it is kept for when you install it again. One you edited asks first, as your changes would be lost.
- **Remove** deletes one of yours. **Undo** brings it back.

**Uninstall all**, under **More options** at the top of the tab, asks once and leaves the shaders in use, those that one of your plugins,
aliases or gestures names, the ones you edited and your own.

When something uses a shader that isn't installed, such as a widgets page or a plugin's card, it is drawn without it. The tab
then has **Shaders that aren't installed**, with their names. Tap it to get them.

Or type:

| Command | What it does |
| --- | --- |
| `shader` | lists the installed shaders; a tap on one turns it on |
| `shader <name>` | turns it on. If it isn't installed, a line says so, and a tap on it gets it and turns it on |
| `shader off` | turns shaders off |
| `shader play <name>` | plays a [one-off shader](#one-off-shaders) once |
| `shader words <name> <words>` | plays it when a notification has one of the words. `off` ends it |
| `shader on` | turns the last one on again |
| `shader set <name>` | a shader's parameters and what they can be, and its photo when it takes one |
| `shader set <name> <parameter> <value>` | changes one: `shader set snowfall amount 1.5` |
| `shader set <name> photo none` | removes the shader's [photo](#a-photo). Choose one in its details |
| `shader follow <name> <parameter> <value>` | makes one [follow a value](#values-to-follow): `shader follow rain amount weather.rain`, or a formula: `shader follow dunes camels battery / 20`. `off` ends it |
| `shader values` | the values there are to follow |
| `shader reset <name>` | resets its parameters to their defaults |

The setting behind them is [`screen.shader`](/reference/config/#screens). These are some of those in Get shaders. The ones marked "moves" are drawn again and again; the others cost
nothing while the screen is still.

| Name | What it looks like |
| --- | --- |
| `crt` | an old CRT monitor: curved glass, scanlines, a glow and a little color fringe |
| `lcd` | an old handheld's display: small square pixels, and text casts a shadow on the back |
| `eink` | an e-reader's page: matte, nearly without color, with flat areas in a dither pattern |
| `paper` | uncoated paper: a fine grain and fibres, and ink that soaks in a little |
| `riso` | a stencil print: a second impression of the text in the accent color, a little off register |
| `graph` | squared paper behind the text |
| `foil` | plain text stamped in foil: bands of the theme's colors that slide with your finger and as the phone leans |
| `lamp` | a soft pool of light where you last touched, and the rest of the page a little dimmer |
| `dusk` | a sky behind the text that follows the phone's clock: night, dawn, daylight and dusk, with a few stars at night on a dark theme. The stars can be changed |
| `frost` | ice grows in from the edges and corners, and melts under your finger. The amount of ice, and how bright its needles are, can be changed |
| `mountains` | flat mountain ridges in mist, after woodblock prints. They breathe slowly, follow the hour, and shift a little as the phone leans. The number of birds can be changed. It moves |
| `pond` | a still pond under far hills, after woodblock prints, with rings of rain and a path of light. It follows the hour. The number of birds can be changed. It moves |
| `dunes` | a long dune after woodblock prints, with ranges of dunes and far mesas behind it, and a caravan that climbs it once an hour. It follows the hour, and a wider screen shows more of the desert. The number of camels can be changed. It stands still, drawn again once a minute |
| `blossom` | a branch of cherry blossom reaching in from the top, over far hills in haze, with petals drifting down. It follows the hour. It moves |
| `rain` | a calm rain in a soft light that follows the hour, with far curtains of rain, mist and small splashes along the bottom; a touch holds it off. With a photo you pick, it rains in front of it. Its amount and speed, and how much the photo fades, can be changed. It moves |
| `snowfall` | snow falls behind the text and drifts as the phone leans; a touch blows it away. With a photo you pick, it falls over the photo. Its amount and size, and how much the photo fades, can be changed. It moves |
| `flurries` | small, crisp flakes fall and wander slowly behind the text, and dim with the hour. With a photo you pick, they fall over the photo. Their amount, and how much the photo fades, can be changed. It moves |
| `leaf-fall` | a few orange, gold and rust leaves turn as they drift down, and dim with the hour. With a photo you pick, they fall over the photo. Their number, and how much the photo fades, can be changed. It moves |
| `cherry-fall` | cherry blossom petals and a few whole flowers turn as they drift down, fallen ones lie gathered along the bottom, and they dim with the hour. With a photo you pick, they fall over the photo. The number of petals, the height of the fallen ones and how much the photo fades can be changed. It moves |
| `aurora` | curtains of northern lights in the top of the screen, behind the text. It moves |
| `night` | stars that twinkle slowly and shift a little as the phone leans, and a meteor now and then; on a light theme, an engraved star chart. Their number can be changed. It moves |
| `fireflies` | small lights wander behind the text, and a touch draws them near; on a light theme, soft motes in the sun. Their number can be changed. It moves |
| `meadow` | a meadow of tall grass under low hills and a line of trees, at dusk, with fireflies that rise from the grass and glow on and off; on a light theme it is morning, and seeds drift in the sun. It moves |
| `woods` | tall trunks at a wood's edge in mist, with leaves in the top corners and grass below. At night fireflies drift between the trunks and glow on and off; on a light theme it is morning, and motes drift in shafts of sun. It moves |
| `trails` | fireflies over a dark hill and tall grass as a long exposure shows them: looping trails of soft dashes that travel slowly along their paths; on a light theme, a pale morning with seeds drifting over the land. It moves |
| `starry` | a still night sky as a long look up shows it: hundreds of faint stars, a few bright ones with a small glow, and a small cluster; on a light theme, the same sky as a photographic negative in ink dots. The number of stars can be changed. With sky set to black, a dark theme's sky is pure black, for AMOLED screens. It stands still |
| `plant-shadow` | sunlight from a window on a plain wall, with the soft shadow of a potted plant in it. It follows the hour, and at night it is moonlight. How far the plant has grown can be changed. It stands still |
| `stained-glass` | a tall window of stained glass in the theme's colors, in a stone hall, and the colored light it lays on the floor. The patch turns and stretches with the hour, and the moon lays a faint one at night. How clear the sky is can be changed. It stands still |
| `paper-boats` | folded paper boats on a still canal beside an old stone quay, one for each open todo, seven at most; when one is done, the farthest boat drifts away into the haze. It follows the hour and your open todos. It moves |
| `lighthouse` | a harbor lighthouse at the end of a stone pier: at night its beam turns through the haze over open sea, by day its red bands stand as high as the lamp is strong, under slow clouds. It follows the hour and your battery. The lamp and the speed can be changed. It moves |
| `clockwork` | a clockmaker's bench seen from above: a brass gear train, geared as a real clock's, ticks once a second. A hand on the largest wheel points at the hour, and one on the smallest at the seconds. The mainspring is wound as tight as the battery is full. It moves |
| `koi` | koi seen from above among lily pads and a lotus bud: one shy fish after a short while away from the phone, three in open water after a night. It follows the hour. The speed can be changed. It moves |
| `rain-valley` | a wooded valley in the rain: slanting curtains of it drift between the ridges, hiding them and showing them again, over a small house with one lit window. It follows the hour. The amount of rain, down to a clear sky with mist, and the speed can be changed. It moves |
| `rain-eaves` | rain from an old roof's edge: drops gather, let go and ring in a stone basin under a maple branch; a downpour pours in threads. It follows the hour. The amount of rain and the speed can be changed. It moves |
| `mandala` | a temple mandala, turning slowly behind the text: a red bindu, a yantra of nine triangles loosely after the Sri Yantra, a small lotus, a ring of beads, a large lotus of two layers and filigree, each ring turning its own way, before a larger silhouette of itself. The speed, its place from top to bottom, the glow, the detail, how much color the petals have and the silhouette's size can be changed; its colors follow the theme or are one of four fixed sets (`temple`, `rangoli`, `diya`, `haldi`), or come from a photo you pick, which wins over both. It moves |
| `contour` | the contour lines of a map, slowly changing; a touch raises a hill. The shading on the hills can be changed. It moves |
| `hearts` | a [one-off](#one-off-shaders): hearts rise from the bottom of the screen, sway and fade. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `hearts-fountain` | a [one-off](#one-off-shaders): hearts burst from one point at the bottom, fan up and out, slow under gravity and fade near the top of their arcs. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `hearts-falling` | a [one-off](#one-off-shaders): hearts drift down from the top like petals, swaying and turning, in three depths. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `hearts-stream` | a [one-off](#one-off-shaders): small hearts rise along the right edge on a wavy path, and the middle of the screen stays clear. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `hearts-poppers` | a [one-off](#one-off-shaders): two bursts of hearts from the bottom corners cross in the middle, then fall back and fade. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `hearts-fireworks` | a [one-off](#one-off-shaders): a spark rises and opens into a heart of sparks, which widens, twinkles and sinks, three times. It can play [over other apps](#over-other-apps) |
| `hearts-bounce` | a [one-off](#one-off-shaders): hearts drop from the top, bounce on the bottom edge and settle in a row, then hop and fall away. Their number and the [style of the heart](#the-hearts-style) can be changed. It can play [over other apps](#over-other-apps) |
| `ink` | a touch drops a faint cloud of ink that spreads behind the text and fades. It moves |
| `aura` | a soft light along the edges of the screen, rounded like its corners, whose colors drift slowly around it; a touch gathers it on the nearest edge. Its width, brightness, colors and speed can be changed. It moves |
| `day-ring` | the day as a dial around the edge of the screen, midnight at the top: a thin line, a point of light for now, and a glow over the hours gone by, as wide and bright as the screen was on in each three hours. It follows your [screen time](#values-to-follow) |
| `windows` | the week's screen time as an apartment block seen from the street: a floor for each day, the oldest lowest and today's on top behind a balcony rail in the accent color, with as many of its eight windows lit as that day had screen time. On a light theme it is the block by day, and a lit window is one with its blind up. It follows the hour and your [screen time](#values-to-follow) |
| `lanterns` | paper lanterns let go into a festival night over dark water: seven for the week's unlocks, the oldest on the left, each as high as that day's unlocks, today's in the accent color. Far lanterns rise from the far shore and people watch from the bank. It follows the hour and your [unlocks](#values-to-follow). It moves |
| `record` | the week's screen time as a record on a turntable seen from above under a lamp: seven bands of grooves, the oldest outside and today's inside where the needle rides, each as wide as that day's screen time. The label is in the accent color. It follows the hour and your [screen time](#values-to-follow). It moves |
| `candle` | a candle in a brass dish on a table in a quiet room. It burns down as today's screen time is spent: its top stands at the accent-colored notch on a brass rod after a usual day, and past that it is a stub in a pool of wax and smokes. The flame lights the wall and the table; on a light theme it is a pale room with the window's light moving across the wall. It follows the hour and your [screen time](#values-to-follow). It moves |
| `seismograph` | today's screen time drawn by a recording instrument on a desk: a pen on a long arm writes the day on a strip of paper from midnight to midnight, level while the phone rested and shaking as hard as each three hours were busy, and stops at now, marked on the frame in the accent color. It follows the hour and your [screen time](#values-to-follow) |
| `kintsugi` | the week's unlocks as a dark tea bowl mended with gold, on a table by a window: a seam for each day from left to right, the oldest first, each as long and branched as that day's unlocks, today's the brightest. On a light theme the bowl is pale over the log. It follows the hour and your [unlocks](#values-to-follow) |
| `hourglass` | today's screen time as an hourglass on a table: the top holds what is left of a usual day, and the sand stands at a mark in the accent color when it is spent; past that it spills in a heap at the foot of the stand. It follows the hour and your [screen time](#values-to-follow) |
| `pulse` | a [one-off](#one-off-shaders): light runs in around the edges of the screen from one point, swells once and is gone. Its colors and where it starts can be changed. It can play [over other apps](#over-other-apps) |
| `comet` | a [one-off](#one-off-shaders): one bright head with a long tail runs a full lap around the edge, quickest halfway, and slows as it gets home. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `breath` | a [one-off](#one-off-shaders): the whole edge glows in and out twice, softly, its colors drifting round, with no running fronts. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `scan-line` | a [one-off](#one-off-shaders): one bright line travels down the screen with a short afterglow in rows behind it, as on an old tube. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `spill` | a [one-off](#one-off-shaders): light gathers at the top middle, where notifications come from, runs down both sides and drains away at the bottom. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `trace` | a [one-off](#one-off-shaders): a heartbeat line runs across the bottom of the screen once, two beats behind a bright head, and fades after it. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `northern-lights` | a [one-off](#one-off-shaders): a curtain of soft color falls from the top edge, its folds drifting slowly, and fades like northern lights. Its colors can be changed. It can play [over other apps](#over-other-apps) |
| `photo-frame` | a photo you pick, in a frame on the wall behind the text: walnut, gilt, white, black or the theme's card color, with a mat around the photo, glass with a faint sheen over it, and a soft shadow on the wall. The photo fills the opening, cropped from the middle. The frame, the opening's shape, its size, its place from top to bottom, the mat, how much the photo fades and a slight tilt can be changed. It stands still |

Many of the scenes and textures give way low on the screen, where the newest lines are. How much is one setting for
all of them, **Fade toward the newest lines** in Settings → Shaders, or `config set screen.shader-fade 50`. At 0 the picture
fills the screen to the bottom. Effects over the text, such as `crt` and `paper`, don't fade. The setting applies on home and
the full-screen screens, where the log is. It doesn't change a shader behind a widgets page, on a card, in a picture or as the
live wallpaper.

On the **Shaders** tab, a tap on a shader shows it on your own home without turning it on. Swipe left or right for the
others, and tap to hide the panel. To see home with the shader that is in use, hold the eye at the top of the tab.

## What it works well over

A shader's details, with the panel pulled up, rate it for a dark theme, a light theme and a wallpaper that shows behind the log
([`log.wallpaper`](/reference/config/#log)):

- **Good**: it looks as it should.
- **Fair**: it works, but shows less, or takes some of what is behind it.
- **Poor**: it hides what is behind it, or is hard to read.

If more than 20% of your wallpaper shows, turning on a shader that is poor over one gives a warning. It is turned on all
the same. A scene gets none, since it hides the wallpaper while it is on (below). The author rates a shader in its
[header](#the-header), and one without a rating shows none.

A [one-off shader](#one-off-shaders) can have a fourth rating, for **other apps**: only one that is good or fair
there plays [over the app in front](#over-other-apps).

A scene, a shader that can be your [live wallpaper](#as-a-live-wallpaper), brings its own ground: while it is on over
home, your wallpaper doesn't show behind the log, whatever `log.wallpaper` says. The setting keeps its value, and the
wallpaper is back when the shader is off. Shaders that work on text and one-offs leave it as it is.

## As a live wallpaper

A shader can be your phone's wallpaper, behind any launcher and on the lock screen. Open its details, tap **Wallpaper**, then
**Set as wallpaper**, or type `wallpaper shader pond`. Android's own preview opens with it each time: there you see it and choose
the home screen, the lock screen or both. Kolahal has one live wallpaper, so where it is your wallpaper already the new
shader takes the old one's place. `wallpaper` says what your wallpaper is, and `wallpaper live` opens Android's own
list of live wallpapers, for a phone whose wallpaper settings don't link to it.

- It is apart from the shader over home: both can be on, or one of them.
- Its parameters, and what they follow, are the same as on home. The setting **Fade toward the newest lines** doesn't
  change it. The theme's colors are Kolahal's.
- Kolahal works out the values it follows (your screen time, your unlocks, your open todos, what plugins give) while it is your home
  app or open. Behind another launcher they stay as they were when Kolahal was last open.
- It moves only while you can see it: behind an app and with the screen off its frames stop. In battery saver, with **Remove
  animations** on, when the phone is hot or nearly out of battery, and after a minute without a touch unless it charges, a moving
  shader stands still. When what it shows changes (another shader, a parameter, the theme's colors, a value it follows), it
  is drawn once, also while you can't see it.
- Shaders that change text (`crt`, `lcd`, `eink`, `foil`, `riso`) and [one-off shaders](#one-off-shaders) can't be one.
- It runs apart from home, so a shader that crashes doesn't stop Kolahal. One that does so three times in a row is
  turned off: the wallpaper is then the theme's color. A line in the log says so, and so do the shader's details and `wallpaper`. Set
  it as the wallpaper again to try it again.
- To end it, pick another wallpaper in Android's settings.

To see it behind the log, use [`log.wallpaper`](/reference/config/#log).

## A still picture <Lab feature="picture" />

A picture of a scene can be saved, shared or set as your wallpaper. Open the shader's details, pull them up and tap **Make a
picture**, or type `wallpaper picture pond`. The picture fills the screen, as large as the wallpaper will be.

- The shader's [parameters](#parameters) are there to change. They count for the picture only: home keeps its own.
- **Frame** picks the moment of a scene that moves, and **Time of day** the hour of one that follows it.
- Pick dark or light, and the size.
- **Save to gallery** saves it in `Pictures/Kolahal`, with **Open** and **Undo**. **Set as wallpaper** hands it to Android's
  wallpaper screen. **Share** is at the top.
- Tap the picture to hide the controls, and again to bring them back.
- Shaders that change text, [one-off shaders](#one-off-shaders) and those that show nothing without a touch have no picture.

## One-off shaders

A one-off shader runs once for some seconds, over the shader that is on, and goes. It draws over everything on the
screen, text and the shader that is on included. Tap **Play** on one under **One-off** in the **Shaders** tab, and it plays
right there, over the tab, at once: one that was playing ends. **Play** in its details plays it over the home there. On home, type
`shader play hearts`. It can't be turned on to stay.

**On a notification.** In its details, under **Plays on a notification**, type words with commas between, such as a name. It
plays when a notification's title or text has one of them: whole words, in any case. Kolahal needs notification access for
this: without it, the field is "Needs notification access" and an **Allow notification access** button, and the words you
typed come back once it is allowed. Notifications from the private space don't count. `shader words hearts Alex, picnic` does the same, and
`shader words hearts off` ends it. It can also play [over the app you are in](#over-other-apps).

A plugin can play one too, with [`shader.play`](/scripting/api/#shaderplayname-seconds).

- One plays at a time. Another that comes meanwhile, from `shader play`, a notification or a plugin, is left out. Only a
  tap on the **Shaders** tab takes the place of the one that plays.
- It waits for home, or the Shaders screen, to be in front, for half an hour at most.
- It isn't played in battery saver, with **Remove animations** on, when the phone is hot or nearly out of battery, or with a
  screen reader on. **Play** on the **Shaders** tab then says why. With a screen reader on, a one-off's details have
  no **Play**, and say why in its place.

To write one, say for how many seconds it runs, from 1 to 10, with `// @once 6`. Its `progress` uniform goes from 0 to 1
meanwhile: start and end with nothing.

### The heart's style

`hearts`, `hearts-fountain`, `hearts-falling`, `hearts-stream`, `hearts-poppers` and `hearts-bounce` draw their hearts
in the style you choose under **Heart** in their details: **Glossy** (the default), **Flat**, **Gradient**, **Outline**,
**Double**, **Neon**, **Cartoon** or **Halftone**. Each of them keeps its own. `shader set hearts style neon` does the
same.

### Over other apps

A one-off can play over the app you are in, so you see it without going home. It is off until you turn it on:

1. In **Settings → Shaders**, under **Over other apps**, it says what this needs first:
   "Needs display over other apps", and "Needs notification access" while Kolahal can't see your notifications.
   Tap **Allow display over other apps**. Kolahal says what it will draw and when: tap **Allow**, and Android's
   **Display over other apps** page opens: turn Kolahal on there. `allow overlay` does the same.
2. Back in Kolahal, turn on **Play over other apps**. `config set screen.shader-over-apps on` does the same.

Then a notification with one of a shader's words plays it at once over the app in front, when all of these hold:

- The shader is rated good or fair for other apps in its [header](#the-header), as every one-off in kolahal-scripts is.
- Home isn't in front, the screen is on and the phone is unlocked.
- Do Not Disturb doesn't hold the notification back.
- No full-screen app, such as a video or a game, is in front.
- Nothing keeps a one-off from playing on home: battery saver, **Remove animations**, a hot phone, a nearly empty
  battery or a screen reader.

Otherwise it waits for home, as before. One that played over an app doesn't play again on home.

- The shader is drawn in a window that takes no touches, so the app under it works as before. Android passes
  touches only through a window that is partly see-through, so a shader is a little fainter there than on home.
- Kolahal reads nothing of the app under it, and keeps nothing about it.
- If you turn Display over other apps off later, the setting says that it needs it, and one-offs wait for home.
- Some screens hide the windows of other apps, as Android's own Settings and Files do. Nothing shows over them.
- After Kolahal starts again in the background, as after an update, one-offs wait for home until home has been in
  front once.
- `shader play` and a plugin's `shader.play` play over home only.
- Android Go and other phones with little memory can't allow Display over other apps, so Kolahal doesn't offer it there.

To let a shader of yours play there, add `apps good` (or `apps fair`) to its `@suits` line, and draw on a clear ground:
over another app there is nothing to read, so `content.eval` gives 0 everywhere, and what the shader returns is laid over
the app as premultiplied color. Return only what you draw: no color for the page, and no veil over the app. The template
`template-once` does.

## If something goes wrong

A shader can make the screen hard to read. These always work:

- Type `shader off`. The keyboard and the prompt work, even when you can't see them.
- Hold two fingers still on the screen for a second.
- **Turn off** in the details of the one in use, on the **Shaders** tab. The tab and the panel have no shader over them.
- `config set screen.shader off`.

Shaders also stop on their own:

- A shader that doesn't compile isn't used. A line in the log says why, with the line of the file
  where the compiler stopped. Tap it to check the shader again.
- If Kolahal crashes or freezes while a shader that hasn't proven itself is on, or is behind a
  [widgets page](/guides/widgets/#a-pages-background), or while a one-off plays, the shader is turned off
  at the next start. A crash whose report shows that no shader had a part in it turns none off.

A shader that was turned off stays off until its code changes or you turn it on again; a one-off, until
you turn a shader on. One that was playing [over another app](#over-other-apps) stays away from other apps until then,
too, one that was behind a widgets page stays away from the pages, and one that a plugin drew as
a [picture](/scripting/api/#shaderpictureopts) is not drawn as one. After three times in a row, `screen.shader` is set
to `off`; a shader turned off behind a widgets page doesn't count toward these.

Shaders are off while TalkBack or another screen reader is on. Moving shaders stand still in battery
saver, with **Remove animations** on, when the phone is hot or nearly out of battery, and after a
minute without a touch unless the phone is charging. On a phone that is only warm they move on, drawn at
most 15 times a second. A line at the top of the **Shaders** tab says when they are paused or slowed down,
and why, and so does `shader`. Shaders that follow the phone's lean stop following
it [at the same times](#tilt-and-power).

### Maximum frame rate

A moving shader is drawn 30 times a second, unless it says otherwise. Shaders with fast motion, such as rain, say 60. **Maximum frame rate** in
**Settings → Shaders** (`config set screen.shader-fps 60`) is the most any shader gets: 30, 60 or 120 frames a second. The default
is 60. A higher rate makes fast motion smoother and uses more battery.

It applies to every shader that moves: on home, the full-screen screens, plugin pages and widgets, in full screen, as the
[live wallpaper](#as-a-live-wallpaper), in previews and to [one-off shaders](#one-off-shaders), which are drawn as often as it allows.
With 120, only a shader that asks for more than 60, and one-off shaders, change, and only on a screen that shows as many.

A shader is drawn at every frame of the screen, or at every second, third or fourth one, so its motion stays even. On a
screen of 90 or 144 frames a second, 60 becomes 45 or 48 for that reason.

### Battery optimization mode

A moving shader is drawn many times a second, which uses battery. Turn on **Battery optimization mode** in
**Settings → Shaders** (`config set screen.shader-still on`), and it is drawn once, as a still picture. This works on home, the full-screen
screens, behind the widgets pages and as the [live wallpaper](#as-a-live-wallpaper).

- It stays the same picture when you unlock the phone, turn the screen on or close an app.
- It is drawn again when something it shows changes: its settings, the theme, a [value it follows](#values-to-follow), the
  battery, or the minute for a shader that shows the time. Such a shader gets the time without its seconds.
- A plugin can ask for another moment with [`shader.redraw`](/scripting/api/#shaderredraw).
- It reacts to neither touch nor tilt. A shader that shows nothing without a touch, such as `ink`, stays empty, and its
  details say so.
- [One-off shaders](#one-off-shaders), shaders that change text and the previews on the **Shaders** tab move as always.

## Adding your own

A shader is a text file that ends in `.agsl`. Its name is the file's name in lowercase: `My Glow.agsl`
is `my-glow`. A file can have at most 64 KB. A few words that `shader` uses itself, such as `off` and
`ls`, can't be a shader's name.

There are three ways to add one, all under **Shaders → Add shader**:

- **Import a file.** Pick one or more `.agsl` files. (**Add plugin → Import a file** in the Plugins screen
  takes them too.)
- **Read the plugin folder again.** Put the file in the folder you picked with `plugin dir`, at the top or
  in its `shaders` folder. [`plugin import`](/scripting/overview/#moving-plugins) reads it as well.
- **Start from a template.** A short shader to edit, with comments. See [Writing one](#writing-one).

To add code you copied, such as a shader made on the [Shader preview](/tools/shader-preview/), start from the template
**Empty**. Tap the shader it makes, `my-empty.agsl`, then **Edit**. Select all of its code, paste yours over it and tap
**Save**. The shader stays `my-empty.agsl`, and the list shows the `@name` of your code under that.

Your shaders are listed under **Shaders → Your shaders**, and are part of the
[backup file](/guides/backup/).

`plugin export` also writes your shaders, and the installed ones you edited, into the folder's `shaders` folder, so you can keep them in
git or edit them on a computer. `shader save <name>` writes a copy of any shader there. After editing
a file, run `shader reload` to use it. To change one on the phone, open it in the
[editor](#editing-one).

`shader rm <name>` deletes a shader of yours, or uninstalls one you installed.

| Command | What it does |
| --- | --- |
| `shader check <name>` | compiles the shader and says which uniforms it uses |
| `shader edit <name>` | opens the shader's code in the [editor](#editing-one) |
| `shader reload` | reads the `.agsl` files in the plugin folder again |
| `shader save <name>` | writes a shader into the plugin folder's `shaders` folder, to edit it there. A template's name, such as `template-tint`, makes a shader of yours from it |
| `shader rm <name> …` | deletes shaders of yours, or uninstalls installed ones. `shader remove` and `shader delete` do the same |

### Editing one

**Edit** in a shader's details (**Shaders**, then a tap on its row) opens its code
in the same editor as [plugins](/scripting/editor/). `shader edit <name>` does the same at the prompt.
Each shader opens in a window of its own, with a card in Recents named after its file (`rain.agsl`), so
the editor can stay beside home in split screen while you watch the shader there. Back closes the window.

- The code is colored as AGSL: its types, the word of each [header](#the-header) line, such as `@name`, and
  the names Kolahal sets, such as `time` and `content`.
- Find, undo, Go to line and the symbol bar work as for a plugin. There is no **Run**, API reference or
  completion: those are a plugin's.
- **Save** (the floating button at the bottom right, or `Ctrl+S`) saves the shader and checks it as `shader check` does. The message line says
  **Saved · compiles**, or in red why it can't be used, such as `line 12: unknown identifier 'x'`. Tap it to
  go to that line. A shader that doesn't compile is saved all the same, as a file you import is: home goes on
  without it, and a line in the log says why.
- When the shader is on, or is your live wallpaper, what you save shows at once.
- Closing, Back and switching to another app save your changes too. When they can't be saved, the editor stays
  open and says why. If you close its window anyway, your text is there the next time you edit the shader.
- If the shader changes elsewhere while its editor is open (`shader reload`, an update), the editor shows it as
  it is now when you have no unsaved changes. With unsaved changes, **Save** asks first: **Overwrite** or
  **Reload**. If it is removed, **Save** asks whether to make it again.
- When the plugin folder (`plugin dir`) has a file of the shader, saving writes that file too, so `shader reload`
  reads what you saved.

An installed shader that you changed says **Edited**. It no longer updates by itself, and a card doesn't draw it as its
[scene](/scripting/api/#a-stats-scene).

<span id="getting-shaders-from-others"></span>

## Getting shaders

**Shaders → Add shader → Get shaders** opens **Get more**, the list of what people share in
[kolahal-scripts](https://github.com/mtwabpin/kolahal-scripts) on GitHub, with its **Shaders** filter on. Its
[plugins](/scripting/overview/#getting-plugins-from-others) are in the same list. Each shader is reviewed before it is added.

To look at them first, here or on a computer, open the [shader gallery](/shaders/): it has a picture of each, and a tap shows it live
in the browser.

Each shader's row has one button, which acts at once: **Install**, **Update**, or **Uninstall** for one that is installed and up to date.
**Undo** in the message puts an uninstalled one back. A row without a button says why: **Edited** for a copy you changed,
**Name taken**, or **Needs** and the Kolahal version it needs. The chips under the search field narrow the list, each with
how many shaders it leaves:

- **Plugins** or **Shaders** shows only that kind. Tap the one that is on to turn it off, and both show.
- **Installed**, **Updates** and **Not installed** go by where each stands.
- **Light theme**, **Still**, **Tilt**, **One-off** and the like go by what a shader is, and the rest are the tags that
  several shaders share. Turn on more than one to see the shaders that match them all.
- A chip that would leave nothing isn't there.

A sideways swipe on a shader's sheet goes through the list the chips and the search show.

Tap a row for the shader's details: what it is, what you can change in it, its license and its code. They have **Install** too,
and then **Use** and **Uninstall**: installing doesn't turn it on. The file must match the checksum in its list.

Shaders from kolahal-scripts that you never edited update by themselves, in the
[same daily check as plugins](/scripting/overview/#automatic-updates). One line in the log names them. A version that needs a
newer Kolahal, or doesn't compile on your phone, isn't taken, with **Update** neither: the one you have stays. One that
doesn't compile isn't downloaded again until there is another version or Android was updated. With
[battery optimization mode](#battery-optimization-mode) on, a new version of a shader in use shows when its picture is next
drawn again. One you edited is replaced only when you ask. **Undo** puts your copy back, and that version isn't installed
by itself again: the daily check takes the next one.

The sources are the same as for plugins: [add your own](/scripting/overview/#your-own-plugins-repository)
with **Sources**, at the bottom of the page. Kolahal doesn't check the shaders of a source you add. As for
plugins, Kolahal asks a source for the list of its own version first, and for the general list when the
source has none.

| Command | What it does |
| --- | --- |
| `shader get` | lists the shared shaders, and marks those you installed that have a newer version |
| `shader get <name> …` | installs or updates one or more. `shader get <source>/<name>` picks the source |
| `shader get <name> --use` | installs one and turns it on, or plays it if it is a one-off |
| `shader get --update` | updates every shader you installed |

The list is kept for an hour. `--refresh` reads it again, and `--replace` replaces a copy you edited.

To share a shader from [a repository of your own](/scripting/overview/#your-own-plugins-repository), put it
in `shaders/<name>/<name>.agsl` with a full [header](#the-header).

## Writing one

[Your first shader](/scripting/first-shader/) goes from one that changes nothing to a whole scene, in eight short steps.

The quickest start is a template: a working shader of 20 to 50 lines whose comments say what each line is for.

1. **Shaders → Add shader → Start from a template**, and pick one: each row shows a small picture of the
   screen with it on. A copy becomes one of your shaders: `my-tint`, or `my-tint-2` when that name is taken. With a
   plugin folder (`plugin dir`), its file is written into the folder's `shaders` folder. Without one, Kolahal asks
   for a folder, and **Save to folder** in the shader's details writes the file there. `shader save template-tint` does the
   same at the prompt.
2. Edit it: **Edit** in its details opens it in the [editor](#editing-one). Or edit the file on a computer. Its
   comments say what to change first.
3. In the editor, **Save** checks it at once. For a file you changed elsewhere, run `shader reload`, or
   **Add shader → Read the plugin folder again**. If it doesn't compile, a line in the log says why.

On a computer, the [shader preview](/tools/shader-preview/) compiles a file in the browser and draws it over home as
Kolahal does, with its parameters, the themes and touches.

| Template | What it shows |
| --- | --- |
| `template-empty` | Empty: just the basics, the screen as it is, to start from |
| `template-tint` | Tint: a theme color over the screen, and one parameter |
| `template-scene` | Hills: a scene behind the text only, for a dark and a light theme and as a wallpaper |
| `template-moving` | Sea: a scene that moves with `time`, kept cheap with `@fps` |
| `template-touch` | Ripple: a ring from each touch, with `touch`, `touchAge` and `pressed`, that costs nothing once it fades (`@settles`) |
| `template-value` | Gauge: a parameter that follows the battery (`@follow`), a choice of words, and a formula |
| `template-once` | Burst: a [one-off](#one-off-shaders) with `@once` and `progress`, and the words that play it |

To have an AI assistant write one, type `skill.md shaders` in full and paste the guide it copies into
the assistant ([more](/scripting/overview/#writing-one-with-an-assistant)). Or describe it on the
[Shader preview](/tools/shader-preview/) page, which has Claude write it and shows it at once.

Or start from nothing. This one tints the screen with the theme's accent color:

```glsl
// @name Tint
// @description A little of the accent color over everything

uniform shader content;
layout(color) uniform half4 accent;

half4 main(float2 xy) {
    half4 c = content.eval(xy);
    return half4(mix(c.rgb, accent.rgb * c.a, 0.1), c.a);
}
```

`content` is what is on the screen. `content.eval(xy)` gives the color of the pixel at `xy`, in
pixels from the top left corner of the surface.

Good to know:

- The shader's result and what `content.eval` gives are premultiplied: red, green and blue are already
  multiplied by the alpha. `c.rgb` of a half-transparent pixel is darker than its color.
- `uniform shader content;` is required, and it is the only shader input besides a [photo](#a-photo). A shader has no other
  images, files or network.
- Look at a few pixels around each one, not hundreds. A shader that does too much work makes home slow.
- An `@animated` shader runs over every pixel of the screen at each frame. A scene that moves slowly costs a
  third with `// @fps 10`, one with `// @fps 60` costs twice as much, and one that moves only after a touch costs nothing once it fades with `// @settles`.
- A still shader can put its scene in a function of its own, `half4 scene(float2 xy)`: see [A scene of its own](#a-scene-of-its-own).
- To draw behind the text only, as the scenes do, tell the page from what is on it by its alpha. Kolahal
  draws the page a step under opaque (an alpha of 254/255) while a shader reads it, and text, icons, photos
  and emoji on it are opaque: a pixel with `c.a > 0.999` is covered, whatever its color. A test by color
  alone would paint over an icon's white or dark parts. `template-scene` uses both: the alpha, and the
  color for the soft edges of letters.
- If the screen shows your wallpaper ([`log.wallpaper`](/reference/config/#log)), the pixels behind the
  text are more transparent still: check `c.a`.
- Moving pixels far from where they are makes a tap miss what it shows. Keep it under half a cell,
  except near the corners.

### A scene of its own

A shader that isn't `@animated` still runs again over the whole screen each time something on home changes, such as a
letter you type or a line that scrolls. So does one that is [kept still](#battery-optimization-mode). Put what it draws behind the text in a function of its own, and Kolahal
works it out once, keeps it as a picture and reads it from there:

```glsl
half4 scene(float2 xy) {
    float down = xy.y / resolution.y;
    return half4(mix(bg.rgb, accent.rgb, 0.3 * (1.0 - down)), 1.0);
}

half4 main(float2 xy) {
    half4 c = content.eval(xy);
    float differs = length(c.rgb - bg.rgb * c.a);
    // 1 on the page, 0 on text and pictures
    float open = (1.0 - clamp(differs * 5.0, 0.0, 1.0)) * (1.0 - step(0.999, c.a));
    return mix(c, scene(xy), open);
}
```

The picture is made again when the size, the theme, a parameter, the photo, the battery or the minute of `date`
changes. The shader looks the same either way. Kolahal does this on home and the full-screen screens, when:

- The function is `half4 scene(float2 xy)`, and `main` calls it as `scene(xy)`, with its own `xy` unchanged.
- Neither it nor any function beside `main` reads `content`, `touch`, `touchAge`, `pressed`, `tilt` or `turn`. `main` can.
- Its colors are from 0 to 1 and premultiplied, as `main`'s are: the picture keeps no others.

Otherwise the shader is drawn whole each time, as without the function.

### The header

Comments at the top say what the shader is. All are optional:

| Comment | Meaning |
| --- | --- |
| `// @name Tint` | its name for people |
| `// @description …` | what it looks like. `shader` shows it |
| `// @param amount 0.0..2.0 = 1.0 …` | something people can change. See [Parameters](#parameters) |
| `// @data electrons 8` | a list of numbers a plugin gives it. See [Lists of numbers](#lists-of-numbers) |
| `// @suits dark good, light fair, wallpaper poor` | [what it works well over](#what-it-works-well-over): `good`, `fair` or `poor`. A one-off can add `apps good`, to play [over other apps](#over-other-apps) |
| `// @text` | it works on text, so it can't be a [live wallpaper](#as-a-live-wallpaper) |
| `// @once 6` | it is a [one-off](#one-off-shaders), and runs for this many seconds |
| `// @animated` | it changes on its own, so it is drawn 30 times a second, or as often as `@fps` says. Without it a shader is only drawn when the screen changes, so it uses no power while the screen is still |
| `// @fps 10` | an `@animated` shader is drawn this many times a second, from 1 to 120 (30 without it), and at most as often as the [maximum frame rate](#maximum-frame-rate). Use 10 for a scene that moves slowly, such as drifting mist, which looks the same at 10, and 60 for fast motion, such as rain. 10, 12, 15, 20, 30, 60 and 120 fit most screens evenly. Kolahal 1.16 and older draw a shader with more than 30 at 30 |
| `// @settles 4` | a touch changes the picture for this many seconds, from 0.5 to 60 (60 without it). Use it for ripples or ink that fade: a shader that reads the touch is drawn 30 times a second for that long, or as often as its `@fps` when that is more, and one whose only clock is `touchAge` stops then until the next touch |
| `// @author …` | who made it. A shared shader needs it, as it does `@version` and `@license` |
| `// @version 1.0` | its version |
| `// @license MIT` | its license |
| `// @tags glow, retro` | words that find it in Get shaders |
| `// @requires 0.5.17` | the oldest Kolahal it works with: 1.3.0 for more than 8 [parameters](#parameters), 1.4.0 for a [photo](#a-photo), 1.27.0 for [`turn`](#turning-with-a-finger) |
| `// @image photo Photo` | a photo the person picks, drawn through `uniform shader photo;`; optional, or `required` at the end. See [A photo](#a-photo) |

### Parameters

A parameter is something people can change in the shader's details or with `shader set`. A header line names
it, says what it can be and gives its default and its title. A `float` uniform of its name holds its value:

```glsl
// @param amount 0.0..2.0 = 1.0 Amount of snow
// @param shape round|star = round Shape of the flakes

uniform float amount;
uniform float shape;
```

- **A range** is a slider. If nothing in it has a decimal point (`1..8 = 3`), it goes in whole numbers.
- **Words**, two to eight of them, are buttons: up to four in one row, more in two. The uniform gets the word's place: 0
  for the first, 1 for the second.
- A shader can have up to 24. Their names can't be those of the uniforms below.
- Kolahal before 1.3.0 takes up to 8, and refuses a shader with more: it says `it has 9 parameters, and can have 8`,
  and doesn't draw it. A shader with more than 8 says `// @requires 1.3.0`, so an older Kolahal shows it needs
  Kolahal 1.3.0 in **Get shaders** and doesn't install it.
- Values are kept for each shader, in the [backup file](/guides/backup/) too, and when the shader is updated. One that
  the new version can't have becomes the default again.
- A shader that isn't `@animated` is drawn again when one changes.
- A parameter with exactly the title `Fade toward the newest lines` and the range `0.0..1.0` is the user's setting for all
  shaders, whatever its name: `// @param fade 0.0..1.0 = 1.0 Fade toward the newest lines`. Kolahal gives it the value of
  [`screen.shader-fade`](/reference/config/), 1 for 100%, on home and the full-screen screens, where the log is. It has no slider
  among the shader's own. Behind a widgets page, as a card's scene and as the live wallpaper it has its default, and so it
  does on a plugin's card or in its picture when the plugin gives no value. Kolahal 1.15 and older show it as the shader's own slider. A value set there still counts away from home; `shader reset <name>` clears it.

#### Values to follow

A parameter can follow a value instead of its slider: tap **Follow** under it. Kolahal has these values:

| Value | What it is |
| --- | --- |
| `battery` | how full the battery is, from 0 to 100 |
| `charging` | 0, or 1 while the phone is plugged in |
| `day` | the time of day in hours, from 0 to 24 |
| `night` | 0 by day and 1 at night, with a dusk and a dawn |
| `todos` | how many of your [todos](/guides/productivity/) are open. A parameter takes the count itself |
| `unlocks` | how often you unlocked the phone today. 100 is a parameter's most |
| `unlocks.usual` | today's unlocks against a usual day, the average of the six days before: 0 for none, 1 for as many, 2 at most |
| `screen` | today's screen time, in minutes. 480 is a parameter's most |
| `screen.usual` | today's screen time against a usual day, as for unlocks |
| `away` | how many minutes the phone was locked before you last unlocked it. 240 is a parameter's most |

Each day and each part of today has a value of its own too, for a shader that draws them side by side. They aren't in
the **Follow** menu: use them with `shader follow` or in a header's `@follow`, and `shader values` shows them.

| Value | What it is |
| --- | --- |
| `unlocks.d1` … `unlocks.d7` | each of the last seven days' unlocks, `d7` today, from 0 to 1: 1 is the day of the seven with the most |
| `screen.d1` … `screen.d7` | the same for screen time |
| `screen.h1` … `screen.h8` | each three hours of today, `h1` from midnight, from 0 to 1: how much of those three hours the screen was on. Hours still to come are 0 |

Screen time and `away` need usage access (type `allow usage`). Without it they have no value. Unlocks are counted
without it too, but only those Kolahal sees while it runs. So without usage access, a shader that follows any of these
says "Needs usage access" on the **Shaders** tab and has an **Allow usage access** button in its details, and the
**Follow** menu says "needs usage access" beside these values. The shader still draws, on the values it was set to. A `usual` value needs a day before today. Kolahal works these
values out only while a shader on home, behind a widgets page or on the live wallpaper follows one, or while the **Shaders** tab is open for the
shaders it lists: after you unlock the phone, when home comes back after five minutes or more, and every five minutes
while home stays in front. Your open todos are counted only then too, and again each time the list changes: on the
Todo page, in a widget, with `todo` or by a plugin. They need no permission.

Plugins give more, with [`shader.give`](/scripting/api/#shadergivename-value). The [`weather` plugin](/scripting/library/#weather) gives `weather.rain` and
`weather.snow`: let the amount of `rain` follow `weather.rain`, and it rains on home as hard as it rains outside.

- A number is spread over the parameter's range: a full battery is its most and an empty one its least. A plugin's number
  from 0 to 1 is spread the same way. The parameter glides there in two seconds.
- `todos` isn't spread: the parameter is the count, taken into its range. With `0..7`, 3 open todos are 3, and 12 are 7. A
  parameter with words takes the word at that place, the first for none. For more todos than the range has, use a formula, such as `todos / 5`.
- Or add a **formula** for it, with **Add formula** in its **Follow** menu: with `battery / 20`, a caravan has 5 camels at 100% and 2 at 40%. The result is the
  parameter's value, taken into its range. The value is in it by its name, and the rest is what the
  [calculator](/guides/web-and-calculator/) knows: `+ - * /`, parentheses, `min`, `max`, `round` and more.
- A word picks the parameter's word of that name.
- While there is no value (the plugin is off or hasn't run yet, or there is no usage access), the value it was set to counts.
- A parameter can suggest a value: end its line with `@follow`, as in
  `// @param amount 0.0..2.0 = 1.0 Amount of rain @follow weather.rain`. A formula can be there as well. It follows that until you pick
  something else.
- A shader needs no permission for this. It can't send or save anything: it only draws.

### Lists of numbers

A plugin can give a shader more than parameters: the electrons in each shell of an atom, the points of a curve. A header
line names a list and its length, and a `float` array of that name and length holds it:

```glsl
// @data electrons 8

uniform float electrons[8];
```

- A shader has up to 4 of these lines, each for 1 to 64 numbers.
- Numbers that aren't given are 0.
- Only a plugin gives them, for the shader on its [card](/scripting/api/#widgets) or
  [picture](/scripting/api/#shaderpictureopts). Everywhere else they are all 0.
- Needs Kolahal 1.15.0. A shared shader with such a line has `@requires 1.15.0`.

### Uniforms

Kolahal sets the uniforms below when your shader declares them, and skips those it doesn't. A uniform
of another name stays 0. `shader check` lists both.

| Uniform | Type | What it is |
| --- | --- | --- |
| `content` | `shader` | what is on the screen. Required |
| `resolution` | `float2` | the size of the surface, in pixels |
| `cell` | `float2` | the size of one character cell, in pixels |
| `grid` | `float2` | how many columns and rows of cells fit |
| `origin` | `float2` | where the first column starts, in pixels from the left, and 0 |
| `time` | `float` | seconds since the shader was turned on. It moves only in an `@animated` shader |
| `progress` | `float` | how far a [one-off shader](#one-off-shaders) has come, from 0 to 1 |
| `touch` | `float2` | the last touch, in pixels. `-1, -1` before the first one |
| `touchAge` | `float` | seconds since that touch, only in an `@animated` shader. 1000 before the first touch |
| `pressed` | `float` | 1 while a finger is down on the surface, otherwise 0. A shader that isn't `@animated` is drawn again when it changes |
| `tilt` | `float2` | how far the phone leans, from about -1 to 1 each way: `x` is positive when the right side is lower, `y` when the bottom edge is. `0, 0` when the phone is level or has no motion sensor. See [Tilt and power](#tilt-and-power) |
| `turn` | `float2` | how far a finger turned the shader, in radians: `x` around the upright axis, `y` up and down. `0, 0` everywhere but over the whole screen from a plugin's page. See [Turning with a finger](#turning-with-a-finger) |
| `battery` | `float` | how full the battery is, from 0 to 1 |
| `charging` | `float` | 1 while the phone is plugged in, otherwise 0 |
| `corner` | `float` | the radius of the screen's rounded corners, in pixels: the largest, where they differ. 0 when they are square, and where the surface isn't the whole screen, as on a card. Use it to keep what you draw at the edges inside the screen |
| `cutout` | `float4` | the camera's cutout at the top of the screen, in pixels: left, top, right, bottom. All 0 when there is none, in landscape (where the camera is at a side), and where the surface isn't the whole screen. Use it to keep what you draw at the top clear of the camera |
| `wallpaper` | `float` | 1 as a [live wallpaper](#as-a-live-wallpaper), where `content` is the theme's background alone, otherwise 0 |
| `dark` | `float` | 1 in a dark theme, 0 in a light one |
| `date` | `float4` | the phone's date and time: the year, the month (1 to 12), the day of the month, and the seconds since midnight, in local time. A shader that isn't `@animated` is drawn again once a minute when it declares it. One that is [kept still](#battery-optimization-mode) gets the time without its seconds |
| `bg` `surface` `fg` `dim` `accent` `error` `warn` `good` `info` `link` | `half4` | the theme's colors. Declare them with `layout(color)`, so they match the screen's colors |
| `photo`, `photoSize` | `shader`, `float2` | a photo the person picks and its width and height in pixels, with an `@image photo` line. See [A photo](#a-photo) |

`half` and `float` are both fine for the numbers; `half2` and `float2` as well. The types have to match:
a `time` declared as `float2` is an error, and so is one declared as an array.

A person can turn touch off with **React to touch** in **Settings → Shaders** (`screen.shader-touch`). Then no shader
gets a touch, on home, the screens or the live wallpaper: `touch` stays `-1, -1`, `touchAge` 1000 and `pressed` 0, as
before the first touch, and a touch doesn't draw a shader again. A shader whose only clock is `touchAge`, with
`@settles`, stands still. So draw something worth seeing before the first touch too.

With [Battery optimization mode](#battery-optimization-mode) on, an `@animated` shader is drawn at one `time`, with no touch and no tilt. The first
is 40 seconds, or what a `// @still 41.5` line in its header says (0 to 120), and later ones are up to about ten minutes on.

A shader that isn't `@animated` and declares `battery` or `charging` is drawn again when they change. `corner`
stays the same while the screen does.

### Tilt and power

`tilt` is measured from how the phone is usually held: what counts as level follows the phone within
some seconds. So a phone in a stand, or in your hand while you lie down, leans by 0. It is smoothed, and 30
degrees is 1.

Kolahal reads the phone's motion sensor only while a shader that declares `tilt` shows: with home (or the
shader's preview on the **Shaders** tab) in front, or as your live wallpaper while the wallpaper shows. It stops in battery saver, with **Remove animations** on, when the phone is hot or nearly out of
battery, and after a minute without a touch unless the phone is charging. `tilt` then goes back to `0, 0`.

A shader that isn't `@animated` is drawn again only when the lean changes, at most 30 times a second. One that moves with `@fps 60` follows the lean 60 times a second. On a
table it isn't drawn at all.

- Leave text where it is: use `tilt` for what is behind it or for its color. Text that moves with the
  phone is hard to read, and a tap misses it.
- Use `tilt` as a place, such as an offset. `time * tilt` jumps when the phone moves.
- A shader with `tilt` must look right at `0, 0`.

### Turning with a finger

A shader that shows a thing in 3D can be turned with a finger: it declares `uniform float2 turn;`. This works where a plugin's
page shows the shader on a [card](/scripting/api/#widgets) and a tap opened it over the whole screen.

- A drag over the width of the screen is half a turn. `x` grows as the finger goes to the right, and `y` as it goes down.
- `x` goes on without an end. It stays between -π and π, so use it in `sin` and `cos`, where the step from one end to the
  other doesn't show. `y` stops at about 80 degrees each way.
- Let go, the shader glides to a stop. A double tap takes it back to the start. The arrow keys of a keyboard turn it too.
- On a page with a previous or a next page, a sideways swipe over the lowest fifth of the screen still turns the page.
- Everywhere else `turn` is `0, 0`: on home, on the card itself, as the live wallpaper and in a picture. So the shader must look
  complete at `0, 0`.
- A shader that isn't `@animated` is drawn only while it turns. **React to touch**, battery saver and
  [Battery optimization mode](#battery-optimization-mode) don't stop it. With **Remove animations** on it doesn't glide.

This one draws a cube with a light on it:

```glsl
// @name Cube
// @description A cube that a finger turns
// @requires 1.27.0

uniform shader content;
uniform float2 resolution;
uniform float2 turn;
layout(color) uniform half4 accent;

// From the screen to the cube: the turn taken back. At 0, 0 three of its sides show.
float3 back(float3 v) {
    float2 s = sin(turn + float2(0.6, 0.5));
    float2 c = cos(turn + float2(0.6, 0.5));
    v = float3(v.x, v.y * c.y + v.z * s.y, v.z * c.y - v.y * s.y);
    return float3(v.x * c.x + v.z * s.x, v.y, v.z * c.x - v.x * s.x);
}

half4 main(float2 xy) {
    float2 p = (xy - 0.5 * resolution) / min(resolution.x, resolution.y) * 4.0;
    float3 way = back(float3(0.0, 0.0, 1.0));             // where the eye looks
    float3 middle = -back(float3(p, 0.0)) / way;
    float3 enters = middle - abs(1.0 / way);              // into each pair of sides, and out
    float3 leaves = middle + abs(1.0 / way);
    float enter = max(max(enters.x, enters.y), enters.z);
    if (enter > min(min(leaves.x, leaves.y), leaves.z)) return content.eval(xy);
    float3 side = -sign(way) * step(float3(enter), enters);
    float3 light = back(normalize(float3(-0.4, -0.8, -0.5)));
    return half4(accent.rgb * half(0.35 + 0.65 * max(dot(side, light), 0.0)), 1.0);
}
```

A shader with `turn` says `// @requires 1.27.0`. Without that line an older Kolahal takes it as well and shows it at `0, 0`, but a
finger doesn't turn it.

### A photo

A shader can show one photo that the person picks, as `photo-frame` does. `rain`, `rain-window`, `snowfall`, `flurries`,
`leaf-fall` and `cherry-fall` can fall over one, with a `fade` parameter for how much it fades, and `mandala` can take
its colors from one. The photo is
optional: without one, the shader draws its own look in the theme's colors. This one washes the page in the
accent color, and with a photo shows the photo there instead:

```glsl
// @requires 1.4.0
// @image photo Photo

uniform shader content;
uniform float2 resolution;
uniform shader photo;      // the photo, in its own pixels
uniform float2 photoSize;  // its width and height in pixels, 0, 0 while none is chosen
layout(color) uniform half4 accent;

half4 main(float2 p) {
    half4 c = content.eval(p);
    float2 uv = p / resolution;                                          // 0 to 1 over the surface
    half3 ground = photoSize.x > 0.0 ? photo.eval(uv * photoSize).rgb    // the photo
                                     : accent.rgb;                       // none: the theme's color
    return half4(mix(c.rgb, ground * c.a, 0.2), c.a);
}
```

The line is `// @image <uniform> <label>`: the uniform the photo is drawn through (a name Kolahal doesn't set), and
the label of its row in the shader's details, where **Choose…** opens Android's photo picker and **Remove** takes it
away (**Undo** brings it back; `shader set <name> <uniform> none` removes it too). The size is the uniform's name with `Size` after it. Sample the photo at `u, v` from 0 to 1
with `photo.eval(float2(u, v) * photoSize)`.

A shader that means little without a photo, as `photo-frame` (an empty frame), ends the line with `required`:

```glsl
// @image photo Photo required
```

| | Optional (`// @image photo Photo`) | Required (`// @image photo Photo required`) |
| --- | --- | --- |
| Without a photo | it draws its own look in the theme's colors | it draws its empty state, such as an empty frame |
| Its row, while none is chosen | **Theme colors**, and Choose… | **No photo yet**, and Choose… |
| On a [widget card](/guides/widgets/) | a scene, drawn without the photo | no scene |

- With no photo chosen, Kolahal still gives the shader one, clear, and a size of `0, 0`: draw the theme's look, or
  the empty state, then.
- Every word after the uniform is the label, except a last word `required`. `shader check` says how it read the
  line: `Photo: photo, label "Photo", optional`.
- A shader takes one photo. A second `@image` line is left out, and `shader check` says so.
- `shader check` says what is missing: `'@image photo' needs 'uniform shader photo;'` and the same for the size. A
  second `uniform shader` without the line is refused.
- A shader with `@image` says `// @requires 1.4.0`: an older Kolahal refuses its photo's uniform.
- The photo is kept in Kolahal's own files, no larger than the screen, and the [backup file](/guides/backup/) carries
  it. It is drawn on home and as the live wallpaper. A widget card draws a scene without it.
- Resetting the shader's parameters keeps the photo. Removing your own shader removes its photo. Uninstalling one, also one you edited, keeps it for when you install the shader again.
