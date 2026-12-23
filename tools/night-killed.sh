#!/usr/bin/env bash
# Kills the first start after an update from 1.15 at random moments, many times, and checks that nothing of the
# user's is lost (KilledUpdateTest: its seed and check). On an emulator only.
#
#   tools/night-killed.sh                             # 30 rounds on emulator-5554
#   tools/night-killed.sh --serial emulator-5556 --rounds 200 --seed 1234
#
# - The debug app and its tests must be built (:app:assembleDebug :app:assembleDebugAndroidTest). It installs them.
# - Each round puts the seeded data in place, starts Kolahal and kills it 1 to 6 times after up to 2.5 seconds, lets
#   the last start finish, and compares. A round that fails is named, and the rounds go on.
# - The app has no internet meanwhile, so no update changes a plugin or a shader. Its data is put back at the end.
# - Exit status 0 only when every round passed. The output is in app/build/night-killed/.
set -euo pipefail
cd "$(dirname "$0")/.."

ADB=${ADB:-adb}
PKG=com.mtwabpin.kolahal.debug
HOME_ACTIVITY=$PKG/com.mtwabpin.kolahal.MainActivity
CLASS=com.mtwabpin.kolahal.night.KilledUpdateTest
OUT=app/build/night-killed

serial=emulator-5554
rounds=30
seed=$((RANDOM))
while [ $# -gt 0 ]; do
  case "$1" in
    --serial) serial=$2; shift 2 ;;
    --rounds) rounds=$2; shift 2 ;;
    --seed) seed=$2; shift 2 ;;
    -h|--help) sed -n '2,14p' "$0"; exit 0 ;;
    *) echo "Unknown option $1 (see --help)" >&2; exit 2 ;;
  esac
done
case "$serial" in
  emulator-*) ;;
  *) echo "$serial is no emulator: this replaces the app's data, so it runs on emulators only." >&2; exit 2 ;;
esac
mkdir -p "$OUT"
RANDOM=$seed

# Without this script's input: adb shell reads it otherwise.
dev() { "$ADB" -s "$serial" "$@" < /dev/null; }

# The app's data as an archive, and back. Only the folders that hold data: code and caches are Android's.
save() { dev exec-out "run-as $PKG sh -c 'tar -cf - \$(ls -d files databases shared_prefs no_backup 2>/dev/null)'" > "$1"; }
restore() {
  dev shell am force-stop "$PKG"
  dev shell "run-as $PKG rm -rf files databases shared_prefs no_backup"
  "$ADB" -s "$serial" exec-in "run-as $PKG tar -xf -" < "$1"
}

# One of KilledUpdateTest's halves; true when it passed. A skipped one counts as failed.
half() {
  local out=$OUT/$1-$2.txt
  dev shell am instrument -w -r -e class "$CLASS#$1" -e phase "$1" -e round "$2" "$PKG.test/androidx.test.runner.AndroidJUnitRunner" > "$out" 2>&1 || true
  grep -q '^OK (1 test)' "$out" && ! grep -q 'STATUS_CODE: -[34]' "$out"
}

echo "Installing on $serial…"
dev install -r -t app/build/outputs/apk/debug/app-debug.apk > /dev/null
dev install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk > /dev/null

# A first start makes the folders, so there is something to save.
dev shell am start -n "$HOME_ACTIVITY" > /dev/null
sleep 8
dev shell am force-stop "$PKG"
save "$OUT/before.tar"
[ -s "$OUT/before.tar" ] || { echo "The app's data can't be saved: nothing was changed." >&2; exit 1; }
finish() {
  echo "Putting the app's data back…"
  restore "$OUT/before.tar" || echo "That failed: it is in $OUT/before.tar" >&2
  dev shell cmd connectivity set-package-networking-enabled true "$PKG" > /dev/null 2>&1 || true
  dev shell cmd connectivity set-chain3-enabled false > /dev/null 2>&1 || true
}
trap finish EXIT
dev shell cmd connectivity set-chain3-enabled true > /dev/null
dev shell cmd connectivity set-package-networking-enabled false "$PKG" > /dev/null

echo "Making the data that 1.15 leaves…"
half seed 0 || { echo "The seeding failed:" >&2; tail -30 "$OUT/seed-0.txt" >&2; exit 1; }
dev shell am force-stop "$PKG"
save "$OUT/seeded.tar"

echo "$rounds rounds, seed $seed"
failed=0
for round in $(seq 1 "$rounds"); do
  restore "$OUT/seeded.tar"
  dev logcat -b crash -c || true
  kills=$((RANDOM % 6 + 1))
  said=""
  for _ in $(seq 1 "$kills"); do
    ms=$((RANDOM % 2500))
    said+=" $ms"
    # In one shell on the emulator, so the time is right. -W isn't used: the kill comes while it still starts.
    dev shell "am start -n $HOME_ACTIVITY > /dev/null 2>&1; sleep $((ms / 1000)).$(printf %03d $((ms % 1000))); am force-stop $PKG"
  done
  # The last start is left alone until its work is done.
  dev shell am start -n "$HOME_ACTIVITY" > /dev/null
  for _ in $(seq 1 60); do
    dev shell "run-as $PKG sh -c 'test -e files/shaders/box-done && grep -q taken_over shared_prefs/library_updates.xml'" && break
    sleep 1
  done
  sleep 3
  crashed=$(dev logcat -b crash -d | grep -c "Process: $PKG" || true)
  dev shell am force-stop "$PKG"
  bad=""
  half check "$round" || bad="data"
  [ "$crashed" -gt 0 ] && { bad="$bad crash"; dev logcat -b crash -d > "$OUT/crash-$round.txt" || true; }
  if [ -n "$bad" ]; then
    failed=$((failed + 1))
    echo "Round $round failed ($bad), killed after ms:$said"
    sed -n '/^There w[a-z]* [0-9]* failure/,/^FAILURES!!!/p' "$OUT/check-$round.txt" | grep -v '^\s*at ' | head -30
  else
    echo "Round $round is well, killed after ms:$said"
  fi
done
echo "$rounds rounds, $failed failed, seed $seed"
[ "$failed" -eq 0 ]
