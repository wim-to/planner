# Full audit, round 2 of "until two in a row are clean" (2026-12-23)

On `de118f50` (v3.17.3). Eight new reviewers, each following one user journey (routines, calendar, tasks and time, looks
and language, offline and accounts, security and server, assistant and settings, start and performance) on the PC, the
phone and the server, without earlier reports. New reviewers then went through the repairs twice.

**Nothing critical, but several high findings, so the count stays 0 of 2.**

Everything critical, high or medium was repaired; about 20 low points are in GitHub issue 441, two of them fixed.

## Most serious

| Finding | Status |
|---|---|
| A routine's reminder, panel or watch button could tick another moment than the one meant. `routines.js`, `Routines.kt` | Fixed |
| A Toggl timer and a Notion timer could run together, so the same hour counted twice. `useStore.js`, `PlannerViewModel.kt` | Fixed: one timer at a time |
| In a shared Notion time database a colleague's running timer showed as yours, and starting one stopped theirs. | Fixed when the project has a person field with a default |
| A repeating event of another time zone moved to the wrong day or time when dragged. `recurring.js`, `Recurrence.kt` | Fixed |
| Phone: dragging a repeating event didn't ask which ones to move. `MainScreen.kt` | Fixed |
| Phone: signing out didn't say that settings or plannings weren't on the server yet. `PlannerApp.kt` | Fixed: it syncs first and warns |

## Other repairs

| Where | Finding | Status |
|---|---|---|
| PC, phone | Routines: moments that were ticked on the calendar, history before the start, percentages of the summary, clean-up of the calendar on delete. | Fixed |
| PC, phone | Checkbox fields, a cleared field and "None" for a task's slot weren't saved as chosen. | Fixed |
| PC, phone | "Complete" in a task's panel dropped edits that weren't saved. | Fixed |
| PC, phone | A deleted task stayed in its time slot. | Fixed |
| PC | Undo of a Google task didn't put its deadline time back. | Fixed |
| PC, phone | Clearing the message of a declined invitation or the working location didn't stick. | Fixed |
| PC, phone | An event made offline, changed between two tries: a change back to the first text could get lost. `outboxFields.js`, `Outbox.kt` | Fixed; 6000 random runs without a loss |
| Phone | A settings file exported on the PC couldn't be imported, and the other way around. | Fixed: the same form |
| PC, phone, assistant | A database with one status for "running" and "done" showed every entry as running. | Fixed |
| PC, phone | Deleting a project or its time tracking left its running timer behind for good. | Fixed: stop it first |
| PC, phone | Time summaries stopped counting after 500 entries in a period. | Fixed |
| Assistant | Making a timed event all-day could put it a day off. `mcptools.js` | Fixed |
| Phone, server | Change messages of ClickUp and Toggl went on after disconnecting or deleting the data. | Fixed |
| Server | Place suggestions had no limit per person, while each costs money. `writer.js`, `places.js` | Fixed: 100 a minute |

## What the second and last look found in the repairs

None of this was ever released.

- Second look: one **high** mistake: a Toggl timer that couldn't be stopped (no internet, Toggl's limit, already ended
  elsewhere) kept any new timer from starting. Repaired: the new one starts and Planner says that the other still runs.
  Also: the watch could still start a second timer; an import could leave a running timer behind; a refused Toggl start
  now offers the Notion timer back.
- Last look: one **high** mistake on the phone: that message was replaced at once by "Timer switched". Also: text typed
  with a stop that came too late, a new Toggl timer that could disappear from view on the PC, and the watch that said
  nothing. All repaired, with tests where the logic can run without a phone.

## Proposals (not built)

- Moving one occurrence of an "always plan" routine leaves the original day due. Which day should count isn't written down.
- In a shared time database without a person field nothing says whose timer runs. A setting "this field is who tracks"
  would make that certain.

## Checked and sound

Two accounts can't reach each other's data; sign-in, PKCE and consent for assistants; forged change messages; the proxy;
the PC app's window security; exported parts of the phone app; routine rules compared between PC and phone on random
input; the offline queue on random runs; repeating events; calendar sync in 6000 simulated calendars; about 235 views of
the running PC app without console errors; translations.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- That Toggl answers 409 for a timer that was already stopped is assumed from its public behaviour, not tried.
- A daily ceiling for the Places API can only be set in Google Cloud.
- With somebody else editing the same event during a lost answer, 8 of 4000 random runs kept the older of two changes.

## Checks before and after

| Check | Before | After |
|---|---|---|
| PC: `npm run check` | 1388 pass, build ok | 1411 pass, build ok |
| Server: `npm test` | 301 pass | 304 pass |
| Phone: `testDebugUnitTest lintDebug` | pass | pass, with new tests |
