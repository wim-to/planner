"""Helpers of the AI testers (docs/testing.md, "AI testers"). Standard library only.

  persona PERSONAS.JSON PLATFORM ID        that persona as JSON (with its platform)
  matrix PERSONAS.JSON PLATFORM SELECTION  the GitHub Actions matrix: "all", "none" or ids a,b
  transcript AGENT.JSONL                   what the agent said and did, as Markdown
  summary RESULTS_DIR [TITLE]              SUMMARY.md of every persona's report, with the score
"""

import glob
import json
import os
import sys

SEVERITY = ["blocker", "major", "minor", "cosmetic"]


def persona(personas, platform, pid):
    for p in personas.get(platform, []):
        if p["id"] == pid:
            return {**p, "platform": platform}
    raise SystemExit(f"No {platform} persona {pid}")


def matrix(personas, platform, selection):
    ids = [p["id"] for p in personas.get(platform, [])]
    selection = (selection or "").strip()
    if selection in ("", "none"):
        chosen = []
    elif selection == "all":
        chosen = ids
    else:
        wanted = [s.strip() for s in selection.split(",") if s.strip()]
        unknown = [w for w in wanted if w not in ids]
        if unknown:
            raise SystemExit(f"Unknown {platform} personas: {', '.join(unknown)} (known: {', '.join(ids)})")
        chosen = wanted
    return {"persona": chosen} if chosen else {"persona": ["none"]}


def transcript(lines):
    out = []
    for line in lines:
        try:
            msg = json.loads(line)
        except ValueError:
            continue
        if msg.get("type") == "assistant":
            for part in msg.get("message", {}).get("content", []):
                if part.get("type") == "text" and part.get("text", "").strip():
                    out.append(part["text"].strip())
                elif part.get("type") == "tool_use":
                    cmd = part.get("input", {}).get("command") or part.get("input", {}).get("file_path") or ""
                    out.append(f"`{part.get('name')}: {cmd}`")
        elif msg.get("type") == "result":
            out.append(f"**Result:** {msg.get('subtype', '')}, {msg.get('num_turns', '?')} turns" + (f", error: {msg.get('result')}" if msg.get("is_error") else ""))
    return "\n\n".join(out) + "\n"


def read_findings(folder):
    try:
        with open(os.path.join(folder, "findings.json")) as f:
            data = json.load(f)
        score = data.get("score")
        score = float(score) if isinstance(score, (int, float)) and 0 <= score <= 10 else None
        return score, [i for i in data.get("issues", []) if isinstance(i, dict)]
    except (OSError, ValueError, AttributeError):
        return None, None


def summary(results_dir, title="AI testers"):
    """SUMMARY.md: the average score, one row per persona and every issue, most severe first."""
    rows, issues, scores = [], [], []
    for folder in sorted(glob.glob(os.path.join(results_dir, "*", ""))):
        pid = os.path.basename(os.path.normpath(folder))
        try:
            with open(os.path.join(folder, "persona.json")) as f:
                p = json.load(f)
        except (OSError, ValueError):
            continue
        score, found = read_findings(folder)
        if score is not None:
            scores.append(score)
        shots = len(glob.glob(os.path.join(folder, "*.png")))
        state = "report" if found is not None else "NO REPORT (see transcript.md)"
        try:
            with open(os.path.join(folder, "run.json")) as f:
                setup = json.load(f).get("setup")
        except (OSError, ValueError, AttributeError):
            setup = None
        if setup:
            state = f"NOT RUN: {setup}"
        rows.append(f"| [{pid}]({pid}/report.md) | {p.get('platform', '')} | {p.get('lang', '')} | {'' if score is None else f'{score:g}'} | {len(found or [])} | {shots} | {state} |")
        for i in found or []:
            issues.append((SEVERITY.index(i.get("severity")) if i.get("severity") in SEVERITY else len(SEVERITY), pid, i))
    average = sum(scores) / len(scores) if scores else None
    lines = [f"# {title}", ""]
    lines.append(f"**Score: {average:.1f}/10** (average of {len(scores)} of {len(rows)} testers)" if average is not None else "**Score: none** (no tester wrote a report)")
    lines += ["", "| Tester | Platform | Language | Score | Issues | Screenshots | |", "| --- | --- | --- | --- | --- | --- | --- |", *rows, "", "## Issues, most severe first", ""]
    for _, pid, i in sorted(issues, key=lambda x: (x[0], x[1])):
        screens = ", ".join(f"[{s}]({pid}/{s}.png)" for s in i.get("screens", []) if isinstance(s, str))
        lines.append(f"- **{i.get('severity', '?')}** ({pid}, {i.get('screen', '')}): {i.get('title', '')}" + (f" {screens}" if screens else ""))
    return "\n".join(lines) + "\n", average


def main(argv):
    cmd = argv[0] if argv else ""
    if cmd == "persona":
        with open(argv[1]) as f:
            print(json.dumps(persona(json.load(f), argv[2], argv[3]), indent=2, ensure_ascii=False))
    elif cmd == "matrix":
        with open(argv[1]) as f:
            print(json.dumps(matrix(json.load(f), argv[2], argv[3] if len(argv) > 3 else "all")))
    elif cmd == "transcript":
        with open(argv[1]) as f:
            sys.stdout.write(transcript(f))
    elif cmd == "summary":
        text, average = summary(argv[1], argv[2] if len(argv) > 2 else "AI testers")
        sys.stdout.write(text)
        sys.stderr.write(f"score={'' if average is None else f'{average:.1f}'}\n")
    else:
        raise SystemExit(__doc__)


if __name__ == "__main__":
    main(sys.argv[1:])
