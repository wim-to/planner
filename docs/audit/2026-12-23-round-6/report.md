# Full audit, round 6 of "until two in a row are clean" (2026-12-23)

On `d84bedd4` (after round 5). Eight new reviewers, each on one promise the apps make (reminds in time, never loses a
change, undo gives back what was, time adds up, says what it does, works offline, the same on every device, keeps your
data yours), without earlier reports.

**One High, so the count starts at zero again.**

## Repaired

| Severity | Where | Finding | Status |
|---|---|---|---|
| High | PC, website | While another month was shown, the events of today were not loaded: no reminders. `useStore.js`, `loadedSpan.js` | Fixed: the coming 15 days are always loaded |
| Medium | PC, phone | Undo after shortening a time slot or event left its tasks at the shortened times. `planning.js`, `Slots.kt` | Fixed |
| Medium | PC, phone | Switching to a timer that started earlier counted those minutes twice. `timeTracking.js`, `TimeTracking.kt` | Fixed: the old timer ends at that start |
| Medium | PC, phone | Descriptions typed in Google Calendar showed HTML tags. `readableText.js`, `ReadableText.kt` | Fixed |
| Medium | PC, phone | No "runs for many hours" reminder for Toggl timers. `notify`, `Background.kt` | Fixed |
| Medium | PC, phone | The history of a paused routine kept counting missed days; a half-reached amount per day looked empty. `routines.js`, `Routines.kt` | Fixed |
| Medium | PC, website | Stop in a Toggl timer's panel dropped what was just typed. `Panels.jsx` | Fixed |
| Medium | PC, website | "Sign in" on an expired extra Google account signed in as the main one. `onboarding.js`, `Tasks.jsx` | Fixed |
| Low | PC, website | An invitation didn't name its guests; the schedule showed midnight for an event past midnight. `Panels.jsx`, `Calendar.jsx` | Fixed |
| Low | PC, phone | A lost answer behind Cloudflare (408, 520-524) counted as a refusal. `outbox.js`, `Outbox.kt` | Fixed: it waits |
| Low | PC, phone | Stop that still asks for something forgot when it was pressed. `useStore.js`, `PlannerViewModel.kt` | Fixed |
| Low | Phone | "No open tasks" when the filter hid them. `Planning.kt`, `TasksPanel.kt` | Fixed |
| Low | PC, phone | Search said "nothing found" for events outside the loaded weeks. `Panels.jsx`, `SearchScreen.kt` | Fixed: it names the period |
| Low | Privacy policy | The running timer on the lock screen and some services of the phone app were missing. `PRIVACY.md` | Fixed |

## What the second look at these repairs found

Two other reviewers, nothing Critical or High. Repaired before the merge: names in `<...>` and links were lost when a
description with markup was changed; a link over two lines lost its address; undo in the phone's event form still left
the slot's tasks; minutes fell between two timers while the stop form was open; the search named the wrong period while
another month was shown.

## Not repaired, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- Open points and proposals are in GitHub issue 441.
