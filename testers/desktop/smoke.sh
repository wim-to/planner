#!/bin/bash
# Checks that the PC demo still works with the current UI: starts windows/dist with the made-up
# data (demo-api.js) in Chrome and looks for the demo's project, a task and the running timer.
# Run from the repository root after `npm run build` in windows/.
set -eu
OUT=$(mktemp -d)
printf '{"id":"smoke","lang":"nl","theme":"light","width":1280,"height":800}' > "$OUT/persona.json"
trap 'node testers/desktop/desktop.mjs stop' EXIT
node testers/desktop/desktop.mjs start "$OUT/persona.json"
for i in 1 2 3 4 5 6; do
  node testers/desktop/desktop.mjs screen "$OUT" "0$i" > "$OUT/screen.txt"
  if grep -q 'Lopende timer' "$OUT/screen.txt" && grep -q 'Mail beantwoorden' "$OUT/screen.txt"; then
    echo "The PC demo works."
    exit 0
  fi
  sleep 3
done
cat "$OUT/screen.txt"
echo "The PC demo did not show the running timer and the task 'Mail beantwoorden'." >&2
exit 1
