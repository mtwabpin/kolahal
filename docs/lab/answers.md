# Answers, and more ways to type

In Lab, behind `lab.answers`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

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

### Pipes

In place of:

````md
- `grep [-v] <pattern>`: a regex that ignores case. If the regex is invalid, it matches the text literally.
````

this:

````md
- `grep [-v] <pattern>`: a regex that ignores case. If the regex is invalid, it matches the text literally. `-v` leaves
  the matches out, `-c` counts them, `-w` matches whole words and `-F` takes the text as it is. The pattern may be in quotes.
````

In place of:

````md
- `sort [-r]`
- `uniq`
````

this:

````md
- `sort [-r] [-n] [-u]`: `-r` turns the order around, `-n` goes by number, also a time or a size (`usage | sort -n`),
  and `-u` drops repeats
- `uniq [-c]`: `-c` puts how often each line came before it
- `tac`: the last line first
````

Add:

````md
Last in the line, one of these takes the output on, and it isn't printed:

- `copy` copies it, and `share` hands it to another app
- `note` saves it as a note
- `search` searches the web for it
- `tts` speaks it aloud

```sh
agenda | share
history | tail 20 | note
= 199*12 | copy               # the number alone
```
````

## guides/productivity.md

### Todos

In place of:

````md
todo pay rent due fri     # add one due on Friday
````

this:

````md
todo pay rent due fri     # add one due on Friday (by fri works too)
todo call mom tomorrow    # a day at the end is its due date
````

In place of:

````md
- A due date is a day, with a time if you like: `today`, `tomorrow`, `fri`, `19 dec`, `2027-01-05`,
  `fri 18:30`, `tomorrow at 9`. A weekday is the next one, today included. A date without a year is
  the next one to come. `due` counts only at the end of the text: `todo pay the dues` is just a todo.
````

this:

````md
- A due date is a day, with a time if you like: `today`, `tomorrow`, `fri`, `next week`, `19 dec`, `2027-01-05`,
  `in 2 weeks`, `fri 18:30`, `tomorrow at 9`. A weekday is the next one, today included. A date without a year is
  the next one to come. `due` and `by` count only at the end of the text: `todo pay the dues` is just a todo.
- Without `due`, the last words are the due date when they are `today`, `tomorrow` or `tonight`, start with a word such as
  `on`, `in` or `next`, or have a clock time. A day's name alone stays text: `todo pack for sat`.
````

### Notes

In place of:

````md
notes grep gate           # search
````

this:

````md
notes gate                # search (notes grep gate for a text such as "rm")
````

### Reminders

In place of:

````md
remind in 20 min call mom # also: in 2 hours, in 3 days
````

this:

````md
remind in 20 min call mom # also: in 2 hours, in half an hour, in 2 weeks
````

In place of:

````md
remind 6pm call home
````

this:

````md
remind 6pm call home      # or 6 pm, noon, tonight
````

Add:

````md
remind tomorrow evening water the plants
````

In place of:

````md
A time can also come after the text, when it starts with in, at, on or every (`call mom in 20 min`, `gym on fri`,
`bins every mon 19:00`), is today, tomorrow or tonight, or holds a clock time (`gym fri 8am`). A day's name alone at
the end stays part of the text, so `dry clothes in the sun` is no reminder for Sunday.
````

this:

````md
A time can also come after the text, when it starts with in, at, on, every, this, next or the (`call mom in 20 min`,
`gym on fri`, `bins every mon 19:00`, `dentist next week`), is today, tomorrow or tonight, or holds a clock time
(`gym fri 8am`) or a part of the day (`party fri evening`). A day's name alone at the end stays part of the text, so
`dry clothes in the sun` is no reminder for Sunday.
````

In place of:

````md
- After `in`, a number and its unit can be two words: `in 20 min`, `in 2 hours`, `in 3 days`.
````

this:

````md
- After `in`, a number and its unit can be two words: `in 20 min`, `in 1 hour 30 min`, `in 3 days`, `in 2 months`.
- `morning` is 9:00, `afternoon` 15:00, `evening` 18:00 and `tonight` 20:00: `tomorrow morning`, `in the evening`. With a
  time, the part of the day says which half you mean: `fri evening at 7`, `tonight 9`. After `tonight`, or a day and `night`, 12, midnight and 1 to 4
  are the hours after midnight: `tonight 1`.
- `fri` and `this fri` are the coming Friday, `next fri` is the one in next week. `next week` is its Monday, `next month`
  its first day, `the 1st` the next one to come, and `this weekend` Saturday.
- `14/3` is in the order your phone's language writes a date.
- `remind me to call mom at 6pm` works too: `me` and `to` aren't part of the text.
````

### Repeating reminders

In place of:

````md
remind every mon,thu 19:00 bins       # days with commas, no spaces
````

this:

````md
remind every mon,thu 19:00 bins       # or mon and thu
remind every morning vitamins         # every day at 9:00
````

### Timers and alarms

Add:

````md
timer 1 hour 30 min       # or 1h30m; the label may come first: timer tea 5m
````

In place of:

````md
alarm 6am
````

this:

````md
alarm 6am                 # or 6 am, 0600, in 8h
alarm weekdays 6:30 gym   # on days that repeat: every day, mon,wed, weekends
````

Add:

````md
Android's clock apps can't be given one day further on, such as `alarm fri 7:00` on a Monday. Then a tap on the
answer sets a [reminder](#reminders) for that time.
````

### Agenda

Add:

````md
agenda tomorrow           # one day: also fri, 14 march
agenda next week          # Monday to Sunday (also week, month, weekend)
````

## guides/web-and-calculator.md

### Calculator

Add:

````md
- The `=` can be left out: `5+3`, `5 km in mi` and `$100 in eur` are answered too, unless an app has that name.
  So are questions about a day, such as `days until 14 march` and `what day is next fri`.
````

Add:

````md
= 20% off 80      # 64
= 20 as % of 80   # 25
= 18:00 - 9:30    # 8h 30m (or 9:30 to 18:00)
= 9:30 + 1h45m    # 11:15
= now + 90 min    # the time in an hour and a half
= 255 in hex      # 0xFF (also binary, octal, and 0xff in decimal)
````

Add:

````md
**Times:**

- A time is written `9:30`, `21:30`, `9:30 am`, `6pm` or `now`, a span `1h45m`, `90 min` or `2 hours`.
- From a later time to an earlier one goes over midnight: `22:15 to 6:40` is 8h 25m.
````

### Units

Add:

````md
= 5 ft 10 in in cm    # or 5'10" in cm
= 12*3 km in mi       # the amount can be a calculation
= 5 km                # alone: the answer is in miles
````

In place of:

````md
| length | `mm` `cm` `m` `km` `in` `ft` `yd` `mi` `nmi` |
| mass | `mg` `g` `kg` `t` `oz` `lb` `st` |
| volume | `ml` `l` `tsp` `tbsp` `cup` `floz` `pt` `gal` |
| speed | `m/s` `km/h` (`kmh`, `kph`) `mph` `kn` |
| data | `b` `kb` `mb` `gb` `tb` `kib` `mib` `gib` |
| time | `ms` `s` `min` `h` `d` `wk` `yr` |
| area | `m2` `km2` `ft2` `acre` `ha` |
````

this:

````md
| length | `nm` `um` `mm` `cm` `m` `km` `in` `ft` `yd` `mi` `nmi` `ly` |
| mass | `ug` `mg` `g` `kg` `t` `oz` `lb` `st` `tola` |
| volume | `ml` `cl` `dl` `l` `cm3` (`cc`) `m3` `in3` `ft3` `tsp` `tbsp` `cup` `floz` `pt` `qt` `gal`, and the imperial `uk pt` and `uk gal` |
| speed | `m/s` `km/h` (`kmh`, `kph`) `mph` `kn` `ft/s` |
| data | `bit` `b` (bytes) `kb` `mb` `gb` `tb` `kib` `mib` `gib` `tib` |
| data rate | `kbps` `mbps` `gbps` `kb/s` `mb/s` `gb/s` `mib/s` |
| time | `ms` `s` `min` `h` `d` `wk` `month` `yr` |
| area | `cm2` `m2` `km2` `in2` `ft2` `yd2` `mi2` `acre` `ha` |
| pressure | `pa` `hpa` (`mbar`) `kpa` `bar` `atm` `psi` `mmhg` `inhg` |
| energy | `j` `kj` `mj` `cal` `kcal` `wh` `kwh` `btu` |
| power | `w` `kw` `mw` (megawatt) `hp` `ps` |
| fuel use | `mpg` `uk mpg` `km/l` `l/100km` |
| angle | `deg` `rad` |
````

In place of:

````md
- Long names and plurals work too (`kilometers`, `pounds`, `celsius`, …).
````

this:

````md
- Long names and plurals work too (`kilometers`, `pounds`, `celsius`, …), and so do names of two words: `sq ft`,
  `cubic meters`, `fl oz`, `miles per hour`.
- `calories` are the ones on a food label, which are `kcal`.
- `= how many cm in a foot` works too.
````

### Currency

In place of:

````md
Three-letter codes that aren't units are read as currencies:
````

this:

````md
Currencies are read by their code, their sign or their name:
````

Add:

````md
= $100 in euros
= $5k                # alone: in the currency of your phone's region
= usd to inr         # the rate of one
````

Add:

````md
`$` is the US dollar and `¥` the yen. `= 100 pounds` alone is a weight, and `= 100 pounds in dollars` is money.
````

## reference/commands.md

### Apps

In place of:

````md
| `usage [<days> \| <app>]` | `screentime` | screen time for each app, named as Android names it (1–30 days), or one app in detail: today by hour and its last 7 days (needs Usage Access) |
| `usage [summary \| week \| month \| year \| full] [<app>]` | `screentime` | screen time over Android's weeks, months and years: `summary`, a line for each with its time a day; `full` shows all; with an app after `week`, `month` or `year`, that app alone. A word is the word only on its own or before an app: `usage weekly` is the app Weekly (needs Usage Access) |
````

this:

````md
| `usage [<days> \| yesterday \| <app>]` | `screentime` | screen time for each app, named as Android names it (1–30 days, or yesterday), or one app in detail: today by hour and its last 7 days (needs Usage Access) |
| `usage [summary \| week \| month \| year \| full] [<app>]` | `screentime` | screen time over Android's weeks, months and years: `summary`, a line for each with its time a day; `full` shows all; with an app before or after `week`, `month` or `year` (`usage youtube month`), that app alone. A word is the word only on its own or before an app: `usage weekly` is the app Weekly (needs Usage Access) |
````

### Control

In place of:

````md
| `volume [0-100\|up\|down\|mute\|unmute]` | `vol` | media volume |
````

this:

````md
| `volume [0-100\|up\|down\|mute\|unmute]` | `vol` | media volume, in percent; `+10` and `-10` change it by that much |
````

In place of:

````md
| `brightness [0-100\|up\|down\|auto]` | | screen brightness (needs Modify system settings: `allow settings`) |
````

this:

````md
| `brightness [0-100\|up\|down\|auto]` | | screen brightness, in percent; `+10` and `-10` change it by that much (needs Modify system settings: `allow settings`) |
````

In place of:

````md
| `data [today \| month]` | | Internet / mobile data panel; with `today` or `month`, the data each app used |
````

this:

````md
| `data [today \| yesterday \| week \| month]` | | Internet / mobile data panel; with one of the words, the data each app used (`week` is the last 7 days) |
````

### Productivity

In place of:

````md
| `todo [<text>\|add <text>] [#<tag>] [due <when>]` | | list open todos, or add one (`todo buy milk`, `todo buy milk #errands`, `todo pay rent due fri`); tap an item to tick it |
````

this:

````md
| `todo [<text>\|add <text>] [#<tag>] [due <when>]` | | list open todos, or add one (`todo buy milk`, `todo buy milk #errands`, `todo pay rent due fri`, `todo call mom tomorrow`); tap an item to tick it |
````

In place of:

````md
| `notes [grep <text>\|rm <n>]` | | show notes, pinned first, then newest (tap one to copy it) |
````

this:

````md
| `notes [<text>\|rm <n>]` | | show notes, or those with a text, pinned first, then newest (tap one to copy it) |
````

In place of:

````md
| `remind <when> <text>` | | set a reminder: `10m`, `in 20 min`, `2h`, `1h30m`, `18:30`, `6pm`, `tomorrow 9:00`, `fri 8am`, `dec 3 10:00`. Repeating: `every day 8:00`, `every weekday`, `every mon,thu 19:00`, `every month 1st`, `every year mar 14`. The time may also come after the text when it starts with `in`, `at`, `on` or `every`, is `today`, `tomorrow` or `tonight`, or has a clock time (`remind call mom in 20 min`, `remind gym fri 8am`). A time before 6 AM asks you to confirm; `remind --yes <when> <text>` doesn't ask |
````

this:

````md
| `remind <when> <text>` | | set a reminder: `10m`, `in 20 min`, `in 2 weeks`, `1h30m`, `18:30`, `6pm`, `tonight`, `tomorrow 9:00`, `tomorrow evening`, `fri 8am`, `next fri`, `the 1st`, `dec 3 10:00`. Repeating: `every day 8:00`, `every morning`, `every weekday`, `every mon,thu 19:00`, `every month 1st`, `every year mar 14`. The time may also come after the text when it starts with a word such as `in`, `at`, `on`, `next` or `every`, is `today`, `tomorrow` or `tonight`, or has a clock time (`remind call mom in 20 min`, `remind gym fri 8am`). `remind me to …` works too ([how times are read](/guides/productivity/#reminders)). A time before 6 AM asks you to confirm; `remind --yes <when> <text>` doesn't ask |
````

In place of:

````md
| `timer <5m\|1h30m\|25> [<label>]` | | start a timer in the clock app (with no arguments, show timers) |
| `alarm <HH:MM\|7am> [<label>]` | | set an alarm in the clock app (with no arguments, show alarms) |
````

this:

````md
| `timer <5m\|1h30m\|25> [<label>]` | | start a timer in the clock app (with no arguments, show timers). `timer 10 min tea` and `timer tea 10m` work too |
| `alarm [<days>] <HH:MM\|7am> [<label>]` | | set an alarm in the clock app (with no arguments, show alarms): `alarm in 8h`, or on days that repeat, `alarm weekdays 6:30 gym` |
````

In place of:

````md
| `agenda [<days>]` | | upcoming calendar events (3 days by default, up to 31); tap one to open it. `allow calendar` asks for calendar access |
| `gui agenda` | | open the [Agenda screen](/guides/productivity/#agenda-screen): your calendar's next 14 days, by day; tap an event to open it |
````

this (it also holds words of another idea in Lab):

````md
| `agenda [<days>\|<day>]` | | upcoming calendar events, reminders and todos with a due day (3 days by default, up to 31), or those of a day: `agenda tomorrow`, `agenda fri`, `agenda next week`; tap an event to open it, a todo to mark it done. `allow calendar` asks for calendar access |
| `gui agenda` | | open the [Agenda screen](/guides/productivity/#agenda-screen): your events, reminders and todos of the next 14 days, by day; tap one to open it |
````

### Plugins

In place of:

````md
| `= <expr>` | calculator: `= 5 km in mi`, `= 72 f to c`, `= 100 usd in eur` |
````

this:

````md
| `= <expr>` | [calculator](/guides/web-and-calculator/#calculator): `= 5 km in mi`, `= 72 f to c`, `= 5 ft 10 in in cm`, `= 100 usd in eur`, `= 20% off 80`, `= 9:30 + 1h45m`, `= 255 in hex`. Without the `=` too, unless an app has that name |
````

### Terminal

In place of:

````md
| `help [<command>]` | `?` | show every command in its section: its name, what it does, and its arguments in a muted line under that. Each section heading says how many commands it has. With a command, show that command in full: what it does, each way to use it, its other names, and a link here |
````

this:

````md
| `help [<command>\|<words>]` | `?` | show every command in its section: its name, what it does, and its arguments in a muted line under that. Each section heading says how many commands it has. With a command, show that command in full: what it does, each way to use it, its other names, and a link here. Other words find the commands by what they do: `help flashlight`, `help screen brightness` |
````

Add:

````md
| `date <day>` | | the weekday of a day and how far away it is: `date 14 march`, `date next fri`, `date in 3 weeks`, `date 90 days ago`. `date until 14 march` and `date since 3 dec` count the days, and `date 3 dec to 14 march` those between. Tap a day still to come to set a reminder on it |
````

### Device

In place of:

````md
| `unlocks [<days> \| week \| month]` | | unlock counts (1–30 days); `week` and `month` as a chart; `month` also with the trend and a line per week |
````

this:

````md
| `unlocks [<days> \| yesterday \| week \| month]` | | unlock counts (1–30 days, or yesterday); `week` and `month` as a chart; `month` also with the trend and a line per week |
````
