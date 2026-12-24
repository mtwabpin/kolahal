---
title: Notifications
description: Your notifications in the terminal log, muting apps, and notifications posted by plugins and feeds.
---

Kolahal works with notifications in two separate ways:

1. **Notification access** lets Kolahal *read* your notifications, so they appear in the log.
2. The **notifications permission** lets Kolahal *post* notifications for plugins and feeds.

## Notifications in the log

Grant access with `allow read-notifications` or **setup → Notification access**. After that, new
notifications appear in the log as `title — text`. The line ends with the app's status-bar icon, dimmed.

- If the icon isn't saved, the line ends with the app's name instead, for example `· Mail`.
  This happens for older lines, and for apps that draw their icon while running.
- Notifications that an app marks as secret are not shown.
- When you copy a notification line, the copy is marked as sensitive. This stops keyboards from
  showing it in their clipboard previews.

What you can do with a line:

- **Tap** it to open the notification. If the notification is gone, the app opens.
- **Long-press** it to dismiss it while it still shows, mute the app, or copy the text. In a chat, only the line of
  the message the notification shows now can dismiss it.
- <Lab feature="reply" /> **Reply** in the long-press sheet [answers the message](#replying-to-a-message). The notification's own buttons,
  such as **Mark as read**, are there too while it is showing.
- <Lab feature="remind-line" /> **Later** in the long-press sheet [reminds you of it](/guides/productivity/#from-a-line-in-the-log).
- **Delete** it, with the [swipe](/guides/gestures/) that deletes a line or **Delete** in the long-press
  sheet. The notification is dismissed too, so it also goes from the notification shade. See
  [Deleting a line dismisses its notification](#deleting-a-line-dismisses-its-notification).

To keep the log readable, Kolahal skips these notifications:

- its own notifications
- ongoing ones, such as music or navigation
- foreground-service and group-summary notifications
- notifications from low-importance (silent) channels
- notifications without a title or text

Some apps post the same notification again with new content. Kolahal handles this as follows:

- A chat app posts its notification again for every message. Each new message gets a line.
  If the new post has the same text as the last line, it gets no new line.
- Other apps sometimes post a notification again with new text, for example a count going up.
  Kolahal logs at most one line per 30 seconds for these.
- If a notification is dismissed and posted again later, it counts as new.
- Silent updates from other apps are not logged. Examples: a timer counting down, download progress, a player's current track.

```sh
notifs                 # active notifications
notifs all             # recent ones, including dismissed
notifs mute whatsapp   # stop logging an app (it still shows in the shade)
notifs unmute whatsapp
notifs muted           # list muted apps (tap one to get its unmute command)
notifs log off         # stop logging notifications at all; notifs log on to resume
notifs clear           # dismiss everything and clear the list
```

To open the notification shade, swipe down on the header or the prompt (see [Gestures](/guides/gestures/)).

While Kolahal has access, plugins can read recent notifications with
[`notifications.recent(n)`](/scripting/api/#notificationsrecentn). A plugin can also run when a
notification arrives, with `@on notification`: for every app, or
[only for the apps it names](/scripting/overview/#notifications-from-some-apps).

### Muting an app for a while <Lab feature="mute-for" />

`mute` keeps an app's notifications out of the log until the time you give. They still show in the notification shade.

```sh
mute whatsapp 1h
mute whatsapp tomorrow     # until 9:00
mute whatsapp fri 18:00
mute                       # the muted apps, and until when
unmute whatsapp
```

- The time is written as for [`remind`](/guides/productivity/#reminders). After an app's name, the suggestions offer
  a few.
- The mute ends by itself, also after a restart of the phone.
- Without a time, the app stays muted until you unmute it. `notifs mute` takes a time too.

### Replying to a message <Lab feature="reply" />

`reply` answers a message through its notification, as the reply box in the notification shade does. The app doesn't open.

```sh
reply                         # who can be answered, newest first
reply sam Yes, Friday works   # answer Sam
```

- After `reply` and a space, the suggestions show who can be answered, with the app and how the message begins.
  Tap one to put the name in the prompt, then type your answer.
- **Reply** in the long-press sheet of a message's line puts the name in the prompt too.
- The answer is sent when you press Enter, and only then. Aliases, gestures, buttons and **Run again** put the line in the
  prompt, where it waits for you. Plugins can't send a reply.
- The log then says who it went to and through which app: `Sent to Sam · Messages`. Kolahal hands the text to the app, and
  can't see whether it arrived.
- Kolahal doesn't guess. If you typed only the start of a name, it puts the whole name in the prompt, and the next Enter
  sends. If several people or chats fit, it lists them, and you tap one.
- Two chats with the same name get a number, for example `reply Sam#4170 Yes`. The suggestions fill it in.
- A group chat is marked as a group, and needs its whole name. Everyone in it gets your answer.
- It works while the notification is there. Once it is gone, Kolahal says so and puts your text back in the prompt.
- Notifications without a reply box aren't offered. Those of hidden apps, a paused work profile and a locked private space
  aren't either.
- The line you type stays in the log, as every command does. It is left out of [backups](/guides/backup/#backup-file), and so
  are the lines that say who you answered.

### Deleting a line dismisses its notification

A swipe that deletes a line offers **Undo** for a few seconds. A dismissed notification can't be brought
back, so Kolahal dismisses it only once **Undo** is gone:

- Tap **Undo** in time, and the line is back and the notification stays where it is.
- **Delete** in the long-press sheet has no **Undo**, so the notification is dismissed at once.
- A notification that can't be dismissed, such as music or a call, stays. Only its line goes.
- A notification that is already gone is fine: nothing happens, and nothing is said.
- Clearing the log (`clear`) and lines the log deletes by itself don't dismiss anything, and neither does
  **Delete with output** on a command's line. `notifs clear` dismisses all your notifications.

For example, a message from Alex shows as a line. Swipe it away, and a few seconds later it is gone from the
shade and the lock screen too.

To only remove lines from the log, run `config set notifs.dismiss-on-delete off`.

## Notifications from plugins and feeds

To allow Kolahal to post notifications, run `allow send-notifications`:

- On Android 13 and newer, it asks for the permission.
- On older versions, after you said no, or with Kolahal's notifications turned off, it opens
  Kolahal's notification settings.

Then:

- A plugin posts with [`notify(title, body, ctx)`](/scripting/api/#notifytitle-body-ctx).
  This only works if notifications are on for that plugin. Turn them on with `plugin notify <name> on`,
  or with the switch in the plugin's sheet in the plugin manager.
- A feed with notifications on (`feed notify <id> on`) posts one notification for each fetch that finds
  new items. See [Feeds](/guides/feeds/).
