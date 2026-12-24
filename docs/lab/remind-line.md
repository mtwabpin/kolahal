# Remind me of this line

In Lab, behind `lab.remind-line`. Apart from the privacy page, the website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## getting-started/basics.mdx

### Tap and long-press

Add:

````md
- answer a message ([Replying to a message](/guides/notifications/#replying-to-a-message))
- be reminded of the line later, or add it to your todos ([From a line in the log](/guides/productivity/#from-a-line-in-the-log))
````

## guides/backup.md

### Backup file

In place of:

````md
The file can still contain private things, such as notes and the rest of the log. Keep it somewhere safe.
````

this:

````md
The file can still contain private things, such as notes and the rest of the log. A reminder or a todo you made from a
notification is in it too, with the notification's text. Keep it somewhere safe.
````

## guides/notifications.md

### Notifications in the log

In place of:

````md
- **Long-press** it to dismiss it, mute the app, or copy the text.
````

this (it also holds words of another idea in Lab):

````md
- **Long-press** it to [reply](#replying-to-a-message), dismiss it, mute the app, or copy the text. The notification's
  own buttons, such as **Mark as read**, are there too while it is showing. **Later** [reminds you of it](/guides/productivity/#from-a-line-in-the-log).
````

## guides/productivity.md

### From a line in the log

Add:

````md
### From a line in the log

Long-press a notification, a feed's line, a link or a command's result to be reminded of it. Under **Later**, the sheet has:

- **In 1 h**, **This evening 19:00** (until then) and **Tomorrow 09:00**
- **Pick…** for another day and time, and to repeat it, as on the [Reminders screen](#reminders-screen)
- **Add to todos**, which makes a [todo](#todos) of the line, with its link in the description

The reminder has the line's text. When it goes off, a tap on its notification or on its line in the log opens the line's
link, or its app. For an app in another profile, the notification opens Kolahal, and the reminder's line opens the app.
The log says what was set, and **Undo** takes it back.

Lines of a private space don't have **Later**, as their text would show in your reminders while the space is locked.
````

### Repeating reminders

In place of:

````md
- Tap the log line to put a 10-minute snooze command in the prompt.
````

this:

````md
- Tap the log line to put a 10-minute snooze command in the prompt. A reminder [made from a line](#from-a-line-in-the-log)
  opens that line's link or app instead.
````
