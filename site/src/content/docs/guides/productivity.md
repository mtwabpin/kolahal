---
title: Productivity
description: Todos, quick notes, reminders, timers, alarms and your calendar agenda from the prompt.
---

Kolahal stores everything on this page on the device, in its own database. Nothing is synced or uploaded.

Commands that change something (`todo`, `note`, `notes`, `remind`, `timer`, `alarm`) always need
Enter. This is true even when [instant launch](/guides/apps/) is set to `all`.

## Todos

```sh
todo buy milk             # add (same as: todo add buy milk)
todo pay rent due fri     # add one due on Friday
todo buy milk #errands    # add one tagged errands
todo #errands             # the open items tagged errands
todo                      # open items, numbered
todo done 2               # tick item 2 (todo undo 2 unticks it)
todo done 1 3             # tick several; undo and rm take several too
todo edit 1 buy oat milk  # change the text
todo due 2 19 dec 18:30   # set its date and time (todo due 2 none takes it away)
todo pin 2                # pin it to the top (todo unpin 1 unpins it)
todo tag 2 work           # tag it (todo untag 2 work takes the tag away)
todo rm 3                 # delete
todo all                  # include finished items
todo clear                # delete all finished items
```

- Tap an item in the log to tick or untick it. Long-press it for **Done**, **Edit** (in the prompt) and
  **Delete**, under **Todo**.
- `<n>` is the number that `todo` shows, in the list's order: pinned todos first. After you type
  `todo done `, the suggestion strip lists the open items. So you rarely need to remember numbers.
- When you delete items, or tick or untick several at once, **Undo** shows under the log for a few seconds. When one of the
  numbers isn't in the list, nothing changes.
- A due date is a day, with a time if you like: `today`, `tomorrow`, `fri`, `19 dec`, `2027-01-05`,
  `fri 18:30`, `tomorrow at 9`. A weekday is the next one, today included. A date without a year is
  the next one to come. `due` counts only at the end of the text: `todo pay the dues` is just a todo.
- An item with a date shows it after its text: `[ ] pay rent · Tomorrow`.
- A todo can start with a subcommand's word: `todo clear out the garage` and `todo pin up the poster` are todos.
  For one that could be read both ways, such as `todo done`, use `todo add …`.
- The header can have a `todo` module. By default it is on the header's right side (`header.right`).
  It shows how many todos are open. Tap it to list them.

### More ways to write a due date <Lab feature="answers" />

```sh
todo pay rent by fri      # by works as due does
todo call mom tomorrow    # a day at the end is its due date
```

- A due date can also be `next week` or `in 2 weeks`.
- Without `due`, the last words are the due date when they are `today`, `tomorrow` or `tonight`, start with a word such as
  `on`, `in` or `next`, or have a clock time. A day's name alone stays text: `todo pack for sat`.

### Tags

- A word that is `#` and a tag tags the todo: `todo buy milk #errands` adds "buy milk", tagged
  `errands`. The word leaves the text, wherever it is. Only a whole word counts: "Room #4", "C#",
  "#1 priority" and "#work," stay as they are.
- A tag starts with a letter and has letters, digits, `-` and `_`, up to 24 characters. It is kept in
  lower case: `#Work` is `work`. A todo has up to 8 tags.
- `todo #errands` lists the open todos with that tag, with the numbers `todo` gives them, so
  `todo done 3` ticks the one shown as 3.
- `todo tag 2 work` adds a tag to item 2, `todo untag 2 work` takes it away. Name several to add or
  take away several. `todo edit 2 …` adds the tags typed in the new text.
- An item's tags show after its text: `[ ] buy milk #errands · Tomorrow`.
- The [Todo screen](#todo-screen) shows them as chips and can show one tag's todos, and so can the
  [Todos widget](/guides/widgets/#todos). Plugins read them in
  [`todos.list()`](/scripting/api/#todoslist).

### Todo screen

`gui todo` opens your todo list in a window of its own, with its own card in Recents, as a separate
app's would be. Going home leaves it open: switch back to it from Recents, or with `gui todo` again.
`gui todo 2` opens it on the page of item 2, as `todo` numbers them, and `gui todo #12` on the todo
with that id.

- **Add a todo** is in the bar at the bottom, under the list, with a round **Add** at its end. Type in
  it and press Enter or **Add** to add an item. A long todo wraps over up to four lines as you type; a todo is one
  paragraph, so Enter adds it rather than starting a new line. The keyboard stays up, with the field
  right above it, so you can add several in a row.
- A `#tag` typed in the field [tags](#tags) the todo. As you type `#`, the tags you have that start
  with what follows show in a row above the field: tap one to finish the word.
- Once you have tags, the tag filter is at the left of the bar: **All**, or the tag picked, as
  **#work**. Tap it for a menu of **All tags** and each tag, with its count of open todos. Pick one
  and the list shows only that tag's todos: pinned ones first, **Done** after. A todo you add then
  gets that tag. Your choice is remembered; **All tags** shows every todo again.
- Pinned todos come first, each with a pin. Then the others, in your own order. Then **Done** with
  the count of finished ones, folded: tap it to show them, struck through.
- A todo's text wraps. Its date shows as a chip at the end of it: **Today**, **Tomorrow**, **Fri 19 Dec**,
  with the time if it has one (**Today 18:30**) and a bell if it has a reminder. From **Yesterday**
  back, the chip is in the error color. Its tags follow as small chips outlined in the
  theme's color. The first two lines of its description show under it, dimmed.
- The checkbox at the start of a row ticks or unticks the todo. Tap anywhere else on the row to
  open the [todo's page](#a-todos-page). Long-press it for its menu:
  - **Pin to top**, or **Unpin**.
  - **Set date…** opens the calendar. **Clear** takes the date away.
  - **Delete** shows **Undo** for a while. Undo brings the todo back in its place, with its reminder.
- With TalkBack, the checkbox is its own item, named by the todo ("Mark buy milk done"), and each
  row has **Move up** and **Move down** as actions while the list is in your own order.
- **Sort** (in the title row) has **Custom**, your own order, and **By due date**: todos with a date
  first, the soonest first, so overdue ones are at the top; then those without one, in your order.
  Pinned todos stay on top in both. Your choice is remembered, and the Todos widget, the `todo`
  command's numbers and plugins follow it.
- **Search todos** (the search icon, in the title row) turns the bar at the bottom into a search: it keeps
  the todos with every word you type in their text, description or tags, finished ones too, whatever
  tag is picked. × or Back closes it.
- The menu (⋮), in the title row, has **Reorder** and **Delete finished**, as `todo clear` does, with
  Undo too. With a tag picked, or in a search, it deletes only the finished todos shown, and its name
  says so: **Delete finished #work**, **Delete finished results**.
- **Reorder** shows a handle at the end of each todo that isn't pinned: drag one by its handle to
  move it; held near the top or bottom, the list scrolls. While you reorder, a tap on a row neither
  opens nor ticks it, and the bar at the bottom is hidden. **Done** in the title row, or Back, ends
  it. **Reorder** is in the menu while the list is in your own order (**Sort** on **Custom**), with
  no search, and has two todos to move.
- Ticking or unticking a todo, leaving a todo's page after a change, **Clear** in **Set date…** and
  the deletes show **Undo** at the bottom for a while: it puts the todo back as it was, in its place,
  with its reminder.
- The list follows changes made from the prompt, the widget or a plugin.
- Back closes the window.

#### A todo's page

Tapping a todo's row opens its page, in the same window. Back goes to the list.

- The todo's text. It wraps.
- **Description**: more text, shown dimmed under the todo. It can have several lines.
- **Tags**: a chip for each tag; tap one to take it away. **Add tag** opens a field: tap one of your
  tags that start with what you type, or **New tag “…”** for a new one. A `#tag` typed in the todo's
  text is added too.
- **Due date**: **Today**, **Tomorrow**, **Pick a day…** (the calendar) or **None**.
- **Time**, once there is a date. The clock is 12- or 24-hour as the `clock.24h` setting says.
- **Remind me**, once there is a time: a [reminder](#reminders) at that time, with the todo's text,
  as `remind` sets one. It moves when you change the time, and in another time zone it goes off at
  the todo's time there. For a time that has passed, no reminder is set, and the page says so.
  Removing the time, turning **Remind me**
  off, ticking the todo or deleting it cancels the reminder; unticking it or **Undo** sets
  it again while its time is still ahead.
  Snoozing, editing or deleting that reminder on the Reminders page, or with `remind rm`, turns
  **Remind me** off for the todo: the reminder then stays as you left it.
- **Pin to top**.
- **Mark done** at the bottom ticks the todo and goes back to the list, with **Undo**. A finished
  todo has **Mark not done** there.
- The menu (⋮) has **Delete**, which goes back to the list, with **Undo**.

There is no Save: each change is kept as you make it. The text and the description are kept when
you leave their field or the page. The text can't be empty: if you clear it, the todo keeps the text
it had. After any change, Back shows **Saved todo** with **Undo**, which puts the todo back as it was
when you opened the page.

The page follows changes made from the prompt, the widget or a plugin while it is open, and goes
back to the list if the todo is deleted.

## Notes

```sh
note gate code 4821       # save a note
notes                     # pinned first, then newest first
notes grep gate           # search
notes rm 2                # delete
```

Tap a note in the list to copy it. Long-press it for **Delete**, under **Note**. After a delete, **Undo** shows
under the log for a few seconds. Tap the **Note saved** line that `note` prints to open that note in the Notes window.

<Lab feature="answers" /> `notes` and a word searches too: `notes gate`. Use `notes grep` for a text that is one of its subcommands, such as "rm".

### Notes screen

`gui notes` opens your notes in a window of their own, with its own card in Recents. Going home leaves
it open, the note you were writing too: switch back to it from Recents, or with `gui notes` again. It
can share the screen with home or another app in split screen.

- The list shows each note's first line, up to four lines of the rest, a line each, and when it was
  last edited. List items show with their bullet, number or box. The most recently edited note is on top, after any pinned ones.
- Long-press a note for **Pin to top** or **Delete** (with Undo). Pinned notes stay in a **Pinned** group at the top, above
  **Others**, with a pin by their date, even when another note is edited later. Long-press a pinned
  note for **Unpin**: it goes back to its place by its last edit. Pinned notes come first in `notes`
  and on the Notes card too.
- **Search notes** is at the bottom. It keeps the notes with every word you type, listed upward from
  the field: pinned ones nearest it, then the most recently edited. **New note** floats above it, at the end.
- Tap a note to edit it, or **New note** to write one. The first line is the title, in large type;
  the rest is the note. It saves as you type, and when you leave.
- Web addresses in a note are underlined, and the note keeps them as typed. Put the cursor in one
  (`https://`, `http://` or `www.`) and a button with the address shows at the bottom; tap it to open
  the page in your browser.
- Lists: a line that starts with `- ` is a bullet, and one that starts with `1. ` a numbered item.
  While you type in a note, the buttons at the bottom are **Bullets**, **Numbers** and **Checklist**: each turns
  the line the cursor is on, or every line you select, into that kind of list, or back into plain
  text. Enter starts the next item, the next number too; Enter on an empty item ends the list.
  Backspace at the start of an item removes its bullet, number or box.
- Checklists: a line that starts with `- [ ] ` is a checklist item, shown with a checkbox. Tap the
  box to check the item; it is struck through, and the note keeps it as `- [x] `. Enter after an
  item starts an unchecked one.
- While an item is checked, the menu (⋮) has **Reset checklist**: it unchecks every item at once, to
  use the list again. **Undo** checks them again, unless the note has changed since.
- The note stays plain text, so `note`, `notes`, backups and widgets show the lists as typed. In the
  list of notes, checklist items show as ☐ and ☑, checked ones struck through.
- The menu (⋮) has **Share** and **Delete**. A very long note is shared as a text file. Delete shows **Undo** for a while. A note you empty is
  deleted when you leave, with Undo too, and a new note left empty isn't kept.
- Back goes from a note to the list, and from the list it closes the window.

### From other apps

Text from any app can go straight into your notes:

- **Share** it and pick **Add to Notes**. A shared web page becomes its title, then its link.
- A text file (.txt or .md) can be shared the same way. Its name is the note's title, unless the text starts with a
  heading. A file that isn't text, or is larger than about 500,000 characters, isn't saved, and the message says so.
- Or select text and tap **Add to Notes** in the menu over it, next to Copy and Share (it may be
  under ⋮).

It is saved as a new note at once, and you stay in the app. **Saved to Notes** shows at the bottom
for a few seconds: tap **Open** to see the note in the Notes window, or anywhere else to carry on. A
very long text keeps its first 150,000 characters, and the message says so.

In a work profile or a private space, the Kolahal there has its own Add to Notes, which saves to
its own notes.

## Reminders

```sh
remind 10m tea            # in ten minutes
remind in 20 min call mom # also: in 2 hours, in 3 days
remind call mom in 20 min # the time may also come last (below)
remind 1h30m stretch
remind 18:30 gym          # today, or tomorrow if 18:30 has passed
remind 6pm call home
remind tomorrow 9:00 call the bank
remind fri 8am standup notes  # today, if it's Friday and 8am is still ahead
remind dec 3 10:30 dentist    # or 3 dec, december 3rd, 2027-12-03; 9:00 without a time
remind on dec 3 2027 at 10 renew passport
reminders                 # pending, soonest first
remind rm 1               # cancel
remind past               # the ones that went off, the last one first
```

A time can also come after the text, when it starts with in, at, on or every (`call mom in 20 min`, `gym on fri`,
`bins every mon 19:00`), is today, tomorrow or tonight, or holds a clock time (`gym fri 8am`). A day's name alone at
the end stays part of the text, so `dry clothes in the sun` is no reminder for Sunday.

How Kolahal reads dates and times:

- After `in`, a number and its unit can be two words: `in 20 min`, `in 2 hours`, `in 3 days`.
- The time comes first, or last, after the text: `remind gym fri 8am`, `remind bins every mon 19:00`.
  Only the last words that are a time and nothing else count, so `remind buy 2 tickets` has no time.
- If a date has no year and has already passed this year, it means next year.
- After a date, a number is an hour only if it comes after `at`, as in `dec 3 at 10`.
  So `remind dec 3 2 tickets` is a reminder about two tickets.
- A time before 6 AM needs confirmation, in case you didn't mean it. For example, `remind tomorrow 2 tickets` reads
  the time as 2 AM. It doesn't set a reminder. Instead it shows two lines to tap: 2 AM for `tickets`, or 9:00 for `2 tickets`.
- `remind --yes tomorrow 5:30 flight` skips the question. This is useful in an alias.
- A duration, such as `remind 2h pills`, needs no confirmation.

### More ways to write a time <Lab feature="answers" />

```sh
remind in half an hour stretch        # also: in 2 weeks, in 2 months, in 1 hour 30 min
remind tonight call home              # also: noon, 6 pm
remind tomorrow evening water the plants
remind dentist next week
remind party fri evening
remind me to call mom at 6pm          # "me to" isn't part of the text
remind every morning vitamins         # every day at 9:00
remind every mon and thu 19:00 bins
```

- `morning` is 9:00, `afternoon` 15:00, `evening` 18:00 and `tonight` 20:00: `tomorrow morning`, `in the evening`. With a
  time, the part of the day says which half you mean: `fri evening at 7`, `tonight 9`. After `tonight`, 12 and 1 to 4 are the
  hours after midnight: `tonight 1`. As for any time before 6 AM, Kolahal asks first.
- `fri` and `this fri` are the coming Friday, `next fri` is the one in next week. `next week` is its Monday, `next month`
  its first day, `the 1st` the next one to come, and `this weekend` Saturday.
- `14/3` is in the order your phone's language writes a date.
- After the text, a time can also start with `this`, `next` or `the`, or have a part of the day.

### From a line in the log <Lab feature="remind-line" />

Long-press a notification, a feed's line, a link or a command's result to be reminded of it. Under **Later**, the sheet has:

- **In 1 h**, **This evening 19:00** (until then) and **Tomorrow 09:00**
- **Pick…** for another day and time, and to repeat it, as on the [Reminders screen](#reminders-screen)
- **Add to todos**, which makes a [todo](#todos) of the line, with its link in the description

The reminder has the line's text. When it goes off, a tap on its notification or on its line in the log opens the line's
link, or its app. The log says what was set, and **Undo** takes it back.

For an app in another profile, the notification opens Kolahal, and the reminder's line opens the app. Lines of a private
space don't have **Later**, as their text would show in your reminders while the space is locked.

### Repeating reminders

```sh
remind every day 8:00 pills
remind every weekday 9:30 standup     # Monday to Friday
remind every weekend 10:00 long run
remind every mon,thu 19:00 bins       # days with commas, no spaces
remind every month 1st rent           # the last day in shorter months for the 29th to 31st
remind every year mar 14 Alice's birthday
```

- A repeating reminder goes off at the same time on each of its days. If you give no time, it uses 9:00.
- It stays in the `reminders` list with its schedule.
- It keeps the same local time in another time zone and after the clocks change.
- If the phone's clock was set ahead and is set back, it goes off on its next day again. If the clock
  goes back a few minutes just after it went off, it doesn't go off again at once.
- Sometimes a time is skipped when the clocks change, for example 2:30 when clocks go from 2:00 to 3:00.
  On that night only, the reminder goes off an hour later.
- `every year feb 29` uses the 28th in other years.
- `remind rm` cancels a repeating reminder. **Undo** shows under the log for a few seconds, for any reminder you cancel.
- `cancel` before words and a time is part of the text: `remind cancel the gym at 6pm`.

More about reminders:

- A reminder posts a notification on the **Reminders** channel and adds a line to the log.
- The notification has three buttons:
  - **Snooze 10 min** and **Snooze 1 hour** remind you one more time. A repeating reminder also keeps its schedule.
  - **Done** dismisses it.
- Tap the log line to put a 10-minute snooze command in the prompt.
- A reminder that goes off once is kept under **Past** until you delete it, so one you didn't act on
  isn't lost. [Past reminders](#past-reminders) has more.
- Reminders stay set after restarts and reboots.
- On Android 12 and later, you can turn off exact alarms for an app. If you do, Kolahal schedules reminders
  the normal way, and they may come late, by up to an hour. `remind` prints a line you can tap to allow
  exact alarms again. The Reminders window and a todo's **Remind me** say so too.
- If notifications are off, the reminder still shows up in the log. Run `allow send-notifications` to allow
  them.
- In a reminder list, tap a line to put `remind rm …` in the prompt. Long-press it for
  **Cancel**, under **Reminder**.

### Past reminders

A reminder that goes off once moves to the history as it goes off. A repeating reminder stays set
for its next time and isn't kept there. Nothing is removed by itself: the history keeps them until
you delete them.

```sh
remind past               # the ones that went off, the last one first
remind past rm 2          # remove one from the history
remind past clear         # remove them all
```

- Each line has the reminder's text and when it went off, such as "Today 09:00" or "Yesterday 18:30".
- Tap a line to put `remind 10m <text>` in the prompt, to set it again. Long-press it for
  **Remove from history**. **Undo** shows under the log for a few seconds.
- **Done** or a snooze on its notification marks it handled. One you swiped away, or never touched,
  stays not handled. On the [Reminders screen](#reminders-screen), a handled one is dimmed.
- Other words after `past` are a reminder's text: `remind past due bills at 18:00` and
  `remind 10m past due bills` both set a reminder.

### Reminders screen

`gui reminders` opens your reminders in a window of its own, with its own card in Recents. A tap on
the **Reminders** widget opens it too. Going home leaves it open: switch back to it from Recents, or
with `gui reminders` again. Typed alone, `reminders` still lists them in the log.

- Reminders are listed soonest first, under **Today**, **Tomorrow** and **Later**. Repeating
  reminders are under **Repeating**, at their next time. Each shows its text, and under it its time
  and how it repeats ("Every Mon").
- Those that went off are under **Past**, at the end (below).
- The **?** beside the title shows what you can type, each example with what it means right now.

To add a reminder, use the bottom of the window:

- Type what to be reminded of in **Remind me to…**, tap a time, and press **Add**. The times are
  **In 15 min**, **In 1 h**, **This evening** at 19:00 (until then), **Tomorrow** at 9:00, and
  **Pick…** for any day and time. Under them, how it repeats: **Once**, **Every day**,
  **Weekdays**, **Every week** (on the day of its time), and **More…**.
- The line above the chips says what will be set, such as "In 20 min (16:52) · once".
- You can also type the time with the words, first or last, as `remind` takes it:
  `call mom in 20 min`, `fri 8am gym`, `bins every mon 19:00`. The time's words are highlighted, the
  line above says what they mean, and that time's chip is chosen. A time that no chip has shows as a
  chip of its own at the start of the row, such as **In 20 min ×**. Only the other words are kept
  as the reminder's text.
- A chip tapped after you typed a time replaces it, and the time's words leave the field. Tap a
  chosen chip again, or the chip with ×, to take the time away.
- While the field is empty, the line under it shows a few examples.
- Press **Add**, or Enter. With no time, no text, or a time that has passed, the line under the
  field says so and nothing is set. It doesn't ask about a time before 6 AM: the line above already shows it.
- **Pick…** opens a calendar, with **Today**, **Tomorrow** and the day after above it, the hour and
  the minutes with − and + (5 minutes a step), and the repeat chips. **Done** stays off while the
  time has passed.
- **More…** repeats a reminder on the days of the week you choose, every month on the day of its
  time, or every year on its date.

To change a reminder:

- Swipe it right to snooze it 10 minutes. Swipe it left, past a third of its width, to delete it.
  **Undo** brings it back.
- Long-press it for **Snooze 10 min**, **Snooze 1 h**, **Edit** and **Delete**.
- Tap it to edit it. The edit sheet has the same field and chips, open on the reminder's time and
  how it repeats. **Save** keeps the changes, and **Delete** deletes it, with **Undo**.
  A time that was already in its text, as in "Standup at 18:30", stays text.
- Snooze moves the reminder later than its time. For a repeating reminder it moves this time
  only, and the next ones stay as they were.

The reminders that went off are at the end, under **Past · 5**, folded until you tap it, the last
one first. Each shows its text and when it went off. One that was handled is dimmed. With no
[past reminders](#past-reminders) there is no Past.

- Tap one to set it again: the same sheet as Edit opens, titled **Remind again**, on its text with
  no time chosen. Pick a time and press **Add**.
- Swipe it right to be reminded again in 10 minutes. Swipe it left, past a third of its width, to
  remove it from the history. **Undo** brings it back.
- Long-press it for **Remind in 10 min**, **Remind in 1 hour**, **Remind again…** and **Remove**.
- Setting it again, in any of these ways, marks it handled.
- While there is history, the **⋮** beside the title has **Clear history**, which removes all of it.
  **Undo** brings it all back.

The list follows changes made from the prompt, the widget or a plugin, and reminders that go off.
Back closes the window.

## Timers and alarms

Timers and alarms use your clock app. The clock app makes the sound:

```sh
timer 25m focus           # starts at once (timer 25 also means 25 minutes)
timer                     # show running timers
alarm 7:30 gym            # opens the clock app with the alarm filled in
alarm 6am
alarms                    # show your alarms
stopwatch                 # open the clock app (Android has no stopwatch shortcut)
```

### More ways to set a timer or an alarm <Lab feature="answers" />

```sh
timer 1 hour 30 min       # the number and its unit can be two words
timer tea 5m              # the label may come first
alarm in 8h               # also: 6 am, 0600
alarm weekdays 6:30 gym   # on days that repeat: every day, mon,wed, weekends
```

Android's clock apps can't be given one day further on, such as `alarm fri 7:00` on a Monday. Then a tap on the
answer sets a [reminder](#reminders) for that time.

## Agenda

```sh
agenda                    # today and the next two days
agenda 7                  # a week (up to 31 days)
```

```
Today · Sat 17 Oct
All day      Diwali
09:30–10:00  Standup
Tomorrow · Sun 18 Oct
19:00–21:00  Dinner with Sam
```

- All-day events come first. Events that already ended today are not shown.
- An event over several days is listed on each of them: "From 22:00" on the first day, "Until 14:00" on the last, and
  "All day" between.
- Tap an event to open it in your calendar app.
- The first time, `agenda` prints a line. Tap it to grant the **Calendar** permission. You can
  also grant it in the [setup checklist](/getting-started/setup/) (**Calendar (agenda)**).
- Declined events and hidden calendars are skipped.

### One day in the agenda <Lab feature="answers" />

```sh
agenda tomorrow           # one day: also fri, 14 march
agenda weekend            # Saturday and Sunday
agenda week               # the next 7 days (month is 31)
agenda next week          # Monday to Sunday
```

### Agenda screen

`gui agenda` opens your calendar for the next 14 days in a window of its own, with its own card in
Recents. A tap on the **Agenda** widget opens it too. Typed alone, `agenda` still lists the events
in the log.

- Events are listed under **Today**, **Tomorrow** and the date, such as "Mon 22 Dec", with the year
  for a day in the next year. Days with nothing on them are left out.
- Each event shows its time, such as "10:00–11:00" or "All day", its title, and under it its place.
  An event that is on now says "Now" before its time.
- An event over several days is under each of them, as in the log.
- Tap an event to open it in your calendar app.
- With nothing in the next 14 days, it says so.
- Without the **Calendar** permission, it says so, with **Allow calendar**.

The list follows changes to your calendar, and an event leaves it when it ends. Back closes the
window.

### Reminders and todos in the agenda <Lab feature="agenda" />

`agenda` and the Agenda screen also list your [reminders](#reminders) and your [todos](#todos) with a due day, among the
events:

```
Today · Sat 17 Oct
Overdue      [ ] Post the letter · Yesterday
All day      Diwali
09:30–10:00  Standup
11:00        Reminder: Call the bank
Any time     [ ] Pay the rent #home
```

- Overdue todos come first, under today only. Then come all-day events, what has a time, and last the todos with a day but
  no time, as "Any time".
- A repeating reminder is on each day it falls on, once a day. A snoozed one is at its new time.
- Reminders that went off and done todos are not shown. A todo with **Remind me** shows once, as the todo.
- In the log, a tap on a todo marks it done, as in `todo`, and one on a reminder types the command that cancels it, as in
  `reminders`.
- On the Agenda screen, a reminder has a bell and a todo a checkbox. Tap a reminder to edit it, a todo to open
  [its page](#a-todos-page), and its checkbox to mark it done, with **Undo**.
- To list only the calendar's events, use **More options** → **Hide reminders and todos** on the Agenda screen, or
  `config agenda.todos off`. Both apply to the command and the screen.
- Without the **Calendar** permission, your reminders and todos are listed with a line that asks for it.

The Agenda widget can [show them too](/guides/widgets/#reminders-and-todos-on-the-card).
