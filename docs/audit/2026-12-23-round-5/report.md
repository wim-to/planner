# Full audit, round 5 of "until two in a row are clean" (2026-12-23)

On `4aeb7349` (v3.17.6). Eight new reviewers, each on one kind of thing the apps handle (an event, a task, a time entry
or timer, a routine, an account, a setting, a reminder, a screen), without earlier reports.

**Nothing critical and nothing high: the first clean round, 1 of 2.**

## Medium and small points, repaired

| Where | Finding | Status |
|---|---|---|
| PC, phone | A meeting that is in two calendars has one id in both. Offline, a change of one copy went into the waiting change of the other. `outbox.js`, `Outbox.kt` | Fixed: an event is an id in a calendar |
| PC, website | A reminder came the moment the PC woke up, also for a meeting that was over or moved. `notify.js` | Fixed for what is over |
| PC, website | An extra Google account whose calendars couldn't be read failed without a word; a missing calendar permission showed Google's own English text. `useStore.js` | Fixed: named, with "Sign in again" |
| PC, phone | A running Toggl timer vanished when another month was looked at. `loadedSpan.js`, `LoadedSpan.kt` | Fixed |
| PC, website | "Start timer" on an event did nothing for a project that tracks time in Toggl only. `useStore.js` | Fixed |
| PC, website | Escape in Settings threw away what was typed in the field. `layers.js`, `ui.jsx` | Fixed: saved as when leaving the field |
| PC, phone | A guest's address with a typing error was left out on Save, without a word. `Panels.jsx`, `EventDialog.kt` | Fixed: the error shows and nothing is saved |
| PC, phone | A Notion task just ticked off still filtered on its old status. `facets.js`, `Facets.kt` | Fixed |
| PC, phone | Undo of a tick left the task away when a load came in between. `useStore.js`, `PlannerRepository.kt` | Fixed |
| Phone | A Notion task couldn't be changed offline, and ticking it off there dropped a typed title. `TaskDialog.kt` | Fixed: title, status and planning can be changed |
| Phone | "Sign in to use Google Tasks" also when the calendar permission was missing. `strings.xml` | Fixed |
| PC, website | Escape in the location's suggestions closed the whole panel. `LocationInput.jsx` | Fixed: only the suggestions |
| Website | On a narrow tablet or a very narrow phone the account button slid off the bar beside a running timer. `index.css` | Fixed |

## What the second look at these repairs found

Two other reviewers went over the repairs before they were merged. One repair was wrong in a serious way; it never reached a release.

| Where | Finding | Status |
|---|---|---|
| PC, website | The repair of the reminders after a sleep also swallowed the ones nothing brings back: whole days, deadlines, birthdays, a routine's count or supply, and a meeting that had just begun. `notify.js` | Fixed: only a meeting or planned hours that are over are left out. One that was moved elsewhere during the sleep can show its old time once |
| PC, phone | Of a meeting in two calendars, a change made here to one copy still counted for the other when looking whether somebody else had changed it. `outbox.js`, `Outbox.kt` | Fixed: also remembered by calendar |
| PC, phone | A Toggl timer stopped elsewhere kept running on screen beside its successor. `useStore.js`, `PlannerRepository.kt` | Fixed when another one runs; else it goes when its own week is loaded |
| PC, website | The message about an extra Google account stayed after a passing failure. `useStore.js` | Fixed: asked again every minute |
| PC, phone | In a database with two status properties both followed the new status in the filter. `facets.js`, `Facets.kt` | Fixed |
| Phone | A title changed while the page couldn't be read lost its links and bold. `TaskDialog.kt` | Fixed |
| Phone | Saving again with the same wrong guest address didn't show the message. `EventDialog.kt` | Fixed |
| Phone | "Try again" on a task opened the planning picker again, and Complete during it dropped typed text. `TaskDialog.kt` | Fixed |
| PC, phone | Undo of a tick could still lose the task to a load that ran meanwhile. `useStore.js`, `PlannerRepository.kt` | Fixed |

## Not checked, and what remains

- Real Google, Notion, ClickUp and Toggl accounts, a real phone, watch or Windows PC; no emulator run.
- GitHub's dependency alerts on the default branch are about build tools only, none of it is in the apps.
- Open points and proposals are in GitHub issue 441.
