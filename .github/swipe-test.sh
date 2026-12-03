#!/bin/bash
# DIAGNOSTIC ONLY (scratch branch, never merged): real swipes on an emulator with demo data.
set -x
PKG=to.wim.planner.debug
APK=$(ls android/app/build/outputs/apk/debug/*.apk | head -1)
mkdir -p out
adb shell settings put global hide_error_dialogs 1
adb shell settings put global anr_show_background 0
sleep 30
adb install -r -g "$APK"
adb shell am start -n $PKG/to.wim.planner.MainActivity
sleep 8
adb shell am force-stop $PKG
adb shell run-as $PKG mkdir -p files
adb shell run-as $PKG touch files/demo files/filled
adb shell run-as $PKG ls files
adb logcat -c
adb shell am start -n $PKG/to.wim.planner.MainActivity
sleep 20
adb shell wm size
adb shell screencap -p /sdcard/s00.png
adb shell screenrecord --bit-rate 6000000 --time-limit 175 /sdcard/rec.mp4 &
sleep 3
shot() { adb shell screencap -p /sdcard/$1.png; adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1; }
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS; sleep 10
# Short quick flicks as in Wim's recording (300 px in 80 ms), forward.
for i in 30 31 32 33 34 35 36 37; do adb shell input swipe 700 1250 400 1250 80; sleep 2; shot s$i; done
# Short flicks with a stop before lifting (the finger rests 0 s, swipe then a hold via motionevent).
for i in 40 41 42 43; do adb shell input motionevent DOWN 750 1250; adb shell input motionevent MOVE 650 1250; adb shell input motionevent MOVE 550 1250; adb shell input motionevent MOVE 450 1250; adb shell input motionevent UP 450 1250; sleep 2; shot s$i; done
# Slow drags as a person does them (0.7 s), forward past the week of 28 December.
for i in 01 02 03 04 05 06 07 08; do adb shell input swipe 900 1250 250 1250 700; sleep 2.5; shot s$i; done
# Quick flicks.
for i in 09 10 11 12; do adb shell input swipe 950 1250 300 1250 120; sleep 2.5; shot s$i; done
# Very slow, short drags.
for i in 13 14 15; do adb shell input swipe 800 1250 400 1250 1250; sleep 2.5; shot s$i; done
# Back.
for i in 16 17 18 19 20 21; do adb shell input swipe 250 1250 900 1250 700; sleep 2.5; shot s$i; done
adb shell pkill -INT screenrecord
sleep 4
adb pull /sdcard/rec.mp4 out/ || true
for f in $(adb shell ls /sdcard/ | grep -E '^s[0-9]+\.png' | tr -d '\r'); do adb pull /sdcard/$f out/; done
adb logcat -d > out/logcat.txt
grep -E "REPRO|AndroidRuntime|FATAL" out/logcat.txt | head -400 > out/repro.txt
exit 0
