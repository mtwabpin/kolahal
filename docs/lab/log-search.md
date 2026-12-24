# Search the log by day and kind

In Lab, behind `lab.log-search`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## getting-started/basics.mdx

### Searching the log

In place of:

````md
by a clean screen. The words are highlighted, and each line shows its time.
````

this:

````md
by a clean screen. The words are highlighted, each line shows its time, and lines from more than one day are listed under their days.
````

Add:

````md
/parcel @yesterday    # yesterday's lines about a parcel
/@links @fri          # every link from Friday
````

Add:

````md
`@` also takes a day, a link or a star:

- `@today`, `@yesterday`
- `@fri` or `@friday`: the last Friday, or today if it is one
- `@12dec`: the last 12 December, or `@2026-12-12` for a full date
- `@links`: lines that open a link or have a web address in their text
````

In place of:

````md
Typing `/@` suggests these names. Use two `@` names to find lines from either source.
````

this:

````md
Two sources find lines from either, and so do two days. A source, a day, `@links` and `@starred` together find only the lines that
fit all of them: `/@notifications @links @yesterday` finds the links in yesterday's notifications. A plugin, feed or app named like a
short day comes first: with the plugin `sun`, `@sun` is its lines and `@sunday` is the day. An `@` word that is none of these is
searched as text.

Chips above the prompt offer the same: **Today**, **Yesterday**, **Links**, **Starred** and the kinds of source. Tap one to add it to
the search, and again to take it out. Typing `/@` suggests all the names.
````

## reference/commands.md

### Terminal

In place of:

````md
| `log only <name\|kind>` / `log all` | | show only the lines of one plugin, feed or app, or of one kind (`commands`, `plugins`, `feeds`, `notifications`, `apps`, `calls`, `reminders`, `starred`). This lasts until `log all`, ✕, Back or another command |
````

this:

````md
| `log only <name\|kind>` / `log all` | | show only the lines of one plugin, feed or app, or of one kind (`commands`, `plugins`, `feeds`, `notifications`, `apps`, `calls`, `reminders`, `links`, `starred`). This lasts until `log all`, ✕, Back or another command |
| `/<words>` | | [search the log](/getting-started/basics/#searching-the-log). `@` and a name, a kind or a day narrows it: `/parcel @yesterday`, `/@links @fri`, `/@xkcd @12dec` |
````
