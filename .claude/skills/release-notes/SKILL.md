---
name: release-notes
description: Write or review Kolahal's release notes (docs/release/notes/X.Y.Z.md, X.Y.Z-play.txt, X.Y.Z-discord.md). Use whenever a release is prepared, when notes are drafted or changed, or before anything is posted to Discord or sent to Google Play.
---

# Kolahal's release notes

Each release has three files in `docs/release/notes/`. They are for different readers, and the short
ones are read by people who may never have used Kolahal.

| File | Who reads it | What it is |
|---|---|---|
| `X.Y.Z.md` | GitHub: people who want the details | the full notes: what is new, changed and fixed, with commands, settings and examples |
| `X.Y.Z-play.txt` | Google Play: new and existing users | a short plain-text "What's new", 500 characters at most |
| `X.Y.Z-discord.md` | Discord: new and existing users | the same short notes in Discord's Markdown, under 1,800 characters |

## The short notes (Play and Discord)

They must make sense to someone who has never opened Kolahal, with no other context.

- **Say what it does for the person, in plain words.** "Your todos can have tags, and you can show
  one tag at a time", not how to type it.
- **No commands, settings, header lines, code or syntax.** No `todo due 2 19 dec 18:30`, no
  `shader set …`, no `@image`. Those belong in `X.Y.Z.md`.
- **No examples that need knowing the app.** An example made of commands means nothing to a new
  reader. If a feature needs one to make sense, describe it instead.
- **Say where to find it** when it isn't obvious, in the words the app shows: "in Settings, open the
  Shaders tab", "long-press a todo".
- **Plain and to the point.** Say what changed and stop: "Get more shaders has filters", not "Finding shaders to
  add is easier". No headline phrase before the sentence, no selling, no scene setting. Boring is right.
- **Don't explain Kolahal's own words** (shaders, widgets, plugins): the app is past version 1, and its readers
  know them.
- **Don't explain another app's name.** A feature for Termux is for people who know Termux: "Run commands in
  Termux", not "Termux, the Linux terminal app".
- **No lists of names a new reader doesn't know.** Say what they have in common, as simply as it
  goes: "some shaders can now use your photo as their background", not "Cherry fall, Flurries, Leaf
  fall, Snowfall and Rain can fall over your photo". Name one thing only when it is the change itself
  ("Photo frame, a new shader, shows your photo in a frame").
- **One idea per line**, a short sentence or two, the simplest words that are still true. A
  feature's name may be bold on Discord.
- **Groups:** What's new, Changed (only what an existing user would notice, such as a renamed
  setting they must set again), Fixed (what went wrong, as the person saw it). Leave out a group
  with nothing in it.
- **Plugins and shaders of the shared repository** (Get more plugins, Get more shaders) aren't part of the app's
  notes. Leave them out of Play. On Discord and in `X.Y.Z.md` they may have a section of their own, after
  Fixed: "Plugins, in Get more plugins", one line each.
- **Plugin authors** get one plain line at the end at most ("shared shaders can ask for a photo
  too; the shaders guide on the website explains how"), never the API itself.
- **Leave out** internal work (tests, CI, docs, the release steps), and anything the maintainer
  keeps undocumented on purpose (ask when unsure).
- **No "new" tags, no hype**, no emoji. Conventional wording, as other apps say it.
- Play is plain text: `•` for bullets, no Markdown. Count with `wc -m`.

## The GitHub notes (`X.Y.Z.md`)

Follow `docs/release/notes/README.md` for the parts every file has (the package, the two APKs, the
mapping zip line). The detail goes here: commands and settings in backticks, a short example where
it helps, what was renamed under Changed. Even here, start each item with what it does in plain
words before the command.

**New config options.** When a version adds config options, its GitHub notes list every one of them with its
default, in a part of its own called `## New config options`, just before the line about the mapping zip.
`node tools/new-options.mjs` prints the table: the option, its default, what it does, and a `config set` line
that changes it. Then:

- rewrite each description in plain words, one sentence or two, and fill in the values;
- leave out options of Lab features and those kept undocumented on purpose; list a Lab option in the
  version where its feature leaves the Lab;
- a renamed option isn't new: it goes under Changed;
- say when Google Play's build doesn't have an option, or has another default;
- leave the part out when there is nothing new.

The Play and Discord notes still name no options.

## Before you're done

1. Read each short file as someone who has never used Kolahal. Is every line clear without the
   app in front of you? If a line needs a command to make sense, rewrite it.
2. Check every line against the code, not the commit subjects: names as the app shows them, where
   things are, what a feature really does.
3. Run `node tools/new-options.mjs`: every option it prints is in the GitHub notes with its default.
4. Count: Play under 500 characters (`wc -m`), Discord under 1,800.
5. Show the maintainer the short notes before the release.
