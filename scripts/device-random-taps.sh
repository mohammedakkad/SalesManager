#!/usr/bin/env bash
# device-random-taps.sh APK PACKAGE [rounds] [events]
# A careless user of the finished application: Android's own monkey taps, swipes and types at random in the random shop
# (docs/kmp/random-shop.md). The application may not stop, and afterwards the money and the stock have to add up.
# Before that, one sale is printed and saved on purpose (device-print-and-save.py).
# Needs a device that allows `adb root`: the data of an application that is not debuggable is written from outside.
set -euo pipefail
cd "$(dirname "$0")/.."
apk=$1 package=$2 rounds=${3:-6} events=${4:-2500}
reports=${RANDOM_TAPS_REPORTS:-/tmp/seller-random-taps}
home=/data/data/$package
mkdir -p "$reports"

adb install -r -t -g "$apk"
adb root
adb wait-for-device
# Without a network nothing reaches a server, and the account stays the one that was confirmed.
adb shell 'svc wifi disable; svc data disable'
adb logcat -c || true
adb shell settings put global hide_error_dialogs 1 # those of the emulator's own programs; monkey tells about this application

finish() {
  result=$?
  adb logcat -b crash -d > "$reports/crash.log" || true
  adb exec-out screencap -p > "$reports/last.png" || true
  adb shell 'svc wifi enable; svc data enable' || true
  [[ $result -eq 0 ]] || tail -n 60 "$reports/crash.log"
  return $result
}
trap finish EXIT

for round in $(seq "$rounds"); do
  adb shell am force-stop "$package"
  adb shell pm clear "$package" > /dev/null
  [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" -lt 33 ]] || adb shell pm grant "$package" android.permission.POST_NOTIFICATIONS
  scripts/random-shop-app-data.py make "$reports/data"
  adb shell mkdir -p "$home/databases" "$home/files/datastore"
  adb push "$reports/data/shop.db" "$home/databases/sales_manager.db" > /dev/null
  adb push "$reports/data/settings.preferences_pb" "$home/files/datastore/settings.preferences_pb" > /dev/null
  adb shell "chown -R \$(stat -c %u:%g $home) $home/databases $home/files && restorecon -R $home"

  adb shell am start -W -n "$package/com.trader.salesmanager.MainActivity"
  # The taps of the last round may have pulled down Android's own panel, and it stays over every application.
  adb shell cmd statusbar collapse || true
  # Only the home page of an opened shop has this text.
  opened=
  for try in 1 2 3 4 5; do
    sleep 6
    adb shell 'rm -f /sdcard/window.xml; uiautomator dump /sdcard/window.xml' > /dev/null || true
    adb shell cat /sdcard/window.xml > "$reports/round-$round.xml" || true
    if grep -q 'إجمالي اليوم' "$reports/round-$round.xml"; then opened=yes; break; fi
    # A slow emulator's own launcher may stop answering, and its dialog covers everything. Not when it is about this application.
    if grep -q "isn't responding\|has stopped" "$reports/round-$round.xml" && ! grep -q 'مدير المبيعات' "$reports/round-$round.xml"; then
      close=$(sed -n 's/.*text="Close app"[^>]*bounds="\[\([0-9]*\),\([0-9]*\)\]\[\([0-9]*\),\([0-9]*\)\]".*/\1 \2 \3 \4/p' "$reports/round-$round.xml")
      read -r left top right bottom <<< "${close:-0 0 0 0}"
      adb shell input tap $(((left + right) / 2)) $(((top + bottom) / 2))
    fi
    echo "Round $round, look $try: $(grep -o 'text="[^"]\+"\|package="[^"]*"' "$reports/round-$round.xml" | sort -u | head -n 30 | tr '\n' ' ')"
  done
  adb exec-out screencap -p > "$reports/round-$round.png" || true
  [[ -n "$opened" ]] || { adb shell dumpsys window | grep mCurrentFocus || true; echo "::error title=Random taps::the shop did not open"; exit 1; }

  if [[ $round -eq 1 ]]; then
    scripts/device-print-and-save.py "$package" "$reports/data/shop.db" "$reports"
    adb shell am start -W -n "$package/com.trader.salesmanager.MainActivity" > /dev/null
  fi

  if ! adb shell monkey -p "$package" -s "$round" --throttle 40 --pct-syskeys 0 --pct-anyevent 0 --kill-process-after-error -v "$events" \
      > "$reports/monkey-$round.log" 2>&1 || ! grep -q 'Monkey finished' "$reports/monkey-$round.log"; then
    echo "::error title=Random taps::round $round stopped the application"
    grep -A40 -m1 'CRASH\|NOT RESPONDING\|Monkey aborted' "$reports/monkey-$round.log" || tail -n 40 "$reports/monkey-$round.log"
    exit 1
  fi
  adb shell am force-stop "$package"
  for part in '' -wal -shm; do
    rm -f "$reports/after-$round.db$part"
    adb pull "$home/databases/sales_manager.db$part" "$reports/after-$round.db$part" > /dev/null 2>&1 || [[ -n "$part" ]]
  done
  echo "Round $round, $events events: $(scripts/random-shop-app-data.py check "$reports/after-$round.db")"
done
