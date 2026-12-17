# Full audit and visual UX pass, 2026-12-17

After PRs 357-367 (everything since the 2026-12-16 audit). Skills: full-audit, visual-ux-development, antislop (+ui, +human), Material 3 for the phone, watch and widgets only; PC/web judged against Fluent 2 and docs/design.md.

## Scope

In scope: the source tree, the PC/web UI built from `windows/` with the demo data (`testers/desktop/demo-api.js`), the phone, widgets and watch in the CI emulator in demo mode, the worker's code. Out of scope: planner.wim.to in production, real Google/Notion/ClickUp/Toggl accounts, load testing. PRs 357-367 did not touch `worker/`, `windows/electron/`, the CSP, the fuses, `platform/` or Android `data/api/`, so the server and the security setup are byte-identical to the 2026-12-16 audit.

## Gate

| Gate | Baseline (main d26325c) | Final |
| --- | --- | --- |
| `windows: npm run check` | pass, 1015 tests | pass, 1014 tests (2 old day-view tests replaced by 1, 1 added for one-at-a-time per routine) |
| `android: :app:testDebugUnitTest` (DayOpen, RoutineSources, Routines) + `:wear:testDebugUnitTest` | pass in CI | pass locally; full run in CI |
| `npm audit --omit=dev` | 2 moderate (semver via electron-updater) | unchanged, not reachable |

## Findings

| Id | Area | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| F1 | Functional (Android) | Voltooien on a reminder while a task was already open in the app: the "Taak voltooien?" question never showed (dialog state read once), the reminder was already gone | Medium | FIXED: the task dialog is keyed by task and by each Voltooien |
| F2 | Functional (PC/web, Android) | A routine source that still held categories from before 3.6 (no longer editable) made routines in other categories vanish silently | Medium | FIXED: such a routine goes to the first source of its databases (`projectOf`, both apps, tests) |
| F3 | Visual (website at phone width) | The Taken sheet took 55% of the screen: the calendar showed about one hour | High | FIXED: the sheet is at most 40% high |
| F4 | Visual (website at phone width) | Nieuw: the five kinds didn't fit, "Timer"/"Afspraak" were cut | Medium | FIXED: smaller buttons at phone width |
| F5 | Visual (PC) | Planning's period title was cut ("17 dec 2026 – 13 ja…") | Medium | FIXED: across New Year only the end has its year ("17 dec – 13 jan 2027") |
| F6 | Functional (watch) | The Routines tile and complication counted "2x per month" routines as today's | Low | FIXED: the phone sends `due` per routine (`countDueNow`); older phones keep the old count |
| F7 | Functional (Android) | Voltooien/Annuleren on a reminder posted before the update did nothing and forgot the reminder | Low | FIXED: the reminder shows again with today's buttons |
| F8 | Functional (PC/web) | A routine ticked from its circle and its right-click menu at once logged twice; the menu said "Gedaan" for a +1 | Low | FIXED: one write per routine at a time (`oneAtATimePer`), "+1" for counted ones |
| F9 | Accessibility (PC/web) | After closing a right-click menu focus went to the page, not back to the card | Low | FIXED: back to the clicked button or the card's first button |
| F10 | Consistency (PC/web) | Routines page rows had no right-click menu (Taken page cards had) | Low | FIXED; docs/design.md updated |
| F11 | Functional (PC/web) | "Naar instellingen" on an empty Taken or Tijd list opened the Settings home, a level above the projects | Low | FIXED: opens Projecten |
| F12 | Wording (watch) | "Geen open taken." and "Vandaag niets te doen." had a full stop, the other one-line empty states not | Low | FIXED in every language |
| F13 | Code | Misplaced doc comment in `notify.js`; unused `stats-fold` class | Low | FIXED |
| F14 | Visual (PC) | Tijd cards and some Taken cards cut title and date at 1280 px beside the three icon buttons | Low | OPEN: needs a design choice (hover actions or ⋯ menu) |
| F15 | Functional | Summary filter dot stays on for ids of deleted projects/categories (both apps) | Low | OPEN |
| F16 | Functional (Android) | "Uit voor" names a task source without a title as empty; PC uses its type | Low | OPEN |
| F17 | Visual (PC/web) | The focused title field reaches 6 px past the cards | Low | WON'T FIX: the inline-edit look keeps the text aligned with the content when not focused |
| F18 | Demo | "2 taken mee verplaatst" on every start of the demo | Low | WON'T FIX: demo data resets each start; in real use the corrected time is saved once |

No Critical or High finding in code. Security: no new endpoints, hosts, secrets or HTML injection; the new "open in Notion/ClickUp/Google" menu items go through `openExternal`, which only allows `https://` (Windows `main.cjs`, web `web.js`).

## New behaviour (Wim, 2026-12-17)

A day clicked in Week, 3 dagen or Maand, or a date in Planning, always opens in Dag (phone, PC, website). Checked on PC/web at 1280 and 390 px. The Taken panel beside the calendar on the PC and website no longer folds (Wim, 2026-12-17); the sheet under the calendar on a narrow window still does.

## Visual pass

PC/web at 1280×800 light and dark and 390×844: every calendar view, Taken, Routines, Tijd, every details panel, every Nieuw tab, Settings home and pages, right-click menus. No console errors. Measured contrast: primary button 5.3 (light) / 6.3 (dark), secondary text 6.2 / 6.9. Watch: every flow of the Wear OS emulator run on main passed with no crash; tiles and screens aligned. Phone and widgets: emulator run on main.
