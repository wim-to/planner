# Full audits of 2026-12-27, "until two in a row are clean"

## Round 1

On `bb5d266f` (v3.22.3). Four reviewers of the code and one of the screens, without earlier reports.

| Severity | Where | Finding | Status |
|---|---|---|---|
| Medium | Phone | Maand showed empty weeks above a month whose 1st is the first day of the week: they were never loaded. `CalendarRange.kt` | Fixed |
| Medium | Phone | Disconnecting Notion left its time entries and a running timer that couldn't be stopped. `PlannerRepository.kt` | Fixed |
| Medium | PC, phone | A series every 2 or more weeks on several weekdays, moved over the start of the week, put part of its days in the wrong week. `recurring.js`, `Recurrence.kt` | Fixed: the start of the week moves along (`WKST`) |
| Medium | Website | The browser's Back or closing the tab threw a form with unsaved text away without a question. `useStore.js` | Fixed: the browser asks first |
| Medium | Website | The browser's Back leaves Planner instead of closing the open panel | Proposal: a step in the browser's history per opened panel; it changes how Back works |
| Low | Server | One failed weather question hid the weather for half an hour. `weather.js` | Fixed |
| Low | Phone | A hidden reminder of a Google task came back after the task was completed. `Restore.kt` | Fixed |
| Low | Phone | A screen reader no longer said the time of a planned task. `TimeGrid.kt` | Fixed |
| Low | Phone | The widgets could show yesterday after midnight on a phone without a network. `Alarms.kt` | Fixed |
| Low | Assistant | Taking a planned routine out of the calendar wasn't marked as deleting. `mcproutines.js` | Fixed |
| Low | Server | "Teams / Kerkstraat 1, Gent" shows the weather of home (the app says for which place). `weather.js` | Open |
| Low | PC, phone | A planning that was taken back offline returns when the first save's answer got lost and another device saved in between. `syncDoc.js`, `DocSyncer.kt` | Open |
| Low | Phone | On Android 8 to 11 in deep sleep, a reminder that is due but held back can be dropped by a refresh. `Alarms.kt` | Open, not reproduced |
| Low | Phone | A Google task made offline loses its time; the app says so. `PlannerRepository.kt` | Open |
