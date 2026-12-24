# Reminders and todos in the agenda

In Lab, behind `lab.agenda`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## guides/productivity.md

### Agenda

Add:

````md
Overdue      [ ] Post the letter · Yesterday
````

Add:

````md
11:00        Reminder: Call the bank
Any time     [ ] Pay the rent #home
````

Add:

````md
08:00        Reminder: Water the plants
````

In place of:

````md
- All-day events come first. Events that already ended today are not shown.
- Tap an event to open it in your calendar app.
- The first time, `agenda` prints a line. Tap it to grant the **Calendar** permission. You can
  also grant it in the [setup checklist](/getting-started/setup/) (**Calendar (agenda)**).
````

this:

````md
The agenda has your calendar's events, your [reminders](#reminders) and your [todos](#todos) with a
due day, in the order of the day.

- Overdue todos come first, under today only. Then come all-day events, what has a time, and last
  the todos with a day but no time, as "Any time".
- A repeating reminder is on each day it falls on, once a day. A snoozed one is at its new time.
- Events that ended, reminders that went off and done todos are not shown.
- Tap an event to open it in your calendar app. A tap on a todo marks it done, as in `todo`, and one
  on a reminder types the command that cancels it, as in `reminders`.
- To list only the calendar's events, use `config agenda.todos off`, or the menu of the
  [Agenda screen](#agenda-screen).
- Events need the **Calendar** permission. Without it, `agenda` lists your reminders and todos, and a
  line that asks for it: tap the line to grant it. You can also grant it in the
  [setup checklist](/getting-started/setup/) (**Calendar (agenda)**).
````

### Agenda screen

In place of:

````md
`gui agenda` opens your calendar for the next 14 days in a window of its own, with its own card in
Recents. A tap on the **Agenda** widget opens it too. Typed alone, `agenda` still lists the events
in the log.
````

this:

````md
`gui agenda` opens your events, reminders and todos of the next 14 days in a window of its own, with
its own card in Recents. A tap on the **Agenda** widget opens it too. Typed alone, `agenda` still
lists them in the log.
````

In place of:

````md
- Events are listed under **Today**, **Tomorrow** and the date, such as "Mon 22 Dec", with the year
````

this:

````md
- They are listed under **Today**, **Tomorrow** and the date, such as "Mon 22 Dec", with the year
````

In place of:

````md
- Tap an event to open it in your calendar app.
````

this:

````md
- A reminder has a bell and its time. A todo has a checkbox and its time, "Any time" or "Overdue".
- Tap an event to open it in your calendar app, a reminder to edit it, and a todo to open
  [its page](#a-todos-page). Tap a todo's checkbox to mark it done; **Undo** in the message that
  follows brings it back.
- **More options** → **Hide reminders and todos** shows the calendar's events only. **Show reminders
  and todos** brings them back. It applies to the `agenda` command too.
````

In place of:

````md
- Without the **Calendar** permission, it says so, with **Allow calendar**.
````

this:

````md
- Without the **Calendar** permission, your reminders and todos show under a row that asks for it.
````

In place of:

````md
The list follows changes to your calendar, and an event leaves it when it ends. Back closes the
````

this:

````md
The list follows changes to your calendar, reminders and todos, and an event leaves it when it ends. Back closes the
````

## guides/widgets.mdx

### Kolahal's own widgets

In place of:

````md
| **Agenda** | your calendar's events for today and the next days | on an event: opens it in your calendar app. On the card: opens the [Agenda screen](/guides/productivity/#agenda-screen) |
````

this:

````md
| **Agenda** | your calendar's events, reminders and todos for today and the next days | on an event: opens it in your calendar app. On a reminder: opens it to edit. On a todo's box: marks the todo done. On a todo's words: opens [its page](/guides/productivity/#a-todos-page). On the card: opens the [Agenda screen](/guides/productivity/#agenda-screen) |
````

### Agenda

In place of:

````md
The card shows the events of your phone's calendar from today, under "Today", "Tomorrow" and the
date, with the year for a day in the next year. By default it looks up to 14 days ahead and shows
as many events as the card fits.
````

this:

````md
The card shows the events of your phone's calendar from today, with your reminders and the todos
that have a due day among them, under "Today", "Tomorrow" and the date, with the year for a day in
the next year. By default it looks up to 14 days ahead and shows as many as the card fits.
````

In place of:

````md
command reads the same calendar.
````

this:

````md
command lists the same.

- **Reminders and todos**, under **What shows** on the card's settings page, turns them on or off. A
  new card has them on. A card placed before version 1.16.0 shows events only until you turn it on.
- A todo without a time says "any time" and comes last in its day. An overdue one says "overdue" and
  comes first today.
- A tap on a todo's box marks it done, with **Undo** in the card's corner for a few seconds. A tap on
  its words opens [its page](/guides/productivity/#a-todos-page), and a tap on a reminder opens it to
  edit. A card one cell wide has no boxes: a tap on a todo opens it.
````

In place of:

````md
  [Agenda screen](/guides/productivity/#agenda-screen), your calendar's next 14 days.
- An event that has ended leaves the card by itself.
````

this:

````md
  [Agenda screen](/guides/productivity/#agenda-screen), with the next 14 days.
- An event that has ended leaves the card by itself, and so does a reminder at its time.
````

In place of:

````md
- With no event in these days, the card says so: "No events in the next 14 days".
- It needs the calendar permission. Without it, the card says "Allow calendar access", and a tap
  asks for it.
````

this:

````md
- With nothing in these days, the card says so: "Nothing in the next 14 days", or "No events in the
  next 14 days" when it shows events only.
- Events need the calendar permission. Without it, the card shows your reminders and todos, and in
  the **Plain** and **Tonal** looks a row that says "Allow calendar access". With nothing else to
  show, the card says it. A tap asks for the permission.
````

### A widget's settings page

Add:

````md
  The Agenda card also has **Reminders and todos** ([above](#agenda)).
````

In place of:

````md
  art None, its own scene, on the Agenda card 14 days, and on the Todos card **All**. A
````

this:

````md
  art None, its own scene, on the Agenda card 14 days with reminders and todos, and on the Todos card **All**. A
````

## reference/commands.md

### Productivity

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

## reference/config.md

### Header

Add:

````md
| `agenda.todos` | bool | `on` | show reminders and todos with a due day in the `agenda` command and on the [Agenda screen](/guides/productivity/#agenda-screen), among the calendar's events. On the Agenda screen's menu. An Agenda widget has this choice on its own settings page |
````
