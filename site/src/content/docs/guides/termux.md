---
title: Termux
description: Run commands in Termux from the prompt, with their output in the log, and from plugins.
---

[Termux](https://termux.dev) is a terminal app for Android with a Linux shell and packages. With it installed,
Kolahal's `t` command runs a command line in Termux and shows what it prints in the log:

```sh
t uptime                     # runs in the background, its output in the log
t ls ~/projects | head -5    # the whole line is Termux's, | and && included
t open htop                  # runs in a Termux session, and opens Termux
```

## Turning t on

`t` is off until you turn it on, so its one letter takes nothing from you if you don't use Termux: while it
is off, typing `t` opens the app it matches, and an alias or a plugin of yours called `t` works as before.

Turn it on in **Settings → Commands** (its switch is in the Terminal section), or from the prompt:

```sh
config set commands.on t
```

It runs any shell code, so `t` never runs without Enter: not by instant launch, not from a tapped suggestion,
and no plugin can send it.

Prefer another name? Define an [alias](/guides/apps/#aliases): `alias tx = t`.

## Setting up Termux

Termux runs commands from other apps only when you allow it, in three steps. `t` says which one is missing.

1. **Install Termux** from [F-Droid](https://f-droid.org/packages/com.termux/) or from
   [GitHub](https://github.com/termux/termux-app/releases). Without it, `t` says "Termux isn't installed", and a
   tap on that line opens its F-Droid page.
2. **Allow the permission.** The first time you run `t`, Android asks whether Kolahal may *Run commands in
   Termux environment*. If you said no, a tap on the line, or `t` alone, opens Kolahal's page in Android's
   settings, where the permission is under Additional permissions.
3. **Let Termux take commands from other apps.** Open Termux and run:

   ```sh
   mkdir -p ~/.termux && echo allow-external-apps=true >> ~/.termux/termux.properties && termux-reload-settings
   ```

   Until then, `t` says "Termux doesn't accept commands from other apps yet". Long-press that line and Copy
   gives you the command above.

## In the background or in a session

`t <command>` runs the line in the background. When it ends, the log shows:

- what it printed, in the terminal font, so columns line up;
- what it printed to stderr, in the error color;
- "Exit code 2" under it, in the error color, when it didn't end with 0.

Terminal colors are left out. Long output folds as other long lines do, and when the log shows only the end of it
(Termux sends up to about 100 KB), it says so. `t` waits up to a minute; a command that runs longer goes on in
Termux, and the log says that Termux didn't answer.

`t open <command>` runs the line in a new Termux session instead, and opens Termux on it: for a command
that asks you something, or one that runs for long, such as `pkg upgrade` or `htop`. Its output stays in Termux.

The line runs as `bash -lc '<line>'` in your Termux home folder, as a login shell: what your profile sets, such as `PATH`, counts.

## From a plugin

A plugin can run a command in Termux with `termux.run`, if its header says `@uses termux` and you switch
**Run commands in Termux** on, on its sheet. A command can reach any site, so the line asks for
the internet too, and its **Internet** switch must be on. See [`termux.run`](/scripting/api/#termux) in the API.

Kolahal also needs Termux's permission, and only `t` asks for it. So turn `t` on once
([above](#turning-t-on)), and type `t` at the prompt: the plugin's error line says the same.
