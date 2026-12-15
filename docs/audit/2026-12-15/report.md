# Audit report, 2026-12-15

Scope: the source tree, the PC/website build with demo data (Playwright, 1280/768/390 px, light and
dark), the Android code (no emulator run), the worker's code and local tests. Out of scope:
planner.wim.to, Google/Notion/ClickUp/Toggl, the Play Store, load testing.

Baseline gate (main 43c6bfc): Windows `npm run check` 881/881, worker 169/169. Android: CI.

Findings per area are in the `findings-*.md` files next to this one (copy, android, pc, bugs,
security). Critical: 0. High: fixed (onboarding question headings, English in Dutch, shared wording,
Settings out of reach at 600-899 px, letter-by-letter titles in narrow Week columns, slot panel
titles, the three tabs' tops behaving differently on the phone). Medium: fixed, except PC-13
(deliberate owner decision) and PC-14 (documented exception). Security S1 (Notion webhook code)
fixed; S2-S10 are low or design notes left open, see findings-security.md.

Final gate: see the pull request's CI ("Windows checks", "Windows build", "Android", "Worker").
