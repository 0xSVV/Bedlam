#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."

# This test runner owns a disposable emulator on a clean CI host.
sdk=${ANDROID_HOME:?ANDROID_HOME is required}
tools_dir="$sdk/cmdline-tools/latest/bin"
image='system-images;android-29;google_apis;x86_64'
adb="$sdk/platform-tools/adb"
serial=emulator-5554
if "$adb" devices | awk -v serial="$serial" '$1 == serial { found = 1 } END { exit !found }'; then
  echo "Android test emulator serial is already in use" >&2
  exit 1
fi

scratch=$(mktemp -d)
export ANDROID_AVD_HOME="$scratch/avd"
emulator_pid=
fixture_pid=
cleanup() {
  local status=$?
  if [ -n "$emulator_pid" ]; then
    "$adb" -s "$serial" emu kill >/dev/null 2>&1 || kill "$emulator_pid" 2>/dev/null || true
    wait "$emulator_pid" 2>/dev/null || true
  fi
  if [ -n "$fixture_pid" ]; then
    kill "$fixture_pid" 2>/dev/null || true
    wait "$fixture_pid" 2>/dev/null || true
  fi
  if [ "$status" -ne 0 ]; then
    tail -n 40 "$scratch/emulator.log" "$scratch/fixture.log" 2>/dev/null || true
  fi
  rm -rf "$scratch"
}
trap cleanup EXIT

mkdir -p "$ANDROID_AVD_HOME"
(yes || true) | "$tools_dir/sdkmanager" --install 'emulator' "$image"
printf 'no\n' | "$tools_dir/avdmanager" create avd --name bedlam-ci --package "$image"
"$sdk/emulator/emulator" -avd bedlam-ci -port 5554 -no-window -no-audio -no-snapshot -no-boot-anim \
  -gpu swiftshader_indirect >"$scratch/emulator.log" 2>&1 &
emulator_pid=$!

(cd hysteria/golib && go build -o "$scratch/dnsfixture" ./cmd/dnsfixture)
"$scratch/dnsfixture" >"$scratch/fixture.log" 2>&1 &
fixture_pid=$!
curl --silent --show-error --fail --retry 8 --retry-connrefused --retry-delay 1 --max-time 2 http://127.0.0.1:18080/ >/dev/null

timeout 150s "$adb" -s "$serial" wait-for-device
deadline=$((SECONDS + 180))
while [ "$("$adb" -s "$serial" shell getprop sys.boot_completed | tr -d '\r')" != 1 ]; do
  if [ "$SECONDS" -ge "$deadline" ]; then
    echo "Android test emulator did not boot" >&2
    exit 1
  fi
  sleep 2
done
"$adb" -s "$serial" shell input keyevent KEYCODE_WAKEUP
"$adb" -s "$serial" shell wm dismiss-keyguard
"$adb" -s "$serial" install -t app/build/outputs/apk/debug/app-x86_64-debug.apk
"$adb" -s "$serial" install -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk

for test_class in HysteriaStartupCancellationTest DirectDnsVpnTest SystemProxyIsolationTest; do
  result="$scratch/$test_class.log"
  timeout 120s "$adb" -s "$serial" shell am instrument -w -e class "ru.shapovalov.bedlam.$test_class" \
    ru.shapovalov.bedlam.test/androidx.test.runner.AndroidJUnitRunner | tee "$result"
  if ! awk '/^OK \([1-9][0-9]* tests?\)/ { pass = 1 } END { exit !pass }' "$result"; then
    echo "Android fixture test failed ($test_class)" >&2
    exit 1
  fi
done
