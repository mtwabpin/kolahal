---
title: Rules
description: Run a command by itself when something happens, such as when a headset connects or a notification comes.
---

A rule runs a command when something happens. You write it in one line with `when`:

```sh
when headset: open music && media play
when charger between 22:00 and 6:00: dnd on && brightness 10
when battery low: brightness 20 && screen-timeout 15s
when notification from rides has "arriving": open rides && tts "Your ride is here"
```

First comes what happens, then a colon, then the command. The command is anything you could type at the prompt: a command,
an app, an alias or a plugin, and several of them with `&&`.

Only you can make, change or delete a rule. A plugin can't.

## What a rule can wait for

| Event | When it runs the rule |
| --- | --- |
| `headset` | A headset connects, by cable or Bluetooth ([more](#headsets)) |
| `charger`, `unplugged` | The phone starts charging, or stops |
| `battery low`, `battery ok` | The battery gets low, or is no longer low. Android decides what low is |
| `wifi`, `offline` | The phone connects to Wi-Fi, or loses its network |
| `notification` | A notification comes ([more](#notifications)) |
| `reminder` | A reminder is due |
| `todo done` | A todo is done |
| `unlock` | You unlock the phone |
| `screen off` | The screen goes off |
| `dnd on`, `dnd off` | Do Not Disturb goes on or off |
| `ringer normal`, `ringer vibrate`, `ringer silent` | The ringer changes |
| `power-saver on`, `power-saver off` | Power saving goes on or off |
| `airplane on`, `airplane off` | Airplane mode goes on or off |
| `vpn on`, `vpn off` | A VPN goes on or off |
| `dark on`, `dark off` | The phone's dark theme goes on or off |
| `restart` | The phone has restarted |

### At what time

After the event you can say in which part of the day the rule runs:

- `after 22:00`: from then until midnight.
- `between 22:00 and 6:00`: from the first time to the second, over midnight too.

Times can also be `10pm` or `6:30am`.

### Notifications

A rule for a notification can name the app and words to look for:

```sh
when notification from messages: torch on
when notification has "code": tts "A code came"
when notification from rides has "arriving": open rides
```

The words are looked for in the notification's title and text, in any case. Write an app's name as `apps` shows it, in quotes
when the name has one of the words `from`, `has`, `after` or `between` in it.

`has` works for `reminder` and `todo done` too: `when todo done has "gym": tts "Well done"`.

This needs notification access, as [notifications in the log](/guides/notifications/) do. The notification's text is only compared
with your words: it never becomes a part of the command.

When an app changes a notification that already shows, a rule with words runs if the words weren't there before. These start no
rule: silent notifications, ongoing ones such as a download or a player, and those from the private space.

### Headsets

`headset` is for wired, USB and Bluetooth headsets. Bluetooth speakers and most cars count too, because Android doesn't
tell them apart.

## From a line in the log

Long-press a notification's line and tap **Next time…**. A rule opens, filled in with the app and the notification's title. Shorten the
words to the part that is always the same, choose what to do, and tap **Add rule**. **Speak it** and **Remind me** write the title of
this notification into the command, where you can change it before you add the rule.

## The Rules page

`gui when` opens the Rules page. It lists your rules, each with a switch and the last time it ran. **Add rule** makes one without
typing. Tap a rule to change it. Long-press it for **Run now**, **Copy as text** and **Delete**. You can have up to 100 rules.

At the prompt:

```sh
when            # list your rules, numbered
when off 2      # turn rule 2 off (when on 2 turns it on)
when run 2      # run it now, to try it
when rm 2       # delete it
```

## What you see when it runs

The log says what happened and which rule ran, with what the command printed under it:

```
Headset connected
  Rule: open music && media play
Opened Music
```

## What a rule can't do

- **Run commands that are hard to undo or that cost something.** A rule doesn't call or text, delete, clear, uninstall, run code,
  restart Kolahal, or change your rules and aliases. Kolahal says so when you add it. It checks again each time a rule runs, and turns off
  one whose alias has come to stand for such a command.
- **Run more than once in 30 seconds.** A loose cable can't start it every second. For notifications, that counts for each app.
  If you have a rule for each side, such as `charger` and `unplugged`, the one for how things are now runs last: it waits until the 30
  seconds are over.
- **Start another rule.** When a rule turns on Do Not Disturb, `when dnd on` doesn't run for it. The same goes for what a plugin does
  that a rule ran.
- **Change the volume or the ringer on Android 17 and later, unless Kolahal is on screen.** Android leaves both as they are while
  another app is in front or the screen is off. The log says so when `volume` or `ring` changed nothing, and the commands after it in
  the rule don't run.
- **Open an app while Kolahal isn't your home app.** Android lets only the home app do that from the background. While the phone is
  locked, an app that a rule opens waits behind the lock screen.

When you rename a plugin, the rules that run it get its new name. When you delete it, they are turned off.

Your rules are in [your backup](/guides/backup/).
