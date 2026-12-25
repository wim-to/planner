#!/bin/bash
# Notification icons on Android 17 and later (docs/testing.md, "Emulator tests"): installs the debug APK on a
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
# remind ID KIND TITLE [TARGET]: what the alarm sends (Alarms.encode).
remind() {
  local json="{\"id\":\"$1\",\"at\":$now,\"kind\":\"$2\",\"title\":\"$3\",\"whenMs\":$((now + 3600000)),\"allDay\":false,\"target\":\"${4:-task:$1}\",\"hours\":0}"
  adb shell "am broadcast -n $PKG/to.wim.planner.notify.ReminderReceiver --es reminder '$json'" > /dev/null
  sleep 2
}

# clear: "Clear all" in the shade (the running timer stays).
clear() {
  adb shell cmd statusbar expand-notifications
  sleep 2
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
  local at
  at=$($UI find "$OUT/ui.xml" "Clear all") && adb shell input tap $at
  sleep 2
  adb shell cmd statusbar collapse
  sleep 1
}

# look NAME: the shade, every bundle opened in turn, and what Android keeps about each notification.
look() {
  # Android regroups an app's bundles a few seconds after they change.
  sleep 8
  adb shell dumpsys notification --noredact > "$OUT/dumpsys-$1.txt"
  grep -E "NotificationRecord\(.*pkg=($PKG|android) .*(groupKey|GROUP_SUMMARY)" "$OUT/dumpsys-$1.txt" \
    | sed -E 's/.*id=([0-9-]+) .*channel=([a-z_A-Z]+).*flags=([A-Z_|]+).*groupKey=([^ ]+).*/id=\1 channel=\2 flags=\3 group=\4/' > "$OUT/records-$1.txt"
  local n
  n=$(grep -c "pkg=$PKG" "$OUT/dumpsys-$1.txt")
  local agg
  agg=$(grep -c "Aggregate_Alerting\|ranker_group" "$OUT/records-$1.txt")
  result "$( [ "$agg" = 0 ] && echo PASS || echo FAIL )" "$1" "$n records, $agg in Android's own bundle" "$1-a.png"
  adb shell cmd statusbar expand-notifications
  sleep 2
  shot "$1-a"
  local i=0 at
  for y in 1 2 3 4; do
    at=$($UI find "$OUT/shots/$1-a.xml" "Expand" --contains) || break
    i=$((i + 1))
    adb shell input tap $at
    sleep 2
    shot "$1-b$i"
    cp "$OUT/shots/$1-b$i.xml" "$OUT/shots/$1-a.xml"
  done
  adb shell cmd statusbar collapse
  sleep 1
}

# cancel ID: the app takes a notification away (as a quick action or the app opening does). Only
# Planner itself can start this name (MainActivity.fromPlanner); adb can as root.
cancel() { adb shell am start -n $PKG/to.wim.planner.TapActivity --ei cancel "$1" > /dev/null; sleep 2; adb shell input keyevent KEYCODE_HOME; sleep 1; }

# A bundle that was cleared: Android takes its summary away with the last notification, and
# a new reminder of that kind must get a bundle of Planner's own again, never Android's.
remind o1 DEADLINE "Orphan 1"
remind o2 DEADLINE "Orphan 2"
remind o3 DEADLINE "Orphan 3"
look 0-tasks
for id in $(grep "channel=tasks flags=AUTO_CANCEL group" "$OUT/records-0-tasks.txt" | sed -E 's/id=([0-9-]+).*/\1/'); do cancel "$id"; done
remind o4 DEADLINE "Orphan 4"
look 0-after-new
for id in $(grep "channel=tasks flags=AUTO_CANCEL group" "$OUT/records-0-after-new.txt" | sed -E 's/id=([0-9-]+).*/\1/'); do cancel "$id"; done
look 0-children-gone
remind o5 DEADLINE "Orphan 5"
remind o6 DEADLINE "Orphan 6"
look 0-again

clear
# One of each kind: four bundles of one (Android may regroup "sparse" bundles itself).
remind s1 EVENT "Team meeting"
remind s2 BIRTHDAY "Alex"
remind s3 DEADLINE "Send the invoice"
remind s4 LONG_RUNNING "Timer"
look 1-one-each

clear
# As on the phone in the report: seven task reminders and a birthday.
for i in 1 2 3 4 5 6 7; do remind t$i DEADLINE "Task $i"; done
remind b1 BIRTHDAY "Alex"
look 2-seven-tasks

clear
# Several of each kind.
remind d1 DEADLINE "Update the timing"
remind d2 DEADLINE "Send the invoice"
remind d3 OVERDUE "Book the venue"
remind p1 PLANNING "Write the report"
remind e1 EVENT "Team meeting"
remind e2 EVENT "Dentist"
remind b2 BIRTHDAY "Sam"
look 3-mixed

clear
# A routine's reminder is snoozed (by Android or another app) while Android stops Planner and starts it
# again. While snoozed nothing of it may show, above all no empty summary; after it the reminder itself
# must be back. Snoozed again and ticked off meanwhile, nothing comes back. Its target is no task, so
# the made-up data doesn't say it is over; the reminders above are, and go all at once. The made-up
# data's own reminders and timer may come in between, so the checks look at this one and at summaries.
active() { adb shell cmd notification list | tr -d '\r' | grep "|$PKG|"; }
# hold MS: snoozes the notifications in $held, as an app with notification access does; the end of
# it is a snooze of a second.
hold() { for k in $held; do adb shell "cmd notification snooze --for $1 '$k'" > /dev/null; done; sleep 6; }
# "h1".hashCode()
H1=3273
# check STEP EXPECTED: how many of the reminder show, and that no summary shows alone.
check() {
  adb shell dumpsys notification --noredact > "$OUT/dumpsys-$1.txt"
  active > "$OUT/active-$1.txt"
  local n empty
  n=$(grep -c "|$H1|" "$OUT/active-$1.txt")
  empty=$(python3 android/scripts/emulator_ui.py empty-summaries "$OUT/dumpsys-$1.txt" "$OUT/active-$1.txt" "$PKG")
  result "$( [ "$n" = "$2" ] && [ "$empty" = 0 ] && echo PASS || echo FAIL )" "$1" "reminder shows: $n (expected $2), empty summaries: $empty" "${3:-}"
}
remind h1 ROUTINE "Vitamins" "other:h1"
held=$(active)
check 4-shown 1
# With a Wear OS dismissal id Wear OS removes a reminder that comes back from a snooze (docs/decisions.md, 2026-12-25).
ids=$(grep -c "dismissalId=" "$OUT/dumpsys-4-shown.txt")
result "$( [ "$ids" = 0 ] && echo PASS || echo FAIL )" 4-no-dismissal-id "$ids notifications with a Wear OS dismissal id"
hold 600000
check 4-snoozed 0
adb shell "kill -9 \$(pidof $PKG)"
sleep 2
adb shell am start -W -n $ACT > /dev/null
sleep 8
adb shell input keyevent KEYCODE_HOME
check 4-restarted 0
hold 1000
adb shell cmd statusbar expand-notifications
sleep 2
shot 4-back
adb shell cmd statusbar collapse
check 4-back 1 4-back.png
held=$(active)
hold 600000
cancel $H1
hold 1000
check 4-ticked-off 0

{
  echo "# Notification icons"
  echo
  echo "Android $(adb shell getprop ro.build.version.release | tr -d '\r') (SDK $(adb shell getprop ro.build.version.sdk | tr -d '\r'))"
  echo
  $UI report "$OUT/results.tsv"
  echo
  for f in "$OUT"/shots/*.png; do echo "![$(basename "$f")](shots/$(basename "$f"))"; done
} > "$OUT/README.md"
adb logcat -d > "$OUT/logcat.txt" 2> /dev/null
exit $FAILED
