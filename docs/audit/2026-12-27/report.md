# Full audits of 2026-12-27, "until two in a row are clean"

## Round 1

On `bb5d266f` (v3.22.3). Four reviewers of the code and one of the screens, without earlier reports.

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | Phone | Maand showed empty weeks above a month whose 1st is the first day of the week: they were never loaded. `CalendarRange.kt` | Fixed |
| Medium | Phone | Disconnecting Notion left its time entries and a running timer that couldn't be stopped. `PlannerRepository.kt` | Fixed |
| Medium | PC, phone | A series every 2 or more weeks on several weekdays, moved over the start of the week, put part of its days in the wrong week. `recurring.js`, `Recurrence.kt` | Fixed by the audit of 2026-12-28, which found it too |
| Medium | Website | The browser's Back or closing the tab threw a form with unsaved text away without a question. `useStore.js` | Fixed: the browser asks first |
| Medium | Website | The browser's Back leaves Planner instead of closing the open panel | Proposal: a step in the browser's history per opened panel; it changes how Back works |
| Low | Server | One failed weather question hid the weather for half an hour. `weather.js` | Fixed by the audit of 2026-12-28, which found it too |
| Low | Phone | A hidden reminder of a Google task came back after the task was completed. `Restore.kt` | Fixed |
| Low | Phone | A screen reader no longer said the time of a planned task. `TimeGrid.kt` | Fixed |
| Low | Phone | The widgets could show yesterday after midnight on a phone without a network. `Alarms.kt` | Fixed by the audit of 2026-12-28, which found it too |
| Low | Assistant | Taking a planned routine out of the calendar wasn't marked as deleting. `mcproutines.js` | Fixed |
| Low | Server | "Teams / Kerkstraat 1, Gent" shows the weather of home (the app says for which place). `weather.js` | Open |
| Low | PC, phone | A planning that was taken back offline returns when the first save's answer got lost and another device saved in between. `syncDoc.js`, `DocSyncer.kt` | Open |
| Low | Phone | On Android 8 to 11 in deep sleep, a reminder that is due but held back can be dropped by a refresh. `Alarms.kt` | Open, not reproduced |
| Low | Phone | A Google task made offline loses its time; the app says so. `PlannerRepository.kt` | Open |

Nothing Critical or High.

## Round 2

On round 1's fixes, by two new reviewers (phone and watch; PC, website, server and workflows). The website's own two came from round 1's
question before leaving a form.

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | Phone | Dragging the handle of an event past midnight on the day it starts cut the event off at 24:00. `TimeGrid.kt` | Fixed: the handle is only in the day it ends, as on the PC |
| Medium | Website | Signing in again with a changed form open, then choosing to stay, left the sign-in hanging. `useStore.js` | Fixed: Planner's own question comes first |
| Low | Website | A tab whose account changed elsewhere could be kept open and then saved nothing. `useStore.js`, `web.js` | Fixed: that tab always starts again |
| Low | Watch | On a very slow connection a new item can be made twice. `WatchStore.kt`, `WatchActions.kt` | Open, not reproduced |

Nothing Critical or High: two clean rounds in a row, so the rounds stop here for Planner.
