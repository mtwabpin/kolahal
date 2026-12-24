# Save a typed line

In Lab, behind `lab.save-line`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## getting-started/basics.mdx

### The prompt

In place of:

````md
- If you mistype a command, Kolahal shows a **"did you mean"** line. Tap it to put the corrected command in the prompt.
- `= <expression>` is a [calculator and unit converter](/guides/web-and-calculator/).
````

this (it also holds words of another idea in Lab):

````md
- **An app's shortcut is found by its name**, when no app matches: `new t` finds *Browser › New tab*, and `camera se` finds
  *Camera › Selfie*. Enter starts the highlighted one. See [App shortcuts](/guides/apps/#app-shortcuts).
- **A line that is no command, no app and no shortcut can be saved.** The suggestions then offer **Remind me**, **Add a todo**,
  **Save as a note** and **Search the web**. Tap one to do it at once; nothing is saved without a tap or Enter.
  - **Remind me** shows when the line has a time that [`remind`](/guides/productivity/#reminders) can read, and says how it was read:
    `dentist mon 10:30` shows *dentist, Mon 28 Dec 10:30*.
  - With a clock time (`call mom 6pm`) or a span (`tea in 10 min`) at the start or the end of the line, **Remind me** is
    highlighted, and Enter sets the reminder.
  - With only a day (`pay rent friday`), it waits for a tap. Then, and without a time, no row is highlighted, and Enter only
    says that the line isn't a command.
  - The log shows the command that ran, such as `remind dentist mon 10:30`, and what it did.
- If you mistype a command, or use another word for it (`flashlight on` for `torch on`), Kolahal shows a **"did you mean"**
  line. Tap it to put the right command in the prompt. `help <words>` finds a command by what it does: `help flashlight`.
- `= <expression>` is a [calculator and unit converter](/guides/web-and-calculator/). A line such as `5+3`, `5 km in mi`
  or `days until 14 march` is answered without the `=` when no app has that name.
````

### Suggestions

Add (it also holds words of another idea in Lab):

````md
- **Several words**: the apps they name (`google ma`), then up to three app shortcuts (`camera se`). When nothing matches what you typed, the rows that save it:
  a reminder, a todo, a note or a web search. A command you turned off in **Settings → Commands** has no row.
````

## reference/commands.md

### Top of the page

In place of:

````md
[plugin command](/scripting/overview/#command-plugins), Kolahal matches it against app names. You can
[turn off](#turning-commands-off) the commands you don't use.
````

this:

````md
[plugin command](/scripting/overview/#command-plugins), Kolahal matches it against app names. When no
app matches either, the suggestions offer to [save the line](/getting-started/basics/#the-prompt) as a reminder, a todo
or a note, or to search the web for it. You can [turn off](#turning-commands-off) the commands you don't use.
````
