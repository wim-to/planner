# Full audit, round 7 of "until two in a row are clean" (2026-12-23)

On `d890a8ca` (after round 6). Eight new reviewers, each on one situation (first use, offline, travelling, a busy day,
several devices, several accounts, a phone with a watch and health data, crafted input), without earlier reports.

**One High, so the count starts at zero again.**

## Repaired

| Severity | Where | Finding | Status |
|---|---|---|---|
| High | PC, website | The first project time of a project without a calendar chosen for it always failed: it called a store function that doesn't exist. `useStore.js` | Fixed; a test now checks that every store function that is called exists |
| Medium | PC, phone, assistant | A change of an event deleted elsewhere was called saved. `useStore.js`, `GoogleCalendarClient.kt`, `mcptools.js` | Fixed: it says the event no longer exists |
| Medium | PC, phone | A routine changed or removed offline showed its old state after a load until the change was sent. `routinesSlice.js`, `RoutineStore.kt` | Fixed |
| Medium | PC, phone | Calendar events of a routine made offline kept its temporary id. `outbox.js`, `Outbox.kt`, `PlannerRepository.kt` | Fixed |
| Medium | PC, website | Choosing another time database kept the old one's title column. `Settings.jsx` | Fixed |
| Medium | Phone | One workout logged by two apps counted twice. `HealthLinks.kt` | Fixed |
| Medium | PC, website | Many tasks without a time pushed the hours out of view on a wide window. `index.css` | Fixed: that row scrolls after two fifths of the window |
| Low | Watch | A running timer's time from before midnight counted as today's. `Screens.kt`, `WatchData.kt` | Fixed |
| Low | PC, website | A crafted calendar file could freeze the window for half a minute. `zones.js` | Fixed |
| Low | Server | A made-up service name in the change-message address gave a server error. `push.js` | Fixed |

## What the second look at these repairs found

Two other reviewers; repaired before the merge. On the phone the queue writes Notion ids without dashes, so the repair
for routines changed offline did nothing there, and an event could still leave before its routine had an id. One repair
(a failed load of tasks) made a task added offline disappear and was taken back. The first project time now also moves
the project's routines to that calendar, as the settings do. The assistant refuses to answer a deleted invitation, a
meeting note for a deleted event is taken out again (online), and a workout's second record stays counted.

## Not repaired, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- Open points and proposals are in GitHub issue 441.
