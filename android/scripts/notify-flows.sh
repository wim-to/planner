#!/bin/bash
# Notification icons on Android 17 (docs/testing.md, "Emulator tests"): installs the debug APK on a
# running Android 17 emulator, shows several reminders of each kind the way the alarm does (so
# Android bundles them) and keeps screenshots of the shade, collapsed and expanded, plus what
# Android says about each notification (group, icon, extras). Run from the repository root with
# one emulator attached:
#
#   bash android/scripts/notify-flows.sh [path/to/app-debug.apk] [out-dir]
#
# Exits 1 when a reminder did not show.

set -u
APK=${1:-$(ls android/app/build/outputs/apk/debug/*.apk | head -1)}
OUT=${2:-notify-out}
PKG=to.wim.planner.debug
ACT=$PKG/to.wim.planner.MainActivity
UI="python3 android/scripts/emulator_ui.py"
mkdir -p "$OUT/shots"
: > "$OUT/results.tsv"
FAILED=0

log() { echo "[$(date +%H:%M:%S)] $*"; }
result() { printf '%s\tnotify\t%s\t%s\t%s\n' "$1" "$2" "$3" "${4:-}" >> "$OUT/results.tsv"; log "$1 $2: $3"; [ "$1" = FAIL ] && FAILED=1; }
shot() {
  adb exec-out screencap -p > "$OUT/shots/$1.png"
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/shots/$1.xml" > /dev/null 2>&1
}

adb root > /dev/null 2>&1
adb wait-for-device
sleep 3
log "Android $(adb shell getprop ro.build.version.release) (SDK $(adb shell getprop ro.build.version.sdk))"
adb install -r -g "$APK" > /dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2> /dev/null
# Demo mode: made-up data, no network, so the receiver needs no sign-in.
adb shell "run-as $PKG sh -c 'mkdir -p files && rm -f files/demo.seeded && printf \"view=week\ntheme=light\nlang=en\n\" > files/demo'"
adb shell am start -W -n $ACT > /dev/null
sleep 5
adb shell input keyevent KEYCODE_HOME

now=$(( $(date +%s) * 1000 ))
# remind ID KIND TITLE: what the alarm sends (Alarms.encode).
remind() {
  local json="{\"id\":\"$1\",\"at\":$now,\"kind\":\"$2\",\"title\":\"$3\",\"whenMs\":$((now + 3600000)),\"allDay\":false,\"target\":\"task:$1\",\"hours\":0}"
  adb shell "am broadcast -n $PKG/to.wim.planner.notify.ReminderReceiver --es reminder '$json'" > /dev/null
  sleep 2
}

remind d1 DEADLINE "Update the timing"
remind d2 DEADLINE "Send the invoice"
remind d3 OVERDUE "Book the venue"
remind p1 PLANNING "Write the report"
remind e1 EVENT "Team meeting"
remind e2 EVENT "Dentist"
remind b1 BIRTHDAY "Alex's birthday"
sleep 5

adb shell dumpsys notification --noredact > "$OUT/dumpsys.txt"
count=$(grep -c "pkg=$PKG" "$OUT/dumpsys.txt")
if [ "$count" -ge 7 ]; then result PASS "reminders shown" "$count notification records"; else result FAIL "reminders shown" "$count notification records"; fi
grep -E "NotificationRecord|groupKey|android.app.preferSmallIcon|icon=Icon|flags=" "$OUT/dumpsys.txt" | grep -A4 "pkg=$PKG" > "$OUT/records.txt" || true

adb shell cmd statusbar expand-notifications
sleep 2
shot 1-shade-collapsed
# Open each bundle: tap every expand button Android shows.
for i in 1 2 3 4; do
  at=$($UI find "$OUT/shots/1-shade-collapsed.xml" "Expand" --contains) || break
  adb shell input tap $at
  sleep 2
  shot "2-shade-expanded-$i"
  cp "$OUT/shots/2-shade-expanded-$i.xml" "$OUT/shots/1-shade-collapsed.xml"
done
adb shell cmd statusbar collapse

{
  echo "# Notification icons"
  echo
  echo "Android $(adb shell getprop ro.build.version.release | tr -d '\r') (SDK $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
  echo
  $UI report "$OUT/results.tsv"
  echo
  for f in "$OUT"/shots/*.png; do echo "![$(basename "$f")](shots/$(basename "$f"))"; done
} > "$OUT/README.md"
exit $FAILED
