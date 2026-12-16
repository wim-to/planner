# Full audit, 2026-12-16

After PRs 349 (Fluent PC/web), 350 and 351. Skills: full-audit, visual-ux-development, antislop (+ui), Material 3 (phone, watch, widgets only), ui-ux-pro-max. PC/web judged against Fluent 2 and the v1.53.3 look (docs/design.md).

## Scope

In scope: the source tree, the PC/web UI built from `windows/` with the demo data (`testers/desktop/demo-api.js`), the Android app and watch in the CI emulator in demo mode, the worker's code and tests. Out of scope: planner.wim.to in production, the real Google, Notion, ClickUp and Toggl accounts, load testing.

## Baseline and final gate

| Gate | Baseline (main 2721f16) | Final |
| --- | --- | --- |
| `windows: npm run check` | pass | pass, 999 tests, 0 failed |
| `android: testDebugUnitTest lintDebug` | pass | pass |
| `worker: npm test` | pass | unchanged |

## Findings

| Id | Area | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| F1 | Architecture | A zustand selector returning a new `{}`/`[]` as fallback (`|| {}` in RoutineSettings, StatsStrip, Settings) makes React re-render forever and the screen goes blank when the value is missing | Critical | FIXED: shared empty constants, rule test in `uiRules.test.js`, plus an error boundary that shows a message and Retry instead of a white window |
| F2 | Functional | A double click on ▶ starts two timers (PC/web and Android) | High | FIXED: `oneAtATime` (JS) and `OneAtATime` (Kotlin), with tests |
| F3 | Performance | PC/web reloaded everything on every window focus (every Alt+Tab) | High | FIXED: no full reload within 60 s of the last one (`focusRefresh`, tested); spec updated |
| F4 | Functional | Android: a double tap on +1 of a counted routine counted twice | Medium | FIXED: one tick per routine at a time |
| F5 | Functional | Android: the week goals in the drawer missed calendar/Toggl time of the goal period outside the loaded range | Medium | FIXED in `TimeScreen.rememberTimeData` |
| F6 | Architecture | Widgets and watch drew routine ticks differently from the app (paused routine half full; counted routine never showed its check) | Medium | FIXED: `TickMarks.routine` and `WatchView.routineTick` follow `Routines.tickState`, tests updated |
| F7 | Performance | Month and calendar range recomputed on every render on PC/web | Medium | FIXED: memoised |
| F8 | Performance | All six languages are in one 1.38 MB bundle (440 kB gzipped) | Medium | PROPOSAL: load the language file on demand |
| F9 | Performance | The cache is written every minute even when nothing changed | Low | PROPOSAL: write only on change |
| F10 | Functional | Tijd, Alle: "Oudere registraties laden" stays when there is nothing older | Low | OPEN |
| F11 | Architecture | 7 circular imports, 29 unused CSS classes | Low | PROPOSAL: clean up in a separate PR |
| F12 | Security | No Critical or High. Lows: no rate limit on the worker, MCP token valid up to an hour after sign-out, optional `client_id` at `/mcp/token`, web refresh tokens in localStorage | Low | PROPOSAL; none is one step from exploitable |
| F13 | Functional | Worker answers 502 for an unexpected upstream error | Low | WON'T FIX: deliberate and tested (`timeout.test.js`, "fails loudly") |

## Visual pass

PC/web captured at 1280×800 light and dark and at 390×844 (calendar views, Taken, Routines, Tijd, filters, every details panel, every Nieuw tab, search, every settings page). The Fluent look of v1.53.3 is back on every screen; no overflow, clipping or broken layout found. Phone, watch and widgets checked on the emulator run of main.

## Verified sound

Electron security (contextIsolation, sandbox, CSP, `isTrustedSender`, fuses) unchanged; every IPC handler validates input; no secrets in the tree; npm audit: 2 moderate issues in `semver`, not reachable from production code.
