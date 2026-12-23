---
title: 2FA codes
description: Two-factor codes for your accounts, in a window that opens only after the phone's unlock.
---

Kolahal can make the six-digit codes that sites ask for at sign-in (two-factor codes, TOTP), as an
authenticator app does. They are kept on this phone only, sealed, and show only after you unlock with
your fingerprint or the phone's screen lock.

2FA codes are in beta. Keep each site's recovery codes, and an [export](#import-and-export) of your
accounts, somewhere safe.

## Opening it

`gui totp` or `gui 2fa` opens the 2FA codes in a window of their own, with its own card in Recents.
Back on the list closes the window.

The first time, a notice says that the feature is in beta and that your 2FA accounts are your
responsibility. **I understand** goes on; **Close** closes the window and asks again next time.

The phone needs a screen lock (a PIN, pattern or password). Without one, the window says
**Set a screen lock first**, with a button to the phone's security settings.

## The unlock

The window opens locked and asks for your fingerprint, face (where the phone counts it as strong) or
screen lock at once. If you close the prompt, **Unlock** at the bottom asks again. Android 9 asks for
the PIN, pattern or password.

The codes lock again:

- when the phone's screen turns off
- a minute after you leave the window
- when the window closes

The window is secure: screenshots show nothing, and its card in Recents is blank.

## The list

Each account shows its issuer (the site) and its name there, with the current code. The code and its
countdown change color in its last 5 seconds. Tap an account to copy its code; the snackbar says **Copied GitHub code**. The
copy is cleared from the clipboard after 45 seconds, if it is still the code there.

The list has two styles, chosen in the [2FA settings](#2fa-settings):

| Style | What it shows |
| --- | --- |
| Rows | one compact row per account, the code in two groups (`482 913`) and a small ring for the time left. This is the default |
| Cards | one card per account, with a bigger code and a thin bar for the time left |

The ring and the bar move down smoothly each second, and fill again as a new code starts.

By default each code shows as dots (`••• •••`) until you tap it, in either style. A tap shows that code
until it changes, and copies it. Turn off **Hide codes until tapped** in the 2FA settings to see every
code at once.

The bar at the bottom has:

- **Search**, which puts a search field in the bar, above the keyboard. It keeps the accounts whose
  issuer or name has every word you type. Back or ✕ closes it.
- **Settings**, the [2FA settings](#2fa-settings).
- **Add account**.

Long-press an account for **Rename**, **Move up**, **Move down** and **Remove**. Remove shows **Undo**
for a while.

## Adding an account

**Add account** opens a sheet with two ways:

- **Paste a link**: the `otpauth://totp/…` link a site's QR code holds.
- **Or type it in**: the issuer (optional), the name, and the secret key. **Options** has the
  algorithm, the number of digits and the period, for the few sites that don't use SHA1, 6 digits and
  30 seconds.

Kolahal doesn't scan QR codes. On the site, pick "Can't scan?" or similar, and paste the link or the key
it shows. If something is wrong, the sheet says what under the field, for example that a secret key
can't have `0` (it may be the letter O).

## 2FA settings

**Settings** in the bar opens the 2FA screen's own page. It is behind the same unlock, and is in none
of Kolahal's settings, `set`, the Settings search, plugins or backups.

- **Style**: Rows or Cards.
- **Hide codes until tapped**: on by default.
- **Import from Aegis** and **Export**: see below.
- **Start over** deletes every 2FA account on this phone, after asking. It can't be undone.

## Import and export

Kolahal reads and writes the export file of Aegis, an authenticator app: a `.json` file.

**Import from Aegis** asks for the file, then for its password if it is encrypted. **Cancel** stops it
while it reads or opens the file. It adds the accounts that aren't there yet, says how many it added,
and lists each one it skipped with the reason: an account already added, or a kind of code Kolahal doesn't
make, such as Steam or counter (HOTP) codes.

**Export** saves every account to a file named like `kolahal-2fa-2026-12-09.json`, in one of two
forms:

- **Encrypted (Aegis format)**: a password you choose (at least 8 characters) opens it. Aegis and
  Kolahal can import it.
- **Plain (Aegis format)**: anyone with the file can make your codes. Keep it somewhere safe, and
  delete it when you're done.

Both ask for your unlock again before they write the file.

## What is kept, and where

The accounts are sealed with a key that only works right after your unlock, kept in the phone's
secure hardware (the Android Keystore). They are in no backup: not in Kolahal's
[backup file](/guides/backup/), and not in Android's cloud backup or its transfer to a new phone.
On a new phone, import an export, or add the accounts again.

The codes are lost if Kolahal is uninstalled, its data is cleared, or the phone's screen lock is
removed. After the screen lock is removed, the window says the codes can't be opened, and
**Start over** is the way on.
