#!/usr/bin/env bash
# Runs the device tests (app/src/androidTest) on one or two emulators at once. With two, each runs
# half the tests (AndroidJUnitRunner's sharding), so the whole suite takes about half as long.
#
#   tools/device-tests.sh                    # the whole suite, without the picture tools (@PictureTool) and the night tests (@NightTest)
#   tools/device-tests.sh --class com.mtwabpin.kolahal.ui.scripts.ScriptSheetTest,com.mtwabpin.kolahal.data.LogMarksTest
#   tools/device-tests.sh --emulators 1      # one emulator, when memory is short
#   tools/device-tests.sh --keep             # leave the emulators running: the next run starts sooner
#   tools/device-tests.sh --arg theme=nord   # an instrumentation argument for the tests (-e theme nord); repeatable
#
# - Emulators only, never a phone: the tests install a debug build and change its settings.
# - How many: --emulators 1|2, or by default 2 when 12 GB or more is free (each needs about 4 GB),
#   else 1. An emulator of kolahal_test already running (emulator-5554, emulator-5556) is used; another
#   AVD on those ports (kolahal_17, another project's) stops the run. For two, one of kolahal_test that
#   runs without -read-only is restarted read-only first: two copies of an AVD need it.
# - It starts the missing ones from the kolahal_test AVD, read-only, so two can run from one AVD and
#   nothing a test does is kept, on the host's GPU (-gpu host). It stops the ones it started, unless --keep.
# - On an emulator it didn't start (left by --keep, or started by hand) the app's data is cleared
#   first: what an earlier run, or use by hand, left there makes tests skip.
# - It takes away the PIN that KeystoreWrapperTest gives the emulator, if a run was killed before the test did.
# - It warns when an emulator draws in software: the shader tests that time a one-off fail there.
# - Window animations are off, as in Gradle's runs (testOptions.animationsDisabled).
# - It says how many tests were skipped (an assumption that didn't hold) and names them: Android
#   counts a skipped test as a passed one.
# - Exit status 0 only when every test passed. Each emulator's output is in app/build/device-tests/.
set -euo pipefail
cd "$(dirname "$0")/.."

SDK=${ANDROID_HOME:-$HOME/.apps/Android/SDK}
ADB=${ADB:-adb}
AVD=kolahal_test
APP_PACKAGE=com.mtwabpin.kolahal.debug
TEST_PACKAGE=$APP_PACKAGE.test
RUNNER=androidx.test.runner.AndroidJUnitRunner
PICTURE_TOOL=com.mtwabpin.kolahal.PictureTool
NIGHT_TEST=com.mtwabpin.kolahal.night.NightTest
# KeystoreWrapperTest's PIN: change both together.
TEST_PIN=4719
OUT=app/build/device-tests

emulators=""
classes=""
keep=false
extra=()
while [ $# -gt 0 ]; do
  case "$1" in
    --emulators) emulators=$2; shift 2 ;;
    --class) classes=$2; shift 2 ;;
    --keep) keep=true; shift ;;
    --arg) extra+=(-e "${2%%=*}" "${2#*=}"); shift 2 ;;
    -h|--help) sed -n '2,25p' "$0"; exit 0 ;;
    *) echo "Unknown option $1 (see --help)" >&2; exit 2 ;;
  esac
done
if [ -z "$emulators" ]; then
  free_gb=$(awk '/^MemAvailable:/ { print int($2 / 1048576) }' /proc/meminfo)
  emulators=$([ "$free_gb" -ge 12 ] && echo 2 || echo 1)
  echo "Free memory: ${free_gb} GB, so $emulators emulator(s)."
fi
case "$emulators" in 1|2) ;; *) echo "--emulators takes 1 or 2" >&2; exit 2 ;; esac

serials=()
for i in $(seq 0 $((emulators - 1))); do serials+=("emulator-$((5554 + 2 * i))"); done
mkdir -p "$OUT"
start=$(date +%s)

booted() { [ "$("$ADB" -s "$1" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; }

# Only kolahal_test is for these tests. Another AVD (kolahal_17, or another project's) may hold one of these
# ports, perhaps paused: never test on it or close it. Its console says its name even when paused.
for s in "${serials[@]}"; do
  "$ADB" devices | grep -q "^$s[[:space:]]" || continue
  name=$( { timeout 10 "$ADB" -s "$s" emu avd name 2>/dev/null || true; } | head -1 | tr -d '\r')
  if [ "$name" != "$AVD" ]; then
    echo "$s runs ${name:-an emulator that gives no name}, not $AVD: the tests run only on $AVD, and this one is left alone." >&2
    echo "Close it, or wait until it's done." >&2
    exit 1
  fi
done

# Two copies of one AVD run only when both are read-only. A copy started without -read-only (by hand,
# or by Gradle) is stopped here and started again below, read-only. It's a test AVD: nothing is lost.
if [ "$emulators" -gt 1 ]; then
  for pid in $(pgrep -f "qemu-system.*-avd $AVD" || true); do
    if ! tr '\0' ' ' < "/proc/$pid/cmdline" | grep -q -- ' -read-only'; then
      echo "An emulator of $AVD runs without -read-only: restarting it read-only, so two can run."
      kill "$pid" 2>/dev/null || true
      for _ in $(seq 1 60); do kill -0 "$pid" 2>/dev/null || break; sleep 1; done
      sleep 3
    fi
  done
fi

# Start the emulators that aren't running, then build while they boot.
started=()
for s in "${serials[@]}"; do
  if booted "$s"; then continue; fi
  port=${s#emulator-}
  echo "Starting $s…"
  # Without the caller's open files: a run under flock would hand its locks to an emulator that
  # --keep leaves running, and every later run waiting on them would hang until it stops.
  ( for fd in /proc/$BASHPID/fd/*; do n=${fd##*/}; [ "$n" -gt 2 ] && eval "exec $n>&-"; done
    exec nohup "$SDK/emulator/emulator" -avd "$AVD" -port "$port" -read-only -no-window -no-audio \
      -no-boot-anim -no-snapshot-load -gpu host > "$OUT/$s.log" 2>&1 ) &
  started+=("$s")
done
stop_started() {
  $keep && return 0
  for s in "${started[@]}"; do "$ADB" -s "$s" emu kill > /dev/null 2>&1 || true; done
}
trap stop_started EXIT

echo "Building the debug app and its tests…"
./gradlew --no-daemon -q :app:assembleDebug :app:assembleDebugAndroidTest
app_apk=app/build/outputs/apk/debug/app-debug.apk
test_apk=app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

for s in "${serials[@]}"; do
  for _ in $(seq 1 90); do booted "$s" && break; sleep 4; done
  booted "$s" || { echo "$s didn't start; see $OUT/$s.log" >&2; exit 1; }
done
# A freshly booted emulator is busy for a while (package scans, dexopt): let it settle.
[ ${#started[@]} -gt 0 ] && sleep 30

# An emulator started without -gpu host may draw in software (SwiftShader or llvmpipe). A shader frame
# then takes a few hundred ms, and the tests that wait for a one-off shader to end fail ("it doesn't end").
software=()
for s in "${serials[@]}"; do
  if "$ADB" -s "$s" shell dumpsys SurfaceFlinger 2>/dev/null | grep -m1 '^GLES:' | grep -qiE 'swiftshader|llvmpipe|lavapipe'; then
    software+=("$s")
  fi
done
if [ ${#software[@]} -gt 0 ]; then
  echo "Warning: ${software[*]} draws in software, so shader tests will be slow and timing tests can fail." >&2
  echo "  Start the emulator with -gpu host." >&2
fi

# A PIN left by a killed run is in the AVD's own data when that run wrote there, so an emulator started here can have it
# too. Another PIN stays.
for s in "${serials[@]}"; do
  if "$ADB" -s "$s" shell locksettings clear --old "$TEST_PIN" 2>/dev/null | grep -q 'credential cleared'; then
    echo "$s still had the PIN of a run that was killed: taken away."
  fi
done

echo "Installing on ${serials[*]}…"
# Wait for these installs only: a plain `wait` would also wait for the emulators started above.
installs=()
for s in "${serials[@]}"; do
  ( "$ADB" -s "$s" install -r -t "$app_apk" > /dev/null && "$ADB" -s "$s" install -r -t "$test_apk" > /dev/null ) &
  installs+=($!)
done
for p in "${installs[@]}"; do wait "$p" || { echo "Installing failed; see the output above." >&2; exit 1; }; done
# An emulator this run didn't start keeps the app's data. A plugin, card or feed left there by an
# earlier run, or by hand, makes the tests that add their own skip.
for s in "${serials[@]}"; do
  [[ " ${started[*]} " == *" $s "* ]] && continue
  echo "$s was running already: clearing the app's data."
  "$ADB" -s "$s" shell pm clear "$APP_PACKAGE" > /dev/null
done

echo "Running the tests on $emulators emulator(s)…"
pids=()
for i in "${!serials[@]}"; do
  s=${serials[$i]}
  # -r: each test's result code, so the skipped ones can be counted (the summary counts them as passed).
  args=(-w -r --no-window-animation -e numShards "$emulators" -e shardIndex "$i")
  # The whole suite leaves out the picture tools (@PictureTool) and the tests for a night (@NightTest); --class runs whatever it names.
  if [ -n "$classes" ]; then args+=(-e class "$classes"); else args+=(-e notAnnotation "$PICTURE_TOOL,$NIGHT_TEST"); fi
  args+=("${extra[@]}")
  ( t0=$(date +%s)
    "$ADB" -s "$s" shell am instrument "${args[@]}" "$TEST_PACKAGE/$RUNNER" > "$OUT/shard-$i.txt" 2>&1 || true
    echo "$(( $(date +%s) - t0 ))" > "$OUT/shard-$i.seconds" ) &
  pids+=($!)
done
for p in "${pids[@]}"; do wait "$p"; done

# The tests that were skipped, as class#test: an assumption that didn't hold ends a test with code -4.
skipped_in() {
  awk '{ sub(/\r$/, "") }
    /^INSTRUMENTATION_STATUS: class=/ { c = substr($0, 31) }
    /^INSTRUMENTATION_STATUS: test=/ { t = substr($0, 30) }
    /^INSTRUMENTATION_STATUS_CODE: -4$/ { print c "#" t }' "$1"
}

# Each shard ends with "OK (n tests)" or "Tests run: n,  Failures: m"; anything else is a crash.
total=0; failed=0; skips=0; broken=false
for i in "${!serials[@]}"; do
  f="$OUT/shard-$i.txt"
  ran=$(sed -n 's/^OK (\([0-9]*\) tests\?)\r\?$/\1/p; s/^Tests run: \([0-9]*\),.*/\1/p' "$f" | tail -1)
  fails=$(sed -n 's/^Tests run: [0-9]*,  Failures: \([0-9]*\).*/\1/p' "$f" | tail -1)
  skipped=$(skipped_in "$f")
  n=$(printf '%s' "$skipped" | grep -c . || true)
  echo "${serials[$i]}: ${ran:-?} tests, ${fails:-0} failed, $n skipped, $(cat "$OUT/shard-$i.seconds")s"
  if [ -z "$ran" ]; then broken=true; echo "  It didn't finish. The end of its output:"; tail -15 "$f" | sed 's/^/    /'; fi
  total=$((total + ${ran:-0})); failed=$((failed + ${fails:-0})); skips=$((skips + n))
  [ "$n" -gt 0 ] && { echo "  Skipped:"; printf '%s\n' "$skipped" | sed 's/^/    /'; }
  [ "${fails:-0}" -gt 0 ] && sed -n '/^There w[a-z]* [0-9]* failure/,/^FAILURES!!!/p' "$f" | grep -v '^\s*at androidx\|^\s*at java\|^\s*at org.junit\|^\s*at android\.' | head -60
done
echo "In all: $total tests, $failed failed, $skips skipped, $(( $(date +%s) - start ))s from start to end."
if $broken || [ "$failed" -gt 0 ]; then exit 1; fi
