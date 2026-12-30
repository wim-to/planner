#!/bin/bash
# The watch app on a Wear OS emulator (docs/testing.md, "Emulator tests"): made-up data as if the
# phone had sent it (the debug-only WatchDemoActivity), then a picture of every screen, also with
# no data and signed out. Pictures only, plus a crash check: what a screen does is tested on the JVM.
#
#   bash android/scripts/wear-flows.sh <wear-debug.apk> <out-folder>
set -u
APK="$1"
OUT="$2"
PKG=to.wim.planner.debug
MAIN=$PKG/to.wim.planner.wear.MainActivity
DEMO=$PKG/to.wim.planner.wear.demo.WatchDemoActivity
mkdir -p "$OUT/shots"
: > "$OUT/results.tsv"

log() { echo "[$(date +%H:%M:%S)] $*"; }
result() {
  printf '%s\t%s\t%s\t%s\t%s\n' "$1" "$FLOW" "$2" "$3" "${4:-}" >> "$OUT/results.tsv"
  log "$1 [$FLOW] $2: $3"
}
shot() {
  adb exec-out screencap -p > "$OUT/shots/$FLOW-$1.png"
  result OK "$1" "picture" "$FLOW-$1.png"
}
# seed [data] [language]: the watch gets the demo data (full, idle, empty or signedout) and the app restarts.
seed() {
  adb shell am force-stop $PKG
  adb shell am start -W -n $DEMO ${1:+--es data $1} ${2:+--es lang $2} > /dev/null
  sleep 2
}
# open [screen]: the app on a screen (calendar, tasks, routines, time, timer, start, filter, task/<id>, item/<key>, routine/<key>).
open() {
  adb shell am start -W -n $MAIN ${1:+--es screen $1} > /dev/null
  sleep 4
}
up() { adb shell input swipe 225 380 225 120 300; sleep 1.5; }
back() { adb shell input keyevent KEYCODE_BACK; sleep 1.5; }

adb install -r -g "$APK" > /dev/null || { echo "install failed"; exit 1; }
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
adb logcat -c

for theme in round; do
  FLOW=main
  seed
  # The first start after installing shows the system's "Starting…" for a while: wait it out.
  open calendar; sleep 15
  open calendar;  shot calendar; up; shot calendar-scrolled; up; shot calendar-scrolled-2; up; shot calendar-scrolled-3
  open routines;  shot routines; up; shot routines-scrolled
  open routine/r1; shot routine
  open tasks;     shot tasks; up; shot tasks-scrolled
  open time;      shot time; up; shot time-scrolled
  open timer;     shot timer
  open start;     shot start
  open task/t1;   shot task-late; up; shot task-late-scrolled
  open item/ev:lunch;   shot item-place; up; shot item-place-scrolled
  open item/ev:roadmap; shot item-invite; up; shot item-invite-scrolled
  open item/ev:slot;    shot item-slot
  open item/ev:vakantie; shot item-whole-days
  open tasks;     up; up; up; up; shot tasks-end
  open filter;    shot filter; up; shot filter-scrolled
  # The tiles as Wear OS shows them, with the icon it draws on top itself (manifest, android:icon).
  FLOW=tiles
  for tile in Timer Next Tasks Routines; do
    adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile \
      --ecn component $PKG/to.wim.planner.wear.tiles.${tile}Tile > "$OUT/tile.txt"
    cat "$OUT/tile.txt"
    index=$(grep -oE 'Index=\[[0-9]+' "$OUT/tile.txt" | grep -oE '[0-9]+$')
    adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index "${index:-0}"
    sleep 8
    shot "$(echo "$tile" | tr '[:upper:]' '[:lower:]')"
  done
  # Signed out, every tile says to open Planner on the phone.
  FLOW=tiles-signedout
  seed signedout
  for index in 0 1 2 3; do
    adb shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index $index > /dev/null
    sleep 6
    shot "$index"
  done
  FLOW=idle
  seed idle
  open time;  shot time
  open timer; shot timer
  FLOW=empty
  seed empty
  open calendar; shot calendar
  open tasks;    shot tasks
  open time;     shot time
  FLOW=signedout
  seed signedout
  open calendar; shot calendar
  # The questions and the forms.
  FLOW=ask
  seed
  adb shell am start -W -n $MAIN --es screen timer --es action stop > /dev/null; sleep 3; shot stop
  seed
  open calendar; for _ in 1 2 3 4 5 6 7 8; do up; done; shot calendar-end
  # The "+" at the foot; it asks for the title at once: back to the form.
  adb shell input tap 227 420; sleep 5; shot new-event-title; back; shot new-event; up; shot new-event-scrolled
  # A small round watch, large text and the longest language together.
  FLOW=small
  adb shell wm size 384x384; adb shell settings put system font_scale 1.24; sleep 4
  # Twice: right after the screen changes size the first one can come too late for the app.
  seed full de; seed full de
  open calendar;  shot calendar; up; shot calendar-scrolled; up; shot calendar-scrolled-2
  open tasks;     shot tasks
  open routines;  shot routines
  open time;      shot time
  open timer;     shot timer
  open routine/r1; shot routine
  open item/ev:roadmap;  shot item-invite
  open item/ev:vakantie; shot item-whole-days
  open filter;    shot filter
  seed empty de
  open calendar;  shot empty
  adb shell wm size reset; adb shell settings put system font_scale 1.0
done

FLOW=health
adb logcat -d > "$OUT/logcat.txt"
if grep -E "FATAL EXCEPTION|ANR in $PKG" "$OUT/logcat.txt" > "$OUT/crashes.txt"; then
  result FAIL crashes "the watch app crashed or froze: see crashes.txt"
else
  result OK crashes "no crash or freeze in logcat"
fi

{
  echo "# Watch emulator pictures"
  echo
  echo "| | Flow | Step | Detail | Screen |"
  echo "|---|---|---|---|---|"
  while IFS=$'\t' read -r ok flow step detail file; do
    mark="✅"; [ "$ok" = FAIL ] && mark="❌"
    link=""; [ -n "$file" ] && link="[$file](shots/$file)"
    echo "| $mark | $flow | $step | $detail | $link |"
  done < "$OUT/results.tsv"
} > "$OUT/README.md"
grep -q "^FAIL" "$OUT/results.tsv" && exit 1
exit 0
