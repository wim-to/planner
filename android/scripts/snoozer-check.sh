#!/bin/bash
# TEMPORARY: the real Snoozer with Planner. Not to be merged.
set -u
APK=$1; OUT=$2; PKG=to.wim.planner.debug; SN=to.wim.snoozer
mkdir -p "$OUT/shots"; : > "$OUT/results.tsv"
adb root >/dev/null 2>&1; adb wait-for-device; sleep 3
curl -fsSL -o /tmp/snoozer.apk https://github.com/wim-to/snoozer/releases/download/v1.11.1/snoozer-1.11.1.apk
adb install -r -g "$APK"; adb install -r -g /tmp/snoozer.apk
adb shell "run-as $PKG sh -c 'mkdir -p files && rm -f files/demo.seeded && printf \"view=week\ntheme=light\nlang=en\n\" > files/demo'"
adb shell am start -W -n $PKG/to.wim.planner.MainActivity >/dev/null; sleep 6
adb shell am start -W -n $SN/.ui.MainActivity >/dev/null; sleep 4
adb shell cmd notification allow_listener $SN/$SN.service.SnoozeListenerService; sleep 4
adb shell input keyevent KEYCODE_HOME
adb shell setprop log.tag.NotificationService VERBOSE; adb shell setprop log.tag.SnoozeHelper VERBOSE
toggle() { adb shell am start -n $SN/.shortcut.ShortcutActivity -a "$TOGGLE"; }
hash() { python3 -c "h=0
for c in '$1': h=(31*h+ord(c))&0xffffffff
print(h-(1<<32) if h>>31 else h)"; }
remind() { local now=$(( $(date +%s) * 1000 )); echo "am broadcast -n $PKG/to.wim.planner.notify.ReminderReceiver --es reminder '{\"id\":\"$1\",\"at\":$now,\"kind\":\"ROUTINE\",\"title\":\"R $1\",\"whenMs\":$now,\"allDay\":false,\"target\":\"other:$1\",\"hours\":0}' >/dev/null;"; }
snap() { adb shell dumpsys notification --noredact > "$OUT/dump-$1.txt"; adb shell cmd notification list | tr -d '\r' > "$OUT/list-$1.txt"; }
# round NAME WAIT id...
round() {
  local name=$1 wait=$2; shift 2
  toggle; sleep 4
  local c=""; for i in "$@"; do c="$c $(remind $i)"; [ "$wait" = 0 ] || c="$c sleep $wait;"; done
  adb shell "$c"; sleep 8; snap "$name-on"
  local vis=0; for i in "$@"; do grep -q "|$PKG|$(hash $i)|" "$OUT/list-$name-on.txt" && vis=$((vis+1)); done
  toggle; sleep 16; snap "$name-off"
  local back=0; for i in "$@"; do grep -q "|$PKG|$(hash $i)|" "$OUT/list-$name-off.txt" && back=$((back+1)); done
  printf '%s\tsnoozer\t%s\twhile on: %s visible; after off: %s of %s back\t\n' "$([ $back = $# ] && echo PASS || echo FAIL)" "$name" "$vis" "$back" "$#" | tee -a "$OUT/results.tsv"
}
TOGGLE="to.wim.snoozer.action.TOGGLE"
adb logcat -c
round one-a 0 a1; round one-b 0 a2; round one-c 0 a3
round three-fast 0 b1 b2 b3; round three-slow 3 c1 c2 c3; round one-d 0 a4
round five-fast 0 d1 d2 d3 d4 d5
adb shell cmd statusbar expand-notifications; sleep 2; adb exec-out screencap -p > "$OUT/shots/end.png"
adb logcat -d > "$OUT/logcat.txt"
{ echo "# Snoozer"; cat "$OUT/results.tsv"; } > "$OUT/README.md"
exit 0
