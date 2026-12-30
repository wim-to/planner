#!/bin/bash
# Pictures of every screen for a visual review (docs/testing.md, "Emulator tests"): the debug APK in
# demo mode on a running emulator, set to one LOOK: a phone (light, dark, German with large text, on
# its side) or a tablet (on its side, upright). Nothing is checked; a place that can't be reached is
# listed in missing.txt. Run from the repository root with one emulator attached:
#
#   bash android/scripts/looks-flows.sh app-debug.apk out-dir phone|phone-dark|phone-large|phone-side|tablet|tablet-portrait
#
# Results: out-dir/*.png, scaled down, numbered in the order they were taken.

set -u
APK=$1
OUT=$2
LOOK=${3:-phone}
PKG=to.wim.planner.debug
ACT=$PKG/to.wim.planner.MainActivity
UI="python3 android/scripts/emulator_ui.py"
THEME=light
LANG_APP=nl
N=0

mkdir -p "$OUT"
: > "$OUT/missing.txt"

# The app's word for a Dutch one that this tour taps, from the app's own texts (German has the longest).
word() {
  if [ "$LANG_APP" = nl ]; then echo "$1"; return; fi
  python3 - "$1" "$LANG_APP" <<'PY'
import sys, xml.etree.ElementTree as ET
texts = lambda lang: {e.get("name"): (e.text or "").replace("\\", "").strip('"')
                      for e in ET.parse(f"android/app/src/main/res/values-{lang}/strings.xml").iter("string")}
word, other = sys.argv[1], texts(sys.argv[2])
print(next((other[name] for name, text in texts("nl").items() if text == word and name in other), word))
PY
}

dump() {
  timeout 20 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
  adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
}

shot() {
  N=$((N + 1))
  adb exec-out screencap -p > "$OUT/$(printf '%03d' $N)-$1.png"
}

# tap LABEL [--contains] [--last]
tap() {
  dump
  local at more
  at=$($UI find "$OUT/ui.xml" "$@")
  # A phone on its side shows little at a time: look further down before giving up.
  for more in 1 2; do
    [ -n "$at" ] || [ "$LOOK" != phone-side ] && break
    adb shell input swipe $((W / 2)) $((H * 72 / 100)) $((W / 2)) $((H * 32 / 100)) 400
    sleep 1
    dump
    at=$($UI find "$OUT/ui.xml" "$@")
  done
  [ -n "$at" ] || { echo "$1 (after picture $N)" >> "$OUT/missing.txt"; return 1; }
  adb shell input tap $at
  sleep 1.5
}

back() { adb shell input keyevent KEYCODE_BACK; sleep 1; }

# scroll STEP TIMES: pictures of the screens further down; X is where a finger scrolls (percent of the width).
scroll() {
  local i
  for i in $(seq 1 "$2"); do
    adb shell input swipe $((W * ${3:-50} / 100)) $((H * 72 / 100)) $((W * ${3:-50} / 100)) $((H * 32 / 100)) 400
    sleep 1
    shot "$1-$i"
  done
}

demo_start() {
  adb shell am force-stop $PKG
  adb shell "run-as $PKG sh -c 'mkdir -p files && rm -f files/demo.seeded && printf \"$1theme=$THEME\nlang=$LANG_APP\n\" > files/demo'"
  adb shell am start -W -n $ACT > /dev/null
  turn
  # A slow emulator can take longer than usual to draw the first screen; one that stays empty is a finding.
  local try
  for try in 1 2 3 4 5 6; do
    rm -f "$OUT/ui.xml"
    dump
    grep -q 'text="[^"]' "$OUT/ui.xml" 2> /dev/null && break
    [ $try = 6 ] && echo "EMPTY SCREEN after a start (after picture $N)" >> "$OUT/missing.txt"
    sleep 4
  done
  sleep 6
}

# The picture of the screen as it is laid out: size in pixels, density, turned or not.
W=1080; H=2400
case $LOOK in
  phone-dark) THEME=dark ;;
  phone-large) LANG_APP=de; adb shell settings put system font_scale 1.5 ;;
  phone-side) W=2400; H=1080 ;;
  tablet) W=2560; H=1600; adb shell wm size 1600x2560; adb shell wm density 320 ;;
  tablet-portrait) W=1600; H=2560; adb shell wm size 1600x2560; adb shell wm density 320 ;;
esac
adb shell settings put system accelerometer_rotation 0
# Turned by the window manager: the setting alone was written and then put back while the phone started.
turn() { [ $W -gt $H ] && adb shell cmd window user-rotation lock 1 > /dev/null; }
turn

adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1800000
adb shell svc power stayon true
[ "$THEME" = dark ] && adb shell cmd uimode night yes > /dev/null
adb install -r -g "$APK" || exit 1

# ---- the calendar's views
for view in day 3day week month schedule; do
  demo_start "view=$view\n"
  shot "calendar-$view"
done
demo_start "anchor=2026-12-28\nview=week\n"
shot calendar-busy-week

# ---- the places
demo_start "view=day\n"
tap "$(word Taken)" --last && { shot tasks; scroll tasks 3; }
tap "$(word Taken)" --last
tap "$(word Taken) filter" --contains && { shot tasks-filter; scroll tasks-filter 2; back; }
demo_start "view=day\n"
tap "$(word Taken)" --last
tap "Facturen nakijken" && { shot task; scroll task 2; back; }
tap "$(word Routines)" --last && { shot routines; scroll routines 2; }
demo_start "view=day\n"
tap "$(word Routines)" --last
tap Medicatie && { shot routine; scroll routine 3; back; }
tap "$(word Routines) filter" --contains && { shot routines-filter; back; }
demo_start "view=day\n"
tap "$(word Tijd)" --last && { shot time; scroll time 2; }
demo_start "view=day\n"
tap "$(word Tijd)" --last
tap "$(word Tijd) filter" --contains && { shot time-filter; scroll time-filter 1; back; }
tap "Offerte uitwerken" --last && { shot time-entry; scroll time-entry 1; back; }

# ---- an item of the calendar, the list under it, new things, search
demo_start "view=schedule\n"
for item in Stand-up "Klant Delta" "Lunch met Sarah" "Verjaardag Lies"; do
  tap "$item" --contains && { shot "event-$item"; scroll "event-$item" 1; back; }
done
if tap "$(word Sleepgreep)"; then shot sheet; fi
for kind in Afspraak Projecttijd Taak Routine Timer; do
  demo_start "view=day\n"
  tap "$(word Nieuw)" || continue
  [ $kind = Afspraak ] && shot new
  tap "$(word $kind)" --last && { shot "new-$kind"; scroll "new-$kind" 1; }
done
demo_start "view=day\n"
tap "$(word Zoeken)" && { shot search; adb shell input text over; sleep 2; shot search-results; }

# ---- the settings, every page
demo_start "view=day\n"
tap "$(word Instellingen)"
shot settings
for page in "Agenda’s" Projecten Accounts AI-assistenten Meldingen Weergave Back-up; do
  tap "$(word "$page")" --last || continue
  shot "settings-$page"
  scroll "settings-$page" 1 75
  if [ "$page" = "Agenda’s" ] && tap Wim; then shot settings-calendar; scroll settings-calendar 1 75; back; fi
  if [ "$page" = Meldingen ]; then
    for part in "Afspraken en projecttijd" Taken Routines "Lang lopende timer"; do tap "$(word "$part")" --last && { shot "settings-notify-$part"; back; }; done
  fi
  if [ "$page" = Projecten ] && tap "Klant Delta" --last; then
    shot settings-project
    for part in Projecttijd Takenbronnen Routines Tijdregistratie Vergaderverslagen; do
      tap "$(word "$part")" --last && { shot "settings-project-$part"; scroll "settings-project-$part" 1 75; back; }
    done
    back
  fi
  back
done

# ---- nothing yet, and the first start
demo_start "view=week\ndata=empty\n"
shot empty-calendar
for place in Taken Routines Tijd; do tap "$(word $place)" --last && shot "empty-$place"; done
adb shell pm revoke $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
demo_start "view=week\nonboarding=new\n"
shot start-new
for step in 1 2; do tap "$(word Volgende)" && shot "start-new-$step"; done

rm -f "$OUT/ui.xml"
# Half the size is enough to judge a screen and keeps the branch small.
python3 -c 'import PIL' 2> /dev/null || pip install -q pillow > /dev/null 2>&1
python3 - "$OUT" <<'PY' || true
import glob, sys
from PIL import Image
for path in glob.glob(sys.argv[1] + "/*.png"):
    image = Image.open(path).convert("RGB")
    image.resize((image.width // 2, image.height // 2), Image.LANCZOS).save(path, optimize=True)
PY
echo "$N pictures; not reached:"; cat "$OUT/missing.txt"
exit 0
