# Full audit, 2026-12-19

After PRs 369-392 (everything since the 2026-12-17 audit, PR 368). Skill: full-audit. Functional,
security and architecture reviews ran on the diff since 3374215 for the phone and watch
(`android/`), the PC app and website (`windows/`) and the server (`worker/`); the visual pass ran on
the PC/website UI with the demo data (`testers/desktop/`). The AI testers, the visual UX pass and the
phone's drag and scroll check run in their own threads.

## Scope

In scope: the source tree, the PC/web UI built from `windows/` with `testers/desktop/demo-api.js`,
the worker's code and tests, local unit tests of both apps. Out of scope: planner.wim.to in
production, real Google/Notion/ClickUp/Toggl/Firebase accounts, Cloudflare and Google Cloud
settings, load testing.

## Gate

| Gate | Baseline (main 050d5c4) | Final |
| --- | --- | --- |
| `windows: npm run check` | pass, 1033 tests | pass, 1035 tests |
| `worker: npm test` | pass, 178 tests | pass, 179 tests |
| `android: :app:testDebugUnitTest :wear:testDebugUnitTest` | pass in CI | see the pull request's CI |
| `npm audit --omit=dev` (windows) | 2 moderate (semver via electron-updater) | unchanged, not reachable (only parses this repository's release versions) |

## Findings

| Id | Area | Finding | Severity | Status |
| --- | --- | --- | --- | --- |
| F1 | Functional (PC/web, Android) | The first start after an update (or on a new device) showed reminders of the last day again that the version before had already shown: the first run stored an empty "shown" list, the next run a minute later took every passed reminder as missed | Medium | FIXED: the kept list starts with the time it began (`@since`); only reminders from then on can come late (`startFired`/`firedSince`, both apps, tests) |
| F2 | Functional (Android) | One-tap Google sign-in: when the server or Google refused the code, an error showed and the next tap went the same way; the browser sign-in the spec promises never came. The button was usable again while the exchange still ran | Medium | FIXED: a refused code hands over to the browser sign-in; busy until the server answered (`Accounts.completeNativeSignIn` returns false, test) |
| F3 | Functional (Android) | `Alarms.schedule` ran from several places at once; two runs reading the same old ids could leave an alarm that was never cancelled (a deleted reminder still came) | Medium | FIXED: one schedule at a time |
| F4 | Performance (Android) | Building the watch's reminder list recomputed the event membership of all data once per event reminder (up to 64 times per update) | Medium | FIXED: computed once per update and passed on |
| F5 | Functional (Android) | The watch's reminder list holds each stored reminder since PR 388; a long list of combined reminders could pass the Data Layer's 100 KB, be refused silently and leave the watch on an old list | Medium | FIXED: `WatchData.fit` drops the furthest reminders' buttons first, then the furthest reminders (test) |
| F6 | Functional (Android) | The renewal alarm was set at the exact time of the last kept reminder; if it ran first, that reminder came twice | Low | FIXED: a minute after it (test) |
| F7 | Functional (Android) | Two quick taps on this phone's notification switches could lose one change (read and write not together) | Low | FIXED: one change at a time |
| F8 | Functional (Android) | Swiping a reminder away or Snooze told the watch from a process that could already be stopped; a routine button from the watch updated the reminders twice | Low | FIXED: kept alive until the watch heard it (4 s at most); one update |
| F9 | Functional (PC/web) | The mouse's back button or Alt+Left switched the calendar behind an open question, Help or the onboarding, and while typing | Low | FIXED: `backAllowed` (test) |
| F10 | Accessibility (PC/web) | In Dag the date makes a whole-day item but a screen reader only heard the date | Low | FIXED: the label says both |
| F11 | Functional (website, touch) | Holding the date in the day header opened the new item twice (long press and the browser's menu) and could swallow the next tap | Low | FIXED: the browser's menu after a touch hold on the date does nothing; each press starts clean |
| F12 | Server | During a Firebase outage every send was tried twice; with 4 accounts of 10 phones a Notion change could pass the 50-subrequest budget the code states | Low | FIXED: at most one send tried again per account (test), comment corrected |
| F13 | Security (server, MCP) | The MCP sign-in goes straight to Google's consent, which names only "Planner", not the connector that asks; a link from someone else's pending connector could be approved by mistake | Medium (SUSPECTED: depends on whether Claude/ChatGPT bind their `state` to the browser) | PROPOSAL: a Planner page naming the client and its redirect host with an Allow button before Google |
| F14 | Security (Android) | The exported launch activities (phone and watch) act on extras any app on the device can send: stop/start a timer, snooze, clear reminders | Low | OPEN: proposal to route notification taps through a non-exported activity |
| F15 | Security (server) | The Notion workspace id for change messages comes from the client unchecked; the calendar/hook channel token can't be rotated and has no rate limit; no per-user rate limit on `/places` | Low | OPEN (older than this range) |
| F16 | Functional (both apps) | A missed routine reminder for a moment moved or planned to another time never comes late (the moment is found by its fixed time) | Low | OPEN: needs a rule for when a moved moment counts as missed |
| F17 | Functional (both apps) | "Gedaan om" shows the first tick's time after a moment is changed again (done → skipped) | Low | OPEN: needs the page's last edit time |
| F18 | Functional (Android) | A reminder that comes late on the phone can show again on the watch after the watch's own alarm showed it | Low | OPEN |
| F19 | Functional (Android) | This phone's notification choice stays after signing out and in with another main account; one switch per task source covers every project that shares the source | Low | OPEN: behaviour choice |
| F20 | Visual (website at phone width) | A month cell one line high shows only "+3 meer" without an item above it | Low | OPEN |

No Critical or High finding.

## Verified sound

- Every worker route has its guard (Google sign-in with azp/aud and `profile`, HMAC channel and
  webhook signatures, sealed MCP tokens); KV keys come from the verified account, no IDOR; the new
  `/auth/google/native` checks its input and can't redeem browser or MCP codes.
- No new outbound hosts; `USE_EXACT_ALARM` is in PRIVACY.md and docs/decisions.md; new receivers are
  not exported; every PendingIntent is immutable with an explicit component; the Windows security
  setup (`main.cjs`, preload, CSP, fuses) did not change.
- All six locale files on PC/web have the same keys; every Android `values-xx` has every key of the
  phone and watch apps.
- Per-device notifications, late reminders, `patchTimes` and the back-after-a-day rule behave the
  same on Android and PC/web.
- Visual pass (PC 1280×800 light and dark, 390×844): every calendar view, Taken, Routines, Tijd,
  Settings › Meldingen; no console errors.
