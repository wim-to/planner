#!/bin/bash
# One AI tester (docs/testing.md, "AI testers"): sets the app up for one persona and lets a
# headless Claude Code agent use it, writing its report and screenshots to OUT.
#
#   bash testers/run_agent.sh android|desktop PERSONA_ID OUT [BRIEF] [MAX_TURNS] [MODEL]
#
# Needs CLAUDE_CODE_OAUTH_TOKEN (or ANTHROPIC_API_KEY) and the `claude` CLI. Android needs a running
# emulator with the debug APK installed; desktop needs windows/dist (npm run build) and Chrome.
set -u
PLATFORM=$1
ID=$2
OUT=$(realpath -m "$3")
BRIEF=${4:-testers/AGENT_BRIEF.md}
TURNS=${5:-150}
MODEL=${6:-}
REPO=$(pwd)

mkdir -p "$OUT"
python3 -I testers/summarize.py persona testers/personas.json "$PLATFORM" "$ID" > "$OUT/persona.json" || exit 1

if [ "$PLATFORM" = android ]; then
  START_APP=(python3 testers/android/phone.py start "$OUT/persona.json")
  TOOLS='Bash(python3 testers/android/phone.py *)'
else
  START_APP=(node testers/desktop/desktop.mjs start "$OUT/persona.json")
  TOOLS='Bash(node testers/desktop/desktop.mjs *)'
fi
# Waiting and looking around are fine too; anything else stays refused.
TOOLS="$TOOLS,Bash(sleep *),Bash(ls *),Bash(cat *),Bash(head *),Bash(grep *),Bash(cd *)"

# The app must be open before an agent starts: a test of a page that never loaded scores the
# runner, not the app (2026-12-10). One retry, then the run is left out of the average.
if ! "${START_APP[@]}" > "$OUT/start.txt" 2>&1; then
  [ "$PLATFORM" = desktop ] && node testers/desktop/desktop.mjs stop
  sleep 5
  if ! "${START_APP[@]}" > "$OUT/start.txt" 2>&1; then
    cat "$OUT/start.txt"
    echo '{"exit": -1, "seconds": 0, "setup": "the app did not open"}' > "$OUT/run.json"
    echo "The app did not open for $ID; no agent was started."
    exit 0
  fi
fi
cat "$OUT/start.txt"

# The agent works in a folder of its own, away from the repository's CLAUDE.md (that one is for
# developers): only the tools, the brief and its results folder are there. The results folder is a
# real folder inside it (Claude Code only writes inside its working folder); it is copied to OUT.
WORK=$(mktemp -d)
ln -s "$REPO/testers" "$WORK/testers"
mkdir -p "$WORK/results"
cp "$OUT/persona.json" "$WORK/results/"
cp "$REPO/$BRIEF" "$WORK/BRIEF.md"

PROMPT="Read BRIEF.md and follow it. PLATFORM=$PLATFORM. Your persona is in results/persona.json. RESULTS=results (write every screenshot and both report files there). Start with a screenshot (NN=01)."
cd "$WORK" || exit 1
START=$(date +%s)
claude -p "$PROMPT" \
  --tools "Bash,Read,Write" \
  --allowedTools "Read,Write,$TOOLS" \
  --permission-mode dontAsk \
  --max-turns "$TURNS" \
  ${MODEL:+--model "$MODEL"} \
  --output-format stream-json --verbose < /dev/null > "$OUT/agent.jsonl" 2> "$OUT/agent.err"
STATUS=$?
cd "$REPO" || exit 1
cp -r "$WORK/results/." "$OUT/"
echo "{\"exit\": $STATUS, \"seconds\": $(( $(date +%s) - START ))}" > "$OUT/run.json"
[ "$PLATFORM" = desktop ] && node testers/desktop/desktop.mjs stop
# A summary of what the agent said and did, for when it stopped before writing its report.
python3 -I testers/summarize.py transcript "$OUT/agent.jsonl" > "$OUT/transcript.md" 2> /dev/null || true
[ -f "$OUT/findings.json" ] || echo "No findings.json: the agent stopped early (exit $STATUS), see transcript.md and agent.err"
exit 0
