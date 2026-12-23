# Full audit, round 1 of "until two in a row are clean" (2026-12-23)

A new series, asked for by Wim: full audits with fresh reviewers until two rounds in a row find nothing critical or
high. This is the first, on `9f1f947` (v3.17.2). Eight reviewers read the code and used the running PC app without
seeing earlier reports. Two more then went through the repairs. Scope and inventory: `../2026-12-22-full/scope.md`.

**Nothing critical, one high finding, so the count is 0 of 2.**

| Severity | Found | Fixed | Open |
|---|---|---|---|
| Critical | 0 | | |
| High | 1 | 1 | |
| Medium | 20 | 20 | |
| Low | 25+ | 3 | the rest: GitHub issue 441 |

## High

| Finding | Status |
|---|---|
| A routine "every X days" without a start day in Notion was due every single day, on all devices, with reminders. `routines.js`, `Routines.kt` | Fixed: it counts from the day the routine was made |

## Medium

| Where | Finding | Status |
|---|---|---|
| Offline queue, PC and phone | An event moved to another calendar offline: a change waiting behind it could go to the old place, get lost when the move was refused, or be sent twice (three cases). `outbox.js`, `Outbox.kt` | Fixed |
| PC | One Save with several steps gave an undo for the last step only. `useStore.js`, `Routines.jsx` | Fixed |
| PC | "All day" on and off lost the times, or added a day to an event until midnight. `formState.js` | Fixed |
| PC | A start typed, Tab, then the end typed gave a wrong end. `TimeFields.jsx` | Fixed |
| PC | Switching between kinds in the "+" form lost what was typed. `ui.jsx` | Fixed |
| PC | A running timer could be stopped at a time before its start. | Fixed |
| PC, phone | A timer's start later than now was put in the future or on now. | Fixed: yesterday, and shown so |
| PC, phone | The count of done tasks in the summary lagged behind or went wrong after ticking off or reopening. | Fixed |
| PC, phone | One routine database that failed hid the routines of all others. `routinesSlice.js`, `RoutineStore.kt` | Fixed |
| PC, phone | One ClickUp workspace without access hid the tasks of the others. `clickup.js`, `ClickUpClient.kt` | Fixed |
| Phone | Planned routines kept the old time zone after travelling. `PlannerApp.kt` | Fixed |
| Phone, watch | A very full week was refused as one message, so the watch kept showing an old day. `WatchData.kt` | Fixed |
| Phone | One Save on a routine did only part of it, or offered the wrong undo. `RoutineSave.kt` | Fixed |
| Server | One extra account that couldn't be reached at renewal failed all of them. `tokens.js` | Fixed |
| Server | A calendar that may no longer be written to used up the turn of every other sync. `calsync.js` | Fixed |
| Assistant | A routine or time database that failed was left out without a word. `mcproutines.js`, `mcptime.js` | Fixed: named in `problems` |
| Assistant | A broken-off answer was told as "failed", so a change could be made twice. `mcptools.js` | Fixed |
| Assistant | Starting the timer that already runs stopped and restarted it. `mcptools.js` | Fixed |

## Low

Fixed: a comma in a number field on the PC; the wording of "last month"; the text a settings export mode showed. The rest is
in GitHub issue 441.

## What the second and last look found in the repairs

- Second look: one **critical** mistake in a repair of this round (never released): a change made elsewhere to an event
  that was moved offline could be overwritten. Repaired, with a test on both sides, and 3000 random runs per service
  without a loss. Also: an undo by something else during a slow Save, the old name in an undo, a start that was corrected,
  the day a routine was made in the own time zone.
- Last look: nothing critical or high. Two medium points in the form for a new timer (opened from tomorrow; an end added
  to yesterday's start), and the reason a routine wasn't planned disappearing behind another message. Repaired; the form tried in the running app.

## Proposals (not built)

- A routine that isn't due today is not on the Routines tab, nor in search.
- "8 missed" also counts what can still be done today.
- A new routine starts with four weeks of "Missed".
- A Toggl account loads nothing when its projects can't be read, with an error; what was loaded stays.

## Checked and sound

Two accounts can't reach each other's data (53 local checks); sign-ins, PKCE, consent for assistants; the proxy and change
messages; the PC app's window security; exported parts and backup of the phone app; workflows; settings changed on two
devices; translations; 390 px, dark and German; repeating events' scopes.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- What ClickUp answers for a workspace somebody has no access to: a server error (500) there would still stop the load.
- One reviewer saw one test of the PC app fail once in four full runs; it could not be repeated.

## Checks before and after

| Check | Before | After |
|---|---|---|
| PC: `npm run check` | 1376 pass, build ok | 1388 pass, build ok |
| Server: `npm test` | 295 pass | 301 pass |
| Phone: `testDebugUnitTest lintDebug` | pass | pass, with new tests |
