---
title: Editor
description: The built-in plugin editor, its symbol bar and keyboard shortcuts.
---

There are three ways to open the editor:

- run `plugin edit <name>`,
- tap **Edit** in a plugin's sheet in the plugin manager,
- tap a plugin error.

The editor is a monospace text area with line numbers. It colors Lua and JavaScript code lightly,
in the terminal theme. [Parts of the app](/getting-started/parts/#plugin-editor) shows each part of
it, numbered.

A [shader's code](/scripting/shaders/#editing-one) opens in the same editor, with **Save** as the
floating button and **Close** at the top.

Each plugin opens in a window of its own, with a card in Recents named after its file (`clock.lua`):

- Home closes nothing. Recents, the quick switch and split screen go between the editor, home, Notes and
  other plugins' editors.
- Opening the same plugin again brings its window back as you left it. From an error, the cursor goes
  to the line that failed. Another plugin opens another window.
- Back, `Esc` and **Close** save your changes, then close the window and its card.

- The title shows `name.lua`, with `*` while there are unsaved changes.
- Next to the title are icon buttons: **Find** (magnifier), **API reference** (question mark),
  **Save** and **Close** (×). TalkBack reads each button's name.
- **Run** (play) is the floating button at the bottom right of the code. It saves first, then runs
  the plugin. It stays above the run's output, the find bar and the symbol bar, and while the
  keyboard is up it shows its icon only. The code scrolls past it, so the last lines can be read
  and the line you type on stays above it.
- A long press on **Run** (or `Ctrl+Shift+R`) opens **Run with**. Type words in **Arguments**: the
  plugin gets them in [`args`](/scripting/api/#args-and-argline), as when it runs as a command. If
  the plugin has [`@on`](/scripting/overview/#event-triggers) or `@at` lines, you can also pick an
  event under **Simulate event**, with sample values (a charger at 64%, a message from Alice).
  A command, or a plugin with `@on` or `@at`, also has **Run with…** on its sheet (Plugins → tap
  the plugin).
- A message line above the symbol bar shows what a button did:
  - **Saved** (or **No changes to save**),
  - **Saved · running…**, then the run's result (`Ran in 812ms · 3 lines below`). After a plain
    run of a command, or of a plugin with `@on` or `@at`, it adds **Long-press Run for arguments or
    an event**,
  - how many replacements **Replace all** made.

  A failed run stays there in red, as `Line 13: attempt to …`. Tap it to go to that line. Tap any
  other message to close it.
- A run's output appears under the code, and also in the log. Errors are red. The output stays
  until you tap **✕** or run the plugin again.
- Saving also tells you what else changed. A new or changed `@every` or `@at` line sets the plugin's
  timers (`Saved · runs every 1h`). Removing the line removes the timers it set.
- Saving also marks likely mistakes in red, with the line number. Tap it to go there. It finds:
  - a name the API doesn't have (`http.gte`, with the hint `http.get?`),
  - a call that needs a `@uses` line the plugin doesn't have (`clipboard.get`),
  - `@` lines Kolahal doesn't know or can't read (`@evrey`, `@at 25:00`, `@on unlok`).

  The plugin is saved in every case.
- When you open the editor from an error, it selects the line that failed and highlights it for a
  few seconds.
- Your changes are saved when you close the editor, press Back or switch to another app. If you
  close with unsaved changes, the log shows `Saved name.lua`.
- If the plugin changes elsewhere while its editor is open (a `plugin` command, the plugin folder
  read again, an update), the editor shows it as it is now when you have no unsaved changes. With
  unsaved changes, it says so, and **Save** asks first: **Overwrite** with your text, or **Reload**
  the plugin as it is now. After a reload, undo brings your text back.
- If the plugin is deleted while its editor is open, your text stays in the window until you close
  it. Closing then offers to copy the text.
- A plugin that draws a [screen of its own](/scripting/api/#screens) shows it over home: **Run**
  brings home to the front. The editor stays in Recents.

## Symbol bar

Above the keyboard there is a row of keys that on-screen keyboards hide:

```
undo  redo  ⇥  (  )  {  }  [  ]  "  '  =  .  ,  :  ;  #  -  ~  <  >  Ln
```

- **Undo** and **redo** are the two curved arrows. They are dimmed when there is nothing to undo or redo.
- `⇥` inserts two spaces.
- `Ln` opens **Go to line**.
- The button at the end of the row is for the plugin's [other files](#several-files). It stays there while the symbols scroll.

## Several files

A plugin can have [modules](/scripting/overview/#several-code-files), more code files beside its main one. **Add file**, the button
at the end of the symbol bar, adds the first one. After that the button is **Files**, and opens a menu:

- Tap a file to open it. Files with unsaved changes have a `*`. Each has its own cursor and undo steps.
- **Add file** asks for a name and opens the new, empty module. A plugin can have up to 8.
- **Rename** and **Delete** are for the module that is open. After a rename, change the name in each `require` too.
- **Restore** brings back a module you deleted. It is there until you close the editor.

Adding, renaming and deleting also change the `@modules` line in the main file, and save all the files first.

**Save**, **Run** and **Close** save all the files. A module that is too large isn't saved, and the message line says why. Its text is
there again the next time you open the editor.

When an error is in a module, tap its message, in the editor or in the log, to open that file at the line.

Needs Kolahal 1.17.1.

### Web files

The [web files](/scripting/overview/#web-files-a-plugin-brings) a plugin brings, HTML, CSS, JavaScript and SVG, are in the **Files**
menu too, after the modules. You can read, change and save them as any other file.
Needs Kolahal 1.23.0.

- A web file with the same name as a code file has its folder in front, such as `web/quiz.js`.
- JavaScript is highlighted. HTML, CSS and SVG are plain text. Completions, inline docs and the checks are for the plugin's
  code only.
- An open page shows the change as soon as you save.
- A plugin whose web file you changed counts as edited, so it isn't updated automatically.
- Each can have 1 MB, and all of them 16 MB together. Kolahal before 1.28.0 takes 64 KB each. One that is larger isn't saved, as
  with a module.
- The editor can't add, rename or delete a web file. If you take a name out of the `@web` line, the file leaves the menu but
  stays with the plugin. It is there again when you put the name back.

## Find and replace

The magnifier at the top (or `Ctrl+F`) opens the find bar at the bottom, above the symbol bar. Type
to find; the matches are marked in the code.

- **Aa** matches upper and lower case, or not.
- The up and down arrows go to the previous and next match.
- The button with two arrows opens a second row to replace: type the new text, then tap
  **Replace** for this match or **Replace all**.
- × closes the find bar.

## Keyboard shortcuts

| Key | Action |
| --- | --- |
| `Ctrl+S` | save |
| `Ctrl+R` | save and run |
| `Ctrl+Shift+R` | run with args or as an event |
| `Ctrl+Z` | undo |
| `Ctrl+Shift+Z`, `Ctrl+Y` | redo |
| `Tab` | accept the first completion while completions show; otherwise insert two spaces |
| `Shift+Tab` | insert two spaces |
| `Esc`, Back | save and close |
| `Ctrl+F` | find |
| `F3`, `Shift+F3` | the next and the previous match; opens find when it is closed |
| `Ctrl+H` | find and replace |
| `Ctrl+G` | go to line |

## Autocomplete and inline docs

As you type, the editor suggests [API](/scripting/api/) names such as `http.get`, `rss.fresh`,
`store.set` and `device.battery`. For the call under the cursor, it shows the signature and a short
description. This is only a quick reminder. The [API reference](/scripting/api/) has the full
details and examples.

## Reference

**API reference** (the question mark in the top bar) opens the reference: a page over the code,
for the plugin's language. **Back** returns to the plugin, with the text and the cursor as they
were.

At the top is one search field, then a tab for each part:

- **Functions** lists the whole API, in groups: each namespace (`http`, `store`, `fmt`…) under its
  own line, and the functions outside a namespace (`log`, `print`, `args`) under **Globals**. The
  chips above the list show one group; **All** shows them all. Each `fmt` function also shows what
  it makes, as the log draws it: a bold word for `fmt.bold`, a row of tags for `fmt.tag`.
- **Directives** lists every `@` line a plugin can start with:
  [`@command`](/scripting/overview/#command-plugins), `@desc`, `@on`, `@uses`, `@every` and the
  others, as in [describing a plugin](/scripting/overview/#describing-a-plugin). The language's
  keywords are at the end.
- **Widgets** has a row for each kind of [widget](/scripting/api/#widgets) card, with a small
  picture of it.
- **Forms** lists what a [form](/scripting/forms/) is made of, in groups: the action that carries
  it, the form, a card's button and menus, what every field has, the field kinds, and the run that
  Save starts. An example in the plugin's language comes last.
- **Log lines** has a row for each example of the lines that
  [`log`, `md.log` and `fmt`](/scripting/api/#output) make.
- **Icons** shows every [widget icon](/scripting/api/#icons) with its name: Kolahal's own in groups,
  then every Material Symbols Rounded name from A to Z.

Tap a function to insert it at the cursor, ready for its arguments. An `@` line goes in as a whole
comment line, above the cursor's line. A line of **Forms** goes in as its code, such as
`danger = true`. An icon's name goes in quotes, unless the cursor is already after a quote.
Long-press a Material Symbols icon to insert its filled form, such as `"rocket_launch.fill"`.

Tap a widget or log example to open it. Its view shows the card or the lines as Kolahal draws
them, then its code in the plugin's language: the same examples as the plugins guide.

- **Example** picks the guide's example or a variant of it: more rows or switches, another style.
  Only kinds with variants have it.
- **Size** picks one of the sizes the kind is made for.
- **Look** draws the card in one of the [looks](/guides/widgets/#looks) that the person who places
  the widget can choose. Only the looks that change this kind of card are offered.
- **Home style**, on a log example, draws the lines as home draws them in the GUI style or in the
  [TTY style](/reference/config/#tty-home-style), on the character grid. It starts on the style
  your home has. Changing it here doesn't change `home.style`; the other log examples, and the
  small previews in the list, follow it until the reference closes.
- **Copy** puts the code on the clipboard. **Insert** puts it in at the cursor, on lines of its
  own, and returns to the plugin. Both take the code of what you chose.

The card and the lines only show: a tap on one of their buttons or links does nothing. TalkBack
reads a card as its description.

Typing in the search looks in every tab at once: names, signatures, descriptions, example code and
icon names. The results come in groups by tab, with how many each has, and the words found are
marked. A tap on a result does what it does in its tab. **Back** from an example opened there
returns to the results; clearing the search returns to the tabs.

The `api` command opens the same reference from the prompt, without a plugin: `api` for Lua, `api js`
for JavaScript. There a tap copies what it would insert, and an example's view has **Copy** alone.


## Editing elsewhere

For longer plugins, you may prefer a computer. You can:

- export a plugin as a file,
- sync a folder (`plugin dir`, `plugin export`, `plugin import`),
- edit the [backup file](/guides/backup/) directly.
