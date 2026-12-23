# Full audit by Opus (2026-12-23)

One round of the full audit on `8826ad2`, straight after Fable's round (`../2026-12-23-full/report.md`), with extra
attention to that round's repairs. Nine reviewers read the code and ran the PC app before anyone looked at the
earlier reports. The repairs were then read by two reviewers who hadn't seen them. Scope and inventory: as in
`../2026-12-22-full/scope.md`.

**Nothing critical.** Two high findings and eleven medium ones, all repaired.

| Severity | Found | Fixed | Open |
|---|---|---|---|
| Critical | 0 | | |
| High | 2 | 2 | |
| Medium | 11 | 11 | |
| Low | 25 | 17 | 8 |

## High

| # | Finding | Status |
|---|---|---|
| R6-1 | Phone: a ClickUp list, space or folder that was added as a project's source on the PC has no workspace with it, and the phone then loaded nothing from it (and got no change messages). `ClickUpClient.kt`, `ServiceHooks.kt` | Fixed: asked by list, or in every workspace, as the PC does |
| R5-1 | PC and website: "Other amount" for a routine's stock did nothing; the panel around it was saved instead. A form inside a form is dropped by the browser. `Routines.jsx` | Fixed, tried in the running app with a click and with Enter; a rule test keeps it so |

## Medium

| # | Finding | Status |
|---|---|---|
| R1-1 | Phone: a timer or time entry made offline could vanish after it was sent, until Notion's list caught up. `PlannerRepository.kt` | Fixed |
| R1-2 | Phone: a task just made kept its old look over changes made elsewhere right after. `TaskEdits.kt` | Fixed |
| R1-3 | Phone, when Android's keystore keeps failing: a new sign-in was gone at the next start, with what still had to be sent. `AndroidStores.kt`, `Accounts.kt` | Fixed: read again in the background, a new file for a new sign-in |
| R6-2 | Phone: what a load brought while a change was being saved was thrown away until the next load. | Fixed: loaded once more |
| R4-1 | A planning (start and end) or meeting link changed on two devices at once could end up as half of each. `merge3.js`, `SyncMerge.kt` | Fixed: one value in the merge |
| R7-1 | Phone: a new time entry with an end, later than now, was put on yesterday. `TimeDialogs.kt` | Fixed |
| R7-3 | Phone: a snoozed reminder came back for a task or routine that was done meanwhile. `Receivers.kt` | Fixed |
| R4-2 | PC: a task's new day or title could jump back for a moment when Notion's list lagged. `useStore.js`, `taskEdits.js` | Fixed |
| R5-2 | PC: Enter in the icon search or in a choice list's search saved and closed the form. | Fixed |
| R2-1 | PC: an event over midnight dragged by its second half to the all-day row moved a day too far. `Calendar.jsx` | Fixed |
| R8-1 | PC: the focus ring of seven kinds of buttons was cut off, so keyboard users couldn't see where they were. | Fixed |

## Low

Fixed: a task made offline that no service took stays away; "only my tasks" in ClickUp no longer shows everyone's when
ClickUp can't say who you are; two loads that tick off the same routine; an id of dots only from an assistant; finished
ClickUp tasks in an assistant's list of open tasks; reopening a routine through an assistant; a lock while everything is
deleted; a drag in the day's last quarter; a change made offline to something just made, held against itself; false
"unsaved changes" on a routine; a refused planning resetting the form; touch size of the tick circle and "add"; bold
date fields; a marked stretch as a new time entry; two background refreshes at once; the first person's things after
somebody else signs in on a phone that lost its sign-ins; ids sent offline replaced in two tasks at once.

Open (GitHub issue 441): a link inside a task's title is read as a task of its slot; moving a weekly series to
another day keeps its old start of the week; the logged time is cut in German at 390 px; the weekly goal shows as
untouched when the time entries failed to load; a very full day may not fit in one message to the watch; three choices
in forms are lost when the phone turns; the remove button of a guest is small; a series' colour change isn't compared.

## What the second review found in the repairs

Nothing critical or high. Three medium points, all worked in and tested where a test can reach them:

- The mark that sign-ins went missing now outlives restarts, until the server listed the accounts or somebody signs out.
- A snooze is only left out while its task is done, not deleted, so an undo brings the reminder back.
- On the PC a task planned twice quickly no longer shows the first day again in between.

## Checked and sound

Two accounts can't reach each other's data; sign-ins, consent for assistants, change messages and encryption; delete my
data; the PC app's window security; the offline queue (5000 random runs); repeating events; translations; the phone's
exported parts and backup; addresses against `PRIVACY.md`. On the PC no console errors, no memory growth and nothing
slower than 200 ms.

- gitleaks on the whole history: the public Firebase key, a made-up value in a test, and Android system log lines.
- Semgrep (local rules, severity error): 0. `npm audit`: 0 in what ships. `zizmor`: only GitHub's own actions by version tag.

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- The failing keystore (R1-3) was only tried with a stand-in, not on a phone.
- The proposals in Fable's report still stand.

## Checks before and after

| Check | Before | After |
|---|---|---|
| PC: `npm run check` | 1367 pass, build ok | 1376 pass, build ok |
| Server: `npm test` | 295 pass | 295 pass |
| Phone: `testDebugUnitTest lintDebug` | pass | pass, with 8 new tests |
