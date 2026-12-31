---
title: Backup & restore
description: Back up everything to one zip file — settings, apps, plugins, todos, notes, reminders, feeds, the log and plugin databases — or sync plugins with a folder.
---

You can keep your setup safe, or move it to another phone, in four ways.

## Backup file

**Settings → Backup → Export everything** saves one file, `kolahal-backup.zip`. You choose where with
the system file picker. The zip contains:

- `kolahal.json`: everything in the list below
- `databases/<plugin name>.db`: the database of each plugin that has one, as it is

`kolahal.json` holds:

- settings you changed from the default
- [themes you made](/guides/themes-and-settings/#your-own-themes)
- the font you imported with `font import`
- aliases
- hidden apps, custom labels and pinned favorites
- every plugin with its code and its [modules](/scripting/overview/#several-code-files), the shaders and web files it brought, timers, notification flag and on/off state
- your own [shaders](/scripting/shaders/), those you edited and those in use, with their code. The other installed ones from
  kolahal-scripts are in it by name, and Kolahal downloads them again after an import
- the photos you chose for shaders ([A photo](/scripting/shaders/#a-photo))
- the widgets you placed, with their pages, sizes, looks, colors and shapes, and the Todos card's tag ([Backups](/guides/widgets/#backups))
- the [sources you added](/scripting/overview/#your-own-plugins-repository) to Get plugins (their addresses only)
- **everything else** under `data`:
  - todos with their tags, notes and reminders
  - feed subscriptions, with their items and read state
  - each plugin's `store` values
  - the whole log and ↑ history
  - app launch history and unlock history
  - notification and trigger settings

If the database of a plugin can't be copied, for example because it is damaged, the backup is saved without it, and Kolahal
names the plugin, now and when you import the file.

`kolahal.json` is plain JSON, so you can unpack the zip on a computer, edit it, and make a zip of the files again. The
databases are SQLite files, which many programs can open. Use **Import a backup** to load the zip on any phone.

```json
{ "kolahal": 3,
  "app":     91,
  "config":  { "theme.name": "gruvbox-material", "log.spacing": "16" },
  "aliases": { "m": "open maps" },
  "apps":    { "hidden": [], "labels": {}, "pinned": [] },
  "scripts": [ { "name": "hn", "lang": "lua", "code": "...", "every": 30,
                 "at": ["08:00"], "notify": true, "enabled": true,
                 "keepsInternet": false } ],
  "data":    { "prefs": { … }, "tables": { "todos": [ … ], "feeds": [ … ], "logs": [ … ] },
               "scriptStores": { "hn": { "seen": "…" } } } }
```

When you import a file:

- Kolahal takes the zip, or a `.json` file from Kolahal 1.12 or older. The file's name doesn't matter.
- Kolahal says from when the backup is and what it replaces, and asks before it restores it. A restore can't be undone, so
  if you may want what is on the phone now, choose **Export everything** first.
- In a zip, `kolahal.json` can be at the top or in a folder, with `databases` beside it. So a zip that GitHub made of a
  repository works as it is. Other files in the zip are ignored.
- Kolahal reads and checks the whole file first. If it is damaged or incomplete, nothing on the phone changes.
- Each database replaces the one that the plugin with its name has. A plugin with no database in the file keeps its own.
- A database is left out if it is damaged, if its plugin isn't in the file, or if its plugin was skipped. The result
  names each one and says why. The rest is restored.
- `kolahal.json` can be up to 64 MB, each database up to 64 MB, and all of them together up to 1 GB.
  If `kolahal.json` would be larger, feed items you read and didn't save go into it without their summaries. If that isn't
  enough, the backup fails, and Kolahal says what takes the most: the log, feeds, shader photos or what a plugin stores.
- The `data` section **replaces** what is on the phone: todos, notes, reminders, feeds, the log and so on.
  After that, Kolahal applies the readable sections above. So if you edited those sections by hand, your edits win.
- Plugin stores and options are matched to their plugin by name. A plugin on the phone that isn't in the file stays, with its
  options, what it stored, its folder and the runs it set, and still gets updates.
- What the file has of a plugin's `store` replaces what the plugin stored on the phone. A plugin that has nothing stored in
  the file keeps its own.
- Kolahal schedules reminders, feeds and timers again, and then restarts to load everything. The runs a plugin
  [set itself](/scripting/api/#scheduleattime-opts) aren't in the file: it sets them again when it next runs.
- Older backups without a `data` section still import as before.
- Kolahal 1.12 and older can't import the zip. To use a backup there, unpack it and import `kolahal.json`, which has everything but the databases.
- If a newer Kolahal than yours made the file, the import skips what yours doesn't know, and says so.
- Unknown or invalid settings are skipped and listed. So is an entry under `data` that doesn't fit, such as an item of a feed
  that you took out of the file.
- If the phone doesn't have enough free storage for the backup, Kolahal says how much it needs, and changes nothing.
- If the import can't finish, Kolahal says so and restarts. Some of what was on the phone is replaced by then. Import the
  file again. If the phone goes off in the middle of an import, a line in the log says so at the next start.
- Aliases with the same name as a built-in command are skipped.
- **New plugins are imported switched off.** This lets you review them before they run on a timer.
- A plugin that already exists (same name and language) keeps its `enabled` flag only if its code
  hasn't changed. If its code changed, it is also imported switched off.
- A plugin that used the internet before it needed the [`@uses internet`](/scripting/overview/#what-a-plugin-may-use) line
  keeps it without the line, also from a backup of Kolahal 1.15.0 or older. You allow it when you turn the plugin on.
- Plugins with the same name as a built-in command are skipped.
- A plugin with the same name as an existing plugin but a different language is skipped.
- Restored log lines keep their text. When you tap them, they can't run commands, open app shortcuts
  or screens, or dial a number. They keep only web, map and store links.
- Restored feed items keep only web links.
- The import result lists what you may want to check: a custom search address, the commands that gestures and
  taps on the header run, `t` turned on (`commands.on`), and aliases that run code or change settings (`lua`,
  `js`, `t`, `=`, `config` and the like, anywhere in a `&&` chain). An alias can have an app's name, so typing that name would run it.
- It also lists every eager alias that ends in `RET`, whatever it runs: typing its name runs it at
  once. An eager alias in the list is marked `(eager)`.
- Shaders in the file replace yours of the same name. If one of them is in use, the result lists it.
- A file from Kolahal 1.15.0 or older brings the shaders of that version that it uses, without a download. The others are in
  **Get shaders**.
- A shader that the list doesn't have is looked for again on the next days. After three days without it, a line in the log
  says that it wasn't restored.
- A shader that needs a newer Kolahal, or whose name another shader of yours has, isn't downloaded. A line in the log says why.
- When the file uses shaders that it doesn't bring, one line names them. Tap it to get them.
- It also lists each shortcut that the file brought for the
  [Shortcuts widget](/guides/widgets/#shortcuts), for example `shortcut Torch = torch`. A button
  of that widget runs its command at one tap.
- Sources of Get plugins that the phone doesn't have yet are added after its own, and listed
  for you to check. Sources already on the phone stay.
- Timer intervals under 15 minutes are raised to 15, because that is Android's minimum.

Hidden apps and labels are saved per component and profile. They only carry over to a new phone if those match.

Some things can't move between phones, so they are not in the file:

- the folder you picked with `plugin dir` (you must grant this storage permission again)
- the folder you picked for a plugin's [files](/scripting/api/#files), and the files in it (pick it again on the plugin's sheet)
- the live ids of other apps' widgets (the widgets are listed, so you can [add them again](/guides/widgets/#backups)).
  Kolahal's own widgets and your plugins' come back by themselves

Some things always stay on the phone:

- notification and call lines
- lines with someone's number
- the `call` and `sms` lines you type
- your [2FA codes](/guides/two-factor-codes/#what-is-kept-and-where): export them from the 2FA settings instead
- plugin secrets, such as the password of a server: set them again on a new phone
- the [Assistant](/guides/assistant/)'s API keys and conversations
- a private space's lines, and its apps' pins, labels, hidden flags and launch history (a restore leaves this phone's as
  they are). On Android 15 and newer, a profile that Kolahal has never seen, or that it can't tell the kind of, counts as
  a private space here
- responses that plugins have cached
- the copy of recent notifications kept for plugins
- this phone's record of its calls and apps (a restore keeps the new phone's record, so it doesn't log every app as installed)

The file can still contain private things, such as notes and the rest of the log. Keep it somewhere safe.

A reminder or a todo you [made from a notification](/guides/productivity/#from-a-line-in-the-log) is in the file too, with the
notification's text.

## Automatic backups

Kolahal can save the backup file for you every day or every week, in a folder you pick.
Use **Settings → Backup → Automatic backups**, or:

```sh
backup every daily     # or weekly, or off
backup                 # one now
backup dir             # pick the folder
```

How it works:

- Each file name has the date it was saved, for example `kolahal-backup-2026-10-27.zip`.
  A second backup on the same day replaces that day's file.
- If the folder has a backup of the same day that isn't from this phone, or is from before you reset it, that file stays. The
  new one gets a number: `kolahal-backup-2026-10-27-2.zip`.
- Kolahal keeps the newest 7 files and deletes older ones. To keep more, use `config set backup.keep 30`.
  The `.json` files that Kolahal 1.12 and older saved there count too.
  Other files in the folder are not changed.
- If you haven't set a folder, turning backups on asks you to pick one. `backup` also asks you to pick one, then saves the backup.
- **Backup folder** in Settings shows where backups go and when the last one was saved.
- If a backup fails (for example, because the folder was deleted), a line in the log lets you pick the folder again.
  The earlier files stay.
- If a plugin's database can't be copied, the backup is saved without it, and a line in the log names the plugin. Such a
  file has `-incomplete` in its name and never replaces a complete backup. The next complete backup deletes it.

If you lose your phone, you still want your backup. So pick a folder that is copied off the phone, such as a
folder your cloud drive app syncs, or a memory card.

### To a server, with a plugin

A plugin can send the backup file to a server of yours. The **WebDAV backup** plugin, in
**Plugins → Add plugin → Get plugins**, uploads it to a WebDAV folder on its
timer. Set the folder's address and your user name in its sheet, and your password as its secret.

**GitHub backup**, in the same place, keeps `kolahal.json` and the databases as files in a private GitHub
repository of yours, where each backup is a commit. Set the repository in its sheet, and an access token as its secret.
To restore one, open the repository on GitHub, choose **Code → Download ZIP**, then use **Import a backup** with that zip.

Such a plugin asks for **Your full backup** ([`@uses backup`](/scripting/api/#backuptext)). It gets the
same as Export everything saves, other plugins' databases included, and can send it to the internet, so its sheet warns
you. Only allow it for a plugin you trust, and send the file only to a server you trust.

### If Kolahal's database is damaged

Kolahal keeps the log, plugins, todos, notes and reminders in one database, and feeds in another. A fault in the phone's storage
can damage one of them. Then:

- Kolahal keeps the damaged file on the phone, starts with an empty database, and says in a line in the log what is now empty.
- To get your data back, tap that line and choose **Backup → Import a backup**.
- Until you do, nothing older is deleted: automatic backups have `-incomplete` in their name and remove no earlier backup,
  `plugin export` removes no file, and the databases of your plugins stay on the phone.
- Pick a backup from before the damage. One made since says that it lacks your older data, and importing it leaves all of
  this in place.
- If the phone's storage is full, Kolahal gives up 1 MB that it keeps for this, and then empties its cache, to make room for
  the new database.
- If you have no backup, run `backup start-over`. Older backups and unused plugin databases are then deleted as usual.
- The damaged file stays in Kolahal's private storage, also after an import, `backup start-over` or `clear all`. It has what was
  in the database, such as the log and your notes. It is in no backup file and not in Android's cloud backup, but a transfer
  to a new phone takes it along. To delete it, export everything first. Then clear Kolahal's storage in Android's settings, or
  uninstall Kolahal: both delete everything else that Kolahal has too.

### A safety copy on the phone

Kolahal copies its database once a week, while the phone charges and isn't in use. You don't pick a folder. If the database is damaged later, the line in the log offers the newest copy.
If you have a newer backup file, import that instead: it has the log and feeds too.

- Tap the line, or run `backup safety-copy`. Kolahal says of which day the copy is, what comes back and what doesn't. Nothing
  changes until you tap **Tap to bring it back**. Kolahal then restarts.
- These come back as they were on that day: notes, todos, reminders, and plugins with their timers, options, secrets and
  what they stored. The databases of these plugins never left the phone, so they are as you last had them.
- These don't: the log, feeds, Assistant conversations, and what you added or changed after that day. The database of a plugin
  that you added after that day is deleted, as after an import. Feeds are in a database of their own, which stays as it is
  unless it is damaged too.
- What you added since the damage stays. If you added a plugin again, that one stays, and the old one of the same name isn't
  brought back. To get the old one with its data, delete the new one first.
- Reminders whose time has passed don't go off. They go to Past, or to their next time if they repeat. A run that a plugin
  planned for a time that has passed is left out.
- If a plugin's [modules](/scripting/overview/#several-code-files) changed after that day, Kolahal names the plugin. Update it, or import it again.

Kolahal keeps the last two copies, and only one if two would take more than twice the room of the database. It makes none when the
phone's storage is nearly full, and it checks each copy before it counts. While a damaged database waits, it makes no
copies. If a copy can't be made, a line in the log says why.

Something you delete, such as a note, can stay in a copy for two weeks or longer, until newer copies replace it. The copies are in
Kolahal's private storage, where other apps can't read them.

`backup safety-copy` also says of which day the last copy is.

The copies stay on the phone, and are lost with it. Keep using a [backup](#automatic-backups) as well.

## Moving to a new phone

On Android 12 and newer, Android can transfer your data from your old phone to the new one, over a cable or Wi-Fi.
This carries your settings and everything else: plugins and their databases, todos, notes, reminders, feeds and the log.

Plugin secrets don't work on the new phone, because only the old phone's Keystore can read them. Set them again.

Android's cloud backup carries only your settings, and not your muted apps, your launch history, or the pins, labels and
hidden flags of private space apps. For everything else, use the backup file.

## Single plugin files

To import plugins from files:

1. Open the plugin manager (`gui plugins`).
2. Tap **Add plugin → Import a file**.
3. Pick one or more files in the file manager.

For a plugin with [several code files](/scripting/overview/#adding-it-to-kolahal), pick its zip, or its main file and its modules
together.

The file name becomes the plugin name. If you import a file with the same name again, it updates the plugin.
Imported plugins are switched off. Review the plugin, then turn it on with its switch or with `plugin on <name>`.

To save a plugin as a file, tap the plugin and use **Export** in its sheet. A plugin with modules is saved as a zip with all its
code files.

## Folder sync

```sh
plugin dir       # pick a folder (any Storage Access Framework location)
plugin export    # write every plugin plus kolahal.json (timers and flags) there
plugin import    # read them back: new plugins are created, changed ones updated
```

On import, `kolahal.json` sets the timers and flags it lists. This replaces any changes you made to them since the export.
If a plugin changed but `kolahal.json` doesn't list it, the plugin keeps your timers and flags. The exception is when its `@every` or `@at` line changed.

Folder sync is useful if you keep plugins in a synced folder or in a git repository on your computer.

- The modules of a plugin are in `modules/<plugin name>/` in the folder.
- An export deletes only the files of plugins you deleted on this phone since its last export.
  It never deletes files that another phone put there.
- Plugins from a backup or from the folder are imported switched off, like plugins from any file.
