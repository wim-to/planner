#!/bin/bash
# The emulator tests (docs/testing.md, "Emulator tests"): installs the debug APK on a running
# emulator, turns on demo mode (made-up data, no network) and walks through the main screens the
# way a person does, checking what changes and keeping a screenshot of every step and a video of
# the swipes. Run from the repository root with one emulator attached:
#
#   bash android/scripts/emulator-flows.sh [path/to/app-debug.apk] [out-dir] [calendar|widget|gallery]
#
# With "calendar" it stops after the calendar's own flows (about 10 minutes instead of an hour);
# with "widget" it only looks at a full Planning widget (a few minutes); with
# "gallery" it only pictures every widget in many sizes (about 15 minutes).
#
# Results land in out-dir (default emulator-out): results.tsv, README.md, shots/*.png and
# *.xml (the screen as uiautomator sees it), video/*.mp4 and logcat.txt. Exits 1 when a check
# failed or the app crashed.

set -u
APK=${1:-$(ls android/app/build/outputs/apk/debug/*.apk | head -1)}
OUT=${2:-emulator-out}
PART=${3:-all}
PKG=to.wim.planner.debug
ACT=$PKG/to.wim.planner.MainActivity
UI="python3 android/scripts/emulator_ui.py"
# The week the app opens on: Monday 14 December 2026, three weeks before the week of 28 December.
ANCHOR=2026-12-14

mkdir -p "$OUT/shots" "$OUT/video"
: > "$OUT/results.tsv"
FLOW=start

log() { echo "[$(date +%H:%M:%S)] $*"; }

# result STATUS STEP DETAIL [SCREENSHOT]
result() {
  printf '%s\t%s\t%s\t%s\t%s\n' "$1" "$FLOW" "$2" "$3" "${4:-}" >> "$OUT/results.tsv"
  log "$1 [$FLOW] $2: $3"
}

dump() {
  # A screen that never goes idle (a running timer on a widget) can keep uiautomator waiting.
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
}

# shot NAME: the screen and what uiautomator sees, as shots/NAME.png and shots/NAME.xml.
shot() {
  adb exec-out screencap -p > "$OUT/shots/$1.png"
  dump
  cp "$OUT/ui.xml" "$OUT/shots/$1.xml"
}

pref() {
  adb exec-out run-as $PKG cat files/datastore/planner_device.preferences_pb > "$OUT/prefs.pb" 2> /dev/null
  $UI pref "$OUT/prefs.pb" "$1"
}

# tap LABEL [--contains]: taps the item with this text or description; false when it isn't there.
tap() {
  dump
  local at
  at=$($UI find "$OUT/ui.xml" "$@") || return 1
  adb shell input tap $at
  sleep 1.5
}

# check_tap STEP LABEL [--contains]
check_tap() {
  local step=$1; shift
  if tap "$@"; then
    shot "$FLOW-$step"
    result OK "$step" "tapped $1" "$FLOW-$step.png"
  else
    shot "$FLOW-$step-missing"
    result FAIL "$step" "not on screen: $1" "$FLOW-$step-missing.png"
  fi
}

# sheet_shut: the handle of the list under the calendar lies at the bottom of the screen (folded shut).
sheet_shut() { $UI find "$OUT/ui.xml" Sleepgreep --between 1700 2400 > /dev/null; }

# open_list STEP NAME: the place NAME (Taken, Routines, Tijd) opened with its button in the bottom bar.
open_list() {
  local step=$1 name=$2 ok=1
  tap "$name" --last || ok=0
  sleep 1
  dump
  # The calendar's list, with its handle, is gone there; the list's own filter button is on top.
  $UI find "$OUT/ui.xml" Sleepgreep > /dev/null && ok=0
  $UI find "$OUT/ui.xml" "$name filteren" --contains > /dev/null || ok=0
  shot "$FLOW-$step"
  if [ $ok = 1 ]; then result OK "$step" "$name opened over the whole screen" "$FLOW-$step.png"
  else result FAIL "$step" "$name did not open over the whole screen" "$FLOW-$step.png"; fi
}

# to_calendar STEP: the calendar with the list under it folded shut, from wherever the app is.
to_calendar() {
  tap Kalender --last
  dump
  # Back folds an open list shut.
  sheet_shut || { back; dump; }
  check_shut "$1"
}

# check_shut STEP: the calendar with the list under it folded shut.
check_shut() {
  dump
  shot "$FLOW-$1"
  if sheet_shut; then result OK "$1" "the calendar, its list shut" "$FLOW-$1.png"
  else result FAIL "$1" "not on the calendar with its list shut" "$FLOW-$1.png"; fi
}

# check_tap_scroll STEP LABEL: as check_tap, scrolling the side menu up first when LABEL is below it.
check_tap_scroll() {
  dump
  if ! $UI find "$OUT/ui.xml" "$2" > /dev/null; then
    adb shell input swipe 300 1900 300 600 400
    sleep 1.5
  fi
  check_tap "$1" "$2"
}

# check_pref STEP KEY EXPECTED
check_pref() {
  local got
  got=$(pref "$2")
  shot "$FLOW-$1"
  if [ "$got" = "$3" ]; then
    result OK "$1" "$2 = $got" "$FLOW-$1.png"
  else
    result FAIL "$1" "$2 = ${got:-nothing}, expected $3" "$FLOW-$1.png"
  fi
}

# check_text STEP TEXT [SECONDS]: the text is on screen, within SECONDS (default 5); says how long it took.
check_text() {
  local start=$SECONDS limit=${3:-5}
  while :; do
    dump
    if $UI find "$OUT/ui.xml" "$2" --contains > /dev/null; then
      shot "$FLOW-$1"
      result OK "$1" "shows $2 after $((SECONDS - start)) s" "$FLOW-$1.png"
      return
    fi
    [ $((SECONDS - start)) -ge "$limit" ] && break
    sleep 0.5
  done
  shot "$FLOW-$1"
  result FAIL "$1" "doesn't show $2 within $limit s" "$FLOW-$1.png"
}

# check_gone STEP TEXT [SECONDS] [exact]: TEXT is not on the screen, also after waiting (default 6 s);
# with exact, a longer text that contains it may show.
check_gone() {
  local how=--contains
  [ "${4:-}" = exact ] && how=
  sleep "${3:-6}"
  dump
  shot "$FLOW-$1"
  if $UI find "$OUT/ui.xml" "$2" $how > /dev/null; then
    result FAIL "$1" "still shows $2" "$FLOW-$1.png"
  else
    result OK "$1" "doesn't show $2" "$FLOW-$1.png"
  fi
}

# set_zone ZONE: the phone's time zone, as when landing abroad (Android tells the apps).
set_zone() {
  adb shell cmd alarm set-timezone "$1" > /dev/null 2>&1 || adb shell service call alarm 3 s16 "$1" > /dev/null
  sleep 1
  log "time zone now $(adb shell getprop persist.sys.timezone | tr -d '\r')"
}

# The app in front again (a step may have left it), without restarting it.
front() { adb shell am start -n $ACT > /dev/null; sleep 1.5; }

back() { adb shell input keyevent KEYCODE_BACK; sleep 1.2; }

# A y on the calendar where a sideways swipe starts on no event (it would open it instead).
swipe_y() {
  dump
  $UI free-y "$OUT/ui.xml" 300 900 1000 1700 || echo 1350
}

# show_toolbar: the toolbar with the views and "+" leave on scrolling down the calendar; a
# slow pull down of a little brings them back (Wim, 2026-12-28).
show_toolbar() { adb shell input swipe 540 1000 540 1200 700; sleep 1.5; }

# hswipe X1 X2 MS [DY]: a sideways swipe at $Y, ending DY px lower (a thumb drifts; default 0). On a busy emulator `input swipe` can send the press and
# the release with no movement between them, which the app rightly reads as a tap on the empty
# calendar (the "Nieuw" sheet opens); a finger never does that. Then the sheet is closed and the
# swipe tried again (at most twice), and the retry is noted in the log.
hswipe() {
  local try
  for try in 1 2 3; do
    adb shell input swipe "$1" "$Y" "$2" "$((Y + ${4:-0}))" "$3"
    sleep 2.5
    dump
    $UI find "$OUT/ui.xml" Projecttijd > /dev/null || return 0
    log "the swipe arrived as a tap (try $try), closing the Nieuw sheet"
    back
  done
}

# swipe_to WANT X1 X2 MS [DY]: swipes the calendar and checks the anchor is now WANT. On a stalled
# emulator `input swipe` can skip the last part of the movement, so the page springs back; when the
# anchor didn't change at all, the swipe is tried once more and the step is named "...-retried" in
# the results, so a swipe that sticks for real still fails, and one lost swipe stays visible.
swipe_to() {
  local before step="$FLOW_STEP"
  before=$(pref anchor)
  hswipe "$2" "$3" "$4" "${5:-0}"
  if [ "$(pref anchor)" = "$before" ] && [ "$before" != "$1" ]; then
    log "the swipe didn't move the calendar, trying once more"
    hswipe "$2" "$3" "$4" "${5:-0}"
    step="$step-retried"
  fi
  check_pref "$step" anchor "$1"
}

rec_start() {
  adb shell screenrecord --bit-rate 6000000 --time-limit 170 "/sdcard/$1.mp4" &
  REC_PID=$!
  sleep 1
}

rec_stop() {
  adb shell pkill -INT screenrecord
  wait "$REC_PID" 2> /dev/null
  sleep 2
  adb pull "/sdcard/$1.mp4" "$OUT/video/" > /dev/null 2>&1
}

# demo_start OPTIONS: (re)starts the app in demo mode with these options and fresh settings.
demo_start() {
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'mkdir -p files && rm -f files/demo.seeded && printf \"$1\" > files/demo'"
  adb shell am start -W -n $ACT > /dev/null
  sleep 8
}

# finish: looks for crashes, writes the report and ends the run (1 when a check failed).
finish() {
  FLOW=health
  dump
  if $UI find "$OUT/ui.xml" "Offline" --contains > /dev/null; then
    result FAIL offline "the app says it is offline: demo mode tried the network"
  else
    result OK offline "no offline notice"
  fi
  adb logcat -d > "$OUT/logcat.txt"
  # With the lines after each match, so crashes.txt (and the run's log) holds the stack trace.
  if cat "$OUT/logcat-before-reboot.txt" "$OUT/logcat.txt" 2> /dev/null | grep -E -A 30 "FATAL EXCEPTION|ANR in $PKG" > "$OUT/crashes.txt"; then
    result FAIL crashes "the app crashed or froze: see crashes.txt"
    head -n 80 "$OUT/crashes.txt"
  else
    result OK crashes "no crash or freeze in logcat"
  fi
  if adb shell pidof $PKG > /dev/null; then
    result OK running "the app still runs"
  else
    result FAIL running "the app is gone"
  fi

  $UI report "$OUT/results.tsv" > "$OUT/README.md"
  rm -f "$OUT/ui.xml" "$OUT/prefs.pb"
  if grep -q "^FAIL" "$OUT/results.tsv"; then
    log "Some checks failed"
    exit 1
  fi
  log "All checks passed"
  exit 0
}

log "Installing $APK"
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
# A fixed clock in the status bar, so screenshots only differ where the app does.
adb shell settings put global sysui_demo_allowed 1
adb shell am broadcast -a com.android.systemui.demo -e command enter > /dev/null
adb shell am broadcast -a com.android.systemui.demo -e command clock -e hhmm 0930 > /dev/null
adb install -r -g "$APK" || { result FAIL install "adb install failed"; exit 1; }
adb logcat -c

# ------------------------------------------------------------------ every widget, many sizes
# Only with "gallery": a picture of each widget in the sizes people give them, drawn by the debug-only
# WidgetGalleryActivity without a launcher: light, dark, large text, no timer running and without data.
# gallery NAME [EXTRA...]: the pictures land in shots/NAME-<widget>-<width>x<height>.png.
gallery() {
  local name=$1; shift
  local start=$SECONDS
  adb shell am start -n $PKG/to.wim.planner.demo.WidgetGalleryActivity --es name "$name" "$@" > /dev/null
  while [ $((SECONDS - start)) -lt 480 ]; do
    sleep 3
    adb shell pidof $PKG > /dev/null || break
    adb shell run-as $PKG ls "files/gallery/$name.done" > /dev/null 2>&1 && break
  done
  adb exec-out run-as $PKG tar c -C files/gallery . | tar x -C "$OUT/shots"
  local n
  n=$(ls "$OUT/shots" | grep -c "^$name-.*png")
  if [ -f "$OUT/shots/$name.done" ] && [ "$n" -ge "$GALLERY" ]; then
    result OK "$name" "$n pictures in $((SECONDS - start)) s" "$name-planning-366x326.png"
  else
    result FAIL "$name" "$n pictures of $GALLERY"
  fi
  rm -f "$OUT/shots/$name.done"
}
if [ "$PART" = gallery ]; then
  FLOW=gallery
  GALLERY=38
  adb shell appwidget grantbind --package $PKG --user 0
  demo_start "view=week\ntheme=light\nlang=nl\n"
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
  gallery light
  adb shell cmd uimode night yes > /dev/null
  sleep 3
  gallery dark
  adb shell cmd uimode night no > /dev/null
  adb shell settings put system font_scale 1.5
  sleep 3
  gallery large
  adb shell settings put system font_scale 1.0
  sleep 3
  gallery idle --ez idle true --ez repeat true
  demo_start "view=week\ntheme=light\nlang=nl\nbusy=12\n"
  gallery busy
  # Last, as the demo's routines queue changes at every fresh start, which the app then calls offline.
  demo_start "view=week\ntheme=light\nlang=en\ndata=empty\n"
  gallery empty
  adb shell am start -n $ACT > /dev/null
  sleep 3
  # Every picture there is not enough: a widget can also come out empty now and then.
  adb logcat -d > "$OUT/gallery.txt"
  if grep -q "Gallery: .* times, 0 empty" "$OUT/gallery.txt" && ! grep -q "E Planner *: Gallery:" "$OUT/gallery.txt"; then
    result OK errors "no widget came out empty or was late"
  else
    result FAIL errors "$(grep "Gallery:\|came out empty\|came back" "$OUT/gallery.txt" | grep -v " 0 empty" | tail -3 | tr '\n\t' '  ')"
  fi
  rm -f "$OUT/gallery.txt"
  finish
fi

# ------------------------------------------------------------------ a full Planning widget
# Two weeks full of appointments made the Planning widget too heavy for Android to hand to the
# launcher, so it went empty or was gone (Wim, 2026-12-20 and 12-30). It must show its list right
# after it is placed, after a refresh and when the launcher starts again.
FLOW=widget-full
# full_check STEP TEXT: the list's first line stands on the home screen within 30 s.
full_check() {
  local start=$SECONDS page=0
  adb shell input keyevent KEYCODE_HOME
  sleep 1
  while [ $((SECONDS - start)) -lt 30 ]; do
    dump
    if $UI find "$OUT/ui.xml" "$2" --contains > /dev/null; then
      shot "$FLOW-$1"
      result OK "$1" "the widget shows its list after $((SECONDS - start)) s" "$FLOW-$1.png"
      return
    fi
    if [ $page = 0 ]; then adb shell input swipe 950 1300 150 1300 250; page=1
    else adb shell input swipe 150 1300 950 1300 250; page=0; fi
    sleep 2
  done
  shot "$FLOW-$1"
  result FAIL "$1" "the widget doesn't show its list within 30 s" "$FLOW-$1.png"
}
full_widget() {
  local launcher
  launcher=$(adb shell cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME | tail -1 | cut -d/ -f1 | tr -d '\r')
  for busy in 5 12; do
    demo_start "view=day\ntheme=light\nlang=nl\nbusy=$busy\n"
    if [ $busy = 5 ]; then
      adb shell input keyevent KEYCODE_HOME
      sleep 2
      adb shell am start -n $PKG/to.wim.planner.demo.PinWidgetActivity --es widget planning > /dev/null
      sleep 3
      tap "Add to home screen" || tap "Add automatically" || tap "Add" || log "no confirmation to tap"
      sleep 4
    fi
    full_check "placed-$busy" "Druk 0.$((busy - 1))"
    adb shell cmd jobscheduler run -f $PKG 1347177042 > /dev/null   # Alarms.REFRESH_JOB
    sleep 12
    full_check "refreshed-$busy" "Druk 0.$((busy - 1))"
    adb shell am force-stop "$launcher"
    sleep 5
    full_check "launcher-again-$busy" "Druk 0.$((busy - 1))"
  done
  # The picture alone can look right while Android dropped the last one: its log tells.
  adb logcat -d > "$OUT/logcat.txt"
  grep -E "Widget [0-9]+ \(" "$OUT/logcat.txt"
  if grep -E "TransactionTooLarge|Widget [0-9]+ could not be drawn" "$OUT/logcat.txt" > "$OUT/widget-full.txt"; then
    result FAIL delivered "Android dropped the widget $(grep -c . "$OUT/widget-full.txt") times: too heavy (widget-full.txt)"
  else
    result OK delivered "Android handed every picture to the launcher"
  fi
}
if [ "$PART" = widget ]; then full_widget; finish; fi

# ------------------------------------------------------------------ start
FLOW=start
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
check_pref opens view week
check_pref date anchor $ANCHOR
check_text tasks-sheet Taken 20
# The first seconds after start the app is still busy loading; a swipe then can get lost.
sleep 3

# ------------------------------------------------------------------ week swipe
# The week of 28 December 2026 once made the swipe stick: quick short flicks (as a thumb does
# them) and slow drags must each move exactly one week.
FLOW=week-swipe
rec_start week-swipe
Y=$(swipe_y)
log "swiping at y=$Y"
for want in 2026-12-21 2026-12-28 2027-01-04; do
  FLOW_STEP="flick-to-$want" swipe_to "$want" 700 400 80
done
for want in 2026-12-28 2026-12-21 2026-12-14; do
  FLOW_STEP="drag-back-to-$want" swipe_to "$want" 250 900 700
done
for want in 2026-12-21 2026-12-28; do
  FLOW_STEP="fast-to-$want" swipe_to "$want" 950 300 120
done
# A thumb never swipes perfectly level: a slow drag that drifts up or down a little (as in Wim's
# recording, 2026-12-03) must still move the week, not hand the gesture to the vertical scroll.
for want in 2027-01-04 2027-01-11; do
  FLOW_STEP="thumb-to-$want" swipe_to "$want" 900 250 900 90
done
for want in 2027-01-04 2026-12-28; do
  FLOW_STEP="thumb-back-to-$want" swipe_to "$want" 250 900 900 -90
done
# Quick swipes in a row, each while the last one still glides into place (as Wim swipes on his
# Pixel 9a, 2026-12-03): every one must count. Up to 1.3.4 only the first of a burst did.
adb shell "for i in 1 2 3 4 5; do input swipe 900 $Y 300 $Y 120; sleep 0.25; done"
sleep 3
check_pref burst-forward anchor 2027-02-01
adb shell "for i in 1 2 3 4 5; do input swipe 300 $Y 900 $Y 120; sleep 0.25; done"
sleep 3
check_pref burst-back anchor 2026-12-28
rec_stop week-swipe
check_text busy-week Kerstvakantie

# ------------------------------------------------------------------ views
FLOW=views
# Its own start, so a stalled swipe above can't move the days this flow expects.
demo_start "anchor=2026-12-28\nview=week\ntheme=light\nlang=nl\n"
rec_start views
check_tap view Weergave --contains
check_tap day Dag
check_pref day-view view day
Y=$(swipe_y)
hswipe 700 400 100
check_pref day-next anchor 2026-12-29
check_tap view-2 Weergave --contains
check_tap three-days "3 dagen"
check_pref three-days-view view 3day
check_tap view-3 Weergave --contains
check_tap month Maand
check_pref month-view view month
# Each day shows as many items as fit, not only "+N meer" (2026-12-05): an all-day event on the 26th
# and the first meeting of an ordinary working day (last week is the first row).
check_text month-items "Tweede kerstdag"
check_text month-meeting "Overleg 22/12"
# A tapped day opens in Dag; Back returns to the month (Wim, 2026-12-17, as Google Calendar).
check_tap month-day "22 december" --contains
check_pref month-day-view view day
back
check_pref month-back view month
# Holding a day starts a new item for that whole day (Wim, 2026-12-11): the choice shows "Hele dag".
# Holding an item does the same; it no longer lifts the item to drag it.
month_hold() {
  dump
  local at
  at=$($UI find "$OUT/ui.xml" "$@") || return 1
  adb shell input swipe $at $at 1000
  sleep 1.5
}
if month_hold "22 december" --contains; then
  check_text month-hold-day "Hele dag"
  back
else
  shot "$FLOW-month-hold-day-missing"
  result FAIL month-hold-day "not on screen: 22 december" "$FLOW-month-hold-day-missing.png"
fi
if month_hold "Overleg 22/12" --contains; then
  check_text month-hold-item "Hele dag"
  back
else
  shot "$FLOW-month-hold-item-missing"
  result FAIL month-hold-item "not on screen: Overleg 22/12" "$FLOW-month-hold-item-missing.png"
fi
check_pref month-hold-stays view month
# The weeks scroll on up and down (Wim, 2026-12-24): slowly, so the list stops where the finger does. The
# title follows to the next month, whose days show, and Tijd in the bottom bar keeps the running time.
adb shell input swipe 540 1400 540 700 1500
sleep 1.5
check_pref month-scroll view month
check_text month-next-shows "15 januari" 8
check_pref month-next anchor 2027-01-01
check_text month-timer "Loopt ·"
check_gone month-toolbar-away "3 dagen" 0
adb shell input swipe 540 1400 540 700 1500
sleep 1.5
# Maand tapped again goes back to today's weeks (Wim, 2026-12-29: no Vandaag button on the phone).
show_toolbar
check_text month-toolbar-back "3 dagen"
check_tap month-today Maand
check_text month-today-shows "Tweede kerstdag"
check_tap view-4 Weergave --contains
check_tap schedule Planning
check_pref schedule-view view schedule
adb shell input swipe 540 1700 540 700 400
sleep 2
# Far enough that the pull that brings the toolbar back leaves today out of view.
adb shell input swipe 540 1450 540 450 300
sleep 1.5
shot views-schedule-scrolled
result OK schedule-scroll "scrolled down" views-schedule-scrolled.png
# Planning tapped again: the list goes to today. Today has "Verjaardag Lies".
show_toolbar
check_tap schedule-today Planning
check_text schedule-today-shows "Verjaardag Lies"
# Scrolled away from today, the same tap (the list already starts there) scrolls back to it. The swipes
# stay on the list, above the toolbar and the Taken sheet.
adb shell input swipe 540 1450 540 450 300
sleep 1
adb shell input swipe 540 1450 540 450 300
sleep 1
adb shell input swipe 540 1450 540 450 300
sleep 1.5
dump
if $UI find "$OUT/ui.xml" "Verjaardag Lies" --contains > /dev/null; then
  shot "$FLOW-schedule-away"
  result FAIL schedule-away "today still in view after scrolling down" "$FLOW-schedule-away.png"
else
  shot "$FLOW-schedule-away"
  result OK schedule-away "today scrolled out of view" "$FLOW-schedule-away.png"
fi
show_toolbar
check_tap schedule-today-2 Planning
check_text schedule-today-back "Verjaardag Lies"
check_tap view-5 Weergave --contains
check_tap week Week
check_pref week-view view week
# The filter has its own icon in the top bar, next to the view button (Wim, 2026-12-03).
check_tap filter "Agenda filteren" --contains
check_text filter-open "Feestdagen in België"
back
# Two weeks on, Week tapped again goes back to this week.
Y=$(swipe_y)
hswipe 700 400 100
hswipe 700 400 100
check_tap today Week
check_pref today-date anchor "$(adb shell date +%Y-%m-%d | tr -d '\r')"
rec_stop views

# ------------------------------------------------------------------ the week row and the toolbar's edges
# Dag's week row moves a whole week; a tap between the toolbar and "+" or under them makes nothing; the
# Kalender tab folds the sheet down and goes to today (Wim, 2026-12-29).
FLOW=week-row
MONTHS=(januari februari maart april mei juni juli augustus september oktober november december)
demo_start "view=day\ntheme=light\nlang=nl\n"
now=$(adb shell date +%Y-%m-%d | tr -d '\r')
# days_on N: today plus N days, YYYY-MM-DD.
days_on() { python3 -I -c 'import datetime,sys; print(datetime.date.fromisoformat(sys.argv[1]) + datetime.timedelta(int(sys.argv[2])))' "$now" "$1"; }
# label DAY: "29 december", as the row's days are named.
label() { echo "$((10#${1:8:2})) ${MONTHS[$((10#${1:5:2} - 1))]}"; }
dump
row=$($UI find "$OUT/ui.xml" "$(label "$now")" --contains) || row=
if [ -n "$row" ]; then
  Y=${row#* }
  hswipe 850 250 200
  check_text swiped "$(label "$(days_on 7)")"
  # Another day than the one shown, whose name stands above the hours too: a tap there makes something new.
  other=$(days_on 6); [ "$(date -d "$now" +%u)" = 1 ] && other=$(days_on 8)
  check_tap day-tapped "$(label "$other")" --contains
  check_pref day-shown anchor "$other"
else
  shot "$FLOW-missing"
  result FAIL row "no week row in Dag" "$FLOW-missing.png"
fi
adb shell input swipe 540 1900 540 700 400
sleep 1.5
tap Kalender --last
sleep 2
check_pref calendar-tab-today anchor "$now"
check_shut calendar-tab-shut
dump
plus=$($UI find "$OUT/ui.xml" Nieuw) || plus=
if [ -n "$plus" ]; then
  # 84 px (32dp) beside the middle of "+" is the gap to the views, 94 px under it the strip above the sheet.
  adb shell input tap $((${plus% *} - 84)) "${plus#* }"
  check_gone gap-makes-nothing Projecttijd 2
  adb shell input tap "${plus% *}" $((${plus#* } + 94))
  check_gone under-makes-nothing Projecttijd 2
else
  shot "$FLOW-no-plus"
  result FAIL plus "no + on the calendar" "$FLOW-no-plus.png"
fi
# Planning: long flings in a row keep moving the list, a row on screen every time.
check_tap planning Planning
rec_start planning
for i in 1 2 3 4 5 6 7 8; do adb shell input swipe 540 1500 540 500 120; sleep 0.4; done
sleep 1
before=$(pref anchor)
shot "$FLOW-planning-scrolled"
for i in 1 2 3 4 5 6; do adb shell input swipe 540 1500 540 500 120; sleep 0.4; done
sleep 1
rec_stop planning
shot "$FLOW-planning-further"
if [ "$(python3 -I android/scripts/emulator_ui.py band-diff "$OUT/shots/$FLOW-planning-scrolled.png" "$OUT/shots/$FLOW-planning-further.png" 500 1600)" != "0.000" ]; then
  result OK planning-moves "the list keeps scrolling" "$FLOW-planning-further.png"
else
  result FAIL planning-moves "the list stands still after $before" "$FLOW-planning-further.png"
fi

[ "$PART" = calendar ] && finish

# ------------------------------------------------------------------ the end of the hours
# Scrolled to the end, Dag and Week stop at midnight; the toolbar and "+" are out of the way there and
# come back on scrolling up a little (Wim, 2026-12-28).
for v in week day; do
  FLOW=end-$v
  demo_start "view=$v\ntheme=light\nlang=nl\n"
  check_text toolbar "3 dagen"
  # The grid opens near the current hour, so it can take the whole day to get to its end.
  for try in 1 2 3 4 5 6; do adb shell input swipe 300 1500 300 700 300; sleep 1; done
  check_text last-hour "23:00"
  check_gone no-night "01:00" 0
  check_gone toolbar-away "3 dagen" 0
  check_gone plus-away Nieuw 0 exact
  show_toolbar
  check_text toolbar-back "3 dagen"
  $UI find "$OUT/ui.xml" Nieuw > /dev/null && result OK plus-back "+ is back" "$FLOW-toolbar-back.png" || result FAIL plus-back "+ stays away" "$FLOW-toolbar-back.png"
done
# The flows after this one start in the week.
demo_start "view=week\ntheme=light\nlang=nl\n"

# ------------------------------------------------------------------ project chips
# The project chips on top of the list scroll plainly and stop at the ends, without Android's
# stretch (Wim, 2026-12-18). A finger keeps pulling the first chips to the right, past the start:
# while it holds, the chips' row must look as it did at rest.
FLOW=chips
# Its own fresh start, so it doesn't depend on where the flows above left the app.
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
# The chips show on top of the list under the calendar, once it is pulled up.
check_gone folded "Website herwerken" 1
check_tap open Sleepgreep
# A tap on a chip shows only that project's tasks, a second tap all of them (Wim, 2026-12-28).
check_text all "Presentatie voorbereiden"
check_tap choose "Website herwerken" --contains
check_text chosen "Homepage ontwerp"
check_gone others-hidden "Presentatie voorbereiden" 1
check_tap choose-again "Website herwerken" --contains
check_text all-again "Presentatie voorbereiden"
dump
if at=$($UI find "$OUT/ui.xml" "Klant Delta" --contains); then
  cx=${at% *} cy=${at#* }
  shot "$FLOW-rest"
  # The touch starts on the first chip, away from the screen's edge (a swipe from there is the
  # system's Back), and moves right at once, before a hold could start dragging the chip.
  adb shell "input motionevent DOWN $cx $cy; input motionevent MOVE $((cx + 150)) $cy; input motionevent MOVE $((cx + 300)) $cy; input motionevent MOVE $((cx + 450)) $cy; sleep 0.5; screencap -p /sdcard/chips-held.png; input motionevent UP $((cx + 450)) $cy"
  adb pull /sdcard/chips-held.png "$OUT/shots/$FLOW-held.png" > /dev/null 2>&1
  share=$($UI band-diff "$OUT/shots/$FLOW-rest.png" "$OUT/shots/$FLOW-held.png" $((cy - 60)) $((cy + 60)))
  if awk "BEGIN { exit !($share < 0.02) }"; then
    result OK held-at-start "the chips' row stays put ($share changed)" "$FLOW-held.png"
  else
    result FAIL held-at-start "the chips' row moved or stretched ($share changed)" "$FLOW-held.png"
  fi
  # Scrolling itself still works: to the end, where the long project name shows.
  adb shell input swipe "$((cx + 500))" "$cy" "$cx" "$cy" 300
  sleep 1
  check_text scrolled-to-end "Administratie"
else
  shot "$FLOW-missing"
  result FAIL chips "no chip of Klant Delta in the list" "$FLOW-missing.png"
fi

# The flows after this one start in the week of today.
demo_start "view=week\ntheme=light\nlang=nl\n"

# ------------------------------------------------------------------ today: events and tasks
FLOW=items
# The week opens at the current hour; scroll the hours to their start so the 9:00 Stand-up is on
# screen whatever the emulator's clock says.
adb shell input swipe 300 900 300 1700 300; sleep 1
adb shell input swipe 300 900 300 1700 300; sleep 1.5
# When the hour grid is short (a day with an all-day row, as on a Sunday with a birthday), 9:00
# lies below its start: scroll the hours up a little, inside the grid.
dump
# Low on the screen it lies behind the floating toolbar, which takes the tap.
STANDUP=$($UI find "$OUT/ui.xml" Stand-up | awk '{ print $2 }')
[ -n "$STANDUP" ] && [ "$STANDUP" -lt 1700 ] || { adb shell input swipe 300 1450 300 850 400; sleep 1.5; }
check_tap open-event Stand-up
check_text event-details Stand-up
back
# Taken opened over the whole screen (no tabs since 2026-12-15: the list under the calendar opens).
open_list tasks Taken
check_text tasks-list "Presentatie voorbereiden"
check_tap open-task "Facturen nakijken"
check_text task-details Status
# Opslaan sits at the bottom with Verwijderen next to it (Wim, 2026-12-05).
check_text task-save Opslaan
check_text task-delete Verwijderen
back
# Taking the planning away from a Notion task sticks (issue #244): Planning, Verwijderen, Opslaan,
# then the task opens again without a planning. "Backup controleren" (planned, no deadline, in no
# slot): no other flow uses it, and the flows share the demo's saved state. Its group, Zonder
# deadline, is at the end of the list.
# The first swipe folds the summary above the list away, so swipe until the task shows.
for i in 1 2 3 4; do
  dump
  $UI find "$OUT/ui.xml" "Backup controleren" > /dev/null && break
  adb shell input swipe 540 1700 540 700 400
  sleep 1.5
done
check_tap unplan-open "Backup controleren"
check_text unplan-planned "15:00"
check_tap unplan-picker "15:00–16:00" --contains
check_tap unplan-clear Verwijderen
check_text unplan-cleared "Dag: Niet ingepland"
check_tap unplan-save Opslaan
check_text unplan-toast "staat terug in Taken"
sleep 3
adb shell input swipe 540 1700 540 700 400; sleep 1.5
check_tap unplan-reopen "Backup controleren"
# The row itself: Taken's own "Niet ingepland" filter is on screen too.
check_text unplan-stays "Dag: Niet ingepland"
back
open_list time Tijd
check_text time-running "Offerte uitwerken"
# A time entry shows the task it is linked to (Wim, 2026-12-05), and a tap opens that task.
# The first one is the running timer's card on top.
check_text timer-card Stoppen
check_tap open-entry "Offerte uitwerken" --last
check_text entry-task Taak
check_tap entry-open-task Taak
check_text entry-task-opened Status
back

# ------------------------------------------------------------------ new, search, settings
FLOW=more
# A fresh start, so these steps don't depend on where the ones before left the app.
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
to_calendar calendar
check_tap new Nieuw
back
check_tap search Zoeken
adb shell input text Offerte
sleep 2
check_text search-result "Offerte uitwerken"
# The first back hides the keyboard, the second closes the search.
back
back
front
# Settings sit behind the gear at the end of the top bar (there is no side menu).
check_tap settings Instellingen
check_text settings-open Accounts
# Settings open on an overview; every part has a page of its own, and back returns to the overview.
# Google Tasks times sit under the Google accounts, as an advanced option.
check_tap settings-accounts-page Accounts
for i in 1 2 3 4 5; do
  dump
  $UI find "$OUT/ui.xml" "Google Tasks (geavanceerd)" > /dev/null && break
  adb shell input swipe 540 1600 540 1000 400
  sleep 1.5
done
check_text settings-gtasktimes "Google Tasks (geavanceerd)"
back
# Projecten is one of the two big tiles on top of Instellingen.
check_tap settings-projects-page Projecten --last
for i in 1 2 3; do
  dump
  $UI find "$OUT/ui.xml" "Klant Delta" > /dev/null && break
  adb shell input swipe 540 1800 540 600 400
  sleep 1.5
done
check_text settings-projects "Klant Delta"
back
check_text settings-overview Meldingen
back

# ------------------------------------------------------------------ settings tour
# Every settings page, top to bottom, for the visual review of Instellingen (docs/testing.md):
# a screenshot per screenful, light and dark. Each page also has to open.
# tour_page STEP: the page as it is and two screens further down.
tour_page() {
  shot "$FLOW-$1"
  for i in 1 2; do
    adb shell input swipe 540 1700 540 700 400
    sleep 1.2
    shot "$FLOW-$1-$i"
  done
}
for theme in light dark; do
  FLOW=settings-$theme
  demo_start "anchor=$ANCHOR\nview=week\ntheme=$theme\nlang=nl\n"
  check_tap open Instellingen
  for page in "Agenda’s" Projecten Accounts AI-assistenten Meldingen Weergave; do
    if tap "$page" --last; then tour_page "$page"; result OK "$page" "opened $page" "$FLOW-$page.png"
    else shot "$FLOW-$page-missing"; result FAIL "$page" "not on screen: $page" "$FLOW-$page-missing.png"; fi
    [ "$page" = "Agenda’s" ] && tap Wim && tour_page calendar-page && back
    back
  done
  tap Projecten --last
  if tap "Klant Delta"; then
    shot "$FLOW-project"
    for part in Projecttijd Takenbronnen Routines Tijdregistratie Vergaderverslagen; do
      if tap "$part"; then tour_page "project-$part"; result OK "project-$part" "opened $part" "$FLOW-project-$part.png"; back
      else result FAIL "project-$part" "not on screen: $part" "$FLOW-project.png"; fi
    done
    back
  else
    result FAIL project "not on screen: Klant Delta" "$FLOW-open.png"
  fi
  back
  back
done

# ------------------------------------------------------------------ advanced settings behind a switch
# Wim, 2026-12-18: Tijdregistratie's invoicing and task link fields show only while their switch is
# on.
FLOW=advanced-switches
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
check_tap open Instellingen
tap Projecten --last
tap "Klant Delta"
check_tap time-page Tijdregistratie
check_text invoicing-switch "Facturatie bijhouden"
check_gone invoicing-off "Status na facturatie" 1
check_tap invoicing-on "Facturatie bijhouden"
check_text invoicing-fields "Status na facturatie"
check_gone task-link-off "Koppeling met de taak" 1
check_tap task-link-on "Timer aan taak koppelen"
check_text task-link-fields "Koppeling met de taak"
back
back
back

# ------------------------------------------------------------------ forms: rotation, discard, sign-out
# A form keeps what was typed when the phone is turned, asks before it throws changes away, and
# signing out of the main account asks first.
FLOW=forms
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
adb shell settings put system accelerometer_rotation 0
check_tap new Nieuw
check_tap new-event Afspraak
check_tap title "Titel toevoegen"
adb shell input text Rotatietest
sleep 1.5
check_text typed Rotatietest
adb shell settings put system user_rotation 1
sleep 4
check_text kept-turned Rotatietest 8
adb shell settings put system user_rotation 0
sleep 4
check_text kept-upright Rotatietest 8
check_tap close Sluiten
check_text discard-asks "Wijzigingen weggooien?"
check_tap keep "Verder bewerken"
check_text still-typed Rotatietest
check_tap close-again Sluiten
check_tap discard Weggooien
check_tap settings Instellingen
check_tap accounts-page Accounts
check_tap sign-out Uitloggen
check_text sign-out-asks "Uitloggen bij Planner?"
check_tap sign-out-cancel Annuleren
check_text still-signed-in Uitloggen
back
back

# ------------------------------------------------------------------ block menu
# Long-press a block and let go without moving: its menu opens (Wim, 2026-12-03), with only the
# actions found nowhere else. A meeting can only be cloned as a time slot; an event without guests
# can be converted or cloned. (The demo slot holds no tasks the app links to it, so it has no
# menu; split and fit are covered by unit tests.) Long-press and move still drags (the week-swipe and items
# flows would catch a block that no longer opens or drags).
FLOW=block-menu
demo_start "anchor=$ANCHOR\nview=day\ntheme=light\nlang=nl\n"
check_tap today Dag
# The block menu is a popup that doesn't take focus (so the end handle under it can still be
# dragged), and a plain `uiautomator dump` reads only the window with focus. check_menu reads every
# window (`--windows`, Android 13 and later) and looks for TEXT there.
dump_windows() {
  rm -f "$OUT/ui-all.xml"; adb shell rm -f /sdcard/ui-all.xml
  adb shell uiautomator dump --windows /sdcard/ui-all.xml > "$OUT/dump-windows.log" 2>&1 \
    || log "uiautomator dump --windows failed: $(tr '\n' ' ' < "$OUT/dump-windows.log")"
  adb pull /sdcard/ui-all.xml "$OUT/ui-all.xml" > /dev/null 2>&1
}
# check_menu STEP TEXT [absent]: the menu shows TEXT within 5 s (or, with absent, doesn't show it).
check_menu() {
  local start=$SECONDS found=
  while :; do
    dump_windows
    if $UI find "$OUT/ui-all.xml" "$2" > /dev/null 2>&1; then found=1; break; fi
    [ "${3:-}" = absent ] && break
    [ $((SECONDS - start)) -ge 5 ] && break
    sleep 0.5
  done
  adb exec-out screencap -p > "$OUT/shots/$FLOW-$1.png"
  cp "$OUT/ui-all.xml" "$OUT/shots/$FLOW-$1.xml" 2> /dev/null
  if [ "${3:-}" = absent ]; then
    if [ -n "$found" ]; then result FAIL "$1" "the menu offers $2" "$FLOW-$1.png"
    else result OK "$1" "the menu doesn't offer $2" "$FLOW-$1.png"; fi
  elif [ -n "$found" ]; then
    result OK "$1" "the menu shows $2 after $((SECONDS - start)) s" "$FLOW-$1.png"
  else
    result FAIL "$1" "the menu doesn't show $2 within 5 s" "$FLOW-$1.png"
  fi
}
# hold LABEL [--contains]: a long press on the item, let go where it started.
hold() {
  dump
  local at
  at=$($UI find "$OUT/ui.xml" "$@") || return 1
  adb shell input swipe $at $at 1000
  sleep 1.5
}
if hold "Stand-up" --contains; then
  # Converting or copying an event into project time is gone (Wim, 2026-12-17).
  check_menu meeting-no-clone "Kopiëren als projecttijd" absent
  check_menu meeting-no-convert "Omzetten naar projecttijd" absent
  back
else
  shot "$FLOW-meeting-missing"
  result FAIL meeting "not on screen: Stand-up" "$FLOW-meeting-missing.png"
fi
# A real finger wobbles while it holds: a few pixels back and forth must still open the menu.
shaky_hold() {
  dump
  local at x y
  at=$($UI find "$OUT/ui.xml" "$@") || return 1
  x=${at% *}; y=${at#* }
  adb shell input motionevent DOWN $x $y
  sleep 0.8
  for d in "6 3" "-4 5" "5 -4" "-3 -3" "1 1"; do
    adb shell input motionevent MOVE $((x + ${d% *})) $((y + ${d#* }))
  done
  adb shell input motionevent UP $((x + 1)) $((y + 1))
  sleep 1.5
}
if shaky_hold "Lunch met Sarah" --contains; then
  check_menu event-no-convert "Omzetten naar projecttijd" absent
  check_menu event-no-clone "Kopiëren als projecttijd" absent
  # The selected block has a handle on its end: dragged down past 14:00, it shows the new end
  # (how far 140 px reaches depends on the screen's density, so only the hour is checked).
  dump
  if at=$($UI find "$OUT/ui.xml" "Sleep om het einde te wijzigen"); then
    x=${at% *}; y=${at#* }
    adb shell input motionevent DOWN $x $y
    for i in 1 2 3 4 5 6 7; do adb shell input motionevent MOVE $x $((y + i * 20)); done
    sleep 0.5
    check_text resize-preview "12:30–14:"
    adb shell input motionevent UP $x $((y + 140))
    sleep 1
  else
    shot "$FLOW-resize-missing"
    result FAIL resize "no end handle on the selected block" "$FLOW-resize-missing.png"
    back
  fi
else
  shot "$FLOW-event-missing"
  result FAIL event "not on screen: Lunch met Sarah" "$FLOW-event-missing.png"
fi
# The menu is gone after Back, and the day view is still there.
check_pref still-day view day

# ------------------------------------------------------------------ task onto the all-day row
# A task dragged from the hours onto the all-day row is planned for that whole day, also when the
# hours are scrolled down: the hidden early hours under the row once took the drop (Wim, 2026-12-03).
FLOW=drag-all-day
demo_start "view=day\ntheme=light\nlang=nl\n"
# The hours scrolled to their start, then a little down again (as after opening at the current
# hour), with the slot that holds "Offerte uitwerken" still on screen below the all-day row.
adb shell input swipe 300 900 300 1700 300; sleep 1
adb shell input swipe 300 900 300 1700 300; sleep 1.5
dump
lies=$($UI find "$OUT/ui.xml" "Verjaardag Lies" --contains) || lies=
ly=${lies#* }
# Clear of the toolbar over the bottom of the hours.
low=1700
at=
if [ -n "$lies" ]; then
  # Scroll the hours slowly (no fling) until the task's slot sits just below the all-day row.
  for try in 1 2 3 4 5 6 7 8; do
    at=$($UI find "$OUT/ui.xml" "Offerte uitwerken" --between $((ly + 150)) $low) || at=
    [ -n "$at" ] && [ "${at#* }" -le $((ly + 450)) ] && break
    adb shell input swipe 300 1200 300 950 1500; sleep 1.5
    dump
  done
fi
if [ -n "$at" ] && [ -n "$lies" ]; then
  shot "$FLOW-before"
  x=${at% *}; y=${at#* }; lx=${lies% *}; ly=${lies#* }
  adb shell input motionevent DOWN $x $y
  sleep 1
  for i in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input motionevent MOVE $((x + (lx - x) * i / 10)) $((y + (ly - y) * i / 10))
  done
  sleep 0.8
  adb exec-out screencap -p > "$OUT/shots/$FLOW-over-row.png"
  adb shell input motionevent UP $lx $ly
  sleep 3
  dump
  got=$($UI find "$OUT/ui.xml" "Offerte uitwerken" --between $((ly - 200)) $((ly + 200))) || got=
  # A third all-day item folds the row to two lines and "+2": then the notice tells the day without a time.
  [ -n "$got" ] || got=$($UI texts "$OUT/ui.xml" | grep -E '^Offerte uitwerken ingepland op [^:]*$') || got=
  shot "$FLOW-after"
  if [ -n "$got" ]; then
    result OK dropped "the task is in the all-day row ($got, the row at $ly)" "$FLOW-after.png"
  else
    result FAIL dropped "the task isn't in the all-day row (the row at y $ly)" "$FLOW-after.png"
  fi
else
  shot "$FLOW-missing"
  result FAIL setup "not on screen: Offerte uitwerken (${at:-no}) or Verjaardag Lies (${lies:-no})" "$FLOW-missing.png"
fi

# ------------------------------------------------------------------ offline, after a restart
# What was loaded stays after the app is closed, also without network: the app (and the widgets,
# which read the same saved copy) shows it, with the offline cloud. Twice, so an offline start
# never wipes the saved copy either (Wim, 2026-12-03: widgets lost their data).
FLOW=offline
demo_start "view=day\ntheme=light\nlang=nl\n"
check_text online "Verjaardag Lies"
sleep 3
# restart_offline: closes the app and opens it again without network, keeping its saved data.
restart_offline() {
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'printf \"view=day\ntheme=light\nlang=nl\nnetwork=off\n\" > files/demo'"
  adb shell am start -W -n $ACT > /dev/null
  sleep 8
}
restart_offline
check_text kept "Verjaardag Lies"
check_text cloud "Offline" 8
restart_offline
check_text kept-again "Verjaardag Lies"
# Back to the network for the flows below.
adb shell "run-as $PKG sh -c 'printf \"view=day\ntheme=light\nlang=nl\n\" > files/demo'"

# ------------------------------------------------------------------ a widget on the home screen
# A real Vandaag widget on the launcher keeps showing today through what a phone does to an app in
# the background (Wim, 2026-12-03: "the widget keeps losing its data"): the app killed, a refresh
# without network, Doze, and a restart of the phone.
FLOW=widget
demo_start "view=day\ntheme=light\nlang=nl\n"
JOB=1347177042   # Alarms.REFRESH_JOB
# widget_check STEP: the widget on the home screen shows today's all-day item within 30 s; in the
# Christmas holidays that one stands first and the rest folds into a number. The
# launcher may have put it on its second page (Home goes back to the first), so both are looked at.
widget_check() {
  local start=$SECONDS page=0
  adb shell input keyevent KEYCODE_HOME
  sleep 1
  while :; do
    dump
    if $UI find "$OUT/ui.xml" "Verjaardag Lies" --contains > /dev/null || $UI find "$OUT/ui.xml" "Kerstvakantie" --contains > /dev/null; then
      shot "$FLOW-$1"
      result OK "$1" "the widget shows today's all-day item after $((SECONDS - start)) s" "$FLOW-$1.png"
      return
    fi
    [ $((SECONDS - start)) -ge 30 ] && break
    # The other page: to the right from the first, back to the first from the second.
    if [ $page = 0 ]; then adb shell input swipe 950 1300 150 1300 250; page=1
    else adb shell input swipe 150 1300 950 1300 250; page=0; fi
    sleep 2
  done
  shot "$FLOW-$1"
  result FAIL "$1" "the widget doesn't show today's all-day item within 30 s" "$FLOW-$1.png"
}
# set_network on|off: what the next start of the app (demo mode) gets.
set_network() {
  local extra=""
  [ "$1" = off ] && extra='network=off\n'
  adb shell "run-as $PKG sh -c 'printf \"view=day\ntheme=light\nlang=nl\n$extra\" > files/demo'"
}
adb shell input keyevent KEYCODE_HOME
sleep 2
adb shell am start -n $PKG/to.wim.planner.demo.PinWidgetActivity > /dev/null
sleep 3
# The launcher asks first ("Add to home screen", or "Add automatically" on some versions).
tap "Add to home screen" || tap "Add automatically" || tap "Add" || log "no confirmation to tap"
sleep 4
widget_check placed
# The app killed in the background (as Android does to save memory), then its periodic refresh.
adb shell am kill $PKG
sleep 3
widget_check after-kill
adb shell cmd jobscheduler run -f $PKG $JOB > /dev/null
sleep 12
widget_check after-refresh
# The same without network: what was saved stays on the widget.
set_network off
adb shell am kill $PKG
adb shell cmd jobscheduler run -f $PKG $JOB > /dev/null
sleep 12
widget_check offline-refresh
# Doze (the phone idle for a long time), a refresh in a maintenance window, then awake again.
adb shell dumpsys deviceidle force-idle > /dev/null
adb shell am kill $PKG
adb shell cmd jobscheduler run -f $PKG $JOB > /dev/null
sleep 12
adb shell dumpsys deviceidle unforce > /dev/null
widget_check after-doze
# A restart of the phone, still without network: the widget shows the saved day again.
# reboot: restarts the phone and waits until it is unlocked again (the log so far is kept).
reboot() {
  adb logcat -d >> "$OUT/logcat-before-reboot.txt"
  adb reboot
  adb wait-for-device
  for i in $(seq 1 90); do
    [ "$(adb shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ] && break
    sleep 2
  done
  sleep 10
  adb shell input keyevent KEYCODE_WAKEUP
  adb shell wm dismiss-keyguard > /dev/null 2>&1
  adb shell settings put global hide_error_dialogs 1
  adb shell svc power stayon true
  sleep 20
}
reboot
widget_check after-reboot
# A refresh after the restart, still offline, and then with the network back.
adb shell cmd jobscheduler run -f $PKG $JOB > /dev/null
sleep 12
widget_check after-reboot-refresh
set_network on
adb shell am kill $PKG
adb shell cmd jobscheduler run -f $PKG $JOB > /dev/null
sleep 12
widget_check online-again
# An update of the app (Wim installs every release): the widget shows today again right after it.
adb install -r -g "$APK" > /dev/null || log "reinstall failed"
sleep 5
widget_check after-update
# An app the phone thinks is rarely used (standby bucket "rare", or "restricted" by battery
# saving) gets its background work delayed for hours: the widget must still come back after a
# restart and after an update.
# A phone on the charger is exempt from those limits, so the emulator pretends to be unplugged.
for bucket in rare restricted; do
  adb shell am set-standby-bucket $PKG $bucket
  reboot
  adb shell dumpsys battery unplug
  log "standby bucket after the restart: $(adb shell am get-standby-bucket $PKG | tr -d '\r')"
  widget_check after-reboot-$bucket
  adb shell am set-standby-bucket $PKG $bucket
  adb install -r -g "$APK" > /dev/null || log "reinstall failed"
  adb shell am set-standby-bucket $PKG $bucket
  sleep 5
  widget_check after-update-$bucket
done
adb shell dumpsys battery reset
adb shell am set-standby-bucket $PKG active
front

# ------------------------------------------------------------------ bottom sheets
# A sheet tall enough to reach the status bar stood still (before 2026-12-04 it jumped up and down
# without end: Material's sheet padded itself for the status bar only while under it). And the
# list under the calendar is shut, half open or opened over the whole screen, and Back goes one step down.
FLOW=sheets
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"

# check_steady STEP LABEL: LABEL (a button at the foot of an open sheet) is on screen and doesn't
# move over 3 s. A sheet that keeps jumping also never lets uiautomator see an idle screen.
check_steady() {
  local first="" at moved=0 i
  for i in 1 2 3 4 5 6; do
    dump
    at=$($UI find "$OUT/ui.xml" "$2" --last) || { moved=2; break; }
    [ -z "$first" ] && first=$at
    [ "$at" != "$first" ] && moved=1
    sleep 0.5
  done
  shot "$FLOW-$1"
  case $moved in
    0) result OK "$1" "$2 stays at $first" "$FLOW-$1.png" ;;
    1) result FAIL "$1" "$2 moved from $first to $at" "$FLOW-$1.png" ;;
    *) result FAIL "$1" "not on screen (or never still): $2" "$FLOW-$1.png" ;;
  esac
}

# The filters of Taken and Tijd, the new task and the new timer: every kind of sheet in the app.
open_list tasks Taken
check_tap tasks-filter "Taken filteren" --contains
check_steady tasks-filter-still Klaar
back
check_tap new-task "Nieuwe taak"
# The new-task sheet closes with Annuleren (2026-12-05, PR #122).
check_steady new-task-still Annuleren
check_tap new-task-close Annuleren
open_list time Tijd
check_tap time-filter "Tijd filteren" --contains
check_steady time-filter-still Klaar
back
check_tap new-timer "Timer starten"
check_steady new-timer-still Annuleren
# The day and times of a timer in one row without a label ("zo 6 dec, 12:17") and the task
# planning's picker (2026-12-06); found by its ", HH:" part.
check_tap new-timer-when ", $(adb shell date +%H | tr -d '\r'):" --contains
check_text new-timer-when-picker OK
back
check_text new-timer-when-closed Annuleren
check_tap new-timer-cancel Annuleren

# The list under the calendar (Wim, 2026-12-15): shut, half open (the toolbar and "+" fade
# together, docs/decisions.md) and Back folds it shut again.
to_calendar calendar
check_tap sheet-half Sleepgreep
check_text sheet-half-open "Website herwerken"
check_gone sheet-half-no-plus Nieuw 0 exact
check_gone sheet-half-no-toolbar "3 dagen" 0
back
check_shut sheet-shut
open_list sheet-routines Routines
# A routine's page: its history says when a moment was ticked off ("Gedaan om 07:52", the log
# page's creation time), and the Voorraad card has its two buttons in a row under the stock
# (Wim, 2026-12-18: "Ander aantal" sat oddly next to Aangevuld; no "Zelf" under own ticks).
# The row's own title, not the summary's "Medicatie · bijna op".
check_tap routine-page Medicatie
check_text routine-done-time "Gedaan om"
check_gone routine-no-self Zelf 0
for _ in 1 2 3; do
  dump
  $UI find "$OUT/ui.xml" "Ander aantal" > /dev/null && break
  adb shell input swipe 540 1800 540 800 400
  sleep 1.5
done
check_text routine-supply "Ander aantal"
back
check_text routine-back Vandaag
# Back from there: the calendar again.
back
check_shut sheet-back-shut

# ------------------------------------------------------------------ day and time picker
# "Hele dag" under the time dial was cut off and pressed against Annuleren/OK (Wim, 2026-12-05):
# it now sits on the left of the action row, also at the largest text size.
FLOW=when
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
for scale in 1.0 2.0; do
  adb shell settings put system font_scale $scale
  sleep 2
  front
  open_list tasks-$scale Taken
  check_tap new-task-$scale "Nieuwe taak"
  check_tap planning-$scale "Planning:" --contains
  # The start tab, "Tijd toevoegen" while there is none, gives the planning a time and opens the dial.
  check_tap start-$scale "Tijd toevoegen"
  check_text all-day-action-$scale "Hele dag"
  dump
  if all=$($UI find "$OUT/ui.xml" "Hele dag") && cancel=$($UI find "$OUT/ui.xml" Annuleren --last); then
    dy=$(( ${cancel#* } - ${all#* } ))
    if [ $scale = 1.0 ] && [ ${dy#-} -gt 20 ]; then
      result FAIL all-day-row-$scale "Hele dag at $all, Annuleren at $cancel: not in one row" "$FLOW-all-day-action-$scale.png"
    elif [ $dy -lt 0 ]; then
      result FAIL all-day-row-$scale "Hele dag at $all is below Annuleren at $cancel" "$FLOW-all-day-action-$scale.png"
    else
      result OK all-day-row-$scale "Hele dag at $all, Annuleren at $cancel" "$FLOW-all-day-action-$scale.png"
    fi
  else
    result FAIL all-day-row-$scale "Hele dag or Annuleren not on screen" "$FLOW-all-day-action-$scale.png"
  fi
  # Hele dag takes the time away again: back on the day tab; the time tab reads "Tijd toevoegen" again.
  check_tap all-day-$scale "Hele dag" --last
  check_text day-tab-$scale "Tijd toevoegen"
  check_tap cancel-$scale Annuleren --last
  check_tap close-$scale Annuleren --last
done
adb shell settings put system font_scale 1.0
sleep 2

# ------------------------------------------------------------------ time zone
# Travelling: an all-day event stays on its own date in every time zone, as in Google Calendar,
# while the app is open, after a restart and in the widgets' data. Kerstmis is 25 December.
FLOW=time-zone
set_zone Europe/Brussels
demo_start "anchor=2026-12-24\nview=day\ntheme=light\nlang=nl\n"
check_text brussels-24-december Kerstvakantie 20
check_gone brussels-24-december-no-kerstmis Kerstmis 1
# Flying west: midnight in Brussels is the evening before in New York.
set_zone America/New_York
check_gone new-york-24-december-open Kerstmis
adb shell am force-stop $PKG
adb shell am start -W -n $ACT > /dev/null
sleep 6
check_text new-york-24-december-restarted Kerstvakantie 20
check_gone new-york-24-december-restarted-no-kerstmis Kerstmis 1
# Flying east: midnight in Brussels is the morning in Tokyo, so it would reach into the 26th.
set_zone Europe/Brussels
demo_start "anchor=2026-12-26\nview=day\ntheme=light\nlang=nl\n"
check_text brussels-26-december "Tweede kerstdag" 20
set_zone Asia/Tokyo
check_gone tokyo-26-december-open Kerstmis
set_zone Europe/Brussels

# ------------------------------------------------------------------ dark theme and empty data
FLOW=dark
demo_start "anchor=2026-12-28\nview=week\ntheme=dark\nlang=nl\n"
check_pref week-of-28-december anchor 2026-12-28
check_text all-day Kerstvakantie

FLOW=empty
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\ndata=empty\n"
check_pref opens view week

# ------------------------------------------------------------------ first start (onboarding, 2026-12-18)
# An account that used Planner before: the setup screen "Welkom terug" while the load runs (slow on
# purpose), then once the permissions screen when something is missing, then the calendar.
FLOW=onboarding-back
adb shell pm revoke $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\nonboarding=back\nload_ms=20000\n"
check_text welcome-back "Welkom terug" 10
check_text permissions "Toestaan" 30
check_tap skip-permissions "Overslaan"
# A new account: the steps after Google (calendars per account, tasks and time, first project).
FLOW=onboarding-new
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\nonboarding=new\n"
check_text calendars "Ander Google-account" 10
check_tap tasks-and-time "Volgende"
check_text toggl "Toggl Track"
check_tap project "Volgende"
check_text first-project "Project toevoegen"
check_tap done "Klaar"
shot onboarding-new-after
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1

# ------------------------------------------------------------------ every widget and the launcher shortcuts
# A picture of each of the eight widgets on the home screen, in light and dark, and the launcher's
# shortcuts as Android lists them (Wim, 2026-12-11: "don't forget widgets ... launcher shortcuts").
# Only pictures and what Android reports; the widget flow above checks what a widget keeps.
FLOW=gallery
demo_start "anchor=$ANCHOR\nview=week\ntheme=light\nlang=nl\n"
adb shell input keyevent KEYCODE_HOME
sleep 1
for w in planning overview tasks now week time month; do
  adb shell am start -n $PKG/to.wim.planner.demo.PinWidgetActivity --es widget $w > /dev/null
  sleep 3
  tap "Add to home screen" || tap "Add automatically" || tap "Add" || log "no confirmation to tap for $w"
  sleep 3
  # The widget's own settings open first on some launchers: keep what they suggest.
  tap "Klaar" > /dev/null 2>&1 || true
  sleep 2
  adb shell input keyevent KEYCODE_HOME
  sleep 1
done
# gallery_pages THEME: a picture of the home screen's first four pages.
gallery_pages() {
  adb shell input keyevent KEYCODE_HOME
  sleep 2
  for page in 1 2 3 4; do
    # Only the picture: the home screen with ticking widgets keeps uiautomator from a dump.
    adb exec-out screencap -p > "$OUT/shots/$FLOW-$1-page-$page.png"
    result OK "$1-page-$page" "picture" "$FLOW-$1-page-$page.png"
    adb shell input swipe 950 1300 150 1300 250
    sleep 2
  done
  for page in 1 2 3 4; do adb shell input swipe 150 1300 950 1300 250; sleep 1; done
}
sleep 5
gallery_pages light
adb shell cmd uimode night yes > /dev/null
sleep 8
gallery_pages dark
adb shell cmd uimode night no > /dev/null
sleep 3
result OK widgets "every widget pinned (pictures: gallery-light-page-*, gallery-dark-page-*)"
adb shell dumpsys shortcut > "$OUT/shortcuts.txt" 2> /dev/null
# The demo runs in Dutch on an English phone: the labels follow the app's language, as its screens.
labels=$(grep -A400 "Package: $PKG" "$OUT/shortcuts.txt" | grep -m4 "shortLabel=" | sed 's/.*shortLabel=\([^,]*\),.*/\1/' | paste -sd '|')
if [ -z "$labels" ]; then
  result FAIL shortcuts "Android lists no launcher shortcuts for Planner (shortcuts.txt)"
elif echo "$labels" | grep -q "Taken" && echo "$labels" | grep -q "Nieuwe taak"; then
  result OK shortcuts "launcher shortcuts in Dutch: $labels"
else
  result FAIL shortcuts "launcher shortcuts not in the app's language: $labels"
fi

# ------------------------------------------------------------------ dragging to the edge of the hours
# A block held near the bottom of the hours scrolls them on, so a later hour can be reached; the
# drop lands where the finger is after the scroll (2026-12-19). Last of the item flows: it moves
# the Stand-up, which earlier flows look for at 9:00.
FLOW=drag-edge
demo_start "view=day\ntheme=light\nlang=nl\n"
# The hours scrolled to their start, then slowly down until the Stand-up shows: the evening is off screen.
adb shell input swipe 300 900 300 1700 300; sleep 1
adb shell input swipe 300 900 300 1700 300; sleep 1.5
dump
at=$($UI find "$OUT/ui.xml" Stand-up) || at=
for try in 1 2 3 4 5 6; do
  [ -n "$at" ] && break
  adb shell input swipe 300 1300 300 1000 1500; sleep 1.5
  dump
  at=$($UI find "$OUT/ui.xml" Stand-up) || at=
done
# Clear of the toolbar and "+" that float over the bottom of the hours.
if [ -n "$at" ] && [ "${at#* }" -gt 1200 ]; then
  adb shell input swipe 300 1200 300 800 1500; sleep 1.5
  dump
  at=$($UI find "$OUT/ui.xml" Stand-up) || at=
fi
if [ -n "$at" ] && ! $UI find "$OUT/ui.xml" "23:00" > /dev/null; then
  shot "$FLOW-before"
  x=${at% *}; y=${at#* }
  adb shell input motionevent DOWN $x $y
  sleep 1
  adb shell input motionevent MOVE $x $((y + 20))
  sleep 1
  # Just above the shut list under the calendar (its handle) lies the bottom edge of the hours.
  handle=$($UI find "$OUT/ui.xml" Sleepgreep) || handle=
  ty=1950
  [ -n "$handle" ] && ty=$(( ${handle#* } - 95 ))
  for i in 1 2 3 4 5 6 7 8 9 10; do
    adb shell input motionevent MOVE $x $((y + 20 + (ty - y - 20) * i / 10))
  done
  # Held still near the edge: the hours scroll on to their end.
  sleep 8
  adb exec-out screencap -p > "$OUT/shots/$FLOW-held.png"
  # Then up to the evening, clear of the edge, and let go there.
  dy=$((ty - 450))
  for i in 1 2 3 4 5; do adb shell input motionevent MOVE $x $((ty + (dy - ty) * i / 5)); done
  sleep 1
  adb shell input motionevent UP $x $dy
  sleep 3
  # The Stand-up has guests: moving it asks whether Google mails them.
  tap "Niet mailen" > /dev/null || true
  sleep 1.5
  shot "$FLOW-after"
  # The "Afspraak verplaatst" toast can cover the late hours, so compare with 19:00 (the Stand-up starts in the morning).
  late=$($UI find "$OUT/ui.xml" "19:00") || late=
  moved=$($UI find "$OUT/ui.xml" Stand-up) || moved=
  if [ -n "$late" ] && [ -n "$moved" ] && [ "${moved#* }" -gt "${late#* }" ]; then
    result OK scrolled "the hours scrolled on and the Stand-up landed late (y ${moved#* }, 19:00 at ${late#* })" "$FLOW-after.png"
  else
    result FAIL scrolled "the hours didn't scroll on or the drop missed (19:00 ${late:-not shown}, Stand-up ${moved:-not shown})" "$FLOW-after.png"
  fi
else
  shot "$FLOW-missing"
  result FAIL setup "not on screen: Stand-up (${at:-no}) or the evening already shown" "$FLOW-missing.png"
fi

finish
