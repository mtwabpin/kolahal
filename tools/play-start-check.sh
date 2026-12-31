#!/usr/bin/env bash
# Starts the Google Play build on an emulator, opens home, and says whether it still runs ten seconds later. Nothing
# else starts this build before Google sends it to everybody: the device tests run the debug build, and a crash that
# only R8, the Play manifest or a feature left out causes shows nowhere else. By hand, before each release.
#
#   ./gradlew -PplayApk :app:assemblePlay && tools/play-start-check.sh emulator-5554
#   tools/play-start-check.sh emulator-5554 path/to/kolahal-1.2.3-play.apk
#
# - The emulator must run already. A phone is refused: the check installs the APK and opens it.
# - First it reads the APK as the Release run does (tools/check-play-build.sh), so no other build passes for this one.
# - A Kolahal that is there already is updated and keeps its data, and stays. Else the APK is uninstalled at the end.
# - Exit status 0 only when home's process is the one that started, and the log has no crash and no freeze of Kolahal.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=${ADB:-adb}
PKG=com.mtwabpin.kolahal
SECONDS_UP=10

case "${1:-}" in
  -h|--help) sed -n '2,13p' "$0"; exit 0 ;;
  emulator-*) serial=$1 ;;
  "") echo "Name the emulator, such as emulator-5554 (see --help)." >&2; exit 2 ;;
  *) echo "$1 is no emulator: this installs a build and opens it, so it runs on emulators only." >&2; exit 2 ;;
esac
apk=${2:-app/build/outputs/apk/play/app-play.apk}
[ -f "$apk" ] || { echo "$apk isn't there. Build it: ./gradlew -PplayApk :app:assemblePlay" >&2; exit 2; }

# Without this script's input: adb shell reads it otherwise.
dev() { "$ADB" -s "$serial" "$@" < /dev/null; }
[ "$(dev shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] || { echo "$serial isn't running." >&2; exit 2; }

if ! checked=$(tools/check-play-build.sh "$apk"); then
  echo "$checked" >&2
  echo "$apk isn't the Play build, or has what Play's policy rules out." >&2
  exit 1
fi

there=$(dev shell pm path "$PKG" 2>/dev/null || true)
finish() { [ -n "$there" ] || dev uninstall "$PKG" > /dev/null 2>&1 || true; }
trap finish EXIT
echo "Installing $(basename "$apk") on $serial…"
if ! dev install -r "$apk"; then
  echo "It can't be installed. A Kolahal there that is newer, or signed with another key, has to go first:" >&2
  echo "  adb -s $serial uninstall $PKG" >&2
  exit 1
fi

pid() { dev shell pidof "$PKG" 2>/dev/null | tr -d '\r' || true; }

# What the log says from here on, by the emulator's own clock.
since=$(dev shell "date '+%m-%d %H:%M:%S.000'" | tr -d '\r')
dev shell input keyevent KEYCODE_WAKEUP
dev shell wm dismiss-keyguard
dev shell am force-stop "$PKG"
echo "Opening home…"
said=$(dev shell am start -W -a android.intent.action.MAIN -c android.intent.category.HOME -n "$PKG/$PKG.MainActivity" 2>&1 || true)
first=$(pid)
sleep "$SECONDS_UP"
last=$(pid)

problems=0
if ! grep -q '^Status: ok' <<<"$said"; then
  echo "Home didn't open:"; printf '%s\n' "$said" | sed 's/^/  /'
  problems=1
fi
if [ -z "$first" ] || [ "$first" != "$last" ]; then
  echo "Home's process died within $SECONDS_UP seconds (it was ${first:-none}, and is ${last:-none})."
  problems=1
fi
# Kolahal's processes: home, and those with a name after a colon (:script). The debug build's package goes on with a dot.
name="${PKG//./\\.}(:[a-z]+)?"
log=$(dev shell "logcat -b crash,system -d -T '$since'" 2>/dev/null | tr -d '\r' || true)
if [ -z "$log" ]; then
  echo "The emulator's log can't be read."
  problems=1
elif grep -qE "(Process|Cmdline): $name(,| |\$)|>>> $name <<<|ANR in $name( |\$)" <<<"$log"; then
  echo "The log has a crash or a freeze of Kolahal:"
  grep -E 'AndroidRuntime|DEBUG  |ANR in|Reason: ' <<<"$log" | head -60 | sed 's/^/  /'
  problems=1
fi
if [ "$problems" != 0 ]; then echo "The Play build doesn't start as it should: don't release it."; exit 1; fi
echo "The Play build starts, and home still runs after $SECONDS_UP seconds, with no crash in the log."
