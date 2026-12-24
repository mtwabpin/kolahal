# Reply to a message

In Lab, behind `lab.reply`. The website says nothing of it until it leaves Lab: this is the text to put back then, by page and section.

## getting-started/basics.mdx

### The prompt

In place of:

````md
  - Sensitive commands never run without Enter: `call`, `sms`, `uninstall`, `clear`, `restart`, `lock`, `plugin`, `config`,
````

this:

````md
  - Sensitive commands never run without Enter: `call`, `sms`, `reply`, `uninstall`, `clear`, `restart`, `lock`, `plugin`, `config`,
````

### Suggestions

Add:

````md
  - People whose message can be answered, after `reply` ([Replying to a message](/guides/notifications/#replying-to-a-message)).
````

## guides/backup.md

### Backup file

In place of:

````md
- the `call` and `sms` lines you type
````

this:

````md
- the `call`, `sms` and `reply` lines you type, and the lines that say who you answered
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

### Replying to a message

Add:

````md
### Replying to a message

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
- The line you type stays in the log, as every command does. It is left out of [backups](/guides/backup/#backup-file).
````

## reference/commands.md

### People

Add:

````md
| `reply [<who> <text>]` | | answer a message through its notification, without opening its app; alone, lists who can be answered ([Replying to a message](/guides/notifications/#replying-to-a-message)) |
````

### allow

In place of:

````md
| `allow read-notifications` | Notification access | Kolahal reads your notifications: `notifs`, `media`, plugins with `@uses notifications` |
````

this:

````md
| `allow read-notifications` | Notification access | Kolahal reads your notifications: `notifs`, `reply`, `media`, plugins with `@uses notifications` |
````

## reference/privacy.mdx

### Special access you can grant

In place of:

````md
| Notification access | notifications in the log, `notifs`, `notifications.recent()`, `media` and the header's now-playing line (reading media sessions), and the words that play a [one-off shader](/scripting/shaders/#one-off-shaders) | none of these |
````

this:

````md
| Notification access | notifications in the log, `notifs`, `reply`, `notifications.recent()`, `media` and the header's now-playing line (reading media sessions), and the words that play a [one-off shader](/scripting/shaders/#one-off-shaders) | none of these |
````

Add:

````md
- [`reply`](/guides/notifications/#replying-to-a-message) hands the text you type to the app that posted the notification,
  when you press Enter. That app sends it. No plugin can use `reply`.
````
